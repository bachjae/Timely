package com.example.ui.screens

import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.example.LocalPermissions
import com.example.data.remote.LatLng
import com.example.domain.location.Locations
import com.example.domain.time.Dates
import com.example.domain.travel.TravelLeg
import com.example.domain.travel.TravelPlanner
import com.example.ui.components.ListRow
import com.example.ui.components.SecondaryButton
import com.example.ui.components.SectionHeader
import com.example.ui.components.TextAction
import com.example.ui.components.TimelySheet
import com.example.ui.components.ToggleRow
import com.example.ui.theme.Space
import com.example.ui.theme.TimelyColors
import com.example.ui.theme.TimelyType
import com.example.ui.viewmodel.PlannerViewModel

/** Whether the app may read a location; checked again after a permission prompt or settings visit. */
@Composable
fun rememberHasLocation(): Boolean {
    val context = LocalContext.current
    var resumes by remember { mutableIntStateOf(0) }
    LifecycleResumeEffect(Unit) {
        resumes++
        onPauseOrDispose {}
    }
    val focused = LocalWindowInfo.current.isWindowFocused
    return remember(resumes, focused) { Locations.hasAny(context) }
}

/** The line under "Travel" on Today: what automatic travel is doing, or what it needs. */
fun travelSummary(enabled: Boolean, hasLocation: Boolean, hasHome: Boolean, legs: List<TravelLeg>, hasPlaces: Boolean): String {
    if (!enabled) return "Off"
    if (legs.isNotEmpty()) {
        val journeys = if (legs.size == 1) "1 journey today" else "${legs.size} journeys today"
        val attention = legs.count { it.problem != null }
        return when {
            attention > 0 -> "$journeys · $attention to check"
            !hasHome -> "$journeys · Set Home"
            else -> journeys
        }
    }
    return when {
        !hasHome && !hasLocation -> "Allow location or set Home"
        !hasHome -> "Set Home"
        !hasPlaces -> "Add a place to a block to see journeys"
        else -> "No journeys today"
    }
}

/** Automatic travel in one place: the switch, Home, today's journeys and what's missing. */
@Composable
fun TravelSheet(planner: PlannerViewModel, onDismiss: () -> Unit) {
    val settings by planner.settings.collectAsState()
    val places by planner.places.collectAsState()
    val tasks by planner.tasks.collectAsState()
    val position by planner.travelPosition.collectAsState()
    val now by planner.now.collectAsState()
    val permissions = LocalPermissions.current
    val hasLocation = rememberHasLocation()
    val enabled = settings?.autoTravelEnabled != false
    val today = Dates.format(Dates.toLocalDateTime(now).toLocalDate())
    val todays = remember(tasks, today) { tasks.filter { it.dateString == today && !it.isBacklog } }
    val legs = rememberDayLegs(planner, today)
    val home = TravelPlanner.homeOf(places)
    var changingHome by remember { mutableStateOf(false) }
    val hasPlaces = todays.any(TravelPlanner::isLocated)

    LaunchedEffect(today, enabled, hasLocation) { if (enabled) planner.measureTravel(today) }

    fun setHome(address: String, point: LatLng) {
        planner.setHome(TravelPlanner.HOME, address, point.latitude, point.longitude)
        changingHome = false
    }

    TimelySheet("Travel", onDismiss) {
        ToggleRow(
            "Automatic travel", enabled, { planner.setAutoTravel(it) },
            supporting = "Works out journeys between your blocks and when to leave"
        )

        SectionHeader("Home")
        if (home != null && !changingHome) {
            ListRow(home.name, supporting = home.address) { TextAction("Change", { changingHome = true }) }
        } else {
            PlaceSearchField(
                label = "Home address",
                initial = "",
                saved = places.map { PickedPlace(it.name, it.address, LatLng(it.latitude, it.longitude)) },
                onPick = { setHome(it.address, it.point) },
                onClear = {}
            )
            position?.let { here ->
                Spacer(Modifier.height(Space.s))
                SecondaryButton("Use current location", { setHome("Set from your location", here) }, Modifier.fillMaxWidth())
            }
        }

        if (enabled) {
            SectionHeader("Today's journeys", count = legs.size.takeIf { it > 0 })
            if (legs.isEmpty()) {
                Text(
                    if (hasPlaces) "No journeys to make today." else "Nothing with a place today.",
                    style = TimelyType.Label, color = TimelyColors.TextMuted
                )
            }
            legs.forEach { leg ->
                TravelLegRow(
                    leg,
                    onNavigate = legNavigate(leg, todays)?.let { request -> { onDismiss(); planner.requestNavigate(request) } },
                    onFix = {
                        // With no Home, the field above is the fix.
                        if (leg.problem != TravelPlanner.PROBLEM_NO_HOME) {
                            todays.firstOrNull { it.id == leg.targetTaskId }?.let { onDismiss(); planner.editTask(it) }
                        }
                    }
                )
            }

            if (!hasLocation || home == null || !hasPlaces) {
                SectionHeader("What's missing")
                if (!hasLocation) {
                    Text(
                        "Location access, so the first journey starts where you are.",
                        style = TimelyType.Body, color = TimelyColors.TextSecondary
                    )
                    Spacer(Modifier.height(Space.s))
                    SecondaryButton("Allow location", { permissions.location() }, Modifier.fillMaxWidth())
                    TextAction("Open app settings", { permissions.openAppSettings() })
                }
                if (home == null) {
                    Text("Home, where journeys start from.", style = TimelyType.Body, color = TimelyColors.TextSecondary)
                    Spacer(Modifier.height(Space.s))
                }
                if (!hasPlaces) {
                    Text("A place on one of today's blocks.", style = TimelyType.Body, color = TimelyColors.TextSecondary)
                }
            }
        }
    }
}
