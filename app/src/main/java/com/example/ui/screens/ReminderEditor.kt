package com.example.ui.screens

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CheckBox
import androidx.compose.material.icons.rounded.CheckBoxOutlineBlank
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.example.LocalPermissions
import com.example.data.local.ReminderEntity
import com.example.data.remote.LatLng
import com.example.domain.location.Locations
import com.example.domain.notifications.AppNotifications
import com.example.domain.reminders.Repeat
import com.example.domain.time.Dates
import com.example.ui.components.IconAction
import com.example.ui.components.PrimaryButton
import com.example.ui.components.SegmentedControl
import com.example.ui.components.TimelyChip
import com.example.ui.components.TimelySheet
import com.example.ui.components.ToggleRow
import com.example.ui.theme.Radii
import com.example.ui.theme.Space
import com.example.ui.theme.TimelyColors
import com.example.ui.theme.TimelyType
import com.example.ui.viewmodel.PlannerViewModel
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.time.format.TextStyle
import java.util.Locale

@Composable
private fun Divider() = HorizontalDivider(Modifier.padding(vertical = Space.s), color = TimelyColors.Divider)

@Composable
fun ReminderEditorSheet(planner: PlannerViewModel, original: ReminderEntity) {
    val zone = ZoneId.systemDefault()
    val context = LocalContext.current
    val permissions = LocalPermissions.current
    val places by planner.places.collectAsState()

    var title by remember { mutableStateOf(original.title) }
    var notes by remember { mutableStateOf(original.notes) }
    val initialDue = original.dueAtMillis?.let { Instant.ofEpochMilli(it).atZone(zone).toLocalDateTime() }
    var hasDate by remember { mutableStateOf(initialDue != null) }
    var date by remember { mutableStateOf(initialDue?.toLocalDate() ?: LocalDate.now()) }
    var allDay by remember { mutableStateOf(original.isAllDay) }
    var time by remember {
        mutableStateOf(initialDue?.toLocalTime() ?: LocalTime.now().plusHours(1).withMinute(0).withSecond(0).withNano(0))
    }
    var repeat by remember { mutableStateOf(original.repeatRule) }
    var repeatDetail by remember { mutableStateOf(original.repeatDetail) }
    var until by remember {
        mutableStateOf(original.repeatUntilMillis?.let { Instant.ofEpochMilli(it).atZone(zone).toLocalDate() })
    }
    var pickUntil by remember { mutableStateOf(false) }
    var placeName by remember { mutableStateOf(original.placeName) }
    var placeAddress by remember { mutableStateOf(original.placeAddress) }
    var placePoint by remember {
        mutableStateOf(if (original.placeLatitude != null && original.placeLongitude != null) LatLng(original.placeLatitude, original.placeLongitude) else null)
    }
    var trigger by remember { mutableStateOf(original.placeTrigger) }
    var imageUri by remember { mutableStateOf(original.imageUri) }
    val checklist = remember { mutableStateListOf<String>().apply { addAll(original.checklist.lines().filter { it.isNotBlank() }) } }
    var newItem by remember { mutableStateOf("") }
    var pickDate by remember { mutableStateOf(false) }
    var pickTime by remember { mutableStateOf(false) }

    val imagePicker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri: Uri? ->
        if (uri != null) {
            runCatching { context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION) }
            imageUri = uri.toString()
        }
    }

    fun build(): ReminderEntity {
        val due = if (hasDate) LocalDateTime.of(date, if (allDay) LocalTime.of(9, 0) else time).atZone(zone).toInstant().toEpochMilli() else null
        val items = checklist.toMutableList().apply { if (newItem.isNotBlank()) add(newItem.trim()) }
        val rule = if (hasDate) repeat else Repeat.NONE
        val detail = when (rule) {
            Repeat.NONE -> ""
            // The anchor day survives a short month unless the user moves the date.
            Repeat.MONTHLY ->
                if (original.repeatRule == Repeat.MONTHLY && date == initialDue?.toLocalDate() && repeatDetail.isNotBlank()) repeatDetail
                else date.dayOfMonth.toString()
            else -> repeatDetail
        }
        return original.copy(
            title = title.trim(),
            notes = notes.trim(),
            dueAtMillis = due,
            isAllDay = hasDate && allDay,
            repeatRule = rule,
            repeatDetail = detail,
            // Inclusive: the series may still ring at any time on the last day.
            repeatUntilMillis = until?.takeIf { rule != Repeat.NONE }
                ?.plusDays(1)?.atStartOfDay(zone)?.toInstant()?.toEpochMilli()?.minus(1),
            // A name without coordinates (typed in quick add) is kept; it just can't trigger.
            placeName = placeName,
            placeAddress = placeAddress,
            placeLatitude = placePoint?.latitude,
            placeLongitude = placePoint?.longitude,
            placeTrigger = if (placePoint != null) trigger else ReminderEntity.TRIGGER_NONE,
            imageUri = imageUri,
            checklist = items.joinToString("\n")
        )
    }

    TimelySheet(
        title = if (original.id == 0L) "New reminder" else "Reminder",
        onDismiss = { planner.editReminder(null) },
        footer = {
            Row(horizontalArrangement = Arrangement.spacedBy(Space.s), verticalAlignment = Alignment.CenterVertically) {
                if (original.id != 0L) {
                    IconAction(Icons.Rounded.Delete, "Delete reminder", { planner.deleteReminder(original); planner.editReminder(null) })
                }
                PrimaryButton("Save", {
                    val r = build()
                    planner.saveReminder(r)
                    planner.editReminder(null)
                    if (r.placeTrigger != ReminderEntity.TRIGGER_NONE && !Locations.hasBackground(context)) {
                        if (!Locations.hasPrecise(context)) permissions.location() else permissions.backgroundLocation()
                    }
                    permissions.notifications()
                }, Modifier.weight(1f), enabled = title.isNotBlank())
            }
        }
    ) {
        TimelyField(title, { title = it }, "Title", placeholder = "What to remember")
        TimelyField(notes, { notes = it }, "Notes", placeholder = "Optional", singleLine = false)

        Divider()
        ToggleRow("Date & time", hasDate, { hasDate = it })
        if (hasDate) {
            PickerRow("Date", formatDate(date), { pickDate = true })
            ToggleRow("All day", allDay, { allDay = it })
            if (!allDay) PickerRow("Time", Dates.formatTime(time), { pickTime = true })
            Text("Repeat", style = TimelyType.Caption, color = TimelyColors.TextMuted, modifier = Modifier.padding(top = Space.s, bottom = Space.xs))
            androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(Space.xs)) {
                listOf(Repeat.NONE to "Never", Repeat.DAILY to "Daily", Repeat.WEEKLY to "Weekly", Repeat.MONTHLY to "Monthly", Repeat.YEARLY to "Yearly", Repeat.EVERY_N_DAYS to "Every N days").forEach { (rule, label) ->
                    TimelyChip(label, selected = repeat == rule, onClick = {
                        if (rule != repeat) repeatDetail = when (rule) {
                            Repeat.WEEKLY -> date.dayOfWeek.value.toString()
                            Repeat.EVERY_N_DAYS -> "2"
                            else -> ""
                        }
                        repeat = rule
                    })
                }
            }
            if (repeat == Repeat.WEEKLY) {
                val days = repeatDetail.split(',').mapNotNull { it.trim().toIntOrNull() }.toSet()
                Row(Modifier.fillMaxWidth().padding(top = Space.s), horizontalArrangement = Arrangement.spacedBy(Space.xs)) {
                    DayOfWeek.entries.forEach { d ->
                        val on = d.value in days
                        TimelyChip(d.getDisplayName(TextStyle.NARROW, Locale.getDefault()), Modifier.weight(1f), selected = on, onClick = {
                            val next = if (on) days - d.value else days + d.value
                            repeatDetail = next.ifEmpty { setOf(date.dayOfWeek.value) }.sorted().joinToString(",")
                        })
                    }
                }
            }
            if (repeat == Repeat.EVERY_N_DAYS) {
                com.example.ui.components.Stepper(
                    repeatDetail.toIntOrNull() ?: 2, { repeatDetail = it.toString() }, 1..365, 1
                ) { if (it == 1) "Every day" else "Every $it days" }
            }
            if (repeat != Repeat.NONE) {
                ToggleRow("Ends", until != null, { on -> until = if (on) date.plusMonths(1) else null })
                until?.let { PickerRow("Last day", formatDate(it), { pickUntil = true }) }
            }
            if (!AppNotifications.canPost(context)) {
                Warning("Notifications are off, so this won't alert you.", "Turn on", permissions.notifications)
                com.example.ui.components.TextAction("Open app settings", permissions.openAppSettings)
            }
        }

        Divider()
        Text("Place", style = TimelyType.BodyStrong, color = TimelyColors.TextPrimary)
        PlaceSearchField(
            "Remind me at a place", placeName,
            places.map { PickedPlace(it.name, it.address, LatLng(it.latitude, it.longitude)) },
            onPick = {
                placeName = it.name; placeAddress = it.address; placePoint = it.point
                if (trigger == ReminderEntity.TRIGGER_NONE) trigger = ReminderEntity.TRIGGER_ARRIVE
            },
            onClear = { placePoint = null; placeName = ""; placeAddress = "" },
            // Typed text no longer matches the picked pin, so the pin goes with it.
            onType = { placePoint = null; placeName = it.trim(); placeAddress = "" }
        )
        if (placePoint == null && placeName.isNotBlank()) {
            Text(
                "“$placeName” has no map location yet. Search and pick it to be reminded there.",
                style = TimelyType.Caption, color = TimelyColors.TextMuted, modifier = Modifier.padding(top = Space.s)
            )
        }
        if (placePoint != null) {
            if (!Locations.hasPrecise(context)) {
                Warning("Place reminders need your precise location.", "Allow", permissions.location)
                com.example.ui.components.TextAction("Open app settings", permissions.openAppSettings)
            } else if (!Locations.hasBackground(context)) {
                Warning("Set location to “Allow all the time” or this won't trigger.", "Allow", permissions.backgroundLocation)
            }
            SegmentedControl(
                listOf(ReminderEntity.TRIGGER_ARRIVE, ReminderEntity.TRIGGER_LEAVE), trigger.takeIf { it != ReminderEntity.TRIGGER_NONE } ?: ReminderEntity.TRIGGER_ARRIVE,
                { if (it == ReminderEntity.TRIGGER_ARRIVE) "When I arrive" else "When I leave" }, { trigger = it },
                Modifier.fillMaxWidth().padding(top = Space.s)
            )
            if (hasDate && !allDay) {
                Text(
                    "You'll also get “Leave in 15 min” and “Leave now” alerts to arrive by ${Dates.formatTime(time)}.",
                    style = TimelyType.Caption, color = TimelyColors.TextMuted, modifier = Modifier.padding(top = Space.s)
                )
            }
        }

        Divider()
        Text("Checklist", style = TimelyType.BodyStrong, color = TimelyColors.TextPrimary)
        checklist.forEachIndexed { i, line ->
            val done = line.startsWith("[x] ")
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconAction(if (done) Icons.Rounded.CheckBox else Icons.Rounded.CheckBoxOutlineBlank, if (done) "Uncheck" else "Check", {
                    checklist[i] = if (done) line.removePrefix("[x] ") else "[x] $line"
                }, size = 20.dp)
                Text(line.removePrefix("[x] "), style = TimelyType.Body, color = if (done) TimelyColors.TextMuted else TimelyColors.TextPrimary, modifier = Modifier.weight(1f))
                IconAction(Icons.Rounded.Close, "Remove item", { checklist.removeAt(i) }, tint = TimelyColors.TextMuted, size = 18.dp)
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            TimelyField(newItem, { newItem = it }, "", Modifier.weight(1f), placeholder = "Add item")
            IconAction(Icons.Rounded.Add, "Add item", { if (newItem.isNotBlank()) { checklist.add(newItem.trim()); newItem = "" } })
        }

        Divider()
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Image", style = TimelyType.BodyStrong, color = TimelyColors.TextPrimary, modifier = Modifier.weight(1f))
            if (imageUri.isNotBlank()) com.example.ui.components.TextAction("Remove", { imageUri = "" })
            com.example.ui.components.TextAction(if (imageUri.isBlank()) "Attach" else "Change", {
                imagePicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
            })
        }
        if (imageUri.isNotBlank()) ReminderImage(imageUri)
    }

    if (pickDate) DatePickerSheet(date, { pickDate = false }) { date = it }
    if (pickTime) TimePickerSheet(time, { pickTime = false }) { time = it }
    if (pickUntil) DatePickerSheet(until ?: date, { pickUntil = false }) { until = maxOf(it, date) }
}

@Composable
private fun Warning(text: String, action: String, onAction: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(top = Space.s), verticalAlignment = Alignment.CenterVertically) {
        Text(text, style = TimelyType.Caption, color = TimelyColors.Accent, modifier = Modifier.weight(1f))
        com.example.ui.components.TextAction(action, onAction)
    }
}

@Composable
private fun ReminderImage(uri: String) {
    val context = LocalContext.current
    val bitmap = remember(uri) {
        runCatching {
            context.contentResolver.openInputStream(Uri.parse(uri))?.use { stream ->
                val opts = android.graphics.BitmapFactory.Options().apply { inSampleSize = 4 }
                android.graphics.BitmapFactory.decodeStream(stream, null, opts)
            }
        }.getOrNull()
    }
    if (bitmap != null) {
        Image(
            bitmap.asImageBitmap(), "Attached image",
            Modifier.fillMaxWidth().heightIn(max = 220.dp).padding(top = Space.s).clip(RoundedCornerShape(Radii.Card)),
            contentScale = ContentScale.Crop
        )
    }
}
