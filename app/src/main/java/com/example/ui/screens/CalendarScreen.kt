package com.example.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.EventAvailable
import androidx.compose.material.icons.rounded.Sync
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
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.data.local.ReminderEntity
import com.example.data.local.TaskBlockEntity
import com.example.domain.displayLocation
import com.example.domain.displayTitle
import com.example.domain.time.Dates
import com.example.ui.components.EmptyState
import com.example.ui.components.GlassLevel
import com.example.ui.components.IconAction
import com.example.ui.components.SegmentedControl
import com.example.ui.components.glass
import com.example.ui.theme.Radii
import com.example.ui.theme.Space
import com.example.ui.theme.TimelyColors
import com.example.ui.theme.TimelyType
import com.example.ui.viewmodel.PlannerViewModel
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.time.temporal.TemporalAdjusters
import java.util.Locale

private enum class CalendarView(val label: String) { MONTH("Month"), WEEK("Week"), DAY("Day") }

@Composable
fun CalendarScreen(planner: PlannerViewModel) {
    val chrome by planner.chrome.collectAsState()
    val tasks by planner.tasks.collectAsState()
    val reminders by planner.reminders.collectAsState()
    var view by remember { mutableStateOf(CalendarView.MONTH) }
    val selected = Dates.parseOrNull(chrome.selectedDate) ?: LocalDate.now()
    // Arrows page the month without moving the selection; a new selection (here or from Today) brings it back.
    var month by remember(chrome.selectedDate) { mutableStateOf(YearMonth.from(selected)) }
    val headerMonth = if (view == CalendarView.MONTH) month else YearMonth.from(selected)
    val settings by planner.settings.collectAsState()

    val zone = ZoneId.systemDefault()
    val byDate = remember(tasks) { tasks.filter { !it.isBacklog }.groupBy { it.dateString } }
    val remindersByDate = remember(reminders) {
        reminders.filter { !it.isCompleted && it.dueAtMillis != null }
            .groupBy { Instant.ofEpochMilli(it.dueAtMillis!!).atZone(zone).toLocalDate().toString() }
    }

    fun select(date: LocalDate) {
        planner.selectDate(Dates.format(date))
        month = YearMonth.from(date)
    }

    val selectedKey = Dates.format(selected)
    if (view == CalendarView.DAY) {
        LaunchedEffect(selectedKey, settings?.autoTravelEnabled) { planner.measureTravel(selectedKey) }
    }

    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .statusBarsPadding()
            .padding(horizontal = Space.Gutter)
            .padding(bottom = 140.dp)
    ) {
        Row(Modifier.fillMaxWidth().padding(top = Space.l), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(headerMonth.year.toString(), style = TimelyType.Caption, color = TimelyColors.TextMuted)
                Text(
                    headerMonth.month.getDisplayName(TextStyle.FULL, Locale.getDefault()),
                    style = TimelyType.Display, color = TimelyColors.TextPrimary
                )
            }
            IconAction(Icons.Rounded.Sync, "Sync calendars", { planner.syncAllCalendars() }, enabled = !chrome.isSyncing)
            IconAction(Icons.Rounded.Add, "Add block", { planner.newTask(Dates.format(selected)) })
        }
        Spacer(Modifier.height(Space.l))
        SegmentedControl(CalendarView.entries, view, { it.label }, { view = it }, Modifier.fillMaxWidth())
        Spacer(Modifier.height(Space.l))

        when (view) {
            CalendarView.MONTH -> MonthGrid(month, selected, byDate, remindersByDate, { month = it }, ::select)
            CalendarView.WEEK -> WeekStrip(selected, byDate, ::select)
            CalendarView.DAY -> DayHeader(selected, ::select)
        }

        Spacer(Modifier.height(Space.xl))
        Text(
            Dates.relativeDay(selected) + " · " + selected.format(DateTimeFormatter.ofPattern("EEE d MMM", Locale.getDefault())),
            style = TimelyType.TitleM, color = TimelyColors.TextPrimary
        )
        Spacer(Modifier.height(Space.s))
        Agenda(
            planner,
            byDate[selectedKey].orEmpty().sortedBy { it.startTimeMinutes },
            carriedInto(selected, byDate),
            remindersByDate[selectedKey].orEmpty().sortedBy { it.dueAtMillis },
            selectedKey,
            hourly = view == CalendarView.DAY
        )
    }
}

@Composable
private fun MonthGrid(
    month: YearMonth,
    selected: LocalDate,
    byDate: Map<String, List<TaskBlockEntity>>,
    remindersByDate: Map<String, List<ReminderEntity>>,
    onMonth: (YearMonth) -> Unit,
    onSelect: (LocalDate) -> Unit
) {
    val today = LocalDate.now()
    Column(
        Modifier.fillMaxWidth().glass(RoundedCornerShape(Radii.Card), GlassLevel.One).padding(Space.m)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconAction(Icons.AutoMirrored.Rounded.KeyboardArrowLeft, "Previous month", { onMonth(month.minusMonths(1)) })
            Text(
                month.format(DateTimeFormatter.ofPattern("MMMM yyyy", Locale.getDefault())),
                style = TimelyType.BodyStrong, color = TimelyColors.TextPrimary,
                modifier = Modifier.weight(1f), textAlign = TextAlign.Center
            )
            IconAction(Icons.AutoMirrored.Rounded.KeyboardArrowRight, "Next month", { onMonth(month.plusMonths(1)) })
        }
        Row(Modifier.fillMaxWidth()) {
            for (d in DayOfWeek.entries) {
                Text(
                    d.getDisplayName(TextStyle.NARROW, Locale.getDefault()),
                    style = TimelyType.Caption, color = TimelyColors.TextMuted,
                    modifier = Modifier.weight(1f), textAlign = TextAlign.Center
                )
            }
        }
        Spacer(Modifier.height(Space.xs))
        val first = month.atDay(1).with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
        for (week in 0 until 6) {
            val weekStart = first.plusWeeks(week.toLong())
            if (weekStart > month.atEndOfMonth()) break
            Row(Modifier.fillMaxWidth()) {
                for (i in 0 until 7) {
                    val date = weekStart.plusDays(i.toLong())
                    val inMonth = date.month == month.month
                    val count = byDate[Dates.format(date)].orEmpty().size + carriedInto(date, byDate).size +
                        remindersByDate[date.toString()].orEmpty().size
                    DayCell(date, inMonth, date == selected, date == today, count, Modifier.weight(1f)) { onSelect(date) }
                }
            }
        }
    }
}

@Composable
private fun DayCell(date: LocalDate, inMonth: Boolean, selected: Boolean, today: Boolean, count: Int, modifier: Modifier, onClick: () -> Unit) {
    Column(
        modifier
            .aspectRatio(0.9f)
            .clip(RoundedCornerShape(Radii.Field))
            .background(if (selected) TimelyColors.TextPrimary else androidx.compose.ui.graphics.Color.Transparent)
            .clickable(onClick = onClick)
            .semantics { contentDescription = "${date.dayOfMonth} ${date.month}, $count items" },
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Text(
            date.dayOfMonth.toString(),
            style = if (today) TimelyType.BodyStrong else TimelyType.Body,
            color = when {
                selected -> TimelyColors.Inverse
                today -> TimelyColors.Accent
                inMonth -> TimelyColors.TextPrimary
                else -> TimelyColors.TextDisabled
            }
        )
        Row(Modifier.height(6.dp), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
            repeat(count.coerceAtMost(3)) {
                Box(Modifier.size(4.dp).clip(CircleShape).background(if (selected) TimelyColors.Inverse else TimelyColors.TextSecondary))
            }
        }
    }
}

@Composable
private fun WeekStrip(selected: LocalDate, byDate: Map<String, List<TaskBlockEntity>>, onSelect: (LocalDate) -> Unit) {
    val start = selected.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
    val today = LocalDate.now()
    Column {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconAction(Icons.AutoMirrored.Rounded.KeyboardArrowLeft, "Previous week", { onSelect(selected.minusWeeks(1)) })
            Spacer(Modifier.weight(1f))
            Text("Week ${selected.get(java.time.temporal.IsoFields.WEEK_OF_WEEK_BASED_YEAR)}", style = TimelyType.Label, color = TimelyColors.TextSecondary)
            Spacer(Modifier.weight(1f))
            IconAction(Icons.AutoMirrored.Rounded.KeyboardArrowRight, "Next week", { onSelect(selected.plusWeeks(1)) })
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(Space.xs)) {
            for (i in 0 until 7) {
                val date = start.plusDays(i.toLong())
                val tasks = byDate[Dates.format(date)].orEmpty()
                // Only the hours that fall on this date: a night shift counts on both sides of midnight.
                val minutes = tasks.sumOf { minOf(it.durationMinutes, 1440 - it.startTimeMinutes) } +
                    carriedInto(date, byDate).sumOf { minOf(it.startTimeMinutes + it.durationMinutes - 1440, 1440) }
                val isSel = date == selected
                Column(
                    Modifier
                        .weight(1f)
                        .height(120.dp)
                        .clip(RoundedCornerShape(Radii.Field))
                        .background(if (isSel) TimelyColors.TextPrimary else TimelyColors.Solid)
                        .clickable { onSelect(date) }
                        .padding(vertical = Space.s),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    val fg = if (isSel) TimelyColors.Inverse else if (date == today) TimelyColors.Accent else TimelyColors.TextPrimary
                    Text(date.dayOfWeek.getDisplayName(TextStyle.SHORT, Locale.getDefault()), style = TimelyType.Caption, color = fg.copy(alpha = 0.7f))
                    Text(date.dayOfMonth.toString(), style = TimelyType.BodyStrong, color = fg)
                    Spacer(Modifier.weight(1f))
                    // Load bar: how full the day is, out of 8 hours.
                    Box(Modifier.width(6.dp).height(48.dp).clip(CircleShape).background(if (isSel) TimelyColors.Inverse.copy(alpha = 0.15f) else TimelyColors.Raised), contentAlignment = Alignment.BottomCenter) {
                        Box(Modifier.width(6.dp).height((48 * (minutes / 480f).coerceIn(0f, 1f)).dp).clip(CircleShape).background(fg))
                    }
                }
            }
        }
    }
}

@Composable
private fun DayHeader(selected: LocalDate, onSelect: (LocalDate) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        IconAction(Icons.AutoMirrored.Rounded.KeyboardArrowLeft, "Previous day", { onSelect(selected.minusDays(1)) })
        Text(
            selected.format(DateTimeFormatter.ofPattern("EEEE d MMMM", Locale.getDefault())),
            style = TimelyType.BodyStrong, color = TimelyColors.TextPrimary, modifier = Modifier.weight(1f), textAlign = TextAlign.Center
        )
        IconAction(Icons.AutoMirrored.Rounded.KeyboardArrowRight, "Next day", { onSelect(selected.plusDays(1)) })
    }
}

/** Blocks that started the day before and are still running after midnight. */
private fun carriedInto(date: LocalDate, byDate: Map<String, List<TaskBlockEntity>>): List<TaskBlockEntity> =
    byDate[Dates.format(date.minusDays(1))].orEmpty()
        .filter { it.startTimeMinutes + it.durationMinutes > 1440 }
        .sortedBy { it.startTimeMinutes + it.durationMinutes }

@Composable
private fun Agenda(
    planner: PlannerViewModel,
    tasks: List<TaskBlockEntity>,
    carried: List<TaskBlockEntity>,
    reminders: List<ReminderEntity>,
    date: String,
    hourly: Boolean
) {
    if (tasks.isEmpty() && carried.isEmpty() && reminders.isEmpty()) {
        EmptyState(Icons.Rounded.EventAvailable, "Nothing planned", "Tap + to add a block for this day.")
        return
    }
    val settings by planner.settings.collectAsState()
    val mask = settings?.privacyMaskingEnabled == true
    Column(verticalArrangement = Arrangement.spacedBy(Space.s)) {
        for (t in carried) {
            AgendaBlock(planner, t, mask, "Until ${Dates.formatTime(t.startTimeMinutes + t.durationMinutes)}", height = null)
        }
        val items = if (hourly) {
            timelineItems(tasks, rememberDayLegs(planner, date), dayStart = null, dayEnd = 1440, nowMinute = null)
        } else {
            tasks.map { TimelineItem.Block(it) }
        }
        for (item in items) {
            when (item) {
                is TimelineItem.Block -> {
                    val t = item.task
                    AgendaBlock(
                        planner, t, mask,
                        "${Dates.formatTime(t.startTimeMinutes)} – ${Dates.formatTime(t.startTimeMinutes + t.durationMinutes)}",
                        height = if (hourly) (t.durationMinutes.coerceIn(30, 240) * 1.2f).dp else null
                    )
                }
                is TimelineItem.Travel -> {
                    val leg = item.leg
                    val target = tasks.firstOrNull { it.id == leg.targetTaskId }
                    val navigate = legNavigate(leg, tasks)
                    TravelLegRow(
                        leg,
                        onNavigate = navigate?.let { { planner.requestNavigate(it) } },
                        onFix = { target?.let { planner.editTask(it) } }
                    )
                }
                else -> Unit
            }
        }
        val now = System.currentTimeMillis()
        for (r in reminders) ReminderRow(planner, r, overdue = (r.dueAtMillis ?: now) < now)
    }
}

/** [height] is set on the Day view, where a longer block is taller. A short one still fits its text. */
@Composable
private fun AgendaBlock(planner: PlannerViewModel, t: TaskBlockEntity, mask: Boolean, time: String, height: Dp?) {
    val place = t.displayLocation(mask)
    Row(
        Modifier
            .fillMaxWidth()
            .then(if (height != null) Modifier.heightIn(min = height) else Modifier)
            .glass(RoundedCornerShape(Radii.Card), GlassLevel.One, shadow = false)
            .clickable { planner.editTask(t) }
            .padding(Space.l),
        verticalAlignment = if (height != null) Alignment.Top else Alignment.CenterVertically
    ) {
        Box(Modifier.width(3.dp).height(36.dp).clip(CircleShape).background(if (t.calendarSource == "LOCAL") TimelyColors.TextPrimary else TimelyColors.Control))
        Spacer(Modifier.width(Space.m))
        Column(Modifier.weight(1f)) {
            Text(t.displayTitle(mask), style = TimelyType.BodyStrong, color = if (t.isCompleted) TimelyColors.TextMuted else TimelyColors.TextPrimary, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(
                time + if (place.isNotBlank()) " · $place" else "",
                style = TimelyType.Caption, color = TimelyColors.TextMuted, maxLines = 1, overflow = TextOverflow.Ellipsis
            )
        }
    }
}
