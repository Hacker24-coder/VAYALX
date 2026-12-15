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
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Payments
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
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
import com.example.ui.components.VayalxCard
import com.example.ui.components.VayalxErrorState
import com.example.ui.components.VayalxKeyValueRow
import com.example.ui.components.VayalxPrimaryButton
import com.example.ui.components.VayalxStatusBadge
import com.example.ui.components.VayalxTextField
import com.example.ui.components.formatInr
import com.example.ui.theme.LocalVayalxColors

/**
 * VAYALX Strict UPI-Only Checkout Payment Gateway Dialog:
 * - Prepaid UPI payments ONLY through the configured payment gateway.
 * - Cash on Delivery, Debit/Credit Cards, Net Banking, and manual payment proofs/screenshots are disabled.
 * - Displays the complete 3-party breakdown:
 *   1. Product Subtotal (100% Farmer earnings)
 *   2. Delivery Charge (100% Delivery Partner earnings)
 *   3. VAYALX Platform Fee (configurable 1%–3% of product subtotal; never deducted from Farmer or Delivery Partner)
 */
@Composable
fun VayalxPaymentGatewayDialog(
    account: UserAccount,
    farmerSubtotal: Double,
    deliveryAllocation: Double,
    platformFeePercent: Double,
    platformFeeAmount: Double,
    grandTotal: Double,
    paymentConfig: PaymentConfigStatus,
    busy: Boolean,
    onDismiss: () -> Unit,
    onConfirmPayment: (CustomerCheckoutPaymentDetails) -> Unit
) {
    var upiId by remember { mutableStateOf("") }
    var billingPhone by remember(account.phone) { mutableStateOf(account.phone) }
    var billingEmail by remember(account.email) { mutableStateOf(account.email) }
    var fieldErrors by remember { mutableStateOf<Map<String, String>>(emptyMap()) }

    val feeLabel = remember(platformFeePercent) {
        val formatted = if (platformFeePercent % 1.0 == 0.0) {
            "${platformFeePercent.toInt()}%"
        } else {
            String.format(java.util.Locale.US, "%.1f%%", platformFeePercent)
        }
        "VAYALX Platform Fee ($formatted)"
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
                        text = "UPI Payment Gateway",
                        style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.ExtraBold)
                    )
                    Icon(
                        imageVector = Icons.Outlined.Lock,
                        contentDescription = "Secured UPI Payment Gateway",
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(20.dp)
                    )
                }
                Text(
                    text = if (paymentConfig.isFullyConfigured) {
                        "Prepaid UPI Only · Verified Gateway & Controlled Settlement"
                    } else {
                        "Prepaid UPI Only · Gateway Verification Required Before Confirmation"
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
                // Consolidated 3-Party Breakdown
                VayalxCard(contentPadding = PaddingValues(12.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "PAYMENT BREAKDOWN",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        VayalxStatusBadge(text = "UPI ONLY", tone = BadgeTone.INFO)
                    }
                    Spacer(Modifier.height(8.dp))
                    VayalxKeyValueRow("Product Subtotal (100% Farmer)", formatInr(farmerSubtotal))
                    VayalxKeyValueRow("Delivery Charge (100% Partner)", formatInr(deliveryAllocation))
                    VayalxKeyValueRow(feeLabel, formatInr(platformFeeAmount))
                    SwiggyDashedDivider(Modifier.padding(vertical = 6.dp))
                    VayalxKeyValueRow("Consolidated Total Payable", formatInr(grandTotal), emphasized = true)
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = "VAYALX Platform Fee is never deducted from the Farmer or Delivery Partner. Settlements are released only after delivery confirmation and Administrator approval.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                // Policy notice banner
                VayalxCard(
                    containerColor = LocalVayalxColors.current.infoBg,
                    contentPadding = PaddingValues(10.dp)
                ) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Payments,
                            contentDescription = null,
                            tint = LocalVayalxColors.current.infoFg,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = "Prepaid UPI only via payment gateway. Non-UPI methods are disabled. Delivery partners do not collect payments.",
                            style = MaterialTheme.typography.bodySmall,
                            color = LocalVayalxColors.current.infoFg
                        )
                    }
                }

                if (fieldErrors.isNotEmpty()) {
                    VayalxErrorState(
                        message = fieldErrors.values.first(),
                        modifier = Modifier.testTag("gateway_error_banner")
                    )
                }

                VayalxTextField(
                    value = upiId,
                    onValueChange = { upiId = it.trim(); fieldErrors = fieldErrors - "upiId" },
                    label = "UPI ID (Compulsory)",
                    placeholder = "name@okicici or 9876543210@ybl",
                    isError = fieldErrors.containsKey("upiId"),
                    supportingText = fieldErrors["upiId"] ?: "Enter your active GPay / PhonePe / BHIM / Paytm UPI ID",
                    modifier = Modifier.testTag("gateway_upi_input")
                )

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
                        text = "Gateway confirmation is verified automatically by the backend. Screenshots or manually entered payment references are never accepted.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        },
        confirmButton = {
            VayalxPrimaryButton(
                text = "Pay via UPI · ${formatInr(grandTotal)}",
                loading = busy,
                enabled = !busy,
                onClick = {
                    val details = CustomerCheckoutPaymentDetails(
                        method = PaymentMethodType.UPI,
                        upiId = upiId,
                        billingPhone = billingPhone,
                        billingEmail = billingEmail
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
