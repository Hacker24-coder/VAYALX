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
import androidx.compose.foundation.layout.WindowInsets
import android.Manifest
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountBalanceWallet
import androidx.compose.material.icons.filled.Assignment
import androidx.compose.material.icons.filled.LocalShipping
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.outlined.AccountBalanceWallet
import androidx.compose.material.icons.outlined.Assignment
import androidx.compose.material.icons.outlined.GpsFixed
import androidx.compose.material.icons.outlined.LocalShipping
import androidx.compose.material.icons.outlined.LocationOff
import androidx.compose.material.icons.outlined.Map
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.text.font.FontWeight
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
import com.example.data.location.DeviceLocationProvider
import com.example.data.location.LiveDeliveryTrackingService
import com.example.data.location.LiveTrackingServiceController
import com.example.data.location.TrackingServiceStatus
import com.example.data.remote.TrackingFormatters
import com.example.domain.engine.DeliveryWorkflowEngine
import com.example.domain.model.DeliveryAssignment
import com.example.domain.model.DeliveryStatus
import com.example.domain.model.NotificationItem
import com.example.domain.model.UserAccount
import com.example.domain.model.VerificationStatus
import com.example.ui.components.BadgeTone
import com.example.ui.components.SwiggyBottomNavBar
import com.example.ui.components.SwiggyDashedDivider
import com.example.ui.components.SwiggyDirectionalTabHost
import com.example.ui.components.SwiggyHeroMetric
import com.example.ui.components.SwiggyInvertedHeroCard
import com.example.ui.components.SwiggyNavDestination
import com.example.ui.components.SwiggyOrderProgressRail
import com.example.ui.components.SwiggyPortalHeader
import com.example.ui.components.SwiggyRouteConnector
import com.example.ui.components.VayalxAccountActionSection
import com.example.ui.components.VayalxCard
import com.example.ui.components.VayalxEmptyState
import com.example.ui.components.VayalxErrorState
import com.example.ui.components.VayalxKeyValueRow
import com.example.ui.components.VayalxLoadingState
import com.example.ui.components.VayalxPhotoUploadBox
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
import com.example.ui.payment.PayoutBankAccountCard
import com.example.ui.theme.VayalxAppThemeMode
import com.example.ui.tracking.LiveDeliveryTrackingDialog
import kotlinx.coroutines.launch

private enum class DeliveryTab(
    val label: String,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector
) {
    AVAILABLE("Available", Icons.Filled.Assignment, Icons.Outlined.Assignment),
    ACTIVE("Deliveries", Icons.Filled.LocalShipping, Icons.Outlined.LocalShipping),
    EARNINGS("Earnings", Icons.Filled.AccountBalanceWallet, Icons.Outlined.AccountBalanceWallet),
    PROFILE("Profile", Icons.Filled.Person, Icons.Outlined.Person)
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
    onSubmitBankDetails: (holderName: String, bankName: String, accountNumber: String, ifscCode: String, upiId: String?) -> Unit = { _, _, _, _, _ -> },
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
    val trackingServiceState by LiveTrackingServiceController.state.collectAsStateWithLifecycle()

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
    var trackedDelivery by remember { mutableStateOf<DeliveryAssignment?>(null) }
    var pendingTrackingJob by remember { mutableStateOf<DeliveryAssignment?>(null) }

    val locationPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { grants ->
        val granted = grants[Manifest.permission.ACCESS_FINE_LOCATION] == true ||
            grants[Manifest.permission.ACCESS_COARSE_LOCATION] == true
        val jobToTrack = pendingTrackingJob
        pendingTrackingJob = null
        if (granted && jobToTrack != null && jobToTrack.isActiveForLiveTracking) {
            LiveDeliveryTrackingService.startForActiveAssignment(context, jobToTrack)
            viewModel.postMessage("Live GPS tracking started for Job #${jobToTrack.id.take(8)}.")
        } else if (!granted) {
            viewModel.postMessage("Location permission denied. Live GPS tracking cannot start without GPS access.")
        }
    }

    val startTrackingWithPermissionCheck: (DeliveryAssignment) -> Unit = { job ->
        if (!job.isActiveForLiveTracking) {
            viewModel.postMessage("Live GPS tracking can only start for an active delivery assignment.")
        } else if (DeviceLocationProvider.hasAnyLocationPermission(context)) {
            LiveDeliveryTrackingService.startForActiveAssignment(context, job)
        } else {
            pendingTrackingJob = job
            locationPermissionLauncher.launch(
                arrayOf(
                    Manifest.permission.ACCESS_FINE_LOCATION,
                    Manifest.permission.ACCESS_COARSE_LOCATION
                )
            )
        }
    }

    // Automatically stop foreground tracking if the currently tracked job becomes terminal or disappears
    LaunchedEffect(myDeliveriesState, trackingServiceState.activeAssignmentId) {
        val activeTrackedId = trackingServiceState.activeAssignmentId ?: return@LaunchedEffect
        val list = (myDeliveriesState as? UiState.Success)?.data ?: return@LaunchedEffect
        val trackedJob = list.firstOrNull { it.id == activeTrackedId }
        if (trackedJob == null || !trackedJob.isActiveForLiveTracking) {
            LiveDeliveryTrackingService.stopTracking(
                context = context,
                assignmentId = activeTrackedId,
                finalStatus = trackedJob?.parsedStatus ?: DeliveryStatus.DELIVERED
            )
        }
    }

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
    val navDestinations = remember {
        tabs.map { tab ->
            SwiggyNavDestination(
                label = tab.label,
                selectedIcon = tab.selectedIcon,
                unselectedIcon = tab.unselectedIcon,
                testTag = "delivery_tab_${tab.name.lowercase()}"
            )
        }
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val useRail = maxWidth >= 680.dp
        Scaffold(
            containerColor = MaterialTheme.colorScheme.background,
            contentWindowInsets = WindowInsets(0, 0, 0, 0),
            snackbarHost = { SnackbarHost(snackbarHostState) },
            topBar = {
                SwiggyPortalHeader(
                    title = account.fullName.ifBlank { strings.deliveryPartner },
                    subtitle = "${account.district.ifBlank { "Tamil Nadu" }} · Delivery Executive",
                    leadingTag = account.verificationStatus,
                    language = language,
                    onLanguageChange = onLanguageChange,
                    unreadNotifications = unreadCount,
                    onNotificationsClick = { showNotifications = true },
                    notificationsTestTag = "delivery_notifications_button"
                )
            },
            bottomBar = {
                if (!useRail) {
                    SwiggyBottomNavBar(
                        destinations = navDestinations,
                        selectedIndex = selectedTab,
                        onSelect = { selectedTab = it }
                    )
                }
            }
        ) { innerPadding ->
            Row(modifier = Modifier.fillMaxSize().padding(innerPadding)) {
                if (useRail) {
                    NavigationRail(containerColor = MaterialTheme.colorScheme.surface) {
                        tabs.forEachIndexed { idx, tab ->
                            val selected = selectedTab == idx
                            NavigationRailItem(
                                selected = selected,
                                onClick = { selectedTab = idx },
                                icon = { Icon(if (selected) tab.selectedIcon else tab.unselectedIcon, contentDescription = tab.label) },
                                label = { Text(tab.label) },
                                modifier = Modifier.testTag("delivery_tab_${tab.name.lowercase()}")
                            )
                        }
                    }
                }

                Box(modifier = Modifier.weight(1f).fillMaxSize()) {
                    SwiggyDirectionalTabHost(
                        targetState = tabs[selectedTab],
                        indexOf = { it.ordinal },
                        modifier = Modifier.fillMaxSize()
                    ) { activeTab ->
                    when (activeTab) {
                        DeliveryTab.AVAILABLE -> {
                            LazyColumn(
                                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 16.dp),
                                verticalArrangement = Arrangement.spacedBy(16.dp)
                            ) {
                                if (account.licensePhotoData.isNullOrBlank() || account.vehiclePhotoData.isNullOrBlank()) {
                                    item {
                                        VayalxCard {
                                            Text("Verification Documents Required", style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold))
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
                                                        Text(
                                                            "${job.pickupDistrict} · ${job.totalKg} kg",
                                                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold)
                                                        )
                                                        VayalxStatusBadge(formatInr(job.deliveryAllocation), BadgeTone.VERIFIED)
                                                    }
                                                    Spacer(Modifier.height(12.dp))
                                                    SwiggyRouteConnector(
                                                        pickupTitle = "Pickup · ${job.farmerName}",
                                                        pickupSubtitle = job.pickupDistrict,
                                                        dropTitle = "Drop · ${job.customerName.ifBlank { "Customer" }}",
                                                        dropSubtitle = job.dropAddress.ifBlank { job.pickupDistrict }
                                                    )
                                                    Spacer(Modifier.height(14.dp))
                                                    val isBusy = job.id in busyAssignmentIds
                                                    VayalxPrimaryButton(
                                                        text = "Accept Pickup · ${formatInr(job.deliveryAllocation)}",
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
                                            verticalArrangement = Arrangement.spacedBy(14.dp)
                                        ) {
                                            item {
                                                VayalxCard {
                                                    Row(
                                                        modifier = Modifier.fillMaxWidth(),
                                                        horizontalArrangement = Arrangement.SpaceBetween,
                                                        verticalAlignment = Alignment.CenterVertically
                                                    ) {
                                                        Text(
                                                            text = "Live GPS Tracking Service",
                                                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold)
                                                        )
                                                        VayalxStatusBadge(
                                                            text = trackingServiceState.status.name.replace('_', ' '),
                                                            tone = when (trackingServiceState.status) {
                                                                TrackingServiceStatus.TRACKING_LIVE -> BadgeTone.VERIFIED
                                                                TrackingServiceStatus.ACQUIRING_GPS -> BadgeTone.INFO
                                                                TrackingServiceStatus.IDLE -> BadgeTone.NEUTRAL
                                                                else -> BadgeTone.ERROR
                                                            }
                                                        )
                                                    }
                                                    Spacer(Modifier.height(6.dp))
                                                    Text(
                                                        text = trackingServiceState.statusMessage,
                                                        style = MaterialTheme.typography.bodySmall,
                                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                                    )
                                                    if (trackingServiceState.lastSyncedAtMs > 0L) {
                                                        Spacer(Modifier.height(4.dp))
                                                        Text(
                                                            text = "Last Sync: ${TrackingFormatters.formatLastUpdated(trackingServiceState.lastSyncedAtMs)}",
                                                            style = MaterialTheme.typography.labelSmall,
                                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                                        )
                                                    }
                                                }
                                            }
                                            items(st.data, key = { it.id }) { job ->
                                                val status = job.parsedStatus
                                                val nextStep = DeliveryWorkflowEngine.nextPrimaryStatus(status)
                                                val isTrackingThisJob = trackingServiceState.activeAssignmentId == job.id &&
                                                    (trackingServiceState.status == TrackingServiceStatus.TRACKING_LIVE ||
                                                        trackingServiceState.status == TrackingServiceStatus.ACQUIRING_GPS)
                                                VayalxCard {
                                                    Row(
                                                        modifier = Modifier.fillMaxWidth(),
                                                        horizontalArrangement = Arrangement.SpaceBetween,
                                                        verticalAlignment = Alignment.CenterVertically
                                                    ) {
                                                        Text("Job #${job.id.take(8)}", style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold))
                                                        VayalxStatusBadge(
                                                            text = status.labelEn,
                                                            tone = when {
                                                                status == DeliveryStatus.DELIVERED -> BadgeTone.VERIFIED
                                                                status == DeliveryStatus.FAILED || status == DeliveryStatus.CANCELLED -> BadgeTone.ERROR
                                                                else -> BadgeTone.INFO
                                                            }
                                                        )
                                                    }
                                                    if (status != DeliveryStatus.FAILED && status != DeliveryStatus.CANCELLED) {
                                                        val stageIdx = when (status) {
                                                            DeliveryStatus.DELIVERED -> 4
                                                            DeliveryStatus.OUT_FOR_DELIVERY -> 3
                                                            DeliveryStatus.PICKED_UP -> 2
                                                            DeliveryStatus.REACHED_FARMER -> 1
                                                            else -> 0
                                                        }
                                                        Spacer(Modifier.height(12.dp))
                                                        SwiggyOrderProgressRail(
                                                            stages = listOf("Claimed", "At Farm", "Picked", "En Route", "Done"),
                                                            currentStageIndex = stageIdx
                                                        )
                                                    }
                                                    Spacer(Modifier.height(14.dp))
                                                    SwiggyRouteConnector(
                                                        pickupTitle = "Pickup · ${job.farmerName}",
                                                        pickupSubtitle = job.pickupDistrict,
                                                        dropTitle = "Drop · ${job.customerName}",
                                                        dropSubtitle = job.dropAddress
                                                    )
                                                    Spacer(Modifier.height(10.dp))
                                                    SwiggyDashedDivider(Modifier.padding(vertical = 4.dp))
                                                    VayalxKeyValueRow("Load & Delivery Fee (100%)", "${job.totalKg} kg · ${formatInr(job.deliveryAllocation)}", emphasized = true)
                                                    Spacer(Modifier.height(6.dp))
                                                    Text(
                                                        text = "PREPAID UPI ORDER — Do NOT collect any payment from the customer.",
                                                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                                        color = MaterialTheme.colorScheme.primary
                                                    )

                                                    if (job.timeline.isNotEmpty()) {
                                                        SwiggyDashedDivider(Modifier.padding(vertical = 8.dp))
                                                        job.timeline.takeLast(4).forEach { entry ->
                                                            Text("• $entry", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                                        }
                                                    }

                                                    Spacer(Modifier.height(12.dp))
                                                    VayalxSecondaryButton(
                                                        text = "Live Route & GPS Map (OSM)",
                                                        icon = Icons.Outlined.Map,
                                                        onClick = { trackedDelivery = job },
                                                        modifier = Modifier
                                                            .fillMaxWidth()
                                                            .testTag("delivery_open_map_${job.id}")
                                                    )

                                                    if (job.isActiveForLiveTracking) {
                                                        Spacer(Modifier.height(8.dp))
                                                        if (!isTrackingThisJob) {
                                                            VayalxSecondaryButton(
                                                                text = "Start Live GPS Broadcast",
                                                                icon = Icons.Outlined.GpsFixed,
                                                                onClick = { startTrackingWithPermissionCheck(job) },
                                                                modifier = Modifier
                                                                    .fillMaxWidth()
                                                                    .testTag("delivery_start_gps_${job.id}")
                                                            )
                                                        } else {
                                                            VayalxSecondaryButton(
                                                                text = "Stop Live GPS Broadcast",
                                                                icon = Icons.Outlined.LocationOff,
                                                                onClick = {
                                                                    LiveDeliveryTrackingService.stopTracking(context, job.id, status)
                                                                },
                                                                modifier = Modifier
                                                                    .fillMaxWidth()
                                                                    .testTag("delivery_stop_gps_${job.id}")
                                                            )
                                                        }
                                                    }

                                                    if (!status.terminal && nextStep != null) {
                                                        val isBusy = job.id in busyAssignmentIds
                                                        Spacer(Modifier.height(10.dp))
                                                        VayalxPrimaryButton(
                                                            text = "Mark: ${nextStep.labelEn}",
                                                            loading = isBusy,
                                                            enabled = !isBusy,
                                                            onClick = {
                                                                if (nextStep.terminal) {
                                                                    LiveDeliveryTrackingService.stopTracking(context, job.id, nextStep)
                                                                }
                                                                viewModel.advanceStatus(job, nextStep)
                                                            },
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
                            val pendingPayout = settlements.filter {
                                it.parsedStatus != com.example.domain.model.SettlementStatus.SETTLED &&
                                    it.parsedStatus != com.example.domain.model.SettlementStatus.REVERSED &&
                                    it.parsedStatus != com.example.domain.model.SettlementStatus.FAILED
                            }.sumOf { it.amount }
                            val completedPayout = settlements.filter {
                                it.parsedStatus == com.example.domain.model.SettlementStatus.SETTLED
                            }.sumOf { it.amount }

                            LazyColumn(
                                contentPadding = PaddingValues(16.dp),
                                verticalArrangement = Arrangement.spacedBy(16.dp)
                            ) {
                                item {
                                    SwiggyInvertedHeroCard(
                                        eyebrow = "DELIVERY EXECUTIVE EARNINGS",
                                        headline = formatInr(totalEarned),
                                        subtitle = "${completed.size} completed deliveries · 100% delivery fee (zero platform fee deduction)",
                                        metrics = listOf(
                                            SwiggyHeroMetric("Settled", formatInr(completedPayout)),
                                            SwiggyHeroMetric("In Review", formatInr(pendingPayout)),
                                            SwiggyHeroMetric("Trips", "${list.size}")
                                        )
                                    )
                                }
                                item {
                                    VayalxCard {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                                Text("Payout Bank Account", style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold))
                                                Text(
                                                    text = if (account.hasBankDetails) {
                                                        "${account.bankName} · ${account.maskedBankAccount} · ${account.bankIfscCode}"
                                                    } else {
                                                        "Compulsory bank account details required to receive Admin-approved delivery settlements."
                                                    },
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                                )
                                            }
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
                                        Spacer(Modifier.height(10.dp))
                                        VayalxSecondaryButton(
                                            text = if (account.hasBankDetails) "Manage Payout Bank Account" else "Add Compulsory Bank Details",
                                            onClick = { selectedTab = DeliveryTab.PROFILE.ordinal },
                                            modifier = Modifier.fillMaxWidth()
                                        )
                                    }
                                }
                                item {
                                    VayalxCard {
                                        Text("Controlled Settlement Ledger", style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold))
                                        Spacer(Modifier.height(8.dp))
                                        VayalxKeyValueRow("Settled Transfers", formatInr(completedPayout))
                                        VayalxKeyValueRow("Awaiting Approval / Transfer", formatInr(pendingPayout))
                                        if (settlements.isNotEmpty()) {
                                            SwiggyDashedDivider(Modifier.padding(vertical = 8.dp))
                                            settlements.forEach { s ->
                                                VayalxKeyValueRow("Order #${s.orderId.take(8)} (${s.parsedStatus.labelEn})", formatInr(s.amount))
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
                                    PayoutBankAccountCard(
                                        title = "Delivery Partner Payout Bank Account",
                                        subtitle = "Delivery fee allocations are disbursed here after Admin approval",
                                        account = account,
                                        submitButtonTestTag = "delivery_submit_bank_button",
                                        onSubmitBankDetails = onSubmitBankDetails
                                    )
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
                                        onConfirmDeleteMyData = {
                                            LiveDeliveryTrackingService.stopTracking(context)
                                            onDeleteMyData()
                                        },
                                        onLogOut = {
                                            LiveDeliveryTrackingService.stopTracking(context)
                                            onSignOut()
                                        },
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
                    if (trackingServiceState.activeAssignmentId == job.id) {
                        LiveDeliveryTrackingService.stopTracking(context, job.id, targetStatus)
                    }
                    viewModel.advanceStatus(job, targetStatus, reason.ifBlank { targetStatus.labelEn })
                    failDialogTarget = null
                }) { Text("Confirm") }
            },
            dismissButton = {
                TextButton(onClick = { failDialogTarget = null }) { Text("Back") }
            }
        )
    }

    trackedDelivery?.let { selected ->
        val latest = ((myDeliveriesState as? UiState.Success)?.data?.firstOrNull { it.id == selected.id }) ?: selected
        LiveDeliveryTrackingDialog(
            assignment = latest,
            isDeliveryPartnerControls = true,
            onDismiss = { trackedDelivery = null }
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
