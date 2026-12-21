package com.example.ui.screens.onboarding

import androidx.compose.foundation.layout.*
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.example.domain.schedule.WorkHours
import com.example.domain.time.Dates
import com.example.ui.components.GlassCard
import com.example.ui.components.Stepper
import com.example.ui.components.TimelyChip
import com.example.ui.components.ToggleRow
import com.example.ui.screens.OnboardingTitle
import com.example.ui.theme.Space
import com.example.ui.theme.TimelyColors
import com.example.ui.theme.TimelyType

private const val MinutesInDay = 1440
private const val ClockStep = 15
private val DayNames = listOf("Mon", "Tue", "Wed", "Thu", "Fri", "Sat", "Sun")
private val Weekdays = setOf(1, 2, 3, 4, 5)

/** Minutes from [from] forward to [to] on a 24-hour clock. */
internal fun clockSpan(from: Int, to: Int): Int = (to - from + MinutesInDay) % MinutesInDay

/**
 * Cuts the work hours down to the part that falls inside the day. The day and the shift may both
 * run past midnight. Hours entirely outside the day move to its nearer edge, keeping their length.
 * The returned start and end are never equal.
 */
internal fun clampWorkToDay(dayStart: Int, dayEnd: Int, workStart: Int, workEnd: Int): Pair<Int, Int> {
    val day = clockSpan(dayStart, dayEnd).let { if (it == 0) MinutesInDay else it }
    val length = clockSpan(workStart, workEnd).let { if (it == 0) day else it }
    val from = clockSpan(dayStart, workStart)
    // In minutes after the day starts. A shift can reach past 24 h and come back in at the start.
    val inside = listOf(from to minOf(from + length, day), 0 to minOf(from + length - MinutesInDay, day))
        .filter { it.second > it.first }
        .maxByOrNull { it.second - it.first }
        ?: run {
            val size = minOf(length, day)
            val nearerEnd = from - day < MinutesInDay - (from + length)
            if (nearerEnd) day - size to day else 0 to size
        }
    val start = (dayStart + inside.first) % MinutesInDay
    var end = (dayStart + inside.second) % MinutesInDay
    if (end == start) end = (start + MinutesInDay - ClockStep) % MinutesInDay
    return start to end
}

/**
 * A time of day that wraps around midnight, so a night-shift day can be entered. It never lands
 * on [other]: the two ends of a span stay different.
 * A button is off when the time it leads to is not [allowed].
 */
@Composable
internal fun ClockStepper(value: Int, other: Int, allowed: (Int) -> Boolean = { true }, onChange: (Int) -> Unit) {
    fun target(raw: Int): Int {
        val next = raw.mod(MinutesInDay)
        return if (next == other) (next + if (raw > value) ClockStep else -ClockStep).mod(MinutesInDay) else next
    }
    Stepper(
        value, { onChange(target(it)) }, -ClockStep..MinutesInDay, ClockStep,
        canDecrease = allowed(target(value - ClockStep)), canIncrease = allowed(target(value + ClockStep)),
        format = Dates::formatTime
    )
}

/** Work days, work hours and the "no set hours" switch. Onboarding and Settings both use it. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun WorkHoursControls(
    dayStart: Int, dayEnd: Int, start: Int, end: Int, days: Set<Int>,
    onHours: (start: Int, end: Int) -> Unit, onDays: (Set<Int>) -> Unit,
    modifier: Modifier = Modifier
) {
    Column(modifier.fillMaxWidth()) {
        if (days.isNotEmpty()) {
            FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(Space.s)) {
                DayNames.forEachIndexed { index, name ->
                    val day = index + 1
                    val on = day in days
                    TimelyChip(
                        name, Modifier.widthIn(min = 48.dp).semantics { selected = on }, selected = on,
                        onClick = { onDays(if (on) days - day else days + day) }
                    )
                }
            }
            Spacer(Modifier.height(Space.s))
            // Work stays inside the day and starts before it ends, counted from when the day starts.
            val dayLength = clockSpan(dayStart, dayEnd).let { if (it == 0) MinutesInDay else it }
            val from = clockSpan(dayStart, start)
            val to = clockSpan(dayStart, end).let { if (it == 0) MinutesInDay else it }
            TimeControl("Work starts") {
                ClockStepper(start, end, allowed = { next ->
                    val offset = clockSpan(dayStart, next)
                    offset < to && offset < dayLength
                }) { next -> onHours(next, end) }
            }
            TimeControl("Work ends") {
                ClockStepper(end, start, allowed = { next ->
                    val offset = clockSpan(dayStart, next).let { if (it == 0) MinutesInDay else it }
                    offset > from && offset <= dayLength
                }) { next -> onHours(start, next) }
            }
        }
        ToggleRow(
            "I don't work set hours", days.isEmpty(),
            { none -> onDays(if (none) emptySet() else Weekdays) }
        )
    }
}

@Composable
internal fun WorkSetup(
    dayStart: Int, dayEnd: Int, start: Int, end: Int, days: Set<Int>,
    onHours: (start: Int, end: Int) -> Unit, onDays: (Set<Int>) -> Unit
) {
    // The day was chosen on the step before, so pull the hours inside it on the way in.
    LaunchedEffect(Unit) {
        val (from, to) = clampWorkToDay(dayStart, dayEnd, start, end)
        if (from != start || to != end) onHours(from, to)
    }
    OnboardingTitle("Your work hours", "Work blocks go inside these hours. Everything else goes around them.")
    Spacer(Modifier.height(Space.x3))
    GlassCard(Modifier.fillMaxWidth()) {
        WorkHoursControls(dayStart, dayEnd, start, end, days, onHours, onDays)
    }
    if (days.isEmpty()) {
        Spacer(Modifier.height(Space.m))
        Text("Timely will plan anything at any time of your day.", style = TimelyType.Label, color = TimelyColors.TextSecondary)
    } else {
        Spacer(Modifier.height(Space.m))
        Text(
            "${Dates.formatDuration(clockSpan(start, end))} on ${days.size} ${if (days.size == 1) "day" else "days"} a week",
            style = TimelyType.Label, color = TimelyColors.TextSecondary
        )
    }
}
