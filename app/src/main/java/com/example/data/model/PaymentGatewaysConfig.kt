package com.example.data.model

import com.google.firebase.Timestamp

enum class PaymentGatewayKey(
    val displayName: String,
    val subtitle: String,
    val reviewBadge: String? = null,
    val testTag: String
) {
    PAYU(
        displayName = "PayU",
        subtitle = "Cards, UPI & NetBanking",
        testTag = "gateway_switch_payu"
    ),
    PAYTM(
        displayName = "Paytm",
        subtitle = "Paytm Wallet & UPI",
        testTag = "gateway_switch_paytm"
    ),
    ZAAKPAY(
        displayName = "Zaakpay",
        subtitle = "Merchant review in progress",
        reviewBadge = "Under Review",
        testTag = "gateway_switch_zaakpay"
    ),
    EASEBUZZ(
        displayName = "Easebuzz / Direct UPI",
        subtitle = "Easebuzz & Direct UPI QR",
        testTag = "gateway_switch_easebuzz"
    )
}

data class PaymentGatewaysConfig(
    val payuEnabled: Boolean = true,
    val paytmEnabled: Boolean = true,
    val zaakpayEnabled: Boolean = false,
    val easebuzzEnabled: Boolean = true,
    val updatedAt: Timestamp? = null,
    val updatedBy: String = "oneclicknet"
) {
    fun isEnabled(key: PaymentGatewayKey): Boolean = when (key) {
        PaymentGatewayKey.PAYU -> payuEnabled
        PaymentGatewayKey.PAYTM -> paytmEnabled
        PaymentGatewayKey.ZAAKPAY -> zaakpayEnabled
        PaymentGatewayKey.EASEBUZZ -> easebuzzEnabled
    }

    fun withGateway(key: PaymentGatewayKey, enabled: Boolean): PaymentGatewaysConfig = when (key) {
        PaymentGatewayKey.PAYU -> copy(payuEnabled = enabled)
        PaymentGatewayKey.PAYTM -> copy(paytmEnabled = enabled)
        PaymentGatewayKey.ZAAKPAY -> copy(zaakpayEnabled = enabled)
        PaymentGatewayKey.EASEBUZZ -> copy(easebuzzEnabled = enabled)
    }

    val enabledCount: Int
        get() = listOf(payuEnabled, paytmEnabled, zaakpayEnabled, easebuzzEnabled).count { it }
}
