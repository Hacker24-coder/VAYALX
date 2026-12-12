package com.example.ui.delivery

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AccountBalanceWallet
import androidx.compose.material.icons.outlined.Assignment
import androidx.compose.material.icons.outlined.LocalShipping
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.firebase.UiState
import com.example.data.local.PhotoEncoder
import com.example.domain.engine.DeliveryWorkflowEngine
import com.example.domain.model.DeliveryAssignment
import com.example.domain.model.DeliveryStatus
import com.example.domain.model.NotificationItem
import com.example.domain.model.UserAccount
import com.example.domain.model.VerificationStatus
import com.example.ui.components.BadgeTone
import com.example.ui.components.VayalxAccountActionSection
import com.example.ui.components.VayalxCard
import com.example.ui.components.VayalxDivider
import com.example.ui.components.VayalxEmptyState
import com.example.ui.components.VayalxErrorState
import com.example.ui.components.VayalxKeyValueRow
import com.example.ui.components.VayalxKpiCard
import com.example.ui.components.VayalxLanguageToggle
import com.example.ui.components.VayalxLoadingState
import com.example.ui.components.VayalxPhotoUploadBox
import com.example.ui.components.VayalxPortalTopBarTitle
import com.example.ui.components.VayalxPrimaryButton
import com.example.ui.components.VayalxSecondaryButton
import com.example.ui.components.VayalxStatusBadge
import com.example.ui.components.VayalxTextField
import com.example.ui.components.VayalxThemeSelectorCard
import com.example.ui.components.formatInr
import com.example.ui.farmer.ComplaintSubmissionDialog
import com.example.ui.farmer.NotificationsDialog
import com.example.ui.i18n.AppLanguage
import com.example.ui.i18n.vayalxStrings
import com.example.ui.theme.VayalxAppThemeMode
import kotlinx.coroutines.launch

private enum class DeliveryTab(val label: String, val icon: ImageVector) {
    AVAILABLE("Available", Icons.Outlined.Assignment),
    ACTIVE("Deliveries", Icons.Outlined.LocalShipping),
    EARNINGS("Earnings", Icons.Outlined.AccountBalanceWallet),
    PROFILE("Profile", Icons.Outlined.Person)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DeliveryPortalScreen(
    account: UserAccount,
    viewModel: DeliveryViewModel,
    notifications: List<NotificationItem>,
    onMarkNotificationRead: (String) -> Unit,
    language: AppLanguage,
    onLanguageChange: (AppLanguage) -> Unit,
    themeMode: VayalxAppThemeMode,
    onThemeChange: (VayalxAppThemeMode) -> Unit,
    onUploadVerificationPhotos: (licensePhoto: String?, vehiclePhoto: String?) -> Unit,
    deleteMyDataBusy: Boolean,
    onDeleteMyData: () -> Unit,
    onSignOut: () -> Unit
) {
    val strings = vayalxStrings()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val availableState by viewModel.availableAssignments.collectAsStateWithLifecycle()
    val myDeliveriesState by viewModel.myDeliveries.collectAsStateWithLifecycle()
    val settlements by viewModel.settlements.collectAsStateWithLifecycle()
    val deliveryDetails by viewModel.deliveryDetails.collectAsStateWithLifecycle()
    val busyAssignmentIds by viewModel.busyAssignmentIds.collectAsStateWithLifecycle()
    val message by viewModel.message.collectAsStateWithLifecycle()

    val licensePicker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) {
            scope.launch {
                PhotoEncoder.encodeUriToBase64(context, uri)
                    .onSuccess { encoded -> onUploadVerificationPhotos(encoded, null) }
                    .onFailure { err -> viewModel.postMessage(err.message ?: "Could not process driving license photo.") }
            }
        }
    }
    val vehiclePicker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) {
            scope.launch {
                PhotoEncoder.encodeUriToBase64(context, uri)
                    .onSuccess { encoded -> onUploadVerificationPhotos(null, encoded) }
                    .onFailure { err -> viewModel.postMessage(err.message ?: "Could not process vehicle photo.") }
            }
        }
    }

    var selectedTab by remember { mutableIntStateOf(0) }
    var showNotifications by remember { mutableStateOf(false) }
    var failDialogTarget by remember { mutableStateOf<Pair<DeliveryAssignment, DeliveryStatus>?>(null) }

    BackHandler(enabled = selectedTab != 0) {
        selectedTab = 0
    }

    val snackbarHostState = remember { SnackbarHostState() }
    LaunchedEffect(message) {
        if (!message.isNullOrBlank()) {
            snackbarHostState.showSnackbar(message!!)
            viewModel.clearMessage()
        }
    }

    val unreadCount = remember(notifications) { notifications.count { !it.read } }
    val tabs = DeliveryTab.entries

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val useRail = maxWidth >= 680.dp
        Scaffold(
            snackbarHost = { SnackbarHost(snackbarHostState) },
            topBar = {
                TopAppBar(
                    title = {
                        VayalxPortalTopBarTitle(
                            displayName = account.fullName.ifBlank { strings.deliveryPartner }
                        )
                    },
                    actions = {
                        VayalxLanguageToggle(currentLanguage = language, onToggle = onLanguageChange)
                        IconButton(onClick = { showNotifications = true }) {
                            BadgedBox(badge = { if (unreadCount > 0) Badge { Text("$unreadCount") } }) {
                                Icon(Icons.Outlined.Notifications, contentDescription = strings.notificationsTitle)
                            }
                        }
                    },
                    colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background)
                )
            },
            bottomBar = {
                if (!useRail) {
                    NavigationBar(containerColor = MaterialTheme.colorScheme.surface) {
                        tabs.forEachIndexed { idx, tab ->
                            NavigationBarItem(
                                selected = selectedTab == idx,
                                onClick = { selectedTab = idx },
                                icon = { Icon(tab.icon, contentDescription = tab.label) },
                                label = {
                                    Text(
                                        text = tab.label,
                                        maxLines = 1,
                                        softWrap = false,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                },
                                modifier = Modifier.testTag("delivery_tab_${tab.name.lowercase()}")
                            )
                        }
                    }
                }
            }
        ) { innerPadding ->
            Row(modifier = Modifier.fillMaxSize().padding(innerPadding)) {
                if (useRail) {
                    NavigationRail(containerColor = MaterialTheme.colorScheme.surface) {
                        tabs.forEachIndexed { idx, tab ->
                            NavigationRailItem(
                                selected = selectedTab == idx,
                                onClick = { selectedTab = idx },
                                icon = { Icon(tab.icon, contentDescription = tab.label) },
                                label = { Text(tab.label) }
                            )
                        }
                    }
                }

                Box(modifier = Modifier.weight(1f).fillMaxSize()) {
                    when (tabs[selectedTab]) {
                        DeliveryTab.AVAILABLE -> {
                            LazyColumn(
                                contentPadding = PaddingValues(horizontal = 18.dp, vertical = 18.dp),
                                verticalArrangement = Arrangement.spacedBy(16.dp)
                            ) {
                                if (account.licensePhotoData.isNullOrBlank() || account.vehiclePhotoData.isNullOrBlank()) {
                                    item {
                                        VayalxCard {
                                            Text("Verification Documents Required", style = MaterialTheme.typography.titleMedium)
                                            Spacer(Modifier.height(12.dp))
                                            VayalxPhotoUploadBox(
                                                title = "Driving License Photo",
                                                subtitle = "Upload a clear photo of your valid driving license",
                                                imageData = account.licensePhotoData,
                                                onPickPhoto = {
                                                    licensePicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                                                },
                                                testTag = "delivery_banner_license_upload"
                                            )
                                            Spacer(Modifier.height(12.dp))
                                            VayalxPhotoUploadBox(
                                                title = "Delivery Vehicle Photo",
                                                subtitle = "Upload a photo of the vehicle you will drive",
                                                imageData = account.vehiclePhotoData,
                                                onPickPhoto = {
                                                    vehiclePicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                                                },
                                                testTag = "delivery_banner_vehicle_upload"
                                            )
                                        }
                                    }
                                }
                                when (val st = availableState) {
                                    UiState.Loading -> item { VayalxLoadingState("Loading pickups...") }
                                    is UiState.Error -> item { VayalxErrorState(st.message) }
                                    is UiState.Success -> {
                                        if (st.data.isEmpty()) {
                                            item {
                                                VayalxEmptyState(
                                                    title = "No Open Pickups",
                                                    description = "New farm pickup jobs will appear here."
                                                )
                                            }
                                        } else {
                                            items(st.data, key = { it.id }) { job ->
                                                VayalxCard {
                                                    Row(
                                                        modifier = Modifier.fillMaxWidth(),
                                                        horizontalArrangement = Arrangement.SpaceBetween,
                                                        verticalAlignment = Alignment.CenterVertically
                                                    ) {
                                                        Text(job.pickupDistrict, style = MaterialTheme.typography.titleMedium)
                                                        VayalxStatusBadge(formatInr(job.deliveryAllocation), BadgeTone.VERIFIED)
                                                    }
                                                    Spacer(Modifier.height(6.dp))
                                                    Text("${job.farmerName} · ${job.totalKg} kg", style = MaterialTheme.typography.bodyMedium)
                                                    Spacer(Modifier.height(10.dp))
                                                    val isBusy = job.id in busyAssignmentIds
                                                    VayalxPrimaryButton(
                                                        text = "Accept Pickup",
                                                        loading = isBusy,
                                                        enabled = !isBusy,
                                                        onClick = { viewModel.claimAssignment(job.id, account) },
                                                        modifier = Modifier.fillMaxWidth().testTag("claim_assignment_${job.id}")
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        DeliveryTab.ACTIVE -> {
                            when (val st = myDeliveriesState) {
                                UiState.Loading -> VayalxLoadingState("Loading your deliveries...")
                                is UiState.Error -> Box(Modifier.padding(16.dp)) { VayalxErrorState(st.message) }
                                is UiState.Success -> {
                                    if (st.data.isEmpty()) {
                                        Box(Modifier.padding(16.dp)) {
                                            VayalxEmptyState(
                                                title = "No Claimed Deliveries",
                                                description = "Accept an available farm pickup to start the 7-stage delivery workflow."
                                            )
                                        }
                                    } else {
                                        LazyColumn(
                                            contentPadding = PaddingValues(16.dp),
                                            verticalArrangement = Arrangement.spacedBy(12.dp)
                                        ) {
                                            items(st.data, key = { it.id }) { job ->
                                                val status = job.parsedStatus
                                                val nextStep = DeliveryWorkflowEngine.nextPrimaryStatus(status)
                                                VayalxCard {
                                                    Row(
                                                        modifier = Modifier.fillMaxWidth(),
                                                        horizontalArrangement = Arrangement.SpaceBetween,
                                                        verticalAlignment = Alignment.CenterVertically
                                                    ) {
                                                        Text("Job #${job.id.take(8)}", style = MaterialTheme.typography.titleMedium)
                                                        VayalxStatusBadge(
                                                            text = status.labelEn,
                                                            tone = when {
                                                                status == DeliveryStatus.DELIVERED -> BadgeTone.VERIFIED
                                                                status == DeliveryStatus.FAILED || status == DeliveryStatus.CANCELLED -> BadgeTone.ERROR
                                                                else -> BadgeTone.INFO
                                                            }
                                                        )
                                                    }
                                                    Spacer(Modifier.height(8.dp))
                                                    VayalxKeyValueRow("Pickup (Farmer)", "${job.farmerName} (${job.pickupDistrict})", monoValue = false)
                                                    VayalxKeyValueRow("Drop (Customer)", "${job.customerName} · ${job.dropAddress}", monoValue = false)
                                                    VayalxKeyValueRow("Load & Delivery Fee", "${job.totalKg} kg · ${formatInr(job.deliveryAllocation)}")

                                                    if (job.timeline.isNotEmpty()) {
                                                        VayalxDivider(Modifier.padding(vertical = 8.dp))
                                                        job.timeline.takeLast(4).forEach { entry ->
                                                            Text("• $entry", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                                        }
                                                    }

                                                    if (!status.terminal && nextStep != null) {
                                                        val isBusy = job.id in busyAssignmentIds
                                                        Spacer(Modifier.height(10.dp))
                                                        VayalxPrimaryButton(
                                                            text = "Mark: ${nextStep.labelEn}",
                                                            loading = isBusy,
                                                            enabled = !isBusy,
                                                            onClick = { viewModel.advanceStatus(job, nextStep) },
                                                            modifier = Modifier.fillMaxWidth()
                                                        )
                                                        Spacer(Modifier.height(8.dp))
                                                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                                            VayalxSecondaryButton(
                                                                text = "Mark Failed",
                                                                enabled = !isBusy,
                                                                onClick = { failDialogTarget = job to DeliveryStatus.FAILED },
                                                                modifier = Modifier.weight(1f)
                                                            )
                                                            VayalxSecondaryButton(
                                                                text = "Cancel",
                                                                enabled = !isBusy,
                                                                onClick = { failDialogTarget = job to DeliveryStatus.CANCELLED },
                                                                modifier = Modifier.weight(1f)
                                                            )
                                                        }
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        DeliveryTab.EARNINGS -> {
                            val list = (myDeliveriesState as? UiState.Success)?.data ?: emptyList()
                            val completed = list.filter { it.parsedStatus == DeliveryStatus.DELIVERED }
                            val totalEarned = completed.sumOf { it.deliveryAllocation }
                            val pendingPayout = settlements.filter { it.status == "PENDING" }.sumOf { it.amount }
                            val completedPayout = settlements.filter { it.status == "COMPLETED" }.sumOf { it.amount }

                            LazyColumn(
                                contentPadding = PaddingValues(16.dp),
                                verticalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                item {
                                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                        VayalxKpiCard("Completed Jobs", "${completed.size}", subtitle = "Delivered safely", modifier = Modifier.weight(1f))
                                        VayalxKpiCard("Total Delivery Fees", formatInr(totalEarned), subtitle = "Pending: ${formatInr(pendingPayout)}", modifier = Modifier.weight(1f))
                                    }
                                }
                                item {
                                    VayalxCard {
                                        Text("Settlement Ledger", style = MaterialTheme.typography.titleMedium)
                                        Spacer(Modifier.height(6.dp))
                                        VayalxKeyValueRow("Completed Payouts", formatInr(completedPayout))
                                        VayalxKeyValueRow("Pending Settlements", formatInr(pendingPayout))
                                        if (settlements.isNotEmpty()) {
                                            VayalxDivider(Modifier.padding(vertical = 8.dp))
                                            settlements.forEach { s ->
                                                VayalxKeyValueRow("Order #${s.orderId.take(8)} (${s.status})", formatInr(s.amount))
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        DeliveryTab.PROFILE -> {
                            var fullName by remember(account.fullName) { mutableStateOf(account.fullName) }
                            var phone by remember(account.phone) { mutableStateOf(account.phone) }
                            var district by remember(account.district) { mutableStateOf(account.district) }
                            var vehicle by remember(deliveryDetails?.primaryValue) { mutableStateOf(deliveryDetails?.primaryValue ?: "") }
                            var license by remember(deliveryDetails?.secondaryValue) { mutableStateOf(deliveryDetails?.secondaryValue ?: "") }
                            var showComplaint by remember { mutableStateOf(false) }

                            LazyColumn(
                                contentPadding = PaddingValues(16.dp),
                                verticalArrangement = Arrangement.spacedBy(14.dp)
                            ) {
                                item {
                                    VayalxCard {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(account.fullName.ifBlank { "Delivery Partner" }, style = MaterialTheme.typography.titleMedium)
                                                Text(account.email, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                            }
                                            VayalxStatusBadge(
                                                text = account.verificationStatus,
                                                tone = if (account.parsedVerification == VerificationStatus.VERIFIED) BadgeTone.VERIFIED else BadgeTone.PENDING
                                            )
                                        }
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
                                        Text("License & Vehicle Photos", style = MaterialTheme.typography.titleMedium)
                                        Spacer(Modifier.height(14.dp))
                                        VayalxPhotoUploadBox(
                                            title = "Driving License Photo",
                                            subtitle = "Upload your valid driving license",
                                            imageData = account.licensePhotoData,
                                            onPickPhoto = {
                                                licensePicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                                            },
                                            testTag = "delivery_profile_license_upload"
                                        )
                                        Spacer(Modifier.height(12.dp))
                                        VayalxPhotoUploadBox(
                                            title = "Delivery Vehicle Photo",
                                            subtitle = "Upload a photo of your delivery vehicle",
                                            imageData = account.vehiclePhotoData,
                                            onPickPhoto = {
                                                vehiclePicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                                            },
                                            testTag = "delivery_profile_vehicle_upload"
                                        )
                                    }
                                }
                                item {
                                    VayalxCard {
                                        Text("Fleet Details", style = MaterialTheme.typography.titleMedium)
                                        Spacer(Modifier.height(10.dp))
                                        VayalxTextField(value = fullName, onValueChange = { fullName = it }, label = "Name")
                                        Spacer(Modifier.height(8.dp))
                                        VayalxTextField(value = phone, onValueChange = { phone = it }, label = "Mobile Number")
                                        Spacer(Modifier.height(8.dp))
                                        VayalxTextField(value = district, onValueChange = { district = it }, label = "District")
                                        Spacer(Modifier.height(8.dp))
                                        VayalxTextField(value = vehicle, onValueChange = { vehicle = it }, label = "Vehicle Number")
                                        Spacer(Modifier.height(8.dp))
                                        VayalxTextField(value = license, onValueChange = { license = it }, label = "License ID")
                                        Spacer(Modifier.height(12.dp))
                                        VayalxPrimaryButton(
                                            text = "Save",
                                            onClick = { viewModel.savePartnerProfile(fullName, phone, district, vehicle, license) },
                                            modifier = Modifier.fillMaxWidth()
                                        )
                                    }
                                }
                                item {
                                    VayalxSecondaryButton(
                                        text = "Support Ticket",
                                        onClick = { showComplaint = true },
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                }
                                item {
                                    VayalxAccountActionSection(
                                        deleteBusy = deleteMyDataBusy,
                                        onConfirmDeleteMyData = onDeleteMyData,
                                        onLogOut = onSignOut,
                                        logOutTestTag = "delivery_sign_out_button"
                                    )
                                }
                            }
                            if (showComplaint) {
                                ComplaintSubmissionDialog(
                                    onDismiss = { showComplaint = false },
                                    onSubmit = { s, d -> viewModel.submitComplaint(s, d); showComplaint = false }
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    failDialogTarget?.let { (job, targetStatus) ->
        var reason by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { failDialogTarget = null },
            title = { Text("Mark Delivery as ${targetStatus.labelEn}") },
            text = {
                VayalxTextField(value = reason, onValueChange = { reason = it }, label = "Reason", singleLine = false, maxLines = 3)
            },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.advanceStatus(job, targetStatus, reason.ifBlank { targetStatus.labelEn })
                    failDialogTarget = null
                }) { Text("Confirm") }
            },
            dismissButton = {
                TextButton(onClick = { failDialogTarget = null }) { Text("Back") }
            }
        )
    }

    if (showNotifications) {
        NotificationsDialog(
            notifications = notifications,
            onMarkRead = onMarkNotificationRead,
            onDismiss = { showNotifications = false }
        )
    }
}
