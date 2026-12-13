package com.example.ui.tracking

import android.graphics.Color as AndroidColor
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Map
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.data.remote.MapTileProviderConfig
import com.example.domain.model.GeoPointCoord
import org.maplibre.android.MapLibre
import org.maplibre.android.camera.CameraPosition
import org.maplibre.android.camera.CameraUpdateFactory
import org.maplibre.android.geometry.LatLng
import org.maplibre.android.geometry.LatLngBounds
import org.maplibre.android.maps.MapLibreMap
import org.maplibre.android.maps.MapView
import org.maplibre.android.maps.Style
import org.maplibre.android.style.layers.CircleLayer
import org.maplibre.android.style.layers.LineLayer
import org.maplibre.android.style.layers.Property
import org.maplibre.android.style.layers.PropertyFactory
import org.maplibre.android.style.sources.GeoJsonSource
import org.maplibre.geojson.Feature
import org.maplibre.geojson.FeatureCollection
import org.maplibre.geojson.LineString
import org.maplibre.geojson.Point

private const val SRC_ROUTE = "vayalx-route-source"
private const val LYR_ROUTE_CASING = "vayalx-route-casing-layer"
private const val LYR_ROUTE_LINE = "vayalx-route-line-layer"

private const val SRC_PICKUP = "vayalx-pickup-source"
private const val LYR_PICKUP = "vayalx-pickup-layer"

private const val SRC_DROP = "vayalx-drop-source"
private const val LYR_DROP = "vayalx-drop-layer"

private const val SRC_PARTNER = "vayalx-partner-source"
private const val LYR_PARTNER_HALO = "vayalx-partner-halo-layer"
private const val LYR_PARTNER_CORE = "vayalx-partner-core-layer"

private const val SRC_PICKER = "vayalx-picker-source"
private const val LYR_PICKER = "vayalx-picker-layer"

/**
 * Open-source MapLibre Native Android map canvas using OpenFreeMap Positron vector tiles
 * (OpenStreetMap data) with visible OSM attribution and live GeoJSON route & marker updates.
 */
@Composable
fun VayalxMapLibreCanvas(
    pickupCoord: GeoPointCoord?,
    dropCoord: GeoPointCoord?,
    partnerCoord: GeoPointCoord?,
    routePolyline: List<GeoPointCoord>,
    initialCameraCenter: GeoPointCoord,
    initialZoom: Double = 11.5,
    pickerPinCoord: GeoPointCoord? = null,
    onMapTap: ((GeoPointCoord) -> Unit)? = null,
    showLegend: Boolean = true,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val currentOnMapTap by rememberUpdatedState(onMapTap)

    var showAttributionDialog by remember { mutableStateOf(false) }
    var mapInitError by remember { mutableStateOf<String?>(null) }
    var mapLibreMap by remember { mutableStateOf<MapLibreMap?>(null) }
    var loadedStyle by remember { mutableStateOf<Style?>(null) }

    val mapView = remember {
        runCatching {
            MapLibre.getInstance(context.applicationContext)
            MapView(context).apply {
                onCreate(null)
            }
        }.onFailure { err ->
            mapInitError = err.message ?: "Map renderer unavailable on this environment."
        }.getOrNull()
    }

    DisposableEffect(lifecycleOwner, mapView) {
        if (mapView == null) {
            onDispose { }
        } else {
            val observer = LifecycleEventObserver { _, event ->
                runCatching {
                    when (event) {
                        Lifecycle.Event.ON_START -> mapView.onStart()
                        Lifecycle.Event.ON_RESUME -> mapView.onResume()
                        Lifecycle.Event.ON_PAUSE -> mapView.onPause()
                        Lifecycle.Event.ON_STOP -> mapView.onStop()
                        Lifecycle.Event.ON_DESTROY -> mapView.onDestroy()
                        else -> Unit
                    }
                }
            }
            lifecycleOwner.lifecycle.addObserver(observer)
            runCatching {
                mapView.onStart()
                mapView.onResume()
            }
            onDispose {
                lifecycleOwner.lifecycle.removeObserver(observer)
                runCatching {
                    mapView.onPause()
                    mapView.onStop()
                    mapView.onDestroy()
                }
            }
        }
    }

    // Update GeoJSON layers and camera whenever real coordinates or OSRM route change
    LaunchedEffect(loadedStyle, mapLibreMap, pickupCoord, dropCoord, partnerCoord, routePolyline, pickerPinCoord) {
        val style = loadedStyle ?: return@LaunchedEffect
        val map = mapLibreMap ?: return@LaunchedEffect
        applyMapLayers(
            style = style,
            pickupCoord = pickupCoord,
            dropCoord = dropCoord,
            partnerCoord = partnerCoord,
            routePolyline = routePolyline,
            pickerPinCoord = pickerPinCoord
        )
        fitCameraToPoints(
            map = map,
            points = buildList {
                pickupCoord?.takeIf { it.isValid() }?.let { add(it) }
                dropCoord?.takeIf { it.isValid() }?.let { add(it) }
                partnerCoord?.takeIf { it.isValid() }?.let { add(it) }
                pickerPinCoord?.takeIf { it.isValid() }?.let { add(it) }
            },
            fallbackCenter = initialCameraCenter,
            fallbackZoom = initialZoom
        )
    }

    Box(
        modifier = modifier
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .testTag("maplibre_osm_canvas")
    ) {
        if (mapView != null && mapInitError == null) {
            AndroidView(
                factory = {
                    mapView.getMapAsync { map ->
                        mapLibreMap = map
                        map.uiSettings.apply {
                            isAttributionEnabled = false // Rendered cleanly in our explicit Compose OSM pill
                            isLogoEnabled = false
                            isCompassEnabled = true
                            isRotateGesturesEnabled = true
                            isZoomGesturesEnabled = true
                            isScrollGesturesEnabled = true
                        }
                        map.cameraPosition = CameraPosition.Builder()
                            .target(LatLng(initialCameraCenter.latitude, initialCameraCenter.longitude))
                            .zoom(initialZoom)
                            .build()
                        map.addOnMapClickListener { latLng ->
                            val callback = currentOnMapTap
                            if (callback != null) {
                                val tapped = GeoPointCoord(latLng.latitude, latLng.longitude)
                                if (tapped.isValid()) callback(tapped)
                                true
                            } else {
                                false
                            }
                        }
                        map.setStyle(Style.Builder().fromUri(MapTileProviderConfig.STYLE_URL)) { style ->
                            ensureSourcesAndLayers(style)
                            loadedStyle = style
                            applyMapLayers(
                                style = style,
                                pickupCoord = pickupCoord,
                                dropCoord = dropCoord,
                                partnerCoord = partnerCoord,
                                routePolyline = routePolyline,
                                pickerPinCoord = pickerPinCoord
                            )
                            fitCameraToPoints(
                                map = map,
                                points = buildList {
                                    pickupCoord?.takeIf { it.isValid() }?.let { add(it) }
                                    dropCoord?.takeIf { it.isValid() }?.let { add(it) }
                                    partnerCoord?.takeIf { it.isValid() }?.let { add(it) }
                                    pickerPinCoord?.takeIf { it.isValid() }?.let { add(it) }
                                },
                                fallbackCenter = initialCameraCenter,
                                fallbackZoom = initialZoom
                            )
                        }
                    }
                    mapView
                },
                modifier = Modifier.fillMaxSize()
            )
        } else {
            // Clean non-crashing fallback when OpenGL native binaries are unavailable (e.g. JVM unit tests)
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(16.dp),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Icon(
                    imageVector = Icons.Outlined.Map,
                    contentDescription = "OpenStreetMap MapLibre view",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(32.dp)
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    text = "MapLibre OpenStreetMap Renderer",
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold)
                )
                Text(
                    text = mapInitError ?: "Map surface ready on Android device.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        if (showLegend) {
            Surface(
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(10.dp),
                shape = RoundedCornerShape(10.dp),
                color = Color.White.copy(alpha = 0.94f),
                border = BorderStroke(1.dp, Color(0xFF1A1A1A))
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    LegendDot(fill = Color.White, stroke = Color.Black, label = "Farm")
                    LegendDot(fill = Color.Black, stroke = Color.Black, label = "Customer")
                    LegendDot(fill = Color(0xFF333333), stroke = Color(0xFF999999), label = "Partner GPS")
                }
            }
        }

        // Required OpenStreetMap + OpenFreeMap attribution badge (Requirement #15)
        Surface(
            modifier = Modifier
                .align(Alignment.BottomStart)
                .padding(10.dp)
                .testTag("osm_attribution_badge")
                .clickable { showAttributionDialog = true },
            shape = RoundedCornerShape(8.dp),
            color = Color.White.copy(alpha = 0.94f),
            border = BorderStroke(1.dp, Color(0xFF222222))
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Icon(
                    imageVector = Icons.Outlined.Info,
                    contentDescription = "OpenStreetMap attribution info",
                    tint = Color.Black,
                    modifier = Modifier.size(13.dp)
                )
                Text(
                    text = MapTileProviderConfig.ATTRIBUTION_SHORT,
                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                    color = Color.Black
                )
            }
        }
    }

    if (showAttributionDialog) {
        AlertDialog(
            onDismissRequest = { showAttributionDialog = false },
            title = { Text("Map Data & Attribution") },
            text = {
                Text(
                    text = MapTileProviderConfig.ATTRIBUTION_DETAILS,
                    style = MaterialTheme.typography.bodySmall
                )
            },
            confirmButton = {
                TextButton(onClick = { showAttributionDialog = false }) {
                    Text("Close")
                }
            }
        )
    }
}

@Composable
private fun LegendDot(fill: Color, stroke: Color, label: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Surface(
            modifier = Modifier.size(10.dp),
            shape = CircleShape,
            color = fill,
            border = BorderStroke(2.dp, stroke)
        ) {}
        Spacer(Modifier.width(4.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
            color = Color.Black
        )
    }
}

private fun ensureSourcesAndLayers(style: Style) {
    if (style.getSource(SRC_ROUTE) == null) {
        style.addSource(GeoJsonSource(SRC_ROUTE, FeatureCollection.fromFeatures(emptyList())))
    }
    if (style.getLayer(LYR_ROUTE_CASING) == null) {
        style.addLayer(
            LineLayer(LYR_ROUTE_CASING, SRC_ROUTE).withProperties(
                PropertyFactory.lineColor(AndroidColor.WHITE),
                PropertyFactory.lineWidth(7.5f),
                PropertyFactory.lineCap(Property.LINE_CAP_ROUND),
                PropertyFactory.lineJoin(Property.LINE_JOIN_ROUND)
            )
        )
    }
    if (style.getLayer(LYR_ROUTE_LINE) == null) {
        style.addLayer(
            LineLayer(LYR_ROUTE_LINE, SRC_ROUTE).withProperties(
                PropertyFactory.lineColor(AndroidColor.parseColor("#111111")),
                PropertyFactory.lineWidth(4.5f),
                PropertyFactory.lineCap(Property.LINE_CAP_ROUND),
                PropertyFactory.lineJoin(Property.LINE_JOIN_ROUND)
            )
        )
    }

    if (style.getSource(SRC_PICKUP) == null) {
        style.addSource(GeoJsonSource(SRC_PICKUP, FeatureCollection.fromFeatures(emptyList())))
    }
    if (style.getLayer(LYR_PICKUP) == null) {
        style.addLayer(
            CircleLayer(LYR_PICKUP, SRC_PICKUP).withProperties(
                PropertyFactory.circleRadius(8.5f),
                PropertyFactory.circleColor(AndroidColor.WHITE),
                PropertyFactory.circleStrokeWidth(3.5f),
                PropertyFactory.circleStrokeColor(AndroidColor.BLACK)
            )
        )
    }

    if (style.getSource(SRC_DROP) == null) {
        style.addSource(GeoJsonSource(SRC_DROP, FeatureCollection.fromFeatures(emptyList())))
    }
    if (style.getLayer(LYR_DROP) == null) {
        style.addLayer(
            CircleLayer(LYR_DROP, SRC_DROP).withProperties(
                PropertyFactory.circleRadius(8.5f),
                PropertyFactory.circleColor(AndroidColor.BLACK),
                PropertyFactory.circleStrokeWidth(3.0f),
                PropertyFactory.circleStrokeColor(AndroidColor.WHITE)
            )
        )
    }

    if (style.getSource(SRC_PARTNER) == null) {
        style.addSource(GeoJsonSource(SRC_PARTNER, FeatureCollection.fromFeatures(emptyList())))
    }
    if (style.getLayer(LYR_PARTNER_HALO) == null) {
        style.addLayer(
            CircleLayer(LYR_PARTNER_HALO, SRC_PARTNER).withProperties(
                PropertyFactory.circleRadius(16f),
                PropertyFactory.circleColor(AndroidColor.parseColor("#111111")),
                PropertyFactory.circleOpacity(0.22f)
            )
        )
    }
    if (style.getLayer(LYR_PARTNER_CORE) == null) {
        style.addLayer(
            CircleLayer(LYR_PARTNER_CORE, SRC_PARTNER).withProperties(
                PropertyFactory.circleRadius(7.5f),
                PropertyFactory.circleColor(AndroidColor.parseColor("#111111")),
                PropertyFactory.circleStrokeWidth(3.0f),
                PropertyFactory.circleStrokeColor(AndroidColor.WHITE)
            )
        )
    }

    if (style.getSource(SRC_PICKER) == null) {
        style.addSource(GeoJsonSource(SRC_PICKER, FeatureCollection.fromFeatures(emptyList())))
    }
    if (style.getLayer(LYR_PICKER) == null) {
        style.addLayer(
            CircleLayer(LYR_PICKER, SRC_PICKER).withProperties(
                PropertyFactory.circleRadius(10f),
                PropertyFactory.circleColor(AndroidColor.BLACK),
                PropertyFactory.circleStrokeWidth(3.5f),
                PropertyFactory.circleStrokeColor(AndroidColor.WHITE)
            )
        )
    }
}

private fun applyMapLayers(
    style: Style,
    pickupCoord: GeoPointCoord?,
    dropCoord: GeoPointCoord?,
    partnerCoord: GeoPointCoord?,
    routePolyline: List<GeoPointCoord>,
    pickerPinCoord: GeoPointCoord?
) {
    val routeSource = style.getSourceAs<GeoJsonSource>(SRC_ROUTE)
    if (routeSource != null) {
        val validRoute = routePolyline.filter { it.isValid() }
        if (validRoute.size >= 2) {
            val line = LineString.fromLngLats(validRoute.map { Point.fromLngLat(it.longitude, it.latitude) })
            routeSource.setGeoJson(Feature.fromGeometry(line))
        } else {
            routeSource.setGeoJson(FeatureCollection.fromFeatures(emptyList()))
        }
    }

    style.getSourceAs<GeoJsonSource>(SRC_PICKUP)?.setGeoJson(
        pickupCoord?.takeIf { it.isValid() }?.let {
            FeatureCollection.fromFeature(Feature.fromGeometry(Point.fromLngLat(it.longitude, it.latitude)))
        } ?: FeatureCollection.fromFeatures(emptyList())
    )

    style.getSourceAs<GeoJsonSource>(SRC_DROP)?.setGeoJson(
        dropCoord?.takeIf { it.isValid() }?.let {
            FeatureCollection.fromFeature(Feature.fromGeometry(Point.fromLngLat(it.longitude, it.latitude)))
        } ?: FeatureCollection.fromFeatures(emptyList())
    )

    style.getSourceAs<GeoJsonSource>(SRC_PARTNER)?.setGeoJson(
        partnerCoord?.takeIf { it.isValid() }?.let {
            FeatureCollection.fromFeature(Feature.fromGeometry(Point.fromLngLat(it.longitude, it.latitude)))
        } ?: FeatureCollection.fromFeatures(emptyList())
    )

    style.getSourceAs<GeoJsonSource>(SRC_PICKER)?.setGeoJson(
        pickerPinCoord?.takeIf { it.isValid() }?.let {
            FeatureCollection.fromFeature(Feature.fromGeometry(Point.fromLngLat(it.longitude, it.latitude)))
        } ?: FeatureCollection.fromFeatures(emptyList())
    )
}

private fun fitCameraToPoints(
    map: MapLibreMap,
    points: List<GeoPointCoord>,
    fallbackCenter: GeoPointCoord,
    fallbackZoom: Double
) {
    val uniquePoints = points.distinctBy { "${"%.5f".format(it.latitude)},${"%.5f".format(it.longitude)}" }
    when {
        uniquePoints.isEmpty() -> {
            map.animateCamera(
                CameraUpdateFactory.newCameraPosition(
                    CameraPosition.Builder()
                        .target(LatLng(fallbackCenter.latitude, fallbackCenter.longitude))
                        .zoom(fallbackZoom)
                        .build()
                ),
                400
            )
        }

        uniquePoints.size == 1 -> {
            val pt = uniquePoints.first()
            map.animateCamera(
                CameraUpdateFactory.newCameraPosition(
                    CameraPosition.Builder()
                        .target(LatLng(pt.latitude, pt.longitude))
                        .zoom(14.5)
                        .build()
                ),
                450
            )
        }

        else -> {
            val boundsBuilder = LatLngBounds.Builder()
            uniquePoints.forEach { boundsBuilder.include(LatLng(it.latitude, it.longitude)) }
            runCatching {
                map.animateCamera(CameraUpdateFactory.newLatLngBounds(boundsBuilder.build(), 120), 500)
            }
        }
    }
}
