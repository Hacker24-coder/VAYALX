package com.example.domain.engine

/**
 * VAYALX Pilot Payment Policy:
 * Strict prepaid UPI payments ONLY through the configured payment gateway.
 * Cash on Delivery, Pay on Delivery, Debit/Credit Cards, and Net Banking are completely disabled.
 */
enum class PaymentMethodType(val apiValue: String, val label: String) {
    UPI("UPI", "UPI (Prepaid Only)");

    companion object {
        fun fromStringOrNull(raw: String?): PaymentMethodType? =
            entries.firstOrNull { it.apiValue.equals(raw?.trim(), ignoreCase = true) }

        fun isMethodAllowedForPilot(raw: String?): Boolean =
            fromStringOrNull(raw) == UPI
    }
}

val SUPPORTED_INDIAN_BANKS: List<String> = listOf(
    "State Bank of India",
    "HDFC Bank",
    "ICICI Bank",
    "Axis Bank",
    "Indian Bank",
    "Indian Overseas Bank",
    "Canara Bank",
    "Kotak Mahindra Bank",
    "Punjab National Bank",
    "Bank of Baroda",
    "Union Bank of India",
    "Federal Bank",
    "City Union Bank",
    "Tamilnad Mercantile Bank",
    "Karur Vysya Bank"
)

/**
 * In-memory checkout UPI payment input.
 * Policy:
 * - Strictly UPI only (no Cash on Delivery, no Cards, no Net Banking).
 * - No manual payment references or payment screenshots are accepted as proof of payment.
 * - Gateway confirmation is mandatory before an order becomes paid and confirmed.
 */
data class CustomerCheckoutPaymentDetails(
    val method: PaymentMethodType = PaymentMethodType.UPI,
    val upiId: String = "",
    val billingPhone: String = "",
    val billingEmail: String = ""
) {
    fun toSafeMaskedSummary(): String = "UPI · ${upiId.trim().lowercase()}"
}

data class PayoutBankDetailsInput(
    val accountHolderName: String,
    val bankName: String,
    val accountNumber: String,
    val confirmAccountNumber: String,
    val ifscCode: String,
    val upiId: String = ""
)

data class ValidationOutcome(
    val errors: Map<String, String> = emptyMap()
) {
    val isValid: Boolean get() = errors.isEmpty()
    val firstError: String? get() = errors.values.firstOrNull()
}

object PaymentValidationEngine {
    private val UPI_REGEX = Regex("^[a-zA-Z0-9._-]{2,256}@[a-zA-Z]{2,64}$")
    private val IFSC_REGEX = Regex("^[A-Z]{4}0[A-Z0-9]{6}$")
    private val ACCOUNT_NO_REGEX = Regex("^\\d{9,18}$")
    private val INDIAN_PHONE_10_REGEX = Regex("^[6-9]\\d{9}$")
    private val EMAIL_REGEX = Regex("^[A-Za-z0-9+_.-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,}$")
    private val NAME_REGEX = Regex("^[A-Za-z][A-Za-z .'-]{1,79}$")

    private val DISALLOWED_METHOD_TOKENS = setOf(
        "COD", "CASH", "CASH_ON_DELIVERY", "PAY_ON_DELIVERY",
        "CARD", "DEBIT_CARD", "CREDIT_CARD", "NET_BANKING", "NETBANKING", "WALLET"
    )

    fun isPaymentMethodPermitted(rawMethod: String?): Boolean {
        val normalized = rawMethod?.trim()?.uppercase().orEmpty()
        if (normalized in DISALLOWED_METHOD_TOKENS) return false
        return normalized == PaymentMethodType.UPI.apiValue
    }

    fun isValidUpiId(raw: String): Boolean = UPI_REGEX.matches(raw.trim())

    fun isValidIfsc(raw: String): Boolean = IFSC_REGEX.matches(raw.trim().uppercase())

    fun isValidBankAccountNumber(raw: String): Boolean = ACCOUNT_NO_REGEX.matches(raw.trim())

    fun isValidHolderName(raw: String): Boolean = NAME_REGEX.matches(raw.trim())

    fun isValidIndianMobile(raw: String): Boolean {
        val digits = raw.filter { it.isDigit() }
        return when {
            digits.length == 10 -> INDIAN_PHONE_10_REGEX.matches(digits)
            digits.length == 12 && digits.startsWith("91") -> INDIAN_PHONE_10_REGEX.matches(digits.substring(2))
            else -> false
        }
    }

    fun isValidEmail(raw: String): Boolean = EMAIL_REGEX.matches(raw.trim())

    fun maskAccountNumber(accountNumber: String?): String {
        val digits = accountNumber?.filter { it.isDigit() }.orEmpty()
        if (digits.length < 4) return "Not Set"
        return "•••• ${digits.takeLast(4)}"
    }

    fun validateCustomerCheckoutPayment(
        details: CustomerCheckoutPaymentDetails
    ): ValidationOutcome {
        val errors = linkedMapOf<String, String>()

        if (!isPaymentMethodPermitted(details.method.apiValue)) {
            errors["method"] = "Only prepaid UPI payments through the configured payment gateway are accepted. Cash on Delivery, cards, and net banking are disabled."
        }
        if (!isValidUpiId(details.upiId)) {
            errors["upiId"] = "Enter a valid UPI ID (e.g., name@okicici or 9876543210@ybl)."
        }
        if (!isValidIndianMobile(details.billingPhone)) {
            errors["billingPhone"] = "Enter a valid 10-digit Indian mobile number for payment receipt."
        }
        if (!isValidEmail(details.billingEmail)) {
            errors["billingEmail"] = "Enter a valid email address for payment receipt."
        }

        return ValidationOutcome(errors)
    }

    fun validatePayoutBankDetails(input: PayoutBankDetailsInput): ValidationOutcome {
        val errors = linkedMapOf<String, String>()
        if (!isValidHolderName(input.accountHolderName)) {
            errors["holder"] = "Enter a valid account holder name as per bank passbook."
        }
        if (input.bankName.trim().length < 2) {
            errors["bankName"] = "Enter or select a valid bank name."
        }
        val cleanAcc = input.accountNumber.trim()
        val cleanConfirm = input.confirmAccountNumber.trim()
        if (!isValidBankAccountNumber(cleanAcc)) {
            errors["accountNumber"] = "Bank account number must be 9 to 18 digits."
        }
        if (cleanConfirm != cleanAcc) {
            errors["confirmAccountNumber"] = "Re-entered account number does not match."
        }
        if (!isValidIfsc(input.ifscCode)) {
            errors["ifsc"] = "Enter a valid 11-character IFSC code (e.g., SBIN0001234)."
        }
        if (input.upiId.isNotBlank() && !isValidUpiId(input.upiId)) {
            errors["upiId"] = "Enter a valid UPI ID (e.g., name@okaxis) or leave blank."
        }
        return ValidationOutcome(errors)
    }
}
