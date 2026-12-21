package com.example

import android.app.Application
import android.os.Looper
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.collectAsState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.ComposeContentTestRule
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.AppDatabase
import com.example.data.local.SavedPlaceEntity
import com.example.data.remote.LatLng
import com.example.data.remote.ResolvedLocation
import com.example.data.remote.RouteSummary
import com.example.data.repository.PlannerRepository
import com.example.domain.location.ApproximateArea
import com.example.domain.location.Fix
import com.example.domain.location.LocationSource
import com.example.domain.location.LocationStatus
import com.example.domain.travel.TravelMode
import com.example.ui.components.BottomDock
import com.example.ui.components.LocalBackdrop
import com.example.ui.components.backdropSource
import com.example.ui.components.rememberBackdrop
import com.example.ui.map.MapController
import com.example.ui.map.MapScreen
import com.example.ui.map.MapStage
import com.example.ui.map.StyleEvent
import com.example.ui.map.StyleState
import com.example.ui.map.circlePoints
import com.example.ui.map.nextStyle
import com.example.ui.theme.TimelyColors
import com.example.ui.theme.TimelyTheme
import com.example.ui.viewmodel.MapViewModel
import com.example.ui.viewmodel.Place
import com.example.ui.viewmodel.PlannerViewModel
import com.example.ui.viewmodel.Tab
import com.github.takahirom.roborazzi.captureRoboImage
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import uniffi.ferrostar.BoundingBox
import uniffi.ferrostar.GeographicCoordinate
import uniffi.ferrostar.Route
import java.time.Duration

private val mapHere = LatLng(51.50, -0.12)
private val mapThere = LatLng(51.52, -0.10)
private const val STUDIO_ADDRESS = "North Studio, 1 High Street, London"

private fun mapFix(point: LatLng = mapHere) = Fix(point, System.currentTimeMillis(), 10f)

private fun mapRoute(meters: Double = 2500.0): Route {
    val a = GeographicCoordinate(mapHere.latitude, mapHere.longitude)
    val b = GeographicCoordinate(mapThere.latitude, mapThere.longitude)
    return Route(listOf(a, b), BoundingBox(a, b), meters, emptyList(), emptyList())
}

internal class MapUiFakeLocation : LocationSource {
    var permitted = true
    var precise = true
    var enabled = true
    var answer: Fix? = mapFix()
    var gate: CompletableDeferred<Fix?>? = null
    var area: ApproximateArea? = null
    val stream = MutableSharedFlow<Fix>()

    override fun hasAny() = permitted
    override fun hasPrecise() = permitted && precise
    override fun isEnabled() = enabled
    override suspend fun current(): Fix? = gate?.await() ?: answer
    override fun updates(): Flow<Fix> = stream
    override suspend fun approximateArea(): ApproximateArea? = area
}

/** The real MapScreen and view model over fakes; the MapLibre view is swapped for [canvas]. */
internal class MapHarness(private val compose: ComposeContentTestRule) {
    val app: Application = ApplicationProvider.getApplicationContext()
    val db = Room.inMemoryDatabaseBuilder(app, AppDatabase::class.java)
        .allowMainThreadQueries().setQueryExecutor { it.run() }.setTransactionExecutor { it.run() }.build()
    val repo = PlannerRepository(db, app, offlineTravel())
    val location = MapUiFakeLocation()
    var found: List<ResolvedLocation> = emptyList()
    var routes: List<Route> = listOf(mapRoute())
    var estimate: RouteSummary? = null
    val modes = mutableListOf<TravelMode>()
    var searches = 0
    val asked = mutableListOf<String>()
    var controller: MapController? = null
    var longPress: (LatLng) -> Unit = {}
    var shown by mutableStateOf(true)

    val map by lazy {
        MapViewModel(
            app, repo, location,
            search = { _, _ -> searches++; found },
            reverse = { ResolvedLocation("", "5 Elm Road, London", it.latitude, it.longitude) },
            fetchRoutes = { _, _, mode -> modes += mode; routes },
            summary = { _, _, _, mode -> estimate?.copy(mode = mode) }
        )
    }
    val planner by lazy { PlannerViewModel(app, repo) }

    fun close() {
        runBlocking { repo.seeding.join() }
        db.close()
    }

    fun show(realCanvas: Boolean = false, dock: Boolean = false) {
        com.example.ui.components.LiquidGlassConfig.shaders = false
        val permissions = Permissions(
            notifications = {}, calendar = {},
            location = { asked += "location" }, backgroundLocation = {},
            openAppSettings = { asked += "app settings" },
            openLocationSettings = { asked += "location settings" }
        )
        compose.setContent {
            TimelyTheme {
                CompositionLocalProvider(LocalPermissions provides permissions) {
                    val backdrop = rememberBackdrop()
                    Box(Modifier.fillMaxSize().background(TimelyColors.Canvas)) {
                        if (shown) {
                            if (realCanvas) MapScreen(planner, map)
                            else MapScreen(planner, map) { c, m, onLong ->
                                controller = c
                                longPress = onLong
                                StandInMap(m)
                            }
                        }
                        val ui by map.ui.collectAsState()
                        if (dock && ui.preview == null) {
                            CompositionLocalProvider(LocalBackdrop provides backdrop) {
                                BottomDock(Tab.MAP, {}, Modifier.align(Alignment.BottomCenter))
                            }
                        }
                    }
                }
            }
        }
        settle()
        asked.clear()
    }

    /** Lets view-model delays and flows run, then lets Compose catch up. */
    fun settle() {
        repeat(3) {
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(400))
            compose.waitForIdle()
        }
    }
}

/** A dark grid: enough to judge the panels against, with no claim to be the real map. */
@Composable
private fun StandInMap(modifier: Modifier) {
    Canvas(modifier.background(Color(0xFF0B0B0B))) {
        val step = size.width / 5
        var x = step / 2
        while (x < size.width) { drawLine(Color(0xFF262626), Offset(x, 0f), Offset(x, size.height), 10f); x += step }
        var y = step / 2
        while (y < size.height) { drawLine(Color(0xFF262626), Offset(0f, y), Offset(size.width, y), 10f); y += step }
    }
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w412dp-h892dp-xhdpi")
class MapScreenInteractionTest {

    @get:Rule val compose = createComposeRule()
    private lateinit var h: MapHarness

    @Before fun setUp() { h = MapHarness(compose) }

    @After fun tearDown() = h.close()

    private fun click(text: String) {
        compose.onNodeWithText(text).performClick()
        h.settle()
    }

    private fun shows(text: String) = compose.onNodeWithText(text, substring = true).assertIsDisplayed()
    private fun gone(text: String) = compose.onNodeWithText(text, substring = true).assertDoesNotExist()

    // --- Every location state and its button ---

    @Test fun `no permission offers to allow location`() {
        h.location.permitted = false
        h.show()
        shows("Location isn't allowed")
        click("Allow location")
        assertEquals(listOf("location"), h.asked)
    }

    @Test fun `a permanent denial opens app settings`() {
        h.location.permitted = false
        h.show()
        h.map.onPermissionResult(granted = false, canAskAgain = false)
        h.settle()
        shows("Location is blocked for Timely")
        click("Open app settings")
        assertEquals(listOf("app settings"), h.asked)
    }

    @Test fun `approximate only asks for precise location`() {
        h.location.precise = false
        h.show()
        shows("only has your approximate location")
        click("Use precise location")
        assertEquals(listOf("location"), h.asked)
    }

    @Test fun `location switched off opens location settings`() {
        h.location.enabled = false
        h.show()
        shows("Location is switched off")
        click("Open Location settings")
        assertEquals(listOf("location settings"), h.asked)
    }

    @Test fun `a time out retries and then moves the camera`() {
        h.location.answer = null
        h.show()
        shows("Couldn't find your location")
        assertNull(h.controller!!.lastMove)
        h.location.answer = mapFix()
        click("Retry")
        gone("Couldn't find your location")
        assertEquals(mapHere, h.controller!!.lastMove?.first)
        assertEquals(mapHere, h.controller!!.me)
        assertNull("the request must be consumed", h.map.ui.value.centerRequest)
    }

    @Test fun `locating shows progress and no button`() {
        h.location.gate = CompletableDeferred()
        h.show()
        shows("Finding your location")
        gone("Retry")
    }

    @Test fun `an approximate area is labelled, drawn and never measured from`() = runBlocking<Unit> {
        h.repo.savePlace(SavedPlaceEntity(name = "Home", address = "18 Willow Lane", latitude = 51.5, longitude = -0.12))
        h.location.answer = null
        h.location.area = ApproximateArea(mapThere, 4000f)
        h.show()
        shows("rough guess from your internet connection")
        shows("Approximate area")
        assertEquals(h.location.area, h.controller!!.area)
        assertNull("an area is not a position", h.controller!!.me)
        shows("Home")
        gone(" km")
        gone(" m ")
        // A real fix removes the circle and its label.
        h.location.answer = mapFix()
        click("Retry")
        gone("Approximate area")
        assertNull(h.controller!!.area)
    }

    @Test fun `my location waits for the new fix before moving`() {
        h.show()
        val first = h.controller!!.lastMove
        assertEquals(mapHere, first?.first)
        val gate = CompletableDeferred<Fix?>()
        h.location.gate = gate
        compose.onNodeWithContentDescription("My location").performClick()
        h.settle()
        assertEquals("must not jump to the old position", first, h.controller!!.lastMove)
        gate.complete(mapFix(mapThere))
        h.settle()
        assertEquals(mapThere, h.controller!!.lastMove?.first)
    }

    @Test fun `later fixes move the dot and not the camera`() {
        h.show()
        val first = h.controller!!.lastMove
        runBlocking { h.location.stream.emit(mapFix(mapThere)) }
        h.settle()
        assertEquals(mapThere, h.controller!!.me)
        assertEquals(first, h.controller!!.lastMove)
    }

    @Test fun `leaving the screen stops location updates`() {
        h.show()
        assertEquals(1, h.location.stream.subscriptionCount.value)
        h.shown = false
        h.settle()
        assertEquals(0, h.location.stream.subscriptionCount.value)
    }

    // --- Search, pins, saving, routes ---

    @Test fun `search, pick, save, then directions in two modes`() {
        h.found = listOf(ResolvedLocation("north", STUDIO_ADDRESS, mapThere.latitude, mapThere.longitude))
        h.show()
        compose.onNodeWithText("Search places").performClick()
        compose.onNode(androidx.compose.ui.test.hasSetTextAction()).performTextInput("north")
        h.settle()
        click("North Studio")
        assertEquals(mapThere, h.controller!!.selected)
        click("Save")
        val saved = runBlocking { h.db.openHelper.readableDatabase.query("SELECT name, latitude FROM saved_places") }
        saved.use {
            assertTrue(it.moveToFirst())
            assertEquals("North Studio", it.getString(0))
            assertEquals(mapThere.latitude, it.getDouble(1), 1e-9)
        }
        click("Directions")
        shows("To North Studio")
        shows("fastest")
        assertEquals(2, h.controller!!.route.size)
        click(TravelMode.WALKING.label)
        assertEquals(listOf(TravelMode.DRIVING, TravelMode.WALKING), h.modes)
        compose.onNodeWithContentDescription("Close route").performClick()
        h.settle()
        gone("To North Studio")
    }

    @Test fun `long press drops a named pin`() {
        h.show()
        h.longPress(mapThere)
        h.settle()
        compose.onNodeWithText("5 Elm Road").assertIsDisplayed()
        shows("Directions")
        assertEquals(mapThere, h.controller!!.selected)
    }

    @Test fun `an empty search says so and can be retried`() {
        h.show()
        compose.onNode(androidx.compose.ui.test.hasSetTextAction()).performTextInput("zzzz")
        h.settle()
        shows("No places found")
        h.found = listOf(ResolvedLocation("zzzz", STUDIO_ADDRESS, mapThere.latitude, mapThere.longitude))
        click("Retry")
        assertEquals(2, h.searches)
        gone("No places found")
        shows("North Studio")
    }

    private fun previewStudio() {
        h.map.preview(Place("North Studio", STUDIO_ADDRESS, mapThere))
        h.settle()
    }

    @Test fun `a failed route shows the estimate and retries`() {
        h.routes = emptyList()
        h.estimate = RouteSummary(720.0, 5300.0, TravelMode.DRIVING)
        h.show()
        previewStudio()
        shows("Couldn't get a route")
        shows("5.3 km, turn-by-turn unavailable")
        shows("About 12")
        h.routes = listOf(mapRoute())
        click("Retry")
        gone("Couldn't get a route")
        shows("Start")
    }

    @Test fun `no permission on a route offers the fix and a retry`() {
        h.location.permitted = false
        h.location.answer = null
        h.show()
        previewStudio()
        shows("Allow location to get a route")
        click("Allow location")
        assertEquals(listOf("location"), h.asked)
        shows("Retry")
    }

    @Test fun `location off on a route offers location settings`() {
        h.location.enabled = false
        h.location.answer = null
        h.show()
        previewStudio()
        click("Open Location settings")
        assertEquals(listOf("location settings"), h.asked)
    }

    @Test fun `a failed start is shown and can be tried again`() {
        var attempts = 0
        h.show()
        h.map.startEngine = { if (++attempts == 1) throw IllegalStateException("no engine") }
        previewStudio()
        click("Start")
        shows("Navigation couldn't start")
        click("Try again")
        assertEquals(2, attempts)
        assertNotNull(h.map.ui.value.guidance)
        // Minimised guidance keeps a visible way back.
        h.map.minimize(true)
        h.settle()
        shows("Navigating")
        click("Return")
        assertEquals(false, h.map.ui.value.minimized)
        h.map.endNavigation()
    }

    // --- Basemap fallback ---

    @Test fun `the style chain goes vector, raster, failed and retry starts over`() {
        var s = StyleState()
        s = nextStyle(s, StyleEvent.LOAD_FAILED)
        assertEquals(StyleState(MapStage.RASTER), s)
        s = nextStyle(s, StyleEvent.TIMED_OUT)
        assertEquals(StyleState(MapStage.FAILED), s)
        assertEquals(s, nextStyle(s, StyleEvent.LOAD_FAILED))
        assertEquals(s, nextStyle(s, StyleEvent.RENDERED))
        assertEquals(StyleState(), nextStyle(s, StyleEvent.RETRY))
    }

    @Test fun `one missed tile after a good render changes nothing`() {
        for (start in listOf(StyleState(), StyleState(MapStage.RASTER))) {
            val drawn = nextStyle(start, StyleEvent.RENDERED)
            assertEquals(drawn, nextStyle(drawn, StyleEvent.LOAD_FAILED))
            assertEquals(drawn, nextStyle(drawn, StyleEvent.TIMED_OUT))
        }
    }

    @Test fun `the area circle is closed and the right size`() {
        val ring = circlePoints(mapHere, 1000.0)
        assertEquals(ring.first(), ring.last())
        ring.forEach {
            val d = com.example.domain.location.Locations.distanceMeters(mapHere, it)
            assertEquals(1000.0, d, 5.0)
        }
    }

    @Test fun `the raster fallback is labelled`() {
        h.show()
        h.controller!!.stage = MapStage.RASTER
        h.settle()
        shows("© OpenStreetMap contributors")
    }

    @Test fun `without the native map library the screen still works`() {
        h.location.enabled = false
        h.show(realCanvas = true)
        shows("Map couldn't load")
        shows("Location is switched off")
        click("Retry")
        shows("Map couldn't load")
    }
}

/** One class per screenshot: Robolectric's native canvas takes one Compose host per JVM. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w412dp-h892dp-xxhdpi")
abstract class MapStateScreenshot {
    @get:Rule val compose = createComposeRule()

    internal fun shoot(name: String, realCanvas: Boolean = false, setUp: MapHarness.() -> Unit = {}, after: MapHarness.() -> Unit = {}) {
        val h = MapHarness(compose)
        runBlocking {
            h.repo.savePlace(SavedPlaceEntity(name = "Home", address = "18 Willow Lane, London", latitude = 51.5, longitude = -0.12))
            h.repo.savePlace(SavedPlaceEntity(name = "North Studio", address = STUDIO_ADDRESS, latitude = 51.52, longitude = -0.10))
        }
        h.setUp()
        h.show(realCanvas = realCanvas, dock = true)
        h.after()
        h.settle()
        compose.onRoot().captureRoboImage("build/screenshots/c1_map_$name.png")
        h.close()
    }

    internal fun MapHarness.previewStudio() {
        map.preview(Place("North Studio", STUDIO_ADDRESS, mapThere))
        settle()
    }
}

class MapDeniedScreenshot : MapStateScreenshot() {
    @Test fun denied() = shoot("denied", setUp = { location.permitted = false }, after = { map.onPermissionResult(false, false) })
}

class MapLocationOffScreenshot : MapStateScreenshot() {
    @Test fun locationOff() = shoot("location_off", setUp = { location.enabled = false })
}

class MapApproximateScreenshot : MapStateScreenshot() {
    @Test fun approximateArea() = shoot("approximate_area", setUp = {
        location.answer = null
        location.area = ApproximateArea(mapThere, 4000f)
    })
}

class MapRouteErrorScreenshot : MapStateScreenshot() {
    @Test fun routeError() = shoot("route_error", setUp = {
        routes = emptyList()
        estimate = RouteSummary(720.0, 5300.0, TravelMode.DRIVING)
    }, after = { previewStudio() })
}

/** The tallest panel on a small phone: three routes and a failed start. */
@Config(sdk = [34], qualifiers = "w360dp-h640dp-xxhdpi")
class MapSmallScreenRoutesScreenshot : MapStateScreenshot() {
    @Test fun threeRoutes() = shoot("three_routes_small", setUp = {
        routes = listOf(mapRoute(2500.0), mapRoute(3100.0), mapRoute(3900.0))
        location.precise = false
    }, after = {
        previewStudio()
        map.startNavigation()
    })
}

class MapNoTilesScreenshot : MapStateScreenshot() {
    @Test fun noTiles() = shoot("no_tiles", realCanvas = true, setUp = { location.enabled = false })
}
