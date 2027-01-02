package com.oneclick.adminsync.data.model

import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale

data class BroadbandPlanOption(
    val id: String,
    val name: String,
    val speed: String,
    val validityDays: Int,
    val amount: Double,
    val active: Boolean = true
) {
    val durationLabel: String
        get() = when (validityDays) {
            30 -> "1 Month (30 Days)"
            180 -> "6 Months (180 Days)"
            365 -> "12 Months (365 Days)"
            730 -> "24 Months (730 Days)"
            else -> "$validityDays Days"
        }

    val speedAndValidityLabel: String
        get() = when {
            speed.isNotBlank() && validityDays > 0 -> "$speed • $validityDays Days"
            validityDays > 0 -> "$validityDays Days Validity"
            speed.isNotBlank() -> speed
            else -> "One-Time"
        }

    val dropdownLabel: String
        get() {
            val formattedAmt = if (amount % 1.0 == 0.0) {
                amount.toLong().toString()
            } else {
                String.format(Locale.US, "%.2f", amount)
            }
            return "$name ($speed • $validityDays Days) — ₹$formattedAmt"
        }
}

object BroadbandPlanCatalog {
    const val ISO_DATE_PATTERN = "yyyy-MM-dd"
    const val DISPLAY_DATE_PATTERN = "dd MMM yyyy"

    val PAYMENT_MODES: List<String> = listOf(
        "UPI",
        "Cash",
        "NetBanking",
        "Debit Card",
        "Credit Card"
    )

    val TARIFF_SPEED_OPTIONS: List<String> = listOf(
        "20 Mbps",
        "30 Mbps",
        "40 Mbps",
        "50 Mbps",
        "100 Mbps",
        "150 Mbps",
        "200 Mbps",
        "300 Mbps",
        "500 Mbps",
        "1 Gbps"
    )

    val BASE_DURATION_MONTHS: List<Int> = listOf(
        1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11, 12, 24
    )

    val EXTRA_FREE_MONTHS: List<Int> = (0..12).toList()

    /**
     * Official OneClick Internet Broadband tariff matrix (₹ all-inclusive).
     * Speeds 20/30/40 Mbps and intermediate month counts (2,4,5,7-11) are left open
     * for manual rate entry / custom discounts.
     */
    val TARIFF_RATE_MATRIX: Map<String, Map<Int, Int>> = linkedMapOf(
        "50 Mbps" to mapOf(1 to 500, 3 to 1500, 6 to 2800, 12 to 5000, 24 to 9120),
        "100 Mbps" to mapOf(1 to 600, 3 to 1800, 6 to 3300, 12 to 6000, 24 to 11400),
        "150 Mbps" to mapOf(1 to 700, 3 to 2100, 6 to 3900, 12 to 7200, 24 to 13680),
        "200 Mbps" to mapOf(1 to 1000, 3 to 3000, 6 to 5550, 12 to 10200, 24 to 19380),
        "300 Mbps" to mapOf(1 to 1400, 3 to 4200, 6 to 7800, 12 to 14400, 24 to 27360),
        "500 Mbps" to mapOf(1 to 2500, 3 to 7500, 6 to 14100, 12 to 26400, 24 to 50160),
        "1 Gbps" to mapOf(1 to 3600, 3 to 10800, 6 to 19800, 12 to 36040, 24 to 68476)
    )

    fun lookupTariffAmount(speed: String, baseMonths: Int): Int? {
        val normalized = speed.trim().replace(Regex("\\s+"), " ")
        val entry = TARIFF_RATE_MATRIX.entries.firstOrNull {
            it.key.equals(normalized, ignoreCase = true)
        } ?: return null
        return entry.value[baseMonths]
    }

    fun calculateMonthsToDays(months: Int): Int = when {
        months <= 0 -> 0
        months == 12 -> 365
        months == 24 -> 730
        else -> months * 30
    }

    fun calculateTotalValidityDays(baseMonths: Int, extraFreeMonths: Int): Int =
        calculateMonthsToDays(baseMonths.coerceAtLeast(0)) +
            calculateMonthsToDays(extraFreeMonths.coerceAtLeast(0))

    fun formatMonthLabel(months: Int): String =
        if (months == 1) "1 Month" else "$months Months"

    fun formatExtraMonthLabel(months: Int): String =
        if (months <= 1) "+ $months Month" else "+ $months Months"

    /**
     * Official 35 broadband tariff plans across 50 / 100 / 150 / 200 / 300 / 500 Mbps & 1 Gbps
     * for 1M (30d), 3M (90d), 6M (180d), 12M (365d), and 24M (730d).
     */
    val DEFAULT_PLANS: List<BroadbandPlanOption> = TARIFF_RATE_MATRIX.flatMap { (speed, rates) ->
        val slug = speed.lowercase(Locale.ROOT).replace(" ", "")
        rates.entries.sortedBy { it.key }.map { (months, price) ->
            val days = calculateMonthsToDays(months)
            val label = formatMonthLabel(months)
            BroadbandPlanOption(
                id = "${slug}_${days}d",
                name = "$speed Unlimited Fiber - $label",
                speed = speed,
                validityDays = days,
                amount = price.toDouble()
            )
        }
    }

    fun todayIsoDate(): String {
        return SimpleDateFormat(ISO_DATE_PATTERN, Locale.US).format(Calendar.getInstance().time)
    }

    fun parseToCalendar(rawDate: String): Calendar? {
        val trimmed = rawDate.trim()
        if (trimmed.isBlank()) return null
        val patterns = listOf(
            ISO_DATE_PATTERN,
            DISPLAY_DATE_PATTERN,
            "dd-MM-yyyy",
            "dd/MM/yyyy",
            "d MMM yyyy",
            "dd MMM, yyyy"
        )
        for (pattern in patterns) {
            try {
                val parsed = SimpleDateFormat(pattern, Locale.US).apply { isLenient = false }.parse(trimmed)
                if (parsed != null) {
                    return Calendar.getInstance().apply { time = parsed }
                }
            } catch (_: Exception) {
            }
        }
        return null
    }

    fun toIsoDate(rawDate: String, fallbackToday: Boolean = true): String {
        val cal = parseToCalendar(rawDate)
        return when {
            cal != null -> SimpleDateFormat(ISO_DATE_PATTERN, Locale.US).format(cal.time)
            fallbackToday -> todayIsoDate()
            else -> ""
        }
    }

    fun calculateExpiryDate(activationDateIso: String, validityDays: Int): String {
        val days = validityDays.coerceAtLeast(1)
        val cal = parseToCalendar(activationDateIso) ?: Calendar.getInstance()
        cal.add(Calendar.DAY_OF_YEAR, days)
        return SimpleDateFormat(ISO_DATE_PATTERN, Locale.US).format(cal.time)
    }

    fun formatDisplayDate(rawDate: String): String {
        val cal = parseToCalendar(rawDate) ?: return rawDate.trim()
        return SimpleDateFormat(DISPLAY_DATE_PATTERN, Locale.US).format(cal.time)
    }

    const val ROUTER_CATEGORY_NONE = "None"
    const val ROUTER_CATEGORY_FIBER = "Fiber ONT Routers"
    const val ROUTER_CATEGORY_COPPER = "Copper Wi-Fi Routers"
    const val ROUTER_SUPPLIER_LABEL = "Supplied by OneClick Internet Broadband Services"

    val FIBER_ONT_ROUTERS: List<RouterCatalogOption> = listOf(
        RouterCatalogOption(ROUTER_CATEGORY_FIBER, "Syrotech SY-GPON-1110-WDONT"),
        RouterCatalogOption(ROUTER_CATEGORY_FIBER, "Syrotech SY-GPON-2010-WADONT Dual Band"),
        RouterCatalogOption(ROUTER_CATEGORY_FIBER, "Syrotech SY-GPON-4020-WADONT XPON"),
        RouterCatalogOption(ROUTER_CATEGORY_FIBER, "Syrotech SY-EPON-1110-WDONT"),
        RouterCatalogOption(ROUTER_CATEGORY_FIBER, "DBC GPON WiFi ONT"),
        RouterCatalogOption(ROUTER_CATEGORY_FIBER, "DBC XPON Dual Band ONT"),
        RouterCatalogOption(ROUTER_CATEGORY_FIBER, "DBC EPON WiFi ONT")
    )

    val COPPER_WIFI_ROUTERS: List<RouterCatalogOption> = listOf(
        RouterCatalogOption(ROUTER_CATEGORY_COPPER, "TP-Link TL-WR840N"),
        RouterCatalogOption(ROUTER_CATEGORY_COPPER, "TP-Link Archer C20"),
        RouterCatalogOption(ROUTER_CATEGORY_COPPER, "TP-Link Archer C6 AC1200"),
        RouterCatalogOption(ROUTER_CATEGORY_COPPER, "TP-Link Archer AX10 Wi-Fi 6"),
        RouterCatalogOption(ROUTER_CATEGORY_COPPER, "D-Link DIR-615"),
        RouterCatalogOption(ROUTER_CATEGORY_COPPER, "D-Link DIR-825 AC1200"),
        RouterCatalogOption(ROUTER_CATEGORY_COPPER, "D-Link R15 Wi-Fi 6")
    )

    val NONE_ROUTER_OPTION = RouterCatalogOption(ROUTER_CATEGORY_NONE, "None")

    val ALL_ROUTER_OPTIONS: List<RouterCatalogOption> =
        listOf(NONE_ROUTER_OPTION) + FIBER_ONT_ROUTERS + COPPER_WIFI_ROUTERS

    fun resolveRouterOption(model: String?, category: String? = null): RouterCatalogOption {
        val cleanModel = model?.trim().orEmpty()
        if (cleanModel.isBlank() || cleanModel.equals("None", ignoreCase = true)) {
            return NONE_ROUTER_OPTION
        }
        ALL_ROUTER_OPTIONS.firstOrNull {
            it.modelName.equals(cleanModel, ignoreCase = true)
        }?.let { return it }

        val cleanCat = category?.trim().orEmpty()
        val resolvedCat = when {
            cleanCat.contains("Fiber", ignoreCase = true) -> ROUTER_CATEGORY_FIBER
            cleanCat.contains("Copper", ignoreCase = true) -> ROUTER_CATEGORY_COPPER
            cleanModel.contains("Syrotech", ignoreCase = true) ||
                cleanModel.contains("DBC", ignoreCase = true) ||
                cleanModel.contains("GPON", ignoreCase = true) ||
                cleanModel.contains("EPON", ignoreCase = true) ||
                cleanModel.contains("XPON", ignoreCase = true) ||
                cleanModel.contains("ONT", ignoreCase = true) -> ROUTER_CATEGORY_FIBER
            else -> ROUTER_CATEGORY_COPPER
        }
        return RouterCatalogOption(resolvedCat, cleanModel)
    }

    fun generateRandom12DigitUtr(): String {
        return kotlin.random.Random.nextLong(100_000_000_000L, 1_000_000_000_000L).toString()
    }
}

data class RouterCatalogOption(
    val category: String,
    val modelName: String
) {
    val isNone: Boolean
        get() = category.equals(BroadbandPlanCatalog.ROUTER_CATEGORY_NONE, ignoreCase = true) ||
            modelName.isBlank() ||
            modelName.equals("None", ignoreCase = true)

    val shortCategoryLabel: String
        get() = when {
            isNone -> "None"
            category.contains("Fiber", ignoreCase = true) -> "Fiber ONT Router"
            category.contains("Copper", ignoreCase = true) -> "Copper Wi-Fi Router"
            else -> category
        }
}
