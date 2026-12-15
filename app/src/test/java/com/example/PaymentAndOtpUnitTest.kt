package com.example

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import com.example.data.remote.EmailVerificationMode
import com.example.data.remote.EmailVerificationValidator
import com.example.data.remote.OtpAttemptState
import com.example.data.remote.PaymentConfigStatus
import com.example.domain.engine.CustomerCheckoutPaymentDetails
import com.example.domain.engine.PaymentMethodType
import com.example.domain.engine.PaymentValidationEngine
import com.example.domain.engine.PayoutBankDetailsInput
import com.example.domain.model.UserAccount
import com.example.ui.auth.EmailVerificationCard
import com.example.ui.i18n.AppLanguage
import com.example.ui.i18n.LocalVayalxStrings
import com.example.ui.i18n.stringsFor
import com.example.ui.payment.VayalxPaymentGatewayDialog
import com.example.ui.theme.VayalxAppThemeMode
import com.example.ui.theme.VayalxTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class PaymentAndOtpUnitTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    @Test
    fun otpAttemptState_enforcesThreeAttemptCapResendLimitAndExpiry() {
        val now = 1_750_000_000_000L
        val sent = OtpAttemptState().recordDispatched(nowMs = now, expiresInSeconds = 300)
        assertEquals(3, sent.remainingAttempts)
        assertEquals(1, sent.resendCount)
        assertFalse(sent.isLockedOut)
        assertFalse(sent.isExpired(now + 60_000L))
        assertTrue(sent.isExpired(now + 301_000L))
        assertFalse(sent.canRequestResend(now + 10_000L)) // 60s cooldown active
        assertTrue(sent.canRequestResend(now + 61_000L))

        val fail1 = sent.recordInvalidAttempt()
        val fail2 = fail1.recordInvalidAttempt()
        val fail3 = fail2.recordInvalidAttempt()
        assertEquals(3, fail3.failedAttempts)
        assertEquals(0, fail3.remainingAttempts)
        assertTrue(fail3.isLockedOut)

        // Further failed attempts remain capped at 3 and locked out
        val fail4 = fail3.recordInvalidAttempt()
        assertEquals(3, fail4.failedAttempts)
        assertTrue(fail4.isLockedOut)

        // Max resend limit (3) enforced
        val resend2 = sent.recordDispatched(nowMs = now + 70_000L)
        val resend3 = resend2.recordDispatched(nowMs = now + 140_000L)
        assertEquals(0, resend3.remainingResends)
        assertFalse(resend3.canRequestResend(now + 300_000L))
    }

    @Test
    fun emailVerificationValidator_validatesEmailAndSixDigitNumericCodeOnly() {
        assertTrue(EmailVerificationValidator.isValidEmail("farmer@vayalx.in"))
        assertTrue(EmailVerificationValidator.isValidEmail("yashmahesh1804@gmail.com"))
        assertFalse(EmailVerificationValidator.isValidEmail("not-an-email"))
        assertFalse(EmailVerificationValidator.isValidEmail(""))

        assertTrue(EmailVerificationValidator.isValidSixDigitOtp("482910"))
        assertFalse(EmailVerificationValidator.isValidSixDigitOtp("12345"))
        assertFalse(EmailVerificationValidator.isValidSixDigitOtp("12a456"))
    }

    @Test
    fun paymentValidationEngine_strictlyEnforcesUpiOnlyAndBlocksAllNonUpiMethods() {
        // Only UPI is permitted; COD, Cash, Cards, Net Banking are strictly prohibited
        assertTrue(PaymentValidationEngine.isPaymentMethodPermitted("UPI"))
        assertFalse(PaymentValidationEngine.isPaymentMethodPermitted("COD"))
        assertFalse(PaymentValidationEngine.isPaymentMethodPermitted("CASH_ON_DELIVERY"))
        assertFalse(PaymentValidationEngine.isPaymentMethodPermitted("PAY_ON_DELIVERY"))
        assertFalse(PaymentValidationEngine.isPaymentMethodPermitted("CASH"))
        assertFalse(PaymentValidationEngine.isPaymentMethodPermitted("CARD"))
        assertFalse(PaymentValidationEngine.isPaymentMethodPermitted("DEBIT_CARD"))
        assertFalse(PaymentValidationEngine.isPaymentMethodPermitted("CREDIT_CARD"))
        assertFalse(PaymentValidationEngine.isPaymentMethodPermitted("NET_BANKING"))

        // Valid UPI
        val validUpi = CustomerCheckoutPaymentDetails(
            method = PaymentMethodType.UPI,
            upiId = "ananya@okicici",
            billingPhone = "9876543210",
            billingEmail = "ananya@vayalx.in"
        )
        assertTrue(PaymentValidationEngine.validateCustomerCheckoutPayment(validUpi).isValid)
        assertEquals("UPI · ananya@okicici", validUpi.toSafeMaskedSummary())

        // Invalid UPI rejected
        val badUpi = validUpi.copy(upiId = "invalid-upi")
        assertFalse(PaymentValidationEngine.validateCustomerCheckoutPayment(badUpi).isValid)

        // Valid Farmer / Delivery Partner Bank Payout Details
        val validBank = PayoutBankDetailsInput(
            accountHolderName = "Selvam Natarajan",
            bankName = "State Bank of India",
            accountNumber = "123456789012",
            confirmAccountNumber = "123456789012",
            ifscCode = "SBIN0001234",
            upiId = "selvam@oksbi"
        )
        assertTrue(PaymentValidationEngine.validatePayoutBankDetails(validBank).isValid)

        // Mismatched confirm account number and bad IFSC rejected
        assertFalse(PaymentValidationEngine.validatePayoutBankDetails(validBank.copy(confirmAccountNumber = "123456789099")).isValid)
        assertFalse(PaymentValidationEngine.validatePayoutBankDetails(validBank.copy(ifscCode = "SBIN1234567")).isValid)
    }

    @Test
    fun paymentGatewayDialog_isStrictlyUpiOnlyWithThreePartyBreakdownAndNoCodOrManualRef() {
        var confirmed: CustomerCheckoutPaymentDetails? = null
        val buyer = UserAccount(
            userId = "cust_1",
            email = "buyer@vayalx.in",
            fullName = "Ananya Sundaram",
            phone = "9876543210",
            role = "CUSTOMER",
            district = "Chennai"
        )

        composeTestRule.setContent {
            VayalxTheme(themeMode = VayalxAppThemeMode.WHITE) {
                CompositionLocalProvider(LocalVayalxStrings provides stringsFor(AppLanguage.ENGLISH)) {
                    VayalxPaymentGatewayDialog(
                        account = buyer,
                        farmerSubtotal = 300.0,
                        deliveryAllocation = 15.0,
                        platformFeePercent = 2.0,
                        platformFeeAmount = 6.0,
                        grandTotal = 321.0,
                        paymentConfig = PaymentConfigStatus(
                            keyIdConfigured = false,
                            backendUrlConfigured = false
                        ),
                        busy = false,
                        onDismiss = {},
                        onConfirmPayment = { confirmed = it }
                    )
                }
            }
        }
        composeTestRule.waitForIdle()

        // Zero Cash on Delivery, Card, Net Banking, or manual UTR inputs
        assertEquals(0, composeTestRule.onAllNodesWithText("Cash on Delivery", substring = true).fetchSemanticsNodes().size)
        assertEquals(0, composeTestRule.onAllNodesWithText("Pay on Delivery", substring = true).fetchSemanticsNodes().size)
        assertEquals(0, composeTestRule.onAllNodesWithTag("pay_method_card").fetchSemanticsNodes().size)
        assertEquals(0, composeTestRule.onAllNodesWithTag("pay_method_net_banking").fetchSemanticsNodes().size)
        assertEquals(0, composeTestRule.onAllNodesWithTag("gateway_reference_input").fetchSemanticsNodes().size)

        // Tap Pay without UPI ID -> blocked with validation error
        composeTestRule.onNodeWithTag("gateway_confirm_pay_button").performClick()
        composeTestRule.waitForIdle()
        assertNull(confirmed)
        composeTestRule.onNodeWithTag("gateway_error_banner").performScrollTo().assertIsDisplayed()

        // Enter valid UPI ID -> submits safely
        composeTestRule.onNodeWithTag("gateway_upi_input").performScrollTo().performTextClearance()
        composeTestRule.onNodeWithTag("gateway_upi_input").performTextInput("ananya@okicici")
        composeTestRule.onNodeWithTag("gateway_confirm_pay_button").performClick()
        composeTestRule.waitForIdle()

        assertNotNull(confirmed)
        assertEquals(PaymentMethodType.UPI, confirmed!!.method)
        assertEquals("UPI · ananya@okicici", confirmed!!.toSafeMaskedSummary())
    }

    @Test
    fun emailVerificationCard_hasZeroSmsUiNeverDisplaysOtpAndProceedsWithVerifiedEmail() {
        var verifiedEmail: String? = null

        composeTestRule.setContent {
            VayalxTheme(themeMode = VayalxAppThemeMode.WHITE) {
                CompositionLocalProvider(LocalVayalxStrings provides stringsFor(AppLanguage.ENGLISH)) {
                    EmailVerificationCard(
                        emailAddress = "farmer@vayalx.in",
                        isEmailAlreadyVerified = true,
                        isVerified = false,
                        onVerified = { email ->
                            verifiedEmail = email
                        }
                    )
                }
            }
        }
        composeTestRule.waitForIdle()

        // Must have ZERO SMS / Phone OTP UI anywhere and NEVER show an in-app OTP code
        assertEquals(0, composeTestRule.onAllNodesWithTag("otp_channel_phone").fetchSemanticsNodes().size)
        assertEquals(0, composeTestRule.onAllNodesWithText("SMS", substring = true).fetchSemanticsNodes().size)
        assertEquals(0, composeTestRule.onAllNodesWithText("(Code:", substring = true).fetchSemanticsNodes().size)

        // Verified email user can proceed cleanly
        composeTestRule.onNodeWithTag("proceed_verified_email_button").performClick()
        composeTestRule.waitForIdle()

        assertEquals("farmer@vayalx.in", verifiedEmail)
    }
}
