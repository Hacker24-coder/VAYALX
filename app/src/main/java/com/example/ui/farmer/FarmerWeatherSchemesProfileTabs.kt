package com.example.ui.farmer

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Air
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.OpenInNew
import androidx.compose.material.icons.outlined.PhotoLibrary
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Thermostat
import androidx.compose.material.icons.outlined.Umbrella
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material.icons.outlined.WaterDrop
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.catalog.OfficialSchemesCatalog
import com.example.data.firebase.UiState
import com.example.data.local.PhotoEncoder
import com.example.domain.engine.CropRecommendationEngine
import com.example.domain.engine.SoilType
import com.example.domain.engine.TamilNaduSeason
import com.example.domain.engine.WaterAvailability
import com.example.domain.model.SettlementRecord
import com.example.domain.model.TamilNaduDistricts
import com.example.domain.model.UserAccount
import com.example.domain.model.VerificationStatus
import com.example.ui.components.BadgeTone
import com.example.ui.components.VayalxCard
import com.example.ui.components.VayalxDivider
import com.example.ui.components.VayalxEmptyState
import com.example.ui.components.VayalxErrorState
import com.example.ui.components.VayalxKeyValueRow
import com.example.ui.components.VayalxKpiCard
import com.example.ui.components.VayalxLoadingState
import com.example.ui.components.VayalxPhotoUploadBox
import com.example.ui.components.VayalxPrimaryButton
import com.example.ui.components.VayalxSecondaryButton
import com.example.ui.components.VayalxAccountActionSection
import com.example.ui.components.VayalxSectionHeader
import com.example.ui.components.VayalxStatusBadge
import com.example.ui.components.VayalxTextField
import com.example.ui.components.VayalxThemeSelectorCard
import com.example.ui.components.formatInr
import com.example.ui.i18n.AppLanguage
import com.example.ui.i18n.vayalxStrings
import com.example.ui.theme.LocalVayalxColors
import com.example.ui.theme.VayalxAppThemeMode
import kotlinx.coroutines.launch

@Composable
fun FarmerWeatherTab(
    viewModel: FarmerViewModel,
    language: AppLanguage
) {
    val weatherState by viewModel.weatherState.collectAsStateWithLifecycle()
    val district by viewModel.selectedDistrict.collectAsStateWithLifecycle()
    val soil by viewModel.selectedSoil.collectAsStateWithLifecycle()
    val season by viewModel.selectedSeason.collectAsStateWithLifecycle()
    val water by viewModel.selectedWater.collectAsStateWithLifecycle()
    val recommendations by viewModel.recommendations.collectAsStateWithLifecycle()

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            VayalxSectionHeader(
                title = if (language == AppLanguage.ENGLISH) "Live Farm Weather (Open-Meteo)" else "நேரடி பண்ணை வானிலை",
                subtitle = "Select your Tamil Nadu farm district for real meteorological data",
                actionLabel = "Refresh",
                onAction = { viewModel.refreshWeather(district) }
            )
            Spacer(Modifier.height(8.dp))
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(TamilNaduDistricts.all) { loc ->
                    FilterChip(
                        selected = loc.name.equals(district, ignoreCase = true),
                        onClick = { viewModel.refreshWeather(loc.name) },
                        label = { Text(if (language == AppLanguage.ENGLISH) loc.name else loc.tamilName) }
                    )
                }
            }
        }

        when (val state = weatherState) {
            UiState.Loading -> item { VayalxLoadingState("Fetching live Open-Meteo telemetry for $district...") }
            is UiState.Error -> item {
                VayalxErrorState(
                    message = state.message,
                    onRetry = { viewModel.refreshWeather(district) }
                )
            }

            is UiState.Success -> {
                val report = state.data
                item {
                    VayalxCard {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column {
                                Text(report.locationLabel, style = MaterialTheme.typography.headlineSmall)
                                Text(
                                    "${report.conditionLabel} · Observed ${report.observedAt}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            VayalxStatusBadge("LIVE", BadgeTone.VERIFIED)
                        }
                        Spacer(Modifier.height(12.dp))
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            VayalxKpiCard("Temp", "${report.temperatureC}°C", icon = Icons.Outlined.Thermostat, modifier = Modifier.weight(1f))
                            VayalxKpiCard("Humidity", "${report.humidityPct}%", icon = Icons.Outlined.WaterDrop, modifier = Modifier.weight(1f))
                        }
                        Spacer(Modifier.height(10.dp))
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            VayalxKpiCard("Rain Chance", "${report.rainfallProbabilityPct}%", icon = Icons.Outlined.Umbrella, modifier = Modifier.weight(1f))
                            VayalxKpiCard("Wind", "${report.windSpeedKmh} km/h", icon = Icons.Outlined.Air, modifier = Modifier.weight(1f))
                        }
                    }
                }

                if (report.alerts.isNotEmpty()) {
                    item {
                        VayalxCard(containerColor = LocalVayalxColors.current.pendingBg) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Icon(Icons.Outlined.WarningAmber, contentDescription = "Weather Alert", tint = LocalVayalxColors.current.pendingFg)
                                Text("Weather Alerts", style = MaterialTheme.typography.titleMedium, color = LocalVayalxColors.current.pendingFg)
                            }
                            Spacer(Modifier.height(6.dp))
                            report.alerts.forEach { alert ->
                                Text("• $alert", style = MaterialTheme.typography.bodySmall)
                            }
                        }
                    }
                }

                item {
                    VayalxCard {
                        Text("7-Day Forecast", style = MaterialTheme.typography.titleMedium)
                        Spacer(Modifier.height(8.dp))
                        report.sevenDayForecast.forEachIndexed { idx, day ->
                            if (idx > 0) VayalxDivider()
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(day.date, style = MaterialTheme.typography.labelLarge)
                                    Text(day.condition, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                                Text("Rain ${day.rainProbabilityPct}%", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.secondary)
                                Spacer(Modifier.padding(horizontal = 6.dp))
                                Text("${day.minTempC.toInt()}° / ${day.maxTempC.toInt()}°C", style = MaterialTheme.typography.labelLarge)
                            }
                        }
                    }
                }
            }
        }

        // Crop Recommendation Engine Controls
        item {
            VayalxSectionHeader(
                title = if (language == AppLanguage.ENGLISH) "Explainable Crop Advisory" else "பயிர் பரிந்துரைகள்",
                subtitle = "Tailored to your soil, Tamil Nadu season, water source, and live weather"
            )
            Spacer(Modifier.height(8.dp))
            VayalxCard {
                Text("Soil Type", style = MaterialTheme.typography.labelMedium)
                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(SoilType.entries) { s ->
                        FilterChip(
                            selected = soil == s,
                            onClick = { viewModel.updateAgronomicInputs(s, season, water) },
                            label = { Text(if (language == AppLanguage.ENGLISH) s.labelEn else s.labelTa) }
                        )
                    }
                }
                Spacer(Modifier.height(8.dp))
                Text("Season", style = MaterialTheme.typography.labelMedium)
                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(TamilNaduSeason.entries) { sn ->
                        FilterChip(
                            selected = season == sn,
                            onClick = { viewModel.updateAgronomicInputs(soil, sn, water) },
                            label = { Text(if (language == AppLanguage.ENGLISH) sn.labelEn else sn.labelTa) }
                        )
                    }
                }
                Spacer(Modifier.height(8.dp))
                Text("Water Availability", style = MaterialTheme.typography.labelMedium)
                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(WaterAvailability.entries) { w ->
                        FilterChip(
                            selected = water == w,
                            onClick = { viewModel.updateAgronomicInputs(soil, season, w) },
                            label = { Text(if (language == AppLanguage.ENGLISH) w.labelEn else w.labelTa) }
                        )
                    }
                }
            }
        }

        items(recommendations) { rec ->
            VayalxCard {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = if (language == AppLanguage.ENGLISH) rec.cropNameEn else rec.cropNameTa,
                        style = MaterialTheme.typography.titleMedium,
                        modifier = Modifier.weight(1f)
                    )
                    VayalxStatusBadge("Fit ${rec.suitabilityScore}%", BadgeTone.VERIFIED)
                }
                Spacer(Modifier.height(4.dp))
                Text("Duration: ${rec.durationDays}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.secondary)
                Spacer(Modifier.height(6.dp))
                Text("Reasoning: ${rec.reasoning}", style = MaterialTheme.typography.bodySmall)
                Spacer(Modifier.height(4.dp))
                Text("Field Note: ${rec.advisoryNote}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }

        item {
            Text(
                text = if (language == AppLanguage.ENGLISH) CropRecommendationEngine.DISCLAIMER_EN else CropRecommendationEngine.DISCLAIMER_TA,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
fun FarmerSchemesTab(
    account: UserAccount,
    viewModel: FarmerViewModel,
    language: AppLanguage
) {
    val strings = vayalxStrings()
    val context = LocalContext.current
    val schemesState by viewModel.schemesState.collectAsStateWithLifecycle()
    var levelFilter by remember { mutableStateOf("ALL") }

    if (account.parsedVerification != VerificationStatus.VERIFIED) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(20.dp),
            contentAlignment = Alignment.Center
        ) {
            VayalxCard(containerColor = LocalVayalxColors.current.pendingBg) {
                Icon(Icons.Outlined.Lock, contentDescription = "Verified Farmers Only", tint = LocalVayalxColors.current.pendingFg)
                Spacer(Modifier.height(10.dp))
                Text(strings.schemesHeader, style = MaterialTheme.typography.titleLarge)
                Spacer(Modifier.height(6.dp))
                Text(
                    text = "This section is restricted strictly to Verified Farmers in both the UI and backend security rules. Once an Administrator verifies your farm account (current status: ${account.verificationStatus}), official Central & Tamil Nadu Government schemes will unlock automatically.",
                    style = MaterialTheme.typography.bodyMedium
                )
            }
        }
        return
    }

    val liveSchemes = (schemesState as? UiState.Success)?.data.orEmpty()
    val displaySchemes = (if (liveSchemes.isNotEmpty()) liveSchemes else OfficialSchemesCatalog.officialSchemes)
        .filter { levelFilter == "ALL" || it.level == levelFilter }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            VayalxSectionHeader(
                title = strings.schemesHeader,
                subtitle = "Official Central & Tamil Nadu Government agricultural schemes (verified sources only)"
            )
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("ALL" to "All", "CENTRAL" to "Central Govt", "TAMIL_NADU" to "Tamil Nadu").forEach { (key, label) ->
                    FilterChip(
                        selected = levelFilter == key,
                        onClick = { levelFilter = key },
                        label = { Text(label) }
                    )
                }
            }
        }

        items(displaySchemes, key = { it.id }) { scheme ->
            VayalxCard {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    VayalxStatusBadge(
                        text = if (scheme.level == "TAMIL_NADU") "TAMIL NADU GOVT" else "CENTRAL GOVT",
                        tone = if (scheme.level == "TAMIL_NADU") BadgeTone.VERIFIED else BadgeTone.INFO
                    )
                    Text(
                        "Verified: ${scheme.lastVerifiedDate}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Spacer(Modifier.height(8.dp))
                Text(
                    text = if (language == AppLanguage.ENGLISH) scheme.nameEn else "${scheme.nameTa}\n${scheme.nameEn}",
                    style = MaterialTheme.typography.titleMedium
                )
                Spacer(Modifier.height(6.dp))
                Text(scheme.description, style = MaterialTheme.typography.bodySmall)
                Spacer(Modifier.height(8.dp))
                VayalxDivider()
                Spacer(Modifier.height(8.dp))
                SchemeField("Eligibility", scheme.eligibility)
                SchemeField("Benefits", scheme.benefits)
                SchemeField("Required Documents", scheme.requiredDocuments)
                SchemeField("How to Apply", scheme.applicationInstructions)
                SchemeField("Source Department", scheme.sourceDepartment)
                if (!scheme.deadline.isNullOrBlank()) {
                    SchemeField("Official Deadline", scheme.deadline)
                }
                Spacer(Modifier.height(10.dp))
                VayalxSecondaryButton(
                    text = "Open Official Portal (${scheme.officialWebsite.removePrefix("https://")})",
                    icon = Icons.Outlined.OpenInNew,
                    onClick = {
                        runCatching {
                            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(scheme.officialWebsite)))
                        }
                    },
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
    }
}

@Composable
private fun SchemeField(label: String, value: String) {
    Column(modifier = Modifier.padding(bottom = 6.dp)) {
        Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
        Text(value, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurface)
    }
}

@Composable
fun FarmerProfileEarningsTab(
    account: UserAccount,
    viewModel: FarmerViewModel,
    settlements: List<SettlementRecord>,
    themeMode: VayalxAppThemeMode,
    onThemeChange: (VayalxAppThemeMode) -> Unit,
    onUploadLandPhoto: (String) -> Unit,
    onSubmitBankDetails: (holderName: String, bankName: String, accountNumber: String, ifscCode: String) -> Unit,
    deleteMyDataBusy: Boolean,
    onDeleteMyData: () -> Unit,
    onSignOut: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val profile by viewModel.farmerProfile.collectAsStateWithLifecycle()
    val payout by viewModel.payoutInfo.collectAsStateWithLifecycle()

    var fullName by remember(account.fullName) { mutableStateOf(account.fullName) }
    var phone by remember(account.phone) { mutableStateOf(account.phone) }
    var farmName by remember(profile?.farmName) { mutableStateOf(profile?.farmName ?: "${account.fullName} Farm") }
    var district by remember(profile?.district) { mutableStateOf(profile?.district ?: account.district) }
    var bio by remember(profile?.bio) { mutableStateOf(profile?.bio ?: "") }
    var photoData by remember { mutableStateOf(account.photoData) }

    // Farmer Bank Account Details (Verified by Admin)
    var bankHolderName by remember(account.bankAccountHolderName) { mutableStateOf(account.bankAccountHolderName ?: account.fullName) }
    var bankName by remember(account.bankName) { mutableStateOf(account.bankName ?: "") }
    var bankAccountNumber by remember(account.bankAccountNumber) { mutableStateOf(account.bankAccountNumber ?: "") }
    var bankIfscCode by remember(account.bankIfscCode) { mutableStateOf(account.bankIfscCode ?: "") }
    var bankFormMessage by remember { mutableStateOf<String?>(null) }
    var showComplaintDialog by remember { mutableStateOf(false) }

    val photoPicker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) {
            scope.launch {
                PhotoEncoder.encodeUriToBase64(context, uri)
                    .onSuccess { photoData = it }
                    .onFailure { err -> viewModel.postActionMessage(err.message ?: "Could not process profile photo.") }
            }
        }
    }
    val landPhotoPicker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) {
            scope.launch {
                PhotoEncoder.encodeUriToBase64(context, uri)
                    .onSuccess { encoded -> onUploadLandPhoto(encoded) }
                    .onFailure { err -> viewModel.postActionMessage(err.message ?: "Could not process land photo.") }
            }
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 18.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp)
    ) {
        item {
            VayalxCard {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(account.fullName.ifBlank { "Farmer" }, style = MaterialTheme.typography.titleMedium)
                        Text(account.email, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    VayalxStatusBadge(
                        text = account.verificationStatus,
                        tone = if (account.parsedVerification == VerificationStatus.VERIFIED) BadgeTone.VERIFIED else BadgeTone.PENDING
                    )
                }
            }
        }

        // Bank Account Details Card (Admin Verified)
        item {
            VayalxCard {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Bank Account (Admin Verified)", style = MaterialTheme.typography.titleMedium)
                    val bankTone = when (account.parsedBankVerification) {
                        VerificationStatus.VERIFIED -> BadgeTone.VERIFIED
                        VerificationStatus.PENDING -> BadgeTone.PENDING
                        VerificationStatus.REJECTED -> BadgeTone.ERROR
                    }
                    VayalxStatusBadge(
                        text = if (account.hasBankDetails) account.parsedBankVerification.name else "REQUIRED",
                        tone = if (account.hasBankDetails) bankTone else BadgeTone.ERROR
                    )
                }
                Spacer(Modifier.height(12.dp))
                VayalxTextField(value = bankHolderName, onValueChange = { bankHolderName = it; bankFormMessage = null }, label = "Account Holder Name")
                Spacer(Modifier.height(10.dp))
                VayalxTextField(value = bankName, onValueChange = { bankName = it; bankFormMessage = null }, label = "Bank Name")
                Spacer(Modifier.height(10.dp))
                VayalxTextField(
                    value = bankAccountNumber,
                    onValueChange = { bankAccountNumber = it.filter { ch -> ch.isDigit() }.take(24); bankFormMessage = null },
                    label = "Account Number",
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number)
                )
                Spacer(Modifier.height(10.dp))
                VayalxTextField(
                    value = bankIfscCode,
                    onValueChange = { bankIfscCode = it.uppercase().take(16); bankFormMessage = null },
                    label = "IFSC Code"
                )
                if (!bankFormMessage.isNullOrBlank()) {
                    Spacer(Modifier.height(8.dp))
                    Text(bankFormMessage!!, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Spacer(Modifier.height(14.dp))
                VayalxPrimaryButton(
                    text = "Submit Bank Details for Verification",
                    onClick = {
                        when {
                            bankHolderName.trim().length < 2 -> bankFormMessage = "Enter account holder name."
                            bankName.trim().length < 2 -> bankFormMessage = "Enter bank name."
                            bankAccountNumber.trim().length < 6 -> bankFormMessage = "Enter valid account number."
                            bankIfscCode.trim().length < 6 -> bankFormMessage = "Enter valid IFSC code."
                            else -> {
                                bankFormMessage = null
                                onSubmitBankDetails(bankHolderName, bankName, bankAccountNumber, bankIfscCode)
                            }
                        }
                    },
                    modifier = Modifier.fillMaxWidth().testTag("farmer_submit_bank_button")
                )
            }
        }

        // Land Verification Photo
        item {
            VayalxCard {
                VayalxPhotoUploadBox(
                    title = "Land Verification Photo",
                    subtitle = "Upload or update your farm land photo for Administration verification",
                    imageData = account.landPhotoData,
                    onPickPhoto = {
                        landPhotoPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                    },
                    testTag = "profile_land_photo_upload"
                )
            }
        }

        item {
            VayalxThemeSelectorCard(
                currentTheme = themeMode,
                onSelectTheme = onThemeChange
            )
        }

        item {
            VayalxCard {
                Text("Farm Profile", style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(12.dp))
                VayalxSecondaryButton(
                    text = if (photoData.isNullOrBlank()) "Upload Profile Photo" else "Update Profile Photo",
                    icon = Icons.Outlined.PhotoLibrary,
                    onClick = { photoPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(12.dp))
                VayalxTextField(value = fullName, onValueChange = { fullName = it }, label = "Name")
                Spacer(Modifier.height(10.dp))
                VayalxTextField(value = phone, onValueChange = { phone = it }, label = "Mobile Number")
                Spacer(Modifier.height(10.dp))
                VayalxTextField(value = farmName, onValueChange = { farmName = it }, label = "Farm Name")
                Spacer(Modifier.height(10.dp))
                VayalxTextField(value = district, onValueChange = { district = it }, label = "District")
                Spacer(Modifier.height(10.dp))
                VayalxTextField(value = bio, onValueChange = { bio = it }, label = "About", singleLine = false, maxLines = 3)
                Spacer(Modifier.height(14.dp))
                VayalxPrimaryButton(
                    text = "Save Profile",
                    onClick = {
                        viewModel.saveFarmAndUserProfile(
                            fullName = fullName,
                            phone = phone,
                            farmName = farmName,
                            district = district,
                            soil = SoilType.fromString(profile?.soilType),
                            water = WaterAvailability.fromString(profile?.waterAvailability),
                            bio = bio,
                            upiOrBank = payout?.primaryValue ?: bankAccountNumber,
                            ifscOrBranch = payout?.secondaryValue ?: bankIfscCode,
                            photoData = photoData
                        )
                    },
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }

        item {
            VayalxCard {
                Text("Admin-Approved Payouts", style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(8.dp))
                if (settlements.isEmpty()) {
                    Text(
                        "Customer payments arrive with Administration first and split to your bank account once approved.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                } else {
                    settlements.forEachIndexed { idx, s ->
                        if (idx > 0) VayalxDivider()
                        VayalxKeyValueRow(
                            label = "Order #${s.orderId.take(8)} (${s.status})",
                            value = formatInr(s.amount)
                        )
                    }
                }
            }
        }

        item {
            VayalxSecondaryButton(
                text = "Support Ticket",
                onClick = { showComplaintDialog = true },
                modifier = Modifier.fillMaxWidth()
            )
        }

        item {
            VayalxAccountActionSection(
                deleteBusy = deleteMyDataBusy,
                onConfirmDeleteMyData = onDeleteMyData,
                onLogOut = onSignOut,
                logOutTestTag = "farmer_sign_out_button"
            )
            Spacer(Modifier.height(12.dp))
        }
    }

    if (showComplaintDialog) {
        ComplaintSubmissionDialog(
            onDismiss = { showComplaintDialog = false },
            onSubmit = { subject, details ->
                viewModel.submitComplaint(subject, details)
                showComplaintDialog = false
            }
        )
    }
}

@Composable
fun ComplaintSubmissionDialog(
    onDismiss: () -> Unit,
    onSubmit: (subject: String, details: String) -> Unit
) {
    var subject by remember { mutableStateOf("") }
    var details by remember { mutableStateOf("") }
    var errorText by remember { mutableStateOf<String?>(null) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Submit Complaint / Support Request") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (!errorText.isNullOrBlank()) {
                    VayalxErrorState(errorText!!)
                }
                VayalxTextField(
                    value = subject,
                    onValueChange = { subject = it; errorText = null },
                    label = "Subject"
                )
                VayalxTextField(
                    value = details,
                    onValueChange = { details = it; errorText = null },
                    label = "Details",
                    singleLine = false,
                    maxLines = 4
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    when {
                        subject.trim().length < 3 -> errorText = "Please enter a subject (at least 3 characters)."
                        details.trim().length < 5 -> errorText = "Please describe the issue (at least 5 characters)."
                        else -> onSubmit(subject.trim(), details.trim())
                    }
                }
            ) { Text("Submit") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}
