package com.example.ui.screens

import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.BarChart
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.FileDownload
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Place
import androidx.compose.material.icons.rounded.Work
import androidx.compose.material.icons.rounded.Loop
import androidx.compose.material.icons.rounded.RadioButtonUnchecked
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.example.LocalPermissions
import com.example.data.local.AppSettingsEntity
import com.example.data.local.HabitEntity
import com.example.domain.ai.ModelManager
import com.example.domain.time.Dates
import com.example.ui.components.IconAction
import com.example.ui.components.ListRow
import com.example.ui.components.PrimaryButton
import com.example.ui.components.SecondaryButton
import com.example.ui.components.Stepper
import com.example.ui.components.TextAction
import com.example.ui.components.TimelySheet
import com.example.ui.components.ToggleRow
import com.example.ui.theme.Space
import com.example.ui.theme.TimelyColors
import com.example.ui.theme.TimelyType
import com.example.ui.viewmodel.PlannerViewModel
import com.example.ui.viewmodel.ProfilePage
import java.time.LocalDate
import kotlinx.coroutines.launch

@Composable
fun ProfileSheet(planner: PlannerViewModel) {
    val chrome by planner.chrome.collectAsState()
    val page = chrome.profilePage
    val title = when (page) {
        null -> "You"
        ProfilePage.HABITS -> "Habits"
        ProfilePage.INSIGHTS -> "Insights"
        ProfilePage.EXPORT -> "Export"
        ProfilePage.SYNC -> "Calendars"
        ProfilePage.SETTINGS -> "Settings"
        ProfilePage.PLACES -> "Places"
    }
    TimelySheet(title, { planner.openProfile(false) },
        onBack = if (page == null) null else ({ planner.openProfilePage(null) })) {
        when (page) {
            null -> ProfileHome(planner)
            ProfilePage.HABITS -> HabitsPage(planner)
            ProfilePage.INSIGHTS -> InsightsPage(planner)
            ProfilePage.EXPORT -> ExportPage(planner)
            ProfilePage.SYNC -> SyncPage(planner)
            ProfilePage.SETTINGS -> SettingsPage(planner)
            ProfilePage.PLACES -> PlacesPage(planner)
        }
    }
}

@Composable
private fun ProfileHome(planner: PlannerViewModel) {
    val settings by planner.settings.collectAsState()
    Text(settings?.displayName?.ifBlank { null } ?: "Timely", style = TimelyType.TitleL, color = TimelyColors.TextPrimary)
    Spacer(Modifier.height(Space.m))
    val chevron: @Composable androidx.compose.foundation.layout.RowScope.() -> Unit = {
        Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, tint = TimelyColors.TextMuted)
    }
    ListRow("Habits", icon = Icons.Rounded.Loop, onClick = { planner.openProfilePage(ProfilePage.HABITS) }, trailing = chevron)
    ListRow("Insights", icon = Icons.Rounded.BarChart, onClick = { planner.openProfilePage(ProfilePage.INSIGHTS) }, trailing = chevron)
    ListRow("Places", icon = Icons.Rounded.Home, onClick = { planner.openProfilePage(ProfilePage.PLACES) }, trailing = chevron)
    ListRow("Calendars", icon = Icons.Rounded.CalendarMonth, onClick = { planner.openProfilePage(ProfilePage.SYNC) }, trailing = chevron)
    ListRow("Export CSV", icon = Icons.Rounded.FileDownload, onClick = { planner.openProfilePage(ProfilePage.EXPORT) }, trailing = chevron)
    ListRow("Settings", icon = Icons.Rounded.Settings, onClick = { planner.openProfilePage(ProfilePage.SETTINGS) }, trailing = chevron)
}

@Composable
private fun HabitsPage(planner: PlannerViewModel) {
    val habits by planner.habits.collectAsState()
    val today = Dates.today()
    var newTitle by remember { mutableStateOf("") }
    if (habits.isEmpty()) Text("No habits yet. Add one below to build a streak.", style = TimelyType.Caption, color = TimelyColors.TextMuted)
    habits.forEach { h ->
        val done = today in h.completedDatesCsv.split(",")
        ListRow(
            h.title,
            supporting = "${h.currentStreak} day streak · best ${h.bestStreak} · ${h.frequencyPerWeek}× a week",
            onClick = { planner.toggleHabitToday(h) },
            trailing = {
                Icon(if (done) Icons.Rounded.CheckCircle else Icons.Rounded.RadioButtonUnchecked, if (done) "Done today" else "Not done", tint = if (done) TimelyColors.Accent else TimelyColors.TextMuted)
                IconAction(Icons.Rounded.Delete, "Delete habit", { planner.deleteHabit(h) }, tint = TimelyColors.TextMuted)
            }
        )
        WeekDots(h)
    }
    Spacer(Modifier.height(Space.m))
    Row(verticalAlignment = Alignment.CenterVertically) {
        TimelyField(newTitle, { newTitle = it }, "New habit", Modifier.weight(1f), placeholder = "e.g. Read 20 pages")
        Spacer(Modifier.width(Space.s))
        TextAction("Add", { if (newTitle.isNotBlank()) { planner.saveHabit(HabitEntity(title = newTitle.trim())); newTitle = "" } })
    }
}

@Composable
private fun WeekDots(h: HabitEntity) {
    val dates = h.completedDatesCsv.split(",").toSet()
    Row(Modifier.padding(start = Space.l, bottom = Space.s), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        for (i in 6 downTo 0) {
            val d = LocalDate.now().minusDays(i.toLong()).toString()
            Box(Modifier.size(8.dp).clip(CircleShape).background(if (d in dates) TimelyColors.TextPrimary else TimelyColors.Raised))
        }
    }
}

@Composable
private fun InsightsPage(planner: PlannerViewModel) {
    val tasks by planner.tasks.collectAsState()
    val rituals by planner.rituals.collectAsState()
    val week = (0..6).map { LocalDate.now().minusDays(it.toLong()).toString() }.reversed()
    val inWeek = tasks.filter { it.dateString in week && !it.isBacklog }
    val done = inWeek.filter { it.isCompleted }
    Row(horizontalArrangement = Arrangement.spacedBy(Space.s)) {
        Stat("Done", "${done.size}/${inWeek.size}", Modifier.weight(1f))
        Stat("Focused", Dates.formatDuration(done.sumOf { it.actualMinutesSpent }), Modifier.weight(1f))
        Stat("Wrap-ups", "${rituals.count { it.dateString in week && it.eveningWrapupCompleted }}", Modifier.weight(1f))
    }
    Spacer(Modifier.height(Space.xl))
    Text("Planned vs done, last 7 days", style = TimelyType.Caption, color = TimelyColors.TextMuted)
    Spacer(Modifier.height(Space.s))
    val max = week.maxOf { d -> inWeek.filter { it.dateString == d }.sumOf { it.durationMinutes } }.coerceAtLeast(60)
    Row(Modifier.fillMaxWidth().height(140.dp), horizontalArrangement = Arrangement.spacedBy(Space.s), verticalAlignment = Alignment.Bottom) {
        week.forEach { d ->
            val planned = inWeek.filter { it.dateString == d }.sumOf { it.durationMinutes }
            val actual = inWeek.filter { it.dateString == d && it.isCompleted }.sumOf { it.actualMinutesSpent }
            Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                Box(Modifier.fillMaxWidth().height((110 * planned / max).dp.coerceAtLeast(2.dp)).clip(RoundedCornerShape(6.dp)).background(TimelyColors.Raised), contentAlignment = Alignment.BottomCenter) {
                    Box(Modifier.fillMaxWidth().height((110 * actual.coerceAtMost(planned.coerceAtLeast(actual)) / max).dp).clip(RoundedCornerShape(6.dp)).background(TimelyColors.TextPrimary))
                }
                Text(LocalDate.parse(d).dayOfWeek.name.take(1), style = TimelyType.Caption, color = TimelyColors.TextMuted)
            }
        }
    }
}

@Composable
private fun Stat(label: String, value: String, modifier: Modifier) {
    Column(modifier) {
        Text(value, style = TimelyType.MonoM, color = TimelyColors.TextPrimary)
        Text(label, style = TimelyType.Caption, color = TimelyColors.TextMuted)
    }
}

@Composable
private fun ExportPage(planner: PlannerViewModel) {
    val context = LocalContext.current
    Text("Tasks and habits as a CSV file you can open in any spreadsheet.", style = TimelyType.Body, color = TimelyColors.TextSecondary)
    Spacer(Modifier.height(Space.l))
    PrimaryButton("Share CSV", {
        val csv = planner.buildCsv()
        val file = java.io.File(context.cacheDir, "timely-export.csv").apply { writeText(csv) }
        val uri = androidx.core.content.FileProvider.getUriForFile(context, "${context.packageName}.files", file)
        val send = Intent(Intent.ACTION_SEND).apply {
            type = "text/csv"
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(Intent.createChooser(send, "Export"))
    }, Modifier.fillMaxWidth(), icon = Icons.Rounded.FileDownload)
}

@Composable
internal fun SyncPage(planner: PlannerViewModel) {
    val chrome by planner.chrome.collectAsState()
    val subs by planner.subscriptions.collectAsState()
    val permissions = LocalPermissions.current
    var url by remember { mutableStateOf("") }
    val context = LocalContext.current
    var asked by remember { mutableStateOf(false) }
    LifecycleResumeEffect(Unit) {
        if (planner.hasDeviceCalendarPermission()) planner.scanDeviceCalendars()
        onPauseOrDispose {}
    }
    chrome.toast?.let { message ->
        Text(message.message, style = TimelyType.Label, color = TimelyColors.Accent)
        message.undo?.let { undo -> TextAction("Undo", { undo(); planner.clearToast(message.id) }) }
        LaunchedEffect(message.id) { kotlinx.coroutines.delay(5000); planner.clearToast(message.id) }
    }

    var pendingId by remember { mutableStateOf<Long?>(null) }
    var removing by remember { mutableStateOf(false) }
    subs.firstOrNull { it.id == pendingId }?.let { calendar ->
        val action = if (removing) "Remove" else "Disable"
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { pendingId = null },
            title = { Text("$action ${calendar.label}?") },
            text = {
                Text("Timely will delete all events from this calendar, including completed history and local edits. " +
                    "Syncing again cannot restore that history or those edits. The source calendar is unchanged.")
            },
            confirmButton = {
                TextAction(action, {
                    pendingId = null
                    if (removing) planner.disconnectCalendar(calendar.id)
                    else planner.setCalendarEnabled(calendar, false)
                }, enabled = !chrome.isSyncing)
            },
            dismissButton = { TextAction("Cancel", { pendingId = null }) }
        )
    }
    subs.forEach { s ->
        ListRow(
            s.label,
            supporting = when {
                s.lastErrorMessage.isNotBlank() -> s.lastErrorMessage
                s.lastSyncedAtMillis > 0 -> "${s.lastEventCount} events"
                else -> "Not synced yet"
            },
            trailing = {
                androidx.compose.material3.Switch(s.isEnabled, { enabled ->
                    if (enabled) planner.setCalendarEnabled(s, true)
                    else { removing = false; pendingId = s.id }
                }, enabled = !chrome.isSyncing)
                IconAction(Icons.Rounded.Delete, "Remove calendar", { removing = true; pendingId = s.id }, tint = TimelyColors.TextMuted)
            }
        )
    }
    if (subs.isNotEmpty()) SecondaryButton(if (chrome.isSyncing) "Syncing…" else "Sync now", planner::syncAllCalendars, Modifier.fillMaxWidth().padding(vertical = Space.s), enabled = !chrome.isSyncing)

    Text("On this phone", style = TimelyType.BodyStrong, color = TimelyColors.TextPrimary, modifier = Modifier.padding(top = Space.l))
    if (!planner.hasDeviceCalendarPermission()) {
        Text("Google, Samsung, Outlook and other calendars synced to Android.", style = TimelyType.Label, color = TimelyColors.TextMuted)
        Spacer(Modifier.height(Space.m))
        SecondaryButton(if (asked) "Open permissions" else "Find calendars", {
            if (asked) context.startActivity(Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS, android.net.Uri.parse("package:${context.packageName}")))
            else { asked = true; permissions.calendar() }
        }, Modifier.fillMaxWidth(), icon = Icons.Rounded.CalendarMonth)
    } else {
        val connected = subs.map { it.deviceCalendarId }.toSet()
        chrome.deviceCalendars.filter { it.id !in connected }.forEach { c ->
            ListRow(c.displayName, supporting = c.subtitle, trailing = { TextAction("Add", { planner.connectDeviceCalendar(c) }, enabled = !chrome.isSyncing) })
        }
        if (chrome.deviceCalendarsScanned && chrome.deviceCalendars.all { it.id in connected }) {
            Text(if (chrome.deviceCalendars.isEmpty()) "No calendars found. Turn on calendar sync in your calendar app or use a link below." else "All phone calendars added.", style = TimelyType.Caption, color = TimelyColors.TextMuted)
        }
    }

    Text("Subscribe by link", style = TimelyType.BodyStrong, color = TimelyColors.TextPrimary, modifier = Modifier.padding(top = Space.l))
    TimelyField(url, { url = it }, ".ics or webcal link", placeholder = "https://…", keyboardType = KeyboardType.Uri)
    SecondaryButton("Subscribe", { planner.connectCalendar(url.trim()); url = "" }, Modifier.fillMaxWidth(), enabled = url.isNotBlank() && !chrome.isSyncing)
}

@Composable
private fun SettingsPage(planner: PlannerViewModel) {
    val settings by planner.settings.collectAsState()
    val places by planner.places.collectAsState()
    val s = settings ?: AppSettingsEntity()
    val scope = rememberCoroutineScope()
    // Keyed on load only: saving the trimmed name must not rewrite the field mid-typing (it ate spaces).
    var name by remember(settings != null) { mutableStateOf(s.displayName) }
    var server by remember(s.routingServerUrl) { mutableStateOf(s.routingServerUrl) }
    var testResult by remember { mutableStateOf<String?>(null) }

    TimelyField(name, { name = it; planner.updateSettings { st -> st.copy(displayName = it.trim()) } }, "Your name", placeholder = "Optional")

    Text("Leave alerts", style = TimelyType.BodyStrong, color = TimelyColors.TextPrimary, modifier = Modifier.padding(top = Space.l))
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text("Arrive early by", style = TimelyType.Body, color = TimelyColors.TextSecondary)
            Text("Default buffer for place reminders", style = TimelyType.Caption, color = TimelyColors.TextMuted)
        }
        Stepper(s.leaveBufferMinutes, { v -> planner.updateSettings { it.copy(leaveBufferMinutes = v) } }, 0..60, 5, "arrive early") { "$it min" }
    }
    ToggleRow("Notifications", s.notificationsEnabled, { v -> planner.updateSettings { it.copy(notificationsEnabled = v) } })
    ToggleRow("Block reminders", s.taskRemindersEnabled, { v -> planner.updateSettings { it.copy(taskRemindersEnabled = v) } }, supporting = "${s.reminderLeadMinutes} min before a block starts")

    Text("Working hours", style = TimelyType.BodyStrong, color = TimelyColors.TextPrimary, modifier = Modifier.padding(top = Space.l))
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text("Day starts", style = TimelyType.Body, color = TimelyColors.TextSecondary, modifier = Modifier.weight(1f))
        Stepper(s.dayStartMinutes, { v -> planner.updateSettings { it.copy(dayStartMinutes = v) } }, 0..(s.dayEndMinutes - 60), 30, "day start") { Dates.formatTime(it) }
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text("Day ends", style = TimelyType.Body, color = TimelyColors.TextSecondary, modifier = Modifier.weight(1f))
        Stepper(s.dayEndMinutes, { v -> planner.updateSettings { it.copy(dayEndMinutes = v) } }, (s.dayStartMinutes + 60)..1439, 30, "day end") { Dates.formatTime(it) }
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text("Default focus", style = TimelyType.Body, color = TimelyColors.TextSecondary, modifier = Modifier.weight(1f))
        Stepper(s.defaultFocusMinutes, { v -> planner.updateSettings { it.copy(defaultFocusMinutes = v) } }, 5..120, 5, "default focus") { "$it min" }
    }

    Text("Routing", style = TimelyType.BodyStrong, color = TimelyColors.TextPrimary, modifier = Modifier.padding(top = Space.l))
    TimelyField(server, { server = it; testResult = null }, "Valhalla server", keyboardType = KeyboardType.Uri)
    Row(horizontalArrangement = Arrangement.spacedBy(Space.s), verticalAlignment = Alignment.CenterVertically) {
        SecondaryButton("Test connection", {
            testResult = "Testing…"
            scope.launch {
                val ok = planner.testRoutingServer(server.trim())
                testResult = if (ok) "Connected" else "Couldn't reach that server"
            }
        })
        TextAction("Save", {
            planner.updateSettings { it.copy(routingServerUrl = server.trim().trimEnd('/')) }
            planner.toast("Routing server saved")
        }, enabled = server.trim().startsWith("https://"))
        TextAction("Reset", {
            server = AppSettingsEntity.DEFAULT_ROUTING_URL
            planner.updateSettings { it.copy(routingServerUrl = AppSettingsEntity.DEFAULT_ROUTING_URL) }
        })
    }
    if (server.isNotBlank() && !server.trim().startsWith("https://")) {
        Text("The address needs to start with https://", style = TimelyType.Caption, color = TimelyColors.Accent)
    }
    testResult?.let { Text(it, style = TimelyType.Caption, color = TimelyColors.TextMuted) }
    Text("Map data © OpenStreetMap contributors · Tiles: OpenFreeMap", style = TimelyType.Caption, color = TimelyColors.TextDisabled, modifier = Modifier.padding(top = Space.s))

    OnDeviceAiSection(planner)

    ListRow("Places", supporting = "Home, work and saved places", icon = Icons.Rounded.Home,
        onClick = { planner.openProfilePage(ProfilePage.PLACES) },
        trailing = { Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, tint = TimelyColors.TextMuted) })
}

/**
 * Home and Work get fixed slots because leave times, "Head home after" and Focus rules start
 * from them. Anything else is a free-named bookmark.
 */
@Composable
private fun PlacesPage(planner: PlannerViewModel) {
    val places by planner.places.collectAsState()
    Text(
        "Timely measures trips from where you are. When your location is off it starts from Home instead.",
        style = TimelyType.Caption, color = TimelyColors.TextMuted
    )
    listOf("Home" to Icons.Rounded.Home, "Work" to Icons.Rounded.Work).forEach { (slot, icon) ->
        val current = places.firstOrNull { it.name.equals(slot, true) }
        var changing by remember(current?.id) { mutableStateOf(false) }
        Spacer(Modifier.height(Space.m))
        if (current != null && !changing) {
            ListRow(slot, supporting = current.address, icon = icon, onClick = { changing = true }, trailing = {
                IconAction(Icons.Rounded.Delete, "Remove $slot", { planner.deletePlace(current) }, tint = TimelyColors.TextMuted)
            })
        } else {
            PlaceSearchField("$slot address", "", emptyList(), onPick = { p ->
                planner.savePlace(slot, p.address, p.point.latitude, p.point.longitude, id = current?.id ?: 0L)
                changing = false
            }, onClear = {})
            if (changing) TextAction("Cancel", { changing = false })
        }
    }
    val others = places.filterNot { it.name.equals("Home", true) || it.name.equals("Work", true) }
    Text("Saved places", style = TimelyType.BodyStrong, color = TimelyColors.TextPrimary, modifier = Modifier.padding(top = Space.l))
    if (others.isEmpty()) Text("Nothing saved yet. Add places like Gym or School below.", style = TimelyType.Caption, color = TimelyColors.TextMuted)
    others.forEach { p ->
        ListRow(p.name, supporting = p.address, icon = Icons.Rounded.Place, trailing = {
            IconAction(Icons.Rounded.Delete, "Delete ${p.name}", { planner.deletePlace(p) }, tint = TimelyColors.TextMuted)
        })
    }
    var name by remember { mutableStateOf("") }
    var picked by remember { mutableStateOf<PickedPlace?>(null) }
    var saves by remember { mutableIntStateOf(0) }
    val reserved = name.trim().let { it.equals("Home", true) || it.equals("Work", true) }
    TimelyField(name, { name = it }, "Name", placeholder = "e.g. Gym, Mum's, School")
    if (reserved) Text("Set ${name.trim()} in its slot above.", style = TimelyType.Caption, color = TimelyColors.Accent)
    // Keyed so the search box empties after each save.
    androidx.compose.runtime.key(saves) {
        PlaceSearchField("Address", "", emptyList(), onPick = { picked = it; if (name.isBlank()) name = it.name }, onClear = { picked = null })
    }
    PrimaryButton("Save place", {
        picked?.let { planner.savePlace(name.trim().ifBlank { it.name }, it.address, it.point.latitude, it.point.longitude) }
        name = ""; picked = null; saves++
    }, Modifier.fillMaxWidth(), enabled = picked != null && !reserved)
}

/**
 * MiniLM is always there. The generative model (Smart add for messy sentences, Plan my day, the
 * travel brief) is one tap away: a public download, no account.
 */
@Composable
private fun OnDeviceAiSection(planner: PlannerViewModel) {
    val state by planner.aiState.collectAsState()
    val enabled by planner.aiEnabled.collectAsState()
    val scope = rememberCoroutineScope()
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) scope.launch {
            planner.toast(if (planner.ai.import(uri)) "Model imported" else "That file isn't a MediaPipe .task model")
        }
    }

    Text("On-device AI", style = TimelyType.BodyStrong, color = TimelyColors.TextPrimary, modifier = Modifier.padding(top = Space.l))
    ToggleRow("Use AI", enabled, planner.ai::setEnabled,
        supporting = "Runs on this phone. Nothing you type is sent anywhere.")
    when (val st = state) {
        is ModelManager.State.Ready -> {
            Text("Smart model ready · ${st.sizeBytes / 1_000_000} MB. Smart add, Plan my day and the travel brief use it.",
                style = TimelyType.Caption, color = TimelyColors.TextSecondary)
            TextAction("Remove smart model", planner.ai::delete)
        }
        is ModelManager.State.Downloading -> {
            Text(
                if (st.bytes > 0) "Downloading ${(st.fraction * 100).toInt()}% of ${st.total / 1_000_000} MB · Wi-Fi only" else "Waiting for Wi-Fi…",
                style = TimelyType.Label, color = TimelyColors.TextSecondary
            )
            Spacer(Modifier.height(Space.s))
            LinearProgressIndicator(
                progress = { st.fraction },
                modifier = Modifier.fillMaxWidth().height(4.dp).clip(CircleShape),
                color = TimelyColors.Accent, trackColor = TimelyColors.Raised, drawStopIndicator = {}
            )
            TextAction("Cancel download", planner.ai::cancelDownload)
        }
        is ModelManager.State.Importing -> Text("Importing ${st.bytes / 1_000_000} MB…", style = TimelyType.Label, color = TimelyColors.TextSecondary)
        else -> {
            Text(
                "Built in: understands times, places and appointments. Add the smart model (Qwen 2.5, about 1.6 GB, free, no account) to read messy sentences and plan your day.",
                style = TimelyType.Caption, color = TimelyColors.TextMuted
            )
            if (st is ModelManager.State.Failed) Text(st.message, style = TimelyType.Caption, color = TimelyColors.Accent)
            Spacer(Modifier.height(Space.s))
            Row(horizontalArrangement = Arrangement.spacedBy(Space.s), verticalAlignment = Alignment.CenterVertically) {
                PrimaryButton("Download smart model", planner.ai::download, Modifier.weight(1f))
                SecondaryButton("Import", { picker.launch(arrayOf("*/*")) })
            }
        }
    }
}
