package com.example.ui.screens

import android.content.Intent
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
import androidx.compose.material.icons.rounded.Loop
import androidx.compose.material.icons.rounded.RadioButtonUnchecked
import androidx.compose.material.icons.rounded.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.LocalPermissions
import com.example.data.local.AppSettingsEntity
import com.example.data.local.HabitEntity
import com.example.domain.ai.ModelManager
import com.example.domain.schedule.HabitStreaks
import com.example.domain.schedule.WorkHours
import com.example.domain.time.Dates
import com.example.ui.components.IconAction
import com.example.ui.components.ListRow
import com.example.ui.components.PrimaryButton
import com.example.ui.components.SecondaryButton
import com.example.ui.components.Stepper
import com.example.ui.components.TextAction
import com.example.ui.components.TimelySheet
import com.example.ui.components.ToggleRow
import com.example.ui.screens.onboarding.ClockStepper
import com.example.ui.screens.onboarding.WorkHoursControls
import com.example.ui.screens.onboarding.clampWorkToDay
import com.example.ui.theme.Space
import com.example.ui.theme.TimelyColors
import com.example.ui.theme.TimelyType
import com.example.ui.viewmodel.PlannerViewModel
import com.example.ui.viewmodel.ProfilePage
import kotlinx.coroutines.launch
import java.time.LocalDate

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
    }
    TimelySheet(title, { if (page != null) planner.openProfilePage(null) else planner.openProfile(false) }) {
        if (page != null) {
            TextAction("‹ Back", { planner.openProfilePage(null) })
        }
        when (page) {
            null -> ProfileHome(planner)
            ProfilePage.HABITS -> HabitsPage(planner)
            ProfilePage.INSIGHTS -> InsightsPage(planner)
            ProfilePage.EXPORT -> ExportPage(planner)
            ProfilePage.SYNC -> SyncPage(planner)
            ProfilePage.SETTINGS -> SettingsPage(planner)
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
    ListRow("Calendars", icon = Icons.Rounded.CalendarMonth, onClick = { planner.openProfilePage(ProfilePage.SYNC) }, trailing = chevron)
    ListRow("Export CSV", icon = Icons.Rounded.FileDownload, onClick = { planner.openProfilePage(ProfilePage.EXPORT) }, trailing = chevron)
    ListRow("Settings", icon = Icons.Rounded.Settings, onClick = { planner.openProfilePage(ProfilePage.SETTINGS) }, trailing = chevron)
}

@Composable
internal fun HabitsPage(planner: PlannerViewModel) {
    val habits by planner.habits.collectAsState()
    val today = Dates.today()
    var newTitle by remember { mutableStateOf("") }
    if (habits.isEmpty()) {
        Text("No habits yet. Add one below and tap it on the days you do it.", style = TimelyType.Body, color = TimelyColors.TextSecondary)
    }
    habits.forEach { h ->
        val streak = HabitStreaks.of(h.completedDatesCsv)
        val done = today in h.completedDatesCsv.split(",")
        ListRow(
            h.title,
            supporting = "${streak.current} day streak · best ${streak.best} · ${h.frequencyPerWeek}× a week",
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
internal fun InsightsPage(planner: PlannerViewModel) {
    val tasks by planner.tasks.collectAsState()
    val rituals by planner.rituals.collectAsState()
    val week = (0..6).map { LocalDate.now().minusDays(it.toLong()).toString() }.reversed()
    val inWeek = tasks.filter { it.dateString in week && !it.isBacklog }
    val done = inWeek.filter { it.isCompleted }
    if (inWeek.isEmpty() && rituals.none { it.dateString in week && it.eveningWrapupCompleted }) {
        Text(
            "Nothing from the last 7 days yet. Plan a few blocks and check them off, and your week shows up here.",
            style = TimelyType.Body, color = TimelyColors.TextSecondary
        )
        return
    }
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
internal fun ExportPage(planner: PlannerViewModel) {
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
    val settings by planner.settings.collectAsState()
    var granted by remember { mutableStateOf(planner.hasDeviceCalendarPermission()) }
    var asked by rememberSaveable { mutableStateOf(false) }
    // Runs again after the permission prompt and after a trip to system settings.
    LifecycleResumeEffect(planner) {
        granted = planner.hasDeviceCalendarPermission()
        if (granted) planner.scanDeviceCalendars()
        onPauseOrDispose {}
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
                androidx.compose.material3.Switch(
                    s.isEnabled, { planner.setCalendarEnabled(s, it) },
                    Modifier.semantics { contentDescription = "Show ${s.label}" }
                )
                IconAction(Icons.Rounded.Delete, "Remove calendar", { planner.disconnectCalendar(s.id) }, tint = TimelyColors.TextMuted)
            }
        )
    }
    SecondaryButton(if (chrome.isSyncing) "Syncing…" else "Sync now", planner::syncAllCalendars, Modifier.fillMaxWidth().padding(vertical = Space.s), enabled = !chrome.isSyncing)

    Text("On this phone", style = TimelyType.BodyStrong, color = TimelyColors.TextPrimary, modifier = Modifier.padding(top = Space.l))
    if (!granted) {
        TextAction("Allow calendar access", { asked = true; permissions.calendar() })
        if (asked) {
            Text("If no prompt appears, allow Calendar in the app's settings.", style = TimelyType.Caption, color = TimelyColors.TextMuted)
            TextAction("Open app settings", permissions.openAppSettings)
        }
    } else {
        val connected = subs.map { it.deviceCalendarId }.toSet()
        chrome.deviceCalendars.filter { it.id !in connected }.forEach { c ->
            ListRow(c.displayName, supporting = c.accountName, trailing = { TextAction("Add", { planner.connectDeviceCalendar(c) }) })
        }
        if (chrome.deviceCalendarsScanned && chrome.deviceCalendars.all { it.id in connected }) {
            Text(if (chrome.deviceCalendars.isEmpty()) "No calendars found on this phone." else "All phone calendars added.", style = TimelyType.Caption, color = TimelyColors.TextMuted)
        }
    }

    Text("Subscribe by link", style = TimelyType.BodyStrong, color = TimelyColors.TextPrimary, modifier = Modifier.padding(top = Space.l))
    TimelyField(url, { url = it }, ".ics or webcal link", placeholder = "https://…", keyboardType = KeyboardType.Uri)
    SecondaryButton("Subscribe", { planner.connectCalendar(url.trim()); url = "" }, Modifier.fillMaxWidth(), enabled = url.isNotBlank())

    Spacer(Modifier.height(Space.l))
    val s = settings ?: AppSettingsEntity()
    ToggleRow(
        "Sync automatically", s.autoSyncCalendarsEnabled,
        { v -> planner.updateSettings { it.copy(autoSyncCalendarsEnabled = v) } },
        supporting = "Refresh connected calendars in the background"
    )
    ToggleRow(
        "Hide event titles", s.privacyMaskingEnabled, planner::setPrivacyMasking,
        supporting = "Imported events show only as Busy"
    )
}

@Composable
internal fun SettingsPage(planner: PlannerViewModel) {
    val settings by planner.settings.collectAsState()
    val places by planner.places.collectAsState()
    val s = settings ?: AppSettingsEntity()
    val scope = rememberCoroutineScope()
    var name by remember(s.displayName) { mutableStateOf(s.displayName) }
    var server by remember(s.routingServerUrl) { mutableStateOf(s.routingServerUrl) }
    var testResult by remember { mutableStateOf<String?>(null) }

    val permissions = LocalPermissions.current
    TimelyField(name, { name = it; planner.updateSettings { st -> st.copy(displayName = it.trim()) } }, "Your name", placeholder = "Optional")

    Text("Leave alerts", style = TimelyType.BodyStrong, color = TimelyColors.TextPrimary, modifier = Modifier.padding(top = Space.l))
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text("Arrive early by", style = TimelyType.Body, color = TimelyColors.TextSecondary)
            Text("Default buffer for place reminders", style = TimelyType.Caption, color = TimelyColors.TextMuted)
        }
        Stepper(s.leaveBufferMinutes, { v -> planner.updateSettings { it.copy(leaveBufferMinutes = v) } }, 0..60, 5) { "$it min" }
    }
    ToggleRow("Notifications", s.notificationsEnabled, { v ->
        planner.updateSettings { it.copy(notificationsEnabled = v) }
        if (v) permissions.notifications()
    })
    ToggleRow(
        "Automatic travel", s.autoTravelEnabled,
        { v -> planner.updateSettings { it.copy(autoTravelEnabled = v) } },
        supporting = "Adds journeys between your blocks' places"
    )
    ToggleRow("Block reminders", s.taskRemindersEnabled, { v -> planner.updateSettings { it.copy(taskRemindersEnabled = v) } }, supporting = "${s.reminderLeadMinutes} min before a block starts")

    Text("Your day", style = TimelyType.BodyStrong, color = TimelyColors.TextPrimary, modifier = Modifier.padding(top = Space.l))
    Text("From when you get up to when you go to bed", style = TimelyType.Caption, color = TimelyColors.TextMuted)
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text("Day starts", style = TimelyType.Body, color = TimelyColors.TextSecondary, modifier = Modifier.weight(1f))
        ClockStepper(s.dayStartMinutes, s.dayEndMinutes) { v -> planner.updateSettings { it.copy(dayStartMinutes = v).withWorkInsideDay() } }
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text("Day ends", style = TimelyType.Body, color = TimelyColors.TextSecondary, modifier = Modifier.weight(1f))
        ClockStepper(s.dayEndMinutes, s.dayStartMinutes) { v -> planner.updateSettings { it.copy(dayEndMinutes = v).withWorkInsideDay() } }
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text("Default focus", style = TimelyType.Body, color = TimelyColors.TextSecondary, modifier = Modifier.weight(1f))
        Stepper(s.defaultFocusMinutes, { v -> planner.updateSettings { it.copy(defaultFocusMinutes = v) } }, 5..120, 5) { "$it min" }
    }

    Text("Work hours", style = TimelyType.BodyStrong, color = TimelyColors.TextPrimary, modifier = Modifier.padding(top = Space.l, bottom = Space.s))
    WorkHoursControls(
        s.dayStartMinutes, s.dayEndMinutes, s.workStartMinutes, s.workEndMinutes, WorkHours.parseDays(s.workDays),
        onHours = { from, to -> planner.updateSettings { it.copy(workStartMinutes = from, workEndMinutes = to) } },
        onDays = { days -> planner.updateSettings { it.copy(workDays = WorkHours.formatDays(days)).withWorkInsideDay() } }
    )
    if (s.workDays.isNotEmpty() && s.dayStartMinutes == s.workStartMinutes && s.dayEndMinutes == s.workEndMinutes) {
        Text(
            "Your day is the same as your work hours. Set the whole day, from wake-up to bedtime, so personal time has room.",
            style = TimelyType.Label, color = TimelyColors.Accent
        )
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
        }, enabled = server.startsWith("https://"))
        TextAction("Reset", {
            server = AppSettingsEntity.DEFAULT_ROUTING_URL
            planner.updateSettings { it.copy(routingServerUrl = AppSettingsEntity.DEFAULT_ROUTING_URL) }
        })
    }
    testResult?.let { Text(it, style = TimelyType.Caption, color = TimelyColors.TextMuted) }
    Text("Map data © OpenStreetMap contributors · Tiles: OpenFreeMap", style = TimelyType.Caption, color = TimelyColors.TextDisabled, modifier = Modifier.padding(top = Space.s))

    OnDeviceAiSection(planner)

    if (places.isNotEmpty()) {
        Text("Saved places", style = TimelyType.BodyStrong, color = TimelyColors.TextPrimary, modifier = Modifier.padding(top = Space.l))
        places.forEach { p ->
            ListRow(p.name, supporting = p.address, trailing = { IconAction(Icons.Rounded.Delete, "Delete place", { planner.deletePlace(p) }, tint = TimelyColors.TextMuted) })
        }
    }
}

/** Settings keeps the work hours inside the day, the same way onboarding does. */
private fun AppSettingsEntity.withWorkInsideDay(): AppSettingsEntity {
    if (workDays.isEmpty()) return this
    val (from, to) = clampWorkToDay(dayStartMinutes, dayEndMinutes, workStartMinutes, workEndMinutes)
    return copy(workStartMinutes = from, workEndMinutes = to)
}

/** Download, import or remove Gemma 3 1B, and switch the AI features on or off. */
@Composable
private fun OnDeviceAiSection(planner: PlannerViewModel) {
    val state by planner.aiState.collectAsState()
    val enabled by planner.aiEnabled.collectAsState()
    val scope = rememberCoroutineScope()
    var token by remember { mutableStateOf(planner.ai.token) }
    var url by remember { mutableStateOf(planner.ai.modelUrl) }
    var advanced by remember { mutableStateOf(false) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) scope.launch {
            planner.toast(if (planner.ai.import(uri)) "Model imported" else "That file isn't a Gemma .task model")
        }
    }

    Text("On-device AI", style = TimelyType.BodyStrong, color = TimelyColors.TextPrimary, modifier = Modifier.padding(top = Space.l))
    Text(
        "Gemma 3 1B runs on this phone for Smart add, Plan my day and the travel brief. What you type never leaves the device, and every suggestion is checked against your calendar before it's used.",
        style = TimelyType.Caption, color = TimelyColors.TextMuted
    )
    Spacer(Modifier.height(Space.s))
    val status = when (val st = state) {
        ModelManager.State.NotDownloaded -> "Not downloaded · about 530 MB"
        is ModelManager.State.Downloading ->
            if (st.total > 0) "Downloading ${(st.fraction * 100).toInt()}% of ${st.total / 1_000_000} MB · Wi-Fi only" else "Waiting for Wi-Fi…"
        is ModelManager.State.Importing -> "Importing ${st.bytes / 1_000_000} MB…"
        is ModelManager.State.Ready -> "Ready · ${st.sizeBytes / 1_000_000} MB on device"
        is ModelManager.State.Failed -> st.message
    }
    Text(
        status, style = TimelyType.Label,
        color = if (state is ModelManager.State.Failed) TimelyColors.Accent else TimelyColors.TextSecondary
    )
    (state as? ModelManager.State.Downloading)?.takeIf { it.total > 0 }?.let {
        Spacer(Modifier.height(Space.s))
        LinearProgressIndicator(
            progress = { it.fraction },
            modifier = Modifier.fillMaxWidth().height(4.dp).clip(CircleShape),
            color = TimelyColors.Accent, trackColor = TimelyColors.Raised, drawStopIndicator = {}
        )
    }
    Spacer(Modifier.height(Space.s))
    when (state) {
        is ModelManager.State.Ready -> {
            ToggleRow("Use on-device AI", enabled, planner.ai::setEnabled)
            TextAction("Delete model", { planner.ai.delete(); planner.toast("Model deleted") })
        }
        is ModelManager.State.Downloading -> TextAction("Cancel download", { planner.ai.cancelDownload() })
        is ModelManager.State.Importing -> Unit
        else -> {
            TimelyField(token, { token = it; planner.ai.token = it }, "Hugging Face token", placeholder = "hf_…", secret = true)
            Text(
                "Gemma is free but gated: sign in at huggingface.co, accept the Gemma licence on litert-community/Gemma3-1B-IT, then create a read token.",
                style = TimelyType.Caption, color = TimelyColors.TextMuted
            )
            Spacer(Modifier.height(Space.s))
            Row(horizontalArrangement = Arrangement.spacedBy(Space.s), verticalAlignment = Alignment.CenterVertically) {
                PrimaryButton("Download", { planner.ai.download() }, Modifier.weight(1f))
                SecondaryButton("Import file", { picker.launch(arrayOf("*/*")) }, Modifier.weight(1f))
            }
            TextAction(if (advanced) "Hide address" else "Model address", { advanced = !advanced })
            if (advanced) {
                TimelyField(url, { url = it; planner.ai.modelUrl = it }, "Model download address", keyboardType = KeyboardType.Uri)
                TextAction("Reset", { url = ModelManager.DEFAULT_URL; planner.ai.modelUrl = ModelManager.DEFAULT_URL })
            }
        }
    }
}
