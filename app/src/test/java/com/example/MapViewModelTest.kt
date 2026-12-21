package com.example

import android.app.Application
import android.content.Intent
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.AppDatabase
import com.example.data.local.AppSettingsEntity
import com.example.data.remote.LatLng
import com.example.data.remote.ResolvedLocation
import com.example.data.remote.RouteSummary
import com.example.data.repository.PlannerRepository
import com.example.domain.location.ApproximateArea
import com.example.domain.location.Fix
import com.example.domain.location.LocationSource
import com.example.domain.location.LocationStatus
import com.example.domain.notifications.AppNotifications
import com.example.domain.travel.TravelMode
import com.example.ui.theme.TimelyTheme
import com.example.ui.viewmodel.FocusViewModel
import com.example.ui.viewmodel.MapViewModel
import com.example.ui.viewmodel.Place
import com.example.ui.viewmodel.PlannerViewModel
import com.example.ui.viewmodel.Tab
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withContext
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import uniffi.ferrostar.BoundingBox
import uniffi.ferrostar.GeographicCoordinate
import uniffi.ferrostar.Route

private val here = LatLng(51.50, -0.12)
private val there = LatLng(51.52, -0.10)
private val studio = Place("North Studio", "North Studio, 1 High Street, London", there)

private fun fix(point: LatLng = here, ageMillis: Long = 0) = Fix(point, System.currentTimeMillis() - ageMillis, 10f)

private fun route() = Route(
    listOf(GeographicCoordinate(here.latitude, here.longitude), GeographicCoordinate(there.latitude, there.longitude)),
    BoundingBox(GeographicCoordinate(here.latitude, here.longitude), GeographicCoordinate(there.latitude, there.longitude)),
    2500.0, emptyList(), emptyList()
)

private class FakeLocation : LocationSource {
    var permitted = true
    var precise = true
    var enabled = true
    var answer: Fix? = fix()
    /** When set, current() waits for it. */
    var gate: CompletableDeferred<Fix?>? = null
    var area: ApproximateArea? = null
    var areaAsks = 0
    val stream = MutableSharedFlow<Fix>()

    override fun hasAny() = permitted
    override fun hasPrecise() = permitted && precise
    override fun isEnabled() = enabled
    override suspend fun current(): Fix? = gate?.await() ?: if (permitted) answer else null
    override fun updates(): Flow<Fix> = stream
    override suspend fun approximateArea(): ApproximateArea? {
        areaAsks++
        return area
    }
}

private class Fakes(val app: Application = ApplicationProvider.getApplicationContext()) {
    val db = Room.inMemoryDatabaseBuilder(app, AppDatabase::class.java)
        .allowMainThreadQueries().setQueryExecutor { it.run() }.setTransactionExecutor { it.run() }.build()
    val repo = PlannerRepository(db, app, offlineTravel())
    val location = FakeLocation()
    var search: suspend (String) -> List<ResolvedLocation> = { emptyList() }
    var routes: suspend () -> List<Route> = { listOf(route()) }
    var estimate: RouteSummary? = null
    var lastMode: TravelMode? = null

    fun viewModel() = MapViewModel(
        app, repo, location,
        search = { q, _ -> search(q) },
        reverse = { null },
        fetchRoutes = { _, _, mode -> lastMode = mode; routes() },
        summary = { _, _, _, mode -> estimate?.copy(mode = mode) }
    )
}

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class MapViewModelTest {

    private val dispatcher = StandardTestDispatcher()
    private lateinit var f: Fakes

    @Before fun setUp() {
        Dispatchers.setMain(dispatcher)
        f = Fakes()
    }

    @After fun tearDown() {
        Dispatchers.resetMain()
    }

    private fun mapTest(body: suspend TestScope.(MapViewModel) -> Unit) = runTest(dispatcher) {
        val map = f.viewModel()
        try {
            body(map)
        } finally {
            // Guidance keeps a watchdog running; the test can't finish while it does.
            map.endNavigation()
            map.onMapClosed()
        }
    }

    // --- Status and position ---

    @Test fun `first open centres on the user once`() = mapTest { map ->
        map.onMapOpened()
        advanceUntilIdle()
        assertEquals(LocationStatus.READY, map.ui.value.locationStatus)
        assertEquals(here, map.ui.value.centerRequest?.point)
        assertEquals(14.5, map.ui.value.centerRequest!!.zoom, 0.0)

        map.consumeCenter()
        f.location.stream.emit(fix(there))
        advanceUntilIdle()
        assertEquals(there, map.ui.value.fix?.point)
        assertNull("following fixes must not move the camera", map.ui.value.centerRequest)

        map.onMapClosed()
        map.onMapOpened()
        advanceUntilIdle()
        assertNull("reopening must not jump again", map.ui.value.centerRequest)
    }

    @Test fun `updates run only while the map is open`() = mapTest { map ->
        map.onMapOpened()
        map.onMapOpened()
        advanceUntilIdle()
        assertEquals(1, f.location.stream.subscriptionCount.value)
        map.onMapClosed()
        advanceUntilIdle()
        assertEquals(0, f.location.stream.subscriptionCount.value)
    }

    @Test fun `every blocked state is reported`() = mapTest { map ->
        f.location.permitted = false
        map.onMapOpened()
        advanceUntilIdle()
        assertEquals(LocationStatus.NO_PERMISSION, map.ui.value.locationStatus)

        map.onPermissionResult(granted = false, canAskAgain = true)
        assertEquals(LocationStatus.NO_PERMISSION, map.ui.value.locationStatus)
        map.onPermissionResult(granted = false, canAskAgain = false)
        assertEquals(LocationStatus.PERMANENTLY_DENIED, map.ui.value.locationStatus)

        // Granted from Settings, then back to the app.
        f.location.permitted = true
        f.location.enabled = false
        map.onMapOpened()
        advanceUntilIdle()
        assertEquals(LocationStatus.LOCATION_OFF, map.ui.value.locationStatus)

        f.location.enabled = true
        f.location.precise = false
        map.onMapOpened()
        advanceUntilIdle()
        assertEquals(LocationStatus.APPROXIMATE_ONLY, map.ui.value.locationStatus)

        // The permanent denial was forgotten once permission was held.
        f.location.permitted = false
        map.onMapOpened()
        assertEquals(LocationStatus.NO_PERMISSION, map.ui.value.locationStatus)
    }

    @Test fun `granting permission locates`() = mapTest { map ->
        f.location.permitted = false
        map.onMapOpened()
        advanceUntilIdle()
        f.location.permitted = true
        map.onPermissionResult(granted = true, canAskAgain = true)
        advanceUntilIdle()
        assertEquals(LocationStatus.READY, map.ui.value.locationStatus)
        assertEquals(here, map.ui.value.centerRequest?.point)
        assertEquals(1, f.location.stream.subscriptionCount.value)
    }

    @Test fun `locate waits for the new fix before moving`() = mapTest { map ->
        map.onMapOpened()
        advanceUntilIdle()
        map.consumeCenter()

        val gate = CompletableDeferred<Fix?>()
        f.location.gate = gate
        map.locate()
        advanceUntilIdle()
        assertEquals(LocationStatus.LOCATING, map.ui.value.locationStatus)
        assertNull("no move to the old fix", map.ui.value.centerRequest)

        gate.complete(fix(there))
        advanceUntilIdle()
        assertEquals(there, map.ui.value.centerRequest?.point)
        assertEquals(LocationStatus.READY, map.ui.value.locationStatus)
    }

    @Test fun `a failed locate keeps the old fix but says it timed out`() = mapTest { map ->
        map.onMapOpened()
        advanceUntilIdle()
        map.consumeCenter()
        f.location.answer = null
        map.locate()
        advanceUntilIdle()
        assertEquals(here, map.ui.value.centerRequest?.point)
        assertEquals(LocationStatus.TIMED_OUT, map.ui.value.locationStatus)

        f.location.stream.emit(fix(there))
        advanceUntilIdle()
        assertEquals(LocationStatus.READY, map.ui.value.locationStatus)
    }

    @Test fun `only an old position is not called ready`() = mapTest { map ->
        f.location.answer = fix(ageMillis = 3 * 60 * 60_000L)
        map.onMapOpened()
        advanceUntilIdle()
        assertEquals(here, map.ui.value.fix?.point)
        assertEquals(LocationStatus.TIMED_OUT, map.ui.value.locationStatus)
    }

    @Test fun `with no fix the approximate area is shown and nothing more`() = mapTest { map ->
        f.location.answer = null
        f.location.area = ApproximateArea(there, 25_000f)
        map.onMapOpened()
        advanceUntilIdle()
        assertEquals(LocationStatus.APPROXIMATE_AREA, map.ui.value.locationStatus)
        assertEquals(there, map.ui.value.area?.point)
        assertEquals(11.0, map.ui.value.centerRequest!!.zoom, 0.0)
        assertNull(map.ui.value.fix)
        assertEquals(1, f.location.areaAsks)

        // Never an origin for a route.
        map.preview(studio)
        advanceUntilIdle()
        assertNull(f.lastMode)
        assertNull(map.ui.value.fix)
        assertNotNull(map.ui.value.preview?.error)
        map.closePreview()

        // A real fix replaces it.
        f.location.stream.emit(fix(here))
        advanceUntilIdle()
        assertNull(map.ui.value.area)
        assertEquals(LocationStatus.READY, map.ui.value.locationStatus)
    }

    // --- Search ---

    @Test fun `search reports nothing found, survives a failure and retries`() = mapTest { map ->
        f.search = { error("offline") }
        map.setQuery("studio")
        advanceUntilIdle()
        assertTrue(map.ui.value.noResults)
        assertEquals(false, map.ui.value.searching)

        f.search = { listOf(ResolvedLocation(it, studio.address, there.latitude, there.longitude)) }
        map.retrySearch()
        advanceUntilIdle()
        assertEquals(listOf(studio), map.ui.value.results)
        assertEquals(false, map.ui.value.noResults)
    }

    @Test fun `a late answer to an older search is ignored`() = mapTest { map ->
        f.search = { q ->
            // A provider that ignores cancellation.
            if (q == "old") withContext(NonCancellable) { delay(5_000) }
            listOf(ResolvedLocation(q, "$q place, London", 1.0, 1.0))
        }
        map.setQuery("old")
        advanceTimeBy(400)
        map.setQuery("new")
        advanceUntilIdle()
        assertEquals(listOf("new place"), map.ui.value.results.map { it.name })
    }

    @Test fun `long press with no address drops a pin`() = mapTest { map ->
        map.selectPoint(there)
        advanceUntilIdle()
        assertEquals("Dropped pin", map.ui.value.selected?.name)
    }

    // --- Route preview and navigation ---

    @Test fun `no origin error names the reason`() = mapTest { map ->
        fun errorNow(): String {
            map.preview(studio)
            advanceUntilIdle()
            return map.ui.value.preview!!.error!!
        }
        f.location.answer = null
        f.location.permitted = false
        assertTrue(errorNow().startsWith("Allow location"))
        f.location.permitted = true
        f.location.enabled = false
        assertTrue(errorNow().startsWith("Turn Location on"))
        f.location.enabled = true
        assertTrue(errorNow().startsWith("Couldn't find where you are"))
    }

    @Test fun `route failure shows an estimate and can be retried`() = mapTest { map ->
        f.routes = { error("server down") }
        f.estimate = RouteSummary(720.0, 5300.0, TravelMode.DRIVING)
        map.preview(studio, TravelMode.WALKING)
        advanceUntilIdle()
        var preview = map.ui.value.preview!!
        assertEquals("Couldn't get a route. Check your connection.", preview.error)
        assertEquals(TravelMode.WALKING, preview.estimate?.mode)
        assertEquals(false, preview.loading)

        f.routes = { listOf(route()) }
        map.retryRoute()
        advanceUntilIdle()
        preview = map.ui.value.preview!!
        assertNull(preview.error)
        assertNull(preview.estimate)
        assertEquals(1, preview.routes.size)
        assertEquals(TravelMode.WALKING, preview.mode)
    }

    @Test fun `a missing native engine is visible and retryable`() = mapTest { map ->
        f.routes = { listOf(route()) }
        map.preview(studio)
        advanceUntilIdle()
        // No startEngine: the real Ferrostar core, whose native library can't load here.
        map.startNavigation()
        advanceUntilIdle()
        assertNull(map.ui.value.guidance)
        assertEquals("Navigation couldn't start. Try again.", map.ui.value.preview?.startError)

        map.startEngine = {}
        map.startNavigation()
        runCurrent()
        assertEquals("North Studio", map.ui.value.guidance?.destinationName)
        assertNull(map.ui.value.preview?.startError)
    }

    @Test fun `the leave alert stays until navigation has started`() = mapTest { map ->
        val manager = f.app.getSystemService(android.app.NotificationManager::class.java)
        val id = AppNotifications.travelNotificationId("task-1")
        manager.notify(id, android.app.Notification.Builder(f.app, "x").setSmallIcon(android.R.drawable.ic_dialog_map).build())

        f.location.precise = false
        map.preview(studio, targetKey = "task-1", startWhenReady = true)
        advanceUntilIdle()
        assertTrue(map.ui.value.preview!!.startError!!.contains("precise"))
        assertNotNull(org.robolectric.Shadows.shadowOf(manager).getNotification(id))

        f.location.precise = true
        map.startEngine = { throw SecurityException("provider") }
        map.startNavigation()
        assertNotNull(map.ui.value.preview?.startError)
        assertNotNull(org.robolectric.Shadows.shadowOf(manager).getNotification(id))

        map.startEngine = {}
        map.startNavigation()
        runCurrent()
        assertNotNull(map.ui.value.guidance)
        assertNull(org.robolectric.Shadows.shadowOf(manager).getNotification(id))
    }

    @Test fun `closing the preview drops a late reply`() = mapTest { map ->
        f.routes = { withContext(NonCancellable) { delay(1_000) }; listOf(route()) }
        map.startEngine = {}
        map.preview(studio, startWhenReady = true)
        runCurrent()
        map.closePreview()
        advanceUntilIdle()
        assertNull(map.ui.value.preview)
        assertNull(map.ui.value.guidance)
    }

    @Test fun `a second request for the same trip does not restart it`() = mapTest { map ->
        var starts = 0
        map.startEngine = { starts++ }
        map.preview(studio, startWhenReady = true)
        runCurrent()
        map.minimize(true)
        map.preview(studio, startWhenReady = true)
        runCurrent()
        assertEquals(1, starts)
        assertEquals(false, map.ui.value.minimized)

        val elsewhere = Place("Gym", "Gym, London", LatLng(51.6, -0.2))
        map.preview(elsewhere, startWhenReady = true)
        runCurrent()
        assertEquals(2, starts)
        assertEquals("Gym", map.ui.value.guidance?.destinationName)
    }

    @Test fun `zero coordinates are not a destination`() = mapTest { map ->
        map.preview(Place("x", "x", LatLng(0.0, 0.0)))
        advanceUntilIdle()
        assertNull(map.ui.value.preview)
    }

    // --- Intents ---

    @Test fun `notification intent becomes a navigate request`() {
        val intent = Intent()
            .putExtra(AppNotifications.EXTRA_ACTION, AppNotifications.ACTION_NAVIGATE)
            .putExtra(AppNotifications.EXTRA_LAT, there.latitude)
            .putExtra(AppNotifications.EXTRA_LON, there.longitude)
            .putExtra(AppNotifications.EXTRA_NAME, "North Studio")
            .putExtra(AppNotifications.EXTRA_MODE, "WALKING")
            .putExtra(AppNotifications.EXTRA_START_NOW, true)
        val request = navigateRequestFrom(intent)!!
        assertEquals("North Studio", request.name)
        assertEquals("WALKING", request.mode)
        assertTrue(request.startNow)
        assertNotEquals(request.id, navigateRequestFrom(intent)!!.id)

        assertNull(navigateRequestFrom(Intent()))
        assertNull(navigateRequestFrom(Intent().putExtra(AppNotifications.EXTRA_ACTION, AppNotifications.ACTION_NAVIGATE)))
    }

    @Test fun `settings intents`() {
        val app = appSettingsIntent(f.app)
        assertEquals(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, app.action)
        assertEquals("package:${f.app.packageName}", app.dataString)
        assertEquals(Settings.ACTION_LOCATION_SOURCE_SETTINGS, locationSettingsIntent().action)
    }
}

/** Back, the dock and a minimised trip, in the real app shell. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w412dp-h892dp-xxhdpi")
class MapBackHandlingTest {

    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    private lateinit var f: Fakes
    private lateinit var planner: PlannerViewModel
    private lateinit var map: MapViewModel

    @Before fun setUp() {
        com.example.ui.components.LiquidGlassConfig.shaders = false
        f = Fakes()
        // Already offered today, or the kickoff or wrap-up sheet opens over Today and takes the back press.
        val today = com.example.domain.time.Dates.today()
        runBlocking {
            f.repo.saveSettings(
                AppSettingsEntity(onboardingCompleted = true, lastKickoffPromptDate = today, lastWrapupPromptDate = today)
            )
        }
        planner = PlannerViewModel(f.app, f.repo)
        map = f.viewModel()
        map.startEngine = {}
        val focus = FocusViewModel(f.repo)
        compose.setContent {
            TimelyTheme {
                CompositionLocalProvider(LocalPermissions provides Permissions({}, {}, {}, {})) {
                    TimelyApp(planner, focus, map)
                }
            }
        }
    }

    private fun back() {
        compose.runOnUiThread { compose.activity.onBackPressedDispatcher.onBackPressed() }
        compose.waitForIdle()
    }

    @Test fun `back closes the preview, then returns to Today`() {
        compose.runOnUiThread { planner.setTab(Tab.MAP); map.preview(studio) }
        compose.waitForIdle()
        assertNotNull(map.ui.value.preview)
        back()
        assertNull(map.ui.value.preview)
        assertEquals(Tab.MAP, planner.chrome.value.tab)
        back()
        assertEquals(Tab.TODAY, planner.chrome.value.tab)
    }

    @Test fun `back during navigation minimises and the Map tab brings it back`() {
        compose.runOnUiThread { planner.setTab(Tab.MAP); map.preview(studio, startWhenReady = true) }
        compose.waitForIdle()
        assertNotNull(map.ui.value.guidance)

        back()
        assertNotNull("back must not end the trip", map.ui.value.guidance)
        assertTrue(map.ui.value.minimized)
        assertEquals(Tab.TODAY, planner.chrome.value.tab)
        compose.onNodeWithText("Map").assertIsDisplayed()

        compose.runOnUiThread { planner.setTab(Tab.MAP) }
        compose.waitForIdle()
        assertEquals(false, map.ui.value.minimized)
        compose.runOnUiThread { map.endNavigation() }
    }

    @Test fun `a navigate request opens the preview`() {
        compose.runOnUiThread {
            planner.requestNavigate(com.example.ui.viewmodel.NavigateRequest(there.latitude, there.longitude, "North Studio"))
        }
        compose.waitForIdle()
        assertEquals(Tab.MAP, planner.chrome.value.tab)
        assertEquals("North Studio", map.ui.value.preview?.destination?.name)
        assertNull(planner.chrome.value.navigate)
        compose.onNodeWithText("To North Studio").assertIsDisplayed()
    }
}
