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
import com.example.data.local.AppSettingsEntity
import com.example.domain.displayLocation
import com.example.domain.displayTitle
import com.example.domain.travel.TravelLeg
import com.example.domain.travel.TravelPlanner
import com.example.domain.travel.TravelSource
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.DirectionsTransit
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
    var travelOpen by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) { planner.maybeOfferRitual() }

    // Taken from the ticking clock, so the screen rolls over at midnight.
    val date = Dates.toLocalDateTime(now).toLocalDate()
    val today = Dates.format(date)
    val autoTravel = settings?.autoTravelEnabled
    val hasLocation = rememberHasLocation()
    LaunchedEffect(today, autoTravel, hasLocation) { if (autoTravel == true) planner.measureTravel(today) }
    val legs = rememberDayLegs(planner, today)
    val places by planner.places.collectAsState()
    val overnight = remember(tasks, today) {
        val yesterday = Dates.offset(-1, today)
        tasks.filter { it.dateString == yesterday && !it.isBacklog && it.startTimeMinutes + it.durationMinutes > 1440 }
    }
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
                        date.format(DateTimeFormatter.ofPattern("EEEE d MMMM", Locale.getDefault())).uppercase(),
                        style = TimelyType.Caption, color = TimelyColors.TextMuted
                    )
                    Text("Today", style = TimelyType.Display, color = TimelyColors.TextPrimary)
                }
                Avatar(settings?.displayName?.ifBlank { "Me" } ?: "Me") { planner.openProfile(true) }
            }

            NextUp(planner, todays, legs, departures, now)
            TravelRow(
                travelSummary(
                    autoTravel != false, hasLocation, TravelPlanner.homeOf(places) != null,
                    legs, todays.any(TravelPlanner::isLocated)
                )
            ) { travelOpen = true }
            if (autoTravel != false) TravelBriefCard(planner)

            Spacer(Modifier.height(Space.xl))
            SegmentedControl(
                TodaySegment.entries, segment,
                label = { if (it == TodaySegment.REMINDERS && openReminders > 0) "${it.label} $openReminders" else it.label },
                onSelect = { segment = it },
                modifier = Modifier.fillMaxWidth()
            )

            when (segment) {
                TodaySegment.TIMELINE ->
                    Timeline(planner, focus, today, todays, overnight, legs, backlog, departures, now) { travelOpen = true }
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
    if (travelOpen) TravelSheet(planner) { travelOpen = false }
}

/** Always on Today, so travel can be found before there is anything to show. */
@Composable
private fun TravelRow(state: String, onClick: () -> Unit) {
    Spacer(Modifier.height(Space.m))
    Row(
        Modifier
            .fillMaxWidth()
            .glass(RoundedCornerShape(Radii.Card), GlassLevel.One, shadow = false)
            .clickable(onClick = onClick)
            .heightIn(min = 56.dp)
            .padding(horizontal = Space.l, vertical = Space.m),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(Icons.Rounded.Route, null, tint = TimelyColors.TextSecondary, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(Space.m))
        Column(Modifier.weight(1f)) {
            Text("Travel", style = TimelyType.BodyStrong, color = TimelyColors.TextPrimary)
            Text(state, style = TimelyType.Caption, color = TimelyColors.TextMuted)
        }
        Icon(Icons.Rounded.ChevronRight, null, tint = TimelyColors.TextMuted, modifier = Modifier.size(20.dp))
    }
}

/** The next timed thing today, with its leave chip — the screen's single most useful line. */
@Composable
private fun NextUp(
    planner: PlannerViewModel,
    todays: List<TaskBlockEntity>,
    legs: List<TravelLeg>,
    departures: Map<String, DepartureEstimateEntity>,
    now: Long
) {
    val settings by planner.settings.collectAsState()
    val mask = settings?.privacyMaskingEnabled == true
    val minute = minuteOfDay(now)
    val next = todays.firstOrNull { !it.isCompleted && it.startTimeMinutes + it.durationMinutes > minute } ?: return
    val leg = legs.firstOrNull { it.targetTaskId == next.id }
    // The chip says the same as the journey's row: one leave time everywhere.
    val dep = when {
        settings?.autoTravelEnabled == false -> null
        leg == null -> departures[TravelTargets.taskKey(next.id)]
        next.startTimeMinutes > minute -> leg.asDeparture(next, now)
        else -> null
    }
    val location = next.displayLocation(mask)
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
        Text(next.displayTitle(mask), style = TimelyType.TitleM, color = TimelyColors.TextPrimary, maxLines = 2, overflow = TextOverflow.Ellipsis)
        Text(
            "${Dates.formatTime(next.startTimeMinutes)} – ${Dates.formatTime(next.startTimeMinutes + next.durationMinutes)}" +
                if (location.isNotBlank()) " · $location" else "",
            style = TimelyType.Label, color = TimelyColors.TextSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis
        )
        if (dep != null) {
            Spacer(Modifier.height(Space.m))
            LeaveChip(dep, now, large = true) {
                val request = if (leg != null) legNavigate(leg, todays) else dep.toNavigate()
                if (request != null) planner.requestNavigate(request)
            }
        }
    }
}

private fun minuteOfDay(millis: Long) = Dates.toLocalDateTime(millis).let { it.hour * 60 + it.minute }

/** A journey's time in the shape the leave chip reads; null when the time isn't known. */
private fun TravelLeg.asDeparture(task: TaskBlockEntity, now: Long): DepartureEstimateEntity? {
    val minutes = travelMinutes ?: return null
    val leave = leaveMinutes ?: return null
    return DepartureEstimateEntity(
        targetKey = TravelTargets.taskKey(task.id), title = targetTitle, destinationName = destinationName,
        destinationLatitude = task.latitude ?: 0.0, destinationLongitude = task.longitude ?: 0.0,
        travelMode = travelMode,
        arrivalMillis = Dates.toMillis(task.dateString, arriveMinutes),
        departureMillis = Dates.toMillis(task.dateString, leave),
        travelMinutes = minutes, bufferMinutes = arriveMinutes - leave - minutes,
        // "est." is only for an estimate, not for a time the user typed.
        rushHourApplied = false, isLive = source != TravelSource.ESTIMATED, computedAtMillis = now
    )
}

/** Today's journeys in a sentence or two: when to leave, and which hops are too tight. */
@Composable
private fun TravelBriefCard(planner: PlannerViewModel) {
    val brief by planner.travelBrief.collectAsState()
    val b = brief ?: return
    val warn = b.facts.any { it !is TravelAdvisor.Fact.Leave }
    // The brief is written from real titles; hide the imported ones when masking is on.
    val settings by planner.settings.collectAsState()
    val tasks by planner.tasks.collectAsState()
    val text = if (settings?.privacyMaskingEnabled != true) b.text else tasks
        .filter { it.calendarSubscriptionId != 0L && it.title.isNotBlank() }
        .fold(b.text) { line, task -> line.replace(task.title, "Busy") }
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
            Text(text, style = TimelyType.Body, color = TimelyColors.TextPrimary)
        }
    }
}

fun DepartureEstimateEntity.toNavigate() = NavigateRequest(
    latitude = destinationLatitude, longitude = destinationLongitude, name = destinationName,
    mode = travelMode, targetKey = targetKey
)

fun modeIcon(mode: String) = when {
    // Transit isn't a routing mode: TravelMode.from would read it as a drive.
    mode.equals("TRANSIT", ignoreCase = true) -> Icons.Rounded.DirectionsTransit
    TravelMode.from(mode) == TravelMode.WALKING -> Icons.AutoMirrored.Rounded.DirectionsWalk
    TravelMode.from(mode) == TravelMode.CYCLING -> Icons.Rounded.DirectionsBike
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
            " · ${dep.travelMinutes} min" + (if (dep.travelMode == "TRANSIT") " transit" else "") +
                if (!dep.isLive) " est." else "",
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
    today: String,
    todays: List<TaskBlockEntity>,
    overnight: List<TaskBlockEntity>,
    legs: List<TravelLeg>,
    backlog: List<TaskBlockEntity>,
    departures: Map<String, DepartureEstimateEntity>,
    now: Long,
    onTravel: () -> Unit
) {
    val settings by planner.settings.collectAsState()
    val defaults = remember { AppSettingsEntity() }
    val mask = settings?.privacyMaskingEnabled == true
    val minute = minuteOfDay(now)
    val dayStart = settings?.dayStartMinutes ?: defaults.dayStartMinutes
    val dayEnd = settings?.dayEndMinutes ?: defaults.dayEndMinutes
    // Today's buttons act on today, whatever date the Calendar tab was left on.
    val autoPlan = {
        planner.selectDate(today)
        planner.previewAutoSchedule()
    }
    Row(Modifier.fillMaxWidth().padding(top = Space.l), verticalAlignment = Alignment.CenterVertically) {
        Text("Schedule", style = TimelyType.TitleM, color = TimelyColors.TextPrimary, modifier = Modifier.weight(1f))
        val chrome by planner.chrome.collectAsState()
        TextAction(if (chrome.aiBusy) "Planning…" else "Auto-plan", { if (!chrome.aiBusy) autoPlan() })
        TextAction("Add", { planner.newTask(today) })
    }
    overnight.forEach { task ->
        Row(
            Modifier.fillMaxWidth().clickable { planner.editTask(task) }.heightIn(min = 48.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Spacer(Modifier.width(72.dp))
            Text(
                "Until ${Dates.formatTime(task.startTimeMinutes + task.durationMinutes)} · ${task.displayTitle(mask)}",
                style = TimelyType.Label, color = TimelyColors.TextSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis
            )
        }
    }
    if (todays.isEmpty()) {
        EmptyState(
            Icons.Rounded.Event, "A clear day",
            "Add a block, or let Auto-plan fit your backlog between ${Dates.formatTime(dayStart)} and ${Dates.formatTime(dayEnd)}.",
            action = "Add block", onAction = { planner.newTask(today) }
        )
    } else {
        // Free time starts after anything still running from last night.
        val freeFrom = maxOf(dayStart, overnight.maxOfOrNull { it.startTimeMinutes + it.durationMinutes - 1440 } ?: 0)
        val items = timelineItems(todays, legs, freeFrom, dayEnd, minute)
        Column(Modifier.padding(top = Space.s)) {
            for (item in items) {
                when (item) {
                    is TimelineItem.Now -> NowLine(item.minute)
                    is TimelineItem.Free -> FreeGap(item.start, item.minutes) {
                        planner.newTask(today, startMinutes = item.start.coerceAtLeast(minute))
                    }
                    is TimelineItem.Travel -> TravelLegRow(
                        item.leg,
                        onNavigate = legNavigate(item.leg, todays)?.let { request -> { planner.requestNavigate(request) } },
                        onFix = {
                            if (item.leg.problem == TravelPlanner.PROBLEM_NO_HOME) onTravel()
                            else todays.firstOrNull { it.id == item.leg.targetTaskId }?.let { planner.editTask(it) }
                        }
                    )
                    is TimelineItem.Block -> {
                        val task = item.task
                        // A journey row already says when to leave.
                        val dep = departures[TravelTargets.taskKey(task.id)]
                            .takeIf { settings?.autoTravelEnabled != false && legs.none { it.targetTaskId == task.id } }
                        TimelineBlock(planner, focus, task, dep, now, minute, mask)
                    }
                }
            }
        }
    }
    if (backlog.isNotEmpty()) {
        Row(
            Modifier
                .fillMaxWidth()
                .padding(top = Space.l)
                .glass(RoundedCornerShape(Radii.Card), GlassLevel.One, shadow = false)
                .clickable { autoPlan() }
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
    minute: Int,
    mask: Boolean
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
                        task.displayTitle(mask), style = TimelyType.BodyStrong,
                        color = if (task.isCompleted) TimelyColors.TextMuted else TimelyColors.TextPrimary,
                        textDecoration = if (task.isCompleted) TextDecoration.LineThrough else null,
                        maxLines = 2, overflow = TextOverflow.Ellipsis
                    )
                    val meta = listOfNotNull(
                        task.category.takeIf { it.isNotBlank() },
                        task.displayLocation(mask).takeIf { it.isNotBlank() },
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
