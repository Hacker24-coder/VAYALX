package com.example

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import com.example.data.remote.OtpAttemptState
import com.example.data.remote.OtpChannel
import com.example.data.remote.OtpContactValidator
import com.example.data.remote.PaymentConfigStatus
import com.example.domain.engine.CustomerCheckoutPaymentDetails
import com.example.domain.engine.PaymentMethodType
import com.example.domain.engine.PaymentValidationEngine
import com.example.domain.engine.PayoutBankDetailsInput
import com.example.domain.model.UserAccount
import com.example.ui.auth.ContactOtpVerificationCard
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
    fun otpAttemptState_enforcesStrictThreeAttemptMaximumAndLockout() {
        val initial = OtpAttemptState()
        assertEquals(3, initial.remainingAttempts)
        assertFalse(initial.isLockedOut)
        assertFalse(initial.verified)

        val fail1 = initial.recordInvalidAttempt()
        assertEquals(1, fail1.failedAttempts)
        assertEquals(2, fail1.remainingAttempts)
        assertFalse(fail1.isLockedOut)

        val fail2 = fail1.recordInvalidAttempt()
        assertEquals(2, fail2.failedAttempts)
        assertEquals(1, fail2.remainingAttempts)
        assertFalse(fail2.isLockedOut)

        val fail3 = fail2.recordInvalidAttempt()
        assertEquals(3, fail3.failedAttempts)
        assertEquals(0, fail3.remainingAttempts)
        assertTrue(fail3.isLockedOut)

        // Further failed attempts remain capped at 3 and locked out
        val fail4 = fail3.recordInvalidAttempt()
        assertEquals(3, fail4.failedAttempts)
        assertTrue(fail4.isLockedOut)
    }

    @Test
    fun otpContactValidator_normalizesIndianMobileAndValidatesEmailAndCode() {
        assertEquals("+919876543210", OtpContactValidator.normalizeToE164Phone("9876543210"))
        assertEquals("+919876543210", OtpContactValidator.normalizeToE164Phone("+91 98765 43210"))
        assertEquals("+919876543210", OtpContactValidator.normalizeToE164Phone("09876543210"))
        assertNull(OtpContactValidator.normalizeToE164Phone("1234567890"))
        assertNull(OtpContactValidator.normalizeToE164Phone("98765"))

        assertTrue(OtpContactValidator.isValidEmail("farmer@vayalx.in"))
        assertFalse(OtpContactValidator.isValidEmail("not-an-email"))

        assertTrue(OtpContactValidator.isValidSixDigitOtp("482910"))
        assertFalse(OtpContactValidator.isValidSixDigitOtp("12345"))
        assertFalse(OtpContactValidator.isValidSixDigitOtp("12a456"))
    }

    @Test
    fun paymentValidationEngine_validatesUpiCardLuhnIfscAndMasksSensitiveCardData() {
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

        // Valid Visa Luhn test card (4111...) — full card number and CVV must NEVER appear in masked summary
        val validCard = CustomerCheckoutPaymentDetails(
            method = PaymentMethodType.CARD,
            cardHolderName = "Ananya Sundaram",
            cardNumber = "4242424242424242",
            expiryMonth = "12",
            expiryYear = "29",
            cvv = "789",
            billingPhone = "9876543210",
            billingEmail = "ananya@vayalx.in"
        )
        assertTrue(PaymentValidationEngine.validateCustomerCheckoutPayment(validCard, currentYear = 2026, currentMonth = 12).isValid)
        val maskedSummary = validCard.toSafeMaskedSummary()
        assertTrue(maskedSummary.startsWith("VISA •••• 4242"))
        assertFalse(maskedSummary.contains("424242424242"))
        assertFalse(maskedSummary.contains("789"))

        // Bad Luhn checksum rejected
        assertFalse(PaymentValidationEngine.isValidLuhn("4242424242424241"))
        // Expired card rejected
        assertFalse(PaymentValidationEngine.isCardExpiryValid("01", "25", currentYear = 2026, currentMonth = 12))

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
    fun paymentGatewayDialog_blocksInvalidUpiAndSubmitsValidUpiSafely() {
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
                        grandTotal = 315.0,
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

        // Tap Authorize without UPI ID -> blocked with validation error
        composeTestRule.onNodeWithTag("gateway_confirm_pay_button").performClick()
        composeTestRule.waitForIdle()
        assertNull(confirmed)
        composeTestRule.onNodeWithTag("gateway_error_banner").performScrollTo().assertIsDisplayed()

        // Enter valid UPI ID -> Authorize succeeds with masked summary
        composeTestRule.onNodeWithTag("gateway_upi_input").performScrollTo().performTextClearance()
        composeTestRule.onNodeWithTag("gateway_upi_input").performTextInput("ananya@okicici")
        composeTestRule.onNodeWithTag("gateway_confirm_pay_button").performClick()
        composeTestRule.waitForIdle()

        assertNotNull(confirmed)
        assertEquals("UPI · ananya@okicici", confirmed!!.toSafeMaskedSummary())
    }

    @Test
    fun contactOtpVerificationCard_neverDisplaysOtpInAppAndAllowsVerifiedEmail() {
        var verifiedChannel: OtpChannel? = null

        composeTestRule.setContent {
            VayalxTheme(themeMode = VayalxAppThemeMode.WHITE) {
                CompositionLocalProvider(LocalVayalxStrings provides stringsFor(AppLanguage.ENGLISH)) {
                    ContactOtpVerificationCard(
                        phoneNumber = "9876543210",
                        onPhoneNumberChange = {},
                        emailAddress = "farmer@vayalx.in",
                        isEmailAlreadyVerified = true,
                        isVerified = false,
                        verifiedChannel = null,
                        onVerified = { ch, _ -> verifiedChannel = ch }
                    )
                }
            }
        }
        composeTestRule.waitForIdle()

        // Never shows any "(Code:" or fake in-app OTP
        assertEquals(0, composeTestRule.onAllNodesWithText("(Code:", substring = true).fetchSemanticsNodes().size)

        // Switching to Email ID lets verified email user proceed directly without SMS OTP
        composeTestRule.onNodeWithTag("otp_channel_email").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("proceed_verified_email_button").performClick()
        composeTestRule.waitForIdle()

        assertEquals(OtpChannel.EMAIL, verifiedChannel)
    }
}
