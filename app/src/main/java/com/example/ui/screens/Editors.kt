package com.example.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Inbox
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import com.example.LocalPermissions
import com.example.data.local.TaskBlockEntity
import com.example.data.remote.LatLng
import com.example.domain.location.Locations
import com.example.domain.time.Dates
import com.example.domain.travel.LeaveTimeCalculator
import com.example.domain.travel.TravelMode
import com.example.domain.travel.TravelTargets
import com.example.ui.components.IconAction
import com.example.ui.components.PrimaryButton
import com.example.ui.components.SegmentedControl
import com.example.ui.components.Stepper
import com.example.ui.components.TextAction
import com.example.ui.components.TimelyChip
import com.example.ui.components.TimelySheet
import com.example.ui.components.ToggleRow
import com.example.ui.theme.Space
import com.example.ui.theme.TimelyColors
import com.example.ui.theme.TimelyType
import com.example.ui.viewmodel.PlannerViewModel
import java.time.LocalDate
import java.time.LocalTime

@Composable
private fun Divider() = HorizontalDivider(Modifier.padding(vertical = Space.s), color = TimelyColors.Divider)

private val categories = listOf("Deep Work", "Work", "Essential", "Health", "Exercise", "Home", "Relationship")

private val travelModes = listOf("DRIVING", "WALKING", "CYCLING", "TRANSIT")

private fun travelModeLabel(mode: String) = if (mode == "TRANSIT") "Transit" else TravelMode.from(mode).label

@Composable
fun TaskEditorSheet(planner: PlannerViewModel, original: TaskBlockEntity) {
    val context = LocalContext.current
    val permissions = LocalPermissions.current
    val places by planner.places.collectAsState()
    var title by remember { mutableStateOf(original.title) }
    var notes by remember { mutableStateOf(original.notes) }
    var category by remember { mutableStateOf(original.category) }
    var date by remember { mutableStateOf(Dates.parseOrNull(original.dateString) ?: LocalDate.now()) }
    var start by remember { mutableStateOf(original.startTimeMinutes) }
    var duration by remember { mutableStateOf(original.durationMinutes) }
    var pinned by remember { mutableStateOf(original.isPinned) }
    var location by remember { mutableStateOf(original.location) }
    var point by remember { mutableStateOf(if (original.latitude != null && original.longitude != null) LatLng(original.latitude, original.longitude) else null) }
    var address by remember { mutableStateOf(original.formattedAddress.orEmpty()) }
    var mode by remember { mutableStateOf(travelModes.firstOrNull { it.equals(original.travelMode, ignoreCase = true) } ?: "DRIVING") }
    var keepInBacklog by remember { mutableStateOf(original.isBacklog) }
    var travelMinutes by remember { mutableStateOf(original.travelTimeMinutes) }
    var travelSource by remember { mutableStateOf(original.travelSource) }
    val departures by planner.departuresByKey.collectAsState()
    val settings by planner.settings.collectAsState()
    var buffer by remember { mutableStateOf(original.leaveAlertMinutes) }
    var pickDate by remember { mutableStateOf(false) }
    var pickTime by remember { mutableStateOf(false) }
    val isCalendar = original.calendarSource != "LOCAL"

    val originalPoint = if (original.latitude != null && original.longitude != null) LatLng(original.latitude, original.longitude) else null
    val hasPlace = location.isNotBlank() || point != null
    // A time looked up for another place or mode is wrong now; a typed one is the user's to keep.
    val stale = travelSource != "USER" && (location.trim() != original.location.trim() || point != originalPoint ||
        !mode.equals(original.travelMode, ignoreCase = true))
    val shownMinutes = if (hasPlace && !stale) travelMinutes else 0

    fun build() = original.copy(
        title = title.trim(), notes = notes.trim(), category = category,
        dateString = Dates.format(date), startTimeMinutes = start, durationMinutes = duration,
        isPinned = pinned, location = if (point != null) location else location.trim(),
        latitude = point?.latitude, longitude = point?.longitude, formattedAddress = address.ifBlank { null },
        travelMode = mode, leaveAlertMinutes = buffer, isBacklog = keepInBacklog,
        travelTimeMinutes = shownMinutes, travelSource = if (shownMinutes > 0) travelSource else "",
        originLocation = if (hasPlace) original.originLocation else "",
        distanceKm = if (hasPlace && !stale) original.distanceKm else null
    )

    TimelySheet(
        title = if (original.id == 0L) "New block" else "Block",
        onDismiss = { planner.editTask(null) },
        footer = {
            Row(horizontalArrangement = Arrangement.spacedBy(Space.s), verticalAlignment = Alignment.CenterVertically) {
                if (original.id != 0L) {
                    IconAction(Icons.Rounded.Delete, "Delete block", { planner.deleteTask(original) })
                    if (!original.isBacklog) {
                        IconAction(Icons.Rounded.Inbox, "Move to backlog", { planner.moveToBacklog(original); planner.editTask(null) })
                    }
                }
                PrimaryButton("Save", {
                    planner.saveTask(build())
                    if (point != null && !Locations.hasPrecise(context)) permissions.location()
                    permissions.notifications()
                }, Modifier.weight(1f), enabled = title.isNotBlank())
            }
        }
    ) {
        if (isCalendar) {
            Text("From your calendar. Edits stay on this device.", style = TimelyType.Caption, color = TimelyColors.TextMuted)
        }
        TimelyField(title, { title = it }, "Title", placeholder = "What are you doing?")
        PickerRow("Date", formatDate(date), { pickDate = true })
        PickerRow("Starts", Dates.formatTime(start), { pickTime = true })
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Duration", style = TimelyType.Body, color = TimelyColors.TextSecondary, modifier = Modifier.weight(1f))
            Stepper(duration, { duration = it }, 5..maxOf(600, original.durationMinutes), 5, format = Dates::formatDuration)
        }
        if (original.isBacklog) {
            ToggleRow("Keep in Backlog", keepInBacklog, { keepInBacklog = it }, supporting = "Off puts it on the schedule")
        }
        ToggleRow("Pin to this time", pinned, { pinned = it }, supporting = "Auto-plan won't move it")

        Text("Category", style = TimelyType.Caption, color = TimelyColors.TextMuted, modifier = Modifier.padding(top = Space.s, bottom = Space.xs))
        androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(Space.xs), verticalArrangement = Arrangement.spacedBy(Space.xs)) {
            categories.forEach { c -> TimelyChip(c, selected = category == c, onClick = { category = c }) }
        }

        Divider()
        Text("Where", style = TimelyType.BodyStrong, color = TimelyColors.TextPrimary)
        PlaceSearchField(
            "Location", location,
            places.map { PickedPlace(it.name, it.address, LatLng(it.latitude, it.longitude)) },
            onPick = { location = it.name; address = it.address; point = it.point },
            onClear = { point = null; location = ""; address = "" },
            onType = { typed ->
                // Keep what was typed even if no search result is picked; no coordinates are made up.
                location = typed
                val unchanged = typed == original.location
                point = if (unchanged) originalPoint else null
                address = if (unchanged) original.formattedAddress.orEmpty() else ""
            }
        )
        if (hasPlace) {
            Text("Get there by", style = TimelyType.Caption, color = TimelyColors.TextMuted, modifier = Modifier.padding(top = Space.s, bottom = Space.xs))
            SegmentedControl(travelModes, mode, ::travelModeLabel, { mode = it }, Modifier.fillMaxWidth())

            val status = when {
                shownMinutes <= 0 -> "Not measured yet"
                travelSource == "USER" -> "$shownMinutes min · your time"
                travelSource == "MEASURED" -> "$shownMinutes min · measured"
                else -> "$shownMinutes min · estimate"
            }
            Row(Modifier.fillMaxWidth().padding(top = Space.s), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Travel time", style = TimelyType.Body, color = TimelyColors.TextSecondary)
                    Text(status, style = TimelyType.BodyStrong, color = TimelyColors.TextPrimary)
                }
                if (travelSource == "USER" && shownMinutes > 0) {
                    TextAction(if (mode == "TRANSIT") "Clear" else "Measure instead", { travelMinutes = 0; travelSource = "" })
                }
            }
            if (mode == "TRANSIT") {
                Text("Transit can't be looked up: type it", style = TimelyType.Caption, color = TimelyColors.TextMuted)
            }
            TimelyField(
                if (shownMinutes > 0 && travelSource == "USER") shownMinutes.toString() else "",
                { typed ->
                    travelMinutes = typed.filter(Char::isDigit).take(3).toIntOrNull() ?: 0
                    travelSource = if (travelMinutes > 0) "USER" else ""
                },
                "Your own time (minutes)", placeholder = "Optional", keyboardType = KeyboardType.Number
            )
            if (shownMinutes > 0) {
                // The same sum as the timeline and the alert, including a live measurement if there is one.
                val arrival = date.atStartOfDay().plusMinutes(start.toLong())
                val plan = LeaveTimeCalculator.plan(
                    arrival, shownMinutes * 60.0, TravelMode.from(mode), buffer,
                    trafficAdjusted = travelSource == "USER" || mode == "TRANSIT"
                )
                val live = departures[TravelTargets.taskKey(original.id)]?.takeIf {
                    original.id != 0L && !stale && it.isLive && travelSource != "USER" &&
                        it.arrivalMillis == Dates.toMillis(Dates.format(date), start)
                }
                val leave = live?.let { Dates.toLocalDateTime(it.departureMillis - (buffer - original.leaveAlertMinutes) * 60_000L) }
                    ?: arrival.minusMinutes((plan.travelMinutes + buffer).toLong())
                Text(
                    "Leave ${Dates.formatTime(leave.toLocalTime())}" + if (leave.toLocalDate() < date) " the day before" else "",
                    style = TimelyType.Label, color = TimelyColors.TextPrimary, modifier = Modifier.padding(top = Space.xs)
                )
            }
            if (settings?.autoTravelEnabled == false) {
                Text("Automatic travel is off", style = TimelyType.Caption, color = TimelyColors.TextMuted)
            }
            Row(Modifier.padding(top = Space.s), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Arrive early by", style = TimelyType.Body, color = TimelyColors.TextSecondary)
                    Text("Leave alerts include this buffer", style = TimelyType.Caption, color = TimelyColors.TextMuted)
                }
                Stepper(buffer, { buffer = it }, 0..60, 5) { "$it min" }
            }
        }

        Divider()
        TimelyField(notes, { notes = it }, "Notes", placeholder = "Optional", singleLine = false)
    }

    if (pickDate) DatePickerSheet(date, { pickDate = false }) { date = it }
    if (pickTime) TimePickerSheet(LocalTime.of(start / 60 % 24, start % 60), { pickTime = false }) { start = it.hour * 60 + it.minute }
}
