package com.oneclick.adminsync.data.model

import com.google.firebase.Timestamp
import java.text.NumberFormat
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.TimeZone

val IST_TIME_ZONE: TimeZone = TimeZone.getTimeZone("Asia/Kolkata")
private val INDIAN_LOCALE: Locale = Locale.Builder().setLanguage("en").setRegion("IN").build()

data class DailyCollectionEntry(
    val key: String,
    val invoiceNo: String,
    val customerName: String,
    val userId: String,
    val mobile: String,
    val amountCollected: Double,
    val totalAmount: Double,
    val pendingBalance: Double,
    val paymentMode: String,
    val isCash: Boolean,
    val utrId: String,
    val promiseDate: String,
    val sourceCollection: String,
    val timeLabelIst: String
)

data class PendingPromiseEntry(
    val id: String,
    val invoiceNo: String,
    val customerName: String,
    val mobile: String,
    val totalAmount: Double,
    val paidAmount: Double,
    val pendingBalance: Double,
    val promiseDate: String,
    val sourceCollection: String
)

data class DailyCollectionSummary(
    val selectedDateKey: String,
    val displayDateIst: String,
    val cashTotal: Double,
    val cashCount: Int,
    val upiTotal: Double,
    val upiCount: Int,
    val pendingBalanceTotal: Double,
    val dayPendingBalance: Double,
    val entries: List<DailyCollectionEntry>,
    val pendingPromises: List<PendingPromiseEntry>,
    val totalMergedDocs: Int
) {
    val grandTotalCollected: Double
        get() = cashTotal + upiTotal
}

object DailyCollectionCalculator {

    private fun istFormat(pattern: String): SimpleDateFormat =
        SimpleDateFormat(pattern, Locale.US).apply {
            timeZone = IST_TIME_ZONE
            isLenient = true
        }

    fun formatInr(amount: Double): String {
        val fmt = NumberFormat.getNumberInstance(INDIAN_LOCALE).apply {
            minimumFractionDigits = 2
            maximumFractionDigits = 2
        }
        return "₹${fmt.format(amount)}"
    }

    fun todayIstDateKey(): String = istFormat("yyyy-MM-dd").format(Date())

    fun yesterdayIstDateKey(): String {
        val cal = Calendar.getInstance(IST_TIME_ZONE).apply {
            add(Calendar.DAY_OF_YEAR, -1)
        }
        return istFormat("yyyy-MM-dd").format(cal.time)
    }

    fun epochMillisToIstDateKey(millis: Long): String {
        val utcCal = Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply {
            timeInMillis = millis
        }
        val istCal = Calendar.getInstance(IST_TIME_ZONE).apply {
            set(Calendar.YEAR, utcCal.get(Calendar.YEAR))
            set(Calendar.MONTH, utcCal.get(Calendar.MONTH))
            set(Calendar.DAY_OF_MONTH, utcCal.get(Calendar.DAY_OF_MONTH))
            set(Calendar.HOUR_OF_DAY, 12)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        return istFormat("yyyy-MM-dd").format(istCal.time)
    }

    fun formatIstDisplayDate(dateKey: String): String {
        val parsed = runCatching { istFormat("yyyy-MM-dd").parse(dateKey) }.getOrNull()
        return if (parsed != null) istFormat("dd MMM yyyy").format(parsed) else dateKey
    }

    fun timestampToIstDateKey(ts: Timestamp?): String {
        if (ts == null || (ts.seconds <= 0L && ts.nanoseconds <= 0)) return ""
        return istFormat("yyyy-MM-dd").format(ts.toDate())
    }

    fun timestampToIstTimeLabel(ts: Timestamp?): String {
        if (ts == null || (ts.seconds <= 0L && ts.nanoseconds <= 0)) return ""
        return istFormat("hh:mm a").format(ts.toDate())
    }

    fun parseDateStringToIstDateKey(raw: String): String {
        val trimmed = raw.trim()
        if (trimmed.isBlank()) return ""

        // Fast-path ISO yyyy-MM-dd prefix (e.g. "2027-01-02" or "2027-01-02T09:15:00Z")
        if (trimmed.length >= 10 && Regex("""^\d{4}-\d{2}-\d{2}""").containsMatchIn(trimmed)) {
            if (trimmed.contains("T") && (trimmed.endsWith("Z") || trimmed.contains("+"))) {
                val isoFormats = listOf(
                    "yyyy-MM-dd'T'HH:mm:ss.SSS'Z'",
                    "yyyy-MM-dd'T'HH:mm:ss'Z'",
                    "yyyy-MM-dd'T'HH:mm:ssXXX",
                    "yyyy-MM-dd'T'HH:mm:ss.SSSXXX"
                )
                for (fmt in isoFormats) {
                    val sdf = SimpleDateFormat(fmt, Locale.US).apply {
                        if (fmt.endsWith("'Z'")) timeZone = TimeZone.getTimeZone("UTC")
                        isLenient = true
                    }
                    val dt = runCatching { sdf.parse(trimmed) }.getOrNull()
                    if (dt != null) return istFormat("yyyy-MM-dd").format(dt)
                }
            }
            return trimmed.substring(0, 10)
        }

        val candidates = listOf(
            "dd MMM yyyy, hh:mm a",
            "dd MMM yyyy",
            "dd-MMM-yyyy",
            "dd/MM/yyyy",
            "dd-MM-yyyy",
            "yyyy/MM/dd",
            "MMM dd, yyyy"
        )
        for (pattern in candidates) {
            val dt = runCatching { istFormat(pattern).parse(trimmed) }.getOrNull()
            if (dt != null) return istFormat("yyyy-MM-dd").format(dt)
        }
        return ""
    }

    fun resolveItemIstDateKey(item: BillingLedgerItem): String {
        val fromTs = timestampToIstDateKey(item.timestamp)
        if (fromTs.isNotBlank()) return fromTs
        val fromAct = parseDateStringToIstDateKey(item.activationDate)
        if (fromAct.isNotBlank()) return fromAct
        return ""
    }

    fun isCashMode(mode: String): Boolean {
        val m = mode.trim().lowercase(Locale.ROOT)
        if (m.isBlank()) return true
        return m.contains("cash") || m == "cod" || m.contains("hand") || m.contains("counter")
    }

    fun isUpiOrOnlineMode(mode: String): Boolean {
        if (isCashMode(mode)) return false
        return true
    }

    fun normalizeModeLabel(mode: String): String {
        val m = mode.trim()
        return when {
            m.isBlank() -> "Cash"
            isCashMode(m) -> "Cash"
            m.equals("upi", ignoreCase = true) -> "UPI"
            else -> m
        }
    }

    /**
     * Merges and deduplicates records from billing_ledger, extra_bills, and extra_customer_bills
     * (preferring billing_ledger on matching invoiceNumber/invoiceNo).
     */
    fun mergeAndDeduplicate(items: List<BillingLedgerItem>): List<BillingLedgerItem> {
        val dedup = LinkedHashMap<String, BillingLedgerItem>()
        items
            .filterNot { it.deletedByAdmin }
            .sortedWith(
                compareBy<BillingLedgerItem> {
                    when (it.sourceCollection) {
                        "billing_ledger" -> 0
                        "extra_bills" -> 1
                        else -> 2
                    }
                }
                    .thenByDescending { it.timestamp.seconds }
                    .thenByDescending { it.timestamp.nanoseconds }
            )
            .forEach { item ->
                val invKey = item.invoiceNo.trim().uppercase(Locale.ROOT)
                val key = if (invKey.isNotBlank()) "INV:$invKey" else "${item.sourceCollection}_${item.id}"
                dedup.putIfAbsent(key, item)
            }
        return dedup.values.toList()
    }

    fun mergeLedgerAndTransactions(
        ledgerItems: List<BillingLedgerItem>,
        extraBillTransactions: List<TransactionItem>
    ): List<BillingLedgerItem> {
        val converted = extraBillTransactions.map { tx ->
            val rawStatus = tx.paymentStatus.ifBlank { tx.status }.trim()
            val statusLower = rawStatus.lowercase(Locale.ROOT)
            val looksPaid = statusLower == "paid" || statusLower == "success" || statusLower == "completed"
            val resolvedPaid = when {
                tx.paidAmount > 0.0 -> tx.paidAmount
                looksPaid && tx.amount > 0.0 && tx.pendingBalance <= 0.0 -> tx.amount
                else -> 0.0
            }
            val resolvedPending = if (tx.pendingBalance > 0.0) {
                tx.pendingBalance
            } else if (looksPaid) {
                0.0
            } else {
                (tx.amount - resolvedPaid).coerceAtLeast(0.0)
            }
            val mode = tx.paymentMethod.ifBlank { tx.gateway }.ifBlank { "Cash" }
            val history = if (resolvedPaid > 0.0) {
                listOf(
                    PaymentInstallment(
                        id = "tx_${tx.collection}_${tx.id}",
                        amount = resolvedPaid,
                        paymentMode = mode,
                        utrId = tx.utrId,
                        date = tx.serviceStartDate,
                        timestamp = tx.timestamp
                    )
                )
            } else {
                emptyList()
            }
            BillingLedgerItem(
                id = tx.id,
                invoiceNo = tx.invoiceNo,
                userId = tx.userId,
                customerName = tx.customerName.ifBlank { "Customer" },
                mobile = tx.mobileNumber,
                address = tx.customerAddress,
                planSpeed = tx.planType.ifBlank { "Broadband" },
                baseMonths = tx.baseMonths.coerceAtLeast(1),
                extraFreeMonths = tx.extraFreeMonths.coerceAtLeast(0),
                totalValidityDays = tx.inferValidityDays().coerceAtLeast(30),
                totalAmount = tx.amount,
                paidAmount = resolvedPaid,
                pendingBalance = resolvedPending,
                paymentMode = mode,
                status = rawStatus.ifBlank { if (resolvedPending <= 0.0 && resolvedPaid > 0.0) "Paid" else "Pending" },
                promiseDate = tx.promiseDate,
                activationDate = tx.serviceStartDate,
                expiryDate = tx.serviceEndDate,
                paymentHistory = history,
                timestamp = tx.timestamp,
                adminSeen = tx.adminSeen,
                deletedByAdmin = tx.deletedByAdmin,
                sourceCollection = tx.collection.ifBlank { "extra_bills" }
            )
        }
        return mergeAndDeduplicate(ledgerItems + converted)
    }

    /**
     * Exact Cash vs UPI vs Pending Balance calculation strictly in IST (Asia/Kolkata).
     * Sums only actual collected amounts (`paidAmount`/`amountPaid`, or `totalAmount` when PAID).
     */
    fun computeDailySummary(
        allItems: List<BillingLedgerItem>,
        selectedDateKey: String
    ): DailyCollectionSummary {
        val merged = mergeAndDeduplicate(allItems)
        var cashTotal = 0.0
        var cashCount = 0
        var upiTotal = 0.0
        var upiCount = 0
        var pendingBalanceTotal = 0.0
        var dayPendingBalance = 0.0

        val entries = mutableListOf<DailyCollectionEntry>()
        val pendingPromises = mutableListOf<PendingPromiseEntry>()

        for (item in merged) {
            val itemDateKey = resolveItemIstDateKey(item)

            // Collect unpaid / partial balances separately (NEVER mixed into Cash/UPI totals)
            if (item.pendingBalance > 0.0) {
                pendingBalanceTotal += item.pendingBalance
                if (itemDateKey == selectedDateKey) {
                    dayPendingBalance += item.pendingBalance
                }
                pendingPromises.add(
                    PendingPromiseEntry(
                        id = "${item.sourceCollection}_${item.id}",
                        invoiceNo = item.displayInvoiceNo,
                        customerName = item.customerName.ifBlank { "Customer" },
                        mobile = item.mobile,
                        totalAmount = item.totalAmount,
                        paidAmount = item.paidAmount,
                        pendingBalance = item.pendingBalance,
                        promiseDate = item.promiseDate,
                        sourceCollection = item.sourceCollection
                    )
                )
            }

            if (item.paymentHistory.isNotEmpty()) {
                item.paymentHistory.forEachIndexed { idx, inst ->
                    if (inst.amount <= 0.0) return@forEachIndexed
                    val instDateKey = timestampToIstDateKey(inst.timestamp)
                        .ifBlank { parseDateStringToIstDateKey(inst.date) }
                        .ifBlank { itemDateKey }
                    if (instDateKey != selectedDateKey) return@forEachIndexed

                    val modeLabel = normalizeModeLabel(inst.paymentMode.ifBlank { item.paymentMode })
                    val isCash = isCashMode(modeLabel)
                    if (isCash) {
                        cashTotal += inst.amount
                        cashCount++
                    } else {
                        upiTotal += inst.amount
                        upiCount++
                    }
                    entries.add(
                        DailyCollectionEntry(
                            key = "${item.sourceCollection}_${item.id}_inst_${idx}_${inst.id}",
                            invoiceNo = item.displayInvoiceNo,
                            customerName = item.customerName.ifBlank { "Customer" },
                            userId = item.userId,
                            mobile = item.mobile,
                            amountCollected = inst.amount,
                            totalAmount = item.totalAmount,
                            pendingBalance = item.pendingBalance,
                            paymentMode = modeLabel,
                            isCash = isCash,
                            utrId = inst.utrId,
                            promiseDate = item.promiseDate,
                            sourceCollection = item.sourceCollection,
                            timeLabelIst = timestampToIstTimeLabel(inst.timestamp)
                                .ifBlank { timestampToIstTimeLabel(item.timestamp) }
                        )
                    )
                }
            } else if (itemDateKey == selectedDateKey) {
                val statusUpper = item.status.trim().uppercase(Locale.ROOT)
                val looksPaid = statusUpper == "PAID" || statusUpper == "SUCCESS" || statusUpper == "COMPLETED"
                val collected = when {
                    item.paidAmount > 0.0 -> item.paidAmount
                    looksPaid && item.totalAmount > 0.0 -> item.totalAmount
                    else -> 0.0
                }
                if (collected > 0.0) {
                    val modeLabel = normalizeModeLabel(item.paymentMode)
                    val isCash = isCashMode(modeLabel)
                    if (isCash) {
                        cashTotal += collected
                        cashCount++
                    } else {
                        upiTotal += collected
                        upiCount++
                    }
                    entries.add(
                        DailyCollectionEntry(
                            key = "${item.sourceCollection}_${item.id}_bill",
                            invoiceNo = item.displayInvoiceNo,
                            customerName = item.customerName.ifBlank { "Customer" },
                            userId = item.userId,
                            mobile = item.mobile,
                            amountCollected = collected,
                            totalAmount = item.totalAmount,
                            pendingBalance = item.pendingBalance,
                            paymentMode = modeLabel,
                            isCash = isCash,
                            utrId = "",
                            promiseDate = item.promiseDate,
                            sourceCollection = item.sourceCollection,
                            timeLabelIst = timestampToIstTimeLabel(item.timestamp)
                        )
                    )
                }
            }
        }

        val sortedPending = pendingPromises.sortedWith(
            compareBy<PendingPromiseEntry> { it.promiseDate.ifBlank { "9999-99-99" } }
                .thenByDescending { it.pendingBalance }
        )

        return DailyCollectionSummary(
            selectedDateKey = selectedDateKey,
            displayDateIst = formatIstDisplayDate(selectedDateKey),
            cashTotal = cashTotal,
            cashCount = cashCount,
            upiTotal = upiTotal,
            upiCount = upiCount,
            pendingBalanceTotal = pendingBalanceTotal,
            dayPendingBalance = dayPendingBalance,
            entries = entries,
            pendingPromises = sortedPending,
            totalMergedDocs = merged.size
        )
    }

    fun buildWhatsAppDailyClosingSummary(summary: DailyCollectionSummary): String {
        val sb = StringBuilder()
        sb.appendLine("*ONECLICK INTERNET BROADBAND SERVICES*")
        sb.appendLine("*Daily Cash & UPI Closing Summary (Hisab-Kitab)*")
        sb.appendLine("Date (IST): ${summary.displayDateIst}")
        sb.appendLine("--------------------------------")
        sb.appendLine("Cash Total (${summary.cashCount}): ${formatInr(summary.cashTotal)}")
        sb.appendLine("UPI / Online (${summary.upiCount}): ${formatInr(summary.upiTotal)}")
        sb.appendLine("*Grand Total Collected: ${formatInr(summary.grandTotalCollected)}*")
        sb.appendLine("Pending Balance Due: ${formatInr(summary.pendingBalanceTotal)}")
        sb.appendLine("--------------------------------")

        if (summary.entries.isNotEmpty()) {
            sb.appendLine("*Itemized Receipts (${summary.entries.size}):*")
            summary.entries.forEachIndexed { idx, entry ->
                val modeTag = if (entry.isCash) "CASH" else entry.paymentMode.uppercase(Locale.ROOT)
                val utrPart = if (entry.utrId.isNotBlank()) " | Ref: ${entry.utrId}" else ""
                val balPart = if (entry.pendingBalance > 0.0) " | Due: ${formatInr(entry.pendingBalance)}" else ""
                val timePart = if (entry.timeLabelIst.isNotBlank()) " (${entry.timeLabelIst})" else ""
                sb.appendLine("${idx + 1}. ${entry.customerName} [${entry.invoiceNo}]")
                sb.appendLine("   $modeTag: ${formatInr(entry.amountCollected)}$timePart$utrPart$balPart")
            }
        } else {
            sb.appendLine("*Itemized Receipts:* None recorded for ${summary.displayDateIst}")
        }

        if (summary.pendingPromises.isNotEmpty()) {
            sb.appendLine()
            sb.appendLine("*Pending Promises (${summary.pendingPromises.size}):*")
            summary.pendingPromises.take(25).forEachIndexed { idx, p ->
                val dueDate = if (p.promiseDate.isNotBlank()) "Promise: ${p.promiseDate}" else "Promise: Not set"
                sb.appendLine("${idx + 1}. ${p.customerName} [${p.invoiceNo}] - Due ${formatInr(p.pendingBalance)} ($dueDate)")
            }
            if (summary.pendingPromises.size > 25) {
                sb.appendLine("...and ${summary.pendingPromises.size - 25} more pending account(s).")
            }
        }

        sb.appendLine()
        sb.appendLine("Shared via OneClickAdmin_Sync (IST)")
        return sb.toString().trim()
    }
}
