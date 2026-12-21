package com.example.ui.screens.onboarding

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.DirectionsCar
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.domain.time.Dates
import com.example.ui.components.GlassCard
import com.example.ui.components.Stepper
import com.example.ui.screens.OnboardingTitle
import com.example.ui.theme.Radii
import com.example.ui.theme.Space
import com.example.ui.theme.TimelyColors
import com.example.ui.theme.TimelyType

@Composable
internal fun DaySetup(
    start: Int, end: Int, buffer: Int,
    onStart: (Int) -> Unit, onEnd: (Int) -> Unit, onBuffer: (Int) -> Unit
) {
    OnboardingTitle("Your day", "From when you get up to when you go to bed. Timely plans inside these hours.")
    Spacer(Modifier.height(Space.x3))
    GlassCard(Modifier.fillMaxWidth()) {
        Column {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.Schedule, null, tint = TimelyColors.TextSecondary, modifier = Modifier.size(20.dp))
                Spacer(Modifier.width(Space.s))
                Text("Awake", Modifier.weight(1f), style = TimelyType.BodyStrong, color = TimelyColors.TextPrimary)
                Text(Dates.formatDuration(clockSpan(start, end)), style = TimelyType.MonoS, color = TimelyColors.Accent)
            }
            DayBar(start, end)
            TimeControl("Day starts") {
                ClockStepper(start, end, onChange = onStart)
            }
            Spacer(Modifier.fillMaxWidth().height(1.dp).background(TimelyColors.Divider))
            TimeControl("Day ends") {
                ClockStepper(end, start, onChange = onEnd)
            }
            if (end < start) {
                Text("Your day ends after midnight.", style = TimelyType.Caption, color = TimelyColors.TextMuted)
            }
        }
    }
    Spacer(Modifier.height(Space.l))
    GlassCard(Modifier.fillMaxWidth()) {
        Column {
            TimeControl("Arrive early by", minRowWidth = 280.dp) {
                Stepper(buffer, onBuffer, 0..60, 5) { "$it min" }
            }
            Spacer(Modifier.height(Space.s))
            Row(
                Modifier.fillMaxWidth().background(TimelyColors.Well, RoundedCornerShape(Radii.Field)).padding(Space.m),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(Space.m)
            ) {
                Icon(Icons.Rounded.DirectionsCar, null, tint = TimelyColors.TextMuted, modifier = Modifier.size(20.dp))
                Column {
                    Text("Design review at ${Dates.formatTime(600)}", style = TimelyType.Label, color = TimelyColors.TextPrimary)
                    Text("20 min drive · Leave at ${Dates.formatTime(600 - 20 - buffer)}",
                        style = TimelyType.Label, color = TimelyColors.TextSecondary)
                }
            }
        }
    }
}

@Composable
internal fun TimeControl(title: String, minRowWidth: Dp = 224.dp, stepper: @Composable () -> Unit) {
    BoxWithConstraints(Modifier.fillMaxWidth().padding(vertical = Space.xs)) {
        val label = @Composable {
            Text(title, style = TimelyType.BodyStrong, color = TimelyColors.TextPrimary)
        }
        if (maxWidth < minRowWidth * LocalDensity.current.fontScale) {
            Column { label(); stepper() }
        } else {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.weight(1f)) { label() }
                stepper()
            }
        }
    }
}

@Composable
private fun DayBar(start: Int, end: Int) {
    val from by animateFloatAsState(start / 1440f, tween(200), label = "Day start")
    val to by animateFloatAsState(end / 1440f, tween(200), label = "Day end")
    Column(Modifier.padding(vertical = Space.xxl).clearAndSetSemantics {}) {
        Canvas(Modifier.fillMaxWidth().height(64.dp).padding(horizontal = Space.s)) {
            val left = size.width * from
            val right = size.width * to
            // A day that runs past midnight is drawn as its two ends.
            val pieces = if (end > start) listOf(left to right) else listOf(left to size.width, 0f to right)
            for ((a, b) in pieces) {
                drawRect(
                    Brush.verticalGradient(listOf(TimelyColors.AccentGlow, TimelyColors.Accent.copy(alpha = .04f))),
                    topLeft = Offset(a, 0f), size = size.copy(width = (b - a).coerceAtLeast(0f))
                )
            }
            for (tick in 0..96) {
                val x = size.width * tick / 96
                val half = size.height * when {
                    tick % 12 == 0 -> .33f
                    tick % 4 == 0 -> .24f
                    else -> .13f
                }
                drawLine(
                    if (pieces.any { x >= it.first && x <= it.second }) TimelyColors.Accent else TimelyColors.RingTrack,
                    Offset(x, center.y - half), Offset(x, center.y + half),
                    strokeWidth = 1.5.dp.toPx(), cap = StrokeCap.Round
                )
            }
            for (x in listOf(left, right)) {
                drawLine(TimelyColors.Accent, Offset(x, 0f), Offset(x, size.height), 2.dp.toPx())
                drawCircle(TimelyColors.Accent, 4.dp.toPx(), Offset(x, 0f))
            }
        }
        Row(Modifier.fillMaxWidth().padding(top = Space.s), horizontalArrangement = Arrangement.SpaceBetween) {
            for (hour in listOf("00", "06", "12", "18", "24")) {
                Text(hour, style = TimelyType.MonoS, color = TimelyColors.TextMuted)
            }
        }
    }
}
