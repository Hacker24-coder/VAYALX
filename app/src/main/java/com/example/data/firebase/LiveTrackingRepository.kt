package com.example.data.firebase

import android.content.Context
import android.util.Log
import com.example.BuildConfig
import com.example.R
import com.example.data.location.RealGpsFix
import com.example.domain.model.DeliveryAssignment
import com.example.domain.model.DeliveryStatus
import com.example.domain.model.LiveDeliveryLocation
import com.google.firebase.Firebase
import com.google.firebase.FirebaseApp
import com.google.firebase.auth.auth
import com.google.firebase.database.DataSnapshot
import com.google.firebase.database.DatabaseError
import com.google.firebase.database.FirebaseDatabase
import com.google.firebase.database.ValueEventListener
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.SetOptions
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await

data class LiveLocationSyncSnapshot(
    val location: LiveDeliveryLocation? = null,
    val rtdbEnabled: Boolean = false,
    val syncChannelLabel: String = "Firebase Sync",
    val errorMessage: String? = null
)

/**
 * Synchronizes real delivery partner GPS coordinates across Firebase Realtime Database
 * (`live_tracking/{assignmentId}`) and the existing named Firestore database
 * (`liveTracking/{assignmentId}`), preserving existing Firebase Auth & Firestore architecture.
 */
class LiveTrackingRepository(
    private val firestore: FirebaseFirestore,
    private val rtdbUrl: String? = resolveConfiguredRtdbUrl()
) {
    constructor(context: Context) : this(
        firestore = FirebaseFirestore.getInstance(
            context.applicationContext.getString(R.string.firestore_database_id)
        ),
        rtdbUrl = resolveConfiguredRtdbUrl()
    )

    private val auth = Firebase.auth

    private val realtimeDatabase: FirebaseDatabase? by lazy {
        val url = rtdbUrl?.trim().orEmpty()
        if (url.isBlank()) {
            null
        } else {
            runCatching { FirebaseDatabase.getInstance(url) }
                .onFailure { Log.w(TAG, "Unable to initialize Firebase Realtime Database for URL: $url", it) }
                .getOrNull()
        }
    }

    val isRealtimeDatabaseConfigured: Boolean
        get() = realtimeDatabase != null

    val syncChannelLabel: String
        get() = if (isRealtimeDatabaseConfigured) {
            "Firebase Realtime Database + Firestore"
        } else {
            "Firebase Live Sync (Enable RTDB URL for Realtime Database)"
        }

    suspend fun publishRealLocation(
        assignment: DeliveryAssignment,
        fix: RealGpsFix,
        etaMinutes: Int? = null,
        remainingDistanceMeters: Double? = null
    ): Result<Unit> {
        val uid = auth.currentUser?.uid
            ?: return Result.failure(IllegalStateException("Authentication required to publish live GPS coordinates."))
        if (assignment.id.isBlank()) {
            return Result.failure(IllegalArgumentException("Invalid delivery assignment ID."))
        }
        if (assignment.assignedPartnerId != uid) {
            return Result.failure(SecurityException("Only the assigned delivery partner can publish live GPS coordinates."))
        }
        if (!assignment.isActiveForLiveTracking) {
            return Result.failure(IllegalStateException("Live tracking can only publish during an active delivery assignment."))
        }
        if (!fix.coord.isValid()) {
            return Result.failure(IllegalArgumentException("Invalid GPS coordinates rejected."))
        }

        val safePartnerName = assignment.assignedPartnerName.trim().let { if (it.length >= 2) it.take(80) else "Delivery Partner" }
        val nowMs = System.currentTimeMillis()
        val rtdbPayload = mutableMapOf<String, Any>(
            "assignmentId" to assignment.id,
            "orderId" to assignment.orderId,
            "farmerId" to assignment.farmerId,
            "customerId" to assignment.customerId,
            "partnerId" to uid,
            "partnerName" to safePartnerName,
            "latitude" to fix.latitude,
            "longitude" to fix.longitude,
            "accuracyMeters" to fix.accuracyMeters.toDouble().coerceAtLeast(0.0),
            "speedMps" to fix.speedMps.toDouble().coerceAtLeast(0.0),
            "bearingDegrees" to fix.bearingDegrees.toDouble().coerceIn(0.0, 360.0),
            "deliveryStatus" to assignment.parsedStatus.name,
            "active" to true,
            "updatedAtMs" to nowMs,
            "provider" to fix.provider.take(24).ifBlank { "gps" }
        )
        if (etaMinutes != null && etaMinutes >= 0) {
            rtdbPayload["etaMinutes"] = etaMinutes
        }
        if (remainingDistanceMeters != null && remainingDistanceMeters.isFinite() && remainingDistanceMeters >= 0.0) {
            rtdbPayload["remainingDistanceMeters"] = remainingDistanceMeters
        }

        val firestorePayload = rtdbPayload.toMutableMap().apply {
            put("updatedAt", FieldValue.serverTimestamp())
        }

        var rtdbError: Throwable? = null
        var firestoreError: Throwable? = null

        val rtdb = realtimeDatabase
        if (rtdb != null) {
            try {
                rtdb.reference
                    .child(RTDB_ROOT)
                    .child(assignment.id)
                    .setValue(rtdbPayload)
                    .await()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                rtdbError = e
                Log.w(TAG, "RTDB live location publish failed for ${assignment.id}: ${e.message}")
            }
        }

        try {
            firestore.collection(FIRESTORE_COLLECTION)
                .document(assignment.id)
                .set(firestorePayload, SetOptions.merge())
                .await()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            firestoreError = e
            Log.w(TAG, "Firestore live location publish failed for ${assignment.id}: ${e.message}")
        }

        return when {
            rtdbError == null && firestoreError == null -> Result.success(Unit)
            rtdb != null && rtdbError == null -> Result.success(Unit)
            firestoreError == null -> Result.success(Unit)
            else -> Result.failure(rtdbError ?: firestoreError ?: IllegalStateException("Location sync failed."))
        }
    }

    suspend fun markTrackingStopped(
        assignmentId: String,
        finalStatus: DeliveryStatus
    ): Result<Unit> {
        val uid = auth.currentUser?.uid ?: return Result.failure(IllegalStateException("Not signed in"))
        if (assignmentId.isBlank()) return Result.success(Unit)
        val nowMs = System.currentTimeMillis()

        val rtdb = realtimeDatabase
        if (rtdb != null) {
            runCatching {
                rtdb.reference
                    .child(RTDB_ROOT)
                    .child(assignmentId)
                    .updateChildren(
                        mapOf(
                            "active" to false,
                            "deliveryStatus" to finalStatus.name,
                            "updatedAtMs" to nowMs
                        )
                    )
                    .await()
            }
        }

        return try {
            val docRef = firestore.collection(FIRESTORE_COLLECTION).document(assignmentId)
            val snap = docRef.get().await()
            if (snap.exists() && snap.getString("partnerId") == uid) {
                docRef.update(
                    mapOf(
                        "active" to false,
                        "deliveryStatus" to finalStatus.name,
                        "updatedAtMs" to nowMs,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    fun observeLiveLocation(assignmentId: String): Flow<LiveLocationSyncSnapshot> {
        if (assignmentId.isBlank()) {
            return flowOf(
                LiveLocationSyncSnapshot(
                    location = null,
                    rtdbEnabled = isRealtimeDatabaseConfigured,
                    syncChannelLabel = syncChannelLabel
                )
            )
        }

        val firestoreFlow: Flow<Pair<LiveDeliveryLocation?, String?>> = firestore
            .collection(FIRESTORE_COLLECTION)
            .document(assignmentId)
            .snapshots()
            .map { snap ->
                val loc = if (snap.exists()) {
                    snap.toObject(LiveDeliveryLocation::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                } else null
                Pair<LiveDeliveryLocation?, String?>(loc, null)
            }
            .catch { err ->
                if (err is CancellationException) throw err
                emit(Pair<LiveDeliveryLocation?, String?>(null, err.message ?: "Unable to read live tracking document."))
            }

        val rtdb = realtimeDatabase
        if (rtdb == null) {
            return firestoreFlow.map { (loc, err) ->
                LiveLocationSyncSnapshot(
                    location = loc,
                    rtdbEnabled = false,
                    syncChannelLabel = syncChannelLabel,
                    errorMessage = err
                )
            }
        }

        val rtdbFlow: Flow<Pair<LiveDeliveryLocation?, String?>> = callbackFlow {
            val ref = rtdb.reference.child(RTDB_ROOT).child(assignmentId)
            val listener = object : ValueEventListener {
                override fun onDataChange(snapshot: DataSnapshot) {
                    val parsed = parseRtdbSnapshot(snapshot)
                    trySend(parsed to null)
                }

                override fun onCancelled(error: DatabaseError) {
                    trySend(null to error.message)
                }
            }
            ref.addValueEventListener(listener)
            awaitClose { ref.removeEventListener(listener) }
        }

        return combine(rtdbFlow, firestoreFlow) { (rtdbLoc, rtdbErr), (fsLoc, fsErr) ->
            val best = when {
                rtdbLoc != null && fsLoc != null ->
                    if (rtdbLoc.updatedAtMs >= fsLoc.updatedAtMs) rtdbLoc else fsLoc
                rtdbLoc != null -> rtdbLoc
                else -> fsLoc
            }
            val combinedErr = if (best == null) (rtdbErr ?: fsErr) else null
            LiveLocationSyncSnapshot(
                location = best,
                rtdbEnabled = true,
                syncChannelLabel = syncChannelLabel,
                errorMessage = combinedErr
            )
        }
    }

    private fun parseRtdbSnapshot(snapshot: DataSnapshot): LiveDeliveryLocation? {
        if (!snapshot.exists()) return null
        val lat = (snapshot.child("latitude").value as? Number)?.toDouble() ?: return null
        val lng = (snapshot.child("longitude").value as? Number)?.toDouble() ?: return null
        return LiveDeliveryLocation(
            id = snapshot.key.orEmpty(),
            assignmentId = snapshot.child("assignmentId").getValue(String::class.java).orEmpty(),
            orderId = snapshot.child("orderId").getValue(String::class.java).orEmpty(),
            farmerId = snapshot.child("farmerId").getValue(String::class.java).orEmpty(),
            customerId = snapshot.child("customerId").getValue(String::class.java).orEmpty(),
            partnerId = snapshot.child("partnerId").getValue(String::class.java).orEmpty(),
            partnerName = snapshot.child("partnerName").getValue(String::class.java).orEmpty(),
            latitude = lat,
            longitude = lng,
            accuracyMeters = (snapshot.child("accuracyMeters").value as? Number)?.toDouble() ?: 0.0,
            speedMps = (snapshot.child("speedMps").value as? Number)?.toDouble() ?: 0.0,
            bearingDegrees = (snapshot.child("bearingDegrees").value as? Number)?.toDouble() ?: 0.0,
            deliveryStatus = snapshot.child("deliveryStatus").getValue(String::class.java)
                ?: DeliveryStatus.ACCEPTED.name,
            active = snapshot.child("active").getValue(Boolean::class.java) ?: false,
            updatedAtMs = (snapshot.child("updatedAtMs").value as? Number)?.toLong() ?: 0L,
            etaMinutes = (snapshot.child("etaMinutes").value as? Number)?.toInt(),
            remainingDistanceMeters = (snapshot.child("remainingDistanceMeters").value as? Number)?.toDouble(),
            provider = snapshot.child("provider").getValue(String::class.java) ?: "gps"
        )
    }

    companion object {
        private const val TAG = "VayalxLiveTracking"
        const val RTDB_ROOT = "live_tracking"
        const val FIRESTORE_COLLECTION = "liveTracking"

        fun resolveConfiguredRtdbUrl(): String? {
            val envUrl = runCatching { BuildConfig.FIREBASE_RTDB_URL }.getOrNull()?.trim().orEmpty()
            if (envUrl.startsWith("https://")) return envUrl
            val appUrl = runCatching { FirebaseApp.getInstance().options.databaseUrl }.getOrNull()?.trim().orEmpty()
            if (appUrl.startsWith("https://")) return appUrl
            return null
        }
    }
}
