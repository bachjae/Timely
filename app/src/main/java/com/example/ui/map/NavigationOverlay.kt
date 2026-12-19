package com.example.ui.map

import android.speech.tts.TextToSpeech
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.GpsOff
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.domain.navigation.LaneGuidance
import com.example.domain.time.Dates
import com.example.ui.components.GlassLevel
import com.example.ui.components.IconAction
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

/** Keep the maneuver and lane recommendation visible above the navigation controls. */
@Composable
fun NavigationOverlay(map: MapViewModel, g: GuidanceUi, onRecenter: () -> Unit) {
    var confirmEnd by remember { mutableStateOf(false) }
    val summary = LaneGuidance.summary(g.lanes)
    var audible by rememberSaveable { mutableStateOf(true) }
    SpeakLane(summary, g.stepKey, muted = !audible)
    androidx.activity.compose.BackHandler { if (g.arrived) map.endNavigation() else confirmEnd = true }
    Column(Modifier.fillMaxSize()) {
        Column(Modifier.weight(1f).statusBarsPadding().verticalScroll(rememberScrollState()).padding(Space.l)) {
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
                Modifier.fillMaxWidth().padding(horizontal = Space.l, vertical = Space.s).navigationBarsPadding(),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                LaneBar(g.lanes, Modifier.fillMaxWidth())
                if (g.lanes.isNotEmpty()) Spacer(Modifier.height(Space.s))
                Row(horizontalArrangement = Arrangement.spacedBy(Space.s)) {
                    IconAction(
                        if (audible) Icons.AutoMirrored.Rounded.VolumeUp else Icons.AutoMirrored.Rounded.VolumeOff,
                        if (audible) "Mute lane directions" else "Speak lane directions",
                        { audible = !audible }, Modifier.glass(CircleShape, GlassLevel.Two, blur = true)
                    )
                    SecondaryButton("Recenter", onRecenter, Modifier.weight(1f).glass(RoundedCornerShape(Radii.Button), GlassLevel.Two, blur = true))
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

/**
 * Speaks each maneuver's lane advice once. The voice lives for the whole trip, so lanes that
 * briefly drop out (GPS gap, reroute) neither lose the next prompt to engine start-up nor repeat
 * the last one; two identical maneuvers in a row are both spoken. Muting stops speech at once.
 */
@Composable
private fun SpeakLane(summary: String, stepKey: String, muted: Boolean) {
    val context = LocalContext.current
    var ready by remember { mutableStateOf(false) }
    val voice = remember {
        TextToSpeech(context.applicationContext) { status ->
            ready = status == TextToSpeech.SUCCESS
        }
    }
    var spoken by rememberSaveable { mutableStateOf("") }
    DisposableEffect(voice) {
        onDispose { voice.stop(); voice.shutdown() }
    }
    LaunchedEffect(ready) {
        if (ready) {
            // The lane advice is written in English.
            voice.setLanguage(java.util.Locale.ENGLISH)
            voice.setAudioAttributes(android.media.AudioAttributes.Builder()
                .setUsage(android.media.AudioAttributes.USAGE_ASSISTANCE_NAVIGATION_GUIDANCE)
                .setContentType(android.media.AudioAttributes.CONTENT_TYPE_SPEECH).build())
        }
    }
    LaunchedEffect(muted) { if (muted) voice.stop() }
    LaunchedEffect(ready, summary, stepKey, muted) {
        if (muted || summary.isEmpty()) return@LaunchedEffect
        val key = "$stepKey|$summary"
        // Waits for the engine if it isn't ready yet; the prompt is spoken once it is.
        // Marked spoken only once the engine accepts it, so a refused prompt is tried again on
        // the next update (new lanes, maneuver, or unmuting).
        if (ready && key != spoken && voice.speak(summary, TextToSpeech.QUEUE_FLUSH, null, "lane") == TextToSpeech.SUCCESS) {
            spoken = key
        }
    }
}

@Composable
private fun InstructionCard(g: GuidanceUi) {
    val direction = maneuverDirection(g.maneuverType, g.maneuverModifier)
    Column(Modifier.fillMaxWidth().glass(RoundedCornerShape(Radii.Navigation), GlassLevel.Two, blur = true).padding(Space.l)) {
        if (g.position == null) {
            Text("Waiting for location…", style = TimelyType.Body, color = TimelyColors.TextPrimary)
            Text(g.destinationName, style = TimelyType.Caption, color = TimelyColors.TextSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
            return@Column
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            ManeuverGlyph(direction, size = 40.dp, color = TimelyColors.Accent)
            Spacer(Modifier.width(Space.m))
            Text(formatDistance(g.distanceToManeuverMeters), Modifier.weight(1f), style = TimelyType.MonoL, color = TimelyColors.TextPrimary)
            g.speedKmh?.let { Text("$it km/h", style = TimelyType.Label, color = TimelyColors.TextSecondary) }
        }
        Text(g.instruction.ifBlank { "Continue" }, Modifier.semantics { liveRegion = LiveRegionMode.Polite },
            style = TimelyType.TitleM, color = TimelyColors.TextPrimary)
        if (g.street.isNotBlank() && !g.instruction.contains(g.street, ignoreCase = true)) {
            Text(g.street, style = TimelyType.Label, color = TimelyColors.TextSecondary)
        }
        Spacer(Modifier.height(Space.m))
        if (g.showEta) {
            val minutes = (g.remainingSeconds / 60).toInt().coerceAtLeast(if (g.remainingSeconds > 0) 1 else 0)
            val eta = LocalTime.now().plusSeconds(g.remainingSeconds.toLong())
            Text("$minutes min · ${formatDistance(g.remainingMeters)} · ${Dates.formatTime(eta)}", style = TimelyType.Label, color = TimelyColors.Accent)
        }
        Text(g.destinationName, style = TimelyType.Caption, color = TimelyColors.TextSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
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
