package com.example.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckBox
import androidx.compose.material.icons.rounded.CheckBoxOutlineBlank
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
import com.example.data.local.TaskBlockEntity
import com.example.domain.time.Dates
import com.example.domain.travel.TravelLeg
import com.example.domain.travel.TravelSource
import com.example.ui.components.IconAction
import com.example.ui.components.PrimaryButton
import com.example.ui.components.SecondaryButton
import com.example.ui.components.TimelyDialog
import com.example.ui.components.TimelySheet
import com.example.ui.components.ToggleRow
import com.example.ui.theme.Space
import com.example.ui.theme.TimelyColors
import com.example.ui.theme.TimelyType
import com.example.ui.viewmodel.AutoSchedulePreview
import com.example.ui.viewmodel.PlannerViewModel

internal enum class Ritual { KICKOFF, WRAPUP }

/**
 * Which ritual fits this time of day: the kickoff inside the day, the wrap-up after it ends.
 * A day whose end isn't after its start runs past midnight.
 */
internal fun ritualDue(dayStart: Int, dayEnd: Int, now: Int): Ritual? = when {
    dayEnd <= dayStart -> if (now >= dayStart || now < dayEnd) Ritual.KICKOFF else Ritual.WRAPUP
    now >= dayEnd -> Ritual.WRAPUP
    now >= dayStart -> Ritual.KICKOFF
    else -> null
}

/** The date the current day started on: yesterday for an overnight day until the next one begins. */
internal fun ritualDate(dayStart: Int, dayEnd: Int, now: Int, today: java.time.LocalDate): java.time.LocalDate =
    if (dayEnd <= dayStart && now < dayStart) today.minusDays(1) else today

@Composable
private fun rememberRitualDay(planner: PlannerViewModel): String {
    val settings by planner.settings.collectAsState()
    val s = settings ?: return Dates.today()
    return Dates.format(ritualDate(s.dayStartMinutes, s.dayEndMinutes, Dates.nowMinutesOfDay(), java.time.LocalDate.now()))
}

/** Scheduled blocks of one day, without all-day calendar entries, which aren't time spent. */
private fun blocksOn(tasks: List<TaskBlockEntity>, date: String) = tasks.filter {
    it.dateString == date && !it.isBacklog && !(it.calendarSource != "LOCAL" && it.durationMinutes >= 1440)
}

@Composable
fun KickoffDialog(planner: PlannerViewModel) {
    val tasks by planner.tasks.collectAsState()
    val todays = blocksOn(tasks, rememberRitualDay(planner))
    val backlog = tasks.count { it.isBacklog && !it.isCompleted }
    var intention by remember { mutableStateOf("") }
    var review by remember { mutableStateOf(backlog > 0) }
    TimelyDialog(
        "Good morning", { planner.setKickoffOpen(false) }, "Start day",
        { planner.completeKickoff(intention.trim(), review) }
    ) {
        Text(
            "${todays.size} blocks · ${Dates.formatDuration(todays.sumOf { it.durationMinutes })} planned" +
                if (backlog > 0) " · $backlog in Backlog" else "",
            style = TimelyType.Body, color = TimelyColors.TextSecondary
        )
        Spacer(Modifier.height(Space.m))
        TimelyField(intention, { intention = it }, "Today's one thing", placeholder = "What would make today a win?")
        if (backlog > 0) ToggleRow("Fit Backlog into today", review, { review = it })
    }
}

@Composable
fun WrapupDialog(planner: PlannerViewModel) {
    val tasks by planner.tasks.collectAsState()
    val todays = blocksOn(tasks, rememberRitualDay(planner))
    // Imported events belong to their calendar, so they aren't offered for the Backlog.
    val open = todays.filter { !it.isCompleted && it.calendarSource == "LOCAL" }
    // Kept by id, so a block that changes while the dialog is open stays ticked.
    val keep = remember { mutableStateListOf<Long>() }
    var reflection by remember { mutableStateOf("") }
    TimelyDialog(
        "Wrap up", { planner.setWrapupOpen(false) }, "Done",
        { planner.completeWrapup(reflection.trim(), open.filterNot { it.id in keep }) }
    ) {
        Text(
            "${todays.count { it.isCompleted }} of ${todays.size} done · " +
                "${Dates.formatDuration(todays.filter { it.isCompleted }.sumOf { it.actualMinutesSpent })} focused",
            style = TimelyType.Body, color = TimelyColors.TextSecondary
        )
        if (open.isNotEmpty()) {
            Text("Move to Backlog", style = TimelyType.Caption, color = TimelyColors.TextMuted, modifier = Modifier.padding(top = Space.m))
            open.forEach { t ->
                val on = t.id !in keep
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconAction(if (on) Icons.Rounded.CheckBox else Icons.Rounded.CheckBoxOutlineBlank, t.title, {
                        if (on) keep.add(t.id) else keep.remove(t.id)
                    })
                    Text(t.title, style = TimelyType.Body, color = TimelyColors.TextPrimary)
                }
            }
        }
        Spacer(Modifier.height(Space.s))
        TimelyField(reflection, { reflection = it }, "Reflection", placeholder = "One line about today", singleLine = false)
    }
}

/** One journey in the auto-plan preview, e.g. "Drive to North Studio, 20 min, leave 9:10 AM". */
internal fun legLine(leg: TravelLeg): String {
    val place = leg.destinationName.substringBefore(',').ifBlank { leg.targetTitle }
    val minutes = leg.travelMinutes
    val line = if (minutes == null) {
        "Check travel time to $place"
    } else {
        val verb = when (leg.travelMode) {
            "WALKING" -> "Walk"
            "CYCLING" -> "Cycle"
            "TRANSIT" -> "Transit"
            else -> "Drive"
        }
        "$verb to $place, ${Dates.formatDuration(minutes)}" +
            (leg.leaveMinutes?.let { ", leave ${Dates.formatTime(it)}" } ?: "") +
            (if (leg.source == TravelSource.ESTIMATED) ", est." else "")
    }
    return leg.problem?.let { "$line · $it" } ?: line
}

@Composable
fun AutoSchedulePreviewSheet(planner: PlannerViewModel, preview: AutoSchedulePreview) {
    TimelySheet(
        "Auto-plan", planner::dismissAutoSchedule,
        footer = {
            Row(horizontalArrangement = Arrangement.spacedBy(Space.s)) {
                SecondaryButton("Cancel", planner::dismissAutoSchedule, Modifier.weight(1f))
                PrimaryButton("Apply", planner::applyAutoSchedule, Modifier.weight(1f), enabled = preview.moves.isNotEmpty())
            }
        }
    ) {
        Text(
            when {
                preview.moves.isEmpty() && preview.unplaced > 0 -> "${preview.unplaced} won't fit"
                preview.moves.isEmpty() -> "Nothing to move. Your day already fits."
                else -> (if (preview.moves.size == 1) "1 change" else "${preview.moves.size} changes") +
                    if (preview.unplaced > 0) " · ${preview.unplaced} won't fit" else ""
            },
            style = TimelyType.Body, color = TimelyColors.TextSecondary
        )
        preview.aiNote?.let {
            Spacer(Modifier.height(Space.xs))
            Text(it, style = TimelyType.Caption, color = TimelyColors.Accent)
        }
        Spacer(Modifier.height(Space.m))
        preview.moves.forEach { (before, after) ->
            Row(Modifier.fillMaxWidth().padding(vertical = Space.s), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(after.title, style = TimelyType.BodyStrong, color = TimelyColors.TextPrimary)
                    Text(
                        when {
                            before == null -> "New · ${Dates.formatDuration(after.durationMinutes)}"
                            before.isBacklog -> "From Backlog"
                            else -> "Was ${Dates.formatTime(before.startTimeMinutes)}"
                        },
                        style = TimelyType.Caption, color = TimelyColors.TextMuted
                    )
                }
                Text(Dates.formatTime(after.startTimeMinutes), style = TimelyType.MonoS, color = TimelyColors.TextPrimary)
            }
        }
        if (preview.legs.isNotEmpty()) {
            Text("Travel", style = TimelyType.Caption, color = TimelyColors.TextMuted, modifier = Modifier.padding(top = Space.m))
            preview.legs.forEach { leg ->
                Text(
                    legLine(leg), style = TimelyType.Body, color = TimelyColors.TextSecondary,
                    modifier = Modifier.padding(vertical = Space.xs)
                )
            }
        }
    }
}
