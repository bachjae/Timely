package com.example.ui.map

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.GpsOff
import androidx.compose.material.icons.rounded.MyLocation
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.domain.time.Dates
import com.example.ui.components.GlassLevel
import com.example.ui.components.PrimaryButton
import com.example.ui.components.SecondaryButton
import com.example.ui.components.TimelyDialog
import com.example.ui.components.glass
import com.example.ui.theme.Radii
import com.example.ui.theme.Space
import com.example.ui.theme.TimelyColors
import com.example.ui.theme.TimelyType
import com.example.ui.viewmodel.GuidanceUi
import com.example.ui.viewmodel.MapViewModel
import java.time.LocalTime

/** Active guidance: the dashed-rail instruction card, lane bar, and Recenter / End. */
@Composable
fun NavigationOverlay(map: MapViewModel, g: GuidanceUi, onRecenter: () -> Unit) {
    var confirmEnd by remember { mutableStateOf(false) }
    Box(Modifier.fillMaxSize()) {
        Column(Modifier.statusBarsPadding().padding(Space.l)) {
            if (g.arrived) ArrivedCard(g) { map.endNavigation() } else InstructionCard(g)
            AnimatedVisibility(g.rerouting || g.gpsLost) {
                Row(
                    Modifier.padding(top = Space.s).glass(CircleShape, GlassLevel.Two, blur = true).padding(horizontal = Space.l, vertical = Space.s)
                        .semantics { liveRegion = LiveRegionMode.Polite },
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(if (g.gpsLost) Icons.Rounded.GpsOff else Icons.Rounded.Sync, null, tint = TimelyColors.TextPrimary, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(Space.s))
                    Text(if (g.gpsLost) "GPS signal lost — holding last position" else "Rerouting…", style = TimelyType.Label, color = TimelyColors.TextPrimary)
                }
            }
        }

        if (!g.arrived) {
            Column(
                Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(Space.l).navigationBarsPadding(),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                LaneBar(g.lanes, Modifier.fillMaxWidth())
                if (g.lanes.isNotEmpty()) Spacer(Modifier.height(Space.s))
                Row(horizontalArrangement = Arrangement.spacedBy(Space.s)) {
                    SecondaryButton("Recenter", onRecenter, Modifier.weight(1f).glass(RoundedCornerShape(Radii.Button), GlassLevel.Two, blur = true), icon = Icons.Rounded.MyLocation)
                    PrimaryButton("End", { confirmEnd = true }, Modifier.weight(1f))
                }
            }
        }
    }
    if (confirmEnd) {
        TimelyDialog("End navigation?", { confirmEnd = false }, "End", { confirmEnd = false; map.endNavigation() }, dismiss = "Keep going") {
            Text("You're ${formatDistance(g.remainingMeters)} from ${g.destinationName}.", style = TimelyType.Body, color = TimelyColors.TextSecondary)
        }
    }
}

@Composable
private fun InstructionCard(g: GuidanceUi) {
    val direction = maneuverDirection(g.maneuverType, g.maneuverModifier)
    val minutes = (g.remainingSeconds / 60).toInt().coerceAtLeast(if (g.remainingSeconds > 0) 1 else 0)
    val eta = LocalTime.now().plusSeconds(g.remainingSeconds.toLong())
    Box(
        Modifier.fillMaxWidth().glass(RoundedCornerShape(Radii.Navigation), GlassLevel.Two, blur = true).padding(Space.xl)
    ) {
        Row(Modifier.height(IntrinsicSize.Min)) {
            // Dashed rail with nodes, after the reference card.
            Canvas(Modifier.width(20.dp).fillMaxHeight()) {
                val x = size.width / 2
                drawLine(
                    TimelyColors.Control.copy(alpha = 0.6f), Offset(x, 14.dp.toPx()), Offset(x, size.height - 10.dp.toPx()),
                    strokeWidth = 1.5.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(6f, 8f))
                )
                drawCircle(TimelyColors.Accent.copy(alpha = 0.25f), 10.dp.toPx(), Offset(x, 16.dp.toPx()))
                drawCircle(TimelyColors.Accent, 5.dp.toPx(), Offset(x, 16.dp.toPx()))
                drawCircle(TimelyColors.TextMuted, 3.dp.toPx(), Offset(x, size.height * 0.62f))
                drawCircle(TimelyColors.TextPrimary, 6.dp.toPx(), Offset(x, size.height - 10.dp.toPx()), style = androidx.compose.ui.graphics.drawscope.Stroke(2.dp.toPx()))
            }
            Spacer(Modifier.width(Space.m))
            Column(Modifier.weight(1f).semantics { liveRegion = LiveRegionMode.Polite }) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    ManeuverGlyph(direction, size = 36.dp)
                    Spacer(Modifier.width(Space.s))
                    Text(formatDistance(g.distanceToManeuverMeters), style = TimelyType.MonoL, color = TimelyColors.TextPrimary)
                }
                Text(
                    g.instruction.ifBlank { "Continue" }, style = TimelyType.TitleM, color = TimelyColors.TextPrimary,
                    maxLines = 2, overflow = TextOverflow.Ellipsis
                )
                if (g.street.isNotBlank() && g.street != g.instruction) {
                    Text(g.street, style = TimelyType.Label, color = TimelyColors.TextSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                Spacer(Modifier.height(Space.l))
                Row(verticalAlignment = Alignment.Bottom) {
                    Text(g.speedKmh?.toString() ?: "—", style = TimelyType.MonoM, color = TimelyColors.TextPrimary)
                    Text(" km/h", style = TimelyType.Caption, color = TimelyColors.TextMuted, modifier = Modifier.padding(bottom = 3.dp))
                }
                Spacer(Modifier.height(Space.l))
                Text("Destination", style = TimelyType.Caption, color = TimelyColors.TextMuted)
                Text(g.destinationName, style = TimelyType.BodyStrong, color = TimelyColors.TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Column(Modifier.align(Alignment.Bottom), horizontalAlignment = Alignment.End) {
                Row(verticalAlignment = Alignment.Bottom) {
                    Text(minutes.toString(), style = TimelyType.MonoL, color = TimelyColors.Accent)
                    Text(" min", style = TimelyType.Caption, color = TimelyColors.TextMuted, modifier = Modifier.padding(bottom = 5.dp))
                }
                Text("${formatDistance(g.remainingMeters)} · ${Dates.formatTime(eta)}", style = TimelyType.Caption, color = TimelyColors.TextMuted)
            }
        }
    }
}

@Composable
private fun ArrivedCard(g: GuidanceUi, onDone: () -> Unit) {
    Column(
        Modifier.fillMaxWidth().glass(RoundedCornerShape(Radii.Navigation), GlassLevel.Two, blur = true).padding(Space.xl)
            .semantics { liveRegion = LiveRegionMode.Assertive }
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Rounded.CheckCircle, null, tint = TimelyColors.Accent, modifier = Modifier.size(28.dp))
            Spacer(Modifier.width(Space.m))
            Text("You've arrived", style = TimelyType.TitleL, color = TimelyColors.TextPrimary)
        }
        Text(g.destinationName, style = TimelyType.Body, color = TimelyColors.TextSecondary, modifier = Modifier.padding(top = Space.xs))
        Spacer(Modifier.height(Space.l))
        PrimaryButton("Done", onDone, Modifier.fillMaxWidth())
    }
}
