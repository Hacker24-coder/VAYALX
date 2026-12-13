package com.example

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import com.example.data.remote.MapTileProviderConfig
import com.example.data.remote.OsrmResponseParser
import com.example.data.remote.TrackingFormatters
import com.example.domain.model.DeliveryAssignment
import com.example.domain.model.DeliveryStatus
import com.example.domain.model.GeoPointCoord
import com.example.ui.theme.VayalxAppThemeMode
import com.example.ui.theme.VayalxTheme
import com.example.ui.tracking.VayalxMapLibreCanvas
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class LiveTrackingUnitTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun `OsrmResponseParser parses valid GeoJSON route and converts lon-lat to lat-lng`() {
        val sampleJson = """
            {
              "code": "Ok",
              "routes": [
                {
                  "distance": 12450.5,
                  "duration": 1140.0,
                  "geometry": {
                    "type": "LineString",
                    "coordinates": [
                      [79.1378, 10.7870],
                      [79.1520, 10.7995],
                      [79.1684, 10.8122]
                    ]
                  }
                }
              ]
            }
        """.trimIndent()

        val result = OsrmResponseParser.parseRouteJson(sampleJson)
        assertTrue(result.isSuccess)
        val route = result.getOrThrow()
        assertEquals(3, route.polylinePoints.size)
        assertEquals(10.7870, route.polylinePoints.first().latitude, 0.0001)
        assertEquals(79.1378, route.polylinePoints.first().longitude, 0.0001)
        assertEquals(10.8122, route.polylinePoints.last().latitude, 0.0001)
        assertEquals(79.1684, route.polylinePoints.last().longitude, 0.0001)
        assertEquals(12450.5, route.distanceMeters, 0.01)
        assertEquals(19, route.etaMinutes)
    }

    @Test
    fun `OsrmResponseParser rejects NoRoute and malformed JSON gracefully`() {
        val noRoute = OsrmResponseParser.parseRouteJson("""{"code":"NoRoute","message":"Impossible route between points"}""")
        assertTrue(noRoute.isFailure)
        assertTrue(noRoute.exceptionOrNull()?.message?.contains("NoRoute") == true)

        val malformed = OsrmResponseParser.parseRouteJson("{not valid json")
        assertTrue(malformed.isFailure)
    }

    @Test
    fun `GeoPointCoord validation rejects zero-zero, NaN, and out-of-range coordinates`() {
        assertTrue(GeoPointCoord(10.7870, 79.1378).isValid())
        assertFalse(GeoPointCoord(0.0, 0.0).isValid())
        assertFalse(GeoPointCoord(91.0, 79.0).isValid())
        assertFalse(GeoPointCoord(10.0, 181.0).isValid())
        assertFalse(GeoPointCoord(Double.NaN, 79.0).isValid())
        assertFalse(GeoPointCoord(10.0, Double.POSITIVE_INFINITY).isValid())
    }

    @Test
    fun `TrackingFormatters formats distance, ETA, stale status, and haversine accurately`() {
        assertEquals("450 m", TrackingFormatters.formatDistance(450.0))
        assertEquals("12.5 km", TrackingFormatters.formatDistance(12_500.0))
        assertEquals("Unavailable", TrackingFormatters.formatDistance(null))

        assertEquals("14 min", TrackingFormatters.formatEta(14))
        assertEquals("1 hr", TrackingFormatters.formatEta(60))
        assertEquals("1 hr 25 min", TrackingFormatters.formatEta(85))
        assertEquals("Unavailable", TrackingFormatters.formatEta(0))

        val now = 1_750_000_000_000L
        assertFalse(TrackingFormatters.isCoordinateStale(now - 30_000L, now))
        assertTrue(TrackingFormatters.isCoordinateStale(now - 95_000L, now))
        assertTrue(TrackingFormatters.isCoordinateStale(0L, now))
        assertTrue(TrackingFormatters.formatLastUpdated(now - 45_000L, now).startsWith("45s ago"))

        val thanjavur = GeoPointCoord(10.7870, 79.1378)
        val trichy = GeoPointCoord(10.7905, 78.7047)
        val distMeters = TrackingFormatters.haversineDistanceMeters(thanjavur, trichy)
        assertTrue("Expected ~47km between Thanjavur & Trichy, got $distMeters", distMeters in 45_000.0..50_000.0)
    }

    @Test
    fun `DeliveryAssignment allows live tracking strictly during active assigned delivery states`() {
        val base = DeliveryAssignment(
            id = "assign_live_test",
            assignedPartnerId = "partner_1",
            status = DeliveryStatus.WAITING_FOR_ASSIGNMENT.name
        )
        assertFalse(base.isActiveForLiveTracking)
        assertFalse(base.copy(assignedPartnerId = "", status = DeliveryStatus.ACCEPTED.name).isActiveForLiveTracking)

        assertTrue(base.copy(status = DeliveryStatus.ACCEPTED.name).isActiveForLiveTracking)
        assertTrue(base.copy(status = DeliveryStatus.REACHED_FARMER.name).isActiveForLiveTracking)
        assertTrue(base.copy(status = DeliveryStatus.PICKED_UP.name).isActiveForLiveTracking)
        assertTrue(base.copy(status = DeliveryStatus.OUT_FOR_DELIVERY.name).isActiveForLiveTracking)

        assertFalse(base.copy(status = DeliveryStatus.DELIVERED.name).isActiveForLiveTracking)
        assertFalse(base.copy(status = DeliveryStatus.FAILED.name).isActiveForLiveTracking)
        assertFalse(base.copy(status = DeliveryStatus.CANCELLED.name).isActiveForLiveTracking)
    }

    @Test
    fun `VayalxMapLibreCanvas displays required OpenStreetMap attribution and opens license dialog`() {
        composeRule.setContent {
            VayalxTheme(themeMode = VayalxAppThemeMode.WHITE) {
                VayalxMapLibreCanvas(
                    pickupCoord = GeoPointCoord(10.7870, 79.1378),
                    dropCoord = GeoPointCoord(10.8122, 79.1684),
                    partnerCoord = GeoPointCoord(10.7995, 79.1520),
                    routePolyline = listOf(
                        GeoPointCoord(10.7870, 79.1378),
                        GeoPointCoord(10.8122, 79.1684)
                    ),
                    initialCameraCenter = GeoPointCoord(10.7995, 79.1520),
                    modifier = Modifier.fillMaxSize().height(300.dp)
                )
            }
        }

        composeRule.onNodeWithTag("osm_attribution_badge").assertIsDisplayed().performClick()
        composeRule.onNodeWithText("Map Data & Attribution").assertIsDisplayed()
        composeRule.onNodeWithText(MapTileProviderConfig.ATTRIBUTION_DETAILS).assertIsDisplayed()
    }

    @Test
    fun `manifest declares location foreground service and zero Google Maps metadata`() {
        val manifest = File("src/main/AndroidManifest.xml").readText()
        assertTrue(manifest.contains("ACCESS_FINE_LOCATION"))
        assertTrue(manifest.contains("FOREGROUND_SERVICE_LOCATION"))
        assertTrue(manifest.contains("android:foregroundServiceType=\"location\""))
        assertFalse(manifest.contains("com.google.android.geo.API_KEY"))
        assertFalse(manifest.contains("play-services-maps"))
    }
}
