package com.example.ui.auth

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AdminPanelSettings
import androidx.compose.material.icons.outlined.Agriculture
import androidx.compose.material.icons.outlined.LocalShipping
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.ShoppingBag
import androidx.compose.material.icons.outlined.VerifiedUser
import androidx.compose.material.icons.rounded.ArrowBack
import androidx.compose.material.icons.rounded.ArrowForward
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.credentials.CredentialManager
import com.example.R
import com.example.data.firebase.attemptAutoSignIn
import com.example.data.firebase.onGoogleSignInClicked
import com.example.data.local.PhotoEncoder
import com.example.data.remote.EmailVerificationValidator
import com.example.data.remote.OtpAttemptState
import com.example.data.remote.SupabaseAuthBridge
import com.example.data.remote.SupabaseOtpSendResult
import com.example.data.remote.SupabaseOtpVerifyResult
import com.example.domain.engine.PaymentValidationEngine
import com.example.domain.engine.PayoutBankDetailsInput
import com.example.domain.model.TamilNaduDistricts
import com.example.domain.model.UserRole
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import com.example.ui.components.BadgeTone
import com.example.ui.components.SwiggyDirectionalTabHost
import com.example.ui.components.SwiggyEntranceReveal
import com.example.ui.components.VayalxCard
import com.example.ui.components.VayalxErrorState
import com.example.ui.components.VayalxLanguageToggle
import com.example.ui.components.VayalxPhotoUploadBox
import com.example.ui.components.VayalxPrimaryButton
import com.example.ui.components.VayalxSecondaryButton
import com.example.ui.components.VayalxStatusBadge
import com.example.ui.components.VayalxTextField
import com.example.ui.components.swiggyPressScale
import com.example.ui.i18n.AppLanguage
import com.example.ui.i18n.vayalxStrings
import com.example.ui.theme.LocalVayalxColors
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Composable
fun WelcomeAuthScreen(
    language: AppLanguage,
    onLanguageChange: (AppLanguage) -> Unit,
    onAuthSuccess: () -> Unit
) {
    val strings = vayalxStrings()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val credentialManager = remember(context) { CredentialManager.create(context) }

    var isLoading by remember { mutableStateOf(false) }
    var authError by remember { mutableStateOf<String?>(null) }
    var autoSignInJob by remember { mutableStateOf<Job?>(null) }
    var signInJob by remember { mutableStateOf<Job?>(null) }

    val supabaseBridge = remember(context) { SupabaseAuthBridge(context.applicationContext) }
    var otpEmail by remember { mutableStateOf("") }
    var otpCode by remember { mutableStateOf("") }
    var otpSent by remember { mutableStateOf(false) }
    var otpBusy by remember { mutableStateOf(false) }
    var otpStatus by remember { mutableStateOf<String?>(null) }
    var otpAttemptState by remember { mutableStateOf(OtpAttemptState()) }
    var nowMs by remember { mutableStateOf(System.currentTimeMillis()) }

    LaunchedEffect(otpAttemptState.lastSentAtMs, otpAttemptState.expiresAtMs, otpSent) {
        while (otpSent && (otpAttemptState.lastSentAtMs > 0L || otpAttemptState.expiresAtMs > 0L)) {
            nowMs = System.currentTimeMillis()
            if (otpAttemptState.remainingResendCooldownSeconds(nowMs) <= 0 &&
                otpAttemptState.remainingExpirySeconds(nowMs) <= 0
            ) {
                break
            }
            delay(1000L)
        }
    }

    LaunchedEffect(Unit) {
        autoSignInJob = attemptAutoSignIn(
            context = context,
            credentialManager = credentialManager,
            onAuthSuccess = onAuthSuccess,
            onUnauthenticated = {},
            scope = scope
        )
    }

    val glassCardColor = Color(0xE6111113)

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF000000)),
        contentAlignment = Alignment.TopCenter
    ) {
        // Editorial monochrome harvest hero backdrop fading smoothly into pure obsidian black
        Image(
            painter = painterResource(id = R.drawable.img_swiggy_harvest_banner_1797074186421),
            contentDescription = null,
            modifier = Modifier
                .fillMaxWidth()
                .height(420.dp),
            contentScale = ContentScale.Crop
        )
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        colors = listOf(
                            Color(0x99000000),
                            Color(0xCC050505),
                            Color(0xFF000000),
                            Color(0xFF000000)
                        )
                    )
                )
        )

        Column(
            modifier = Modifier
                .widthIn(max = 580.dp)
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(20.dp)
        ) {
            // Swiggy-style clean top masthead with circular monogram and language pill
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Surface(
                        color = Color.White,
                        shape = CircleShape,
                        border = BorderStroke(1.5.dp, Color.White),
                        modifier = Modifier.size(44.dp)
                    ) {
                        Image(
                            painter = painterResource(id = R.drawable.vayalx_logo_small),
                            contentDescription = "VAYALX circular icon",
                            modifier = Modifier
                                .fillMaxSize()
                                .clip(CircleShape)
                                .padding(3.dp),
                            contentScale = ContentScale.Fit
                        )
                    }
                    Surface(
                        color = Color.White.copy(alpha = 0.14f),
                        shape = RoundedCornerShape(999.dp),
                        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.24f))
                    ) {
                        Text(
                            text = "VAYALX",
                            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.ExtraBold),
                            color = Color.White,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp)
                        )
                    }
                }

                VayalxLanguageToggle(
                    currentLanguage = language,
                    onToggle = onLanguageChange
                )
            }

            Spacer(Modifier.height(28.dp))

            // Editorial Monochrome Hero Block
            SwiggyEntranceReveal(delayMillis = 0L) {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Surface(
                        color = Color.White.copy(alpha = 0.14f),
                        shape = RoundedCornerShape(999.dp),
                        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.24f))
                    ) {
                        Text(
                            text = if (language == AppLanguage.ENGLISH) "TAMIL NADU FARM-TO-DOOR" else "தமிழ்நாடு நேரடி விளைபொருள்",
                            style = MaterialTheme.typography.labelSmall,
                            color = Color.White,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp)
                        )
                    }
                    Text(
                        text = strings.tagline,
                        style = MaterialTheme.typography.displayMedium.copy(fontWeight = FontWeight.ExtraBold),
                        color = Color.White
                    )
                    Text(
                        text = strings.registerSubtitle,
                        style = MaterialTheme.typography.bodyLarge,
                        color = Color(0xFFD4D4D8)
                    )
                }
            }

            if (!authError.isNullOrBlank()) {
                VayalxErrorState(message = authError!!)
            }

            SwiggyEntranceReveal(delayMillis = 80L) {
                androidx.compose.material3.Button(
                    onClick = {
                        val runningAuto = autoSignInJob
                        autoSignInJob = null
                        signInJob?.cancel()
                        isLoading = true
                        authError = null
                        signInJob = onGoogleSignInClicked(
                            context = context,
                            credentialManager = credentialManager,
                            onAuthSuccess = {
                                isLoading = false
                                onAuthSuccess()
                            },
                            onAuthError = { msg ->
                                isLoading = false
                                authError = msg
                            },
                            scope = scope,
                            onAuthCancelled = { isLoading = false },
                            pendingAutoSignInJob = runningAuto
                        )
                    },
                    enabled = !isLoading,
                    shape = RoundedCornerShape(16.dp),
                    colors = androidx.compose.material3.ButtonDefaults.buttonColors(
                        containerColor = Color.White,
                        contentColor = Color(0xFF0A0A0A),
                        disabledContainerColor = Color.White.copy(alpha = 0.6f),
                        disabledContentColor = Color(0xFF0A0A0A)
                    ),
                    contentPadding = PaddingValues(horizontal = 20.dp, vertical = 15.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(54.dp)
                        .swiggyPressScale(0.97f)
                        .testTag("google_sign_in_button")
                ) {
                    if (isLoading) {
                        androidx.compose.material3.CircularProgressIndicator(
                            modifier = Modifier.size(20.dp),
                            strokeWidth = 2.2.dp,
                            color = Color(0xFF0A0A0A)
                        )
                    } else {
                        Text(
                            text = strings.signInWithGoogle,
                            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.ExtraBold)
                        )
                    }
                }
            }

            // Supabase 6-Digit Email OTP Sign-In & Registration Card (SMS disabled)
            SwiggyEntranceReveal(delayMillis = 120L) {
                val resendCooldownSec = otpAttemptState.remainingResendCooldownSeconds(nowMs)
                val expiryRemainingSec = otpAttemptState.remainingExpirySeconds(nowMs)
                val isOtpExpired = otpSent && otpAttemptState.isExpired(nowMs)

                VayalxCard(
                    containerColor = glassCardColor,
                    contentPadding = PaddingValues(18.dp)
                ) {
                    Text(
                        text = if (language == AppLanguage.ENGLISH) {
                            "Sign in or Register with Email OTP"
                        } else {
                            "மின்னஞ்சல் OTP மூலம் உள்நுழையவும்"
                        },
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                        color = Color.White
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = if (language == AppLanguage.ENGLISH) {
                            "Receive a 6-digit numerical code in your inbox (5-min expiry, no SMS)."
                        } else {
                            "உங்கள் மின்னஞ்சலுக்கு 6 இலக்க குறியீடு அனுப்பப்படும் (5 நிமிடம்)."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = Color(0xFFD4D4D8)
                    )
                    Spacer(Modifier.height(12.dp))
                    VayalxTextField(
                        value = otpEmail,
                        onValueChange = {
                            otpEmail = it
                            authError = null
                        },
                        label = if (language == AppLanguage.ENGLISH) "Email Address" else "மின்னஞ்சல் முகவரி",
                        placeholder = "you@example.com",
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
                        modifier = Modifier.testTag("supabase_otp_email_input")
                    )

                    if (!otpStatus.isNullOrBlank()) {
                        Spacer(Modifier.height(8.dp))
                        Text(
                            text = otpStatus!!,
                            style = MaterialTheme.typography.bodySmall,
                            color = Color(0xFF86EFAC)
                        )
                    }

                    if (otpSent) {
                        Spacer(Modifier.height(10.dp))
                        VayalxTextField(
                            value = otpCode,
                            onValueChange = { next ->
                                otpCode = next.filter { it.isDigit() }.take(6)
                                authError = null
                            },
                            label = if (language == AppLanguage.ENGLISH) "6-Digit Numerical OTP" else "6 இலக்க OTP குறியீடு",
                            placeholder = "123456",
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                            modifier = Modifier.testTag("supabase_otp_code_input")
                        )
                        Spacer(Modifier.height(6.dp))
                        val timerText = if (isOtpExpired) {
                            "Code expired. Tap Resend Code below."
                        } else {
                            "Expires in ${expiryRemainingSec / 60}:${(expiryRemainingSec % 60).toString().padStart(2, '0')} • ${otpAttemptState.remainingAttempts} attempts left"
                        }
                        Text(
                            text = timerText,
                            style = MaterialTheme.typography.labelSmall,
                            color = if (isOtpExpired) Color(0xFFFCA5A5) else Color(0xFFA1A1AA)
                        )
                        Spacer(Modifier.height(10.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            VayalxPrimaryButton(
                                text = "Verify OTP",
                                busy = otpBusy,
                                enabled = !otpBusy && !isOtpExpired && !otpAttemptState.isLockedOut && EmailVerificationValidator.isValidSixDigitOtp(otpCode),
                                onClick = {
                                    otpBusy = true
                                    authError = null
                                    scope.launch {
                                        when (val res = supabaseBridge.verifyEmailOtpAndBridgeToFirebase(otpEmail, otpCode)) {
                                            is SupabaseOtpVerifyResult.Authenticated -> {
                                                otpBusy = false
                                                otpAttemptState = otpAttemptState.markVerified()
                                                onAuthSuccess()
                                            }
                                            is SupabaseOtpVerifyResult.Expired -> {
                                                otpBusy = false
                                                authError = res.message
                                            }
                                            is SupabaseOtpVerifyResult.InvalidOtp -> {
                                                otpBusy = false
                                                otpAttemptState = otpAttemptState.recordInvalidAttempt()
                                                authError = if (otpAttemptState.isLockedOut) {
                                                    "Too many incorrect attempts. Please request a new 6-digit code."
                                                } else {
                                                    "${res.message} (${otpAttemptState.remainingAttempts} attempts remaining)"
                                                }
                                            }
                                            is SupabaseOtpVerifyResult.Failed -> {
                                                otpBusy = false
                                                authError = res.message
                                            }
                                        }
                                    }
                                },
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("supabase_verify_otp_button")
                            )
                            VayalxSecondaryButton(
                                text = if (resendCooldownSec > 0) "Resend (${resendCooldownSec}s)" else "Resend",
                                enabled = !otpBusy && otpAttemptState.canRequestResend(nowMs),
                                onClick = {
                                    otpBusy = true
                                    authError = null
                                    otpStatus = null
                                    scope.launch {
                                        when (val res = supabaseBridge.sendEmailOtp(otpEmail)) {
                                            is SupabaseOtpSendResult.Sent -> {
                                                otpBusy = false
                                                otpCode = ""
                                                otpAttemptState = otpAttemptState.recordDispatched()
                                                otpStatus = res.message
                                            }
                                            is SupabaseOtpSendResult.RateLimited -> {
                                                otpBusy = false
                                                authError = res.message
                                            }
                                            is SupabaseOtpSendResult.Failed -> {
                                                otpBusy = false
                                                authError = res.message
                                            }
                                        }
                                    }
                                },
                                modifier = Modifier.weight(1f)
                            )
                        }
                    } else {
                        Spacer(Modifier.height(10.dp))
                        VayalxPrimaryButton(
                            text = if (language == AppLanguage.ENGLISH) "Send 6-Digit Email OTP" else "6 இலக்க OTP அனுப்பு",
                            busy = otpBusy,
                            enabled = !otpBusy && EmailVerificationValidator.isValidEmail(otpEmail),
                            onClick = {
                                otpBusy = true
                                authError = null
                                otpStatus = null
                                scope.launch {
                                    when (val res = supabaseBridge.sendEmailOtp(otpEmail)) {
                                        is SupabaseOtpSendResult.Sent -> {
                                            otpBusy = false
                                            otpSent = true
                                            otpAttemptState = otpAttemptState.recordDispatched()
                                            otpStatus = res.message
                                        }
                                        is SupabaseOtpSendResult.RateLimited -> {
                                            otpBusy = false
                                            authError = res.message
                                        }
                                        is SupabaseOtpSendResult.Failed -> {
                                            otpBusy = false
                                            authError = res.message
                                        }
                                    }
                                }
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("supabase_send_otp_button")
                        )
                    }
                }
            }

            // Sleek monochrome highlights sheet
            SwiggyEntranceReveal(delayMillis = 150L) {
                VayalxCard(
                    containerColor = glassCardColor,
                    contentPadding = PaddingValues(18.dp)
                ) {
                    PillarRow(
                        icon = Icons.Outlined.Agriculture,
                        title = if (language == AppLanguage.ENGLISH) "100% Farmer Product Subtotal" else "விவசாயிக்கு 100% பொருள் தொகை",
                        subtitle = strings.productSubtotal100Notice
                    )
                    Spacer(Modifier.height(14.dp))
                    PillarRow(
                        icon = Icons.Outlined.Lock,
                        title = strings.permanentLockTitle,
                        subtitle = if (language == AppLanguage.ENGLISH)
                            "Occupation roles are permanently locked after signup."
                        else
                            "கணக்கு வகை நிரந்தரமாகப் பூட்டப்படும்."
                    )
                    Spacer(Modifier.height(14.dp))
                    PillarRow(
                        icon = Icons.Outlined.VerifiedUser,
                        title = if (language == AppLanguage.ENGLISH) "Verified Tamil Nadu Network" else "சரிபார்க்கப்பட்ட தமிழ்நாடு வலையமைப்பு",
                        subtitle = if (language == AppLanguage.ENGLISH)
                            "Live weather, official schemes, and whole-kg pricing."
                        else
                            "நேரடி வானிலை, அரசுத் திட்டங்கள் மற்றும் முழு கிலோ விலை."
                    )
                }
            }
        }
    }
}

@Composable
private fun PillarRow(icon: ImageVector, title: String, subtitle: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.Top
    ) {
        Box(
            modifier = Modifier
                .size(36.dp)
                .clip(CircleShape)
                .background(Color.White.copy(alpha = 0.14f)),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = title,
                tint = Color.White,
                modifier = Modifier.size(18.dp)
            )
        }
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(text = title, style = MaterialTheme.typography.titleSmall, color = Color.White)
            Text(text = subtitle, style = MaterialTheme.typography.bodySmall, color = Color(0xFFD8D8D8))
        }
    }
}

@Composable
fun PermanentOccupationOnboardingScreen(
    signedInEmail: String,
    signedInDisplayName: String,
    isEmailVerified: Boolean,
    busy: Boolean,
    errorMessage: String?,
    language: AppLanguage,
    onLanguageChange: (AppLanguage) -> Unit,
    onSubmitRegistration: (
        fullName: String,
        phone: String,
        district: String,
        role: UserRole,
        farmName: String,
        landPhotoData: String?,
        licensePhotoData: String?,
        vehiclePhotoData: String?,
        bankAccountHolderName: String?,
        bankAccountNumber: String?,
        bankIfscCode: String?,
        bankName: String?,
        bankUpiId: String?
    ) -> Unit,
    onSignOut: () -> Unit
) {
    val strings = vayalxStrings()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    // 0: details, 1: Email-only account verification, 2: occupation + verification uploads & bank, 3: confirm lock
    var step by remember { mutableIntStateOf(0) }
    var fullName by remember { mutableStateOf(signedInDisplayName.ifBlank { "" }) }
    var phone by remember { mutableStateOf("") }
    var district by remember { mutableStateOf(TamilNaduDistricts.all.first().name) }
    var districtMenuOpen by remember { mutableStateOf(false) }

    // Compulsory Email-Only verification (SMS OTP is completely disabled)
    var emailVerifiedInFlow by remember { mutableStateOf(false) }

    // Occupation & Verification Documents
    var farmName by remember { mutableStateOf("") }
    var selectedRole by remember { mutableStateOf<UserRole?>(null) }
    var landPhotoData by remember { mutableStateOf<String?>(null) }
    var licensePhotoData by remember { mutableStateOf<String?>(null) }
    var vehiclePhotoData by remember { mutableStateOf<String?>(null) }

    // Compulsory Payout Bank Account Details for BOTH Farmers and Delivery Partners (Verified by Administrators)
    var bankAccountHolderName by remember { mutableStateOf(signedInDisplayName.ifBlank { "" }) }
    var bankName by remember { mutableStateOf("") }
    var bankAccountNumber by remember { mutableStateOf("") }
    var confirmBankAccountNumber by remember { mutableStateOf("") }
    var bankIfscCode by remember { mutableStateOf("") }
    var bankUpiId by remember { mutableStateOf("") }

    var lockAcknowledged by remember { mutableStateOf(false) }
    var localError by remember { mutableStateOf<String?>(null) }

    val landPhotoPicker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) {
            scope.launch {
                PhotoEncoder.encodeUriToBase64(context, uri)
                    .onSuccess { landPhotoData = it; localError = null }
                    .onFailure { localError = it.message ?: "Unable to process land photo." }
            }
        }
    }
    val licensePhotoPicker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) {
            scope.launch {
                PhotoEncoder.encodeUriToBase64(context, uri)
                    .onSuccess { licensePhotoData = it; localError = null }
                    .onFailure { localError = it.message ?: "Unable to process driving license photo." }
            }
        }
    }
    val vehiclePhotoPicker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) {
            scope.launch {
                PhotoEncoder.encodeUriToBase64(context, uri)
                    .onSuccess { vehiclePhotoData = it; localError = null }
                    .onFailure { localError = it.message ?: "Unable to process vehicle photo." }
            }
        }
    }

    BackHandler(enabled = step > 0) {
        step -= 1
        localError = null
    }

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
            verticalArrangement = Arrangement.spacedBy(18.dp)
        ) {
            // Top bar with Back arrow and Language switcher
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    modifier = Modifier.weight(1f),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (step > 0) {
                        IconButton(onClick = { step -= 1; localError = null }) {
                            Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
                        }
                    }
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = "STEP ${step + 1} OF 4",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            text = when (step) {
                                0 -> "Account Details"
                                1 -> "Verify Email Address"
                                2 -> strings.selectOccupation
                                else -> strings.permanentLockTitle
                            },
                            style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.ExtraBold),
                            color = MaterialTheme.colorScheme.onBackground
                        )
                    }
                }
                VayalxLanguageToggle(currentLanguage = language, onToggle = onLanguageChange)
            }

            // Sleek Swiggy 4-segment monochrome progress bar
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                repeat(4) { idx ->
                    val segColor by animateColorAsState(
                        targetValue = if (idx <= step) MaterialTheme.colorScheme.primary else LocalVayalxColors.current.hairlineBorder,
                        animationSpec = tween(220),
                        label = "onboarding_progress_$idx"
                    )
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(4.dp)
                            .clip(RoundedCornerShape(999.dp))
                            .background(segColor)
                    )
                }
            }

            // Signed-in Email bar
            VayalxCard(containerColor = MaterialTheme.colorScheme.surface, contentPadding = PaddingValues(14.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text("Signed-in Email", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(signedInEmail, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurface)
                    }
                    VayalxSecondaryButton(
                        text = strings.signOut,
                        onClick = onSignOut,
                        modifier = Modifier.testTag("onboarding_sign_out_button")
                    )
                }
            }

            if (!localError.isNullOrBlank()) {
                VayalxErrorState(message = localError!!)
            }
            if (!errorMessage.isNullOrBlank()) {
                VayalxErrorState(message = errorMessage)
            }

            SwiggyDirectionalTabHost(
                targetState = step,
                indexOf = { it },
                modifier = Modifier.fillMaxWidth()
            ) { currentStep ->
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                when (currentStep) {
                0 -> {
                    VayalxCard {
                        VayalxTextField(
                            value = fullName,
                            onValueChange = {
                                fullName = it
                                if (bankAccountHolderName.isBlank()) bankAccountHolderName = it
                            },
                            label = "Full Name",
                            placeholder = "e.g., Karthik Subramanian",
                            modifier = Modifier.testTag("register_name_input")
                        )
                        Spacer(Modifier.height(14.dp))
                        VayalxTextField(
                            value = phone,
                            onValueChange = { phone = it },
                            label = "Contact Mobile Number (+91)",
                            placeholder = "+91 9876543210",
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                            modifier = Modifier.testTag("register_phone_input")
                        )
                        Spacer(Modifier.height(14.dp))
                        Box(modifier = Modifier.fillMaxWidth()) {
                            VayalxTextField(
                                value = district,
                                onValueChange = {},
                                label = "Tamil Nadu District",
                                enabled = false
                            )
                            Box(
                                modifier = Modifier
                                    .matchParentSize()
                                    .clickable { districtMenuOpen = true }
                                    .testTag("register_district_picker")
                            )
                            DropdownMenu(
                                expanded = districtMenuOpen,
                                onDismissRequest = { districtMenuOpen = false }
                            ) {
                                TamilNaduDistricts.all.forEach { d ->
                                    DropdownMenuItem(
                                        text = { Text("${d.name} (${d.tamilName})") },
                                        onClick = {
                                            district = d.name
                                            districtMenuOpen = false
                                        }
                                    )
                                }
                            }
                        }
                        Spacer(Modifier.height(18.dp))
                        VayalxPrimaryButton(
                            text = "Continue to Verification",
                            icon = Icons.AutoMirrored.Rounded.ArrowForward,
                            onClick = {
                                when {
                                    fullName.trim().length < 2 -> localError = "Please enter your full name (at least 2 characters)."
                                    !PaymentValidationEngine.isValidIndianMobile(phone) -> localError = "Please enter a valid 10-digit mobile number."
                                    else -> {
                                        localError = null
                                        step = 1
                                    }
                                }
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("onboarding_next_step_1")
                        )
                    }
                }

                1 -> {
                    EmailVerificationCard(
                        emailAddress = signedInEmail,
                        isEmailAlreadyVerified = isEmailVerified,
                        isVerified = emailVerifiedInFlow,
                        onVerified = { _ ->
                            emailVerifiedInFlow = true
                            localError = null
                        }
                    )

                    VayalxPrimaryButton(
                        text = "Continue to Occupation",
                        icon = Icons.AutoMirrored.Rounded.ArrowForward,
                        enabled = emailVerifiedInFlow,
                        onClick = {
                            if (!emailVerifiedInFlow) {
                                localError = "Please verify your registered email address to continue."
                            } else {
                                localError = null
                                step = 2
                            }
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("onboarding_next_step_otp")
                    )
                }

                2 -> {
                    Text(
                        text = "Select your occupation to continue.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    OccupationOptionCard(
                        role = UserRole.FARMER,
                        title = strings.farmer,
                        description = "Sell fresh produce, receive payouts to your verified bank account, live weather & schemes.",
                        icon = Icons.Outlined.Agriculture,
                        selected = selectedRole == UserRole.FARMER,
                        testTag = "role_option_farmer",
                        onClick = { selectedRole = UserRole.FARMER; localError = null }
                    )
                    OccupationOptionCard(
                        role = UserRole.CUSTOMER,
                        title = strings.customer,
                        description = "Order fresh produce in whole kg directly from verified Tamil Nadu farmers.",
                        icon = Icons.Outlined.ShoppingBag,
                        selected = selectedRole == UserRole.CUSTOMER,
                        testTag = "role_option_customer",
                        onClick = { selectedRole = UserRole.CUSTOMER; localError = null }
                    )
                    OccupationOptionCard(
                        role = UserRole.DELIVERY_PARTNER,
                        title = strings.deliveryPartner,
                        description = "Claim pickup jobs, complete farm-to-door deliveries, and earn delivery payouts.",
                        icon = Icons.Outlined.LocalShipping,
                        selected = selectedRole == UserRole.DELIVERY_PARTNER,
                        testTag = "role_option_delivery",
                        onClick = { selectedRole = UserRole.DELIVERY_PARTNER; localError = null }
                    )

                    if (selectedRole == UserRole.FARMER) {
                        VayalxCard {
                            Text("Farmer Land Verification", style = MaterialTheme.typography.titleMedium)
                            Spacer(Modifier.height(12.dp))
                            VayalxTextField(
                                value = farmName,
                                onValueChange = { farmName = it },
                                label = "Farm Name (Optional)",
                                placeholder = "e.g., Kaveri Delta Organic Farm",
                                modifier = Modifier.testTag("register_farm_name_input")
                            )
                            Spacer(Modifier.height(14.dp))
                            VayalxPhotoUploadBox(
                                title = "Land Verification Photo (Required)",
                                subtitle = "Upload a clear photo of your farm land or land document",
                                imageData = landPhotoData,
                                onPickPhoto = {
                                    landPhotoPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                                },
                                testTag = "farmer_land_photo_upload"
                            )
                        }
                    }

                    if (selectedRole == UserRole.DELIVERY_PARTNER) {
                        VayalxPhotoUploadBox(
                            title = "Driving License Photo (Required)",
                            subtitle = "Upload a clear photo of your valid driving license",
                            imageData = licensePhotoData,
                            onPickPhoto = {
                                licensePhotoPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                            },
                            testTag = "delivery_license_photo_upload"
                        )
                        VayalxPhotoUploadBox(
                            title = "Delivery Vehicle Photo (Required)",
                            subtitle = "Upload a clear photo of the vehicle you will drive for deliveries",
                            imageData = vehiclePhotoData,
                            onPickPhoto = {
                                vehiclePhotoPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                            },
                            testTag = "delivery_vehicle_photo_upload"
                        )
                    }

                    if (selectedRole == UserRole.FARMER || selectedRole == UserRole.DELIVERY_PARTNER) {
                        VayalxCard {
                            Text(
                                text = if (selectedRole == UserRole.FARMER) {
                                    "Farmer Payout Bank Details (Compulsory — Admin Verified)"
                                } else {
                                    "Delivery Partner Payout Bank Details (Compulsory — Admin Verified)"
                                },
                                style = MaterialTheme.typography.titleMedium
                            )
                            Spacer(Modifier.height(4.dp))
                            Text(
                                text = "Required so VAYALX Administration can split and transfer your earnings after customer payment approval.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Spacer(Modifier.height(12.dp))
                            VayalxTextField(
                                value = bankAccountHolderName,
                                onValueChange = { bankAccountHolderName = it; localError = null },
                                label = "Account Holder Name (Compulsory)",
                                placeholder = "Name as per bank passbook",
                                modifier = Modifier.testTag("farmer_bank_holder_input")
                            )
                            Spacer(Modifier.height(10.dp))
                            VayalxTextField(
                                value = bankName,
                                onValueChange = { bankName = it; localError = null },
                                label = "Bank Name (Compulsory)",
                                placeholder = "e.g., State Bank of India",
                                modifier = Modifier.testTag("farmer_bank_name_input")
                            )
                            Spacer(Modifier.height(10.dp))
                            VayalxTextField(
                                value = bankAccountNumber,
                                onValueChange = { bankAccountNumber = it.filter { ch -> ch.isDigit() }.take(18); localError = null },
                                label = "Bank Account Number (9–18 digits)",
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                modifier = Modifier.testTag("farmer_bank_account_input")
                            )
                            Spacer(Modifier.height(10.dp))
                            VayalxTextField(
                                value = confirmBankAccountNumber,
                                onValueChange = { confirmBankAccountNumber = it.filter { ch -> ch.isDigit() }.take(18); localError = null },
                                label = "Confirm Bank Account Number",
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                modifier = Modifier.testTag("farmer_bank_confirm_account_input")
                            )
                            Spacer(Modifier.height(10.dp))
                            VayalxTextField(
                                value = bankIfscCode,
                                onValueChange = { bankIfscCode = it.uppercase().filter { ch -> ch.isLetterOrDigit() }.take(11); localError = null },
                                label = "IFSC Code (11 characters, e.g. SBIN0001234)",
                                placeholder = "SBIN0001234",
                                modifier = Modifier.testTag("farmer_bank_ifsc_input")
                            )
                            Spacer(Modifier.height(10.dp))
                            VayalxTextField(
                                value = bankUpiId,
                                onValueChange = { bankUpiId = it.trim(); localError = null },
                                label = "UPI ID (Optional, e.g. name@okicici)",
                                placeholder = "name@okicici",
                                modifier = Modifier.testTag("farmer_bank_upi_input")
                            )
                        }
                    }

                    VayalxPrimaryButton(
                        text = "Review Permanent Role Lock",
                        icon = Icons.AutoMirrored.Rounded.ArrowForward,
                        enabled = selectedRole != null,
                        onClick = {
                            val needsBank = selectedRole == UserRole.FARMER || selectedRole == UserRole.DELIVERY_PARTNER
                            val bankValidation = if (needsBank) {
                                PaymentValidationEngine.validatePayoutBankDetails(
                                    PayoutBankDetailsInput(
                                        accountHolderName = bankAccountHolderName,
                                        bankName = bankName,
                                        accountNumber = bankAccountNumber,
                                        confirmAccountNumber = confirmBankAccountNumber,
                                        ifscCode = bankIfscCode,
                                        upiId = bankUpiId
                                    )
                                )
                            } else null

                            when {
                                selectedRole == null ->
                                    localError = "Please select one occupation to continue."
                                selectedRole == UserRole.FARMER && landPhotoData.isNullOrBlank() ->
                                    localError = "Please upload your land verification photo to continue."
                                selectedRole == UserRole.DELIVERY_PARTNER && licensePhotoData.isNullOrBlank() ->
                                    localError = "Please upload your driving license photo to continue."
                                selectedRole == UserRole.DELIVERY_PARTNER && vehiclePhotoData.isNullOrBlank() ->
                                    localError = "Please upload a photo of your delivery vehicle to continue."
                                bankValidation != null && !bankValidation.isValid ->
                                    localError = bankValidation.firstError ?: "Please fill valid compulsory bank payout details."
                                else -> {
                                    lockAcknowledged = false
                                    localError = null
                                    step = 3
                                }
                            }
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("onboarding_next_step_2")
                    )
                }

                3 -> {
                    val chosen = selectedRole ?: UserRole.CUSTOMER
                    val semantic = LocalVayalxColors.current
                    Surface(
                        shape = MaterialTheme.shapes.medium,
                        color = semantic.pendingBg,
                        border = BorderStroke(1.dp, semantic.pendingFg.copy(alpha = 0.35f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Icon(Icons.Outlined.Lock, contentDescription = "Permanent Lock", tint = semantic.pendingFg)
                                Text(
                                    text = strings.permanentLockTitle,
                                    style = MaterialTheme.typography.titleMedium,
                                    color = semantic.pendingFg
                                )
                            }
                            Text(
                                text = strings.permanentLockWarning,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }

                    VayalxCard {
                        Text("Account Summary", style = MaterialTheme.typography.titleMedium)
                        Spacer(Modifier.height(10.dp))
                        Text("Name: ${fullName.trim()}", style = MaterialTheme.typography.bodyMedium)
                        Text(
                            text = "Email: $signedInEmail (Verified)",
                            style = MaterialTheme.typography.bodyMedium
                        )
                        Text(
                            text = "Contact Mobile: ${phone.trim()}",
                            style = MaterialTheme.typography.bodyMedium
                        )
                        Text("District: $district", style = MaterialTheme.typography.bodyMedium)
                        if (chosen == UserRole.FARMER || chosen == UserRole.DELIVERY_PARTNER) {
                            Spacer(Modifier.height(6.dp))
                            Text(
                                "Bank: ${bankName.trim()} · IFSC: ${bankIfscCode.trim().uppercase()}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Text(
                                "A/C: ${PaymentValidationEngine.maskAccountNumber(bankAccountNumber)} (${bankAccountHolderName.trim()})",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            if (bankUpiId.isNotBlank()) {
                                Text(
                                    "UPI: ${bankUpiId.trim().lowercase()}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        Spacer(Modifier.height(10.dp))
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text("Locked Occupation:", style = MaterialTheme.typography.titleSmall)
                            VayalxStatusBadge(text = chosen.apiValue, tone = BadgeTone.VERIFIED)
                        }
                    }

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(MaterialTheme.shapes.small)
                            .clickable { lockAcknowledged = !lockAcknowledged }
                            .padding(vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Checkbox(
                            checked = lockAcknowledged,
                            onCheckedChange = { lockAcknowledged = it },
                            modifier = Modifier.testTag("confirm_lock_checkbox")
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = "I understand that my ${chosen.apiValue} occupation is permanently locked to this account.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }

                    VayalxPrimaryButton(
                        text = strings.confirmAndCreate,
                        loading = busy,
                        enabled = lockAcknowledged && emailVerifiedInFlow,
                        onClick = {
                            val includeBank = chosen == UserRole.FARMER || chosen == UserRole.DELIVERY_PARTNER
                            onSubmitRegistration(
                                fullName,
                                phone,
                                district,
                                chosen,
                                farmName,
                                landPhotoData,
                                licensePhotoData,
                                vehiclePhotoData,
                                if (includeBank) bankAccountHolderName else null,
                                if (includeBank) bankAccountNumber else null,
                                if (includeBank) bankIfscCode else null,
                                if (includeBank) bankName else null,
                                if (includeBank) bankUpiId.takeIf { it.isNotBlank() } else null
                            )
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("confirm_permanent_registration_button")
                    )
                }
                }
                }
            }
        }
    }
}

@Composable
private fun OccupationOptionCard(
    role: UserRole,
    title: String,
    description: String,
    icon: ImageVector,
    selected: Boolean,
    testTag: String,
    onClick: () -> Unit
) {
    val border = if (selected) MaterialTheme.colorScheme.primary else LocalVayalxColors.current.hairlineBorder
    val bg = if (selected) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f) else MaterialTheme.colorScheme.surface
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .swiggyPressScale(0.98f)
            .testTag(testTag)
            .clip(RoundedCornerShape(20.dp))
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(20.dp),
        color = bg,
        border = BorderStroke(if (selected) 2.dp else 1.dp, border),
        shadowElevation = if (selected || LocalVayalxColors.current.isDark) 0.dp else 2.dp
    ) {
        Row(
            modifier = Modifier.padding(16.dp),
            horizontalArrangement = Arrangement.spacedBy(14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(46.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = title,
                    tint = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(22.dp)
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold), color = MaterialTheme.colorScheme.onSurface)
                Spacer(Modifier.height(3.dp))
                Text(description, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if (selected) {
                Icon(
                    imageVector = Icons.Rounded.CheckCircle,
                    contentDescription = "Selected",
                    tint = MaterialTheme.colorScheme.primary
                )
            }
        }
    }
}
