package com.example.ui.screens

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
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.DirectionsWalk
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.DirectionsBike
import androidx.compose.material.icons.rounded.DirectionsCar
import androidx.compose.material.icons.rounded.Event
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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.dropShadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.shadow.Shadow
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.local.DepartureEstimateEntity
import com.example.data.local.TaskBlockEntity
import com.example.domain.ai.TravelAdvisor
import com.example.domain.time.Dates
import com.example.domain.travel.TravelMode
import com.example.domain.travel.TravelTargets
import com.example.ui.components.Avatar
import com.example.ui.components.LocalBackdrop
import com.example.ui.components.backdropSource
import com.example.ui.components.rememberBackdrop
import androidx.compose.runtime.CompositionLocalProvider
import com.example.ui.components.EmptyState
import com.example.ui.components.GlassLevel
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
import com.example.ui.viewmodel.Tab
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

private enum class TodaySegment(val label: String) { TIMELINE("Timeline"), REMINDERS("Reminders") }

@Composable
fun TodayScreen(planner: PlannerViewModel, focus: FocusViewModel) {
    val settings by planner.settings.collectAsState()
    val tasks by planner.tasks.collectAsState()
    val reminders by planner.reminders.collectAsState()
    val departures by planner.departuresByKey.collectAsState()
    val now by planner.now.collectAsState()
    var segment by remember { mutableStateOf(TodaySegment.TIMELINE) }

    LaunchedEffect(Unit) { planner.maybeOfferRitual() }

    val today = Dates.today()
    val todays = remember(tasks, today) {
        tasks.filter { it.dateString == today && !it.isBacklog }.sortedBy { it.startTimeMinutes }
    }
    val backlog = remember(tasks) { tasks.filter { it.isBacklog && !it.isCompleted } }
    val openReminders = reminders.count { !it.isCompleted }

    // The composer floats over this screen's own content, so it samples a backdrop of just that
    // content; sampling the app-wide one would include the composer itself.
    val backdrop = rememberBackdrop()
    Box(Modifier.fillMaxSize()) {
        Column(
            Modifier
                .fillMaxSize()
                .backdropSource(backdrop)
                .verticalScroll(rememberScrollState())
                .statusBarsPadding()
                .padding(horizontal = Space.Gutter)
                .padding(bottom = 220.dp)
        ) {
            Row(Modifier.fillMaxWidth().padding(top = Space.l), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(
                        LocalDate.now().format(DateTimeFormatter.ofPattern("EEEE d MMMM", Locale.getDefault())).uppercase(),
                        style = TimelyType.Caption, color = TimelyColors.TextMuted
                    )
                    Text("Today", style = TimelyType.Display, color = TimelyColors.TextPrimary)
                }
                Avatar(settings?.displayName?.ifBlank { "Me" } ?: "Me") { planner.openProfile(true) }
            }

            NextUp(planner, todays, departures, now)
            TravelBriefCard(planner)

            Spacer(Modifier.height(Space.xl))
            SegmentedControl(
                TodaySegment.entries, segment,
                label = { if (it == TodaySegment.REMINDERS && openReminders > 0) "${it.label} $openReminders" else it.label },
                onSelect = { segment = it },
                modifier = Modifier.fillMaxWidth()
            )

            when (segment) {
                TodaySegment.TIMELINE -> Timeline(planner, focus, todays, backlog, departures, now)
                TodaySegment.REMINDERS -> ReminderGroups(planner, reminders, now)
            }
        }

        CompositionLocalProvider(LocalBackdrop provides backdrop) {
            QuickAddComposer(
                planner,
                Modifier.align(Alignment.BottomCenter).imePadding().padding(horizontal = Space.l).padding(bottom = 108.dp)
            )
        }
    }
}

/** The next timed thing today, with its leave chip — the screen's single most useful line. */
@Composable
private fun NextUp(planner: PlannerViewModel, todays: List<TaskBlockEntity>, departures: Map<String, DepartureEstimateEntity>, now: Long) {
    val minute = Dates.nowMinutesOfDay()
    val next = todays.firstOrNull { !it.isCompleted && it.startTimeMinutes + it.durationMinutes > minute } ?: return
    val dep = departures[TravelTargets.taskKey(next.id)]
    Spacer(Modifier.height(Space.xl))
    Column(
        Modifier
            .fillMaxWidth()
            .glass(RoundedCornerShape(Radii.Card), GlassLevel.One)
            .clickable { planner.editTask(next) }
            .padding(Space.l)
    ) {
        Text(if (next.startTimeMinutes <= minute) "NOW" else "NEXT", style = TimelyType.Caption, color = TimelyColors.TextMuted)
        Spacer(Modifier.height(Space.xs))
        Text(next.title, style = TimelyType.TitleM, color = TimelyColors.TextPrimary, maxLines = 2, overflow = TextOverflow.Ellipsis)
        Text(
            "${Dates.formatTime(next.startTimeMinutes)} – ${Dates.formatTime(next.startTimeMinutes + next.durationMinutes)}" +
                if (next.location.isNotBlank()) " · ${next.location}" else "",
            style = TimelyType.Label, color = TimelyColors.TextSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis
        )
        if (dep != null) {
            Spacer(Modifier.height(Space.m))
            LeaveChip(dep, now, large = true) { planner.requestNavigate(dep.toNavigate()) }
        }
    }
}

/** Today's journeys in a sentence or two: when to leave, and which hops are too tight. */
@Composable
private fun TravelBriefCard(planner: PlannerViewModel) {
    val brief by planner.travelBrief.collectAsState()
    val b = brief ?: return
    val warn = b.facts.any { it !is TravelAdvisor.Fact.Leave }
    Spacer(Modifier.height(Space.m))
    Row(
        Modifier
            .fillMaxWidth()
            .glass(RoundedCornerShape(Radii.Card), GlassLevel.One, shadow = false)
            .padding(Space.l),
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
                if (b.byAi) "TRAVEL BRIEF · ON-DEVICE AI" else "TRAVEL BRIEF",
                style = TimelyType.Caption, color = TimelyColors.TextMuted
            )
            Spacer(Modifier.height(Space.xs))
            Text(b.text, style = TimelyType.Body, color = TimelyColors.TextPrimary)
        }
    }
}

fun DepartureEstimateEntity.toNavigate() = NavigateRequest(
    latitude = destinationLatitude, longitude = destinationLongitude, name = destinationName,
    mode = travelMode, targetKey = targetKey
)

fun modeIcon(mode: String) = when (TravelMode.from(mode)) {
    TravelMode.WALKING -> Icons.AutoMirrored.Rounded.DirectionsWalk
    TravelMode.CYCLING -> Icons.Rounded.DirectionsBike
    else -> Icons.Rounded.DirectionsCar
}

/** "Leave in 12 min" / "Leave now" / "Late by 4 min". Blue once it's time to act. */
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
            .clickable(onClick = onNavigate)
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
    Row(Modifier.fillMaxWidth().padding(top = Space.l), verticalAlignment = Alignment.CenterVertically) {
        Text("Schedule", style = TimelyType.TitleM, color = TimelyColors.TextPrimary, modifier = Modifier.weight(1f))
        val chrome by planner.chrome.collectAsState()
        TextAction(if (chrome.aiBusy) "Planning…" else "Auto-plan", { if (!chrome.aiBusy) planner.previewAutoSchedule() })
        TextAction("Add", { planner.newTask() })
    }
    if (todays.isEmpty()) {
        EmptyState(
            Icons.Rounded.Event, "A clear day",
            "Add a block, or let Auto-plan fit your backlog between ${Dates.formatTime(settings?.dayStartMinutes ?: 480)} and ${Dates.formatTime(settings?.dayEndMinutes ?: 1290)}.",
            action = "Add block", onAction = { planner.newTask() }
        )
    } else {
        var cursor = settings?.dayStartMinutes ?: todays.first().startTimeMinutes
        var nowDrawn = false
        Column(Modifier.padding(top = Space.s)) {
            for (task in todays) {
                val gap = task.startTimeMinutes - cursor
                if (!nowDrawn && minute < task.startTimeMinutes) {
                    if (minute >= cursor) NowLine(minute)
                    nowDrawn = true
                }
                if (gap >= 30) FreeGap(cursor, gap) { planner.newTask(startMinutes = cursor.coerceAtLeast(minute)) }
                TimelineBlock(planner, focus, task, departures[TravelTargets.taskKey(task.id)], now, minute)
                cursor = maxOf(cursor, task.startTimeMinutes + task.durationMinutes)
            }
            if (!nowDrawn && minute in cursor..(settings?.dayEndMinutes ?: 1440)) NowLine(minute)
        }
    }
    if (backlog.isNotEmpty()) {
        Row(
            Modifier
                .fillMaxWidth()
                .padding(top = Space.l)
                .glass(RoundedCornerShape(Radii.Card), GlassLevel.One, shadow = false)
                .clickable { planner.previewAutoSchedule() }
                .padding(Space.l),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(Icons.Rounded.Inbox, null, tint = TimelyColors.TextSecondary)
            Spacer(Modifier.width(Space.m))
            Column(Modifier.weight(1f)) {
                Text("Backlog", style = TimelyType.BodyStrong, color = TimelyColors.TextPrimary)
                Text("${backlog.size} unplaced · tap to fit into today", style = TimelyType.Caption, color = TimelyColors.TextMuted)
            }
            Icon(Icons.Rounded.AutoAwesome, null, tint = TimelyColors.TextSecondary)
        }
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
    val active = minute in task.startTimeMinutes until task.startTimeMinutes + task.durationMinutes && !task.isCompleted
    Row(Modifier.fillMaxWidth().padding(vertical = Space.xs)) {
        Column(Modifier.width(72.dp).padding(top = Space.m)) {
            Text(Dates.formatTime(task.startTimeMinutes), style = TimelyType.MonoS, color = if (active) TimelyColors.TextPrimary else TimelyColors.TextMuted)
            Text(Dates.formatDuration(task.durationMinutes), style = TimelyType.Caption, color = TimelyColors.TextDisabled)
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
            if (dep != null && !task.isCompleted) {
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
