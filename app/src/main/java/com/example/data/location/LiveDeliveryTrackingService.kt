package com.example.data.location

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.R
import com.example.data.firebase.LiveTrackingRepository
import com.example.data.remote.OsrmRoutingService
import com.example.data.remote.TrackingFormatters
import com.example.domain.model.DeliveryAssignment
import com.example.domain.model.DeliveryStatus
import com.example.domain.model.GeoPointCoord
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.launch

enum class TrackingServiceStatus {
    IDLE,
    ACQUIRING_GPS,
    TRACKING_LIVE,
    GPS_DISABLED,
    PERMISSION_DENIED,
    NETWORK_ERROR
}

data class TrackingServiceState(
    val status: TrackingServiceStatus = TrackingServiceStatus.IDLE,
    val activeAssignmentId: String? = null,
    val lastFix: RealGpsFix? = null,
    val lastSyncedAtMs: Long = 0L,
    val lastEtaMinutes: Int? = null,
    val lastRemainingDistanceMeters: Double? = null,
    val statusMessage: String = "Tracking inactive — starts only for an active delivery assignment."
)

object LiveTrackingServiceController {
    private val _state = MutableStateFlow(TrackingServiceState())
    val state: StateFlow<TrackingServiceState> = _state.asStateFlow()

    internal fun updateState(transform: (TrackingServiceState) -> TrackingServiceState) {
        _state.value = transform(_state.value)
    }

    internal fun reset(message: String = "Live GPS tracking stopped.") {
        _state.value = TrackingServiceState(
            status = TrackingServiceStatus.IDLE,
            activeAssignmentId = null,
            statusMessage = message
        )
    }
}

/**
 * Foreground Android Location Service (`foregroundServiceType="location"`) that streams
 * real device GPS fixes ONLY while the signed-in delivery partner has an active non-terminal
 * assignment, and automatically stops when the delivery is completed, failed, or cancelled.
 */
class LiveDeliveryTrackingService : Service() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var gpsJob: Job? = null
    private var assignmentWatchJob: Job? = null

    private lateinit var liveTrackingRepository: LiveTrackingRepository
    private lateinit var firestore: FirebaseFirestore
    private val osrmRoutingService = OsrmRoutingService()

    private var currentAssignment: DeliveryAssignment? = null
    private var lastRouteQueryAtMs: Long = 0L
    private var lastRouteOrigin: GeoPointCoord? = null
    private var cachedEtaMinutes: Int? = null
    private var cachedRemainingMeters: Double? = null

    override fun onCreate() {
        super.onCreate()
        ensureChannel()
        firestore = FirebaseFirestore.getInstance(getString(R.string.firestore_database_id))
        liveTrackingRepository = LiveTrackingRepository(firestore)
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP_TRACKING -> {
                val assignmentId = intent.getStringExtra(EXTRA_ASSIGNMENT_ID)
                    ?: currentAssignment?.id
                val finalStatus = DeliveryStatus.fromString(intent.getStringExtra(EXTRA_FINAL_STATUS))
                stopTrackingAndShutdown(assignmentId, finalStatus)
                return START_NOT_STICKY
            }

            ACTION_START_TRACKING -> {
                val assignmentId = intent.getStringExtra(EXTRA_ASSIGNMENT_ID).orEmpty()
                val orderId = intent.getStringExtra(EXTRA_ORDER_ID).orEmpty()
                val farmerId = intent.getStringExtra(EXTRA_FARMER_ID).orEmpty()
                val customerId = intent.getStringExtra(EXTRA_CUSTOMER_ID).orEmpty()
                val partnerId = intent.getStringExtra(EXTRA_PARTNER_ID).orEmpty()
                val partnerName = intent.getStringExtra(EXTRA_PARTNER_NAME).orEmpty()
                val statusName = intent.getStringExtra(EXTRA_STATUS).orEmpty()
                val pickupLat = intent.getDoubleExtra(EXTRA_PICKUP_LAT, Double.NaN).takeIf { it.isFinite() }
                val pickupLng = intent.getDoubleExtra(EXTRA_PICKUP_LNG, Double.NaN).takeIf { it.isFinite() }
                val dropLat = intent.getDoubleExtra(EXTRA_DROP_LAT, Double.NaN).takeIf { it.isFinite() }
                val dropLng = intent.getDoubleExtra(EXTRA_DROP_LNG, Double.NaN).takeIf { it.isFinite() }

                val currentUid = Firebase.auth.currentUser?.uid
                val status = DeliveryStatus.fromString(statusName)

                if (assignmentId.isBlank() || currentUid.isNullOrBlank() || partnerId != currentUid || status.terminal || status == DeliveryStatus.WAITING_FOR_ASSIGNMENT) {
                    LiveTrackingServiceController.reset("Live tracking requires an active delivery assigned to you.")
                    stopSelf()
                    return START_NOT_STICKY
                }

                if (!DeviceLocationProvider.hasAnyLocationPermission(this)) {
                    LiveTrackingServiceController.updateState {
                        it.copy(
                            status = TrackingServiceStatus.PERMISSION_DENIED,
                            activeAssignmentId = assignmentId,
                            statusMessage = "Location permission denied. Grant GPS permission to broadcast live delivery location."
                        )
                    }
                    stopSelf()
                    return START_NOT_STICKY
                }

                val assignment = DeliveryAssignment(
                    id = assignmentId,
                    orderId = orderId,
                    farmerId = farmerId,
                    customerId = customerId,
                    assignedPartnerId = partnerId,
                    assignedPartnerName = partnerName,
                    status = status.name,
                    pickupLatitude = pickupLat,
                    pickupLongitude = pickupLng,
                    dropLatitude = dropLat,
                    dropLongitude = dropLng
                )
                currentAssignment = assignment

                val notification = buildNotification(
                    assignmentId = assignmentId,
                    contentText = "Acquiring real GPS signal for Job #${assignmentId.take(8)}…"
                )
                try {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                        ServiceCompat.startForeground(
                            this,
                            NOTIFICATION_ID,
                            notification,
                            ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION
                        )
                    } else {
                        startForeground(NOTIFICATION_ID, notification)
                    }
                } catch (e: SecurityException) {
                    LiveTrackingServiceController.updateState {
                        it.copy(
                            status = TrackingServiceStatus.PERMISSION_DENIED,
                            activeAssignmentId = assignmentId,
                            statusMessage = "Unable to start foreground location service: ${e.message}"
                        )
                    }
                    stopSelf()
                    return START_NOT_STICKY
                }

                startMonitoringAssignment(assignmentId)
                startStreamingRealGps(assignment)
                return START_STICKY
            }

            else -> {
                stopSelf()
                return START_NOT_STICKY
            }
        }
    }

    private fun startMonitoringAssignment(assignmentId: String) {
        assignmentWatchJob?.cancel()
        assignmentWatchJob = serviceScope.launch {
            firestore.collection("deliveryAssignments")
                .document(assignmentId)
                .snapshots()
                .catch { e ->
                    if (e is CancellationException) throw e
                }
                .collect { snap ->
                    val latest = snap.toObject(DeliveryAssignment::class.java) ?: return@collect
                    currentAssignment = latest
                    if (!latest.isActiveForLiveTracking) {
                        stopTrackingAndShutdown(latest.id, latest.parsedStatus)
                    }
                }
        }
    }

    private fun startStreamingRealGps(initialAssignment: DeliveryAssignment) {
        gpsJob?.cancel()
        LiveTrackingServiceController.updateState {
            it.copy(
                status = TrackingServiceStatus.ACQUIRING_GPS,
                activeAssignmentId = initialAssignment.id,
                statusMessage = "Waiting for real hardware GPS fix…"
            )
        }

        gpsJob = serviceScope.launch {
            DeviceLocationProvider.observeRealGpsFixes(
                context = applicationContext,
                minIntervalMs = 5_000L,
                minDistanceMeters = 8f
            ).collect { event ->
                val activeJob = currentAssignment ?: initialAssignment
                if (!activeJob.isActiveForLiveTracking) {
                    stopTrackingAndShutdown(activeJob.id, activeJob.parsedStatus)
                    return@collect
                }
                when (event) {
                    GpsStreamEvent.PermissionDenied -> {
                        LiveTrackingServiceController.updateState {
                            it.copy(
                                status = TrackingServiceStatus.PERMISSION_DENIED,
                                statusMessage = "Location permission revoked. Re-enable location access."
                            )
                        }
                        stopSelf()
                    }

                    GpsStreamEvent.GpsDisabled -> {
                        LiveTrackingServiceController.updateState {
                            it.copy(
                                status = TrackingServiceStatus.GPS_DISABLED,
                                statusMessage = "Device GPS is turned off. Enable Location Services to resume tracking."
                            )
                        }
                        updateNotification(activeJob.id, "GPS turned off — enable Location to sync delivery")
                    }

                    GpsStreamEvent.GpsEnabled -> {
                        LiveTrackingServiceController.updateState {
                            it.copy(
                                status = TrackingServiceStatus.ACQUIRING_GPS,
                                statusMessage = "GPS enabled — acquiring satellite fix…"
                            )
                        }
                    }

                    is GpsStreamEvent.Error -> {
                        LiveTrackingServiceController.updateState {
                            it.copy(
                                status = TrackingServiceStatus.GPS_DISABLED,
                                statusMessage = event.message
                            )
                        }
                    }

                    is GpsStreamEvent.Fix -> {
                        handleRealGpsFix(activeJob, event.fix)
                    }
                }
            }
        }
    }

    private suspend fun handleRealGpsFix(assignment: DeliveryAssignment, fix: RealGpsFix) {
        // Determine real target destination: pickup farm before pickup, customer drop after pickup
        val targetCoord: GeoPointCoord? = when (assignment.parsedStatus) {
            DeliveryStatus.ASSIGNED, DeliveryStatus.ACCEPTED -> assignment.confirmedPickupCoord
            else -> assignment.confirmedDropCoord ?: assignment.confirmedPickupCoord
        }

        val now = System.currentTimeMillis()
        val movedEnough = lastRouteOrigin?.let {
            TrackingFormatters.haversineDistanceMeters(it, fix.coord) >= 150.0
        } ?: true

        if (targetCoord != null && (now - lastRouteQueryAtMs >= 30_000L || movedEnough)) {
            lastRouteQueryAtMs = now
            lastRouteOrigin = fix.coord
            osrmRoutingService.fetchDrivingRoute(fix.coord, targetCoord)
                .onSuccess { route ->
                    cachedEtaMinutes = route.etaMinutes
                    cachedRemainingMeters = route.distanceMeters
                }
        }

        val publishRes = liveTrackingRepository.publishRealLocation(
            assignment = assignment,
            fix = fix,
            etaMinutes = cachedEtaMinutes,
            remainingDistanceMeters = cachedRemainingMeters
        )

        if (publishRes.isSuccess) {
            val syncedAt = System.currentTimeMillis()
            val etaLabel = cachedEtaMinutes?.let { " · ETA ${TrackingFormatters.formatEta(it)}" }.orEmpty()
            val msg = "Live GPS synced (±${fix.accuracyMeters.toInt()}m)$etaLabel"
            LiveTrackingServiceController.updateState {
                it.copy(
                    status = TrackingServiceStatus.TRACKING_LIVE,
                    activeAssignmentId = assignment.id,
                    lastFix = fix,
                    lastSyncedAtMs = syncedAt,
                    lastEtaMinutes = cachedEtaMinutes,
                    lastRemainingDistanceMeters = cachedRemainingMeters,
                    statusMessage = msg
                )
            }
            updateNotification(assignment.id, "Job #${assignment.id.take(8)} · $msg")
        } else {
            val offlineHint = if (!DeviceLocationProvider.isNetworkOnline(applicationContext)) {
                "Network offline — waiting to sync GPS coordinates."
            } else {
                "Sync interrupted: ${publishRes.exceptionOrNull()?.message ?: "Retrying on next GPS update"}"
            }
            LiveTrackingServiceController.updateState {
                it.copy(
                    status = TrackingServiceStatus.NETWORK_ERROR,
                    activeAssignmentId = assignment.id,
                    lastFix = fix,
                    statusMessage = offlineHint
                )
            }
            updateNotification(assignment.id, offlineHint)
        }
    }

    private fun stopTrackingAndShutdown(assignmentId: String?, finalStatus: DeliveryStatus) {
        gpsJob?.cancel()
        assignmentWatchJob?.cancel()
        currentAssignment = null

        serviceScope.launch {
            if (!assignmentId.isNullOrBlank()) {
                runCatching { liveTrackingRepository.markTrackingStopped(assignmentId, finalStatus) }
            }
            LiveTrackingServiceController.reset("Live GPS tracking stopped (${finalStatus.labelEn}).")
            ServiceCompat.stopForeground(this@LiveDeliveryTrackingService, ServiceCompat.STOP_FOREGROUND_REMOVE)
            stopSelf()
        }
    }

    override fun onDestroy() {
        gpsJob?.cancel()
        assignmentWatchJob?.cancel()
        serviceScope.cancel()
        super.onDestroy()
    }

    private fun ensureChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val manager = getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
            val channel = NotificationChannel(
                CHANNEL_ID,
                "VAYALX Live Delivery GPS",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Active delivery GPS location synchronization for Farmer & Customer tracking"
            }
            manager.createNotificationChannel(channel)
        }
    }

    private fun updateNotification(assignmentId: String, text: String) {
        val manager = getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
        runCatching {
            manager.notify(NOTIFICATION_ID, buildNotification(assignmentId, text))
        }
    }

    private fun buildNotification(assignmentId: String, contentText: String): Notification {
        val openAppIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val stopIntent = PendingIntent.getService(
            this,
            1,
            Intent(this, LiveDeliveryTrackingService::class.java).apply {
                action = ACTION_STOP_TRACKING
                putExtra(EXTRA_ASSIGNMENT_ID, assignmentId)
                putExtra(EXTRA_FINAL_STATUS, currentAssignment?.status ?: DeliveryStatus.ACCEPTED.name)
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle("VAYALX Live Delivery Tracking Active")
            .setContentText(contentText)
            .setOngoing(true)
            .setCategory(NotificationCompat.CATEGORY_NAVIGATION)
            .setContentIntent(openAppIntent)
            .addAction(0, "Stop Tracking", stopIntent)
            .build()
    }

    companion object {
        private const val CHANNEL_ID = "vayalx_live_delivery_gps"
        private const val NOTIFICATION_ID = 4109
        const val ACTION_START_TRACKING = "com.example.action.START_LIVE_TRACKING"
        const val ACTION_STOP_TRACKING = "com.example.action.STOP_LIVE_TRACKING"

        private const val EXTRA_ASSIGNMENT_ID = "extra_assignment_id"
        private const val EXTRA_ORDER_ID = "extra_order_id"
        private const val EXTRA_FARMER_ID = "extra_farmer_id"
        private const val EXTRA_CUSTOMER_ID = "extra_customer_id"
        private const val EXTRA_PARTNER_ID = "extra_partner_id"
        private const val EXTRA_PARTNER_NAME = "extra_partner_name"
        private const val EXTRA_STATUS = "extra_status"
        private const val EXTRA_FINAL_STATUS = "extra_final_status"
        private const val EXTRA_PICKUP_LAT = "extra_pickup_lat"
        private const val EXTRA_PICKUP_LNG = "extra_pickup_lng"
        private const val EXTRA_DROP_LAT = "extra_drop_lat"
        private const val EXTRA_DROP_LNG = "extra_drop_lng"

        fun startForActiveAssignment(context: Context, assignment: DeliveryAssignment): Boolean {
            if (!assignment.isActiveForLiveTracking) return false
            if (!DeviceLocationProvider.hasAnyLocationPermission(context)) {
                LiveTrackingServiceController.updateState {
                    it.copy(
                        status = TrackingServiceStatus.PERMISSION_DENIED,
                        activeAssignmentId = assignment.id,
                        statusMessage = "Location permission required before starting live GPS tracking."
                    )
                }
                return false
            }
            val intent = Intent(context, LiveDeliveryTrackingService::class.java).apply {
                action = ACTION_START_TRACKING
                putExtra(EXTRA_ASSIGNMENT_ID, assignment.id)
                putExtra(EXTRA_ORDER_ID, assignment.orderId)
                putExtra(EXTRA_FARMER_ID, assignment.farmerId)
                putExtra(EXTRA_CUSTOMER_ID, assignment.customerId)
                putExtra(EXTRA_PARTNER_ID, assignment.assignedPartnerId)
                putExtra(EXTRA_PARTNER_NAME, assignment.assignedPartnerName)
                putExtra(EXTRA_STATUS, assignment.parsedStatus.name)
                assignment.pickupLatitude?.let { putExtra(EXTRA_PICKUP_LAT, it) }
                assignment.pickupLongitude?.let { putExtra(EXTRA_PICKUP_LNG, it) }
                assignment.dropLatitude?.let { putExtra(EXTRA_DROP_LAT, it) }
                assignment.dropLongitude?.let { putExtra(EXTRA_DROP_LNG, it) }
            }
            ContextCompat.startForegroundService(context, intent)
            return true
        }

        fun stopTracking(
            context: Context,
            assignmentId: String? = null,
            finalStatus: DeliveryStatus = DeliveryStatus.DELIVERED
        ) {
            val intent = Intent(context, LiveDeliveryTrackingService::class.java).apply {
                action = ACTION_STOP_TRACKING
                if (!assignmentId.isNullOrBlank()) putExtra(EXTRA_ASSIGNMENT_ID, assignmentId)
                putExtra(EXTRA_FINAL_STATUS, finalStatus.name)
            }
            runCatching { context.startService(intent) }
        }
    }
}
