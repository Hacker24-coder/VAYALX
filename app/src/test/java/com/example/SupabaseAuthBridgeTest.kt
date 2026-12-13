package com.example

import com.example.data.remote.EmailVerificationValidator
import com.example.data.remote.OtpAttemptState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SupabaseAuthBridgeTest {

    @Test
    fun `six digit numerical otp validator accepts only 6 digits`() {
        assertTrue(EmailVerificationValidator.isValidSixDigitOtp("123456"))
        assertTrue(EmailVerificationValidator.isValidSixDigitOtp(" 004219 "))
        assertFalse(EmailVerificationValidator.isValidSixDigitOtp("12345"))
        assertFalse(EmailVerificationValidator.isValidSixDigitOtp("1234567"))
        assertFalse(EmailVerificationValidator.isValidSixDigitOtp("12a456"))
        assertFalse(EmailVerificationValidator.isValidSixDigitOtp(""))
    }

    @Test
    fun `otp attempt state enforces 5-minute expiry, 60s resend cooldown, and 3-attempt lockout`() {
        val t0 = 1_700_000_000_000L
        var state = OtpAttemptState().recordDispatched(nowMs = t0, expiresInSeconds = 300)

        assertFalse(state.isExpired(t0 + 299_000L))
        assertTrue(state.isExpired(t0 + 300_000L))
        assertEquals(60, state.remainingResendCooldownSeconds(t0))
        assertFalse(state.canRequestResend(t0 + 30_000L))
        assertTrue(state.canRequestResend(t0 + 60_000L))

        state = state.recordInvalidAttempt()
        state = state.recordInvalidAttempt()
        assertFalse(state.isLockedOut)
        assertEquals(1, state.remainingAttempts)

        state = state.recordInvalidAttempt()
        assertTrue(state.isLockedOut)
        assertEquals(0, state.remainingAttempts)
    }
}
