package com.oneclick.adminsync.auth

data class PasswordRuleStatus(
    val hasMinLength: Boolean,
    val hasUppercase: Boolean,
    val hasLowercase: Boolean,
    val hasDigit: Boolean,
    val hasSpecialChar: Boolean
) {
    val isAllValid: Boolean
        get() = hasMinLength && hasUppercase && hasLowercase && hasDigit && hasSpecialChar

    fun firstErrorMessage(): String? = when {
        !hasMinLength -> "Password must be at least 8 characters long."
        !hasUppercase -> "Password must include at least 1 capital letter (A-Z)."
        !hasLowercase -> "Password must include lowercase letters (a-z)."
        !hasDigit -> "Password must include at least 1 number (0-9)."
        !hasSpecialChar -> "Password must include at least 1 special character (@#\$%...)."
        else -> null
    }
}

object PasswordPolicy {
    const val MIN_LENGTH = 8

    fun validate(password: String): PasswordRuleStatus {
        return PasswordRuleStatus(
            hasMinLength = password.length >= MIN_LENGTH,
            hasUppercase = password.any { it in 'A'..'Z' },
            hasLowercase = password.any { it in 'a'..'z' },
            hasDigit = password.any { it in '0'..'9' },
            hasSpecialChar = password.any { !it.isLetterOrDigit() && !it.isWhitespace() }
        )
    }
}
