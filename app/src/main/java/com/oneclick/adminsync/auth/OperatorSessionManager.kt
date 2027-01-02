package com.oneclick.adminsync.auth

import android.content.Context
import android.os.Build
import android.provider.Settings
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.ListenerRegistration
import com.google.firebase.firestore.MetadataChanges
import com.google.firebase.firestore.SetOptions
import com.oneclick.adminsync.notifications.AdminAlertMessagingService
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withTimeoutOrNull
import java.security.KeyStore
import java.security.MessageDigest
import java.util.Locale
import java.util.UUID
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Enforces strict Single-Device Session Protection for OneClickAdmin_Sync.
 *
 * - Keeps operator login state and UUID sessionId strictly private to this device
 *   (excluded from cloud backup/device transfer and encrypted via Android Keystore AES-GCM).
 * - Syncs active sessionId to (default) Firestore DB at:
 *   `app_config/operator_auth.activeAdminAppSessionId`.
 * - Automatically signs out any older device in real time when a new login occurs elsewhere,
 *   while keeping the active phone logged in across app restarts and payment flows.
 */
object OperatorSessionManager {
    private const val PREFS_NAME = "oneclick_operator_prefs"
    private const val SECURE_PREFS_NAME = "oneclick_secure_session_prefs"
    private const val KEY_IS_LOGGED_IN = "is_logged_in"
    private const val KEY_OPERATOR_ID = "operator_id"
    private const val KEY_SESSION_ID_ENC = "active_admin_session_id_enc"
    private const val KEY_SESSION_ID_FALLBACK = "active_admin_session_id"
    private const val KEY_SERVER_TOKEN_ENC = "server_session_token_enc"
    private const val KEY_DEVICE_ID_ENC = "trusted_device_id_enc"
    private const val KEY_DEVICE_ID_FALLBACK = "trusted_device_id"
    private const val KEYSTORE_ALIAS = "oneclick_admin_session_aes_key"
    private const val KEYSTORE_PROVIDER = "AndroidKeyStore"
    private const val AES_GCM_TRANSFORMATION = "AES/GCM/NoPadding"
    private const val GCM_TAG_LENGTH_BITS = 128

    @Volatile
    private var inMemoryServerToken: String? = null

    @Volatile
    private var cachedDeviceId: String? = null

    private const val CONFIG_COLLECTION = "app_config"
    private const val OPERATOR_AUTH_DOC = "operator_auth"
    private const val REVOCATIONS_COLLECTION = "operator_session_revocations"
    private const val KEY_LOGIN_TIMESTAMP_MS = "login_timestamp_ms"
    const val FIRESTORE_ACTIVE_SESSION_FIELD = "activeSessionId"
    const val FIRESTORE_SESSION_FIELD = "activeAdminAppSessionId"
    private const val FIRESTORE_SESSION_UPDATED_AT = "activeAdminSessionUpdatedAt"
    private const val FIRESTORE_SESSION_UPDATED_AT_MS = "activeAdminSessionUpdatedAtMs"
    const val SIGNED_IN_ELSEWHERE_MESSAGE = "Signed in on another device"

    fun generateSessionId(): String = UUID.randomUUID().toString()

    /**
     * Returns a persistent hardware-backed device identifier encrypted with Android Keystore AES-GCM.
     * Intentionally retained across logouts so this phone keeps its trusted-device identity.
     */
    fun getOrCreatePersistentDeviceId(context: Context): String {
        cachedDeviceId?.takeIf { it.isNotBlank() }?.let { return it }
        val appCtx = context.applicationContext
        val securePrefs = appCtx.getSharedPreferences(SECURE_PREFS_NAME, Context.MODE_PRIVATE)

        val encrypted = securePrefs.getString(KEY_DEVICE_ID_ENC, null)
        if (!encrypted.isNullOrBlank()) {
            val decrypted = decryptWithKeystore(encrypted)
            if (!decrypted.isNullOrBlank()) {
                cachedDeviceId = decrypted
                return decrypted
            }
        }
        val legacyFallback = securePrefs.getString(KEY_DEVICE_ID_FALLBACK, null)
        if (!legacyFallback.isNullOrBlank()) {
            cachedDeviceId = legacyFallback
            return legacyFallback
        }

        val androidId = runCatching {
            Settings.Secure.getString(appCtx.contentResolver, Settings.Secure.ANDROID_ID)
        }.getOrNull()?.trim().orEmpty()
        val seed = buildString {
            append(appCtx.packageName)
            append("|")
            append(Build.MANUFACTURER.orEmpty())
            append("|")
            append(Build.MODEL.orEmpty())
            append("|")
            append(if (androidId.isNotBlank()) androidId else UUID.randomUUID().toString())
        }
        val hashHex = runCatching {
            val digest = MessageDigest.getInstance("SHA-256").digest(seed.toByteArray(Charsets.UTF_8))
            digest.joinToString("") { "%02x".format(it) }.take(24)
        }.getOrElse {
            UUID.randomUUID().toString().replace("-", "").take(24)
        }
        val newDeviceId = "dev-$hashHex"

        val encNew = encryptWithKeystore(newDeviceId)
        securePrefs.edit().apply {
            if (!encNew.isNullOrBlank()) {
                putString(KEY_DEVICE_ID_ENC, encNew)
                remove(KEY_DEVICE_ID_FALLBACK)
            } else {
                putString(KEY_DEVICE_ID_FALLBACK, newDeviceId)
            }
        }.apply()

        cachedDeviceId = newDeviceId
        return newDeviceId
    }

    /**
     * Human-readable hardware device name formatted from `Build.MANUFACTURER + " " + Build.MODEL`.
     */
    fun getDeviceDisplayName(): String {
        val manufacturer = Build.MANUFACTURER.orEmpty().trim()
        val model = Build.MODEL.orEmpty().trim()
        val raw = when {
            manufacturer.isBlank() && model.isBlank() -> "Android Device"
            model.startsWith(manufacturer, ignoreCase = true) -> model
            else -> "$manufacturer $model".trim()
        }
        return raw.replaceFirstChar { ch ->
            if (ch.isLowerCase()) ch.titlecase(Locale.getDefault()) else ch.toString()
        }
    }

    fun isLoggedIn(context: Context): Boolean {
        val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        return prefs.getBoolean(KEY_IS_LOGGED_IN, false)
    }

    fun getLocalOperatorId(context: Context): String {
        val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        return prefs.getString(KEY_OPERATOR_ID, "oneclicknet").orEmpty().trim().ifBlank { "oneclicknet" }
    }

    fun getActiveSessionId(context: Context): String? = getLocalSessionId(context)

    fun getLocalSessionId(context: Context): String? {
        val appCtx = context.applicationContext
        val securePrefs = appCtx.getSharedPreferences(SECURE_PREFS_NAME, Context.MODE_PRIVATE)
        val encrypted = securePrefs.getString(KEY_SESSION_ID_ENC, null)
        if (!encrypted.isNullOrBlank()) {
            val decrypted = decryptWithKeystore(encrypted)
            if (!decrypted.isNullOrBlank()) return decrypted
        }
        val legacyFallback = securePrefs.getString(KEY_SESSION_ID_FALLBACK, null)
        return legacyFallback?.takeIf { it.isNotBlank() }
    }

    fun saveServerSessionToken(context: Context, token: String?) {
        val cleanToken = token?.trim().orEmpty()
        inMemoryServerToken = cleanToken.ifBlank { null }
        val securePrefs = context.applicationContext.getSharedPreferences(SECURE_PREFS_NAME, Context.MODE_PRIVATE)
        if (cleanToken.isBlank()) {
            securePrefs.edit().remove(KEY_SERVER_TOKEN_ENC).apply()
            return
        }
        val encrypted = encryptWithKeystore(cleanToken)
        if (!encrypted.isNullOrBlank()) {
            securePrefs.edit().putString(KEY_SERVER_TOKEN_ENC, encrypted).apply()
        } else {
            // Never persist raw bearer tokens in plaintext if Keystore is unavailable.
            securePrefs.edit().remove(KEY_SERVER_TOKEN_ENC).apply()
        }
    }

    fun getServerSessionToken(context: Context): String? {
        inMemoryServerToken?.takeIf { it.isNotBlank() }?.let { return it }
        val securePrefs = context.applicationContext.getSharedPreferences(SECURE_PREFS_NAME, Context.MODE_PRIVATE)
        val encrypted = securePrefs.getString(KEY_SERVER_TOKEN_ENC, null)
        if (!encrypted.isNullOrBlank()) {
            val decrypted = decryptWithKeystore(encrypted)
            if (!decrypted.isNullOrBlank()) {
                inMemoryServerToken = decrypted
                return decrypted
            }
        }
        return null
    }

    fun saveLocalSession(context: Context, operatorId: String, sessionId: String) {
        val appCtx = context.applicationContext
        val cleanOperatorId = operatorId.trim().lowercase().ifBlank { "oneclicknet" }
        val cleanSessionId = sessionId.trim()

        val securePrefs = appCtx.getSharedPreferences(SECURE_PREFS_NAME, Context.MODE_PRIVATE)
        val encrypted = encryptWithKeystore(cleanSessionId)
        securePrefs.edit().apply {
            if (!encrypted.isNullOrBlank()) {
                putString(KEY_SESSION_ID_ENC, encrypted)
                remove(KEY_SESSION_ID_FALLBACK)
            } else {
                // Graceful fallback only if device Keystore is unavailable
                putString(KEY_SESSION_ID_FALLBACK, cleanSessionId)
            }
        }.apply()

        val prefs = appCtx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit()
            .putBoolean(KEY_IS_LOGGED_IN, true)
            .putString(KEY_OPERATOR_ID, cleanOperatorId)
            .putLong(KEY_LOGIN_TIMESTAMP_MS, System.currentTimeMillis())
            .apply()
    }

    fun clearLocalSession(context: Context) {
        val appCtx = context.applicationContext
        inMemoryServerToken = null
        val securePrefs = appCtx.getSharedPreferences(SECURE_PREFS_NAME, Context.MODE_PRIVATE)
        securePrefs.edit()
            .remove(KEY_SESSION_ID_ENC)
            .remove(KEY_SESSION_ID_FALLBACK)
            .remove(KEY_SERVER_TOKEN_ENC)
            .apply()

        val prefs = appCtx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit()
            .putBoolean(KEY_IS_LOGGED_IN, false)
            .remove(KEY_OPERATOR_ID)
            .remove(KEY_LOGIN_TIMESTAMP_MS)
            .apply()
        AdminAlertMessagingService.cleanupFcmTokenOnLogout(appCtx)
    }

    /**
     * Persists the server-issued operator session token (Keystore AES-GCM encrypted) and sessionId
     * privately on this device, and syncs `activeAdminAppSessionId` to Firestore for single-device protection.
     */
    suspend fun registerNewLoginSession(
        context: Context,
        operatorId: String,
        serverToken: String? = null,
        serverSessionId: String? = null
    ): String {
        val sessionId = serverSessionId?.trim()?.takeIf { it.isNotBlank() } ?: generateSessionId()
        saveServerSessionToken(context, serverToken)
        saveLocalSession(context, operatorId, sessionId)

        withTimeoutOrNull(5000L) {
            try {
                val payload = mapOf(
                    FIRESTORE_ACTIVE_SESSION_FIELD to sessionId,
                    FIRESTORE_SESSION_FIELD to sessionId,
                    FIRESTORE_SESSION_UPDATED_AT to FieldValue.serverTimestamp(),
                    FIRESTORE_SESSION_UPDATED_AT_MS to System.currentTimeMillis()
                )
                FirebaseFirestore.getInstance()
                    .collection(CONFIG_COLLECTION)
                    .document(OPERATOR_AUTH_DOC)
                    .set(payload, SetOptions.merge())
                    .await()
            } catch (_: Exception) {
                // Keep session locally active if momentarily offline; sync will verify once online.
            }
        }
        return sessionId
    }

    /**
     * Clears the remote session ONLY if it still matches this device's local sessionId,
     * ensuring logging out an old device can never sign out a newer active phone.
     */
    suspend fun signOutSafely(context: Context) {
        val localId = getLocalSessionId(context)
        clearLocalSession(context)
        if (localId.isNullOrBlank()) return

        withTimeoutOrNull(4000L) {
            try {
                val docRef = FirebaseFirestore.getInstance()
                    .collection(CONFIG_COLLECTION)
                    .document(OPERATOR_AUTH_DOC)
                val snap = docRef.get().await()
                val remoteId = snap.getString(FIRESTORE_ACTIVE_SESSION_FIELD)?.trim()?.takeIf { it.isNotBlank() }
                    ?: snap.getString(FIRESTORE_SESSION_FIELD)?.trim().orEmpty()
                if (remoteId == localId) {
                    docRef.set(
                        mapOf(
                            FIRESTORE_ACTIVE_SESSION_FIELD to "",
                            FIRESTORE_SESSION_FIELD to "",
                            FIRESTORE_SESSION_UPDATED_AT to FieldValue.serverTimestamp(),
                            FIRESTORE_SESSION_UPDATED_AT_MS to System.currentTimeMillis()
                        ),
                        SetOptions.merge()
                    ).await()
                }
            } catch (_: Exception) {
                // Local session is already cleared.
            }
        }
    }

    /**
     * Listens in real time to `app_config/operator_auth.activeAdminAppSessionId`.
     * - If the device upgraded from an older build without a local sessionId, it adopts a fresh
     *   UUID only when Firestore does not already hold an active session; otherwise it signs out.
     * - If Firestore holds a different non-blank sessionId, immediately invokes [onSessionRevoked].
     */
    fun observeSingleDeviceSession(
        context: Context,
        onSessionRevoked: () -> Unit
    ): ListenerRegistration {
        val appCtx = context.applicationContext
        val docRef = FirebaseFirestore.getInstance()
            .collection(CONFIG_COLLECTION)
            .document(OPERATOR_AUTH_DOC)

        return docRef.addSnapshotListener(MetadataChanges.INCLUDE) { snap, error ->
            if (error != null || snap == null || !snap.exists()) return@addSnapshotListener
            if (snap.metadata.hasPendingWrites()) return@addSnapshotListener
            if (!isLoggedIn(appCtx)) return@addSnapshotListener

            val remoteSessionId = snap.getString(FIRESTORE_ACTIVE_SESSION_FIELD)?.trim()?.takeIf { it.isNotBlank() }
                ?: snap.getString(FIRESTORE_SESSION_FIELD)?.trim().orEmpty()
            val localSessionId = getLocalSessionId(appCtx)?.trim().orEmpty()

            if (localSessionId.isBlank()) {
                if (remoteSessionId.isBlank()) {
                    // Legacy pre-upgrade session: seamlessly bootstrap a unique sessionId for this phone
                    val prefs = appCtx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                    val operatorId = prefs.getString(KEY_OPERATOR_ID, "oneclicknet") ?: "oneclicknet"
                    val newId = generateSessionId()
                    saveLocalSession(appCtx, operatorId, newId)
                    docRef.set(
                        mapOf(
                            FIRESTORE_ACTIVE_SESSION_FIELD to newId,
                            FIRESTORE_SESSION_FIELD to newId,
                            FIRESTORE_SESSION_UPDATED_AT to FieldValue.serverTimestamp(),
                            FIRESTORE_SESSION_UPDATED_AT_MS to System.currentTimeMillis()
                        ),
                        SetOptions.merge()
                    )
                } else {
                    // Another phone already holds the active session
                    clearLocalSession(appCtx)
                    onSessionRevoked()
                }
                return@addSnapshotListener
            }

            if (remoteSessionId.isNotBlank() && remoteSessionId != localSessionId) {
                // New login detected on another device -> sign out this older session automatically
                clearLocalSession(appCtx)
                onSessionRevoked()
            }
        }
    }

    /**
     * Listens in real time to server-issued `operator_session_revocations/{operatorId}`.
     * Immediately clears local session and FCM tokens when an operator session is revoked.
     */
    fun observeOperatorSessionRevocations(
        context: Context,
        onSessionRevoked: (reason: String) -> Unit
    ): ListenerRegistration {
        val appCtx = context.applicationContext
        val operatorId = getLocalOperatorId(appCtx).lowercase()
        val revRef = FirebaseFirestore.getInstance()
            .collection(REVOCATIONS_COLLECTION)
            .document(operatorId)

        return revRef.addSnapshotListener(MetadataChanges.INCLUDE) { snap, error ->
            if (error != null || snap == null || !snap.exists()) return@addSnapshotListener
            if (!isLoggedIn(appCtx)) return@addSnapshotListener

            val revoked = snap.getBoolean("revoked") ?: false
            val revokedAtMs = (snap.get("revokedAtMs") as? Number)?.toLong() ?: 0L
            val loginAtMs = appCtx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .getLong(KEY_LOGIN_TIMESTAMP_MS, 0L)
            val rawReason = snap.getString("reason")?.trim().orEmpty()
            val reason = when {
                rawReason.isBlank() ||
                    rawReason.contains("another device", ignoreCase = true) ||
                    rawReason.contains("new login", ignoreCase = true) -> SIGNED_IN_ELSEWHERE_MESSAGE
                else -> rawReason
            }

            val isRevokedAfterLogin = (revokedAtMs > 0L && (loginAtMs == 0L || revokedAtMs >= loginAtMs))
            if (revoked || isRevokedAfterLogin) {
                clearLocalSession(appCtx)
                onSessionRevoked(reason)
            }
        }
    }

    private fun getOrCreateKeystoreSecretKey(): SecretKey? {
        return try {
            val keyStore = KeyStore.getInstance(KEYSTORE_PROVIDER).apply { load(null) }
            val existing = keyStore.getKey(KEYSTORE_ALIAS, null) as? SecretKey
            if (existing != null) return existing

            val keyGen = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, KEYSTORE_PROVIDER)
            val spec = KeyGenParameterSpec.Builder(
                KEYSTORE_ALIAS,
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
            )
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build()
            keyGen.init(spec)
            keyGen.generateKey()
        } catch (_: Exception) {
            null
        }
    }

    private fun encryptWithKeystore(plaintext: String): String? {
        return try {
            val key = getOrCreateKeystoreSecretKey() ?: return null
            val cipher = Cipher.getInstance(AES_GCM_TRANSFORMATION)
            cipher.init(Cipher.ENCRYPT_MODE, key)
            val iv = cipher.iv
            val ciphertext = cipher.doFinal(plaintext.toByteArray(Charsets.UTF_8))
            val combined = ByteArray(iv.size + ciphertext.size)
            System.arraycopy(iv, 0, combined, 0, iv.size)
            System.arraycopy(ciphertext, 0, combined, iv.size, ciphertext.size)
            Base64.encodeToString(combined, Base64.NO_WRAP)
        } catch (_: Exception) {
            null
        }
    }

    private fun decryptWithKeystore(encoded: String): String? {
        return try {
            val key = getOrCreateKeystoreSecretKey() ?: return null
            val combined = Base64.decode(encoded, Base64.NO_WRAP)
            if (combined.size <= 12) return null
            val iv = combined.copyOfRange(0, 12)
            val ciphertext = combined.copyOfRange(12, combined.size)
            val cipher = Cipher.getInstance(AES_GCM_TRANSFORMATION)
            cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(GCM_TAG_LENGTH_BITS, iv))
            val plainBytes = cipher.doFinal(ciphertext)
            String(plainBytes, Charsets.UTF_8)
        } catch (_: Exception) {
            null
        }
    }
}
