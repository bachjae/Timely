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
import com.example.LocalPermissions
import com.example.data.local.TaskBlockEntity
import com.example.data.remote.LatLng
import com.example.domain.location.Locations
import com.example.domain.time.Dates
import com.example.domain.travel.TravelMode
import com.example.ui.components.IconAction
import com.example.ui.components.PrimaryButton
import com.example.ui.components.SegmentedControl
import com.example.ui.components.Stepper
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
    var mode by remember { mutableStateOf(TravelMode.from(original.travelMode)) }
    var buffer by remember { mutableStateOf(original.leaveAlertMinutes) }
    var pickDate by remember { mutableStateOf(false) }
    var pickTime by remember { mutableStateOf(false) }
    val isCalendar = original.calendarSource != "LOCAL"

    fun build() = original.copy(
        title = title.trim(), notes = notes.trim(), category = category,
        dateString = Dates.format(date), startTimeMinutes = start, durationMinutes = duration,
        isPinned = pinned, location = if (point != null) location else location.trim(),
        latitude = point?.latitude, longitude = point?.longitude, formattedAddress = address.ifBlank { null },
        travelMode = mode.name, leaveAlertMinutes = buffer, isBacklog = false
    )

    TimelySheet(
        title = if (original.id == 0L) "New block" else "Block",
        onDismiss = { planner.editTask(null) },
        footer = {
            Row(horizontalArrangement = Arrangement.spacedBy(Space.s), verticalAlignment = Alignment.CenterVertically) {
                if (original.id != 0L) {
                    IconAction(Icons.Rounded.Delete, "Delete block", { planner.deleteTask(original) })
                    IconAction(Icons.Rounded.Inbox, "Move to backlog", { planner.moveToBacklog(original); planner.editTask(null) })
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
            Stepper(duration, { duration = it }, 5..600, 5, Dates::formatDuration)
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
            onClear = { point = null; location = ""; address = "" }
        )
        if (point != null) {
            Text("Get there by", style = TimelyType.Caption, color = TimelyColors.TextMuted, modifier = Modifier.padding(top = Space.s, bottom = Space.xs))
            SegmentedControl(TravelMode.entries, mode, { it.label }, { mode = it }, Modifier.fillMaxWidth())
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
