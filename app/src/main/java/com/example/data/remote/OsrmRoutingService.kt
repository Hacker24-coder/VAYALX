package com.example.data.remote

import com.example.BuildConfig
import com.example.domain.model.GeoPointCoord
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.io.IOException
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.TimeUnit
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

data class OsrmRouteResult(
    val polylinePoints: List<GeoPointCoord>,
    val distanceMeters: Double,
    val durationSeconds: Double
) {
    val etaMinutes: Int
        get() = (durationSeconds / 60.0).roundToInt().coerceAtLeast(1)
}

object MapTileProviderConfig {
    const val STYLE_URL = "https://tiles.openfreemap.org/styles/positron"
    const val ATTRIBUTION_SHORT = "OpenFreeMap · © OpenMapTiles · © OpenStreetMap contributors"
    const val ATTRIBUTION_DETAILS =
        "Map tiles rendered with MapLibre Native Android using OpenFreeMap (Positron monochrome style, CC BY 4.0 / BSD-3) and OpenMapTiles schema. " +
            "Map data © OpenStreetMap contributors (ODbL). Road routing powered by OSRM (Open Source Routing Machine) using OpenStreetMap road network data."
    const val USER_AGENT = "VAYALX-Android/1.0 (OpenStreetMap/OSRM Live Delivery Client)"
}

object TrackingFormatters {
    const val STALE_THRESHOLD_MS: Long = 90_000L

    fun isCoordinateStale(updatedAtMs: Long, nowMs: Long = System.currentTimeMillis()): Boolean {
        if (updatedAtMs <= 0L) return true
        return (nowMs - updatedAtMs) > STALE_THRESHOLD_MS
    }

    fun formatLastUpdated(updatedAtMs: Long, nowMs: Long = System.currentTimeMillis()): String {
        if (updatedAtMs <= 0L) return "No GPS fix received yet"
        val diffSec = ((nowMs - updatedAtMs) / 1000L).coerceAtLeast(0L)
        val clock = SimpleDateFormat("HH:mm:ss", Locale.US).format(Date(updatedAtMs))
        val relative = when {
            diffSec < 10L -> "Just now"
            diffSec < 60L -> "${diffSec}s ago"
            diffSec < 3600L -> "${diffSec / 60L}m ago"
            else -> "${diffSec / 3600L}h ago"
        }
        return "$relative ($clock)"
    }

    fun formatDistance(distanceMeters: Double?): String {
        if (distanceMeters == null || !distanceMeters.isFinite() || distanceMeters < 0.0) return "Unavailable"
        return if (distanceMeters < 1000.0) {
            "${distanceMeters.roundToInt()} m"
        } else {
            String.format(Locale.US, "%.1f km", distanceMeters / 1000.0)
        }
    }

    fun formatEta(etaMinutes: Int?): String {
        if (etaMinutes == null || etaMinutes <= 0) return "Unavailable"
        return if (etaMinutes < 60) {
            "$etaMinutes min"
        } else {
            val hrs = etaMinutes / 60
            val rem = etaMinutes % 60
            if (rem == 0) "${hrs} hr" else "${hrs} hr ${rem} min"
        }
    }

    fun formatCoordinates(coord: GeoPointCoord): String =
        String.format(Locale.US, "%.5f, %.5f", coord.latitude, coord.longitude)

    fun haversineDistanceMeters(a: GeoPointCoord, b: GeoPointCoord): Double {
        val earthRadius = 6_371_000.0
        val dLat = Math.toRadians(b.latitude - a.latitude)
        val dLon = Math.toRadians(b.longitude - a.longitude)
        val lat1 = Math.toRadians(a.latitude)
        val lat2 = Math.toRadians(b.latitude)
        val sinLat = sin(dLat / 2.0)
        val sinLon = sin(dLon / 2.0)
        val h = sinLat * sinLat + cos(lat1) * cos(lat2) * sinLon * sinLon
        return 2.0 * earthRadius * atan2(sqrt(h), sqrt(1.0 - h))
    }
}

object OsrmResponseParser {
    fun parseRouteJson(rawJson: String): Result<OsrmRouteResult> {
        return try {
            val root = JSONObject(rawJson)
            val code = root.optString("code", "")
            if (!code.equals("Ok", ignoreCase = true)) {
                val msg = root.optString("message", "No drivable road route found.")
                return Result.failure(IllegalStateException("OSRM routing failed ($code): $msg"))
            }
            val routes = root.optJSONArray("routes")
            if (routes == null || routes.length() == 0) {
                return Result.failure(IllegalStateException("OSRM returned no road routes."))
            }
            val primary = routes.getJSONObject(0)
            val distance = primary.optDouble("distance", Double.NaN)
            val duration = primary.optDouble("duration", Double.NaN)
            val geometry = primary.optJSONObject("geometry")
                ?: return Result.failure(IllegalStateException("OSRM route geometry missing."))
            val coords = geometry.optJSONArray("coordinates")
                ?: return Result.failure(IllegalStateException("OSRM geometry coordinates missing."))

            val points = ArrayList<GeoPointCoord>(coords.length())
            for (i in 0 until coords.length()) {
                val pair = coords.optJSONArray(i) ?: continue
                if (pair.length() >= 2) {
                    val lon = pair.optDouble(0, Double.NaN)
                    val lat = pair.optDouble(1, Double.NaN)
                    val coord = GeoPointCoord(latitude = lat, longitude = lon)
                    if (coord.isValid()) {
                        points.add(coord)
                    }
                }
            }
            if (points.size < 2 || !distance.isFinite() || !duration.isFinite()) {
                return Result.failure(IllegalStateException("OSRM returned incomplete road geometry."))
            }
            Result.success(
                OsrmRouteResult(
                    polylinePoints = points,
                    distanceMeters = distance.coerceAtLeast(0.0),
                    durationSeconds = duration.coerceAtLeast(0.0)
                )
            )
        } catch (e: Exception) {
            Result.failure(IllegalStateException("Failed to parse OSRM routing response: ${e.message}", e))
        }
    }
}

class OsrmRoutingService(
    private val baseUrl: String = resolveOsrmBaseUrl(),
    private val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .build()
) {
    suspend fun fetchDrivingRoute(
        origin: GeoPointCoord,
        destination: GeoPointCoord
    ): Result<OsrmRouteResult> = withContext(Dispatchers.IO) {
        if (!origin.isValid() || !destination.isValid()) {
            return@withContext Result.failure(IllegalArgumentException("Origin and destination must be valid confirmed coordinates."))
        }
        val cleanBase = baseUrl.trim().trimEnd('/')
        val url = String.format(
            Locale.US,
            "%s/route/v1/driving/%.6f,%.6f;%.6f,%.6f?overview=full&geometries=geojson&steps=false",
            cleanBase,
            origin.longitude,
            origin.latitude,
            destination.longitude,
            destination.latitude
        )
        val request = Request.Builder()
            .url(url)
            .header("User-Agent", MapTileProviderConfig.USER_AGENT)
            .header("Accept", "application/json")
            .get()
            .build()

        try {
            client.newCall(request).execute().use { response ->
                val body = response.body?.string().orEmpty()
                if (!response.isSuccessful) {
                    return@withContext Result.failure(
                        IOException("Routing server returned HTTP ${response.code}. Check connectivity or OSRM service availability.")
                    )
                }
                OsrmResponseParser.parseRouteJson(body)
            }
        } catch (e: IOException) {
            Result.failure(IOException("Network unavailable while requesting road route: ${e.message}", e))
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    companion object {
        private const val DEFAULT_OSRM_URL = "https://router.project-osrm.org"

        fun resolveOsrmBaseUrl(): String {
            val configured = runCatching { BuildConfig.OSRM_BASE_URL }.getOrNull()?.trim().orEmpty()
            return if (configured.startsWith("https://")) configured else DEFAULT_OSRM_URL
        }
    }
}
