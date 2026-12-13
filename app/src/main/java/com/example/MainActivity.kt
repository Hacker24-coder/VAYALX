package com.example

import android.Manifest
import android.app.Activity
import android.graphics.Color as AndroidColor
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.view.WindowCompat
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import androidx.credentials.CredentialManager
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.data.firebase.VayalxRepository
import com.example.data.firebase.signOutUser
import com.example.data.local.LocalNotificationHelper
import com.example.data.remote.SupabaseAuthBridge
import com.example.domain.model.UserRole
import com.example.domain.model.VerificationStatus
import com.example.domain.model.isPreAuthorizedAdminEmail
import com.example.ui.admin.AdminPortalScreen
import com.example.ui.admin.AdminViewModel
import com.example.ui.auth.AccountGateState
import com.example.ui.auth.LoginEmailVerificationGateScreen
import com.example.ui.auth.PermanentOccupationOnboardingScreen
import com.example.ui.auth.SessionViewModel
import com.example.ui.auth.WelcomeAuthScreen
import com.example.ui.components.VayalxErrorState
import com.example.ui.components.VayalxLoadingState
import com.example.ui.components.VayalxSecondaryButton
import com.example.ui.customer.CustomerPortalScreen
import com.example.ui.customer.CustomerViewModel
import com.example.ui.delivery.DeliveryPortalScreen
import com.example.ui.delivery.DeliveryViewModel
import com.example.ui.farmer.FarmerPortalScreen
import com.example.ui.farmer.FarmerViewModel
import com.example.ui.i18n.AppLanguage
import com.example.ui.i18n.LanguagePreferences
import com.example.ui.i18n.LocalVayalxStrings
import com.example.ui.i18n.stringsFor
import com.example.ui.theme.ThemePreferences
import com.example.ui.theme.VayalxAppThemeMode
import com.example.ui.theme.VayalxTheme
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.light(AndroidColor.TRANSPARENT, AndroidColor.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.light(AndroidColor.TRANSPARENT, AndroidColor.TRANSPARENT)
        )
        LocalNotificationHelper.ensureChannel(this)
        setContent {
            VayalxRootApp()
        }
    }
}

@Composable
fun VayalxRootApp() {
    val context = LocalContext.current
    val view = LocalView.current
    val scope = rememberCoroutineScope()
    val languagePrefs = remember(context) { LanguagePreferences(context.applicationContext) }
    val themePrefs = remember(context) { ThemePreferences(context.applicationContext) }
    val language by languagePrefs.languageFlow.collectAsStateWithLifecycle(initialValue = AppLanguage.ENGLISH)
    val themeMode by themePrefs.themeFlow.collectAsStateWithLifecycle(initialValue = VayalxAppThemeMode.WHITE)

    val onLanguageChange: (AppLanguage) -> Unit = { next ->
        scope.launch { languagePrefs.setLanguage(next) }
    }
    val onThemeChange: (VayalxAppThemeMode) -> Unit = { next ->
        scope.launch { themePrefs.setTheme(next) }
    }

    LaunchedEffect(themeMode) {
        val window = (view.context as? Activity)?.window
        if (window != null) {
            val controller = WindowCompat.getInsetsController(window, view)
            controller.isAppearanceLightStatusBars = !themeMode.isDark
            controller.isAppearanceLightNavigationBars = !themeMode.isDark
        }
    }

    VayalxTheme(themeMode = themeMode) {
        CompositionLocalProvider(LocalVayalxStrings provides stringsFor(language)) {
            Surface(
                modifier = Modifier.fillMaxSize(),
                color = MaterialTheme.colorScheme.background
            ) {
                VayalxAuthGate(
                    language = language,
                    onLanguageChange = onLanguageChange,
                    themeMode = themeMode,
                    onThemeChange = onThemeChange
                )
            }
        }
    }
}

@Composable
private fun VayalxOpeningSplash(statusText: String?) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .padding(32.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(20.dp)
        ) {
            Surface(
                shape = CircleShape,
                color = Color.White,
                border = BorderStroke(2.dp, MaterialTheme.colorScheme.primary),
                modifier = Modifier.size(112.dp)
            ) {
                Image(
                    painter = painterResource(id = R.drawable.vayalx_logo_small),
                    contentDescription = "VAYALX logo",
                    modifier = Modifier
                        .fillMaxSize()
                        .clip(CircleShape)
                        .padding(10.dp),
                    contentScale = ContentScale.Fit
                )
            }
            if (!statusText.isNullOrBlank()) {
                CircularProgressIndicator(
                    modifier = Modifier.size(28.dp),
                    strokeWidth = 2.5.dp,
                    color = MaterialTheme.colorScheme.primary
                )
                Text(
                    text = statusText,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun VayalxAuthGate(
    language: AppLanguage,
    onLanguageChange: (AppLanguage) -> Unit,
    themeMode: VayalxAppThemeMode,
    onThemeChange: (VayalxAppThemeMode) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val credentialManager = remember(context) { CredentialManager.create(context) }

    var currentUser by remember { mutableStateOf(Firebase.auth.currentUser) }
    var verifiedSessionUid by remember { mutableStateOf<String?>(null) }
    var restoringSession by remember { mutableStateOf(Firebase.auth.currentUser == null) }
    val supabaseBridge = remember(context) { SupabaseAuthBridge(context.applicationContext) }

    LaunchedEffect(Unit) {
        if (Firebase.auth.currentUser == null) {
            runCatching { supabaseBridge.restoreSessionIfPossible() }
            currentUser = Firebase.auth.currentUser
        }
        restoringSession = false
    }

    DisposableEffect(Unit) {
        val listener = FirebaseAuth.AuthStateListener { auth ->
            currentUser = auth.currentUser
            if (auth.currentUser == null) {
                verifiedSessionUid = null
            }
        }
        Firebase.auth.addAuthStateListener(listener)
        onDispose { Firebase.auth.removeAuthStateListener(listener) }
    }

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { /* Gracefully handled whether granted or denied */ }

    LaunchedEffect(currentUser?.uid) {
        if (currentUser != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    val signedInUser = currentUser
    if (restoringSession) {
        VayalxOpeningSplash(statusText = "Restoring your VAYALX session...")
    } else if (signedInUser == null) {
        WelcomeAuthScreen(
            language = language,
            onLanguageChange = onLanguageChange,
            onAuthSuccess = { currentUser = Firebase.auth.currentUser }
        )
    } else {
        val uid = signedInUser.uid
        val repository = remember(context) { VayalxRepository(context.applicationContext) }

        var claimEmail by remember(uid) { mutableStateOf(signedInUser.email.orEmpty()) }
        var claimEmailVerified by remember(uid) { mutableStateOf(signedInUser.isEmailVerified) }
        LaunchedEffect(uid) {
            if (claimEmail.isBlank() || !claimEmailVerified) {
                val claims = runCatching {
                    signedInUser.getIdToken(false).await().claims
                }.getOrNull().orEmpty()
                val resolvedEmail = (claims["email"] as? String).orEmpty()
                if (resolvedEmail.isNotBlank()) claimEmail = resolvedEmail
                if (claims["email_verified"] as? Boolean == true) {
                    claimEmailVerified = true
                    verifiedSessionUid = uid
                }
            }
        }

        // Key strictly by UID so account switches tear down all previous role ViewModels & listeners
        key(uid) {
            val sessionViewModel: SessionViewModel = viewModel(
                key = "session_$uid",
                factory = viewModelFactory {
                    initializer { SessionViewModel(uid, repository) }
                }
            )
            val gateState by sessionViewModel.accountState.collectAsStateWithLifecycle()
            val notifications by sessionViewModel.notifications.collectAsStateWithLifecycle()
            val regBusy by sessionViewModel.registrationBusy.collectAsStateWithLifecycle()
            val regError by sessionViewModel.registrationError.collectAsStateWithLifecycle()
            val deleteMyDataBusy by sessionViewModel.deleteMyDataBusy.collectAsStateWithLifecycle()

            var lastNotifiedId by remember { mutableStateOf<String?>(null) }
            LaunchedEffect(notifications) {
                val newestUnread = notifications.firstOrNull { !it.read }
                if (newestUnread != null && newestUnread.id != lastNotifiedId) {
                    lastNotifiedId = newestUnread.id
                    LocalNotificationHelper.notifySafe(
                        context = context,
                        id = newestUnread.id.hashCode(),
                        title = newestUnread.title,
                        safeBody = newestUnread.body
                    )
                }
            }

            val performSignOut: () -> Unit = {
                verifiedSessionUid = null
                signOutUser(credentialManager, scope, context = context) {
                    currentUser = null
                }
            }

            val isVerifiedAdminEmail =
                isPreAuthorizedAdminEmail(claimEmail) && claimEmailVerified

            if (isVerifiedAdminEmail) {
                LaunchedEffect(uid, gateState) {
                    if (gateState is AccountGateState.Unregistered) {
                        sessionViewModel.registerPermanentAccount(
                            fullName = signedInUser.displayName?.takeIf { it.trim().length >= 2 } ?: "VAYALX Administrator",
                            phone = "+91 9000000000",
                            district = "Chennai",
                            role = UserRole.ADMIN,
                            farmName = ""
                        )
                    }
                }
                val adminAccount = when (val st = gateState) {
                    is AccountGateState.Locked -> st.account.copy(
                        role = UserRole.ADMIN.apiValue,
                        verificationStatus = VerificationStatus.VERIFIED.name
                    )
                    else -> com.example.domain.model.UserAccount(
                        userId = uid,
                        email = claimEmail,
                        fullName = signedInUser.displayName?.takeIf { it.trim().length >= 2 } ?: "VAYALX Administrator",
                        phone = "+91 9000000000",
                        district = "Chennai",
                        role = UserRole.ADMIN.apiValue,
                        verificationStatus = VerificationStatus.VERIFIED.name
                    )
                }
                val adminVm: AdminViewModel = viewModel(
                    key = "admin_$uid",
                    factory = viewModelFactory {
                        initializer { AdminViewModel(adminAccount.email, repository) }
                    }
                )
                AdminPortalScreen(
                    account = adminAccount,
                    viewModel = adminVm,
                    language = language,
                    onLanguageChange = onLanguageChange,
                    themeMode = themeMode,
                    onThemeChange = onThemeChange,
                    deleteMyDataBusy = deleteMyDataBusy,
                    onDeleteMyData = {
                        sessionViewModel.deleteMyData(
                            role = UserRole.ADMIN,
                            onDeleted = performSignOut,
                            onError = { err -> adminVm.postMessage(err) }
                        )
                    },
                    onSignOut = performSignOut
                )
            } else when (val state = gateState) {
                AccountGateState.Loading -> {
                    VayalxOpeningSplash(statusText = "Verifying locked account occupation from backend...")
                }

                is AccountGateState.Error -> {
                    Box(Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            VayalxErrorState(message = state.message)
                            Spacer(Modifier.height(16.dp))
                            VayalxSecondaryButton(text = "Sign Out", onClick = performSignOut)
                        }
                    }
                }

                AccountGateState.Unregistered -> {
                    PermanentOccupationOnboardingScreen(
                        signedInEmail = claimEmail,
                        signedInDisplayName = signedInUser.displayName ?: "",
                        isEmailVerified = claimEmailVerified,
                        busy = regBusy,
                        errorMessage = regError,
                        language = language,
                        onLanguageChange = onLanguageChange,
                        onSubmitRegistration = { name, phone, district, role, farmName, landPhoto, licensePhoto, vehiclePhoto, bankHolder, bankAcc, bankIfsc, bankName, bankUpiId ->
                            // Step 1 of registration already verified the user's registered email address
                            verifiedSessionUid = uid
                            scope.launch {
                                runCatching { supabaseBridge.syncLockedRoleWithBridge(role.apiValue) }
                                sessionViewModel.registerPermanentAccount(
                                    fullName = name,
                                    phone = phone,
                                    district = district,
                                    role = role,
                                    farmName = farmName,
                                    landPhotoData = landPhoto,
                                    licensePhotoData = licensePhoto,
                                    vehiclePhotoData = vehiclePhoto,
                                    bankAccountHolderName = bankHolder,
                                    bankAccountNumber = bankAcc,
                                    bankIfscCode = bankIfsc,
                                    bankName = bankName,
                                    bankUpiId = bankUpiId
                                )
                            }
                        },
                        onSignOut = performSignOut
                    )
                }

                is AccountGateState.Locked -> {
                    val account = state.account
                    // Returning non-admin users verify their registered email address before entering their portal
                    if (account.parsedRole != UserRole.ADMIN && verifiedSessionUid != uid) {
                        LoginEmailVerificationGateScreen(
                            account = account,
                            isEmailVerified = claimEmailVerified,
                            language = language,
                            onLanguageChange = onLanguageChange,
                            onVerificationPassed = { _ -> verifiedSessionUid = uid },
                            onSignOut = performSignOut
                        )
                    } else {
                        // Permanent Role-Locked Navigation: Each user enters ONLY their backend-verified portal.
                        when (account.parsedRole) {
                            UserRole.FARMER -> {
                                val isVerified = account.parsedVerification == VerificationStatus.VERIFIED
                                val farmerVm: FarmerViewModel = viewModel(
                                    key = "farmer_${uid}_$isVerified",
                                    factory = viewModelFactory {
                                        initializer {
                                            FarmerViewModel(
                                                farmerUid = uid,
                                                isVerifiedFarmer = isVerified,
                                                repository = repository,
                                                initialDistrict = account.district.ifBlank { "Thanjavur" }
                                            )
                                        }
                                    }
                                )
                                FarmerPortalScreen(
                                    account = account,
                                    viewModel = farmerVm,
                                    notifications = notifications,
                                    onMarkNotificationRead = sessionViewModel::markNotificationRead,
                                    language = language,
                                    onLanguageChange = onLanguageChange,
                                    themeMode = themeMode,
                                    onThemeChange = onThemeChange,
                                    onUploadLandPhoto = { photo ->
                                        sessionViewModel.uploadVerificationPhotos(landPhotoData = photo) { res ->
                                            res.onSuccess {
                                                farmerVm.postActionMessage("Land verification photo uploaded.")
                                            }.onFailure { err ->
                                                farmerVm.postActionMessage(err.message ?: "Failed to upload land photo.")
                                            }
                                        }
                                    },
                                    onSubmitBankDetails = { holder, bankName, accNo, ifsc, upiId ->
                                        sessionViewModel.submitFarmerBankDetails(
                                            accountHolderName = holder,
                                            bankName = bankName,
                                            accountNumber = accNo,
                                            ifscCode = ifsc,
                                            upiId = upiId
                                        ) { res ->
                                            res.onSuccess {
                                                farmerVm.postActionMessage("Bank details submitted to Administration for verification.")
                                            }.onFailure { err ->
                                                farmerVm.postActionMessage(err.message ?: "Unable to submit bank details.")
                                            }
                                        }
                                    },
                                    deleteMyDataBusy = deleteMyDataBusy,
                                    onDeleteMyData = {
                                        sessionViewModel.deleteMyData(
                                            role = UserRole.FARMER,
                                            onDeleted = performSignOut,
                                            onError = { err -> farmerVm.postActionMessage(err) }
                                        )
                                    },
                                    onSignOut = performSignOut
                                )
                            }

                            UserRole.CUSTOMER -> {
                                val customerVm: CustomerViewModel = viewModel(
                                    key = "customer_$uid",
                                    factory = viewModelFactory {
                                        initializer { CustomerViewModel(uid, repository) }
                                    }
                                )
                                CustomerPortalScreen(
                                    account = account,
                                    viewModel = customerVm,
                                    notifications = notifications,
                                    onMarkNotificationRead = sessionViewModel::markNotificationRead,
                                    language = language,
                                    onLanguageChange = onLanguageChange,
                                    themeMode = themeMode,
                                    onThemeChange = onThemeChange,
                                    deleteMyDataBusy = deleteMyDataBusy,
                                    onDeleteMyData = {
                                        sessionViewModel.deleteMyData(
                                            role = UserRole.CUSTOMER,
                                            onDeleted = performSignOut,
                                            onError = { err -> customerVm.postMessage(err) }
                                        )
                                    },
                                    onSignOut = performSignOut
                                )
                            }

                            UserRole.DELIVERY_PARTNER -> {
                                val deliveryVm: DeliveryViewModel = viewModel(
                                    key = "delivery_$uid",
                                    factory = viewModelFactory {
                                        initializer { DeliveryViewModel(uid, repository) }
                                    }
                                )
                                DeliveryPortalScreen(
                                    account = account,
                                    viewModel = deliveryVm,
                                    notifications = notifications,
                                    onMarkNotificationRead = sessionViewModel::markNotificationRead,
                                    language = language,
                                    onLanguageChange = onLanguageChange,
                                    themeMode = themeMode,
                                    onThemeChange = onThemeChange,
                                    onUploadVerificationPhotos = { licensePhoto, vehiclePhoto ->
                                        sessionViewModel.uploadVerificationPhotos(
                                            licensePhotoData = licensePhoto,
                                            vehiclePhotoData = vehiclePhoto
                                        ) { res ->
                                            res.onSuccess {
                                                deliveryVm.postMessage("Verification document photo saved.")
                                            }.onFailure { err ->
                                                deliveryVm.postMessage(err.message ?: "Unable to upload verification photo.")
                                            }
                                        }
                                    },
                                    onSubmitBankDetails = { holder, bankName, accNo, ifsc, upiId ->
                                        sessionViewModel.submitFarmerBankDetails(
                                            accountHolderName = holder,
                                            bankName = bankName,
                                            accountNumber = accNo,
                                            ifscCode = ifsc,
                                            upiId = upiId
                                        ) { res ->
                                            res.onSuccess {
                                                deliveryVm.postMessage("Payout bank details submitted to Administration for verification.")
                                            }.onFailure { err ->
                                                deliveryVm.postMessage(err.message ?: "Unable to submit payout bank details.")
                                            }
                                        }
                                    },
                                    deleteMyDataBusy = deleteMyDataBusy,
                                    onDeleteMyData = {
                                        sessionViewModel.deleteMyData(
                                            role = UserRole.DELIVERY_PARTNER,
                                            onDeleted = performSignOut,
                                            onError = { err -> deliveryVm.postMessage(err) }
                                        )
                                    },
                                    onSignOut = performSignOut
                                )
                            }

                            UserRole.ADMIN -> {
                                val adminVm: AdminViewModel = viewModel(
                                    key = "admin_$uid",
                                    factory = viewModelFactory {
                                        initializer { AdminViewModel(account.email, repository) }
                                    }
                                )
                                AdminPortalScreen(
                                    account = account,
                                    viewModel = adminVm,
                                    language = language,
                                    onLanguageChange = onLanguageChange,
                                    themeMode = themeMode,
                                    onThemeChange = onThemeChange,
                                    deleteMyDataBusy = deleteMyDataBusy,
                                    onDeleteMyData = {
                                        sessionViewModel.deleteMyData(
                                            role = UserRole.ADMIN,
                                            onDeleted = performSignOut,
                                            onError = { err -> adminVm.postMessage(err) }
                                        )
                                    },
                                    onSignOut = performSignOut
                                )
                            }

                            null -> {
                                Box(Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
                                    VayalxErrorState(message = "Unrecognized backend role assignment.")
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
