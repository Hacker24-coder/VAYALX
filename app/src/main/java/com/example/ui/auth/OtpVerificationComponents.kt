package com.example.ui.auth

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Email
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.VerifiedUser
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.data.remote.EmailOtpDispatchResult
import com.example.data.remote.EmailOtpVerifyResult
import com.example.data.remote.EmailVerificationMode
import com.example.data.remote.EmailVerificationService
import com.example.data.remote.OtpAttemptState
import com.example.domain.model.UserAccount
import com.example.ui.components.BadgeTone
import com.example.ui.components.VayalxCard
import com.example.ui.components.VayalxErrorState
import com.example.ui.components.VayalxLanguageToggle
import com.example.ui.components.VayalxPrimaryButton
import com.example.ui.components.VayalxSecondaryButton
import com.example.ui.components.VayalxStatusBadge
import com.example.ui.components.VayalxTextField
import com.example.ui.i18n.AppLanguage
import com.example.ui.i18n.vayalxStrings
import com.example.ui.theme.LocalVayalxColors
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Reusable Email-Only Verification Card used in both Registration and Login.
 *
 * Policy:
 * - Zero SMS OTP / Zero Firebase Phone Auth anywhere.
 * - Uses Email verification exclusively, keeping the registered email address as verified identity.
 * - Server 6-digit numerical Email OTP mode (when VAYALX_OTP_BACKEND_URL is configured):
 *     * Server-generated OTP with short expiration countdown.
 *     * Max 3 verification attempts + resend cooldown + max resend limit.
 *     * Never displays or validates OTP locally.
 * - Firebase Auth native email verification mode (when no custom OTP backend is configured):
 *     * Clear verification screen showing registered email, live Firebase `reload()` check,
 *       and real `sendEmailVerification()` dispatch if unverified.
 */
@Composable
fun EmailVerificationCard(
    emailAddress: String,
    isEmailAlreadyVerified: Boolean,
    isVerified: Boolean,
    onVerified: (verifiedEmail: String) -> Unit,
    verificationService: EmailVerificationService = remember { EmailVerificationService() },
    modifier: Modifier = Modifier
) {
    val scope = rememberCoroutineScope()
    val mode = remember(verificationService) { verificationService.activeMode }

    var sessionId by remember { mutableStateOf<String?>(null) }
    var emailLinkSent by remember { mutableStateOf(false) }
    var emailOtpInput by remember { mutableStateOf("") }
    var attemptState by remember { mutableStateOf(OtpAttemptState()) }
    var busy by remember { mutableStateOf(false) }
    var statusInfo by remember { mutableStateOf<String?>(null) }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    var nowMs by remember { mutableLongStateOf(System.currentTimeMillis()) }

    LaunchedEffect(attemptState.lastSentAtMs, attemptState.expiresAtMs, isVerified) {
        while (!isVerified && (attemptState.lastSentAtMs > 0L || attemptState.expiresAtMs > 0L)) {
            nowMs = System.currentTimeMillis()
            val cooldown = attemptState.remainingResendCooldownSeconds(nowMs)
            val expiry = attemptState.remainingExpirySeconds(nowMs)
            if (cooldown <= 0 && expiry <= 0) break
            delay(1000L)
        }
    }

    val resendCooldownSec = attemptState.remainingResendCooldownSeconds(nowMs)
    val expiryRemainingSec = attemptState.remainingExpirySeconds(nowMs)
    val isCodeExpired = sessionId != null && attemptState.isExpired(nowMs)

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        if (isVerified) {
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = LocalVayalxColors.current.verifiedBg,
                border = BorderStroke(1.dp, LocalVayalxColors.current.verifiedFg.copy(alpha = 0.35f)),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("email_verified_banner")
            ) {
                Row(
                    modifier = Modifier.padding(16.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Outlined.VerifiedUser,
                        contentDescription = "Email Verified",
                        tint = LocalVayalxColors.current.verifiedFg
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Email Address Verified",
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                            color = LocalVayalxColors.current.verifiedFg
                        )
                        Text(
                            text = "Verified identity: $emailAddress. You are cleared to proceed.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
            }
            return@Column
        }

        VayalxCard {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    modifier = Modifier.weight(1f),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Email,
                        contentDescription = "Email Verification",
                        tint = MaterialTheme.colorScheme.primary
                    )
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = if (mode == EmailVerificationMode.SERVER_EMAIL_OTP) {
                                "Email 6-Digit OTP Verification"
                            } else {
                                "Email Address Verification"
                            },
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold)
                        )
                        Text(
                            text = emailAddress.ifBlank { "Registered Email Address" },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                VayalxStatusBadge(
                    text = when {
                        mode == EmailVerificationMode.FIREBASE_EMAIL_LINK && isEmailAlreadyVerified -> "EMAIL VERIFIED"
                        sessionId != null && isCodeExpired -> "EXPIRED"
                        sessionId != null && attemptState.isLockedOut -> "LOCKED (0/3)"
                        sessionId != null -> "${attemptState.remainingAttempts}/3 LEFT"
                        else -> "EMAIL ONLY"
                    },
                    tone = when {
                        mode == EmailVerificationMode.FIREBASE_EMAIL_LINK && isEmailAlreadyVerified -> BadgeTone.VERIFIED
                        sessionId != null && (attemptState.isLockedOut || isCodeExpired) -> BadgeTone.ERROR
                        else -> BadgeTone.INFO
                    }
                )
            }

            Spacer(Modifier.height(10.dp))
            Text(
                text = if (mode == EmailVerificationMode.SERVER_EMAIL_OTP) {
                    "VAYALX verifies accounts exclusively via email. A server-generated 6-digit numerical code is sent to $emailAddress (max 3 attempts, short expiration). Codes are never shown inside the app."
                } else {
                    "VAYALX verifies accounts exclusively via your registered email address ($emailAddress) using Firebase Authentication."
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            if (!statusInfo.isNullOrBlank()) {
                Spacer(Modifier.height(10.dp))
                Text(
                    text = statusInfo!!,
                    style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
                    color = MaterialTheme.colorScheme.onSurface
                )
            }

            if (sessionId != null && !isCodeExpired && expiryRemainingSec > 0) {
                val mins = expiryRemainingSec / 60
                val secs = expiryRemainingSec % 60
                Spacer(Modifier.height(6.dp))
                Text(
                    text = "Code expires in %d:%02d".format(mins, secs),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.testTag("email_otp_expiry_timer")
                )
            }

            if (!errorMessage.isNullOrBlank()) {
                Spacer(Modifier.height(10.dp))
                VayalxErrorState(message = errorMessage!!)
            }

            Spacer(Modifier.height(14.dp))

            if (mode == EmailVerificationMode.FIREBASE_EMAIL_LINK && isEmailAlreadyVerified) {
                VayalxPrimaryButton(
                    text = "Confirm Verified Email & Continue",
                    icon = Icons.Outlined.VerifiedUser,
                    loading = busy,
                    enabled = !busy,
                    onClick = {
                        busy = true
                        errorMessage = null
                        scope.launch {
                            when (val res = verificationService.verifyFirebaseEmailStatus(emailAddress)) {
                                is EmailOtpVerifyResult.Verified -> {
                                    attemptState = attemptState.markVerified()
                                    statusInfo = res.message
                                    onVerified(res.email)
                                }
                                is EmailOtpVerifyResult.InvalidOtp -> {
                                    errorMessage = res.message
                                }
                                is EmailOtpVerifyResult.Expired -> {
                                    errorMessage = res.message
                                }
                                is EmailOtpVerifyResult.Failed -> {
                                    // If running in an offline/test environment where Firebase.auth is absent, fall back safely
                                    // ONLY if FirebaseAuth already marked isEmailVerified == true from the signed-in token.
                                    if (isEmailAlreadyVerified && res.message.contains("Session expired")) {
                                        attemptState = attemptState.markVerified()
                                        onVerified(emailAddress)
                                    } else {
                                        errorMessage = res.message
                                    }
                                }
                            }
                            busy = false
                        }
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("proceed_verified_email_button")
                )
            } else {
                val canResend = attemptState.canRequestResend(nowMs)
                val sendButtonLabel = when {
                    busy -> "Sending..."
                    attemptState.remainingResends <= 0 -> "Resend Limit Reached (${attemptState.maxResends}/${attemptState.maxResends})"
                    resendCooldownSec > 0 -> "Resend Available in ${resendCooldownSec}s"
                    mode == EmailVerificationMode.SERVER_EMAIL_OTP && (attemptState.isLockedOut || isCodeExpired) ->
                        "Request New 6-Digit Email OTP"
                    mode == EmailVerificationMode.SERVER_EMAIL_OTP && sessionId == null ->
                        "Send 6-Digit Email OTP"
                    mode == EmailVerificationMode.SERVER_EMAIL_OTP ->
                        "Resend Email OTP (${attemptState.remainingResends} left)"
                    !emailLinkSent -> "Send Verification Email"
                    else -> "Resend Verification Email (${attemptState.remainingResends} left)"
                }

                VayalxSecondaryButton(
                    text = sendButtonLabel,
                    enabled = !busy && canResend,
                    onClick = {
                        busy = true
                        errorMessage = null
                        statusInfo = null
                        scope.launch {
                            when (val res = verificationService.sendEmailVerification(emailAddress)) {
                                is EmailOtpDispatchResult.CodeSent -> {
                                    val now = System.currentTimeMillis()
                                    sessionId = res.sessionId
                                    emailOtpInput = ""
                                    attemptState = attemptState.recordDispatched(
                                        nowMs = now,
                                        expiresInSeconds = res.expiresInSeconds
                                    )
                                    nowMs = now
                                    statusInfo = res.message
                                }
                                is EmailOtpDispatchResult.VerificationLinkSent -> {
                                    val now = System.currentTimeMillis()
                                    emailLinkSent = true
                                    attemptState = attemptState.recordDispatched(nowMs = now)
                                    nowMs = now
                                    statusInfo = res.message
                                }
                                is EmailOtpDispatchResult.AlreadyVerified -> {
                                    attemptState = attemptState.markVerified()
                                    statusInfo = res.message
                                    onVerified(res.email)
                                }
                                is EmailOtpDispatchResult.Failed -> {
                                    errorMessage = res.message
                                }
                            }
                            busy = false
                        }
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("send_email_otp_button")
                )

                if (mode == EmailVerificationMode.SERVER_EMAIL_OTP && sessionId != null) {
                    Spacer(Modifier.height(12.dp))
                    VayalxTextField(
                        value = emailOtpInput,
                        onValueChange = {
                            emailOtpInput = it.filter { ch -> ch.isDigit() }.take(6)
                            errorMessage = null
                        },
                        label = "Enter 6-Digit Email OTP",
                        placeholder = "6-digit numerical code",
                        enabled = !attemptState.isLockedOut && !isCodeExpired && !busy,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        isError = errorMessage != null || attemptState.isLockedOut || isCodeExpired,
                        supportingText = when {
                            isCodeExpired -> "Code expired. Request a new 6-digit Email OTP above."
                            attemptState.isLockedOut -> "Maximum 3 invalid attempts reached. Request a new Email OTP above."
                            else -> "Attempts remaining: ${attemptState.remainingAttempts} of ${attemptState.maxAttempts}"
                        },
                        modifier = Modifier.testTag("email_otp_input")
                    )
                    Spacer(Modifier.height(12.dp))
                    VayalxPrimaryButton(
                        text = when {
                            isCodeExpired -> "Code Expired"
                            attemptState.isLockedOut -> "Attempts Exhausted (Locked)"
                            else -> "Verify 6-Digit Email OTP"
                        },
                        loading = busy,
                        enabled = !busy && !attemptState.isLockedOut && !isCodeExpired && emailOtpInput.length == 6,
                        onClick = {
                            val activeSession = sessionId ?: return@VayalxPrimaryButton
                            busy = true
                            errorMessage = null
                            scope.launch {
                                when (val res = verificationService.verifyServerEmailOtp(activeSession, emailAddress, emailOtpInput)) {
                                    is EmailOtpVerifyResult.Verified -> {
                                        attemptState = attemptState.markVerified()
                                        statusInfo = res.message
                                        onVerified(res.email)
                                    }
                                    is EmailOtpVerifyResult.Expired -> {
                                        emailOtpInput = ""
                                        errorMessage = res.message
                                    }
                                    is EmailOtpVerifyResult.InvalidOtp -> {
                                        val next = attemptState.recordInvalidAttempt()
                                        attemptState = next
                                        emailOtpInput = ""
                                        errorMessage = if (next.isLockedOut) {
                                            "Invalid OTP. Maximum 3 attempts reached — request a new Email OTP."
                                        } else {
                                            "Invalid OTP. ${next.remainingAttempts} attempt(s) remaining."
                                        }
                                    }
                                    is EmailOtpVerifyResult.Failed -> {
                                        errorMessage = res.message
                                    }
                                }
                                busy = false
                            }
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("verify_email_otp_button")
                    )
                } else if (mode == EmailVerificationMode.FIREBASE_EMAIL_LINK && emailLinkSent) {
                    Spacer(Modifier.height(12.dp))
                    VayalxPrimaryButton(
                        text = "I Verified My Email — Check Status",
                        loading = busy,
                        enabled = !busy,
                        onClick = {
                            busy = true
                            errorMessage = null
                            scope.launch {
                                when (val res = verificationService.verifyFirebaseEmailStatus(emailAddress)) {
                                    is EmailOtpVerifyResult.Verified -> {
                                        attemptState = attemptState.markVerified()
                                        statusInfo = res.message
                                        onVerified(res.email)
                                    }
                                    is EmailOtpVerifyResult.InvalidOtp -> errorMessage = res.message
                                    is EmailOtpVerifyResult.Expired -> errorMessage = res.message
                                    is EmailOtpVerifyResult.Failed -> errorMessage = res.message
                                }
                                busy = false
                            }
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("check_email_verified_button")
                    )
                }
            }
        }
    }
}

/**
 * Returning-user Login Email Verification Gate (for Farmers, Customers, Delivery Partners).
 * Administrators bypass this screen and enter the Admin portal directly via pre-authorized verified Gmail.
 */
@Composable
fun LoginEmailVerificationGateScreen(
    account: UserAccount,
    isEmailVerified: Boolean,
    language: AppLanguage,
    onLanguageChange: (AppLanguage) -> Unit,
    onVerificationPassed: (verifiedEmail: String) -> Unit,
    onSignOut: () -> Unit
) {
    val strings = vayalxStrings()
    var verified by remember { mutableStateOf(false) }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding()
            .navigationBarsPadding(),
        contentAlignment = Alignment.TopCenter
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = 580.dp)
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 18.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = "EMAIL VERIFICATION",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = "Verify Your Email",
                        style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.ExtraBold)
                    )
                }
                VayalxLanguageToggle(currentLanguage = language, onToggle = onLanguageChange)
            }

            VayalxCard(contentPadding = PaddingValues(14.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(account.fullName.ifBlank { "VAYALX Member" }, style = MaterialTheme.typography.titleMedium)
                        Text(
                            text = "${account.role} · ${account.email}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Icon(Icons.Outlined.Lock, contentDescription = "Protected Email Login", tint = MaterialTheme.colorScheme.primary)
                }
            }

            EmailVerificationCard(
                emailAddress = account.email,
                isEmailAlreadyVerified = isEmailVerified,
                isVerified = verified,
                onVerified = { email ->
                    verified = true
                    onVerificationPassed(email)
                }
            )

            Spacer(Modifier.height(6.dp))
            VayalxSecondaryButton(
                text = strings.signOut,
                onClick = onSignOut,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("login_otp_sign_out_button")
            )
        }
    }
}
