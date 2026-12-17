package com.example.ui.map

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.dropShadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.shadow.Shadow
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.example.domain.navigation.Lane
import com.example.domain.navigation.LaneDirection
import com.example.domain.navigation.LaneGuidance
import com.example.ui.components.GlassLevel
import com.example.ui.components.glass
import com.example.ui.theme.Space
import com.example.ui.theme.TimelyColors
import com.example.ui.theme.TimelyType
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import uniffi.ferrostar.ManeuverModifier
import uniffi.ferrostar.ManeuverType

/**
 * Turn arrows drawn as strokes so lane pills and the maneuver glyph share one visual language.
 * Coordinates are unit-square fractions; right-hand turns mirror the left ones.
 */
private fun arrowPoints(direction: LaneDirection): List<Offset> = when (direction) {
    LaneDirection.STRAIGHT, LaneDirection.UNKNOWN -> listOf(Offset(0.5f, 0.92f), Offset(0.5f, 0.12f))
    LaneDirection.SLIGHT_LEFT, LaneDirection.MERGE_LEFT -> listOf(Offset(0.55f, 0.92f), Offset(0.55f, 0.6f), Offset(0.28f, 0.16f))
    LaneDirection.LEFT -> listOf(Offset(0.62f, 0.92f), Offset(0.62f, 0.52f), Offset(0.56f, 0.38f), Offset(0.14f, 0.36f))
    LaneDirection.SHARP_LEFT -> listOf(Offset(0.65f, 0.92f), Offset(0.65f, 0.3f), Offset(0.2f, 0.7f))
    LaneDirection.UTURN -> listOf(Offset(0.68f, 0.92f), Offset(0.68f, 0.35f), Offset(0.6f, 0.18f), Offset(0.4f, 0.18f), Offset(0.32f, 0.35f), Offset(0.32f, 0.62f))
    LaneDirection.SLIGHT_RIGHT, LaneDirection.MERGE_RIGHT -> arrowPoints(LaneDirection.SLIGHT_LEFT).mirror()
    LaneDirection.RIGHT -> arrowPoints(LaneDirection.LEFT).mirror()
    LaneDirection.SHARP_RIGHT -> arrowPoints(LaneDirection.SHARP_LEFT).mirror()
}

private fun List<Offset>.mirror() = map { Offset(1f - it.x, it.y) }

fun DrawScope.drawArrow(direction: LaneDirection, color: Color, strokeWidth: Float) {
    val pts = arrowPoints(direction).map { Offset(it.x * size.width, it.y * size.height) }
    val path = Path().apply {
        moveTo(pts[0].x, pts[0].y)
        pts.drop(1).forEach { lineTo(it.x, it.y) }
    }
    val style = Stroke(strokeWidth, cap = StrokeCap.Round, join = StrokeJoin.Round)
    drawPath(path, color, style = style)
    val tip = pts.last()
    val from = pts[pts.size - 2]
    val angle = atan2(tip.y - from.y, tip.x - from.x)
    val len = size.minDimension * 0.26f
    val spread = Math.toRadians(38.0).toFloat()
    val head = Path().apply {
        moveTo(tip.x - len * cos(angle - spread), tip.y - len * sin(angle - spread))
        lineTo(tip.x, tip.y)
        lineTo(tip.x - len * cos(angle + spread), tip.y - len * sin(angle + spread))
    }
    drawPath(head, color, style = style)
}

/** Maps a Ferrostar maneuver to the arrow family. */
fun maneuverDirection(type: ManeuverType?, modifier: ManeuverModifier?): LaneDirection = when (modifier) {
    ManeuverModifier.U_TURN -> LaneDirection.UTURN
    ManeuverModifier.SHARP_LEFT -> LaneDirection.SHARP_LEFT
    ManeuverModifier.LEFT -> LaneDirection.LEFT
    ManeuverModifier.SLIGHT_LEFT -> if (type == ManeuverType.MERGE) LaneDirection.MERGE_LEFT else LaneDirection.SLIGHT_LEFT
    ManeuverModifier.SHARP_RIGHT -> LaneDirection.SHARP_RIGHT
    ManeuverModifier.RIGHT -> LaneDirection.RIGHT
    ManeuverModifier.SLIGHT_RIGHT -> if (type == ManeuverType.MERGE) LaneDirection.MERGE_RIGHT else LaneDirection.SLIGHT_RIGHT
    else -> LaneDirection.STRAIGHT
}

@Composable
fun ManeuverGlyph(direction: LaneDirection, modifier: Modifier = Modifier, size: Dp = 40.dp, color: Color = TimelyColors.TextPrimary) {
    Canvas(modifier.size(size)) { drawArrow(direction, color, this.size.minDimension * 0.11f) }
}

/**
 * The lane bar: one 40×52 pill per lane, recommended lanes in accent with a glow and underline.
 * Keep physical left-to-right order even on RTL devices. Fit every lane without scrolling.
 */
@Composable
fun LaneBar(lanes: List<Lane>, modifier: Modifier = Modifier) {
    if (lanes.isEmpty()) return
    val summary = LaneGuidance.summary(lanes)
    Column(
        modifier
            .glass(RoundedCornerShape(20.dp), GlassLevel.Two, blur = true)
            .padding(Space.m)
            .semantics { liveRegion = LiveRegionMode.Polite },
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(summary, style = TimelyType.BodyStrong, color = TimelyColors.Accent, textAlign = TextAlign.Center)
        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
            BoxWithConstraints(Modifier.padding(top = Space.s)) {
                val cell = (maxWidth / lanes.size).coerceAtMost(46.dp)
                Row {
                    lanes.forEach { LanePill(it, cell) }
                }
            }
        }
    }
}

@Composable
private fun LanePill(lane: Lane, cell: Dp) {
    val shape = RoundedCornerShape(12.dp)
    val on = lane.recommended
    Box(
        Modifier
            .size(cell, 52.dp).padding(horizontal = minOf(3.dp, cell / 12))
            .then(if (on) Modifier.dropShadow(shape, Shadow(radius = 8.dp, color = TimelyColors.AccentGlow)) else Modifier)
            .clip(shape)
            .background(if (on) TimelyColors.Accent.copy(alpha = 0.12f).compositeOverSolid() else TimelyColors.LaneInactive)
            .then(if (on) Modifier.border(2.dp, TimelyColors.Accent, shape) else Modifier),
        contentAlignment = Alignment.Center
    ) {
        Canvas(Modifier.size(26.dp).padding(bottom = 4.dp)) {
            val stroke = size.minDimension * 0.1f
            // Draw every direction the lane allows; the one to take is bright.
            lane.directions.filterNot { it == LaneDirection.UNKNOWN }.forEach { d ->
                val active = on && (lane.activeDirection == null || lane.activeDirection == d)
                drawArrow(d, if (active) TimelyColors.Accent else if (on) TimelyColors.Accent.copy(alpha = 0.35f) else TimelyColors.LaneArrowInactive, stroke)
            }
        }
        if (on) {
            Box(Modifier.align(Alignment.BottomCenter).padding(bottom = 5.dp).size(12.dp, 3.dp).clip(RoundedCornerShape(2.dp)).background(TimelyColors.Accent))
        }
    }
}

private fun Color.compositeOverSolid(): Color {
    val base = TimelyColors.Solid
    val a = alpha
    return Color(red * a + base.red * (1 - a), green * a + base.green * (1 - a), blue * a + base.blue * (1 - a), 1f)
}
