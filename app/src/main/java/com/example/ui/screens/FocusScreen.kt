package com.example.ui.screens

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.LinkOff
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Replay
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.TaskAlt
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.domain.displayTitle
import com.example.domain.engine.FocusAudioSynthesizer
import com.example.domain.time.Dates
import com.example.ui.components.GlassLevel
import com.example.ui.components.IconAction
import com.example.ui.components.ListRow
import com.example.ui.components.PrimaryButton
import com.example.ui.components.SecondaryButton
import com.example.ui.components.SegmentedControl
import com.example.ui.components.TimelyChip
import com.example.ui.components.TimelySheet
import com.example.ui.components.glass
import com.example.ui.theme.Radii
import com.example.ui.theme.Space
import com.example.ui.theme.TimelyColors
import com.example.ui.theme.TimelyType
import com.example.ui.viewmodel.FocusMode
import com.example.ui.viewmodel.FocusViewModel
import com.example.ui.viewmodel.PlannerViewModel

@Composable
fun FocusScreen(planner: PlannerViewModel, focus: FocusViewModel) {
    val state by focus.state.collectAsState()
    val tasks by planner.tasks.collectAsState()
    var soundSheet by remember { mutableStateOf(false) }
    var taskSheet by remember { mutableStateOf(false) }
    val settings by planner.settings.collectAsState()
    val mask = settings?.privacyMaskingEnabled == true
    // The stored row, so a rename shows and a deleted block doesn't linger.
    val linked = state.linkedTask?.let { link -> tasks.firstOrNull { it.id == link.id } }

    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .statusBarsPadding()
            .padding(horizontal = Space.Gutter)
            .padding(bottom = 140.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Row(Modifier.fillMaxWidth().padding(top = Space.l), verticalAlignment = Alignment.CenterVertically) {
            Text("Focus", style = TimelyType.Display, color = TimelyColors.TextPrimary, modifier = Modifier.weight(1f))
            Text(state.sessionLabel, style = TimelyType.Caption, color = TimelyColors.TextMuted)
        }
        Spacer(Modifier.height(Space.l))
        SegmentedControl(FocusMode.entries, state.mode, { it.label }, focus::setMode, Modifier.fillMaxWidth())

        // Linked task row.
        Row(
            Modifier
                .padding(top = Space.l)
                .fillMaxWidth()
                .glass(RoundedCornerShape(Radii.Card), GlassLevel.One, shadow = false)
                .clickable { taskSheet = true }
                .padding(horizontal = Space.l, vertical = Space.m),
            verticalAlignment = Alignment.CenterVertically
        ) {
            androidx.compose.material3.Icon(Icons.Rounded.TaskAlt, null, tint = TimelyColors.TextSecondary)
            Spacer(Modifier.width(Space.m))
            Column(Modifier.weight(1f)) {
                Text("Working on", style = TimelyType.Caption, color = TimelyColors.TextMuted)
                Text(linked?.displayTitle(mask) ?: "Pick a task", style = TimelyType.BodyStrong, color = TimelyColors.TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            if (linked != null) IconAction(Icons.Rounded.LinkOff, "Unlink task", { focus.link(null) }, tint = TimelyColors.TextMuted)
        }

        Spacer(Modifier.height(Space.x3))
        TimerRing(state.progress, state.remainingSeconds, state.running, state.mode == FocusMode.FOCUS, state.mode.label)
        Spacer(Modifier.height(Space.x3))

        if (!state.started) {
            val presets = if (state.mode == FocusMode.FOCUS) listOf(15, 25, 50, 90) else listOf(5, 10, 15, 20)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(Space.s)) {
                presets.forEach { m ->
                    TimelyChip("$m min", Modifier.weight(1f), selected = state.durationMinutes == m, onClick = { focus.setDuration(m) })
                }
            }
            Spacer(Modifier.height(Space.xl))
        }

        if (state.finished && state.mode == FocusMode.FOCUS) {
            Text("Nice work. Take a break?", style = TimelyType.BodyStrong, color = TimelyColors.TextPrimary)
            Spacer(Modifier.height(Space.m))
            Row(horizontalArrangement = Arrangement.spacedBy(Space.s)) {
                SecondaryButton("Skip", focus::skipBreak)
                PrimaryButton("Start break", focus::startBreak)
            }
        } else {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(Space.s), verticalAlignment = Alignment.CenterVertically) {
                if (state.started) {
                    SecondaryButton("End", focus::end, Modifier.weight(1f), icon = Icons.Rounded.Stop)
                }
                PrimaryButton(
                    when {
                        state.running -> "Pause"
                        state.started -> "Resume"
                        else -> "Start ${state.mode.label.lowercase()}"
                    },
                    { if (state.running) focus.pause() else focus.start() },
                    Modifier.weight(if (state.started) 1f else 1f),
                    icon = if (state.running) Icons.Rounded.Pause else Icons.Rounded.PlayArrow
                )
                if (state.started && !state.running) IconAction(Icons.Rounded.Replay, "Reset", focus::reset)
            }
        }

        Spacer(Modifier.height(Space.l))
        Row(
            Modifier
                .fillMaxWidth()
                .glass(RoundedCornerShape(Radii.Card), GlassLevel.One, shadow = false)
                .clickable { soundSheet = true }
                .padding(horizontal = Space.l, vertical = Space.m),
            verticalAlignment = Alignment.CenterVertically
        ) {
            androidx.compose.material3.Icon(Icons.Rounded.GraphicEq, null, tint = if (state.sound != null) TimelyColors.Accent else TimelyColors.TextSecondary)
            Spacer(Modifier.width(Space.m))
            Column(Modifier.weight(1f)) {
                Text("Sound", style = TimelyType.Caption, color = TimelyColors.TextMuted)
                Text(state.sound?.displayName ?: "Off", style = TimelyType.BodyStrong, color = TimelyColors.TextPrimary)
            }
        }
    }

    if (soundSheet) {
        TimelySheet("Focus sound", { soundSheet = false }) {
            ListRow("Off", onClick = { focus.setSound(null); soundSheet = false }, trailing = { if (state.sound == null) Check() })
            FocusAudioSynthesizer.SoundType.entries.forEach { s ->
                ListRow(s.displayName, supporting = s.description, onClick = { focus.setSound(s); soundSheet = false }, trailing = { if (state.sound == s) Check() })
            }
        }
    }
    if (taskSheet) {
        val today = Dates.today()
        val candidates = tasks.filter { !it.isCompleted && (it.dateString == today || it.isBacklog) }.sortedBy { it.startTimeMinutes }
        TimelySheet("Link a task", { taskSheet = false }) {
            if (candidates.isEmpty()) Text("No open tasks today.", style = TimelyType.Body, color = TimelyColors.TextMuted, modifier = Modifier.padding(vertical = Space.l))
            candidates.forEach { t ->
                ListRow(
                    t.displayTitle(mask),
                    supporting = if (t.isBacklog) "Backlog" else "${Dates.formatTime(t.startTimeMinutes)} · ${Dates.formatDuration(t.durationMinutes)}",
                    onClick = { focus.link(t); taskSheet = false }
                )
            }
        }
    }
}

@Composable
private fun Check() = androidx.compose.material3.Icon(Icons.Rounded.TaskAlt, "Selected", tint = TimelyColors.Accent)

@Composable
private fun TimerRing(progress: Float, remainingSeconds: Int, running: Boolean, focusMode: Boolean, label: String) {
    val animated by animateFloatAsState(progress, tween(900), label = "ring")
    val minutes = remainingSeconds / 60
    val seconds = remainingSeconds % 60
    Box(
        Modifier.size(288.dp).semantics { contentDescription = "$label, $minutes minutes $seconds seconds left" },
        contentAlignment = Alignment.Center
    ) {
        Canvas(Modifier.fillMaxSize()) {
            val stroke = 8.dp.toPx()
            val inset = stroke / 2 + 12.dp.toPx()
            val arcSize = Size(size.width - inset * 2, size.height - inset * 2)
            val topLeft = Offset(inset, inset)
            drawArc(TimelyColors.RingTrack.copy(alpha = 0.5f), -90f, 360f, false, topLeft, arcSize, style = Stroke(stroke))
            val arc = if (focusMode) TimelyColors.Accent else Color.White
            if (running && focusMode) {
                drawArc(TimelyColors.AccentGlow, -90f, 360f * animated, false, topLeft, arcSize, style = Stroke(stroke * 3, cap = StrokeCap.Round))
            }
            drawArc(arc, -90f, 360f * animated, false, topLeft, arcSize, style = Stroke(stroke, cap = StrokeCap.Round))
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text("%02d:%02d".format(minutes, seconds), style = TimelyType.MonoXL, color = TimelyColors.TextPrimary)
            Text(label, style = TimelyType.Label, color = TimelyColors.TextMuted)
        }
    }
}
