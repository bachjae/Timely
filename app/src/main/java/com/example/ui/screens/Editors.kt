package com.example.ui.screens

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CheckBox
import androidx.compose.material.icons.rounded.CheckBoxOutlineBlank
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Inbox
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.snapshots.SnapshotStateList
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
import com.example.data.local.TaskBlockEntity
import com.example.data.remote.LatLng
import com.example.domain.isReturnLegOf
import com.example.domain.reminders.CategoryClassifier
import com.example.domain.location.Locations
import com.example.domain.reminders.Repeat
import com.example.domain.time.Dates
import com.example.domain.travel.TravelMode
import com.example.ui.components.IconAction
import com.example.ui.components.PrimaryButton
import com.example.ui.components.SegmentedControl
import com.example.ui.components.Stepper
import com.example.ui.components.TimelyChip
import com.example.ui.components.TimelySheet
import com.example.ui.components.ToggleRow
import com.example.ui.theme.Radii
import com.example.ui.theme.Space
import com.example.ui.theme.TimelyColors
import com.example.ui.theme.TimelyType
import com.example.ui.viewmodel.PlannerViewModel
import com.example.ui.viewmodel.ReminderShortcut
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

// ---------------------------------------------------------------- Reminder editor

@Composable
fun ReminderEditorSheet(planner: PlannerViewModel, original: ReminderEntity, shortcut: ReminderShortcut? = null) {
    val repeatRequest = remember { BringIntoViewRequester() }
    var shortcutHandled by rememberSaveable { mutableStateOf(false) }
    val zone = ZoneId.systemDefault()
    val context = LocalContext.current
    val permissions = LocalPermissions.current
    val places by planner.places.collectAsState()

    var title by rememberSaveable(original) { mutableStateOf(original.title) }
    var notes by rememberSaveable(original) { mutableStateOf(original.notes) }
    val initialDue = original.dueAtMillis?.let { Instant.ofEpochMilli(it).atZone(zone).toLocalDateTime() }
    var hasDate by rememberSaveable(original) { mutableStateOf(initialDue != null || shortcut == ReminderShortcut.REPEAT) }
    var date by rememberSaveable(original) { mutableStateOf(initialDue?.toLocalDate() ?: LocalDate.now()) }
    var allDay by rememberSaveable(original) { mutableStateOf(original.isAllDay) }
    var time by rememberSaveable(original) {
        mutableStateOf(initialDue?.toLocalTime() ?: LocalTime.now().plusHours(1).withMinute(0).withSecond(0).withNano(0))
    }
    var repeat by rememberSaveable(original) { mutableStateOf(original.repeatRule) }
    var repeatDetail by rememberSaveable(original) { mutableStateOf(original.repeatDetail) }
    var placeName by rememberSaveable(original) { mutableStateOf(original.placeName) }
    var placeAddress by rememberSaveable(original) { mutableStateOf(original.placeAddress) }
    var placePoint by rememberSaveable(original, stateSaver = LatLngSaver) {
        mutableStateOf(if (original.placeLatitude != null && original.placeLongitude != null) LatLng(original.placeLatitude, original.placeLongitude) else null)
    }
    var trigger by rememberSaveable(original) { mutableStateOf(original.placeTrigger) }
    var imageUri by rememberSaveable(original) { mutableStateOf(original.imageUri) }
    val checklist = rememberSaveable(original, saver = ChecklistSaver) {
        mutableStateListOf<String>().apply { addAll(original.checklist.lines().filter { it.isNotBlank() }) }
    }
    var newItem by rememberSaveable(original) { mutableStateOf("") }
    var pickDate by rememberSaveable(original) { mutableStateOf(false) }
    var pickTime by rememberSaveable(original) { mutableStateOf(false) }

    val imagePicker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri: Uri? ->
        if (uri != null) {
            runCatching { context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION) }
            imageUri = uri.toString()
        }
    }

    LaunchedEffect(shortcut) {
        if (!shortcutHandled) {
            shortcutHandled = true
            when (shortcut) {
                ReminderShortcut.TIME -> pickTime = true
                ReminderShortcut.IMAGE -> imagePicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                else -> Unit
            }
        }
    }

    fun build(): ReminderEntity {
        val due = if (hasDate) LocalDateTime.of(date, if (allDay) LocalTime.of(9, 0) else time).atZone(zone).toInstant().toEpochMilli() else null
        val items = checklist.toMutableList().apply { if (newItem.isNotBlank()) add(newItem.trim()) }
        return original.copy(
            title = title.trim(),
            notes = notes.trim(),
            dueAtMillis = due,
            isAllDay = hasDate && allDay,
            repeatRule = if (hasDate) repeat else Repeat.NONE,
            repeatDetail = if (hasDate) repeatDetail else "",
            // A place that couldn't be found on the map keeps its name, without an arrival alert.
            placeName = placeName.trim(),
            placeAddress = if (placePoint != null) placeAddress else "",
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
            if (shortcut == ReminderShortcut.REPEAT) LaunchedEffect(Unit) { repeatRequest.bringIntoView() }
            androidx.compose.foundation.layout.FlowRow(
                modifier = Modifier.bringIntoViewRequester(repeatRequest),
                horizontalArrangement = Arrangement.spacedBy(Space.xs)
            ) {
                val basic = listOf(Repeat.NONE to "Never", Repeat.DAILY to "Daily", Repeat.WEEKLY to "Weekly", Repeat.MONTHLY to "Monthly", Repeat.YEARLY to "Yearly")
                // A repeat typed in quick add ("every other week") keeps its own chip, so it isn't lost.
                if (basic.none { it.first == repeat }) TimelyChip(Repeat.label(repeat, repeatDetail), selected = true, onClick = {})
                basic.forEach { (rule, label) ->
                    TimelyChip(label, selected = repeat == rule, onClick = {
                        // Tapping the rule already chosen keeps its picked weekdays.
                        if (repeat != rule) {
                            repeat = rule
                            repeatDetail = if (rule == Repeat.WEEKLY) date.dayOfWeek.value.toString() else ""
                        }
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
        }

        Divider()
        Text("Place", style = TimelyType.BodyStrong, color = TimelyColors.TextPrimary)
        PlaceSearchField(
            "Remind me at a place", placeName,
            places.map { PickedPlace(it.name, it.address, LatLng(it.latitude, it.longitude)) },
            requestFocus = shortcut == ReminderShortcut.PLACE,
            onPick = {
                placeName = it.name; placeAddress = it.address; placePoint = it.point
                if (trigger == ReminderEntity.TRIGGER_NONE) trigger = ReminderEntity.TRIGGER_ARRIVE
            },
            onClear = { placePoint = null; placeName = ""; placeAddress = "" }
        )
        if (placePoint != null) {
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
                IconAction(if (done) Icons.Rounded.CheckBox else Icons.Rounded.CheckBoxOutlineBlank, (if (done) "Uncheck " else "Check ") + line.removePrefix("[x] "), {
                    checklist[i] = if (done) line.removePrefix("[x] ") else "[x] $line"
                }, size = 20.dp)
                Text(line.removePrefix("[x] "), style = TimelyType.Body, color = if (done) TimelyColors.TextMuted else TimelyColors.TextPrimary, modifier = Modifier.weight(1f))
                IconAction(Icons.Rounded.Close, "Remove " + line.removePrefix("[x] "), { checklist.removeAt(i) }, tint = TimelyColors.TextMuted, size = 18.dp)
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            TimelyField(newItem, { newItem = it }, "", Modifier.weight(1f), placeholder = "Add item", requestFocus = shortcut == ReminderShortcut.CHECKLIST,
                onDone = { if (newItem.isNotBlank()) { checklist.add(newItem.trim()); newItem = "" } })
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
    if (pickTime) TimePickerSheet(time, { pickTime = false }) {
        if (!hasDate && it.isBefore(LocalTime.now())) date = LocalDate.now().plusDays(1)
        time = it
        allDay = false
        hasDate = true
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

// ---------------------------------------------------------------- Task editor

private val categories = listOf("Deep Work", "Work", "Essential", "Health", "Exercise", "Home", "Relationship")

@Composable
fun TaskEditorSheet(planner: PlannerViewModel, original: TaskBlockEntity) {
    val context = LocalContext.current
    val permissions = LocalPermissions.current
    val places by planner.places.collectAsState()
    var title by rememberSaveable(original) { mutableStateOf(original.title) }
    var notes by rememberSaveable(original) { mutableStateOf(original.notes) }
    var category by rememberSaveable(original) { mutableStateOf(original.category) }
    // New blocks follow the title ("gym" -> Exercise) until a category is picked by hand.
    var categoryPicked by rememberSaveable(original) { mutableStateOf(original.id != 0L) }
    var date by rememberSaveable(original) {
        mutableStateOf(Dates.parseOrNull(original.dateString)?.takeIf { !original.isBacklog } ?: LocalDate.now())
    }
    var start by rememberSaveable(original) { mutableStateOf(original.startTimeMinutes) }
    var duration by rememberSaveable(original) { mutableStateOf(original.durationMinutes) }
    var pinned by rememberSaveable(original) { mutableStateOf(original.isPinned) }
    var location by rememberSaveable(original) { mutableStateOf(original.location) }
    LaunchedEffect(title, location) {
        if (!categoryPicked && title.isNotBlank()) category = CategoryClassifier.classify(title, location)
    }
    var point by rememberSaveable(original, stateSaver = LatLngSaver) { mutableStateOf(if (original.latitude != null && original.longitude != null) LatLng(original.latitude, original.longitude) else null) }
    var address by rememberSaveable(original) { mutableStateOf(original.formattedAddress.orEmpty()) }
    var mode by rememberSaveable(original) { mutableStateOf(TravelMode.from(original.travelMode)) }
    val tasks by planner.tasks.collectAsState()
    var returnHome by rememberSaveable(original) { mutableStateOf(original.id != 0L && tasks.any { it.isReturnLegOf(original.id) }) }
    var buffer by rememberSaveable(original) { mutableStateOf(original.leaveAlertMinutes) }
    var pickDate by rememberSaveable(original) { mutableStateOf(false) }
    var pickTime by rememberSaveable(original) { mutableStateOf(false) }
    val isCalendar = original.calendarSource != "LOCAL"
    val home = places.firstOrNull { it.name.equals("Home", true) }
    // Not for Home itself (by name or by point), nor for calendar imports, which are
    // replaced on every sync.
    val atHome = location.equals("Home", true) ||
        (home != null && point?.latitude == home.latitude && point?.longitude == home.longitude)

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
                    // A finished block stays in its day's history; one already in Backlog has nowhere to go.
                    if (!original.isBacklog && !original.isCompleted && !isCalendar) {
                        IconAction(Icons.Rounded.Inbox, "Move to backlog", { planner.moveToBacklog(original); planner.editTask(null) })
                    }
                }
                PrimaryButton("Save", {
                    planner.saveTask(build(), returnHome = returnHome && point != null && !atHome)
                    if (point != null && !Locations.hasPrecise(context)) permissions.location()
                    permissions.notifications()
                }, Modifier.weight(1f), enabled = title.isNotBlank())
            }
        }
    ) {
        if (isCalendar) {
            Text("From your calendar. Edits stay on this device.", style = TimelyType.Caption, color = TimelyColors.TextMuted)
        }
        if (original.isBacklog) {
            Text("In Backlog. Pick a date and time, then Save to place it.", style = TimelyType.Caption, color = TimelyColors.TextMuted)
        }
        TimelyField(title, { title = it }, "Title", placeholder = "What are you doing?")
        PickerRow("Date", formatDate(date), { pickDate = true })
        PickerRow("Starts", Dates.formatTime(start), { pickTime = true })
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Duration", style = TimelyType.Body, color = TimelyColors.TextSecondary, modifier = Modifier.weight(1f))
            Stepper(duration, { duration = it }, 5..600, 5, "duration", Dates::formatDuration)
        }
        ToggleRow("Pin to this time", pinned, { pinned = it }, supporting = "Auto-plan won't move it")

        Text("Category", style = TimelyType.Caption, color = TimelyColors.TextMuted, modifier = Modifier.padding(top = Space.s, bottom = Space.xs))
        androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(Space.xs), verticalArrangement = Arrangement.spacedBy(Space.xs)) {
            categories.forEach { c -> TimelyChip(c, selected = category == c, onClick = { category = c; categoryPicked = true }) }
        }

        Divider()
        Text("Where", style = TimelyType.BodyStrong, color = TimelyColors.TextPrimary)
        PlaceSearchField(
            "Location", location,
            places.map { PickedPlace(it.name, it.address, LatLng(it.latitude, it.longitude)) },
            onPick = { location = it.name; address = it.address; point = it.point; if (it.name.equals("Home", true)) returnHome = false },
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
                Stepper(buffer, { buffer = it }, 0..60, 5, "buffer") { "$it min" }
            }
            if (!atHome && original.calendarSource == "LOCAL") {
                ToggleRow(
                    "Head home after", returnHome, { on ->
                        if (on && home == null) {
                            planner.toast("Add your home address first")
                            planner.openProfile(true); planner.openProfilePage(com.example.ui.viewmodel.ProfilePage.PLACES)
                        } else returnHome = on
                    },
                    supporting = if (home == null) "Add Home in You › Places" else "Adds the trip home and tells you when to leave"
                )
            }
        }

        Divider()
        TimelyField(notes, { notes = it }, "Notes", placeholder = "Optional", singleLine = false)
    }

    if (pickDate) DatePickerSheet(date, { pickDate = false }) { date = it }
    if (pickTime) TimePickerSheet(LocalTime.of(start / 60 % 24, start % 60), { pickTime = false }) { start = it.hour * 60 + it.minute }
}

/** Unsaved edits survive rotation: a picked point and a checklist aren't Bundle types on their own. */
private val LatLngSaver = Saver<LatLng?, DoubleArray>(
    save = { p -> p?.let { doubleArrayOf(it.latitude, it.longitude) } ?: DoubleArray(0) },
    restore = { a -> if (a.size == 2) LatLng(a[0], a[1]) else null }
)

// A leading marker keeps the saved list non-empty: an empty one isn't saved at all, so deleting
// every item and rotating would bring the original items back.
private val ChecklistSaver = Saver<SnapshotStateList<String>, ArrayList<String>>(
    save = { ArrayList<String>(it.size + 1).apply { add("#"); addAll(it) } },
    restore = { saved -> mutableStateListOf<String>().apply { addAll(saved.drop(1)) } }
)
