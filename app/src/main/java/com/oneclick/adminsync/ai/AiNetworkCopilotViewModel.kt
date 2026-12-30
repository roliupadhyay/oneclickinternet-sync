package com.oneclick.adminsync.ai

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.google.firebase.Firebase
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.Content
import com.google.firebase.ai.type.QuotaExceededException
import com.google.firebase.ai.type.RequestTimeoutException
import com.google.firebase.ai.type.Schema
import com.google.firebase.ai.type.ServerException
import com.google.firebase.ai.type.ThinkingLevel
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import com.google.firebase.ai.type.thinkingConfig
import com.oneclick.adminsync.data.model.GenieAcsDevice
import com.oneclick.adminsync.data.model.OltOnuItem
import com.oneclick.adminsync.data.model.OltOutageAlertsSnapshot
import com.oneclick.adminsync.data.model.UnifiedCustomerEntry
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeout
import org.json.JSONObject
import java.util.Locale

private const val TAG = "AiNetworkCopilotVM"
private const val PRIMARY_TIMEOUT_MS = 25_000L
private const val FALLBACK_TIMEOUT_MS = 35_000L

private val TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:429|503|504)\\b")
private val NON_TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:400|401|403)\\b")
private val TRANSIENT_SERVER_ERROR_PHRASES = listOf(
    "unavailable",
    "overloaded",
    "high demand",
    "resource exhausted",
    "resource_exhausted",
    "quota",
    "rate limit",
    "too many requests",
    "deadline exceeded",
)

data class AiCopilotTarget(
    val title: String,
    val subtitle: String,
    val customer: UnifiedCustomerEntry? = null,
    val onu: OltOnuItem? = null,
    val router: GenieAcsDevice? = null,
    val outageSnapshot: OltOutageAlertsSnapshot? = null
) {
    val telemetryKey: String
        get() = listOfNotNull(
            customer?.let { "${it.collection}:${it.id}" },
            onu?.uniqueKey,
            router?.uniqueKey
        ).joinToString("|").ifBlank { title }
}

data class AiDiagnosticReport(
    val healthScore: Int,
    val severity: String,
    val headline: String,
    val rootCause: String,
    val opticalAndOltFinding: String,
    val routerAndWifiFinding: String,
    val recommendedActions: List<String>,
    val customerWhatsAppDraft: String,
    val suggestGamingQos: Boolean,
    val suggestRebootRouter: Boolean
)

data class AiChatMessage(
    val isUser: Boolean,
    val text: String
)

sealed interface AiDiagnosticUiState {
    data object Idle : AiDiagnosticUiState
    data object Loading : AiDiagnosticUiState
    data class Success(val report: AiDiagnosticReport) : AiDiagnosticUiState
    data class Error(val message: String) : AiDiagnosticUiState
}

sealed interface AiFollowUpUiState {
    data object Idle : AiFollowUpUiState
    data object Loading : AiFollowUpUiState
    data class Streaming(val text: String) : AiFollowUpUiState
    data class Success(val text: String) : AiFollowUpUiState
    data class Error(val message: String) : AiFollowUpUiState
}

class AiNetworkCopilotViewModel : ViewModel() {

    private val copilotSystemInstruction = content {
        text(
            """
            You are an expert FTTH / GPON / EPON Broadband & Wi-Fi Network Operations Copilot for OneClick Internet admins.
            Analyze the supplied live Firestore telemetry from `olt_onus_v2`, `olt_status_v2/GENIEACS_DEVICES`, `olt_status_v2/OUTAGE_ALERTS`, and `customers`.
            Optical thresholds (DBC FTTH standards):
            - Rx Power between -14 dBm and -23 dBm: healthy.
            - Rx Power between -23.1 dBm and -25.0 dBm: acceptable / monitor.
            - Rx Power worse than -25.0 dBm (e.g., -26 to -28 dBm): weak optical signal (check FAT/splitter bend, dirty APC connector, splice loss).
            - Rx Power worse than -28.0 dBm or LOS/Offline: critical optical loss / fiber cut / ONT powered off.
            Router / LAN heuristics:
            - High number of connected Wi-Fi clients (>8) or mixed TVs/consoles/WFH laptops benefits from enabling Gaming/WFH QoS (`set_gaming_mode`).
            - Online OLT ONU + Offline GenieACS device often indicates TR-069 CWMP inform lag or WAN PPPoE auth failure.
            Never invent IP addresses, OLT IPs, or VPS hosts. Be concise, accurate, and practical for ISP field engineers and support admins.
            """.trimIndent()
        )
    }

    private val diagnosticSchema = Schema.obj(
        properties = mapOf(
            "healthScore" to Schema.integer(description = "Overall connection health score from 0 to 100"),
            "severity" to Schema.enumeration(
                values = listOf("Healthy", "Warning", "Critical", "Offline"),
                description = "Overall triage severity label"
            ),
            "headline" to Schema.string(description = "Concise one-line diagnostic summary under 90 characters"),
            "rootCause" to Schema.string(description = "Clear technical root cause explanation using exact observed Rx/Tx power, OLT/PON port, and router state"),
            "opticalAndOltFinding" to Schema.string(description = "Short analysis of OLT/ONU online state, Rx/Tx optical dBm, loop/MAC status, and PON outage context"),
            "routerAndWifiFinding" to Schema.string(description = "Short analysis of GenieACS router online status, PPPoE session, Wi-Fi SSID, and connected LAN/Wi-Fi devices"),
            "recommendedActions" to Schema.array(
                items = Schema.string(),
                description = "3 to 5 prioritized, actionable next steps for the admin or field technician"
            ),
            "customerWhatsAppDraft" to Schema.string(description = "Polite short message ready to send to the subscriber on WhatsApp"),
            "suggestGamingQos" to Schema.boolean(description = "True if enabling Gaming/WFH QoS priority mode is advisable given connected devices or latency needs"),
            "suggestRebootRouter" to Schema.boolean(description = "True if a remote GenieACS reboot_router command is recommended")
        )
    )

    private fun structuredConfig(level: ThinkingLevel) = generationConfig {
        responseMimeType = "application/json"
        responseSchema = diagnosticSchema
        maxOutputTokens = 4096
        thinkingConfig = thinkingConfig {
            thinkingLevel = level
        }
    }

    private fun chatConfig(level: ThinkingLevel) = generationConfig {
        maxOutputTokens = 2048
        thinkingConfig = thinkingConfig {
            thinkingLevel = level
        }
    }

    private val primaryStructuredModel: GenerativeModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-4-hydrogen",
            generationConfig = structuredConfig(ThinkingLevel.LOW),
            systemInstruction = copilotSystemInstruction
        )
    }

    private val fallbackStructuredModel: GenerativeModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-3.5-flash-lite",
            generationConfig = structuredConfig(ThinkingLevel.MINIMAL),
            systemInstruction = copilotSystemInstruction
        )
    }

    private val primaryChatModel: GenerativeModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-4-hydrogen",
            generationConfig = chatConfig(ThinkingLevel.LOW),
            systemInstruction = copilotSystemInstruction
        )
    }

    private val fallbackChatModel: GenerativeModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-3.5-flash-lite",
            generationConfig = chatConfig(ThinkingLevel.MINIMAL),
            systemInstruction = copilotSystemInstruction
        )
    }

    private val _diagnosticState = MutableStateFlow<AiDiagnosticUiState>(AiDiagnosticUiState.Idle)
    val diagnosticState: StateFlow<AiDiagnosticUiState> = _diagnosticState.asStateFlow()

    private val _followUpState = MutableStateFlow<AiFollowUpUiState>(AiFollowUpUiState.Idle)
    val followUpState: StateFlow<AiFollowUpUiState> = _followUpState.asStateFlow()

    private val _chatMessages = MutableStateFlow<List<AiChatMessage>>(emptyList())
    val chatMessages: StateFlow<List<AiChatMessage>> = _chatMessages.asStateFlow()

    private var activeDiagnosticJob: Job? = null
    private var activeFollowUpJob: Job? = null
    private var currentTargetKey: String = ""
    private var currentTelemetryContext: String = ""
    private val modelHistory = mutableListOf<Content>()

    private fun isTransientAiFailure(e: Exception): Boolean {
        if (e is RequestTimeoutException || e is QuotaExceededException) {
            return true
        }
        if (e is ServerException) {
            val message = e.message.orEmpty().lowercase(Locale.ROOT)
            if ("app check" in message || NON_TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message)) {
                return false
            }
            return TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message) ||
                TRANSIENT_SERVER_ERROR_PHRASES.any { phrase -> phrase in message }
        }
        return false
    }

    private suspend fun <T> runWithFallback(
        primary: GenerativeModel,
        fallback: GenerativeModel,
        block: suspend (GenerativeModel) -> T
    ): T {
        try {
            return withTimeout(PRIMARY_TIMEOUT_MS) { block(primary) }
        } catch (e: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            Log.w(TAG, "Primary model timed out after ${PRIMARY_TIMEOUT_MS}ms; falling back", e)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (!isTransientAiFailure(e)) {
                throw e
            }
            Log.w(TAG, "Primary model hit transient error; falling back", e)
        }
        return withTimeout(FALLBACK_TIMEOUT_MS) { block(fallback) }
    }

    fun analyzeTelemetry(target: AiCopilotTarget, forceRefresh: Boolean = false) {
        val key = target.telemetryKey
        if (!forceRefresh && key == currentTargetKey && _diagnosticState.value is AiDiagnosticUiState.Success) {
            return
        }
        activeDiagnosticJob?.cancel()
        activeFollowUpJob?.cancel()
        currentTargetKey = key
        modelHistory.clear()
        _chatMessages.value = emptyList()
        _followUpState.value = AiFollowUpUiState.Idle

        val telemetrySummary = buildTelemetryPrompt(target)
        currentTelemetryContext = telemetrySummary

        activeDiagnosticJob = viewModelScope.launch {
            _diagnosticState.value = AiDiagnosticUiState.Loading
            try {
                val prompt = """
                    Run an immediate broadband & router health diagnostic on this customer/router telemetry and return the structured JSON report:

                    $telemetrySummary
                """.trimIndent()

                val jsonString = runWithFallback(
                    primary = primaryStructuredModel,
                    fallback = fallbackStructuredModel
                ) { model ->
                    val buffer = StringBuilder()
                    model.generateContentStream(prompt).collect { chunk ->
                        val delta = chunk.text
                        if (!delta.isNullOrEmpty()) {
                            buffer.append(delta)
                        }
                    }
                    buffer.toString()
                }

                if (jsonString.isBlank()) {
                    _diagnosticState.value = AiDiagnosticUiState.Error("Gemini returned an empty diagnostic response.")
                    return@launch
                }

                val report = parseDiagnosticJson(jsonString)
                modelHistory.clear()
                modelHistory.add(content("user") { text("Live Telemetry:\n$telemetrySummary") })
                modelHistory.add(content("model") { text("Diagnostic Summary (${report.severity}, ${report.healthScore}/100): ${report.headline}\nRoot Cause: ${report.rootCause}") })
                _diagnosticState.value = AiDiagnosticUiState.Success(report)
            } catch (e: TimeoutCancellationException) {
                Log.e(TAG, "Diagnostic timed out after fallback attempt", e)
                _diagnosticState.value = AiDiagnosticUiState.Error("AI diagnostic timed out. Please tap Re-Analyze to retry.")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "AI diagnostic failed", e)
                _diagnosticState.value = AiDiagnosticUiState.Error(
                    e.localizedMessage ?: "Failed to run AI Network Copilot diagnostic."
                )
            }
        }
    }

    fun askFollowUp(question: String) {
        val cleanQuestion = question.trim()
        if (cleanQuestion.isBlank()) return
        activeFollowUpJob?.cancel()

        val historySnapshot = modelHistory.toList()
        val promptWithContext = if (historySnapshot.isEmpty() && currentTelemetryContext.isNotBlank()) {
            "Telemetry:\n$currentTelemetryContext\n\nAdmin Question: $cleanQuestion"
        } else {
            cleanQuestion
        }

        _chatMessages.value = _chatMessages.value + AiChatMessage(isUser = true, text = cleanQuestion)

        activeFollowUpJob = viewModelScope.launch {
            _followUpState.value = AiFollowUpUiState.Loading
            try {
                val replyText = runWithFallback(
                    primary = primaryChatModel,
                    fallback = fallbackChatModel
                ) { model ->
                    val chat = model.startChat(history = historySnapshot)
                    val buffer = StringBuilder()
                    chat.sendMessageStream(promptWithContext).collect { chunk ->
                        val delta = chunk.text
                        if (!delta.isNullOrEmpty()) {
                            buffer.append(delta)
                            _followUpState.value = AiFollowUpUiState.Streaming(buffer.toString())
                        }
                    }
                    buffer.toString()
                }

                if (replyText.isNotBlank()) {
                    modelHistory.add(content("user") { text(promptWithContext) })
                    modelHistory.add(content("model") { text(replyText) })
                    _chatMessages.value = _chatMessages.value + AiChatMessage(isUser = false, text = replyText)
                    _followUpState.value = AiFollowUpUiState.Success(replyText)
                } else {
                    _followUpState.value = AiFollowUpUiState.Error("Model returned an empty answer.")
                }
            } catch (e: TimeoutCancellationException) {
                Log.e(TAG, "Follow-up timed out after fallback attempt", e)
                _followUpState.value = AiFollowUpUiState.Error("Request timed out. Please try again.")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Follow-up Q&A failed", e)
                _followUpState.value = AiFollowUpUiState.Error(
                    e.localizedMessage ?: "Failed to get AI Copilot reply."
                )
            }
        }
    }

    private fun parseDiagnosticJson(rawJson: String): AiDiagnosticReport {
        val json = JSONObject(rawJson)
        val healthScore = json.optInt("healthScore", 50).coerceIn(0, 100)
        val severity = json.optString("severity", "Warning").ifBlank { "Warning" }
        val headline = json.optString("headline", "Telemetry analyzed").ifBlank { "Telemetry analyzed" }
        val rootCause = json.optString("rootCause", "").ifBlank { "No root cause details returned." }
        val opticalFinding = json.optString("opticalAndOltFinding", "No optical data available.")
        val routerFinding = json.optString("routerAndWifiFinding", "No GenieACS router telemetry matched.")
        val actionsArray = json.optJSONArray("recommendedActions")
        val actions = buildList {
            if (actionsArray != null) {
                for (i in 0 until actionsArray.length()) {
                    val item = actionsArray.optString(i).trim()
                    if (item.isNotBlank()) add(item)
                }
            }
        }
        val whatsappDraft = json.optString("customerWhatsAppDraft", "")
        val suggestGaming = json.optBoolean("suggestGamingQos", false)
        val suggestReboot = json.optBoolean("suggestRebootRouter", false)
        return AiDiagnosticReport(
            healthScore = healthScore,
            severity = severity,
            headline = headline,
            rootCause = rootCause,
            opticalAndOltFinding = opticalFinding,
            routerAndWifiFinding = routerFinding,
            recommendedActions = actions,
            customerWhatsAppDraft = whatsappDraft,
            suggestGamingQos = suggestGaming,
            suggestRebootRouter = suggestReboot
        )
    }

    private fun buildTelemetryPrompt(target: AiCopilotTarget): String = buildString {
        val c = target.customer
        val onu = target.onu
        val router = target.router
        val outageSnap = target.outageSnapshot

        appendLine("=== TARGET SUMMARY ===")
        appendLine("Label: ${target.title}")
        if (target.subtitle.isNotBlank()) appendLine("Context: ${target.subtitle}")

        appendLine("\n=== CUSTOMER RECORD (customers) ===")
        if (c != null) {
            appendLine("Name: ${c.name}")
            appendLine("User ID: ${c.userId.ifBlank { c.id }}")
            appendLine("Plan: ${c.planType.ifBlank { "N/A" }}")
            appendLine("Account Status: ${c.accountStatus.ifBlank { c.status }}")
            appendLine("Expiry Date: ${c.expiryDate.ifBlank { "N/A" }}")
            appendLine("PPPoE Username: ${c.pppoeUsername.ifBlank { "N/A" }}")
            appendLine("PPPoE Service Name: ${c.pppoeServiceName.ifBlank { "Default" }}")
            appendLine("ONT Serial: ${c.ontSerial.ifBlank { "N/A" }}")
            appendLine("Linked ONU MAC: ${c.onuMac.ifBlank { "N/A" }}")
            appendLine("Stored Customer Rx/Tx/Status: Rx=${c.formattedRxPower}, Tx=${c.formattedTxPower}, PON=${c.ponStatus.ifBlank { "N/A" }}")
            if (c.hasSplitterAssigned) appendLine("FAT/Splitter: ${c.splitterBadgeLabel}")
            appendLine("Customer Gaming/WFH QoS Active: ${c.isGamingQoSActive}")
        } else {
            appendLine("No linked customer profile matched.")
        }

        appendLine("\n=== LIVE OLT TELEMETRY (olt_onus_v2) ===")
        if (onu != null) {
            appendLine("OLT: ${onu.olt.ifBlank { "N/A" }}")
            appendLine("PON Port: ${onu.ponPort.ifBlank { "N/A" }}")
            appendLine("ONU ID: ${onu.onuId.ifBlank { "N/A" }}")
            appendLine("Description: ${onu.displayDescription}")
            appendLine("Status: ${if (onu.isOnline) "Online" else onu.status.ifBlank { "Offline" }}")
            appendLine("MAC: ${onu.normalizedMac}")
            appendLine("Rx Power: ${onu.displayRxPower} (numeric=${onu.rxPowerDbm ?: "N/A"})")
            appendLine("Tx Power: ${onu.displayTxPower} (numeric=${onu.txPowerDbm ?: "N/A"})")
            appendLine("Low Signal Flag (< -25 dBm): ${onu.isLowSignal}")
            appendLine("Loop Detected: ${onu.loopDetected}${if (onu.loopReason.isNotBlank()) " (${onu.loopReason})" else ""}")
            if (onu.macListStatus.isNotBlank()) appendLine("MAC ACL Status: ${onu.macListStatus}")
            appendLine("Last Seen: ${onu.displayLastSeen}")
        } else {
            appendLine("No matching ONU found in olt_onus_v2.")
        }

        appendLine("\n=== LIVE ROUTER TELEMETRY (olt_status_v2/GENIEACS_DEVICES) ===")
        if (router != null) {
            appendLine("Device ID: ${router.displayId}")
            appendLine("Serial: ${router.displaySerial}")
            appendLine("Hardware: ${router.displayManufacturerModel}")
            appendLine("Router Status: ${if (router.isOnline) "Online" else "Offline"} (raw=${router.statusRaw})")
            appendLine("Current PPPoE Username: ${router.displayPppoe}")
            appendLine("Wi-Fi SSID: ${router.displayWifiSsid}")
            appendLine("WAN IP: ${router.displayWanIp}")
            appendLine("MAC: ${router.normalizedMac}")
            appendLine("Last Inform: ${router.lastInform.ifBlank { "N/A" }}")
            appendLine("Gaming/WFH QoS Active: ${router.isGamingQoSActive} (profile=${router.qosProfile.ifBlank { "standard" }})")
            appendLine("Connected Clients Count: ${router.resolvedConnectedCount}")
            if (router.connectedDevices.isNotEmpty()) {
                appendLine("Connected Clients List:")
                router.connectedDevices.take(20).forEachIndexed { idx, client ->
                    val iface = client.interfaceType.ifBlank { "LAN/Wi-Fi" }
                    appendLine("  ${idx + 1}. ${client.displayName} | IP=${client.displayIp} | MAC=${client.normalizedMac} | Iface=$iface")
                }
            }
        } else {
            appendLine("No matching GenieACS ONT router found in GENIEACS_DEVICES.")
        }

        if (outageSnap != null) {
            appendLine("\n=== OLT PON OUTAGE & WEAK SIGNAL WATCHLIST (OUTAGE_ALERTS) ===")
            val matchingOutage = if (onu != null) {
                outageSnap.outages.firstOrNull {
                    it.olt.equals(onu.olt, ignoreCase = true) &&
                        it.ponPort.equals(onu.ponPort, ignoreCase = true)
                }
            } else null
            val matchingWeak = if (onu != null) {
                outageSnap.weakSignals.firstOrNull {
                    (it.hasValidMac && onu.hasValidMac && it.normalizedMac.equals(onu.normalizedMac, ignoreCase = true)) ||
                        (it.olt.equals(onu.olt, ignoreCase = true) && it.ponPort.equals(onu.ponPort, ignoreCase = true) && it.onuId.equals(onu.onuId, ignoreCase = true))
                }
            } else null
            appendLine("Global Mass Outage Active: ${outageSnap.hasOutage}")
            if (matchingOutage != null) {
                appendLine("Customer's PON Port Affected by Outage: ${matchingOutage.portLabel} (${matchingOutage.offlineCount} offline, reason=${matchingOutage.reason})")
            }
            if (matchingWeak != null) {
                appendLine("Customer Listed in Weak Signal Watchlist: Rx=${matchingWeak.displayRxPower}")
            }
        }
    }
}
