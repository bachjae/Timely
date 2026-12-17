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

@Composable
fun KickoffDialog(planner: PlannerViewModel) {
    val tasks by planner.tasks.collectAsState()
    val today = Dates.today()
    val todays = tasks.filter { it.dateString == today && !it.isBacklog }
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
    val today = Dates.today()
    val todays = tasks.filter { it.dateString == today && !it.isBacklog }
    // Calendar events belong to their date; sending one to Backlog would hide it after the next sync.
    val open = todays.filter { !it.isCompleted && it.calendarSource == "LOCAL" }
    val toBacklog = remember { mutableStateListOf<TaskBlockEntity>().apply { addAll(open) } }
    var reflection by remember { mutableStateOf("") }
    TimelyDialog(
        "Wrap up", { planner.setWrapupOpen(false) }, "Done",
        { planner.completeWrapup(reflection.trim(), toBacklog.toList()) }
    ) {
        Text(
            "${todays.count { it.isCompleted }} of ${todays.size} done · " +
                "${Dates.formatDuration(todays.filter { it.isCompleted }.sumOf { it.actualMinutesSpent })} focused",
            style = TimelyType.Body, color = TimelyColors.TextSecondary
        )
        if (open.isNotEmpty()) {
            Text("Move to Backlog", style = TimelyType.Caption, color = TimelyColors.TextMuted, modifier = Modifier.padding(top = Space.m))
            open.forEach { t ->
                val on = t in toBacklog
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconAction(if (on) Icons.Rounded.CheckBox else Icons.Rounded.CheckBoxOutlineBlank, t.title, {
                        if (on) toBacklog.remove(t) else toBacklog.add(t)
                    })
                    Text(t.title, style = TimelyType.Body, color = TimelyColors.TextPrimary)
                }
            }
        }
        Spacer(Modifier.height(Space.s))
        TimelyField(reflection, { reflection = it }, "Reflection", placeholder = "One line about today", singleLine = false)
    }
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
                preview.moves.isEmpty() && preview.unplaced > 0 ->
                    "No room today. ${preview.unplaced} ${if (preview.unplaced == 1) "block stays" else "blocks stay"} in Backlog."
                preview.moves.isEmpty() -> "Nothing to move. Your day already fits."
                else -> "${preview.moves.size} ${if (preview.moves.size == 1) "change" else "changes"}" +
                    (if (preview.displaced > 0) " · ${preview.displaced} to Backlog" else "") +
                    (if (preview.unplaced > 0) " · ${preview.unplaced} still won't fit" else "")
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
                            before == null && after.isBacklog -> "New · ${Dates.formatDuration(after.durationMinutes)} · no room, stays in Backlog"
                            before == null -> "New · ${Dates.formatDuration(after.durationMinutes)}"
                            after.isBacklog -> "Was ${Dates.formatTime(before.startTimeMinutes)} · no room left"
                            before.isBacklog -> "From Backlog · ${Dates.formatDuration(after.durationMinutes)}"
                            before.durationMinutes != after.durationMinutes ->
                                "Was ${Dates.formatTime(before.startTimeMinutes)} · split, ${Dates.formatDuration(after.durationMinutes)} here"
                            else -> "Was ${Dates.formatTime(before.startTimeMinutes)}"
                        },
                        style = TimelyType.Caption, color = TimelyColors.TextMuted
                    )
                }
                Text(
                    if (after.isBacklog) "Backlog" else Dates.formatTime(after.startTimeMinutes),
                    style = TimelyType.MonoS,
                    color = if (after.isBacklog) TimelyColors.TextMuted else TimelyColors.TextPrimary
                )
            }
        }
    }
}
