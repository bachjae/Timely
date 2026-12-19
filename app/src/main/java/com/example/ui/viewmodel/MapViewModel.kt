package com.example.ui.viewmodel

import android.app.Application
import android.util.Log
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.local.AppSettingsEntity
import com.example.data.remote.LatLng
import com.example.data.remote.OpenStreetMapGeocodingService
import com.example.data.remote.ResolvedLocation
import com.example.data.repository.PlannerRepository
import com.example.domain.location.Fix
import com.example.domain.location.Locations
import com.example.domain.navigation.Lane
import com.example.domain.navigation.LaneGuidance
import com.example.domain.notifications.LeaveAlertWorker
import com.example.domain.travel.TravelMode
import com.stadiamaps.ferrostar.core.FerrostarCore
import com.stadiamaps.ferrostar.core.http.OkHttpClientProvider.Companion.toOkHttpClientProvider
import com.stadiamaps.ferrostar.core.location.AndroidLocationProvider
import java.time.Duration
import java.time.Instant
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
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

data class Place(val name: String, val address: String, val point: LatLng)

data class RoutePreview(
    val destination: Place,
    val mode: TravelMode,
    val loading: Boolean = true,
    val error: String? = null,
    val routes: List<Route> = emptyList(),
    val selected: Int = 0,
    val originIsLive: Boolean = true,
    val targetKey: String? = null
) {
    val route: Route? get() = routes.getOrNull(selected)
}

/** What the active-navigation card shows. Derived from Ferrostar's trip state on every fix. */
data class GuidanceUi(
    val instruction: String = "",
    /** Changes at each new maneuver or route, even when two maneuvers read the same. */
    val stepKey: String = "",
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
) {
    internal val showEta: Boolean get() = position != null && !gpsLost && !arrived

    internal fun onArrival() = copy(
        arrived = true, lanes = emptyList(), gpsLost = false, rerouting = false, speedKmh = null
    )
}

data class MapUi(
    val query: String = "",
    val searching: Boolean = false,
    val searchHint: String? = null,
    val locating: Boolean = false,
    val locationError: Boolean = false,
    val results: List<Place> = emptyList(),
    val selected: Place? = null,
    val fix: Fix? = null,
    val preview: RoutePreview? = null,
    val guidance: GuidanceUi? = null,
    val minimized: Boolean = false
)

class MapViewModel(application: Application, private val repository: PlannerRepository) : AndroidViewModel(application) {

    private val _ui = MutableStateFlow(MapUi())
    val ui: StateFlow<MapUi> = _ui.asStateFlow()

    private val http = OkHttpClient.Builder().callTimeout(Duration.ofSeconds(20)).build().toOkHttpClientProvider()
    private val locationProvider by lazy { AndroidLocationProvider(application) }
    private var core: FerrostarCore? = null
    private var searchJob: Job? = null
    private var pinJob: Job? = null
    private var routeJob: Job? = null
    private var stateJob: Job? = null
    private var lastFixAt = 0L
    private var lastFixTime: Instant? = null

    private fun config() = NavigationControllerConfig(
        WaypointAdvanceMode.WaypointWithinRange(100.0),
        stepAdvanceDistanceEntryAndExit(30u, 5u, 32u),
        stepAdvanceDistanceToEndOfStep(10u, 32u),
        RouteDeviationTracking.StaticThreshold(25u, 50.0),
        CourseFiltering.SNAP_TO_ROUTE
    )

    private suspend fun settings(): AppSettingsEntity = repository.getSettingsOnce()

    private suspend fun coreFor(mode: TravelMode): FerrostarCore {
        val endpoint = com.example.data.remote.ValhallaClient.routeUrl(settings().routingServerUrl)
        val provider = WellKnownRouteProvider.Valhalla(endpoint, mode.valhallaCosting, null)
        core?.stopNavigation()
        return FerrostarCore(
            wellKnownRouteProvider = provider,
            httpClient = http,
            locationProvider = locationProvider,
            navigationControllerConfig = config()
        ).also { core = it }
    }

    private var pinRequested = false

    fun requestPinPermission(request: () -> Unit) {
        pinRequested = true
        request()
    }

    fun onLocationPermission() {
        val route = _ui.value.preview
        if (route != null && _ui.value.guidance == null && Locations.hasAny(getApplication())) {
            preview(route.destination, route.mode, route.targetKey)
        } else locate(selectHere = pinRequested)
        pinRequested = false
    }

    /** Bumped on every user selection, so a slow location fix never replaces a newer choice. */
    private var selection = 0

    fun locate(selectHere: Boolean = false) {
        val requested = selection
        viewModelScope.launch {
            _ui.update { it.copy(locating = true, locationError = false) }
            val fresh = Locations.current(getApplication())?.takeIf(::isFresh)
            _ui.update { it.copy(fix = fresh, locating = false, locationError = fresh == null) }
            if (selectHere && fresh != null && requested == selection && _ui.value.query.isBlank() && _ui.value.preview == null) {
                selectPoint(fresh.point)
            }
        }
    }

    private fun isFresh(fix: Fix) = System.currentTimeMillis() - fix.timeMillis <= 5 * 60_000

    fun setQuery(query: String) = search(query, submit = false)
    fun submitSearch() = search(_ui.value.query, submit = true)

    private fun search(query: String, submit: Boolean) {
        searchJob?.cancel()
        pinJob?.cancel()
        val valid = query.trim().length >= 2
        _ui.update {
            it.copy(query = query, results = emptyList(), searching = valid, selected = null,
                searchHint = if (!valid && query.isNotEmpty()) "Type at least two characters." else null)
        }
        if (!valid) return
        searchJob = viewModelScope.launch {
            if (!submit) delay(500)
            val found = OpenStreetMapGeocodingService.search(query, _ui.value.fix?.point, submit)
            val hint = when {
                found.matches.isNotEmpty() -> null
                !submit -> "Tap Search for more matches, or add a town or postcode."
                found.unavailable -> "Search unavailable. Check your connection or drop a pin."
                else -> "No matches. Try a nearby street or long-press the map."
            }
            _ui.update { it.copy(results = found.matches.map { p -> p.toPlace() }, searching = false, searchHint = hint) }
        }
    }

    fun select(place: Place?) {
        selection++
        searchJob?.cancel()
        pinJob?.cancel()
        _ui.update { it.copy(selected = place, query = "", searching = false, searchHint = null, results = emptyList()) }
    }

    fun selectPoint(point: LatLng) {
        val coordinates = "%.5f, %.5f".format(java.util.Locale.US, point.latitude, point.longitude)
        select(Place("Dropped pin", coordinates, point))
        pinJob = viewModelScope.launch {
            val found = OpenStreetMapGeocodingService.reverse(point) ?: return@launch
            _ui.update { if (it.selected?.point == point) it.copy(selected = found.toPlace()) else it }
        }
    }

    private fun ResolvedLocation.toPlace() = Place(
        name = formattedAddress.substringBefore(',').ifBlank { query },
        address = formattedAddress,
        point = LatLng(latitude, longitude)
    )

    // --- Route preview ---

    fun preview(destination: Place, mode: TravelMode = TravelMode.DRIVING, targetKey: String? = null, startWhenReady: Boolean = false) {
        _ui.update { it.copy(preview = RoutePreview(destination, mode, targetKey = targetKey), selected = destination) }
        routeJob?.cancel()
        routeJob = viewModelScope.launch {
            val found = Locations.current(getApplication())
            if (!isActive) return@launch
            // An hours-old last-known position would route from the wrong place.
            val fix = found?.takeIf(::isFresh)
            if (fix == null) {
                val error = if (found == null) "Turn on location to get a route from where you are."
                    else "Couldn't find where you are right now. Check GPS and try again."
                _ui.update { it.copy(preview = it.preview?.copy(loading = false, error = error)) }
                return@launch
            }
            _ui.update { it.copy(fix = fix) }
            try {
                val c = coreFor(mode)
                val routes = c.getRoutes(fix.toUserLocation(), listOf(Waypoint(destination.point.toCoordinate(), WaypointKind.BREAK)))
                if (routes.isEmpty()) {
                    _ui.update { it.copy(preview = it.preview?.copy(loading = false, error = "Couldn't get a route. Check your connection.")) }
                } else {
                    _ui.update { it.copy(preview = it.preview?.copy(loading = false, routes = routes, error = null)) }
                    if (startWhenReady && Locations.hasPrecise(getApplication())) startNavigation()
                }
            } catch (e: Exception) {
                if (!isActive) return@launch
                Log.w("MapViewModel", "Route request failed", e)
                _ui.update { it.copy(preview = it.preview?.copy(loading = false, error = "Couldn't get a route. Check your connection.")) }
            }
        }
    }

    fun setMode(mode: TravelMode) {
        val p = _ui.value.preview ?: return
        if (p.mode != mode) preview(p.destination, mode, p.targetKey)
    }

    fun selectRoute(index: Int) = _ui.update { it.copy(preview = it.preview?.copy(selected = index)) }

    fun closePreview() {
        routeJob?.cancel()
        _ui.update { it.copy(preview = null) }
    }

    // --- Guidance ---

    fun startNavigation() {
        val p = _ui.value.preview ?: return
        val route = p.route ?: return
        val c = core ?: return
        p.targetKey?.let { LeaveAlertWorker.dismiss(getApplication(), it) }
        lastFixAt = System.currentTimeMillis()
        c.startNavigation(route, config())
        _ui.update {
            it.copy(
                guidance = GuidanceUi(
                    destinationName = p.destination.name,
                    routeGeometry = route.geometry.map { g -> LatLng(g.lat, g.lng) }
                ),
                minimized = false
            )
        }
        stateJob?.cancel()
        stateJob = viewModelScope.launch {
            launch {
                c.state.collect { state ->
                    val nav = state.tripState
                    _ui.update { ui ->
                        val g = ui.guidance ?: return@update ui
                        ui.copy(guidance = when (nav) {
                            is TripState.Navigating -> {
                                // Count only new positions: a reroute or ETA update re-emits the old fix.
                                val fixTime = nav.userLocation.timestamp
                                if (fixTime != lastFixTime) {
                                    lastFixTime = fixTime
                                    lastFixAt = System.currentTimeMillis()
                                }
                                val stale = System.currentTimeMillis() - lastFixAt > 10_000
                                val visual = nav.visualInstruction
                                val lanes = visual?.subContent?.laneInfo?.let { info ->
                                    LaneGuidance.fromComponents(info.map { Triple(it.active, it.directions, it.activeDirection) })
                                }.orEmpty()
                                val step = nav.remainingSteps.firstOrNull()
                                val next = nav.remainingSteps.getOrNull(1)
                                g.copy(
                                    instruction = visual?.primaryContent?.text ?: step?.instruction.orEmpty(),
                                    // Where the maneuver is and how many steps remain: unique per
                                    // maneuver, and a reroute to another intersection changes it.
                                    stepKey = (step?.geometry?.lastOrNull() ?: next?.geometry?.firstOrNull())
                                        .let { "${nav.remainingSteps.size}@${it?.lat?.let { v -> "%.5f".format(java.util.Locale.ROOT, v) }},${it?.lng?.let { v -> "%.5f".format(java.util.Locale.ROOT, v) }}" },
                                    street = visual?.secondaryContent?.text ?: next?.roadName ?: step?.roadName.orEmpty(),
                                    distanceToManeuverMeters = nav.progress.distanceToNextManeuver,
                                    maneuverType = visual?.primaryContent?.maneuverType,
                                    maneuverModifier = visual?.primaryContent?.maneuverModifier,
                                    lanes = if (stale || p.mode != TravelMode.DRIVING || state.isCalculatingNewRoute || nav.deviation is RouteDeviation.Deviation) emptyList() else lanes,
                                    speedKmh = if (stale) null else nav.userLocation.speed?.value?.let { (it * 3.6).toInt() },
                                    remainingSeconds = nav.progress.durationRemaining,
                                    remainingMeters = nav.progress.distanceRemaining,
                                    position = nav.snappedUserLocation.coordinates.let { LatLng(it.lat, it.lng) },
                                    headingDegrees = nav.snappedUserLocation.courseOverGround?.degrees?.toFloat(),
                                    routeGeometry = state.routeGeometry.map { LatLng(it.lat, it.lng) },
                                    rerouting = state.isCalculatingNewRoute || nav.deviation is RouteDeviation.Deviation,
                                    gpsLost = stale,
                                    arrived = false
                                )
                            }
                            is TripState.Complete -> g.onArrival()
                            else -> g
                        })
                    }
                }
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
        core?.stopNavigation()
        _ui.update { it.copy(guidance = null, preview = null, minimized = false) }
    }

    override fun onCleared() {
        core?.stopNavigation()
    }

    private fun Fix.toUserLocation() = UserLocation(
        point.toCoordinate(), accuracyMeters.toDouble(), null, Instant.ofEpochMilli(timeMillis), null
    )

    private fun LatLng.toCoordinate() = GeographicCoordinate(latitude, longitude)
}
