package com.example.ui.viewmodel

import android.app.Application
import android.util.Log
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.local.AppSettingsEntity
import com.example.data.remote.LatLng
import com.example.data.remote.OpenStreetMapGeocodingService
import com.example.data.remote.ResolvedLocation
import com.example.data.remote.RouteSummary
import com.example.data.remote.ValhallaClient
import com.example.domain.location.ApproximateArea
import com.example.domain.location.DeviceLocationSource
import com.example.domain.location.LocationSource
import com.example.domain.location.LocationStatus
import com.example.domain.location.locationStatus
import com.example.data.repository.PlannerRepository
import com.example.domain.location.Fix
import com.example.domain.navigation.Lane
import com.example.domain.navigation.LaneGuidance
import com.example.domain.notifications.LeaveAlertWorker
import com.example.domain.travel.TravelMode
import com.stadiamaps.ferrostar.core.FerrostarCore
import com.stadiamaps.ferrostar.core.http.OkHttpClientProvider.Companion.toOkHttpClientProvider
import com.stadiamaps.ferrostar.core.location.AndroidLocationProvider
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient
import uniffi.ferrostar.CourseFiltering
import uniffi.ferrostar.GeographicCoordinate
import uniffi.ferrostar.ManeuverModifier
import uniffi.ferrostar.ManeuverType
import uniffi.ferrostar.NavigationControllerConfig
import uniffi.ferrostar.Route
import uniffi.ferrostar.RouteDeviation
import uniffi.ferrostar.RouteDeviationTracking
import uniffi.ferrostar.TripState
import uniffi.ferrostar.UserLocation
import uniffi.ferrostar.Waypoint
import uniffi.ferrostar.WaypointAdvanceMode
import uniffi.ferrostar.WaypointKind
import uniffi.ferrostar.WellKnownRouteProvider
import uniffi.ferrostar.stepAdvanceDistanceEntryAndExit
import uniffi.ferrostar.stepAdvanceDistanceToEndOfStep
import java.time.Duration
import java.time.Instant

data class Place(val name: String, val address: String, val point: LatLng)

data class RoutePreview(
    val destination: Place,
    val mode: TravelMode,
    val loading: Boolean = true,
    val error: String? = null,
    val routes: List<Route> = emptyList(),
    val selected: Int = 0,
    val originIsLive: Boolean = true,
    val targetKey: String? = null,
    /** Time and distance from the routing server when turn-by-turn routes could not be fetched. */
    val estimate: RouteSummary? = null,
    /** Why the last tap on Start did nothing. */
    val startError: String? = null
) {
    val route: Route? get() = routes.getOrNull(selected)
}

/** What the active-navigation card shows. Derived from Ferrostar's trip state on every fix. */
data class GuidanceUi(
    val instruction: String = "",
    val street: String = "",
    val distanceToManeuverMeters: Double = 0.0,
    val maneuverType: ManeuverType? = null,
    val maneuverModifier: ManeuverModifier? = null,
    val lanes: List<Lane> = emptyList(),
    val speedKmh: Int? = null,
    val remainingSeconds: Double = 0.0,
    val remainingMeters: Double = 0.0,
    val position: LatLng? = null,
    val headingDegrees: Float? = null,
    val routeGeometry: List<LatLng> = emptyList(),
    val rerouting: Boolean = false,
    val gpsLost: Boolean = false,
    val arrived: Boolean = false,
    val destinationName: String = ""
)

data class MapUi(
    val query: String = "",
    val searching: Boolean = false,
    val results: List<Place> = emptyList(),
    val selected: Place? = null,
    val fix: Fix? = null,
    val preview: RoutePreview? = null,
    val guidance: GuidanceUi? = null,
    val minimized: Boolean = false,
    val locationStatus: LocationStatus = LocationStatus.LOCATING,
    /** A rough IP-based area, for drawing on the map only. Never an origin for anything. */
    val area: ApproximateArea? = null,
    /** Set when the camera should move; [MapViewModel.consumeCenter] clears it. */
    val centerRequest: CenterRequest? = null,
    /** The last finished search found nothing. */
    val noResults: Boolean = false
)

/** A one-shot request to move the map camera. */
data class CenterRequest(val point: LatLng, val zoom: Double, val id: Long)

class MapViewModel(
    application: Application,
    private val repository: PlannerRepository,
    private val location: LocationSource = DeviceLocationSource(application),
    private val search: suspend (String, LatLng?) -> List<ResolvedLocation> = { q, near -> OpenStreetMapGeocodingService.search(q, near) },
    private val reverse: suspend (LatLng) -> ResolvedLocation? = { OpenStreetMapGeocodingService.reverse(it) },
    /** Null means Ferrostar, which also supplies the turn-by-turn data. */
    private val fetchRoutes: (suspend (Fix, LatLng, TravelMode) -> List<Route>)? = null,
    private val summary: suspend (String, LatLng, LatLng, TravelMode) -> RouteSummary? = { url, a, b, m -> ValhallaClient.route(url, a, b, m) }
) : AndroidViewModel(application) {

    private val _ui = MutableStateFlow(MapUi())
    val ui: StateFlow<MapUi> = _ui.asStateFlow()

    private val http = OkHttpClient.Builder().callTimeout(Duration.ofSeconds(20)).build().toOkHttpClientProvider()
    private val locationProvider by lazy { AndroidLocationProvider(application) }
    private var core: FerrostarCore? = null
    private var routingUrl = AppSettingsEntity().routingServerUrl
    private var searchJob: Job? = null
    private var pointJob: Job? = null
    private var previewJob: Job? = null
    private var stateJob: Job? = null
    private var updatesJob: Job? = null
    private var locateJob: Job? = null
    private var areaJob: Job? = null
    private var lastFixAt = 0L
    private var startPending = false

    private var mapOpen = false
    private var permanentlyDenied = false
    private var openLocating = false
    private var userLocating = false
    /** The last attempt produced no new fix: whatever position is shown is old. */
    private var lastAttemptFailed = false
    private var centredOnFix = false
    private var areaAsked = false
    private var centerId = 0L

    /** Stands in for the native navigation engine in tests. */
    internal var startEngine: ((Route) -> Unit)? = null

    private fun config() = NavigationControllerConfig(
        WaypointAdvanceMode.WaypointWithinRange(100.0),
        stepAdvanceDistanceEntryAndExit(30u, 5u, 32u),
        stepAdvanceDistanceToEndOfStep(10u, 32u),
        RouteDeviationTracking.StaticThreshold(25u, 50.0),
        CourseFiltering.SNAP_TO_ROUTE
    )

    private suspend fun settings(): AppSettingsEntity = repository.getSettingsOnce()

    private fun buildCore(mode: TravelMode): FerrostarCore {
        val provider = WellKnownRouteProvider.Valhalla(ValhallaClient.routeUrl(routingUrl), mode.valhallaCosting, null)
        core?.stopNavigation()
        return FerrostarCore(
            wellKnownRouteProvider = provider,
            httpClient = http,
            locationProvider = locationProvider,
            navigationControllerConfig = config()
        ).also { core = it }
    }

    // --- Location ---

    private fun statusFor(u: MapUi): LocationStatus {
        val permitted = location.hasAny()
        val on = location.isEnabled()
        if (userLocating && permitted && on) return LocationStatus.LOCATING
        val status = locationStatus(
            permitted, location.hasPrecise(), permanentlyDenied, on,
            openLocating || userLocating, u.fix != null, u.area != null
        )
        return if (status == LocationStatus.READY && lastAttemptFailed) LocationStatus.TIMED_OUT else status
    }

    /** Applies [change] and re-derives the location status from the result. */
    private fun update(change: (MapUi) -> MapUi = { it }) =
        _ui.update { old -> change(old).let { it.copy(locationStatus = statusFor(it)) } }

    private fun idle() = _ui.value.let { it.selected == null && it.preview == null && it.guidance == null }

    private fun center(point: LatLng, zoom: Double) = update { it.copy(centerRequest = CenterRequest(point, zoom, ++centerId)) }

    fun consumeCenter() = _ui.update { it.copy(centerRequest = null) }

    private fun isRecent(fix: Fix) = System.currentTimeMillis() - fix.timeMillis <= RECENT_MILLIS

    /** Takes a real fix unless a newer one is already held. */
    private fun accept(fix: Fix) {
        if (isRecent(fix)) {
            lastAttemptFailed = false
            openLocating = false
        }
        update { if (fix.timeMillis >= (it.fix?.timeMillis ?: Long.MIN_VALUE)) it.copy(fix = fix, area = null) else it }
    }

    private fun centreOnFirstFix() {
        val fix = _ui.value.fix ?: return
        if (centredOnFix) return
        centredOnFix = true
        if (idle()) center(fix.point, FIRST_ZOOM)
    }

    /** A current fix, or null. A location provider that throws counts as no fix. */
    private suspend fun currentFix(): Fix? = guarded { location.current() }

    private suspend fun <T> guarded(block: suspend () -> T?): T? = try {
        block()
    } catch (e: CancellationException) {
        throw e
    } catch (e: Throwable) {
        Log.w(TAG, "Call failed", e)
        null
    }

    /** The map is visible: follow the position until [onMapClosed]. Safe to call repeatedly. */
    fun onMapOpened() {
        mapOpen = true
        if (location.hasAny()) permanentlyDenied = false
        if (!location.hasAny() || !location.isEnabled()) {
            updatesJob?.cancel()
            openLocating = false
            update()
            askArea(recenter = false)
            return
        }
        if (updatesJob?.isActive == true) {
            update()
            return
        }
        openLocating = true
        update()
        updatesJob = viewModelScope.launch {
            launch {
                guarded {
                    location.updates().collect {
                        accept(it)
                        centreOnFirstFix()
                    }
                }
            }
            val fix = currentFix()
            openLocating = false
            if (fix != null) accept(fix)
            // Only an old position (or none) came back: say so.
            val held = _ui.value.fix
            lastAttemptFailed = held == null || !isRecent(held)
            update()
            centreOnFirstFix()
            if (held == null) askArea(recenter = false)
        }
    }

    fun onMapClosed() {
        mapOpen = false
        updatesJob?.cancel()
        areaJob?.cancel()
        areaAsked = false
        openLocating = false
        update()
    }

    /** My location / Retry: waits for a new fix, then asks the camera to go there. */
    fun locate() {
        if (!location.hasAny() || !location.isEnabled()) {
            update()
            askArea(recenter = true)
            return
        }
        if (locateJob?.isActive == true) return
        userLocating = true
        update()
        val started = System.currentTimeMillis()
        locateJob = viewModelScope.launch {
            val fix = currentFix()
            userLocating = false
            if (fix != null) accept(fix)
            val held = _ui.value.fix
            // Success is a recent answer, or a position that arrived while we waited.
            lastAttemptFailed = (fix == null || !isRecent(fix)) && (held == null || held.timeMillis < started)
            update()
            if (held != null) {
                centredOnFix = true
                center(held.point, LOCATE_ZOOM)
            } else {
                askArea(recenter = true)
            }
            // Location may have been switched on since the map opened.
            if (mapOpen) onMapOpened()
        }
    }

    /** The IP-based area, only while there is no real fix at all. */
    private fun askArea(recenter: Boolean) {
        if (_ui.value.fix != null) return
        _ui.value.area?.let {
            if (recenter) center(it.point, AREA_ZOOM)
            return
        }
        if (areaJob?.isActive == true || (areaAsked && !recenter)) return
        areaAsked = true
        areaJob = viewModelScope.launch {
            val area = guarded { location.approximateArea() } ?: return@launch
            if (_ui.value.fix != null) return@launch
            update { it.copy(area = area) }
            if (recenter || idle()) center(area.point, AREA_ZOOM)
        }
    }

    /** The answer to the system permission prompt. [canAskAgain] is Android's "show rationale". */
    fun onPermissionResult(granted: Boolean, canAskAgain: Boolean) {
        permanentlyDenied = !granted && !canAskAgain
        update()
        if (granted) locate()
    }

    // --- Search ---

    fun setQuery(query: String) {
        _ui.update { it.copy(query = query, noResults = false) }
        searchJob?.cancel()
        if (query.trim().length < 2) {
            _ui.update { it.copy(results = emptyList(), searching = false) }
            return
        }
        runSearch(query, debounceMillis = 350)
    }

    fun retrySearch() {
        val query = _ui.value.query
        if (query.trim().length < 2) return
        searchJob?.cancel()
        _ui.update { it.copy(noResults = false) }
        runSearch(query, debounceMillis = 0)
    }

    private fun runSearch(query: String, debounceMillis: Long) {
        searchJob = viewModelScope.launch {
            delay(debounceMillis)
            _ui.update { it.copy(searching = true) }
            val found = guarded { search(query, _ui.value.fix?.point) }.orEmpty().map { it.toPlace() }
            // A provider may ignore cancellation and answer late; an older query never wins.
            ensureActive()
            _ui.update { it.copy(results = found, searching = false, noResults = found.isEmpty()) }
        }
    }

    fun select(place: Place?) {
        if (place != null) searchJob?.cancel()
        _ui.update {
            if (place == null) it.copy(selected = null)
            else it.copy(selected = place, results = emptyList(), searching = false, noResults = false)
        }
    }

    fun selectPoint(point: LatLng) {
        pointJob?.cancel()
        pointJob = viewModelScope.launch {
            val found = guarded { reverse(point) }
            ensureActive()
            val address = found?.formattedAddress ?: "%.5f, %.5f".format(point.latitude, point.longitude)
            // With no address the two halves of the coordinates belong together.
            val name = if (found == null) "Dropped pin" else address.substringBefore(',').ifBlank { "Dropped pin" }
            select(Place(name, address, point))
        }
    }

    private fun ResolvedLocation.toPlace() = Place(
        name = formattedAddress.substringBefore(',').ifBlank { query },
        address = formattedAddress,
        point = LatLng(latitude, longitude)
    )

    // --- Route preview ---

    fun preview(destination: Place, mode: TravelMode = TravelMode.DRIVING, targetKey: String? = null, startWhenReady: Boolean = false) {
        // 0,0 is what a missing coordinate looks like, not a destination.
        if (destination.point.latitude == 0.0 && destination.point.longitude == 0.0) return
        if (_ui.value.guidance != null) {
            // Already on the way there: show it. Anywhere else replaces the current trip.
            if (_ui.value.preview?.destination?.point == destination.point) return minimize(false)
            endNavigation()
        }
        previewJob?.cancel()
        searchJob?.cancel()
        startPending = startWhenReady
        _ui.update {
            it.copy(
                preview = RoutePreview(destination, mode, targetKey = targetKey), selected = destination,
                results = emptyList(), searching = false, noResults = false
            )
        }
        previewJob = viewModelScope.launch {
            val fix = currentFix()
            ensureActive()
            if (fix == null) {
                update()
                updatePreview { it.copy(loading = false, error = noOriginMessage()) }
                return@launch
            }
            accept(fix)
            updatePreview { it.copy(originIsLive = isRecent(fix)) }
            guarded { settings().routingServerUrl }?.let { routingUrl = it }
            val routes = guarded {
                fetchRoutes?.invoke(fix, destination.point, mode)
                    ?: buildCore(mode).getRoutes(fix.toUserLocation(), listOf(Waypoint(destination.point.toCoordinate(), WaypointKind.BREAK)))
            }.orEmpty()
            ensureActive()
            if (routes.isEmpty()) {
                updatePreview { it.copy(loading = false, error = "Couldn't get a route. Check your connection.") }
                val estimate = guarded { summary(routingUrl, fix.point, destination.point, mode) }
                ensureActive()
                updatePreview { it.copy(estimate = estimate) }
            } else {
                updatePreview { it.copy(loading = false, routes = routes, error = null) }
                if (startPending) {
                    startPending = false
                    startNavigation()
                }
            }
        }
    }

    private fun updatePreview(change: (RoutePreview) -> RoutePreview) =
        _ui.update { ui -> ui.copy(preview = ui.preview?.let(change)) }

    private fun noOriginMessage(): String = when {
        !location.hasAny() -> "Allow location to get a route from where you are."
        !location.isEnabled() -> "Turn Location on to get a route from where you are."
        else -> "Couldn't find where you are yet. Try again, ideally near a window."
    }

    fun setMode(mode: TravelMode) {
        val p = _ui.value.preview ?: return
        if (p.mode != mode) preview(p.destination, mode, p.targetKey, startPending)
    }

    fun retryRoute() {
        val p = _ui.value.preview ?: return
        preview(p.destination, p.mode, p.targetKey, startPending)
    }

    fun selectRoute(index: Int) = updatePreview { it.copy(selected = index, startError = null) }

    fun closePreview() {
        previewJob?.cancel()
        startPending = false
        _ui.update { it.copy(preview = null) }
    }

    // --- Guidance ---

    fun startNavigation() {
        val p = _ui.value.preview ?: return
        val route = p.route ?: return
        if (_ui.value.guidance != null) return
        val blocker = when {
            !location.hasAny() -> "Allow location to start navigation."
            !location.hasPrecise() -> "Turn-by-turn needs precise location. Allow precise location, then try again."
            !location.isEnabled() -> "Turn Location on to start navigation."
            else -> null
        }
        if (blocker != null) {
            update()
            updatePreview { it.copy(startError = blocker) }
            return
        }
        var engine: FerrostarCore? = null
        try {
            val fake = startEngine
            if (fake != null) {
                fake(route)
            } else {
                val c = core ?: buildCore(p.mode)
                c.startNavigation(route, config())
                engine = c
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            // Includes native library errors and a provider refusing the location request.
            Log.w(TAG, "Navigation didn't start", e)
            runCatching { core?.stopNavigation() }
            updatePreview { it.copy(startError = "Navigation couldn't start. Try again.") }
            return
        }
        // The leave alert stays until the trip is really under way.
        p.targetKey?.let { key -> runCatching { LeaveAlertWorker.dismiss(getApplication(), key) } }
        lastFixAt = System.currentTimeMillis()
        _ui.update {
            it.copy(
                preview = it.preview?.copy(startError = null),
                guidance = GuidanceUi(
                    destinationName = p.destination.name,
                    routeGeometry = route.geometry.map { g -> LatLng(g.lat, g.lng) }
                ),
                minimized = false
            )
        }
        val c = engine
        stateJob?.cancel()
        stateJob = viewModelScope.launch {
            if (c != null) launch {
                guarded { c.state.collect { state ->
                    val nav = state.tripState
                    _ui.update { ui ->
                        val g = ui.guidance ?: return@update ui
                        ui.copy(guidance = when (nav) {
                            is TripState.Navigating -> {
                                lastFixAt = System.currentTimeMillis()
                                val visual = nav.visualInstruction
                                val lanes = visual?.subContent?.laneInfo?.let { info ->
                                    LaneGuidance.fromComponents(info.map { Triple(it.active, it.directions, it.activeDirection) })
                                }.orEmpty()
                                val step = nav.remainingSteps.firstOrNull()
                                val next = nav.remainingSteps.getOrNull(1)
                                g.copy(
                                    instruction = visual?.primaryContent?.text ?: step?.instruction.orEmpty(),
                                    street = visual?.secondaryContent?.text ?: next?.roadName ?: step?.roadName.orEmpty(),
                                    distanceToManeuverMeters = nav.progress.distanceToNextManeuver,
                                    maneuverType = visual?.primaryContent?.maneuverType,
                                    maneuverModifier = visual?.primaryContent?.maneuverModifier,
                                    lanes = if (state.isCalculatingNewRoute) emptyList() else lanes,
                                    speedKmh = nav.userLocation.speed?.value?.let { (it * 3.6).toInt() },
                                    remainingSeconds = nav.progress.durationRemaining,
                                    remainingMeters = nav.progress.distanceRemaining,
                                    position = nav.snappedUserLocation.coordinates.let { LatLng(it.lat, it.lng) },
                                    headingDegrees = nav.snappedUserLocation.courseOverGround?.degrees?.toFloat(),
                                    routeGeometry = state.routeGeometry.map { LatLng(it.lat, it.lng) },
                                    rerouting = state.isCalculatingNewRoute || nav.deviation is RouteDeviation.Deviation,
                                    gpsLost = false,
                                    arrived = false
                                )
                            }
                            is TripState.Complete -> g.copy(arrived = true, lanes = emptyList())
                            else -> g
                        })
                    }
                } }
            }
            // No fix for 10 s: freeze, clear speed, ETA and lanes until one arrives.
            launch {
                while (isActive) {
                    delay(2_000)
                    val lost = System.currentTimeMillis() - lastFixAt > 10_000
                    _ui.update { ui ->
                        val g = ui.guidance ?: return@update ui
                        if (lost && !g.gpsLost && !g.arrived) ui.copy(guidance = g.copy(gpsLost = true, speedKmh = null, lanes = emptyList()))
                        else ui
                    }
                }
            }
        }
    }

    fun minimize(min: Boolean) = _ui.update { it.copy(minimized = min) }

    fun endNavigation() {
        stateJob?.cancel()
        runCatching { core?.stopNavigation() }
        _ui.update { it.copy(guidance = null, preview = null, minimized = false) }
    }

    override fun onCleared() {
        runCatching { core?.stopNavigation() }
    }

    private fun Fix.toUserLocation() = UserLocation(
        point.toCoordinate(), accuracyMeters.toDouble(), null, Instant.ofEpochMilli(timeMillis), null
    )

    private fun LatLng.toCoordinate() = GeographicCoordinate(latitude, longitude)

    private companion object {
        const val TAG = "MapViewModel"
        const val RECENT_MILLIS = 2 * 60_000L
        const val FIRST_ZOOM = 14.5
        const val LOCATE_ZOOM = 15.0
        const val AREA_ZOOM = 11.0
    }
}
