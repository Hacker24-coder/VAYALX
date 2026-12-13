package com.example.data.remote

import android.app.Activity
import com.example.BuildConfig
import com.google.firebase.Firebase
import com.google.firebase.FirebaseException
import com.google.firebase.auth.FirebaseAuthInvalidCredentialsException
import com.google.firebase.auth.FirebaseAuthUserCollisionException
import com.google.firebase.auth.PhoneAuthCredential
import com.google.firebase.auth.PhoneAuthOptions
import com.google.firebase.auth.PhoneAuthProvider
import com.google.firebase.auth.auth
import com.squareup.moshi.JsonClass
import com.squareup.moshi.Moshi
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import kotlinx.coroutines.CancellableContinuation
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.tasks.await
import okhttp3.OkHttpClient
import retrofit2.Retrofit
import retrofit2.converter.moshi.MoshiConverterFactory
import retrofit2.http.Body
import retrofit2.http.Header
import retrofit2.http.POST
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume

enum class OtpChannel {
    PHONE_SMS,
    EMAIL
}

/**
 * Pure attempt counter enforcing strict 3-attempt maximum per dispatched OTP.
 * Never reveals or stores any OTP code on the client.
 */
data class OtpAttemptState(
    val maxAttempts: Int = MAX_OTP_ATTEMPTS,
    val failedAttempts: Int = 0,
    val verified: Boolean = false
) {
    val remainingAttempts: Int
        get() = (maxAttempts - failedAttempts).coerceAtLeast(0)

    val isLockedOut: Boolean
        get() = !verified && failedAttempts >= maxAttempts

    fun recordInvalidAttempt(): OtpAttemptState {
        if (verified) return this
        return copy(failedAttempts = (failedAttempts + 1).coerceAtMost(maxAttempts))
    }

    fun markVerified(): OtpAttemptState = copy(verified = true)

    fun resetForNewCode(): OtpAttemptState = OtpAttemptState(maxAttempts = maxAttempts)

    companion object {
        const val MAX_OTP_ATTEMPTS = 3
    }
}

object OtpContactValidator {
    private val EMAIL_REGEX = Regex("^[A-Za-z0-9+_.-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,}$")
    private val INDIAN_MOBILE_10_REGEX = Regex("^[6-9]\\d{9}$")
    private val E164_REGEX = Regex("^\\+[1-9]\\d{9,14}$")

    fun normalizeToE164Phone(rawInput: String): String? {
        val trimmed = rawInput.trim()
        if (trimmed.isBlank()) return null
        val cleaned = trimmed.replace(Regex("[\\s()-]"), "")
        if (cleaned.startsWith("+")) {
            return if (E164_REGEX.matches(cleaned)) cleaned else null
        }
        val digits = cleaned.filter { it.isDigit() }
        return when {
            digits.length == 10 && INDIAN_MOBILE_10_REGEX.matches(digits) -> "+91$digits"
            digits.length == 11 && digits.startsWith("0") && INDIAN_MOBILE_10_REGEX.matches(digits.substring(1)) -> "+91${digits.substring(1)}"
            digits.length == 12 && digits.startsWith("91") && INDIAN_MOBILE_10_REGEX.matches(digits.substring(2)) -> "+$digits"
            else -> null
        }
    }

    fun isValidEmail(rawEmail: String): Boolean =
        EMAIL_REGEX.matches(rawEmail.trim())

    fun isValidSixDigitOtp(rawCode: String): Boolean {
        val code = rawCode.trim()
        return code.length == 6 && code.all { it.isDigit() }
    }
}

sealed interface OtpDispatchResult {
    data class CodeSent(
        val channel: OtpChannel,
        val destination: String,
        val verificationId: String,
        val resendToken: PhoneAuthProvider.ForceResendingToken? = null,
        val deliveryMechanism: String
    ) : OtpDispatchResult

    data class AutoVerified(
        val channel: OtpChannel,
        val destination: String,
        val message: String
    ) : OtpDispatchResult

    data class VerificationLinkSent(
        val email: String,
        val message: String
    ) : OtpDispatchResult

    data class Failed(val message: String) : OtpDispatchResult
}

sealed interface OtpVerifyResult {
    data class Verified(val message: String) : OtpVerifyResult
    data class InvalidOtp(val message: String) : OtpVerifyResult
    data class Failed(val message: String) : OtpVerifyResult
}

@JsonClass(generateAdapter = true)
data class RemoteOtpSendRequest(
    val channel: String,
    val destination: String
)

@JsonClass(generateAdapter = true)
data class RemoteOtpSendResponse(
    val sessionId: String,
    val status: String,
    val message: String? = null
)

@JsonClass(generateAdapter = true)
data class RemoteOtpVerifyRequest(
    val sessionId: String,
    val channel: String,
    val destination: String,
    val otpCode: String
)

@JsonClass(generateAdapter = true)
data class RemoteOtpVerifyResponse(
    val verified: Boolean,
    val message: String? = null
)

private interface CustomOtpBackendApi {
    @POST("otp/send")
    suspend fun sendOtp(
        @Header("Authorization") bearerToken: String,
        @Body request: RemoteOtpSendRequest
    ): RemoteOtpSendResponse

    @POST("otp/verify")
    suspend fun verifyOtp(
        @Header("Authorization") bearerToken: String,
        @Body request: RemoteOtpVerifyRequest
    ): RemoteOtpVerifyResponse
}

/**
 * Real out-of-band OTP & Identity Verification service.
 * - NEVER generates, stores, logs, displays, or locally notifies any OTP code inside the app.
 * - Dispatches real SMS OTPs directly to the user's phone number via Firebase Phone Auth
 *   (or a configured HTTPS OTP backend).
 * - Supports verified Email ID pass-through, Firebase Email Verification links, or custom Email OTP.
 */
class OtpVerificationService(
    private val otpBackendUrl: String = BuildConfig.VAYALX_OTP_BACKEND_URL
) {
    val isCustomOtpBackendConfigured: Boolean
        get() {
            val trimmed = otpBackendUrl.trim()
            return trimmed.isNotBlank() &&
                !trimmed.startsWith("YOUR_") &&
                trimmed.startsWith("https://")
        }

    private fun buildCustomBackendApi(): CustomOtpBackendApi? {
        if (!isCustomOtpBackendConfigured) return null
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
            .create(CustomOtpBackendApi::class.java)
    }

    /**
     * Dispatches a real SMS OTP directly to the user's phone number.
     * Prefers custom HTTPS OTP backend when configured; otherwise uses Firebase Phone Auth SMS.
     */
    suspend fun sendPhoneSmsOtp(
        activity: Activity?,
        rawPhoneNumber: String,
        forceResendToken: PhoneAuthProvider.ForceResendingToken? = null
    ): OtpDispatchResult {
        val e164Phone = OtpContactValidator.normalizeToE164Phone(rawPhoneNumber)
            ?: return OtpDispatchResult.Failed("Enter a valid 10-digit mobile number (e.g., +91 9876543210).")

        val customApi = buildCustomBackendApi()
        if (customApi != null) {
            return try {
                val idToken = Firebase.auth.currentUser?.getIdToken(false)?.await()?.token.orEmpty()
                val res = customApi.sendOtp(
                    bearerToken = "Bearer $idToken",
                    request = RemoteOtpSendRequest(channel = "SMS", destination = e164Phone)
                )
                if (res.sessionId.isNotBlank()) {
                    OtpDispatchResult.CodeSent(
                        channel = OtpChannel.PHONE_SMS,
                        destination = e164Phone,
                        verificationId = "backend:${res.sessionId}",
                        deliveryMechanism = "SMS sent to $e164Phone"
                    )
                } else {
                    OtpDispatchResult.Failed(res.message ?: "Unable to dispatch SMS OTP.")
                }
            } catch (e: Exception) {
                OtpDispatchResult.Failed("SMS OTP gateway unreachable: ${e.localizedMessage ?: "check network"}")
            }
        }

        if (activity == null) {
            return OtpDispatchResult.Failed("Unable to launch SMS verification from this context. Please try again.")
        }

        return suspendCancellableCoroutine { cont: CancellableContinuation<OtpDispatchResult> ->
            val callbacks = object : PhoneAuthProvider.OnVerificationStateChangedCallbacks() {
                override fun onVerificationCompleted(credential: PhoneAuthCredential) {
                    if (cont.isActive) {
                        val autoCode = credential.smsCode
                        if (!autoCode.isNullOrBlank()) {
                            cont.resume(
                                OtpDispatchResult.AutoVerified(
                                    channel = OtpChannel.PHONE_SMS,
                                    destination = e164Phone,
                                    message = "Mobile number $e164Phone verified automatically via SMS."
                                )
                            )
                        } else {
                            cont.resume(
                                OtpDispatchResult.AutoVerified(
                                    channel = OtpChannel.PHONE_SMS,
                                    destination = e164Phone,
                                    message = "Mobile number $e164Phone verified via device carrier verification."
                                )
                            )
                        }
                    }
                }

                override fun onVerificationFailed(e: FirebaseException) {
                    if (cont.isActive) {
                        val friendly = when {
                            e.message?.contains("BILLING_NOT_ENABLED", ignoreCase = true) == true ||
                                e.message?.contains("OPERATION_NOT_ALLOWED", ignoreCase = true) == true ->
                                "Firebase Phone SMS is not enabled on this project yet. Enable Phone Sign-In in Firebase Console or verify using your Email ID below."
                            e.message?.contains("TOO_MANY_REQUESTS", ignoreCase = true) == true ->
                                "Too many SMS requests for this number. Please wait before trying again or verify with your Email ID."
                            else -> e.localizedMessage ?: "Unable to send SMS OTP to $e164Phone."
                        }
                        cont.resume(OtpDispatchResult.Failed(friendly))
                    }
                }

                override fun onCodeSent(
                    verificationId: String,
                    token: PhoneAuthProvider.ForceResendingToken
                ) {
                    if (cont.isActive) {
                        cont.resume(
                            OtpDispatchResult.CodeSent(
                                channel = OtpChannel.PHONE_SMS,
                                destination = e164Phone,
                                verificationId = verificationId,
                                resendToken = token,
                                deliveryMechanism = "Real SMS OTP sent to $e164Phone"
                            )
                        )
                    }
                }
            }

            try {
                val optionsBuilder = PhoneAuthOptions.newBuilder(Firebase.auth)
                    .setPhoneNumber(e164Phone)
                    .setTimeout(60L, TimeUnit.SECONDS)
                    .setActivity(activity)
                    .setCallbacks(callbacks)
                if (forceResendToken != null) {
                    optionsBuilder.setForceResendingToken(forceResendToken)
                }
                PhoneAuthProvider.verifyPhoneNumber(optionsBuilder.build())
            } catch (e: Exception) {
                if (cont.isActive) {
                    cont.resume(
                        OtpDispatchResult.Failed(
                            e.localizedMessage ?: "Unable to start SMS OTP delivery to $e164Phone."
                        )
                    )
                }
            }
        }
    }

    /**
     * Verifies the 6-digit SMS OTP entered by the user against Firebase Phone Auth
     * (or the configured OTP backend). Rejects any invalid OTP.
     */
    suspend fun verifyPhoneSmsOtp(
        verificationId: String,
        destinationPhone: String,
        enteredCode: String
    ): OtpVerifyResult {
        val code = enteredCode.trim()
        if (!OtpContactValidator.isValidSixDigitOtp(code)) {
            return OtpVerifyResult.InvalidOtp("Invalid OTP. Please enter the 6-digit code sent via SMS.")
        }

        if (verificationId.startsWith("backend:")) {
            val api = buildCustomBackendApi()
                ?: return OtpVerifyResult.Failed("OTP backend is no longer configured.")
            return try {
                val idToken = Firebase.auth.currentUser?.getIdToken(false)?.await()?.token.orEmpty()
                val res = api.verifyOtp(
                    bearerToken = "Bearer $idToken",
                    request = RemoteOtpVerifyRequest(
                        sessionId = verificationId.removePrefix("backend:"),
                        channel = "SMS",
                        destination = destinationPhone,
                        otpCode = code
                    )
                )
                if (res.verified) {
                    OtpVerifyResult.Verified(res.message ?: "Mobile number verified via SMS OTP.")
                } else {
                    OtpVerifyResult.InvalidOtp(res.message ?: "Invalid OTP.")
                }
            } catch (e: Exception) {
                OtpVerifyResult.Failed("Verification service error: ${e.localizedMessage ?: "network error"}")
            }
        }

        val currentUser = Firebase.auth.currentUser
            ?: return OtpVerifyResult.Failed("Session expired. Please sign in again.")

        return try {
            val credential = PhoneAuthProvider.getCredential(verificationId, code)
            currentUser.updatePhoneNumber(credential).await()
            OtpVerifyResult.Verified("Mobile number $destinationPhone verified via SMS OTP.")
        } catch (e: FirebaseAuthInvalidCredentialsException) {
            OtpVerifyResult.InvalidOtp("Invalid OTP. The code entered does not match the SMS sent to $destinationPhone.")
        } catch (e: FirebaseAuthUserCollisionException) {
            // Phone credential was valid, already linked to another Firebase account; do not leak code or block valid OTP match
            OtpVerifyResult.Failed("This phone number is already linked to a different VAYALX account. Use another number or verify with Email ID.")
        } catch (e: Exception) {
            val msg = e.localizedMessage ?: "Could not verify SMS OTP."
            if (msg.contains("invalid", ignoreCase = true) || msg.contains("expired", ignoreCase = true)) {
                OtpVerifyResult.InvalidOtp("Invalid or expired OTP. Please check the SMS sent to $destinationPhone.")
            } else {
                OtpVerifyResult.Failed(msg)
            }
        }
    }

    /**
     * Dispatches a real Email OTP (when custom HTTPS OTP backend is configured)
     * or sends a real Firebase Auth email verification message directly to the user's inbox.
     * NEVER displays any verification code in the app UI.
     */
    suspend fun sendEmailVerificationOrOtp(email: String): OtpDispatchResult {
        val trimmed = email.trim()
        if (!OtpContactValidator.isValidEmail(trimmed)) {
            return OtpDispatchResult.Failed("A valid email address is required.")
        }

        val customApi = buildCustomBackendApi()
        if (customApi != null) {
            return try {
                val idToken = Firebase.auth.currentUser?.getIdToken(false)?.await()?.token.orEmpty()
                val res = customApi.sendOtp(
                    bearerToken = "Bearer $idToken",
                    request = RemoteOtpSendRequest(channel = "EMAIL", destination = trimmed)
                )
                if (res.sessionId.isNotBlank()) {
                    OtpDispatchResult.CodeSent(
                        channel = OtpChannel.EMAIL,
                        destination = trimmed,
                        verificationId = "backend:${res.sessionId}",
                        deliveryMechanism = "Email OTP sent to $trimmed"
                    )
                } else {
                    OtpDispatchResult.Failed(res.message ?: "Unable to dispatch Email OTP.")
                }
            } catch (e: Exception) {
                OtpDispatchResult.Failed("Email OTP service unreachable: ${e.localizedMessage ?: "check network"}")
            }
        }

        val user = Firebase.auth.currentUser
            ?: return OtpDispatchResult.Failed("No active session found. Please sign in again.")

        return try {
            user.reload().await()
            if (user.isEmailVerified) {
                OtpDispatchResult.AutoVerified(
                    channel = OtpChannel.EMAIL,
                    destination = trimmed,
                    message = "Your Email ID ($trimmed) is already verified. You may proceed."
                )
            } else {
                user.sendEmailVerification().await()
                OtpDispatchResult.VerificationLinkSent(
                    email = trimmed,
                    message = "Verification email sent to $trimmed. Open your email inbox, tap the verification link, and then tap 'Check Email Status'."
                )
            }
        } catch (e: Exception) {
            OtpDispatchResult.Failed(e.localizedMessage ?: "Unable to send verification email to $trimmed.")
        }
    }

    suspend fun verifyEmailOtpOrStatus(
        verificationId: String?,
        email: String,
        enteredCode: String
    ): OtpVerifyResult {
        if (verificationId != null && verificationId.startsWith("backend:")) {
            val code = enteredCode.trim()
            if (!OtpContactValidator.isValidSixDigitOtp(code)) {
                return OtpVerifyResult.InvalidOtp("Invalid OTP. Enter the 6-digit code sent to $email.")
            }
            val api = buildCustomBackendApi()
                ?: return OtpVerifyResult.Failed("Email OTP service is not configured.")
            return try {
                val idToken = Firebase.auth.currentUser?.getIdToken(false)?.await()?.token.orEmpty()
                val res = api.verifyOtp(
                    bearerToken = "Bearer $idToken",
                    request = RemoteOtpVerifyRequest(
                        sessionId = verificationId.removePrefix("backend:"),
                        channel = "EMAIL",
                        destination = email,
                        otpCode = code
                    )
                )
                if (res.verified) {
                    OtpVerifyResult.Verified(res.message ?: "Email ID $email verified via OTP.")
                } else {
                    OtpVerifyResult.InvalidOtp(res.message ?: "Invalid OTP.")
                }
            } catch (e: Exception) {
                OtpVerifyResult.Failed("Email OTP verification error: ${e.localizedMessage ?: "network error"}")
            }
        }

        val user = Firebase.auth.currentUser
            ?: return OtpVerifyResult.Failed("Session expired. Please sign in again.")
        return try {
            user.reload().await()
            if (user.isEmailVerified) {
                OtpVerifyResult.Verified("Email ID (${user.email ?: email}) is verified.")
            } else {
                OtpVerifyResult.InvalidOtp("Email not verified yet. Please click the verification link sent to $email.")
            }
        } catch (e: Exception) {
            OtpVerifyResult.Failed(e.localizedMessage ?: "Unable to refresh email verification status.")
        }
    }
}
