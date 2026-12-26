package com.oneclick.adminsync.data.model

import com.google.firebase.Timestamp

enum class PaymentModeKey(
    val docKey: String,
    val displayName: String,
    val subtitle: String
) {
    UPI(
        docKey = "upi",
        displayName = "UPI / QR",
        subtitle = "GPay, PhonePe, Paytm UPI & QR scan"
    ),
    DEBIT_CARD(
        docKey = "debitCard",
        displayName = "Debit Card",
        subtitle = "Visa, Mastercard & RuPay debit cards"
    ),
    CREDIT_CARD(
        docKey = "creditCard",
        displayName = "Credit Card",
        subtitle = "Visa, Mastercard, RuPay & Amex credit"
    ),
    NET_BANKING(
        docKey = "netBanking",
        displayName = "Net Banking",
        subtitle = "All major Indian banks (50+)"
    ),
    PAY_LATER(
        docKey = "payLater",
        displayName = "Pay Later",
        subtitle = "LazyPay, Simpl & BNPL checkout"
    )
}

enum class PaymentGatewayKey(
    val docKey: String,
    val displayName: String,
    val subtitle: String,
    val reviewBadge: String? = null,
    val testTag: String
) {
    PAYU(
        docKey = "payu",
        displayName = "PayU",
        subtitle = "UPI, Cards, Net Banking & Pay Later",
        testTag = "gateway_switch_payu"
    ),
    PAYTM(
        docKey = "paytm",
        displayName = "Paytm",
        subtitle = "Paytm UPI, Cards, Net Banking & Postpaid",
        testTag = "gateway_switch_paytm"
    ),
    ZAAKPAY(
        docKey = "zaakpay",
        displayName = "Zaakpay",
        subtitle = "Merchant review in progress",
        reviewBadge = "Under Review",
        testTag = "gateway_switch_zaakpay"
    ),
    EASEBUZZ(
        docKey = "easebuzz",
        displayName = "Easebuzz",
        subtitle = "Easebuzz & Direct UPI QR, Cards & Banking",
        testTag = "gateway_switch_easebuzz"
    ),
    RAZORPAY(
        docKey = "razorpay",
        displayName = "Razorpay",
        subtitle = "UPI, Cards, Net Banking, Wallets & EMI",
        testTag = "gateway_switch_razorpay"
    )
}

data class GatewayModesState(
    val upi: Boolean = true,
    val debitCard: Boolean = true,
    val creditCard: Boolean = true,
    val netBanking: Boolean = true,
    val payLater: Boolean = true
) {
    fun isModeEnabled(mode: PaymentModeKey): Boolean = when (mode) {
        PaymentModeKey.UPI -> upi
        PaymentModeKey.DEBIT_CARD -> debitCard
        PaymentModeKey.CREDIT_CARD -> creditCard
        PaymentModeKey.NET_BANKING -> netBanking
        PaymentModeKey.PAY_LATER -> payLater
    }

    fun withMode(mode: PaymentModeKey, enabled: Boolean): GatewayModesState = when (mode) {
        PaymentModeKey.UPI -> copy(upi = enabled)
        PaymentModeKey.DEBIT_CARD -> copy(debitCard = enabled)
        PaymentModeKey.CREDIT_CARD -> copy(creditCard = enabled)
        PaymentModeKey.NET_BANKING -> copy(netBanking = enabled)
        PaymentModeKey.PAY_LATER -> copy(payLater = enabled)
    }

    fun withAll(enabled: Boolean): GatewayModesState = GatewayModesState(
        upi = enabled,
        debitCard = enabled,
        creditCard = enabled,
        netBanking = enabled,
        payLater = enabled
    )

    val enabledModeCount: Int
        get() = listOf(upi, debitCard, creditCard, netBanking, payLater).count { it }

    fun toMap(): Map<String, Boolean> = mapOf(
        PaymentModeKey.UPI.docKey to upi,
        PaymentModeKey.DEBIT_CARD.docKey to debitCard,
        PaymentModeKey.CREDIT_CARD.docKey to creditCard,
        PaymentModeKey.NET_BANKING.docKey to netBanking,
        PaymentModeKey.PAY_LATER.docKey to payLater
    )
}

data class PaymentGatewaysConfig(
    val payuEnabled: Boolean = true,
    val paytmEnabled: Boolean = true,
    val zaakpayEnabled: Boolean = false,
    val easebuzzEnabled: Boolean = true,
    val razorpayEnabled: Boolean = true,
    val payuModes: GatewayModesState = GatewayModesState(),
    val paytmModes: GatewayModesState = GatewayModesState(),
    val zaakpayModes: GatewayModesState = GatewayModesState(),
    val easebuzzModes: GatewayModesState = GatewayModesState(),
    val razorpayModes: GatewayModesState = GatewayModesState(),
    val updatedAt: Timestamp? = null,
    val updatedBy: String = "oneclicknet"
) {
    fun isEnabled(key: PaymentGatewayKey): Boolean = when (key) {
        PaymentGatewayKey.PAYU -> payuEnabled
        PaymentGatewayKey.PAYTM -> paytmEnabled
        PaymentGatewayKey.ZAAKPAY -> zaakpayEnabled
        PaymentGatewayKey.EASEBUZZ -> easebuzzEnabled
        PaymentGatewayKey.RAZORPAY -> razorpayEnabled
    }

    fun modesFor(key: PaymentGatewayKey): GatewayModesState = when (key) {
        PaymentGatewayKey.PAYU -> payuModes
        PaymentGatewayKey.PAYTM -> paytmModes
        PaymentGatewayKey.ZAAKPAY -> zaakpayModes
        PaymentGatewayKey.EASEBUZZ -> easebuzzModes
        PaymentGatewayKey.RAZORPAY -> razorpayModes
    }

    fun isModeEffectivelyLive(key: PaymentGatewayKey, mode: PaymentModeKey): Boolean =
        isEnabled(key) && modesFor(key).isModeEnabled(mode)

    fun withGateway(key: PaymentGatewayKey, enabled: Boolean): PaymentGatewaysConfig = when (key) {
        PaymentGatewayKey.PAYU -> copy(payuEnabled = enabled)
        PaymentGatewayKey.PAYTM -> copy(paytmEnabled = enabled)
        PaymentGatewayKey.ZAAKPAY -> copy(zaakpayEnabled = enabled)
        PaymentGatewayKey.EASEBUZZ -> copy(easebuzzEnabled = enabled)
        PaymentGatewayKey.RAZORPAY -> copy(razorpayEnabled = enabled)
    }

    fun withGatewayMode(
        key: PaymentGatewayKey,
        mode: PaymentModeKey,
        enabled: Boolean
    ): PaymentGatewaysConfig = when (key) {
        PaymentGatewayKey.PAYU -> copy(payuModes = payuModes.withMode(mode, enabled))
        PaymentGatewayKey.PAYTM -> copy(paytmModes = paytmModes.withMode(mode, enabled))
        PaymentGatewayKey.ZAAKPAY -> copy(zaakpayModes = zaakpayModes.withMode(mode, enabled))
        PaymentGatewayKey.EASEBUZZ -> copy(easebuzzModes = easebuzzModes.withMode(mode, enabled))
        PaymentGatewayKey.RAZORPAY -> copy(razorpayModes = razorpayModes.withMode(mode, enabled))
    }

    fun withAllModesFor(key: PaymentGatewayKey, enabled: Boolean): PaymentGatewaysConfig = when (key) {
        PaymentGatewayKey.PAYU -> copy(payuModes = payuModes.withAll(enabled))
        PaymentGatewayKey.PAYTM -> copy(paytmModes = paytmModes.withAll(enabled))
        PaymentGatewayKey.ZAAKPAY -> copy(zaakpayModes = zaakpayModes.withAll(enabled))
        PaymentGatewayKey.EASEBUZZ -> copy(easebuzzModes = easebuzzModes.withAll(enabled))
        PaymentGatewayKey.RAZORPAY -> copy(razorpayModes = razorpayModes.withAll(enabled))
    }

    val enabledCount: Int
        get() = listOf(payuEnabled, paytmEnabled, zaakpayEnabled, easebuzzEnabled, razorpayEnabled).count { it }

    val totalLiveModesCount: Int
        get() = PaymentGatewayKey.entries.sumOf { gw ->
            if (isEnabled(gw)) modesFor(gw).enabledModeCount else 0
        }
}
