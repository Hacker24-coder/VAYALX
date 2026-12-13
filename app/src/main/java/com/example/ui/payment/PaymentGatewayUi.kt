package com.example.ui.payment

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AccountBalance
import androidx.compose.material.icons.outlined.CreditCard
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Payments
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.example.data.remote.PaymentConfigStatus
import com.example.domain.engine.CustomerCheckoutPaymentDetails
import com.example.domain.engine.PaymentMethodType
import com.example.domain.engine.PaymentValidationEngine
import com.example.domain.engine.PayoutBankDetailsInput
import com.example.domain.engine.SUPPORTED_INDIAN_BANKS
import com.example.domain.model.UserAccount
import com.example.domain.model.VerificationStatus
import com.example.ui.components.BadgeTone
import com.example.ui.components.SwiggyDashedDivider
import com.example.ui.components.SwiggyPillOption
import com.example.ui.components.SwiggySegmentedPillRow
import com.example.ui.components.VayalxCard
import com.example.ui.components.VayalxErrorState
import com.example.ui.components.VayalxKeyValueRow
import com.example.ui.components.VayalxPrimaryButton
import com.example.ui.components.VayalxStatusBadge
import com.example.ui.components.VayalxTextField
import com.example.ui.components.formatInr
import com.example.ui.theme.LocalVayalxColors

/**
 * 4-Party VAYALX Checkout Payment Gateway Dialog:
 * Consumer -> Administration Escrow -> Farmer (100% produce) + Delivery Partner (delivery fee).
 * Strictly validates all compulsory payment fields before allowing order submission.
 * Full card numbers and CVV are validated in-memory only and NEVER stored in Firestore or logs.
 */
@Composable
fun VayalxPaymentGatewayDialog(
    account: UserAccount,
    farmerSubtotal: Double,
    deliveryAllocation: Double,
    grandTotal: Double,
    paymentConfig: PaymentConfigStatus,
    busy: Boolean,
    onDismiss: () -> Unit,
    onConfirmPayment: (CustomerCheckoutPaymentDetails) -> Unit
) {
    var selectedMethod by remember { mutableStateOf(PaymentMethodType.UPI) }
    var upiId by remember { mutableStateOf("") }
    var cardHolderName by remember(account.fullName) { mutableStateOf(account.fullName) }
    var cardNumber by remember { mutableStateOf("") }
    var expiryMonth by remember { mutableStateOf("") }
    var expiryYear by remember { mutableStateOf("") }
    var cvv by remember { mutableStateOf("") }
    var netBankingBank by remember { mutableStateOf("") }
    var netBankingHolderName by remember(account.fullName) { mutableStateOf(account.fullName) }
    var billingPhone by remember(account.phone) { mutableStateOf(account.phone) }
    var billingEmail by remember(account.email) { mutableStateOf(account.email) }
    var externalTransactionRef by remember { mutableStateOf("") }
    var fieldErrors by remember { mutableStateOf<Map<String, String>>(emptyMap()) }

    val methodOptions = remember {
        listOf(
            SwiggyPillOption(
                value = PaymentMethodType.UPI,
                label = "UPI",
                icon = Icons.Outlined.Payments,
                testTag = "pay_method_upi"
            ),
            SwiggyPillOption(
                value = PaymentMethodType.CARD,
                label = "Card",
                icon = Icons.Outlined.CreditCard,
                testTag = "pay_method_card"
            ),
            SwiggyPillOption(
                value = PaymentMethodType.NET_BANKING,
                label = "Net Banking",
                icon = Icons.Outlined.AccountBalance,
                testTag = "pay_method_net_banking"
            )
        )
    }

    val detectedBrand = remember(cardNumber) {
        val digits = cardNumber.filter { it.isDigit() }
        if (digits.length >= 4) PaymentValidationEngine.detectCardNetwork(digits) else null
    }

    AlertDialog(
        onDismissRequest = { if (!busy) onDismiss() },
        title = {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "VAYALX Payment Gateway",
                        style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.ExtraBold)
                    )
                    Icon(
                        imageVector = Icons.Outlined.Lock,
                        contentDescription = "Secured Escrow Payment",
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(20.dp)
                    )
                }
                Text(
                    text = if (paymentConfig.isFullyConfigured) {
                        "Live Razorpay Gateway · Admin Escrow Protected"
                    } else {
                        "Admin Escrow Settlement · Compulsory Verified Details"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                // 4-Party Escrow Split Breakdown
                VayalxCard(contentPadding = PaddingValues(12.dp)) {
                    Text(
                        text = "4-PARTY ESCROW SPLIT",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(6.dp))
                    VayalxKeyValueRow("Farmer Produce Share (100%)", formatInr(farmerSubtotal))
                    VayalxKeyValueRow("Delivery Partner Share", formatInr(deliveryAllocation))
                    SwiggyDashedDivider(Modifier.padding(vertical = 6.dp))
                    VayalxKeyValueRow("Total Payable to Escrow", formatInr(grandTotal), emphasized = true)
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = "Customer → Administration Escrow → Farmer & Delivery Partner verified bank accounts.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                // Payment Instrument Selector
                SwiggySegmentedPillRow(
                    options = methodOptions,
                    selected = selectedMethod,
                    onSelect = {
                        selectedMethod = it
                        fieldErrors = emptyMap()
                    },
                    contentPadding = PaddingValues(vertical = 2.dp)
                )

                if (fieldErrors.isNotEmpty()) {
                    VayalxErrorState(
                        message = fieldErrors.values.first(),
                        modifier = Modifier.testTag("gateway_error_banner")
                    )
                }

                when (selectedMethod) {
                    PaymentMethodType.UPI -> {
                        VayalxTextField(
                            value = upiId,
                            onValueChange = { upiId = it.trim(); fieldErrors = fieldErrors - "upiId" },
                            label = "UPI ID (Compulsory)",
                            placeholder = "name@okicici or 9876543210@ybl",
                            isError = fieldErrors.containsKey("upiId"),
                            supportingText = fieldErrors["upiId"] ?: "Enter your active GPay / PhonePe / BHIM UPI ID",
                            modifier = Modifier.testTag("gateway_upi_input")
                        )
                    }

                    PaymentMethodType.CARD -> {
                        VayalxTextField(
                            value = cardHolderName,
                            onValueChange = { cardHolderName = it; fieldErrors = fieldErrors - "cardHolderName" },
                            label = "Cardholder Name (Compulsory)",
                            placeholder = "Full name as printed on card",
                            isError = fieldErrors.containsKey("cardHolderName"),
                            supportingText = fieldErrors["cardHolderName"],
                            modifier = Modifier.testTag("gateway_card_holder_input")
                        )
                        VayalxTextField(
                            value = cardNumber,
                            onValueChange = {
                                cardNumber = it.filter { ch -> ch.isDigit() }.take(19)
                                fieldErrors = fieldErrors - "cardNumber"
                            },
                            label = if (detectedBrand != null) "Card Number ($detectedBrand)" else "Card Number (Compulsory)",
                            placeholder = "16-digit Debit or Credit Card number",
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            isError = fieldErrors.containsKey("cardNumber"),
                            supportingText = fieldErrors["cardNumber"] ?: "Validated via Luhn checksum; never stored",
                            modifier = Modifier.testTag("gateway_card_number_input")
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            VayalxTextField(
                                value = expiryMonth,
                                onValueChange = {
                                    expiryMonth = it.filter { ch -> ch.isDigit() }.take(2)
                                    fieldErrors = fieldErrors - "expiry"
                                },
                                label = "MM",
                                placeholder = "08",
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                isError = fieldErrors.containsKey("expiry"),
                                modifier = Modifier.weight(1f).testTag("gateway_card_exp_month")
                            )
                            VayalxTextField(
                                value = expiryYear,
                                onValueChange = {
                                    expiryYear = it.filter { ch -> ch.isDigit() }.take(4)
                                    fieldErrors = fieldErrors - "expiry"
                                },
                                label = "YY",
                                placeholder = "29",
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                isError = fieldErrors.containsKey("expiry"),
                                modifier = Modifier.weight(1f).testTag("gateway_card_exp_year")
                            )
                            OutlinedTextField(
                                value = cvv,
                                onValueChange = {
                                    cvv = it.filter { ch -> ch.isDigit() }.take(4)
                                    fieldErrors = fieldErrors - "cvv"
                                },
                                label = { Text("CVV", style = MaterialTheme.typography.labelMedium) },
                                placeholder = { Text("123", style = MaterialTheme.typography.bodyMedium) },
                                singleLine = true,
                                isError = fieldErrors.containsKey("cvv"),
                                visualTransformation = PasswordVisualTransformation(),
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                                shape = MaterialTheme.shapes.small,
                                colors = OutlinedTextFieldDefaults.colors(
                                    focusedBorderColor = MaterialTheme.colorScheme.primary,
                                    unfocusedBorderColor = LocalVayalxColors.current.hairlineBorder,
                                    focusedContainerColor = MaterialTheme.colorScheme.surface,
                                    unfocusedContainerColor = MaterialTheme.colorScheme.surface
                                ),
                                modifier = Modifier.weight(1f).testTag("gateway_card_cvv_input")
                            )
                        }
                        if (fieldErrors.containsKey("expiry") || fieldErrors.containsKey("cvv")) {
                            Text(
                                text = fieldErrors["expiry"] ?: fieldErrors["cvv"].orEmpty(),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.error
                            )
                        }
                    }

                    PaymentMethodType.NET_BANKING -> {
                        Text(
                            text = "Select Bank (Compulsory)",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            items(SUPPORTED_INDIAN_BANKS.take(8)) { bank ->
                                FilterChip(
                                    selected = netBankingBank.equals(bank, ignoreCase = true),
                                    onClick = {
                                        netBankingBank = bank
                                        fieldErrors = fieldErrors - "netBankingBank"
                                    },
                                    label = { Text(bank) }
                                )
                            }
                        }
                        VayalxTextField(
                            value = netBankingBank,
                            onValueChange = { netBankingBank = it; fieldErrors = fieldErrors - "netBankingBank" },
                            label = "Bank Name (Compulsory)",
                            placeholder = "e.g., State Bank of India",
                            isError = fieldErrors.containsKey("netBankingBank"),
                            supportingText = fieldErrors["netBankingBank"],
                            modifier = Modifier.testTag("gateway_netbank_name_input")
                        )
                        VayalxTextField(
                            value = netBankingHolderName,
                            onValueChange = { netBankingHolderName = it; fieldErrors = fieldErrors - "netBankingHolderName" },
                            label = "Account Holder Name (Compulsory)",
                            placeholder = "Name as per bank account",
                            isError = fieldErrors.containsKey("netBankingHolderName"),
                            supportingText = fieldErrors["netBankingHolderName"],
                            modifier = Modifier.testTag("gateway_netbank_holder_input")
                        )
                    }
                }

                // Compulsory Billing Contact Details
                VayalxTextField(
                    value = billingPhone,
                    onValueChange = { billingPhone = it; fieldErrors = fieldErrors - "billingPhone" },
                    label = "Billing Mobile Number (Compulsory)",
                    placeholder = "10-digit Indian mobile",
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                    isError = fieldErrors.containsKey("billingPhone"),
                    supportingText = fieldErrors["billingPhone"],
                    modifier = Modifier.testTag("gateway_billing_phone_input")
                )
                VayalxTextField(
                    value = billingEmail,
                    onValueChange = { billingEmail = it; fieldErrors = fieldErrors - "billingEmail" },
                    label = "Receipt Email Address (Compulsory)",
                    placeholder = "you@example.com",
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
                    isError = fieldErrors.containsKey("billingEmail"),
                    supportingText = fieldErrors["billingEmail"],
                    modifier = Modifier.testTag("gateway_billing_email_input")
                )
                VayalxTextField(
                    value = externalTransactionRef,
                    onValueChange = { externalTransactionRef = it.take(40) },
                    label = "UTR / Payment Reference (Optional)",
                    placeholder = "Optional bank or UPI reference",
                    modifier = Modifier.testTag("gateway_reference_input")
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Shield,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = "Card number and CVV are validated in-memory only and are never saved to database or logs.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        },
        confirmButton = {
            VayalxPrimaryButton(
                text = "Authorize · ${formatInr(grandTotal)}",
                loading = busy,
                enabled = !busy,
                onClick = {
                    val details = CustomerCheckoutPaymentDetails(
                        method = selectedMethod,
                        upiId = upiId,
                        cardHolderName = cardHolderName,
                        cardNumber = cardNumber,
                        expiryMonth = expiryMonth,
                        expiryYear = expiryYear,
                        cvv = cvv,
                        netBankingBank = netBankingBank,
                        netBankingHolderName = netBankingHolderName,
                        billingPhone = billingPhone,
                        billingEmail = billingEmail,
                        externalTransactionRef = externalTransactionRef
                    )
                    val validation = PaymentValidationEngine.validateCustomerCheckoutPayment(details)
                    if (!validation.isValid) {
                        fieldErrors = validation.errors
                    } else {
                        fieldErrors = emptyMap()
                        onConfirmPayment(details)
                    }
                },
                modifier = Modifier.testTag("gateway_confirm_pay_button")
            )
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                enabled = !busy,
                modifier = Modifier.testTag("gateway_cancel_button")
            ) {
                Text("Cancel")
            }
        }
    )
}

/**
 * Reusable validated Payout Bank Account Card shared by Farmer Profile and Delivery Partner Profile.
 * Enforces Account Holder Name, Bank Name, 9-18 digit Account Number + Confirmation, RBI 11-char IFSC,
 * and optional UPI ID before submitting to Administrators for verification.
 */
@Composable
fun PayoutBankAccountCard(
    title: String,
    subtitle: String,
    account: UserAccount,
    submitButtonTestTag: String,
    onSubmitBankDetails: (
        holderName: String,
        bankName: String,
        accountNumber: String,
        ifscCode: String,
        upiId: String?
    ) -> Unit
) {
    var bankHolderName by remember(account.bankAccountHolderName) {
        mutableStateOf(account.bankAccountHolderName ?: account.fullName)
    }
    var bankName by remember(account.bankName) {
        mutableStateOf(account.bankName ?: "")
    }
    var bankAccountNumber by remember(account.bankAccountNumber) {
        mutableStateOf(account.bankAccountNumber ?: "")
    }
    var confirmAccountNumber by remember(account.bankAccountNumber) {
        mutableStateOf(account.bankAccountNumber ?: "")
    }
    var bankIfscCode by remember(account.bankIfscCode) {
        mutableStateOf(account.bankIfscCode ?: "")
    }
    var bankUpiId by remember(account.bankUpiId) {
        mutableStateOf(account.bankUpiId ?: "")
    }
    var fieldErrors by remember { mutableStateOf<Map<String, String>>(emptyMap()) }

    VayalxCard {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(title, style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold))
                Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            val bankTone = when (account.parsedBankVerification) {
                VerificationStatus.VERIFIED -> BadgeTone.VERIFIED
                VerificationStatus.PENDING -> BadgeTone.PENDING
                VerificationStatus.REJECTED -> BadgeTone.ERROR
            }
            VayalxStatusBadge(
                text = if (account.hasBankDetails) account.parsedBankVerification.name else "REQUIRED",
                tone = if (account.hasBankDetails) bankTone else BadgeTone.ERROR
            )
        }

        if (account.hasBankDetails) {
            Spacer(Modifier.height(10.dp))
            VayalxKeyValueRow(
                label = "Saved Payout Account",
                value = "${account.bankName} · ${account.maskedBankAccount}",
                monoValue = false
            )
            VayalxKeyValueRow(label = "IFSC", value = account.bankIfscCode.orEmpty())
            if (!account.bankUpiId.isNullOrBlank()) {
                VayalxKeyValueRow(label = "UPI ID", value = account.bankUpiId, monoValue = false)
            }
        }

        if (fieldErrors.isNotEmpty()) {
            Spacer(Modifier.height(10.dp))
            VayalxErrorState(message = fieldErrors.values.first())
        }

        Spacer(Modifier.height(12.dp))
        VayalxTextField(
            value = bankHolderName,
            onValueChange = { bankHolderName = it; fieldErrors = fieldErrors - "holder" },
            label = "Account Holder Name (Compulsory)",
            placeholder = "Exact name as on bank passbook",
            isError = fieldErrors.containsKey("holder"),
            supportingText = fieldErrors["holder"]
        )
        Spacer(Modifier.height(10.dp))
        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(SUPPORTED_INDIAN_BANKS.take(6)) { preset ->
                FilterChip(
                    selected = bankName.equals(preset, ignoreCase = true),
                    onClick = { bankName = preset; fieldErrors = fieldErrors - "bankName" },
                    label = { Text(preset) }
                )
            }
        }
        Spacer(Modifier.height(8.dp))
        VayalxTextField(
            value = bankName,
            onValueChange = { bankName = it; fieldErrors = fieldErrors - "bankName" },
            label = "Bank Name (Compulsory)",
            placeholder = "e.g., State Bank of India",
            isError = fieldErrors.containsKey("bankName"),
            supportingText = fieldErrors["bankName"]
        )
        Spacer(Modifier.height(10.dp))
        VayalxTextField(
            value = bankAccountNumber,
            onValueChange = {
                bankAccountNumber = it.filter { ch -> ch.isDigit() }.take(18)
                fieldErrors = fieldErrors - "accountNumber"
            },
            label = "Bank Account Number (9–18 digits, Compulsory)",
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            isError = fieldErrors.containsKey("accountNumber"),
            supportingText = fieldErrors["accountNumber"]
        )
        Spacer(Modifier.height(10.dp))
        VayalxTextField(
            value = confirmAccountNumber,
            onValueChange = {
                confirmAccountNumber = it.filter { ch -> ch.isDigit() }.take(18)
                fieldErrors = fieldErrors - "confirmAccountNumber"
            },
            label = "Re-enter Account Number (Compulsory)",
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            isError = fieldErrors.containsKey("confirmAccountNumber"),
            supportingText = fieldErrors["confirmAccountNumber"]
        )
        Spacer(Modifier.height(10.dp))
        VayalxTextField(
            value = bankIfscCode,
            onValueChange = {
                bankIfscCode = it.uppercase().filter { ch -> ch.isLetterOrDigit() }.take(11)
                fieldErrors = fieldErrors - "ifsc"
            },
            label = "11-Character IFSC Code (Compulsory)",
            placeholder = "e.g., SBIN0001234",
            isError = fieldErrors.containsKey("ifsc"),
            supportingText = fieldErrors["ifsc"] ?: "Format: 4 letters + 0 + 6 alphanumeric characters"
        )
        Spacer(Modifier.height(10.dp))
        VayalxTextField(
            value = bankUpiId,
            onValueChange = { bankUpiId = it.trim(); fieldErrors = fieldErrors - "upiId" },
            label = "UPI ID (Optional for instant payout)",
            placeholder = "e.g., name@okicici",
            isError = fieldErrors.containsKey("upiId"),
            supportingText = fieldErrors["upiId"]
        )
        Spacer(Modifier.height(14.dp))
        VayalxPrimaryButton(
            text = "Submit Payout Bank Details for Admin Verification",
            onClick = {
                val outcome = PaymentValidationEngine.validatePayoutBankDetails(
                    PayoutBankDetailsInput(
                        accountHolderName = bankHolderName,
                        bankName = bankName,
                        accountNumber = bankAccountNumber,
                        confirmAccountNumber = confirmAccountNumber,
                        ifscCode = bankIfscCode,
                        upiId = bankUpiId
                    )
                )
                if (!outcome.isValid) {
                    fieldErrors = outcome.errors
                } else {
                    fieldErrors = emptyMap()
                    onSubmitBankDetails(
                        bankHolderName.trim(),
                        bankName.trim(),
                        bankAccountNumber.trim(),
                        bankIfscCode.trim().uppercase(),
                        bankUpiId.trim().lowercase().takeIf { it.isNotBlank() }
                    )
                }
            },
            modifier = Modifier
                .fillMaxWidth()
                .testTag(submitButtonTestTag)
        )
    }
}
