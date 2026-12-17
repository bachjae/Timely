package com.example.ui.screens.onboarding

import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.DirectionsCar
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.dropShadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.shadow.Shadow
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.domain.navigation.Lane
import com.example.domain.navigation.LaneDirection
import com.example.ui.components.GlassLevel
import com.example.ui.components.LocalBackdrop
import com.example.ui.components.backdropSource
import com.example.ui.components.glass
import com.example.ui.components.rememberBackdrop
import com.example.ui.map.LaneBar
import com.example.ui.theme.Radii
import com.example.ui.theme.Space
import com.example.ui.theme.TimelyColors
import com.example.ui.theme.TimelyType

private val previewLanes = listOf(
    Lane(listOf(LaneDirection.LEFT), false, null),
    Lane(listOf(LaneDirection.STRAIGHT), false, null),
    Lane(listOf(LaneDirection.STRAIGHT), false, null),
    Lane(listOf(LaneDirection.RIGHT), true, LaneDirection.RIGHT),
    Lane(listOf(LaneDirection.RIGHT), true, LaneDirection.RIGHT)
)

@Composable
internal fun WelcomePreview(narrow: Boolean, screenHeight: Dp) {
    val compact = screenHeight < 660.dp
    val margin = when {
        compact -> Space.l
        screenHeight < 760.dp -> Space.x3
        else -> Space.x6
    }
    val backdrop = rememberBackdrop()
    Box(Modifier.fillMaxWidth().clearAndSetSemantics {
        contentDescription = "Preview. Leave in 12 minutes for Design review. 20 minute drive. " +
            "Use the two right lanes. Reminder: Pay rent on the 1st every month."
    }) {
        // Only the illustrated streets are recorded. All three glass surfaces sample this sibling.
        RouteMap(Modifier.matchParentSize().backdropSource(backdrop))
        CompositionLocalProvider(LocalBackdrop provides backdrop) {
            Column(Modifier.fillMaxWidth().padding(horizontal = if (narrow) Space.l else Space.xxl, vertical = margin)) {
                PreviewMoment(0) { DeparturePreview(compact) }
                Spacer(Modifier.height(if (compact) 52.dp else 76.dp))
                PreviewMoment(1, Modifier.align(Alignment.End)) { LaneBar(if (narrow) previewLanes.drop(1) else previewLanes) }
                Spacer(Modifier.height(if (compact) Space.l else Space.x4))
                PreviewMoment(2, Modifier.align(Alignment.CenterHorizontally)) { ReminderPreview(narrow) }
            }
        }
    }
}

@Composable
private fun PreviewMoment(index: Int, modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    val entrance = remember { Animatable(0f) }
    LaunchedEffect(index) { entrance.animateTo(1f, tween(420, index * 120, LinearOutSlowInEasing)) }
    val float by rememberInfiniteTransition(label = "Preview").animateFloat(
        initialValue = -2f, targetValue = 2f,
        animationSpec = infiniteRepeatable(tween(2800 + index * 300), RepeatMode.Reverse),
        label = "Float"
    )
    Box(modifier.graphicsLayer {
        alpha = entrance.value
        scaleX = 0.94f + 0.06f * entrance.value
        scaleY = scaleX
        translationY = (18f * (1f - entrance.value) + if (index == 1) -float else float).dp.toPx()
    }) { content() }
}

@Composable
private fun DeparturePreview(compact: Boolean) {
    Column(
        Modifier.glass(RoundedCornerShape(Radii.Dock), GlassLevel.Two, blur = true)
            .padding(if (compact) Space.m else Space.l)
    ) {
        Row(
            Modifier.dropShadow(CircleShape, Shadow(16.dp, color = TimelyColors.AccentGlow))
                .background(TimelyColors.Accent, CircleShape).padding(horizontal = Space.m, vertical = Space.s),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Space.s)
        ) {
            Icon(Icons.Rounded.DirectionsCar, null, Modifier.size(18.dp), tint = TimelyColors.Inverse)
            Text("Leave in 12 min", style = TimelyType.Label, color = TimelyColors.Inverse)
        }
        Spacer(Modifier.height(Space.m))
        Text("Design review", style = TimelyType.TitleM, color = TimelyColors.TextPrimary)
        Text("20 min drive", style = TimelyType.Label, color = TimelyColors.TextSecondary)
    }
}

@Composable
private fun ReminderPreview(narrow: Boolean) {
    val reminder = "Pay rent on the 1st every month"
    val typed = remember { Animatable(0f) }
    LaunchedEffect(Unit) { typed.animateTo(1f, tween(540, 380, LinearEasing)) }
    Row(
        Modifier.glass(RoundedCornerShape(Radii.Card), GlassLevel.Two, blur = true)
            .padding(horizontal = Space.l, vertical = if (narrow) Space.l else Space.xl),
        horizontalArrangement = Arrangement.spacedBy(Space.m),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Spacer(Modifier.size(22.dp).border(2.dp, TimelyColors.Control, CircleShape))
        // Reserve the whole line so typing never resizes or shifts the card.
        Text(
            buildAnnotatedString {
                append(reminder)
                addStyle(SpanStyle(color = TimelyColors.Accent), reminder.indexOf("on"), length)
                addStyle(SpanStyle(color = Color.Transparent), (typed.value * length).toInt(), length)
            },
            style = if (narrow) TimelyType.Label else TimelyType.Body, color = TimelyColors.TextPrimary
        )
    }
}

/** An illustrative route, independent of network, location access and the live map renderer. */
@Composable
private fun RouteMap(modifier: Modifier) {
    Canvas(modifier) {
        val w = size.width
        val h = size.height
        val block = w / 5f
        val street = h / 10f
        drawRect(Brush.radialGradient(listOf(TimelyColors.Raised, TimelyColors.Canvas), radius = h * .65f))
        clipRect {
            rotate(-18f) {
                // Vary the footprints and setbacks within each city block.
                for (i in -4..3) {
                    for (j in -6..6) {
                        val left = center.x + (i + .5f) * block
                        val top = center.y + (j - .5f) * street
                        val inset = (5 + (i * i + j * j) % 5).dp.toPx()
                        drawRect(Color.White.copy(alpha = .035f), Offset(left + inset, top + inset),
                            Size(block * .46f - inset * 2, street * .64f - inset))
                        drawRect(Color.White.copy(alpha = .035f), Offset(left + block * .54f, top + inset),
                            Size(block * .46f - inset, street - inset * 2))
                    }
                }
                for (i in -5..5) {
                    val x = center.x + (i + .5f) * block
                    drawLine(TimelyColors.Divider, Offset(x, -h), Offset(x, 2 * h), (if (i % 3 == 0) 5 else 2).dp.toPx())
                    drawLine(TimelyColors.Pressed, Offset(x + block * .45f, -h), Offset(x + block * .45f, 2 * h), 1.dp.toPx())
                }
                for (i in -8..8) {
                    val y = center.y + (i - .5f) * street
                    drawLine(TimelyColors.Divider, Offset(-w, y), Offset(2 * w, y), (if (i % 4 == 0) 6 else 2).dp.toPx())
                }
                val start = Offset(w * .15f, h * .55f)
                val end = Offset(w * .84f, h * .35f)
                val path = Path().apply {
                    moveTo(start.x, start.y)
                    lineTo(start.x, h * .45f)
                    lineTo(w * .6f, h * .45f)
                    lineTo(w * .6f, h * .35f)
                    lineTo(end.x, end.y)
                }
                val bend = PathEffect.cornerPathEffect(12.dp.toPx())
                fun route(width: Float, color: Color) {
                    drawPath(path, color, style = Stroke(width.dp.toPx(), cap = StrokeCap.Round, pathEffect = bend))
                }
                route(40f, TimelyColors.Accent.copy(alpha = .03f))
                route(24f, TimelyColors.Accent.copy(alpha = .06f))
                route(14f, TimelyColors.Accent.copy(alpha = .15f))
                route(8f, TimelyColors.Canvas)
                route(5f, TimelyColors.Accent)
                drawCircle(TimelyColors.AccentGlow, 26.dp.toPx(), start)
                drawCircle(TimelyColors.Accent, 12.dp.toPx(), start)
                drawCircle(TimelyColors.TextPrimary, 8.dp.toPx(), start)
                drawCircle(TimelyColors.Canvas, 15.dp.toPx(), end)
                drawCircle(TimelyColors.TextPrimary, 12.dp.toPx(), end, style = Stroke(2.dp.toPx()))
                drawCircle(TimelyColors.TextPrimary, 5.dp.toPx(), end)
            }
        }
        drawRect(Brush.verticalGradient(
            0f to TimelyColors.Canvas, .26f to Color.Transparent, .68f to Color.Transparent, 1f to TimelyColors.Canvas
        ))
    }
}
