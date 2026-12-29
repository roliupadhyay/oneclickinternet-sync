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

    /**
     * Exact 20 broadband plans: 50 / 100 / 200 / 300 / 500 Mbps across
     * 30 (1 Month), 180 (6 Months), 365 (12 Months), and 730 (24 Months) days.
     */
    val DEFAULT_PLANS: List<BroadbandPlanOption> = listOf(
        // 50 Mbps
        BroadbandPlanOption("50mbps_30d", "50 Mbps Unlimited Fiber - 1 Month", "50 Mbps", 30, 499.0),
        BroadbandPlanOption("50mbps_180d", "50 Mbps Unlimited Fiber - 6 Months", "50 Mbps", 180, 2994.0),
        BroadbandPlanOption("50mbps_365d", "50 Mbps Unlimited Fiber - 12 Months", "50 Mbps", 365, 5499.0),
        BroadbandPlanOption("50mbps_730d", "50 Mbps Unlimited Fiber - 24 Months", "50 Mbps", 730, 9999.0),
        // 100 Mbps
        BroadbandPlanOption("100mbps_30d", "100 Mbps Unlimited Fiber - 1 Month", "100 Mbps", 30, 699.0),
        BroadbandPlanOption("100mbps_180d", "100 Mbps Unlimited Fiber - 6 Months", "100 Mbps", 180, 3899.0),
        BroadbandPlanOption("100mbps_365d", "100 Mbps Unlimited Fiber - 12 Months", "100 Mbps", 365, 6999.0),
        BroadbandPlanOption("100mbps_730d", "100 Mbps Unlimited Fiber - 24 Months", "100 Mbps", 730, 12999.0),
        // 200 Mbps
        BroadbandPlanOption("200mbps_30d", "200 Mbps Unlimited Fiber - 1 Month", "200 Mbps", 30, 999.0),
        BroadbandPlanOption("200mbps_180d", "200 Mbps Unlimited Fiber - 6 Months", "200 Mbps", 180, 5499.0),
        BroadbandPlanOption("200mbps_365d", "200 Mbps Unlimited Fiber - 12 Months", "200 Mbps", 365, 9999.0),
        BroadbandPlanOption("200mbps_730d", "200 Mbps Unlimited Fiber - 24 Months", "200 Mbps", 730, 18999.0),
        // 300 Mbps
        BroadbandPlanOption("300mbps_30d", "300 Mbps Unlimited Fiber - 1 Month", "300 Mbps", 30, 1299.0),
        BroadbandPlanOption("300mbps_180d", "300 Mbps Unlimited Fiber - 6 Months", "300 Mbps", 180, 7199.0),
        BroadbandPlanOption("300mbps_365d", "300 Mbps Unlimited Fiber - 12 Months", "300 Mbps", 365, 13499.0),
        BroadbandPlanOption("300mbps_730d", "300 Mbps Unlimited Fiber - 24 Months", "300 Mbps", 730, 24999.0),
        // 500 Mbps
        BroadbandPlanOption("500mbps_30d", "500 Mbps Unlimited Fiber - 1 Month", "500 Mbps", 30, 1999.0),
        BroadbandPlanOption("500mbps_180d", "500 Mbps Unlimited Fiber - 6 Months", "500 Mbps", 180, 10999.0),
        BroadbandPlanOption("500mbps_365d", "500 Mbps Unlimited Fiber - 12 Months", "500 Mbps", 365, 19999.0),
        BroadbandPlanOption("500mbps_730d", "500 Mbps Unlimited Fiber - 24 Months", "500 Mbps", 730, 36999.0)
    )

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
