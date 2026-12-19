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
import androidx.compose.material.icons.rounded.Shield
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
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
    val compactPresets = LocalDensity.current.fontScale > 1.1f || androidx.compose.ui.platform.LocalConfiguration.current.screenWidthDp < 380
    var limits by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(false) }
    if (limits) FocusRulesSheet(planner) { limits = false }
    var soundSheet by remember { mutableStateOf(false) }
    var taskSheet by remember { mutableStateOf(false) }

    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = Space.Gutter)
            .padding(bottom = Space.l),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Row(Modifier.fillMaxWidth().padding(top = Space.l), verticalAlignment = Alignment.CenterVertically) {
            Text("Focus", style = TimelyType.Display, color = TimelyColors.TextPrimary, modifier = Modifier.weight(1f))
            TimelyChip("App limits", icon = Icons.Rounded.Shield) { limits = true }
        }
        Spacer(Modifier.height(Space.l))
        SegmentedControl(FocusMode.entries, state.mode, { it.label }, focus::setMode, Modifier.fillMaxWidth())

        // Linked task row.
        Row(
            Modifier
                .padding(top = Space.l)
                .fillMaxWidth()
                .glass(RoundedCornerShape(Radii.Card), GlassLevel.One, shadow = false)
                .clickable(role = Role.Button) { taskSheet = true }
                .padding(horizontal = Space.l, vertical = Space.m),
            verticalAlignment = Alignment.CenterVertically
        ) {
            androidx.compose.material3.Icon(Icons.Rounded.TaskAlt, null, tint = TimelyColors.TextSecondary)
            Spacer(Modifier.width(Space.m))
            Column(Modifier.weight(1f)) {
                Text("Working on", style = TimelyType.Caption, color = TimelyColors.TextMuted)
                Text(state.linkedTask?.title ?: "Pick a task", style = TimelyType.BodyStrong, color = TimelyColors.TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            if (state.linkedTask != null) IconAction(Icons.Rounded.LinkOff, "Unlink task", { focus.link(null) }, tint = TimelyColors.TextMuted)
        }

        Spacer(Modifier.height(Space.l))
        TimerRing(state.progress, state.remainingSeconds, state.running, state.mode == FocusMode.FOCUS, state.sessionLabel)
        Spacer(Modifier.height(Space.l))

        if (!state.started) {
            val presets = if (state.mode == FocusMode.FOCUS) listOf(15, 25, 50, 90) else listOf(5, 10, 15, 20)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(Space.s)) {
                presets.forEach { m ->
                    TimelyChip(if (compactPresets) "$m" else "$m min", Modifier.weight(1f), selected = state.durationMinutes == m, onClick = { focus.setDuration(m) })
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
                .clickable(role = Role.Button) { soundSheet = true }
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
                    t.title,
                    supporting = if (t.isBacklog) "Backlog" else "${Dates.formatTime(t.startTimeMinutes)} · ${Dates.formatDuration(t.durationMinutes)}",
                    onClick = { focus.link(t); taskSheet = false }
                )
            }
        }
    }
}

/** "Focus, 1 minute 5 seconds left": singular units, no negative values. */
internal fun ringDescription(label: String, remainingSeconds: Int): String {
    val total = remainingSeconds.coerceAtLeast(0)
    val m = total / 60
    val sec = total % 60
    return "$label, $m ${if (m == 1) "minute" else "minutes"} $sec ${if (sec == 1) "second" else "seconds"} left"
}

@Composable
private fun Check() = androidx.compose.material3.Icon(Icons.Rounded.TaskAlt, "Selected", tint = TimelyColors.Accent)

@Composable
private fun TimerRing(progress: Float, remainingSeconds: Int, running: Boolean, focusMode: Boolean, label: String) {
    val animated by animateFloatAsState(progress, tween(900), label = "ring")
    val minutes = remainingSeconds / 60
    val seconds = remainingSeconds % 60
    Box(
        Modifier.size(288.dp).semantics { contentDescription = ringDescription(label, remainingSeconds) },
        contentAlignment = Alignment.Center
    ) {
        Canvas(Modifier.fillMaxSize()) {
            val stroke = 5.dp.toPx()
            val accent = if (focusMode) TimelyColors.Accent else Color(0xFFCBCBCB)
            drawCircle(Brush.radialGradient(listOf(Color.Transparent, accent.copy(alpha = .09f), Color.Transparent)))
            val radius = size.minDimension * .5f - 26.dp.toPx()
            for (i in 0 until 120) {
                val major = i % 10 == 0
                rotate(i * 3f) {
                    val start = center - Offset(0f, radius)
                    drawLine(accent.copy(alpha = if (major) .74f else .26f), start,
                        start + Offset(0f, (if (major) 10.dp else 4.dp).toPx()),
                        strokeWidth = (if (major) 2.dp else 1.dp).toPx(), cap = StrokeCap.Round)
                }
            }
            val inset = stroke / 2 + 12.dp.toPx()
            val arcSize = Size(size.width - inset * 2, size.height - inset * 2)
            val topLeft = Offset(inset, inset)
            drawArc(TimelyColors.RingTrack.copy(alpha = 0.5f), -90f, 360f, false, topLeft, arcSize, style = Stroke(stroke))
            val arc = Brush.sweepGradient(listOf(accent, Color(0xFFF1F1F1), Color(0xFF999999), Color(0xFFDDDDDD), accent))
            drawArc(accent.copy(alpha = if (running) .16f else .08f), -90f, 360f * animated, false, topLeft, arcSize, style = Stroke(stroke * 3, cap = StrokeCap.Round))
            drawArc(arc, -90f, 360f * animated, false, topLeft, arcSize, style = Stroke(stroke, cap = StrokeCap.Round))
            rotate(360f * animated) {
                val tip = Offset(center.x, inset)
                drawCircle(accent.copy(alpha = .24f), 11.dp.toPx(), tip)
                drawCircle(Color.White, 4.dp.toPx(), tip)
            }
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            val scale = LocalDensity.current.fontScale.coerceAtLeast(1f)
            Text("%02d:%02d".format(minutes, seconds), style = TimelyType.MonoXL.copy(
                fontSize = ((if (minutes >= 100) 46 else 54) / scale).sp, lineHeight = (62 / scale).sp
            ), color = TimelyColors.TextPrimary)
            Text(label, style = TimelyType.Label, color = TimelyColors.TextMuted)
        }
    }
}
