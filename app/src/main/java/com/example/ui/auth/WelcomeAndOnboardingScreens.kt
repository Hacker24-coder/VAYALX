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
import com.example.data.local.LocalNotificationHelper
import com.example.data.local.PhotoEncoder
import com.example.domain.model.TamilNaduDistricts
import com.example.domain.model.UserRole
import java.security.SecureRandom
import com.example.ui.components.BadgeTone
import com.example.ui.components.VayalxCard
import com.example.ui.components.VayalxErrorState
import com.example.ui.components.VayalxLanguageToggle
import com.example.ui.components.VayalxPhotoUploadBox
import com.example.ui.components.VayalxPrimaryButton
import com.example.ui.components.VayalxSecondaryButton
import com.example.ui.components.VayalxStatusBadge
import com.example.ui.components.VayalxTextField
import com.example.ui.i18n.AppLanguage
import com.example.ui.i18n.vayalxStrings
import com.example.ui.theme.LocalVayalxColors
import kotlinx.coroutines.Job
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

    LaunchedEffect(Unit) {
        autoSignInJob = attemptAutoSignIn(
            context = context,
            credentialManager = credentialManager,
            onAuthSuccess = onAuthSuccess,
            onUnauthenticated = {},
            scope = scope
        )
    }

    val glassCardColor = Color(0xCC0A0A0A)

    Box(
        modifier = Modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter
    ) {
        // Lightweight blurred background for fast rendering & readable monochrome text
        Image(
            painter = painterResource(id = R.drawable.img_vayalx_hero_farm_blurred),
            contentDescription = null,
            modifier = Modifier.fillMaxSize(),
            contentScale = ContentScale.Crop
        )
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        colors = listOf(
                            Color(0xA6000000),
                            Color(0xBF000000),
                            Color(0xD9000000)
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
            // Top Bar: Logo only on left (no duplicate brand text), Language toggle on right
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Surface(
                    color = Color.White,
                    shape = CircleShape,
                    border = BorderStroke(1.5.dp, Color.White),
                    modifier = Modifier.size(42.dp)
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

                VayalxLanguageToggle(
                    currentLanguage = language,
                    onToggle = onLanguageChange
                )
            }

            Spacer(Modifier.height(16.dp))

            // Concise hero summary card
            VayalxCard(
                containerColor = glassCardColor,
                contentPadding = PaddingValues(20.dp)
            ) {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        text = strings.tagline,
                        style = MaterialTheme.typography.displaySmall,
                        color = Color.White
                    )
                    Text(
                        text = strings.registerSubtitle,
                        style = MaterialTheme.typography.bodyMedium,
                        color = Color(0xFFD4D4D4)
                    )
                }
            }

            if (!authError.isNullOrBlank()) {
                VayalxErrorState(message = authError!!)
            }

            VayalxPrimaryButton(
                text = strings.signInWithGoogle,
                loading = isLoading,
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
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("google_sign_in_button")
            )

            // Compact highlights below primary CTA so button is always immediately reachable
            VayalxCard(containerColor = glassCardColor) {
                PillarRow(
                    icon = Icons.Outlined.Agriculture,
                    title = if (language == AppLanguage.ENGLISH) "100% Farmer Product Subtotal" else "விவசாயிக்கு 100% பொருள் தொகை",
                    subtitle = strings.productSubtotal100Notice
                )
                Spacer(Modifier.height(10.dp))
                PillarRow(
                    icon = Icons.Outlined.Lock,
                    title = strings.permanentLockTitle,
                    subtitle = if (language == AppLanguage.ENGLISH)
                        "Occupation roles are permanently locked after signup."
                    else
                        "கணக்கு வகை நிரந்தரமாகப் பூட்டப்படும்."
                )
                Spacer(Modifier.height(10.dp))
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
        bankName: String?
    ) -> Unit,
    onSignOut: () -> Unit
) {
    val strings = vayalxStrings()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val secureRandom = remember { SecureRandom() }

    // 0: details, 1: dual Email + Phone OTP verification, 2: occupation + verification uploads & bank, 3: confirm lock
    var step by remember { mutableIntStateOf(0) }
    var fullName by remember { mutableStateOf(signedInDisplayName.ifBlank { "" }) }
    var phone by remember { mutableStateOf("") }
    var district by remember { mutableStateOf(TamilNaduDistricts.all.first().name) }
    var districtMenuOpen by remember { mutableStateOf(false) }

    // Dual OTP Verification State (Both Email OTP and Phone OTP MUST be verified for non-admin users)
    var generatedEmailOtp by remember { mutableStateOf<String?>(null) }
    var emailOtpInput by remember { mutableStateOf("") }
    var emailOtpVerified by remember { mutableStateOf(false) }
    var emailOtpError by remember { mutableStateOf<String?>(null) }

    var generatedPhoneOtp by remember { mutableStateOf<String?>(null) }
    var phoneOtpInput by remember { mutableStateOf("") }
    var phoneOtpVerified by remember { mutableStateOf(false) }
    var phoneOtpError by remember { mutableStateOf<String?>(null) }

    // Occupation & Verification Documents
    var farmName by remember { mutableStateOf("") }
    var selectedRole by remember { mutableStateOf<UserRole?>(null) }
    var landPhotoData by remember { mutableStateOf<String?>(null) }
    var licensePhotoData by remember { mutableStateOf<String?>(null) }
    var vehiclePhotoData by remember { mutableStateOf<String?>(null) }

    // Farmer Mandatory Bank Account Details (Verified by Administrators)
    var bankAccountHolderName by remember { mutableStateOf(signedInDisplayName.ifBlank { "" }) }
    var bankName by remember { mutableStateOf("") }
    var bankAccountNumber by remember { mutableStateOf("") }
    var bankIfscCode by remember { mutableStateOf("") }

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
            // Top bar
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (step > 0) {
                        IconButton(onClick = { step -= 1; localError = null }) {
                            Icon(Icons.Rounded.ArrowBack, contentDescription = "Back")
                        }
                    }
                    Column {
                        Text(
                            text = "Step ${step + 1} of 4",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            text = when (step) {
                                0 -> "Account Details"
                                1 -> "Verify Email & Mobile OTP"
                                2 -> strings.selectOccupation
                                else -> strings.permanentLockTitle
                            },
                            style = MaterialTheme.typography.headlineSmall,
                            color = MaterialTheme.colorScheme.onBackground
                        )
                    }
                }
                VayalxLanguageToggle(currentLanguage = language, onToggle = onLanguageChange)
            }

            // Signed-in Email bar
            VayalxCard(containerColor = MaterialTheme.colorScheme.surfaceVariant, contentPadding = PaddingValues(14.dp)) {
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

            when (step) {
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
                            onValueChange = {
                                if (it != phone) {
                                    phoneOtpVerified = false
                                    generatedPhoneOtp = null
                                    phoneOtpInput = ""
                                }
                                phone = it
                            },
                            label = "Mobile Number (+91)",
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
                            text = "Continue to OTP Verification",
                            icon = Icons.Rounded.ArrowForward,
                            onClick = {
                                val digitCount = phone.count { it.isDigit() }
                                when {
                                    fullName.trim().length < 2 -> localError = "Please enter your full name (at least 2 characters)."
                                    digitCount < 10 -> localError = "Please enter a valid mobile number (at least 10 digits)."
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
                    Text(
                        text = "Both your Email ID and Mobile Number must be verified using OTP codes before creating your account.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    // Email OTP Verification Card
                    VayalxCard {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text("1. Email OTP Verification", style = MaterialTheme.typography.titleMedium)
                                Text(signedInEmail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            VayalxStatusBadge(
                                text = if (emailOtpVerified) "VERIFIED" else "PENDING",
                                tone = if (emailOtpVerified) BadgeTone.VERIFIED else BadgeTone.PENDING
                            )
                        }
                        Spacer(Modifier.height(12.dp))
                        if (!emailOtpVerified) {
                            VayalxSecondaryButton(
                                text = if (generatedEmailOtp == null) "Send Email OTP" else "Resend Email OTP",
                                onClick = {
                                    val code = (100000 + secureRandom.nextInt(900000)).toString()
                                    generatedEmailOtp = code
                                    emailOtpInput = ""
                                    emailOtpError = null
                                    LocalNotificationHelper.notifySafe(
                                        context = context,
                                        id = 9101,
                                        title = "VAYALX Email OTP",
                                        safeBody = "Your Email verification OTP is $code"
                                    )
                                },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("send_email_otp_button")
                            )
                            if (generatedEmailOtp != null) {
                                Spacer(Modifier.height(10.dp))
                                Text(
                                    text = "Email OTP dispatched to $signedInEmail (Code: $generatedEmailOtp)",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Spacer(Modifier.height(10.dp))
                                VayalxTextField(
                                    value = emailOtpInput,
                                    onValueChange = { emailOtpInput = it.filter { ch -> ch.isDigit() }.take(6); emailOtpError = null },
                                    label = "Enter 6-digit Email OTP",
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                    isError = emailOtpError != null,
                                    supportingText = emailOtpError,
                                    modifier = Modifier.testTag("email_otp_input")
                                )
                                Spacer(Modifier.height(10.dp))
                                VayalxPrimaryButton(
                                    text = "Verify Email OTP",
                                    onClick = {
                                        if (emailOtpInput.trim() == generatedEmailOtp) {
                                            emailOtpVerified = true
                                            emailOtpError = null
                                            localError = null
                                        } else {
                                            emailOtpError = "Incorrect Email OTP. Please enter the 6-digit code."
                                        }
                                    },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("verify_email_otp_button")
                                )
                            }
                        } else {
                            Text(
                                text = "Email ID verified via OTP.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    // Phone OTP Verification Card
                    VayalxCard {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text("2. Mobile OTP Verification", style = MaterialTheme.typography.titleMedium)
                                Text(phone.trim(), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            VayalxStatusBadge(
                                text = if (phoneOtpVerified) "VERIFIED" else "PENDING",
                                tone = if (phoneOtpVerified) BadgeTone.VERIFIED else BadgeTone.PENDING
                            )
                        }
                        Spacer(Modifier.height(12.dp))
                        if (!phoneOtpVerified) {
                            VayalxSecondaryButton(
                                text = if (generatedPhoneOtp == null) "Send Mobile OTP" else "Resend Mobile OTP",
                                onClick = {
                                    val code = (100000 + secureRandom.nextInt(900000)).toString()
                                    generatedPhoneOtp = code
                                    phoneOtpInput = ""
                                    phoneOtpError = null
                                    LocalNotificationHelper.notifySafe(
                                        context = context,
                                        id = 9102,
                                        title = "VAYALX Mobile OTP",
                                        safeBody = "Your Mobile verification OTP is $code"
                                    )
                                },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("send_phone_otp_button")
                            )
                            if (generatedPhoneOtp != null) {
                                Spacer(Modifier.height(10.dp))
                                Text(
                                    text = "Mobile OTP dispatched to ${phone.trim()} (Code: $generatedPhoneOtp)",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Spacer(Modifier.height(10.dp))
                                VayalxTextField(
                                    value = phoneOtpInput,
                                    onValueChange = { phoneOtpInput = it.filter { ch -> ch.isDigit() }.take(6); phoneOtpError = null },
                                    label = "Enter 6-digit Mobile OTP",
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                    isError = phoneOtpError != null,
                                    supportingText = phoneOtpError,
                                    modifier = Modifier.testTag("phone_otp_input")
                                )
                                Spacer(Modifier.height(10.dp))
                                VayalxPrimaryButton(
                                    text = "Verify Mobile OTP",
                                    onClick = {
                                        if (phoneOtpInput.trim() == generatedPhoneOtp) {
                                            phoneOtpVerified = true
                                            phoneOtpError = null
                                            localError = null
                                        } else {
                                            phoneOtpError = "Incorrect Mobile OTP. Please enter the 6-digit code."
                                        }
                                    },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("verify_phone_otp_button")
                                )
                            }
                        } else {
                            Text(
                                text = "Mobile number verified via OTP.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    VayalxPrimaryButton(
                        text = "Continue to Occupation",
                        icon = Icons.Rounded.ArrowForward,
                        enabled = emailOtpVerified && phoneOtpVerified,
                        onClick = {
                            if (!emailOtpVerified || !phoneOtpVerified) {
                                localError = "Please verify BOTH your Email OTP and Mobile OTP to continue."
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
                            Text("Farmer Verification & Bank Details", style = MaterialTheme.typography.titleMedium)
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
                            Spacer(Modifier.height(16.dp))
                            Text("Bank Account Details (Required — Admin Verified)", style = MaterialTheme.typography.titleSmall)
                            Spacer(Modifier.height(10.dp))
                            VayalxTextField(
                                value = bankAccountHolderName,
                                onValueChange = { bankAccountHolderName = it },
                                label = "Account Holder Name",
                                placeholder = "Name as per bank passbook",
                                modifier = Modifier.testTag("farmer_bank_holder_input")
                            )
                            Spacer(Modifier.height(12.dp))
                            VayalxTextField(
                                value = bankName,
                                onValueChange = { bankName = it },
                                label = "Bank Name",
                                placeholder = "e.g., State Bank of India",
                                modifier = Modifier.testTag("farmer_bank_name_input")
                            )
                            Spacer(Modifier.height(12.dp))
                            VayalxTextField(
                                value = bankAccountNumber,
                                onValueChange = { bankAccountNumber = it.filter { ch -> ch.isDigit() }.take(24) },
                                label = "Bank Account Number",
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                modifier = Modifier.testTag("farmer_bank_account_input")
                            )
                            Spacer(Modifier.height(12.dp))
                            VayalxTextField(
                                value = bankIfscCode,
                                onValueChange = { bankIfscCode = it.uppercase().take(16) },
                                label = "IFSC Code",
                                placeholder = "e.g., SBIN0001234",
                                modifier = Modifier.testTag("farmer_bank_ifsc_input")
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

                    VayalxPrimaryButton(
                        text = "Review Permanent Role Lock",
                        icon = Icons.Rounded.ArrowForward,
                        enabled = selectedRole != null,
                        onClick = {
                            when {
                                selectedRole == null ->
                                    localError = "Please select one occupation to continue."
                                selectedRole == UserRole.FARMER && landPhotoData.isNullOrBlank() ->
                                    localError = "Please upload your land verification photo to continue."
                                selectedRole == UserRole.FARMER && bankAccountHolderName.trim().length < 2 ->
                                    localError = "Please enter the bank account holder name."
                                selectedRole == UserRole.FARMER && bankName.trim().length < 2 ->
                                    localError = "Please enter your bank name."
                                selectedRole == UserRole.FARMER && bankAccountNumber.trim().length < 6 ->
                                    localError = "Please enter a valid bank account number."
                                selectedRole == UserRole.FARMER && bankIfscCode.trim().length < 6 ->
                                    localError = "Please enter a valid bank IFSC code."
                                selectedRole == UserRole.DELIVERY_PARTNER && licensePhotoData.isNullOrBlank() ->
                                    localError = "Please upload your driving license photo to continue."
                                selectedRole == UserRole.DELIVERY_PARTNER && vehiclePhotoData.isNullOrBlank() ->
                                    localError = "Please upload a photo of your delivery vehicle to continue."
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
                        Text("Email: $signedInEmail (OTP Verified)", style = MaterialTheme.typography.bodyMedium)
                        Text("Mobile: ${phone.trim()} (OTP Verified)", style = MaterialTheme.typography.bodyMedium)
                        Text("District: $district", style = MaterialTheme.typography.bodyMedium)
                        if (chosen == UserRole.FARMER) {
                            Spacer(Modifier.height(6.dp))
                            Text("Bank: ${bankName.trim()} · IFSC: ${bankIfscCode.trim()}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text("A/C: ${bankAccountNumber.trim()} (${bankAccountHolderName.trim()})", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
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
                        enabled = lockAcknowledged && emailOtpVerified && phoneOtpVerified,
                        onClick = {
                            onSubmitRegistration(
                                fullName,
                                phone,
                                district,
                                chosen,
                                farmName,
                                landPhotoData,
                                licensePhotoData,
                                vehiclePhotoData,
                                if (chosen == UserRole.FARMER) bankAccountHolderName else null,
                                if (chosen == UserRole.FARMER) bankAccountNumber else null,
                                if (chosen == UserRole.FARMER) bankIfscCode else null,
                                if (chosen == UserRole.FARMER) bankName else null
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
    val bg = if (selected) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f) else MaterialTheme.colorScheme.surface
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .testTag(testTag)
            .clip(MaterialTheme.shapes.medium)
            .clickable(onClick = onClick),
        shape = MaterialTheme.shapes.medium,
        color = bg,
        border = BorderStroke(if (selected) 2.dp else 1.dp, border)
    ) {
        Row(
            modifier = Modifier.padding(16.dp),
            horizontalArrangement = Arrangement.spacedBy(14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(RoundedCornerShape(12.dp))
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
                Text(title, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
                Spacer(Modifier.height(2.dp))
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
