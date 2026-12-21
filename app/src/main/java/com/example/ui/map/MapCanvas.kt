package com.example.ui.map

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.data.remote.LatLng
import com.example.domain.location.ApproximateArea
import com.example.ui.components.SecondaryButton
import com.example.ui.theme.Radii
import com.example.ui.theme.Space
import com.example.ui.theme.TimelyColors
import com.example.ui.theme.TimelyType
import kotlinx.coroutines.delay
import org.maplibre.android.MapLibre
import org.maplibre.android.camera.CameraPosition
import org.maplibre.android.camera.CameraUpdateFactory
import org.maplibre.android.geometry.LatLngBounds
import org.maplibre.android.maps.MapLibreMap
import org.maplibre.android.maps.MapLibreMapOptions
import org.maplibre.android.maps.MapView
import org.maplibre.android.maps.Style
import org.maplibre.android.style.layers.CircleLayer
import org.maplibre.android.style.layers.FillLayer
import org.maplibre.android.style.layers.LineLayer
import org.maplibre.android.style.layers.Property
import org.maplibre.android.style.layers.PropertyFactory
import org.maplibre.android.style.sources.GeoJsonSource
import org.maplibre.geojson.Feature
import org.maplibre.geojson.FeatureCollection
import org.maplibre.geojson.LineString
import org.maplibre.geojson.Point
import org.maplibre.geojson.Polygon
import kotlin.math.PI
import kotlin.math.asin
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import org.maplibre.android.geometry.LatLng as MLatLng

private const val ACCENT = "#4FB3FF"

/** How long a style may take to draw its first complete frame before the next one is tried. */
internal const val STYLE_TIMEOUT_MS = 12_000L

internal const val OSM_ATTRIBUTION = "© OpenStreetMap contributors"

/** The style chain: OpenFreeMap vector, then plain OSM raster tiles, then "Map couldn't load". */
enum class MapStage { VECTOR, RASTER, FAILED }

/** [rendered]: this stage has drawn a complete map once, so a later missed tile changes nothing. */
internal data class StyleState(val stage: MapStage = MapStage.VECTOR, val rendered: Boolean = false)

internal enum class StyleEvent { RENDERED, LOAD_FAILED, TIMED_OUT, RETRY }

internal fun nextStyle(state: StyleState, event: StyleEvent): StyleState = when (event) {
    StyleEvent.RENDERED -> if (state.stage == MapStage.FAILED) state else state.copy(rendered = true)
    StyleEvent.LOAD_FAILED, StyleEvent.TIMED_OUT -> when {
        state.rendered -> state
        state.stage == MapStage.VECTOR -> StyleState(MapStage.RASTER)
        else -> StyleState(MapStage.FAILED)
    }
    StyleEvent.RETRY -> StyleState()
}

/** OSM's own tiles, drained of colour and dimmed to sit under the dark UI. */
internal val RASTER_STYLE = """
{
  "version": 8,
  "sources": {
    "osm": {
      "type": "raster",
      "tiles": ["https://tile.openstreetmap.org/{z}/{x}/{y}.png"],
      "tileSize": 256,
      "maxzoom": 19,
      "attribution": "$OSM_ATTRIBUTION"
    }
  },
  "layers": [
    {"id": "background", "type": "background", "paint": {"background-color": "#0B0B0B"}},
    {"id": "osm", "type": "raster", "source": "osm",
     "paint": {"raster-saturation": -1, "raster-brightness-max": 0.45, "raster-contrast": 0.1}}
  ]
}
""".trimIndent()

/** A ring of [steps] points [radiusMeters] around [center], closed (first == last). */
internal fun circlePoints(center: LatLng, radiusMeters: Double, steps: Int = 64): List<LatLng> {
    val d = radiusMeters / 6_371_000.0
    val lat = center.latitude * PI / 180
    val lon = center.longitude * PI / 180
    val ring = (0 until steps).map { i ->
        val bearing = 2 * PI * i / steps
        val pLat = asin(sin(lat) * cos(d) + cos(lat) * sin(d) * cos(bearing))
        val pLon = lon + atan2(sin(bearing) * sin(d) * cos(lat), cos(d) - sin(lat) * sin(pLat))
        LatLng(pLat * 180 / PI, pLon * 180 / PI)
    }
    return ring + ring.first()
}

/**
 * Imperative handle on the MapLibre map: Compose state is pushed in through these calls. It keeps
 * the last value of every overlay, so a style switch (or a late map) gets them all again.
 */
class MapController {
    internal var map: MapLibreMap? = null
    internal var style: Style? = null
    private var pendingCamera = mutableListOf<(MapLibreMap) -> Unit>()

    /** Which basemap is showing; the screen labels the raster one. */
    var stage by mutableStateOf(MapStage.VECTOR)
        internal set

    internal var route: List<LatLng> = emptyList()
        private set
    internal var places: List<LatLng> = emptyList()
        private set
    internal var selected: LatLng? = null
        private set
    internal var me: LatLng? = null
        private set
    internal var area: ApproximateArea? = null
        private set

    /** The last place the camera was asked to go (not the driving camera). */
    internal var lastMove: Pair<LatLng, Double>? = null
        private set

    internal fun ready(map: MapLibreMap, style: Style) {
        this.map = map
        this.style = style
        pushRoute(); pushPlaces(); pushSelected(); pushMe(); pushArea()
        pendingCamera.forEach { it(map) }
        pendingCamera.clear()
    }

    /** The style is being replaced or the view destroyed: nothing may touch the old one. */
    internal fun detach() {
        style = null
        map = null
    }

    private fun camera(block: (MapLibreMap) -> Unit) {
        val m = map
        if (m != null) block(m) else pendingCamera += block
    }

    private fun set(source: String, fc: () -> FeatureCollection) {
        val s = style ?: return
        s.getSourceAs<GeoJsonSource>(source)?.setGeoJson(fc())
    }

    fun setRoute(points: List<LatLng>) { route = points; pushRoute() }
    fun setPlaces(points: List<LatLng>) { places = points; pushPlaces() }
    fun setSelected(point: LatLng?) { selected = point; pushSelected() }
    fun setMe(point: LatLng?) { me = point; pushMe() }
    /** A rough position, drawn as a circle that looks nothing like the GPS dot. */
    fun setArea(area: ApproximateArea?) { this.area = area; pushArea() }

    private fun pushRoute() = set("route") {
        if (route.size < 2) FeatureCollection.fromFeatures(emptyList<Feature>())
        else FeatureCollection.fromFeature(Feature.fromGeometry(LineString.fromLngLats(route.map { it.geo() })))
    }

    private fun pushPlaces() = set("places") { places.toFc() }
    private fun pushSelected() = set("selected") { listOfNotNull(selected).toFc() }
    private fun pushMe() = set("me") { listOfNotNull(me).toFc() }
    private fun pushArea() = set("area") {
        val a = area ?: return@set FeatureCollection.fromFeatures(emptyList<Feature>())
        val ring = circlePoints(a.point, a.radiusMeters.toDouble()).map { it.geo() }
        FeatureCollection.fromFeature(Feature.fromGeometry(Polygon.fromLngLats(listOf(ring))))
    }

    fun moveTo(point: LatLng, zoom: Double = 14.5) {
        lastMove = point to zoom
        camera { it.animateCamera(CameraUpdateFactory.newLatLngZoom(point.ml(), zoom), 600) }
    }

    fun fit(points: List<LatLng>, top: Int, bottom: Int, side: Int) = camera { m ->
        if (points.size < 2) return@camera
        val bounds = LatLngBounds.Builder().includes(points.map { it.ml() }).build()
        m.animateCamera(CameraUpdateFactory.newLatLngBounds(bounds, side, top, side, bottom), 700)
    }

    /** Driving camera: close, tilted, heading-up, puck low on screen. */
    fun follow(point: LatLng, heading: Float?, bottomPadding: Int) = camera { m ->
        m.setPadding(0, 0, 0, bottomPadding)
        val pos = CameraPosition.Builder()
            .target(point.ml())
            .zoom(17.0)
            .tilt(50.0)
            .bearing(heading?.toDouble() ?: m.cameraPosition.bearing)
            .build()
        m.animateCamera(CameraUpdateFactory.newCameraPosition(pos), 900)
    }

    fun resetCamera() = camera { m ->
        m.setPadding(0, 0, 0, 0)
        val p = m.cameraPosition
        m.animateCamera(CameraUpdateFactory.newCameraPosition(CameraPosition.Builder().target(p.target).zoom(p.zoom.coerceAtMost(15.0)).tilt(0.0).bearing(0.0).build()), 500)
    }

    private fun List<LatLng>.toFc() = FeatureCollection.fromFeatures(map { Feature.fromGeometry(it.geo()) })
    private fun LatLng.geo() = Point.fromLngLat(longitude, latitude)
    private fun LatLng.ml() = MLatLng(latitude, longitude)
}

private fun loadStyle(context: Context) = context.assets.open("map_style.json").bufferedReader().use { it.readText() }

private fun addOverlays(style: Style) {
    listOf("area", "route", "places", "selected", "me").forEach { style.addSource(GeoJsonSource(it)) }
    style.addLayer(
        FillLayer("area-fill", "area").withProperties(
            PropertyFactory.fillColor("#F8F8F8"), PropertyFactory.fillOpacity(0.08f)
        )
    )
    style.addLayer(
        LineLayer("area-edge", "area").withProperties(
            PropertyFactory.lineColor("#F8F8F8"), PropertyFactory.lineWidth(1.5f),
            PropertyFactory.lineOpacity(0.7f), PropertyFactory.lineDasharray(arrayOf(3f, 3f))
        )
    )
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
}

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
    var attempt by remember { mutableIntStateOf(0) }
    var state by remember { mutableStateOf(StyleState()) }
    // Null when the native map library can't load (some phones, and JVM tests).
    val mapView = remember(attempt) {
        runCatching {
            MapLibre.getInstance(context)
            // TextureView so the map is captured by the liquid-glass backdrop like any other content.
            MapView(context, MapLibreMapOptions.createFromAttributes(context).textureMode(true)).apply { onCreate(null) }
        }.getOrElse { android.util.Log.w("MapCanvas", "Map view unavailable", it); null }
    }
    var mapLibre by remember(mapView) { mutableStateOf<MapLibreMap?>(null) }
    // True once the current stage's style is in place; earlier callbacks belong to the previous one.
    val applied = remember(mapView) { booleanArrayOf(false) }
    val stage = if (mapView == null) MapStage.FAILED else state.stage
    LaunchedEffect(stage) { controller.stage = stage }

    LaunchedEffect(mapView) {
        mapView ?: return@LaunchedEffect
        mapView.addOnDidFailLoadingMapListener { error ->
            android.util.Log.w("MapCanvas", "Map load failed: $error")
            if (applied[0]) state = nextStyle(state, StyleEvent.LOAD_FAILED)
        }
        mapView.addOnDidFinishRenderingMapListener { fully ->
            if (applied[0] && fully) state = nextStyle(state, StyleEvent.RENDERED)
        }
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
            mapLibre = map
        }
    }

    LaunchedEffect(mapLibre, state.stage) {
        val map = mapLibre ?: return@LaunchedEffect
        if (state.stage == MapStage.FAILED) return@LaunchedEffect
        applied[0] = false
        controller.detach()
        val json = if (state.stage == MapStage.VECTOR) loadStyle(context) else RASTER_STYLE
        map.setStyle(Style.Builder().fromJson(json)) { style ->
            addOverlays(style)
            applied[0] = true
            controller.ready(map, style)
        }
    }

    // The clock only runs while the map is on screen: nothing renders in the background.
    LaunchedEffect(mapView, state.stage, state.rendered) {
        if (mapView == null || state.rendered || state.stage == MapStage.FAILED) return@LaunchedEffect
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            delay(STYLE_TIMEOUT_MS)
            state = nextStyle(state, StyleEvent.TIMED_OUT)
        }
    }

    DisposableEffect(lifecycle, mapView) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_START -> mapView?.onStart()
                Lifecycle.Event.ON_RESUME -> mapView?.onResume()
                Lifecycle.Event.ON_PAUSE -> mapView?.onPause()
                Lifecycle.Event.ON_STOP -> mapView?.onStop()
                else -> Unit
            }
        }
        // Adding the observer replays ON_START/ON_RESUME for an already resumed screen.
        lifecycle.addObserver(observer)
        onDispose {
            lifecycle.removeObserver(observer)
            controller.detach()
            mapView?.onPause()
            mapView?.onStop()
            mapView?.onDestroy()
        }
    }

    Box(modifier) {
        if (mapView != null) androidx.compose.runtime.key(mapView) { AndroidView({ mapView }, Modifier.fillMaxSize()) }
        if (stage == MapStage.FAILED) {
            MapFailed(Modifier.align(Alignment.Center)) {
                state = nextStyle(state, StyleEvent.RETRY)
                if (mapView == null) attempt++
            }
        }
    }
}

@Composable
internal fun MapFailed(modifier: Modifier = Modifier, onRetry: () -> Unit) {
    Column(
        modifier.padding(Space.xxl).background(TimelyColors.Solid, RoundedCornerShape(Radii.Card)).padding(Space.l),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(Space.m)
    ) {
        Text("Map couldn't load", style = TimelyType.BodyStrong, color = TimelyColors.TextPrimary)
        SecondaryButton("Retry", onRetry)
    }
}
