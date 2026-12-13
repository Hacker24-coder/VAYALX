package com.example.domain.engine

import java.util.Calendar

enum class PaymentMethodType(val apiValue: String, val label: String) {
    UPI("UPI", "UPI ID"),
    CARD("CARD", "Debit / Credit Card"),
    NET_BANKING("NET_BANKING", "Net Banking");

    companion object {
        fun fromString(raw: String?): PaymentMethodType =
            entries.firstOrNull { it.apiValue.equals(raw, ignoreCase = true) } ?: UPI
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
 * In-memory checkout payment input.
 * SECURITY: Full cardNumber and cvv MUST NEVER be written to Firestore, logs, or SharedPreferences.
 * Only [toSafeMaskedSummary] (e.g., "VISA •••• 4242" or "UPI · name@okicici") may be persisted.
 */
data class CustomerCheckoutPaymentDetails(
    val method: PaymentMethodType,
    val upiId: String = "",
    val cardHolderName: String = "",
    val cardNumber: String = "",
    val expiryMonth: String = "",
    val expiryYear: String = "",
    val cvv: String = "",
    val netBankingBank: String = "",
    val netBankingHolderName: String = "",
    val billingPhone: String = "",
    val billingEmail: String = "",
    val externalTransactionRef: String = ""
) {
    fun toSafeMaskedSummary(): String = when (method) {
        PaymentMethodType.UPI -> "UPI · ${upiId.trim().lowercase()}"
        PaymentMethodType.CARD -> {
            val digits = cardNumber.filter { it.isDigit() }
            val network = PaymentValidationEngine.detectCardNetwork(digits)
            val last4 = digits.takeLast(4).padStart(4, '*')
            "$network •••• $last4 (${cardHolderName.trim().take(24)})"
        }
        PaymentMethodType.NET_BANKING -> "Net Banking · ${netBankingBank.trim()} (${netBankingHolderName.trim().take(24)})"
    }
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

    fun detectCardNetwork(rawCardNumber: String): String {
        val digits = rawCardNumber.filter { it.isDigit() }
        return when {
            digits.startsWith("4") -> "VISA"
            digits.startsWith("34") || digits.startsWith("37") -> "AMEX"
            digits.startsWith("60") || digits.startsWith("65") || digits.startsWith("81") || digits.startsWith("82") -> "RUPAY"
            digits.take(2).toIntOrNull() in 51..55 || digits.take(4).toIntOrNull() in 2221..2720 -> "MASTERCARD"
            else -> "CARD"
        }
    }

    fun isValidLuhn(rawCardNumber: String): Boolean {
        val digits = rawCardNumber.filter { it.isDigit() }
        if (digits.length !in 13..19) return false
        if (digits.all { it == digits.first() }) return false
        var sum = 0
        var alternate = false
        for (i in digits.length - 1 downTo 0) {
            var n = digits[i] - '0'
            if (alternate) {
                n *= 2
                if (n > 9) n -= 9
            }
            sum += n
            alternate = !alternate
        }
        return sum % 10 == 0
    }

    fun isCardExpiryValid(
        monthRaw: String,
        yearRaw: String,
        currentYear: Int = Calendar.getInstance().get(Calendar.YEAR),
        currentMonth: Int = Calendar.getInstance().get(Calendar.MONTH) + 1
    ): Boolean {
        val month = monthRaw.trim().toIntOrNull() ?: return false
        if (month !in 1..12) return false
        val parsedYear = yearRaw.trim().toIntOrNull() ?: return false
        val fullYear = if (yearRaw.trim().length == 2) 2000 + parsedYear else parsedYear
        if (fullYear < currentYear || fullYear > currentYear + 25) return false
        if (fullYear == currentYear && month < currentMonth) return false
        return true
    }

    fun validateCustomerCheckoutPayment(
        details: CustomerCheckoutPaymentDetails,
        currentYear: Int = Calendar.getInstance().get(Calendar.YEAR),
        currentMonth: Int = Calendar.getInstance().get(Calendar.MONTH) + 1
    ): ValidationOutcome {
        val errors = linkedMapOf<String, String>()

        if (!isValidIndianMobile(details.billingPhone)) {
            errors["billingPhone"] = "Enter a valid 10-digit Indian mobile number for payment receipt."
        }
        if (!isValidEmail(details.billingEmail)) {
            errors["billingEmail"] = "Enter a valid email address for payment receipt."
        }

        when (details.method) {
            PaymentMethodType.UPI -> {
                if (!isValidUpiId(details.upiId)) {
                    errors["upiId"] = "Enter a valid UPI ID (e.g., name@okicici or 9876543210@ybl)."
                }
            }

            PaymentMethodType.CARD -> {
                if (!isValidHolderName(details.cardHolderName)) {
                    errors["cardHolderName"] = "Enter the full cardholder name (letters only, at least 2 characters)."
                }
                val digits = details.cardNumber.filter { it.isDigit() }
                if (!isValidLuhn(digits)) {
                    errors["cardNumber"] = "Enter a valid 13–19 digit debit/credit card number."
                }
                if (!isCardExpiryValid(details.expiryMonth, details.expiryYear, currentYear, currentMonth)) {
                    errors["expiry"] = "Enter a valid non-expired card expiry (MM / YY)."
                }
                val expectedCvvLen = if (detectCardNetwork(digits) == "AMEX") 4 else 3
                val cvvDigits = details.cvv.filter { it.isDigit() }
                if (cvvDigits.length != expectedCvvLen) {
                    errors["cvv"] = "Enter a valid $expectedCvvLen-digit CVV security code."
                }
            }

            PaymentMethodType.NET_BANKING -> {
                if (details.netBankingBank.trim().length < 2) {
                    errors["netBankingBank"] = "Select your bank for Net Banking payment."
                }
                if (!isValidHolderName(details.netBankingHolderName)) {
                    errors["netBankingHolderName"] = "Enter the bank account holder name (at least 2 characters)."
                }
            }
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
