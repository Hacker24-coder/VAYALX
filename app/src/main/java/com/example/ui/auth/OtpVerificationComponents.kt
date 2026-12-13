package com.example.ui.auth

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Email
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.PhoneAndroid
import androidx.compose.material.icons.outlined.VerifiedUser
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.data.remote.OtpAttemptState
import com.example.data.remote.OtpChannel
import com.example.data.remote.OtpContactValidator
import com.example.data.remote.OtpDispatchResult
import com.example.data.remote.OtpVerificationService
import com.example.data.remote.OtpVerifyResult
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
import com.google.firebase.auth.PhoneAuthProvider
import kotlinx.coroutines.launch

internal fun Context.findActivity(): Activity? {
    var cur: Context? = this
    while (cur is ContextWrapper) {
        if (cur is Activity) return cur
        cur = cur.baseContext
    }
    return null
}

/**
 * Reusable real OTP / Identity Verification component used in both Login and Registration.
 * - Any ONE channel (Mobile SMS OTP OR Email ID verification/OTP) is compulsory.
 * - NEVER generates, stores, logs, or displays any OTP code inside the app UI or local notifications.
 * - Sends real SMS OTP to the user's phone number via Firebase Phone Auth (or configured HTTPS OTP backend).
 * - Strictly enforces maximum 3 attempts per dispatched OTP code; locks out on 3rd wrong attempt.
 * - Does NOT send any SMS OTP when the user verifies with their Email ID or is already verified.
 */
@Composable
fun ContactOtpVerificationCard(
    phoneNumber: String,
    onPhoneNumberChange: ((String) -> Unit)?,
    emailAddress: String,
    isEmailAlreadyVerified: Boolean,
    isVerified: Boolean,
    verifiedChannel: OtpChannel?,
    onVerified: (channel: OtpChannel, destination: String) -> Unit,
    otpService: OtpVerificationService = remember { OtpVerificationService() },
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val activity = remember(context) { context.findActivity() }
    val scope = rememberCoroutineScope()

    var selectedChannel by remember {
        mutableStateOf(OtpChannel.PHONE_SMS)
    }

    // Phone SMS OTP session state (NO OTP code is ever held or shown on client)
    var phoneVerificationId by remember { mutableStateOf<String?>(null) }
    var phoneResendToken by remember { mutableStateOf<PhoneAuthProvider.ForceResendingToken?>(null) }
    var phoneDispatchedTo by remember { mutableStateOf<String?>(null) }
    var phoneOtpInput by remember { mutableStateOf("") }
    var phoneAttemptState by remember { mutableStateOf(OtpAttemptState()) }
    var phoneBusy by remember { mutableStateOf(false) }
    var phoneStatusInfo by remember { mutableStateOf<String?>(null) }
    var phoneError by remember { mutableStateOf<String?>(null) }

    // Email verification / OTP session state
    var emailVerificationId by remember { mutableStateOf<String?>(null) }
    var emailLinkSent by remember { mutableStateOf(false) }
    var emailOtpInput by remember { mutableStateOf("") }
    var emailAttemptState by remember { mutableStateOf(OtpAttemptState()) }
    var emailBusy by remember { mutableStateOf(false) }
    var emailStatusInfo by remember { mutableStateOf<String?>(null) }
    var emailError by remember { mutableStateOf<String?>(null) }

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // Channel selector: Either Phone SMS OTP OR Email ID verification (any ONE is compulsory)
        VayalxCard {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = "Choose Verification Channel",
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold)
                    )
                    Text(
                        text = "Verify via either Mobile SMS OTP or Email ID (any one is compulsory). OTPs are never shown inside the app.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                VayalxStatusBadge(
                    text = if (isVerified) "VERIFIED" else "REQUIRED",
                    tone = if (isVerified) BadgeTone.VERIFIED else BadgeTone.PENDING
                )
            }
            Spacer(Modifier.height(12.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                FilterChip(
                    selected = selectedChannel == OtpChannel.PHONE_SMS,
                    onClick = { selectedChannel = OtpChannel.PHONE_SMS },
                    label = { Text("Mobile SMS OTP") },
                    leadingIcon = { Icon(Icons.Outlined.PhoneAndroid, contentDescription = null, modifier = Modifier.size(18.dp)) },
                    modifier = Modifier.weight(1f).testTag("otp_channel_phone")
                )
                FilterChip(
                    selected = selectedChannel == OtpChannel.EMAIL,
                    onClick = { selectedChannel = OtpChannel.EMAIL },
                    label = { Text("Email ID") },
                    leadingIcon = { Icon(Icons.Outlined.Email, contentDescription = null, modifier = Modifier.size(18.dp)) },
                    modifier = Modifier.weight(1f).testTag("otp_channel_email")
                )
            }
        }

        if (isVerified) {
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = LocalVayalxColors.current.verifiedBg,
                border = BorderStroke(1.dp, LocalVayalxColors.current.verifiedFg.copy(alpha = 0.35f)),
                modifier = Modifier.fillMaxWidth().testTag("otp_verified_banner")
            ) {
                Row(
                    modifier = Modifier.padding(16.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Outlined.VerifiedUser,
                        contentDescription = "Verified",
                        tint = LocalVayalxColors.current.verifiedFg
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = if (verifiedChannel == OtpChannel.PHONE_SMS) "Mobile Number Verified via SMS OTP" else "Email ID Verified",
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                            color = LocalVayalxColors.current.verifiedFg
                        )
                        Text(
                            text = if (verifiedChannel == OtpChannel.PHONE_SMS) {
                                "Verified destination: ${phoneDispatchedTo ?: phoneNumber.trim()}. No further OTP will be sent."
                            } else {
                                "Verified email: $emailAddress. You are cleared to proceed."
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
            }
            return@Column
        }

        if (selectedChannel == OtpChannel.PHONE_SMS) {
            VayalxCard {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Mobile SMS OTP", style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold))
                        Text(
                            text = "Real SMS code sent directly to your mobile number (max 3 attempts).",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    if (phoneVerificationId != null) {
                        VayalxStatusBadge(
                            text = if (phoneAttemptState.isLockedOut) "LOCKED (0/3)" else "${phoneAttemptState.remainingAttempts}/3 LEFT",
                            tone = if (phoneAttemptState.isLockedOut) BadgeTone.ERROR else BadgeTone.INFO
                        )
                    }
                }
                Spacer(Modifier.height(12.dp))

                if (onPhoneNumberChange != null) {
                    VayalxTextField(
                        value = phoneNumber,
                        onValueChange = { updated ->
                            onPhoneNumberChange(updated)
                            phoneVerificationId = null
                            phoneDispatchedTo = null
                            phoneOtpInput = ""
                            phoneAttemptState = OtpAttemptState()
                            phoneError = null
                            phoneStatusInfo = null
                        },
                        label = "Mobile Number (+91)",
                        placeholder = "+91 9876543210",
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                        modifier = Modifier.testTag("login_otp_phone_input")
                    )
                    Spacer(Modifier.height(12.dp))
                } else {
                    Text(
                        text = "Destination Number: ${OtpContactValidator.normalizeToE164Phone(phoneNumber) ?: phoneNumber.trim()}",
                        style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold)
                    )
                    Spacer(Modifier.height(10.dp))
                }

                if (!phoneStatusInfo.isNullOrBlank()) {
                    Text(
                        text = phoneStatusInfo!!,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Spacer(Modifier.height(10.dp))
                }

                if (!phoneError.isNullOrBlank()) {
                    VayalxErrorState(message = phoneError!!)
                    Spacer(Modifier.height(10.dp))
                }

                VayalxSecondaryButton(
                    text = when {
                        phoneBusy -> "Sending SMS OTP..."
                        phoneAttemptState.isLockedOut -> "Request New SMS OTP"
                        phoneVerificationId == null -> "Send SMS OTP to Number"
                        else -> "Resend SMS OTP"
                    },
                    enabled = !phoneBusy && !isVerified,
                    onClick = {
                        val normalized = OtpContactValidator.normalizeToE164Phone(phoneNumber)
                        if (normalized == null) {
                            phoneError = "Enter a valid 10-digit mobile number (e.g., +91 9876543210)."
                            return@VayalxSecondaryButton
                        }
                        phoneBusy = true
                        phoneError = null
                        phoneStatusInfo = null
                        scope.launch {
                            when (val result = otpService.sendPhoneSmsOtp(activity, normalized, phoneResendToken)) {
                                is OtpDispatchResult.CodeSent -> {
                                    phoneVerificationId = result.verificationId
                                    phoneResendToken = result.resendToken
                                    phoneDispatchedTo = result.destination
                                    phoneOtpInput = ""
                                    phoneAttemptState = OtpAttemptState()
                                    phoneStatusInfo = "SMS OTP sent to ${result.destination}. Check your SMS inbox — for security, the OTP is never shown in this app."
                                }
                                is OtpDispatchResult.AutoVerified -> {
                                    phoneDispatchedTo = result.destination
                                    phoneAttemptState = phoneAttemptState.markVerified()
                                    phoneStatusInfo = result.message
                                    onVerified(OtpChannel.PHONE_SMS, result.destination)
                                }
                                is OtpDispatchResult.VerificationLinkSent -> {
                                    phoneStatusInfo = result.message
                                }
                                is OtpDispatchResult.Failed -> {
                                    phoneError = result.message
                                }
                            }
                            phoneBusy = false
                        }
                    },
                    modifier = Modifier.fillMaxWidth().testTag("send_phone_otp_button")
                )

                if (phoneVerificationId != null) {
                    Spacer(Modifier.height(12.dp))
                    VayalxTextField(
                        value = phoneOtpInput,
                        onValueChange = {
                            phoneOtpInput = it.filter { ch -> ch.isDigit() }.take(6)
                            phoneError = null
                        },
                        label = "Enter 6-digit SMS OTP",
                        placeholder = "6-digit code from SMS",
                        enabled = !phoneAttemptState.isLockedOut && !phoneBusy,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        isError = phoneError != null || phoneAttemptState.isLockedOut,
                        supportingText = if (phoneAttemptState.isLockedOut) {
                            "Maximum 3 invalid attempts reached. Tap 'Request New SMS OTP' or verify with Email ID."
                        } else {
                            "Attempts remaining: ${phoneAttemptState.remainingAttempts} of ${phoneAttemptState.maxAttempts}"
                        },
                        modifier = Modifier.testTag("phone_otp_input")
                    )
                    Spacer(Modifier.height(12.dp))
                    VayalxPrimaryButton(
                        text = if (phoneAttemptState.isLockedOut) "Attempts Exhausted (Locked)" else "Verify SMS OTP",
                        loading = phoneBusy,
                        enabled = !phoneBusy && !phoneAttemptState.isLockedOut && phoneOtpInput.length == 6,
                        onClick = {
                            val verId = phoneVerificationId ?: return@VayalxPrimaryButton
                            val dest = phoneDispatchedTo ?: phoneNumber.trim()
                            phoneBusy = true
                            phoneError = null
                            scope.launch {
                                when (val res = otpService.verifyPhoneSmsOtp(verId, dest, phoneOtpInput)) {
                                    is OtpVerifyResult.Verified -> {
                                        phoneAttemptState = phoneAttemptState.markVerified()
                                        phoneStatusInfo = res.message
                                        onVerified(OtpChannel.PHONE_SMS, dest)
                                    }
                                    is OtpVerifyResult.InvalidOtp -> {
                                        val nextState = phoneAttemptState.recordInvalidAttempt()
                                        phoneAttemptState = nextState
                                        phoneOtpInput = ""
                                        phoneError = if (nextState.isLockedOut) {
                                            "Invalid OTP. Maximum 3 attempts reached — access denied for this code. Request a new SMS OTP or switch to Email ID."
                                        } else {
                                            "Invalid OTP. ${nextState.remainingAttempts} attempt(s) remaining."
                                        }
                                    }
                                    is OtpVerifyResult.Failed -> {
                                        phoneError = res.message
                                    }
                                }
                                phoneBusy = false
                            }
                        },
                        modifier = Modifier.fillMaxWidth().testTag("verify_phone_otp_button")
                    )
                }
            }
        } else {
            // EMAIL VERIFICATION / EMAIL OTP CHANNEL
            VayalxCard {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Email ID Verification", style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold))
                        Text(
                            text = emailAddress.ifBlank { "Signed-in Google Email" },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    VayalxStatusBadge(
                        text = when {
                            isEmailAlreadyVerified && !otpService.isCustomOtpBackendConfigured -> "EMAIL VERIFIED"
                            emailVerificationId != null && emailAttemptState.isLockedOut -> "LOCKED (0/3)"
                            emailVerificationId != null -> "${emailAttemptState.remainingAttempts}/3 LEFT"
                            else -> "EMAIL"
                        },
                        tone = if (isEmailAlreadyVerified && !otpService.isCustomOtpBackendConfigured) BadgeTone.VERIFIED else BadgeTone.INFO
                    )
                }
                Spacer(Modifier.height(12.dp))

                if (!emailStatusInfo.isNullOrBlank()) {
                    Text(
                        text = emailStatusInfo!!,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Spacer(Modifier.height(10.dp))
                }
                if (!emailError.isNullOrBlank()) {
                    VayalxErrorState(message = emailError!!)
                    Spacer(Modifier.height(10.dp))
                }

                if (isEmailAlreadyVerified && !otpService.isCustomOtpBackendConfigured) {
                    Text(
                        text = "Your Google Email ID ($emailAddress) is already verified. You can proceed directly without requesting an SMS OTP.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(12.dp))
                    VayalxPrimaryButton(
                        text = "Proceed with Verified Email",
                        icon = Icons.Outlined.VerifiedUser,
                        onClick = {
                            emailAttemptState = emailAttemptState.markVerified()
                            onVerified(OtpChannel.EMAIL, emailAddress)
                        },
                        modifier = Modifier.fillMaxWidth().testTag("proceed_verified_email_button")
                    )
                } else {
                    VayalxSecondaryButton(
                        text = when {
                            emailBusy -> "Sending..."
                            otpService.isCustomOtpBackendConfigured && emailAttemptState.isLockedOut -> "Request New Email OTP"
                            otpService.isCustomOtpBackendConfigured && emailVerificationId == null -> "Send Email OTP"
                            otpService.isCustomOtpBackendConfigured -> "Resend Email OTP"
                            !emailLinkSent -> "Send Verification Email"
                            else -> "Resend Verification Email"
                        },
                        enabled = !emailBusy,
                        onClick = {
                            emailBusy = true
                            emailError = null
                            emailStatusInfo = null
                            scope.launch {
                                when (val res = otpService.sendEmailVerificationOrOtp(emailAddress)) {
                                    is OtpDispatchResult.CodeSent -> {
                                        emailVerificationId = res.verificationId
                                        emailOtpInput = ""
                                        emailAttemptState = OtpAttemptState()
                                        emailStatusInfo = "Email OTP sent to ${res.destination}. Check your email inbox — OTP is never shown in this app."
                                    }
                                    is OtpDispatchResult.AutoVerified -> {
                                        emailAttemptState = emailAttemptState.markVerified()
                                        emailStatusInfo = res.message
                                        onVerified(OtpChannel.EMAIL, res.destination)
                                    }
                                    is OtpDispatchResult.VerificationLinkSent -> {
                                        emailLinkSent = true
                                        emailStatusInfo = res.message
                                    }
                                    is OtpDispatchResult.Failed -> {
                                        emailError = res.message
                                    }
                                }
                                emailBusy = false
                            }
                        },
                        modifier = Modifier.fillMaxWidth().testTag("send_email_otp_button")
                    )

                    if (emailVerificationId != null) {
                        Spacer(Modifier.height(12.dp))
                        VayalxTextField(
                            value = emailOtpInput,
                            onValueChange = {
                                emailOtpInput = it.filter { ch -> ch.isDigit() }.take(6)
                                emailError = null
                            },
                            label = "Enter 6-digit Email OTP",
                            placeholder = "6-digit code from email",
                            enabled = !emailAttemptState.isLockedOut && !emailBusy,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            isError = emailError != null || emailAttemptState.isLockedOut,
                            supportingText = if (emailAttemptState.isLockedOut) {
                                "Maximum 3 invalid attempts reached. Request a new Email OTP."
                            } else {
                                "Attempts remaining: ${emailAttemptState.remainingAttempts} of ${emailAttemptState.maxAttempts}"
                            },
                            modifier = Modifier.testTag("email_otp_input")
                        )
                        Spacer(Modifier.height(12.dp))
                        VayalxPrimaryButton(
                            text = if (emailAttemptState.isLockedOut) "Attempts Exhausted (Locked)" else "Verify Email OTP",
                            loading = emailBusy,
                            enabled = !emailBusy && !emailAttemptState.isLockedOut && emailOtpInput.length == 6,
                            onClick = {
                                emailBusy = true
                                emailError = null
                                scope.launch {
                                    when (val res = otpService.verifyEmailOtpOrStatus(emailVerificationId, emailAddress, emailOtpInput)) {
                                        is OtpVerifyResult.Verified -> {
                                            emailAttemptState = emailAttemptState.markVerified()
                                            emailStatusInfo = res.message
                                            onVerified(OtpChannel.EMAIL, emailAddress)
                                        }
                                        is OtpVerifyResult.InvalidOtp -> {
                                            val next = emailAttemptState.recordInvalidAttempt()
                                            emailAttemptState = next
                                            emailOtpInput = ""
                                            emailError = if (next.isLockedOut) {
                                                "Invalid OTP. Maximum 3 attempts reached — request a new Email OTP."
                                            } else {
                                                "Invalid OTP. ${next.remainingAttempts} attempt(s) remaining."
                                            }
                                        }
                                        is OtpVerifyResult.Failed -> {
                                            emailError = res.message
                                        }
                                    }
                                    emailBusy = false
                                }
                            },
                            modifier = Modifier.fillMaxWidth().testTag("verify_email_otp_button")
                        )
                    } else if (emailLinkSent) {
                        Spacer(Modifier.height(12.dp))
                        VayalxPrimaryButton(
                            text = "I Verified My Email — Check Status",
                            loading = emailBusy,
                            enabled = !emailBusy,
                            onClick = {
                                emailBusy = true
                                emailError = null
                                scope.launch {
                                    when (val res = otpService.verifyEmailOtpOrStatus(null, emailAddress, "")) {
                                        is OtpVerifyResult.Verified -> {
                                            emailAttemptState = emailAttemptState.markVerified()
                                            onVerified(OtpChannel.EMAIL, emailAddress)
                                        }
                                        is OtpVerifyResult.InvalidOtp -> emailError = res.message
                                        is OtpVerifyResult.Failed -> emailError = res.message
                                    }
                                    emailBusy = false
                                }
                            },
                            modifier = Modifier.fillMaxWidth().testTag("check_email_verified_button")
                        )
                    }
                }
            }
        }
    }
}

/**
 * Returning-user Login Identity Verification Gate (for Farmers, Customers, Delivery Partners).
 * Administrators bypass this screen and enter the Admin portal directly via pre-authorized Gmail.
 */
@Composable
fun LoginIdentityVerificationGateScreen(
    account: UserAccount,
    isEmailVerified: Boolean,
    language: AppLanguage,
    onLanguageChange: (AppLanguage) -> Unit,
    onVerificationPassed: (OtpChannel) -> Unit,
    onSignOut: () -> Unit
) {
    val strings = vayalxStrings()
    var phoneInput by remember(account.phone) { mutableStateOf(account.phone) }
    var verified by remember { mutableStateOf(false) }
    var verifiedChannel by remember { mutableStateOf<OtpChannel?>(null) }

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
                        text = "LOGIN VERIFICATION",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = "Verify Your Identity",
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
                    Icon(Icons.Outlined.Lock, contentDescription = "Protected Login", tint = MaterialTheme.colorScheme.primary)
                }
            }

            ContactOtpVerificationCard(
                phoneNumber = phoneInput,
                onPhoneNumberChange = { phoneInput = it },
                emailAddress = account.email,
                isEmailAlreadyVerified = isEmailVerified,
                isVerified = verified,
                verifiedChannel = verifiedChannel,
                onVerified = { channel, _ ->
                    verified = true
                    verifiedChannel = channel
                    onVerificationPassed(channel)
                }
            )

            Spacer(Modifier.height(6.dp))
            VayalxSecondaryButton(
                text = strings.signOut,
                onClick = onSignOut,
                modifier = Modifier.fillMaxWidth().testTag("login_otp_sign_out_button")
            )
        }
    }
}
