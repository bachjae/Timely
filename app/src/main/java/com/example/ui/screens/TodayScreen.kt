package com.example.ui.screens

import androidx.compose.animation.core.tween
import androidx.compose.animation.Crossfade
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.automirrored.rounded.DirectionsBike
import androidx.compose.material.icons.automirrored.rounded.DirectionsWalk
import androidx.compose.material.icons.outlined.Alarm
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.Timer
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Alarm
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.DirectionsCar
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Inbox
import androidx.compose.material.icons.rounded.Navigation
import androidx.compose.material.icons.rounded.RadioButtonUnchecked
import androidx.compose.material.icons.rounded.Route
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.dropShadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.shadow.Shadow
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.local.DepartureEstimateEntity
import com.example.data.local.TaskBlockEntity
import com.example.domain.ai.ModelManager
import com.example.domain.ai.TravelAdvisor
import com.example.domain.time.Dates
import com.example.domain.travel.TravelMode
import com.example.domain.travel.TravelTargets
import com.example.ui.components.Avatar
import com.example.ui.components.ClockPhoto
import com.example.ui.components.Mood
import com.example.ui.components.GlassLevel
import com.example.ui.components.IconAction
import com.example.ui.components.SegmentedControl
import com.example.ui.components.TextAction
import com.example.ui.components.glass
import com.example.ui.theme.Radii
import com.example.ui.theme.Space
import com.example.ui.theme.TimelyColors
import com.example.ui.theme.TimelyType
import com.example.ui.viewmodel.FocusViewModel
import com.example.ui.viewmodel.NavigateRequest
import com.example.ui.viewmodel.PlannerViewModel
import com.example.ui.viewmodel.ProfilePage
import com.example.ui.viewmodel.Tab
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

/** Imported all-day events are stored as a 24 h block from midnight. */
internal fun TaskBlockEntity.isAllDayBlock() = startTimeMinutes == 0 && durationMinutes >= 1440

/**
 * What the hero shows: the next timed block still ahead or under way. An all-day banner only
 * leads when nothing timed is left, otherwise it would sit on top of every real appointment.
 */
internal fun heroBlock(todays: List<TaskBlockEntity>, minute: Int): TaskBlockEntity? =
    todays.firstOrNull { !it.isCompleted && !it.isAllDayBlock() && it.startTimeMinutes + it.durationMinutes > minute }
        ?: todays.firstOrNull { !it.isCompleted && it.isAllDayBlock() }

private enum class TodaySegment(val label: String) { TIMELINE("Timeline"), REMINDERS("Reminders") }

@Composable
fun TodayScreen(planner: PlannerViewModel, focus: FocusViewModel) {
    val settings by planner.settings.collectAsState()
    val tasks by planner.tasks.collectAsState()
    val reminders by planner.reminders.collectAsState()
    val departures by planner.departuresByKey.collectAsState()
    val now by planner.now.collectAsState()
    var segment by rememberSaveable { mutableStateOf(TodaySegment.TIMELINE) }

    LaunchedEffect(Unit) { planner.maybeOfferRitual() }

    val today = Dates.today()
    val todays = remember(tasks, today) {
        tasks.filter { it.dateString == today && !it.isBacklog }.sortedBy { it.startTimeMinutes }
    }
    val backlog = remember(tasks) { tasks.filter { it.isBacklog && !it.isCompleted && it.calendarSource == "LOCAL" } }
    val openReminders = reminders.count { !it.isCompleted }

    Column(Modifier.fillMaxSize()) {
        Column(
            Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState())
                .padding(horizontal = Space.Gutter).padding(bottom = Space.l)
        ) {
            Row(Modifier.fillMaxWidth().padding(top = Space.l), verticalAlignment = Alignment.CenterVertically) {
                val name = settings?.displayName.orEmpty().trim()
                Avatar(name) { planner.openProfile(true) }
                Spacer(Modifier.width(Space.s))
                Column(Modifier.weight(1f)) {
                    Text(
                        LocalDate.now().format(DateTimeFormatter.ofPattern("EEEE, d MMMM", Locale.getDefault())),
                        style = TimelyType.Caption, color = TimelyColors.TextMuted
                    )
                    val greeting = when (Dates.toLocalDateTime(now).hour) {
                        in 5..11 -> "Good morning"
                        in 12..17 -> "Good afternoon"
                        else -> "Good evening"
                    }
                    Text(if (name.isBlank()) greeting else "$greeting, ${name.substringBefore(' ')}",
                        style = TimelyType.TitleM, color = TimelyColors.TextPrimary,
                        maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                IconAction(Icons.Outlined.Alarm, "Alarms", { planner.showAlarms(true) },
                    Modifier.background(TimelyColors.Solid, CircleShape), size = 22.dp)
            }
            Spacer(Modifier.height(Space.l))
            NextUp(planner, todays, departures, now)
            WeekStrip(planner, tasks)
            Spacer(Modifier.height(Space.m))
            SegmentedControl(
                TodaySegment.entries, segment,
                label = { if (it == TodaySegment.REMINDERS && openReminders > 0) "${it.label} $openReminders" else it.label },
                onSelect = { segment = it },
                modifier = Modifier.fillMaxWidth()
            )

            when (segment) {
                TodaySegment.TIMELINE -> {
                    AiOffer(planner)
                    TravelBriefCard(planner)
                    Timeline(planner, focus, todays, backlog, departures, now)
                }
                TodaySegment.REMINDERS -> ReminderGroups(planner, reminders, now)
            }
        }

        QuickAddComposer(planner, Modifier.padding(horizontal = Space.l, vertical = Space.xs))
    }
}

@Composable
private fun NextUp(planner: PlannerViewModel, todays: List<TaskBlockEntity>, departures: Map<String, DepartureEstimateEntity>, now: Long) {
    val minute = Dates.nowMinutesOfDay()
    val next = heroBlock(todays, minute)
    val nextAllDay = next?.isAllDayBlock() == true
    // Once it has started you are there: no "Leave now" from a stale estimate.
    val dep = next?.let { departures[TravelTargets.taskKey(it.id)] }?.takeIf { it.arrivalMillis > now }
    Box(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(Radii.Card))
            .background(TimelyColors.Solid)
            .clickable(role = Role.Button) {
                if (next == null) planner.newTask(Dates.today()) else planner.editTask(next)
            }
    ) {
        val mood = Mood.forNext(next, dep != null, minute, todays.isNotEmpty())
        Crossfade(mood, Modifier.matchParentSize(), animationSpec = tween(600), label = "Hero photo") {
            ClockPhoto(Modifier.fillMaxSize(), wide = true, mood = it)
        }
        Column(Modifier.fillMaxWidth().heightIn(min = 168.dp).padding(Space.xl),
            verticalArrangement = Arrangement.SpaceBetween) {
            Text(
                when {
                    next == null -> "Today"
                    nextAllDay -> "All day"
                    next.startTimeMinutes <= minute -> "In progress"
                    else -> "Up next"
                }, style = TimelyType.Label, color = TimelyColors.TextSecondary
            )
            Spacer(Modifier.height(Space.s))
            Text(next?.title ?: if (todays.isEmpty()) "A clear day" else "All done",
                Modifier.fillMaxWidth(.51f), style = TimelyType.TitleL.copy(fontWeight = FontWeight.Medium),
                color = Color.White, maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (next != null) {
                Text(
                    if (nextAllDay) "All day"
                    else "${Dates.formatTime(next.startTimeMinutes)} – ${Dates.formatTime(next.startTimeMinutes + next.durationMinutes)}",
                    Modifier.fillMaxWidth(.55f), style = TimelyType.Label, color = Color.White
                )
                if (next.location.isNotBlank()) {
                    Text(next.location, Modifier.fillMaxWidth(.54f), style = TimelyType.Caption,
                        color = TimelyColors.TextSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                if (dep != null) {
                    Spacer(Modifier.height(Space.m))
                    LeaveChip(dep, now, large = true) { planner.requestNavigate(dep.toNavigate()) }
                }
            } else {
                Spacer(Modifier.height(Space.l))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.Add, null, Modifier.background(Color.White, CircleShape).padding(7.dp).size(18.dp),
                        tint = TimelyColors.Inverse)
                    Spacer(Modifier.width(Space.s))
                    Text("Add block", style = TimelyType.Label, color = Color.White)
                }
            }
        }
    }
}

@Composable
private fun WeekStrip(planner: PlannerViewModel, tasks: List<TaskBlockEntity>) {
    val today = LocalDate.now()
    val start = today.with(java.time.DayOfWeek.MONDAY)
    val busy = remember(tasks) { tasks.filterNot { it.isBacklog }.mapTo(hashSetOf()) { it.dateString } }
    Row(Modifier.padding(top = Space.l).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(Space.xs)) {
        repeat(7) { index ->
            val day = start.plusDays(index.toLong())
            val selected = day == today
            val foreground = if (selected) TimelyColors.Inverse else TimelyColors.TextPrimary
            Column(
                Modifier.weight(1f).clip(RoundedCornerShape(18.dp))
                    .background(if (selected) TimelyColors.TextPrimary else Color.Transparent)
                    .clickable(role = Role.Button) {
                        planner.selectDate(Dates.format(day))
                        planner.setTab(Tab.CALENDAR)
                    }
                    .semantics {
                        contentDescription = day.format(DateTimeFormatter.ofPattern("EEEE d MMMM")) +
                            (if (selected) ", today" else "") + (if (Dates.format(day) in busy) ", has plans" else "")
                    }
                    .padding(vertical = Space.s),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(day.dayOfWeek.getDisplayName(java.time.format.TextStyle.NARROW, Locale.getDefault()),
                    style = TimelyType.Caption, color = if (selected) foreground else TimelyColors.TextMuted)
                Spacer(Modifier.height(Space.xs))
                Text(day.dayOfMonth.toString(), style = TimelyType.BodyStrong, color = foreground)
                Spacer(Modifier.height(Space.xs))
                Box(Modifier.size(4.dp).background(if (Dates.format(day) in busy) foreground else Color.Transparent, CircleShape))
            }
        }
    }
}

/** Today's journeys in a sentence or two: when to leave, and which hops are too tight. */
@Composable
private fun TravelBriefCard(planner: PlannerViewModel) {
    val brief by planner.travelBrief.collectAsState()
    val b = brief ?: return
    val warn = b.facts.any { it !is TravelAdvisor.Fact.Leave }
    var expanded by remember(b.text) { mutableStateOf(false) }
    Spacer(Modifier.height(Space.m))
    Row(
        Modifier
            .fillMaxWidth()
            .glass(RoundedCornerShape(Radii.Card), GlassLevel.One, shadow = false)
            .clickable { expanded = !expanded }
            .padding(Space.m),
        verticalAlignment = Alignment.Top
    ) {
        Icon(
            if (b.byAi) Icons.Rounded.AutoAwesome else Icons.Rounded.Route, null,
            tint = if (warn) TimelyColors.Accent else TimelyColors.TextSecondary,
            modifier = Modifier.size(20.dp)
        )
        Spacer(Modifier.width(Space.m))
        Column(Modifier.weight(1f)) {
            Text(
                if (b.byAi) "Travel brief · on device" else "Travel brief",
                style = TimelyType.Caption, color = TimelyColors.TextMuted
            )
            Spacer(Modifier.height(Space.xs))
            val tight = b.facts.filterIsInstance<TravelAdvisor.Fact.Tight>().firstOrNull()
            val preview = tight?.let { "You need ${it.shortByMinutes} more min to get to ${it.next}." }
            Text(if (!expanded && preview != null) preview else b.text, style = TimelyType.Label, color = TimelyColors.TextPrimary,
                maxLines = if (expanded) Int.MAX_VALUE else 2, overflow = TextOverflow.Ellipsis)
        }
        Icon(if (expanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
            if (expanded) "Collapse travel brief" else "Read travel brief", tint = TimelyColors.TextMuted)
    }
}

fun DepartureEstimateEntity.toNavigate() = NavigateRequest(
    latitude = destinationLatitude, longitude = destinationLongitude, name = destinationName,
    mode = travelMode, targetKey = targetKey
)

fun modeIcon(mode: String) = when (TravelMode.from(mode)) {
    TravelMode.WALKING -> Icons.AutoMirrored.Rounded.DirectionsWalk
    TravelMode.CYCLING -> Icons.AutoMirrored.Rounded.DirectionsBike
    else -> Icons.Rounded.DirectionsCar
}

/** "Leave in 12 min" / "Leave now" / "Late by 4 min". Invert the chip when it is time to act. */
@Composable
fun LeaveChip(dep: DepartureEstimateEntity, nowMillis: Long, large: Boolean = false, onNavigate: () -> Unit) {
    val minutes = Math.floorDiv(dep.departureMillis - nowMillis, 60_000L).toInt()
    val urgent = minutes <= 15
    val text = when {
        minutes > 90 -> "Leave at ${Dates.formatTime(Dates.toLocalDateTime(dep.departureMillis).toLocalTime())}"
        minutes > 0 -> "Leave in ${Dates.formatDuration(minutes)}"
        minutes >= -1 -> "Leave now"
        else -> "Late by ${Dates.formatDuration(-minutes)}"
    }
    val fg = if (urgent) TimelyColors.Inverse else TimelyColors.TextPrimary
    Row(
        Modifier
            .then(if (urgent) Modifier.dropShadow(CircleShape, Shadow(radius = 16.dp, color = TimelyColors.AccentGlow)) else Modifier)
            .clip(CircleShape)
            .background(if (urgent) TimelyColors.Accent else TimelyColors.Raised)
            .clickable(role = Role.Button, onClick = onNavigate)
            .heightIn(min = if (large) 40.dp else 32.dp)
            .padding(horizontal = Space.m),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(modeIcon(dep.travelMode), null, tint = fg, modifier = Modifier.size(16.dp))
        Spacer(Modifier.width(Space.xs))
        Text(text, style = TimelyType.Label, color = fg)
        Text(
            " · ${dep.travelMinutes} min" + if (!dep.isLive) " est." else "",
            style = TimelyType.Caption, color = fg.copy(alpha = 0.7f)
        )
        if (large) {
            Spacer(Modifier.width(Space.s))
            Icon(Icons.Rounded.Navigation, "Navigate", tint = fg, modifier = Modifier.size(16.dp))
        }
    }
}

@Composable
private fun Timeline(
    planner: PlannerViewModel,
    focus: FocusViewModel,
    todays: List<TaskBlockEntity>,
    backlog: List<TaskBlockEntity>,
    departures: Map<String, DepartureEstimateEntity>,
    now: Long
) {
    val settings by planner.settings.collectAsState()
    val minute = Dates.nowMinutesOfDay()
    if (todays.isEmpty() && backlog.isEmpty()) {
        Spacer(Modifier.height(Space.l))
        Shortcut(Icons.Outlined.CalendarMonth, "Import events", "Phone calendar or iCal link") {
            planner.openProfile(true)
            planner.openProfilePage(ProfilePage.SYNC)
        }
        Shortcut(Icons.Outlined.Timer, "Start a focus session", "Set a timer or limit apps") {
            planner.setTab(Tab.FOCUS)
        }
    } else {
        Row(Modifier.fillMaxWidth().padding(top = Space.s), verticalAlignment = Alignment.CenterVertically) {
            Text("Schedule", style = TimelyType.TitleM, color = TimelyColors.TextPrimary, modifier = Modifier.weight(1f))
            val chrome by planner.chrome.collectAsState()
            TextAction(if (chrome.aiBusy) "Planning…" else "Auto-plan", { planner.previewAutoSchedule() }, enabled = !chrome.aiBusy)
            IconAction(Icons.Rounded.Add, "Add block", { planner.newTask(Dates.today()) }, tint = TimelyColors.Accent)
        }
    }
    if (todays.isNotEmpty()) {
        val allDay = todays.filter { it.isAllDayBlock() }
        val timed = todays.filterNot { it.isAllDayBlock() }
        var cursor = settings?.dayStartMinutes ?: timed.firstOrNull()?.startTimeMinutes ?: 0
        var nowDrawn = timed.isEmpty()
        Column(Modifier.padding(top = Space.s)) {
            for (task in allDay) TimelineBlock(planner, focus, task, null, now, minute)
            for (task in timed) {
                if (!nowDrawn && minute < task.startTimeMinutes) {
                    if (minute >= cursor) NowLine(minute)
                    nowDrawn = true
                }
                val freeStart = maxOf(cursor, minute)
                if (task.startTimeMinutes - freeStart >= 30) {
                    FreeGap(freeStart, task.startTimeMinutes - freeStart) { planner.newTask(Dates.today(), freeStart) }
                }
                TimelineBlock(planner, focus, task, departures[TravelTargets.taskKey(task.id)], now, minute)
                cursor = maxOf(cursor, task.startTimeMinutes + task.durationMinutes)
            }
            if (!nowDrawn && minute in cursor..(settings?.dayEndMinutes ?: 1440)) NowLine(minute)
        }
    }
    if (backlog.isNotEmpty()) {
        var open by rememberSaveable { mutableStateOf(false) }
        val chrome by planner.chrome.collectAsState()
        Column(
            Modifier
                .fillMaxWidth()
                .padding(top = Space.l)
                .glass(RoundedCornerShape(Radii.Card), GlassLevel.One, shadow = false)
        ) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .clickable(onClickLabel = if (open) "Hide backlog" else "Show backlog") { open = !open }
                    .padding(Space.l),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(Icons.Rounded.Inbox, null, tint = TimelyColors.TextSecondary)
                Spacer(Modifier.width(Space.m))
                Column(Modifier.weight(1f)) {
                    Text("Backlog", style = TimelyType.BodyStrong, color = TimelyColors.TextPrimary)
                    Text("${backlog.size} unplaced", style = TimelyType.Caption, color = TimelyColors.TextMuted)
                }
                Icon(if (open) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore, null, tint = TimelyColors.TextSecondary)
            }
            if (open) {
                backlog.forEach { t ->
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .clickable(onClickLabel = "Edit or place") { planner.editTask(t) }
                            .padding(horizontal = Space.l, vertical = Space.s),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(t.title, style = TimelyType.Body, color = TimelyColors.TextPrimary,
                            maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                        Text(Dates.formatDuration(t.durationMinutes), style = TimelyType.MonoS, color = TimelyColors.TextMuted)
                    }
                }
            }
            Row(
                Modifier
                    .fillMaxWidth()
                    .clickable(enabled = !chrome.aiBusy, role = Role.Button) { planner.previewAutoSchedule() }
                    .padding(horizontal = Space.l, vertical = Space.m),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(Icons.Rounded.AutoAwesome, null, tint = TimelyColors.Accent)
                Spacer(Modifier.width(Space.m))
                Text(if (chrome.aiBusy) "Planning…" else "Fit into today", style = TimelyType.BodyStrong, color = TimelyColors.Accent)
            }
        }
    }
}

/**
 * Until the smart model is installed (or the offer is dismissed), say it exists. The 1.1
 * release only offered it as a file import buried in Settings, so most people never saw it.
 */
@Composable
private fun AiOffer(planner: PlannerViewModel) {
    val state by planner.aiState.collectAsState()
    val enabled by planner.aiEnabled.collectAsState()
    var dismissed by remember { mutableStateOf(planner.ai.offerDismissed) }
    // Someone who switched AI off has said no; an import in progress is already the answer.
    if (dismissed || !enabled || state is ModelManager.State.Ready || state is ModelManager.State.Importing) return
    Spacer(Modifier.height(Space.s))
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(Radii.Card)).background(TimelyColors.Solid)
            .clickable(role = Role.Button) { planner.openProfile(true); planner.openProfilePage(ProfilePage.SETTINGS) }
            .padding(start = Space.l, top = Space.m, bottom = Space.m, end = Space.xs),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(Icons.Rounded.AutoAwesome, null, Modifier.size(22.dp), tint = TimelyColors.TextPrimary)
        Column(Modifier.weight(1f).padding(horizontal = Space.m)) {
            val downloading = state as? ModelManager.State.Downloading
            Text(if (downloading != null) "Getting on-device AI… ${(downloading.fraction * 100).toInt()}%" else "Turn on smart AI",
                style = TimelyType.BodyStrong, color = TimelyColors.TextPrimary)
            Text("Reads messy sentences and plans your day, all on this phone. Free, 1.6 GB on Wi-Fi.",
                style = TimelyType.Caption, color = TimelyColors.TextMuted)
        }
        if (state !is ModelManager.State.Downloading) TextAction("Get", planner.ai::download)
        IconAction(Icons.Rounded.Close, "Hide", { planner.ai.offerDismissed = true; dismissed = true }, tint = TimelyColors.TextMuted)
    }
}

@Composable
private fun Shortcut(icon: ImageVector, title: String, detail: String, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(Radii.Field))
            .clickable(role = Role.Button, onClick = onClick).padding(vertical = Space.m),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(icon, null, Modifier.background(TimelyColors.Solid, CircleShape).padding(11.dp).size(22.dp),
            tint = TimelyColors.TextPrimary)
        Column(Modifier.weight(1f).padding(horizontal = Space.m)) {
            Text(title, style = TimelyType.BodyStrong, color = TimelyColors.TextPrimary)
            Text(detail, style = TimelyType.Caption, color = TimelyColors.TextMuted)
        }
        Icon(Icons.AutoMirrored.Rounded.ArrowForward, null, Modifier.size(18.dp), tint = TimelyColors.TextSecondary)
    }
}

@Composable
private fun NowLine(minute: Int) {
    Row(Modifier.fillMaxWidth().padding(vertical = Space.xs), verticalAlignment = Alignment.CenterVertically) {
        Text(Dates.formatTime(minute), style = TimelyType.MonoS, color = TimelyColors.Accent, modifier = Modifier.width(72.dp))
        Box(Modifier.size(8.dp).clip(CircleShape).background(TimelyColors.Accent))
        Box(Modifier.weight(1f).height(1.dp).background(TimelyColors.Accent.copy(alpha = 0.6f)))
    }
}

@Composable
private fun FreeGap(start: Int, minutes: Int, onAdd: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(vertical = Space.xs).clickable(onClick = onAdd).padding(vertical = Space.s),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Spacer(Modifier.width(72.dp))
        Box(
            Modifier.weight(1f).height(36.dp).clip(RoundedCornerShape(Radii.Field))
                .border(1.dp, TimelyColors.Divider, RoundedCornerShape(Radii.Field)),
            contentAlignment = Alignment.Center
        ) {
            Text("${Dates.formatDuration(minutes)} free", style = TimelyType.Caption, color = TimelyColors.TextMuted)
        }
    }
}

@Composable
private fun TimelineBlock(
    planner: PlannerViewModel,
    focus: FocusViewModel,
    task: TaskBlockEntity,
    dep: DepartureEstimateEntity?,
    now: Long,
    minute: Int
) {
    val allDay = task.isAllDayBlock()
    val active = !allDay && minute in task.startTimeMinutes until task.startTimeMinutes + task.durationMinutes && !task.isCompleted
    Row(Modifier.fillMaxWidth().padding(vertical = Space.xs)) {
        Column(Modifier.width(72.dp).padding(top = Space.m)) {
            if (allDay) {
                Text("All day", style = TimelyType.MonoS, color = TimelyColors.TextMuted)
            } else {
                Text(Dates.formatTime(task.startTimeMinutes), style = TimelyType.MonoS, color = if (active) TimelyColors.TextPrimary else TimelyColors.TextMuted)
                Text(Dates.formatDuration(task.durationMinutes), style = TimelyType.Caption, color = TimelyColors.TextDisabled)
            }
        }
        Column(
            Modifier
                .weight(1f)
                .glass(RoundedCornerShape(Radii.Card), if (active) GlassLevel.Two else GlassLevel.One, shadow = active)
                .then(if (active) Modifier.border(1.dp, Color.White.copy(alpha = 0.32f), RoundedCornerShape(Radii.Card)) else Modifier)
                .clickable { planner.editTask(task) }
                .padding(start = Space.xs, end = Space.l, top = Space.xs, bottom = Space.m)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                com.example.ui.components.IconAction(
                    if (task.isCompleted) Icons.Rounded.CheckCircle else Icons.Rounded.RadioButtonUnchecked,
                    if (task.isCompleted) "Mark not done" else "Mark done",
                    { planner.toggleTask(task) },
                    tint = if (task.isCompleted) TimelyColors.TextMuted else TimelyColors.TextPrimary,
                    size = 22.dp
                )
                Column(Modifier.weight(1f)) {
                    Text(
                        task.title, style = TimelyType.BodyStrong,
                        color = if (task.isCompleted) TimelyColors.TextMuted else TimelyColors.TextPrimary,
                        textDecoration = if (task.isCompleted) TextDecoration.LineThrough else null,
                        maxLines = 2, overflow = TextOverflow.Ellipsis
                    )
                    val meta = listOfNotNull(
                        task.category.takeIf { it.isNotBlank() },
                        task.location.takeIf { it.isNotBlank() },
                        "Calendar".takeIf { task.calendarSource != "LOCAL" }
                    )
                    if (meta.isNotEmpty()) {
                        Text(meta.joinToString(" · "), style = TimelyType.Caption, color = TimelyColors.TextMuted, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
            if (dep != null && !task.isCompleted && dep.arrivalMillis > now) {
                Box(Modifier.padding(start = 12.dp, top = Space.xs)) {
                    LeaveChip(dep, now) { planner.requestNavigate(dep.toNavigate()) }
                }
            }
            if (active) {
                Box(Modifier.padding(start = 12.dp, top = Space.s)) {
                    com.example.ui.components.TimelyChip("Focus on this", onClick = {
                        focus.link(task)
                        focus.setDuration(minOf(task.durationMinutes, 50).coerceAtLeast(5))
                        planner.setTab(Tab.FOCUS)
                    })
                }
            }
        }
    }
}
