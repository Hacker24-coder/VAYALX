package com.example.ui.tracking

import android.Manifest
import android.content.Intent
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.GpsFixed
import androidx.compose.material.icons.outlined.LocationOff
import androidx.compose.material.icons.outlined.MyLocation
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.firebase.LiveLocationSyncSnapshot
import com.example.data.firebase.LiveTrackingRepository
import com.example.data.location.DeviceLocationProvider
import com.example.data.location.GpsFixResult
import com.example.data.location.LiveDeliveryTrackingService
import com.example.data.location.LiveTrackingServiceController
import com.example.data.location.TrackingServiceStatus
import com.example.data.remote.OsrmRouteResult
import com.example.data.remote.OsrmRoutingService
import com.example.data.remote.TrackingFormatters
import com.example.domain.model.DeliveryAssignment
import com.example.domain.model.GeoPointCoord
import com.example.domain.model.TamilNaduDistricts
import com.example.ui.components.BadgeTone
import com.example.ui.components.SwiggyDashedDivider
import com.example.ui.components.VayalxCard
import com.example.ui.components.VayalxKeyValueRow
import com.example.ui.components.VayalxPrimaryButton
import com.example.ui.components.VayalxSecondaryButton
import com.example.ui.components.VayalxStatusBadge
import com.example.ui.theme.LocalVayalxColors
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Full-screen live delivery tracking dialog shared by Farmer, Customer, Delivery Partner, and Admin.
 * Displays confirmed pickup & drop locations, OSRM road route, real synchronized delivery partner GPS,
 * ETA, delivery status, last update timestamp, stale/GPS/network warnings, and OpenStreetMap attribution.
 */
@Composable
fun LiveDeliveryTrackingDialog(
    assignment: DeliveryAssignment,
    isDeliveryPartnerControls: Boolean = false,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val trackingRepo = remember(context) { LiveTrackingRepository(context.applicationContext) }
    val osrmService = remember { OsrmRoutingService() }

    val syncSnapshot by remember(assignment.id) {
        trackingRepo.observeLiveLocation(assignment.id)
    }.collectAsStateWithLifecycle(
        initialValue = LiveLocationSyncSnapshot(
            rtdbEnabled = trackingRepo.isRealtimeDatabaseConfigured,
            syncChannelLabel = trackingRepo.syncChannelLabel
        )
    )
    val serviceState by LiveTrackingServiceController.state.collectAsStateWithLifecycle()

    var routeResult by remember { mutableStateOf<OsrmRouteResult?>(null) }
    var routeError by remember { mutableStateOf<String?>(null) }
    var routeLoading by remember { mutableStateOf(false) }
    var nowMs by remember { mutableLongStateOf(System.currentTimeMillis()) }
    var permissionDeniedBanner by remember { mutableStateOf(false) }

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { result ->
        val granted = result[Manifest.permission.ACCESS_FINE_LOCATION] == true ||
            result[Manifest.permission.ACCESS_COARSE_LOCATION] == true
        permissionDeniedBanner = !granted
        if (granted && assignment.isActiveForLiveTracking) {
            LiveDeliveryTrackingService.startForActiveAssignment(context, assignment)
        }
    }

    // Keep "Last Updated" relative clock & staleness indicator ticking every 5 seconds
    LaunchedEffect(Unit) {
        while (true) {
            delay(5_000L)
            nowMs = System.currentTimeMillis()
        }
    }

    val pickupCoord = assignment.confirmedPickupCoord
    val dropCoord = assignment.confirmedDropCoord
    val liveLoc = syncSnapshot.location
    val partnerCoord = liveLoc?.coord

    val fetchRoute: () -> Unit = {
        if (pickupCoord != null && dropCoord != null) {
            scope.launch {
                routeLoading = true
                routeError = null
                osrmService.fetchDrivingRoute(pickupCoord, dropCoord)
                    .onSuccess { route ->
                        routeResult = route
                        routeError = null
                    }
                    .onFailure { err ->
                        routeError = err.message ?: "Unable to calculate OSRM road route."
                    }
                routeLoading = false
            }
        }
    }

    LaunchedEffect(pickupCoord, dropCoord) {
        fetchRoute()
    }

    val districtCenter = remember(assignment.pickupDistrict) {
        val d = TamilNaduDistricts.findOrDefault(assignment.pickupDistrict.ifBlank { "Thanjavur" })
        GeoPointCoord(d.latitude, d.longitude)
    }

    val isStale = liveLoc != null && liveLoc.active && TrackingFormatters.isCoordinateStale(liveLoc.updatedAtMs, nowMs)
    val isTrackingThisJob = serviceState.activeAssignmentId == assignment.id &&
        (serviceState.status == TrackingServiceStatus.TRACKING_LIVE || serviceState.status == TrackingServiceStatus.ACQUIRING_GPS)
    val displayEtaMinutes = liveLoc?.etaMinutes ?: routeResult?.etaMinutes
    val displayDistanceMeters = liveLoc?.remainingDistanceMeters ?: routeResult?.distanceMeters

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxSize()
                .testTag("live_tracking_dialog"),
            color = MaterialTheme.colorScheme.background
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                // Header Bar
                Surface(
                    color = MaterialTheme.colorScheme.surface,
                    tonalElevation = 1.dp
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Live Delivery Map · #${assignment.id.take(8)}",
                                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold)
                            )
                            Text(
                                text = syncSnapshot.syncChannelLabel,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        if (pickupCoord != null && dropCoord != null) {
                            IconButton(
                                onClick = fetchRoute,
                                enabled = !routeLoading,
                                modifier = Modifier.testTag("tracking_refresh_route_button")
                            ) {
                                Icon(Icons.Outlined.Refresh, contentDescription = "Recalculate OSRM route")
                            }
                        }
                        IconButton(
                            onClick = onDismiss,
                            modifier = Modifier.testTag("tracking_close_button")
                        ) {
                            Icon(Icons.Outlined.Close, contentDescription = "Close live tracking map")
                        }
                    }
                }

                // MapLibre OpenStreetMap View
                VayalxMapLibreCanvas(
                    pickupCoord = pickupCoord,
                    dropCoord = dropCoord,
                    partnerCoord = partnerCoord,
                    routePolyline = routeResult?.polylinePoints.orEmpty(),
                    initialCameraCenter = partnerCoord ?: pickupCoord ?: dropCoord ?: districtCenter,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(310.dp)
                )

                // Telemetry, Route ETA, Status & Error States
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .verticalScroll(rememberScrollState())
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    // Status & ETA Summary Card
                    VayalxCard {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Delivery Status & ETA",
                                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold)
                            )
                            VayalxStatusBadge(
                                text = assignment.parsedStatus.labelEn,
                                tone = when {
                                    assignment.parsedStatus.terminal && assignment.parsedStatus.name == "DELIVERED" -> BadgeTone.VERIFIED
                                    assignment.parsedStatus.terminal -> BadgeTone.ERROR
                                    else -> BadgeTone.INFO
                                }
                            )
                        }
                        Spacer(Modifier.height(10.dp))
                        SwiggyDashedDivider(Modifier.padding(vertical = 4.dp))
                        VayalxKeyValueRow(
                            label = "Estimated Arrival (OSRM)",
                            value = TrackingFormatters.formatEta(displayEtaMinutes),
                            emphasized = true
                        )
                        VayalxKeyValueRow(
                            label = "Road Distance",
                            value = TrackingFormatters.formatDistance(displayDistanceMeters)
                        )
                        VayalxKeyValueRow(
                            label = "Last GPS Update",
                            value = if (liveLoc != null && liveLoc.updatedAtMs > 0L) {
                                TrackingFormatters.formatLastUpdated(liveLoc.updatedAtMs, nowMs)
                            } else {
                                "Awaiting real GPS signal"
                            },
                            monoValue = false
                        )
                        if (liveLoc != null && liveLoc.coord != null) {
                            VayalxKeyValueRow(
                                label = "Partner GPS Fix",
                                value = "${TrackingFormatters.formatCoordinates(liveLoc.coord!!)} (±${liveLoc.accuracyMeters.toInt()}m)"
                            )
                        }
                    }

                    // Stale / GPS / Permission / Network Error Warnings
                    if (permissionDeniedBanner || serviceState.status == TrackingServiceStatus.PERMISSION_DENIED) {
                        TrackingWarningBanner(
                            title = "Location Permission Required",
                            body = "Grant Android location access so real device GPS coordinates can synchronize with the Farmer and Customer."
                        )
                    }
                    if (isDeliveryPartnerControls && !DeviceLocationProvider.isLocationEnabled(context)) {
                        TrackingWarningBanner(
                            title = "Device GPS Is Disabled",
                            body = "Turn on Android Location Services to stream actual GPS coordinates.",
                            actionLabel = "Open Location Settings",
                            onAction = {
                                runCatching { context.startActivity(Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS)) }
                            }
                        )
                    }
                    if (!DeviceLocationProvider.isNetworkOnline(context)) {
                        TrackingWarningBanner(
                            title = "Network Connection Interrupted",
                            body = "Live coordinate sync and OSRM road routing will resume automatically once internet connectivity returns."
                        )
                    }
                    if (isStale) {
                        TrackingWarningBanner(
                            title = "Stale GPS Coordinates",
                            body = "Last partner GPS update is more than 90 seconds old. The partner device may have weak GPS signal or lost network."
                        )
                    }
                    if (!routeError.isNullOrBlank()) {
                        TrackingWarningBanner(
                            title = "OSRM Route Unavailable",
                            body = routeError!!
                        )
                    }
                    if (!syncSnapshot.errorMessage.isNullOrBlank()) {
                        TrackingWarningBanner(
                            title = "Live Sync Notice",
                            body = syncSnapshot.errorMessage!!
                        )
                    }

                    // Delivery Partner Foreground GPS Controls (ONLY for active assignments)
                    if (isDeliveryPartnerControls) {
                        VayalxCard {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "Partner Live GPS Broadcast",
                                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold)
                                )
                                VayalxStatusBadge(
                                    text = when {
                                        !assignment.isActiveForLiveTracking -> "INACTIVE"
                                        isTrackingThisJob && serviceState.status == TrackingServiceStatus.TRACKING_LIVE -> "LIVE GPS"
                                        isTrackingThisJob -> "ACQUIRING"
                                        else -> "PAUSED"
                                    },
                                    tone = when {
                                        isTrackingThisJob && serviceState.status == TrackingServiceStatus.TRACKING_LIVE -> BadgeTone.VERIFIED
                                        !assignment.isActiveForLiveTracking -> BadgeTone.NEUTRAL
                                        else -> BadgeTone.PENDING
                                    }
                                )
                            }
                            Spacer(Modifier.height(6.dp))
                            Text(
                                text = if (assignment.isActiveForLiveTracking) {
                                    serviceState.statusMessage
                                } else {
                                    "Tracking runs only during an active delivery and stops automatically when completed or cancelled."
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            if (assignment.isActiveForLiveTracking) {
                                Spacer(Modifier.height(10.dp))
                                if (!isTrackingThisJob) {
                                    VayalxPrimaryButton(
                                        text = "Start Live GPS Tracking",
                                        icon = Icons.Outlined.GpsFixed,
                                        onClick = {
                                            if (DeviceLocationProvider.hasAnyLocationPermission(context)) {
                                                LiveDeliveryTrackingService.startForActiveAssignment(context, assignment)
                                            } else {
                                                permissionLauncher.launch(
                                                    arrayOf(
                                                        Manifest.permission.ACCESS_FINE_LOCATION,
                                                        Manifest.permission.ACCESS_COARSE_LOCATION
                                                    )
                                                )
                                            }
                                        },
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .testTag("start_live_gps_tracking_button")
                                    )
                                } else {
                                    VayalxSecondaryButton(
                                        text = "Pause GPS Broadcast",
                                        icon = Icons.Outlined.LocationOff,
                                        onClick = {
                                            LiveDeliveryTrackingService.stopTracking(
                                                context = context,
                                                assignmentId = assignment.id,
                                                finalStatus = assignment.parsedStatus
                                            )
                                        },
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .testTag("stop_live_gps_tracking_button")
                                    )
                                }
                            }
                        }
                    }

                    // Confirmed Pickup & Drop Coordinates Card
                    VayalxCard {
                        Text(
                            text = "Confirmed Route Waypoints",
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold)
                        )
                        Spacer(Modifier.height(8.dp))
                        VayalxKeyValueRow(
                            label = "Farmer Pickup (${assignment.farmerName})",
                            value = pickupCoord?.let { TrackingFormatters.formatCoordinates(it) }
                                ?: "Not confirmed by farmer yet",
                            monoValue = pickupCoord != null
                        )
                        VayalxKeyValueRow(
                            label = "Customer Drop (${assignment.customerName})",
                            value = dropCoord?.let { TrackingFormatters.formatCoordinates(it) }
                                ?: "Not confirmed by customer yet",
                            monoValue = dropCoord != null
                        )
                        if (pickupCoord == null || dropCoord == null) {
                            Spacer(Modifier.height(6.dp))
                            Text(
                                text = "Road route calculation requires both the farmer's confirmed pickup pin and the customer's confirmed delivery pin. No simulated coordinates are ever substituted.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        }
    }
}

/**
 * Interactive MapLibre + Real Device GPS pin confirmation dialog for Farmers (pickup location)
 * and Customers (delivery location). Never fabricates coordinates.
 */
@Composable
fun ConfirmLocationPinDialog(
    title: String,
    subtitle: String,
    districtHint: String,
    initialCoord: GeoPointCoord?,
    onDismiss: () -> Unit,
    onConfirm: (GeoPointCoord) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    val districtCenter = remember(districtHint) {
        val loc = TamilNaduDistricts.findOrDefault(districtHint.ifBlank { "Thanjavur" })
        GeoPointCoord(loc.latitude, loc.longitude)
    }

    var selectedCoord by remember(initialCoord) { mutableStateOf(initialCoord) }
    var locating by remember { mutableStateOf(false) }
    var statusBanner by remember { mutableStateOf<String?>(null) }
    var showGpsSettingsButton by remember { mutableStateOf(false) }

    val captureRealGps: () -> Unit = {
        scope.launch {
            locating = true
            statusBanner = null
            showGpsSettingsButton = false
            when (val res = DeviceLocationProvider.fetchCurrentRealLocation(context)) {
                is GpsFixResult.Success -> {
                    selectedCoord = res.fix.coord
                    statusBanner = "Real GPS fix acquired (±${res.fix.accuracyMeters.toInt()}m via ${res.fix.provider})."
                }

                GpsFixResult.PermissionDenied -> {
                    statusBanner = "Location permission denied. Grant GPS permission or tap the exact location on the map."
                }

                GpsFixResult.GpsDisabled -> {
                    statusBanner = "Device GPS is turned off. Enable Location Services or tap your exact location on the map."
                    showGpsSettingsButton = true
                }

                is GpsFixResult.Unavailable -> {
                    statusBanner = res.reason
                }
            }
            locating = false
        }
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { grants ->
        val granted = grants[Manifest.permission.ACCESS_FINE_LOCATION] == true ||
            grants[Manifest.permission.ACCESS_COARSE_LOCATION] == true
        if (granted) {
            captureRealGps()
        } else {
            statusBanner = "Location permission denied. You can still tap your exact position on the OpenStreetMap canvas."
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxSize()
                .testTag("confirm_location_pin_dialog"),
            color = MaterialTheme.colorScheme.background
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                Surface(color = MaterialTheme.colorScheme.surface) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(title, style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold))
                            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        IconButton(onClick = onDismiss) {
                            Icon(Icons.Outlined.Close, contentDescription = "Close pin confirmation")
                        }
                    }
                }

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                ) {
                    VayalxMapLibreCanvas(
                        pickupCoord = null,
                        dropCoord = null,
                        partnerCoord = null,
                        routePolyline = emptyList(),
                        initialCameraCenter = selectedCoord ?: districtCenter,
                        initialZoom = if (selectedCoord != null) 15.0 else 11.5,
                        pickerPinCoord = selectedCoord,
                        onMapTap = { tapped ->
                            selectedCoord = tapped
                            statusBanner = "Pin placed on map at ${TrackingFormatters.formatCoordinates(tapped)}."
                            showGpsSettingsButton = false
                        },
                        showLegend = false,
                        modifier = Modifier.fillMaxSize()
                    )
                }

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    if (!statusBanner.isNullOrBlank()) {
                        Text(
                            text = statusBanner!!,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

                    VayalxKeyValueRow(
                        label = "Confirmed Coordinates",
                        value = selectedCoord?.let { TrackingFormatters.formatCoordinates(it) }
                            ?: "Tap map or use device GPS",
                        emphasized = selectedCoord != null
                    )

                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        VayalxSecondaryButton(
                            text = if (locating) "Acquiring GPS…" else "Use My Device GPS",
                            icon = Icons.Outlined.MyLocation,
                            enabled = !locating,
                            onClick = {
                                if (DeviceLocationProvider.hasAnyLocationPermission(context)) {
                                    captureRealGps()
                                } else {
                                    permissionLauncher.launch(
                                        arrayOf(
                                            Manifest.permission.ACCESS_FINE_LOCATION,
                                            Manifest.permission.ACCESS_COARSE_LOCATION
                                        )
                                    )
                                }
                            },
                            modifier = Modifier
                                .weight(1f)
                                .testTag("pin_picker_use_gps_button")
                        )
                        if (showGpsSettingsButton) {
                            VayalxSecondaryButton(
                                text = "GPS Settings",
                                onClick = {
                                    runCatching { context.startActivity(Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS)) }
                                },
                                modifier = Modifier.weight(0.7f)
                            )
                        }
                    }

                    VayalxPrimaryButton(
                        text = "Confirm Exact Location",
                        enabled = selectedCoord?.isValid() == true && !locating,
                        onClick = {
                            val coord = selectedCoord
                            if (coord != null && coord.isValid()) {
                                onConfirm(coord)
                            }
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("pin_picker_confirm_button")
                    )
                }
            }
        }
    }
}

@Composable
private fun TrackingWarningBanner(
    title: String,
    body: String,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null
) {
    val semantic = LocalVayalxColors.current
    VayalxCard(containerColor = semantic.pendingBg) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.Top
        ) {
            Icon(
                imageVector = Icons.Outlined.WarningAmber,
                contentDescription = title,
                tint = semantic.pendingFg,
                modifier = Modifier.size(20.dp)
            )
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                    color = semantic.pendingFg
                )
                Text(
                    text = body,
                    style = MaterialTheme.typography.bodySmall,
                    color = semantic.pendingFg
                )
                if (!actionLabel.isNullOrBlank() && onAction != null) {
                    Spacer(Modifier.height(4.dp))
                    VayalxSecondaryButton(
                        text = actionLabel,
                        onClick = onAction,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        }
    }
}
