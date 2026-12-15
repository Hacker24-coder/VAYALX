package com.example.data.remote

import com.example.BuildConfig
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import com.squareup.moshi.JsonClass
import com.squareup.moshi.Moshi
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import kotlinx.coroutines.tasks.await
import okhttp3.OkHttpClient
import retrofit2.Retrofit
import retrofit2.converter.moshi.MoshiConverterFactory
import retrofit2.http.Body
import retrofit2.http.Header
import retrofit2.http.POST
import java.util.concurrent.TimeUnit

/**
 * VAYALX Email-Only Verification Mode.
 * SMS OTP and Firebase Phone Authentication are completely removed from VAYALX.
 */
enum class EmailVerificationMode {
    /** Server-generated 6-digit numerical Email OTP verified strictly on the HTTPS backend. */
    SERVER_EMAIL_OTP,
    /** Firebase Authentication native email verification link + live user.reload() status check. */
    FIREBASE_EMAIL_LINK
}

/**
 * Pure attempt & resend rate-limiter enforcing:
 * - Strict 3-attempt maximum per dispatched Email OTP.
 * - Strict resend cooldown (60 seconds) and max resend cap (3 resends per session).
 * - Short expiration window (default 300 seconds / 5 minutes) checked alongside server expiry.
 * Never generates, stores, logs, or reveals any OTP code on the client.
 */
data class OtpAttemptState(
    val maxAttempts: Int = MAX_OTP_ATTEMPTS,
    val failedAttempts: Int = 0,
    val verified: Boolean = false,
    val resendCount: Int = 0,
    val maxResends: Int = MAX_RESEND_REQUESTS,
    val lastSentAtMs: Long = 0L,
    val expiresAtMs: Long = 0L
) {
    val remainingAttempts: Int
        get() = (maxAttempts - failedAttempts).coerceAtLeast(0)

    val isLockedOut: Boolean
        get() = !verified && failedAttempts >= maxAttempts

    val remainingResends: Int
        get() = (maxResends - resendCount).coerceAtLeast(0)

    fun isExpired(nowMs: Long = System.currentTimeMillis()): Boolean =
        expiresAtMs > 0L && nowMs >= expiresAtMs

    fun remainingExpirySeconds(nowMs: Long = System.currentTimeMillis()): Int {
        if (expiresAtMs <= 0L) return 0
        return ((expiresAtMs - nowMs) / 1000L).toInt().coerceAtLeast(0)
    }

    fun remainingResendCooldownSeconds(nowMs: Long = System.currentTimeMillis()): Int {
        if (lastSentAtMs <= 0L) return 0
        val elapsedSec = ((nowMs - lastSentAtMs) / 1000L).toInt()
        return (RESEND_COOLDOWN_SECONDS - elapsedSec).coerceAtLeast(0)
    }

    fun canRequestResend(nowMs: Long = System.currentTimeMillis()): Boolean =
        !verified &&
            resendCount < maxResends &&
            remainingResendCooldownSeconds(nowMs) == 0

    fun recordDispatched(
        nowMs: Long = System.currentTimeMillis(),
        expiresInSeconds: Int = DEFAULT_OTP_EXPIRY_SECONDS
    ): OtpAttemptState {
        val safeExpirySec = expiresInSeconds.coerceIn(60, 600)
        return copy(
            failedAttempts = 0,
            resendCount = resendCount + 1,
            lastSentAtMs = nowMs,
            expiresAtMs = nowMs + safeExpirySec * 1000L
        )
    }

    fun recordInvalidAttempt(): OtpAttemptState {
        if (verified) return this
        return copy(failedAttempts = (failedAttempts + 1).coerceAtMost(maxAttempts))
    }

    fun markVerified(): OtpAttemptState = copy(verified = true)

    fun resetForNewCode(): OtpAttemptState = copy(failedAttempts = 0)

    companion object {
        const val MAX_OTP_ATTEMPTS = 3
        const val MAX_RESEND_REQUESTS = 3
        const val RESEND_COOLDOWN_SECONDS = 60
        const val DEFAULT_OTP_EXPIRY_SECONDS = 300
    }
}

object EmailVerificationValidator {
    private val EMAIL_REGEX = Regex("^[A-Za-z0-9+_.-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,}$")

    fun isValidEmail(rawEmail: String): Boolean =
        EMAIL_REGEX.matches(rawEmail.trim())

    fun isValidSixDigitOtp(rawCode: String): Boolean {
        val code = rawCode.trim()
        return code.length == 6 && code.all { it.isDigit() }
    }
}

sealed interface EmailOtpDispatchResult {
    data class CodeSent(
        val email: String,
        val sessionId: String,
        val expiresInSeconds: Int,
        val message: String
    ) : EmailOtpDispatchResult

    data class VerificationLinkSent(
        val email: String,
        val message: String
    ) : EmailOtpDispatchResult

    data class AlreadyVerified(
        val email: String,
        val message: String
    ) : EmailOtpDispatchResult

    data class Failed(val message: String) : EmailOtpDispatchResult
}

sealed interface EmailOtpVerifyResult {
    data class Verified(val email: String, val message: String) : EmailOtpVerifyResult
    data class InvalidOtp(val message: String) : EmailOtpVerifyResult
    data class Expired(val message: String) : EmailOtpVerifyResult
    data class Failed(val message: String) : EmailOtpVerifyResult
}

@JsonClass(generateAdapter = true)
data class RemoteEmailOtpSendRequest(
    val channel: String = "EMAIL",
    val destination: String
)

@JsonClass(generateAdapter = true)
data class RemoteEmailOtpSendResponse(
    val sessionId: String,
    val status: String,
    val expiresInSeconds: Int? = null,
    val message: String? = null
)

@JsonClass(generateAdapter = true)
data class RemoteEmailOtpVerifyRequest(
    val sessionId: String,
    val channel: String = "EMAIL",
    val destination: String,
    val otpCode: String
)

@JsonClass(generateAdapter = true)
data class RemoteEmailOtpVerifyResponse(
    val verified: Boolean,
    val expired: Boolean? = null,
    val message: String? = null
)

private interface EmailOtpBackendApi {
    @POST("otp/email/send")
    suspend fun sendEmailOtp(
        @Header("Authorization") bearerToken: String,
        @Body request: RemoteEmailOtpSendRequest
    ): RemoteEmailOtpSendResponse

    @POST("otp/email/verify")
    suspend fun verifyEmailOtp(
        @Header("Authorization") bearerToken: String,
        @Body request: RemoteEmailOtpVerifyRequest
    ): RemoteEmailOtpVerifyResponse
}

/**
 * VAYALX Email-Only Account Verification Service.
 *
 * Security & Policy Invariants:
 * - ZERO SMS OTP and ZERO Firebase Phone Authentication anywhere.
 * - Uses Email verification exclusively, preserving the user's registered Gmail/email as verified identity.
 * - Prefers server-generated 6-digit numerical Email OTP when VAYALX_OTP_BACKEND_URL is configured:
 *     * OTPs are generated strictly on the server with short expiration (5 min default).
 *     * Enforces max 3 verification attempts and resend cooldown/cap.
 *     * NEVER embeds email service credentials or OTP-generation secrets in the Android APK.
 *     * NEVER accepts an OTP based on client-side validation.
 * - When no custom Email OTP backend is configured, uses Firebase Authentication's native email
 *   verification (`sendEmailVerification()` + `reload()` + `isEmailVerified`) with a dedicated screen.
 */
class EmailVerificationService(
    private val otpBackendUrl: String = BuildConfig.VAYALX_OTP_BACKEND_URL
) {
    val isServerEmailOtpConfigured: Boolean
        get() {
            val trimmed = otpBackendUrl.trim()
            return trimmed.isNotBlank() &&
                !trimmed.startsWith("YOUR_") &&
                trimmed.startsWith("https://")
        }

    val activeMode: EmailVerificationMode
        get() = if (isServerEmailOtpConfigured) {
            EmailVerificationMode.SERVER_EMAIL_OTP
        } else {
            EmailVerificationMode.FIREBASE_EMAIL_LINK
        }

    private fun buildEmailOtpApi(): EmailOtpBackendApi? {
        if (!isServerEmailOtpConfigured) return null
        val base = if (otpBackendUrl.trim().endsWith("/")) otpBackendUrl.trim() else "${otpBackendUrl.trim()}/"
        val moshi = Moshi.Builder().addLast(KotlinJsonAdapterFactory()).build()
        return Retrofit.Builder()
            .baseUrl(base)
            .client(
                OkHttpClient.Builder()
                    .connectTimeout(15, TimeUnit.SECONDS)
                    .readTimeout(15, TimeUnit.SECONDS)
                    .build()
            )
            .addConverterFactory(MoshiConverterFactory.create(moshi))
            .build()
            .create(EmailOtpBackendApi::class.java)
    }

    /**
     * Dispatches either a server-generated 6-digit Email OTP (when backend URL is configured)
     * or a real Firebase Authentication verification email to the user's registered email address.
     * NEVER displays any verification code inside the app UI.
     */
    suspend fun sendEmailVerification(email: String): EmailOtpDispatchResult {
        val trimmed = email.trim()
        if (!EmailVerificationValidator.isValidEmail(trimmed)) {
            return EmailOtpDispatchResult.Failed("A valid registered email address is required.")
        }

        val api = buildEmailOtpApi()
        if (api != null) {
            return try {
                val idToken = runCatching {
                    Firebase.auth.currentUser?.getIdToken(false)?.await()?.token
                }.getOrNull().orEmpty()
                val res = api.sendEmailOtp(
                    bearerToken = "Bearer $idToken",
                    request = RemoteEmailOtpSendRequest(channel = "EMAIL", destination = trimmed)
                )
                if (res.sessionId.isNotBlank()) {
                    val expirySec = (res.expiresInSeconds ?: OtpAttemptState.DEFAULT_OTP_EXPIRY_SECONDS)
                        .coerceIn(60, 600)
                    EmailOtpDispatchResult.CodeSent(
                        email = trimmed,
                        sessionId = res.sessionId,
                        expiresInSeconds = expirySec,
                        message = "A 6-digit verification code has been emailed to $trimmed. It expires in ${expirySec / 60} minutes."
                    )
                } else {
                    EmailOtpDispatchResult.Failed(res.message ?: "Unable to dispatch Email OTP.")
                }
            } catch (e: Exception) {
                EmailOtpDispatchResult.Failed("Email OTP service unreachable: ${e.localizedMessage ?: "check network"}")
            }
        }

        val user = runCatching { Firebase.auth.currentUser }.getOrNull()
            ?: return EmailOtpDispatchResult.Failed("No active authentication session. Please sign in again.")

        return try {
            user.reload().await()
            if (user.isEmailVerified) {
                EmailOtpDispatchResult.AlreadyVerified(
                    email = user.email ?: trimmed,
                    message = "Your registered email (${user.email ?: trimmed}) is verified with Firebase Authentication."
                )
            } else {
                user.sendEmailVerification().await()
                EmailOtpDispatchResult.VerificationLinkSent(
                    email = user.email ?: trimmed,
                    message = "Verification email sent to ${user.email ?: trimmed}. Open your inbox, tap the verification link, then return and tap 'Check Verification Status'."
                )
            }
        } catch (e: Exception) {
            EmailOtpDispatchResult.Failed(e.localizedMessage ?: "Unable to send verification email to $trimmed.")
        }
    }

    /**
     * Verifies a 6-digit numerical Email OTP strictly on the server (NEVER client-side).
     */
    suspend fun verifyServerEmailOtp(
        sessionId: String,
        email: String,
        enteredCode: String
    ): EmailOtpVerifyResult {
        val trimmedEmail = email.trim()
        val code = enteredCode.trim()
        if (!EmailVerificationValidator.isValidSixDigitOtp(code)) {
            return EmailOtpVerifyResult.InvalidOtp("Invalid OTP. Enter the 6-digit numerical code sent to $trimmedEmail.")
        }
        val api = buildEmailOtpApi()
            ?: return EmailOtpVerifyResult.Failed("Email OTP backend is not configured.")

        return try {
            val idToken = runCatching {
                Firebase.auth.currentUser?.getIdToken(false)?.await()?.token
            }.getOrNull().orEmpty()
            val res = api.verifyEmailOtp(
                bearerToken = "Bearer $idToken",
                request = RemoteEmailOtpVerifyRequest(
                    sessionId = sessionId,
                    channel = "EMAIL",
                    destination = trimmedEmail,
                    otpCode = code
                )
            )
            when {
                res.verified -> EmailOtpVerifyResult.Verified(
                    email = trimmedEmail,
                    message = res.message ?: "Email address $trimmedEmail verified."
                )
                res.expired == true -> EmailOtpVerifyResult.Expired(
                    res.message ?: "This verification code has expired. Request a new code."
                )
                else -> EmailOtpVerifyResult.InvalidOtp(
                    res.message ?: "Invalid OTP. Please check the 6-digit code sent to $trimmedEmail."
                )
            }
        } catch (e: Exception) {
            EmailOtpVerifyResult.Failed("Email OTP verification error: ${e.localizedMessage ?: "network error"}")
        }
    }

    /**
     * Refreshes the signed-in Firebase Authentication user and verifies `isEmailVerified` from the backend.
     */
    suspend fun verifyFirebaseEmailStatus(expectedEmail: String): EmailOtpVerifyResult {
        val user = runCatching { Firebase.auth.currentUser }.getOrNull()
            ?: return EmailOtpVerifyResult.Failed("Session expired. Please sign in again.")
        return try {
            user.reload().await()
            val liveEmail = user.email ?: expectedEmail.trim()
            if (user.isEmailVerified) {
                EmailOtpVerifyResult.Verified(
                    email = liveEmail,
                    message = "Email address ($liveEmail) is verified."
                )
            } else {
                EmailOtpVerifyResult.InvalidOtp(
                    "Email ($liveEmail) is not verified yet. Open the verification email in your inbox, tap the link, and check again."
                )
            }
        } catch (e: Exception) {
            EmailOtpVerifyResult.Failed(e.localizedMessage ?: "Unable to verify email status from Firebase Auth.")
        }
    }
}
