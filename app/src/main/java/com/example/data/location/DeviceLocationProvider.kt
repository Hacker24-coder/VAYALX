package com.example.data.location

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Bundle
import android.os.Looper
import androidx.core.content.ContextCompat
import androidx.core.location.LocationListenerCompat
import androidx.core.location.LocationManagerCompat
import androidx.core.location.LocationRequestCompat
import androidx.core.os.CancellationSignal
import com.example.domain.model.GeoPointCoord
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.coroutines.resume

data class RealGpsFix(
    val latitude: Double,
    val longitude: Double,
    val accuracyMeters: Float,
    val speedMps: Float,
    val bearingDegrees: Float,
    val timestampMs: Long,
    val provider: String
) {
    val coord: GeoPointCoord get() = GeoPointCoord(latitude, longitude)
}

sealed interface GpsFixResult {
    data class Success(val fix: RealGpsFix) : GpsFixResult
    data object PermissionDenied : GpsFixResult
    data object GpsDisabled : GpsFixResult
    data class Unavailable(val reason: String) : GpsFixResult
}

sealed interface GpsStreamEvent {
    data class Fix(val fix: RealGpsFix) : GpsStreamEvent
    data object PermissionDenied : GpsStreamEvent
    data object GpsDisabled : GpsStreamEvent
    data object GpsEnabled : GpsStreamEvent
    data class Error(val message: String) : GpsStreamEvent
}

/**
 * Pure Android LocationManager GPS provider (zero Google Maps / Play Services dependency).
 * Strictly emits ONLY real device hardware/network location fixes — NEVER simulated coordinates.
 */
object DeviceLocationProvider {

    fun hasFineLocationPermission(context: Context): Boolean =
        ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) ==
            PackageManager.PERMISSION_GRANTED

    fun hasAnyLocationPermission(context: Context): Boolean =
        hasFineLocationPermission(context) ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION) ==
            PackageManager.PERMISSION_GRANTED

    fun isLocationEnabled(context: Context): Boolean {
        val lm = context.getSystemService(Context.LOCATION_SERVICE) as? LocationManager ?: return false
        return runCatching { LocationManagerCompat.isLocationEnabled(lm) }.getOrDefault(false)
    }

    fun isNetworkOnline(context: Context): Boolean {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return false
        val active = cm.activeNetwork ?: return false
        val caps = cm.getNetworkCapabilities(active) ?: return false
        return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
    }

    private fun Location.toValidFix(): RealGpsFix? {
        val coord = GeoPointCoord(latitude, longitude)
        if (!coord.isValid()) return null
        return RealGpsFix(
            latitude = latitude,
            longitude = longitude,
            accuracyMeters = accuracy,
            speedMps = speed,
            bearingDegrees = bearing,
            timestampMs = if (time > 0L) time else System.currentTimeMillis(),
            provider = provider ?: "gps"
        )
    }

    /**
     * Captures a single real GPS/Network location fix for confirming a farmer pickup pin
     * or customer delivery pin. Never returns fabricated coordinates.
     */
    @SuppressLint("MissingPermission")
    suspend fun fetchCurrentRealLocation(
        context: Context,
        timeoutMs: Long = 15_000L
    ): GpsFixResult {
        if (!hasAnyLocationPermission(context)) {
            return GpsFixResult.PermissionDenied
        }
        val lm = context.getSystemService(Context.LOCATION_SERVICE) as? LocationManager
            ?: return GpsFixResult.Unavailable("Android LocationManager service is unavailable on this device.")
        if (!isLocationEnabled(context)) {
            return GpsFixResult.GpsDisabled
        }

        val preferredProvider = when {
            hasFineLocationPermission(context) && lm.isProviderEnabled(LocationManager.GPS_PROVIDER) ->
                LocationManager.GPS_PROVIDER
            lm.isProviderEnabled(LocationManager.NETWORK_PROVIDER) ->
                LocationManager.NETWORK_PROVIDER
            lm.isProviderEnabled(LocationManager.PASSIVE_PROVIDER) ->
                LocationManager.PASSIVE_PROVIDER
            else -> return GpsFixResult.GpsDisabled
        }

        val freshFix = withTimeoutOrNull(timeoutMs) {
            suspendCancellableCoroutine<RealGpsFix?> { cont ->
                val signal = CancellationSignal()
                cont.invokeOnCancellation { signal.cancel() }
                try {
                    LocationManagerCompat.getCurrentLocation(
                        lm,
                        preferredProvider,
                        signal,
                        ContextCompat.getMainExecutor(context)
                    ) { location ->
                        if (cont.isActive) {
                            cont.resume(location?.toValidFix())
                        }
                    }
                } catch (_: Exception) {
                    if (cont.isActive) cont.resume(null)
                }
            }
        }
        if (freshFix != null) {
            return GpsFixResult.Success(freshFix)
        }

        // Fall back to a recent (< 2 min) real last-known hardware fix if fresh lock timed out indoors
        val now = System.currentTimeMillis()
        val recentLastKnown = listOf(LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER)
            .mapNotNull { provider ->
                runCatching { lm.getLastKnownLocation(provider) }.getOrNull()
            }
            .filter { loc -> (now - loc.time) <= 120_000L }
            .minByOrNull { it.accuracy }
            ?.toValidFix()

        return if (recentLastKnown != null) {
            GpsFixResult.Success(recentLastKnown)
        } else {
            GpsFixResult.Unavailable("Unable to acquire a real GPS signal yet. Move outdoors or tap the map to confirm your exact pin.")
        }
    }

    /**
     * Streams live hardware GPS updates for an active delivery partner assignment.
     * Strictly uses real Android LocationManager callbacks (GPS + Network).
     */
    @SuppressLint("MissingPermission")
    fun observeRealGpsFixes(
        context: Context,
        minIntervalMs: Long = 5_000L,
        minDistanceMeters: Float = 8f
    ): Flow<GpsStreamEvent> = callbackFlow {
        if (!hasAnyLocationPermission(context)) {
            trySend(GpsStreamEvent.PermissionDenied)
            close()
            return@callbackFlow
        }
        val lm = context.getSystemService(Context.LOCATION_SERVICE) as? LocationManager
        if (lm == null) {
            trySend(GpsStreamEvent.Error("Android LocationManager is not available."))
            close()
            return@callbackFlow
        }
        if (!isLocationEnabled(context)) {
            trySend(GpsStreamEvent.GpsDisabled)
        }

        val listener = object : LocationListenerCompat {
            override fun onLocationChanged(location: Location) {
                val fix = location.toValidFix() ?: return
                trySend(GpsStreamEvent.Fix(fix))
            }

            override fun onProviderDisabled(provider: String) {
                if (!isLocationEnabled(context)) {
                    trySend(GpsStreamEvent.GpsDisabled)
                }
            }

            override fun onProviderEnabled(provider: String) {
                trySend(GpsStreamEvent.GpsEnabled)
            }

            @Deprecated("Deprecated in Java")
            override fun onStatusChanged(provider: String, status: Int, extras: Bundle?) = Unit
        }

        val request = LocationRequestCompat.Builder(minIntervalMs)
            .setMinUpdateIntervalMillis((minIntervalMs / 2L).coerceAtLeast(2_000L))
            .setMinUpdateDistanceMeters(minDistanceMeters)
            .setQuality(
                if (hasFineLocationPermission(context)) {
                    LocationRequestCompat.QUALITY_HIGH_ACCURACY
                } else {
                    LocationRequestCompat.QUALITY_BALANCED_POWER_ACCURACY
                }
            )
            .build()

        var registeredAny = false
        val providersToTry = buildList {
            if (hasFineLocationPermission(context) && lm.allProviders.contains(LocationManager.GPS_PROVIDER)) {
                add(LocationManager.GPS_PROVIDER)
            }
            if (lm.allProviders.contains(LocationManager.NETWORK_PROVIDER)) {
                add(LocationManager.NETWORK_PROVIDER)
            }
        }

        providersToTry.forEach { provider ->
            runCatching {
                LocationManagerCompat.requestLocationUpdates(
                    lm,
                    provider,
                    request,
                    listener,
                    Looper.getMainLooper()
                )
                registeredAny = true
            }
        }

        if (!registeredAny) {
            trySend(GpsStreamEvent.Error("No GPS or Network location provider could be started on this device."))
        }

        awaitClose {
            runCatching { LocationManagerCompat.removeUpdates(lm, listener) }
        }
    }
}
