package com.example.ui.map

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.data.remote.LatLng
import org.maplibre.android.MapLibre
import org.maplibre.android.camera.CameraPosition
import org.maplibre.android.camera.CameraUpdateFactory
import org.maplibre.android.geometry.LatLng as MLatLng
import org.maplibre.android.geometry.LatLngBounds
import org.maplibre.android.maps.MapLibreMap
import org.maplibre.android.maps.MapLibreMapOptions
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

private const val ACCENT = "#FFFFFF"

/** Imperative handle on the MapLibre map: Compose state is pushed in through these calls. */
class MapController {
    internal var map: MapLibreMap? = null
    internal var style: Style? = null
    private var pending = mutableListOf<(MapLibreMap, Style) -> Unit>()

    internal fun ready(map: MapLibreMap, style: Style) {
        this.map = map
        this.style = style
        pending.forEach { it(map, style) }
        pending.clear()
    }

    private fun run(block: (MapLibreMap, Style) -> Unit) {
        val m = map
        val s = style
        if (m != null && s != null) block(m, s) else pending += block
    }

    private fun set(source: String, fc: FeatureCollection) = run { _, s ->
        s.getSourceAs<GeoJsonSource>(source)?.setGeoJson(fc)
    }

    fun setRoute(points: List<LatLng>) = set(
        "route",
        if (points.size < 2) FeatureCollection.fromFeatures(emptyList())
        else FeatureCollection.fromFeature(Feature.fromGeometry(LineString.fromLngLats(points.map { Point.fromLngLat(it.longitude, it.latitude) })))
    )

    fun setPlaces(points: List<LatLng>) = set("places", points.toFc())
    fun setSelected(point: LatLng?) = set("selected", listOfNotNull(point).toFc())
    fun setMe(point: LatLng?) = set("me", listOfNotNull(point).toFc())

    fun moveTo(point: LatLng, zoom: Double = 14.5) = run { m, _ ->
        m.animateCamera(CameraUpdateFactory.newLatLngZoom(point.ml(), zoom), 600)
    }

    fun fit(points: List<LatLng>, top: Int, bottom: Int, side: Int) = run { m, _ ->
        if (points.size < 2) return@run
        val bounds = LatLngBounds.Builder().includes(points.map { it.ml() }).build()
        m.animateCamera(CameraUpdateFactory.newLatLngBounds(bounds, side, top, side, bottom), 700)
    }

    /** Driving camera: close, tilted, heading-up, puck low on screen. */
    fun follow(point: LatLng, heading: Float?, bottomPadding: Int) = run { m, _ ->
        m.setPadding(0, 0, 0, bottomPadding)
        val pos = CameraPosition.Builder()
            .target(point.ml())
            .zoom(17.0)
            .tilt(50.0)
            .bearing(heading?.toDouble() ?: m.cameraPosition.bearing)
            .build()
        m.animateCamera(CameraUpdateFactory.newCameraPosition(pos), 900)
    }

    fun resetCamera() = run { m, _ ->
        m.setPadding(0, 0, 0, 0)
        val p = m.cameraPosition
        m.animateCamera(CameraUpdateFactory.newCameraPosition(CameraPosition.Builder().target(p.target).zoom(p.zoom.coerceAtMost(15.0)).tilt(0.0).bearing(0.0).build()), 500)
    }

    private fun List<LatLng>.toFc() = FeatureCollection.fromFeatures(map { Feature.fromGeometry(Point.fromLngLat(it.longitude, it.latitude)) })
    private fun LatLng.ml() = MLatLng(latitude, longitude)
}

private fun loadStyle(context: Context) = context.assets.open("map_style.json").bufferedReader().use { it.readText() }

@Composable
fun MapCanvas(
    controller: MapController,
    modifier: Modifier = Modifier,
    onLongPress: (LatLng) -> Unit = {},
    onTap: () -> Unit = {}
) {
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val longPress by rememberUpdatedState(onLongPress)
    val tap by rememberUpdatedState(onTap)
    val mapView = remember {
        MapLibre.getInstance(context)
        // TextureView so the map is captured by the liquid-glass backdrop like any other content.
        MapView(context, MapLibreMapOptions.createFromAttributes(context).textureMode(true)).apply { onCreate(null) }
    }

    LaunchedEffect(mapView) {
        mapView.getMapAsync { map ->
            map.uiSettings.apply {
                isCompassEnabled = false
                isLogoEnabled = false
                isAttributionEnabled = true
                setAttributionTintColor(android.graphics.Color.GRAY)
                isRotateGesturesEnabled = true
            }
            map.addOnMapLongClickListener { p -> longPress(LatLng(p.latitude, p.longitude)); true }
            map.addOnMapClickListener { tap(); false }
            map.setStyle(Style.Builder().fromJson(loadStyle(context))) { style ->
                listOf("route", "places", "selected", "me").forEach { style.addSource(GeoJsonSource(it)) }
                style.addLayer(
                    LineLayer("route-glow", "route").withProperties(
                        PropertyFactory.lineColor(ACCENT), PropertyFactory.lineWidth(18f), PropertyFactory.lineBlur(10f),
                        PropertyFactory.lineOpacity(0.35f), PropertyFactory.lineCap(Property.LINE_CAP_ROUND), PropertyFactory.lineJoin(Property.LINE_JOIN_ROUND)
                    )
                )
                style.addLayer(
                    LineLayer("route-line", "route").withProperties(
                        PropertyFactory.lineColor(ACCENT), PropertyFactory.lineWidth(6f),
                        PropertyFactory.lineCap(Property.LINE_CAP_ROUND), PropertyFactory.lineJoin(Property.LINE_JOIN_ROUND)
                    )
                )
                style.addLayer(
                    CircleLayer("places-dot", "places").withProperties(
                        PropertyFactory.circleRadius(5f), PropertyFactory.circleColor("#F8F8F8"),
                        PropertyFactory.circleStrokeColor("#0B0B0B"), PropertyFactory.circleStrokeWidth(2f)
                    )
                )
                style.addLayer(
                    CircleLayer("selected-halo", "selected").withProperties(
                        PropertyFactory.circleRadius(16f), PropertyFactory.circleColor("#F8F8F8"), PropertyFactory.circleOpacity(0.15f)
                    )
                )
                style.addLayer(
                    CircleLayer("selected-dot", "selected").withProperties(
                        PropertyFactory.circleRadius(8f), PropertyFactory.circleColor("#F8F8F8"),
                        PropertyFactory.circleStrokeColor("#0B0B0B"), PropertyFactory.circleStrokeWidth(3f)
                    )
                )
                style.addLayer(
                    CircleLayer("me-glow", "me").withProperties(
                        PropertyFactory.circleRadius(18f), PropertyFactory.circleColor(ACCENT), PropertyFactory.circleOpacity(0.22f), PropertyFactory.circleBlur(0.6f)
                    )
                )
                style.addLayer(
                    CircleLayer("me-dot", "me").withProperties(
                        PropertyFactory.circleRadius(7f), PropertyFactory.circleColor(ACCENT),
                        PropertyFactory.circleStrokeColor("#F8F8F8"), PropertyFactory.circleStrokeWidth(2.5f)
                    )
                )
                controller.ready(map, style)
            }
        }
    }

    DisposableEffect(lifecycle, mapView) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_START -> mapView.onStart()
                Lifecycle.Event.ON_RESUME -> mapView.onResume()
                Lifecycle.Event.ON_PAUSE -> mapView.onPause()
                Lifecycle.Event.ON_STOP -> mapView.onStop()
                else -> Unit
            }
        }
        lifecycle.addObserver(observer)
        if (lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) mapView.onStart()
        if (lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) mapView.onResume()
        onDispose {
            lifecycle.removeObserver(observer)
            mapView.onPause()
            mapView.onStop()
            mapView.onDestroy()
            controller.map = null
            controller.style = null
        }
    }

    AndroidView({ mapView }, modifier)
}
