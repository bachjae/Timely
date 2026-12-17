package com.example.ui.screens

import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Map
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import com.example.LocalPermissions
import com.example.domain.time.Dates
import com.example.ui.components.GlassCard
import com.example.ui.components.PrimaryButton
import com.example.ui.components.SecondaryButton
import com.example.ui.components.Stepper
import com.example.ui.components.TextAction
import com.example.ui.theme.Space
import com.example.ui.theme.TimelyColors
import com.example.ui.theme.TimelyType
import com.example.ui.viewmodel.PlannerViewModel

/** Three steps: what Timely does, your day, permissions. */
@Composable
fun OnboardingScreen(planner: PlannerViewModel) {
    val permissions = LocalPermissions.current
    var step by remember { mutableIntStateOf(0) }
    var dayStart by remember { mutableIntStateOf(480) }
    var dayEnd by remember { mutableIntStateOf(1290) }
    var buffer by remember { mutableIntStateOf(10) }
    var askedNotifications by remember { mutableStateOf(false) }
    var askedLocation by remember { mutableStateOf(false) }

    Column(
        Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().padding(horizontal = Space.Gutter)
    ) {
        Row(Modifier.padding(top = Space.l), horizontalArrangement = Arrangement.spacedBy(Space.xs)) {
            repeat(3) { i ->
                Box(Modifier.weight(1f).height(3.dp).clip(CircleShape).background(if (i <= step) TimelyColors.TextPrimary else TimelyColors.Raised))
            }
        }
        AnimatedContent(step, Modifier.weight(1f), label = "onboarding") { s ->
            Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(top = Space.x5)) {
                when (s) {
                    0 -> {
                        Text("Timely", style = TimelyType.Display, color = TimelyColors.TextPrimary)
                        Spacer(Modifier.height(Space.s))
                        Text("Reminders, calendar and maps in one place — and it tells you when to leave.", style = TimelyType.Body, color = TimelyColors.TextSecondary)
                        Spacer(Modifier.height(Space.x3))
                        Feature(Icons.Rounded.Notifications, "Add reminders like you'd say them", "“Pay rent on the 1st every month”")
                        Feature(Icons.Rounded.Schedule, "Leave on time", "Live traffic-aware alerts 15 min before, and when it's time to go")
                        Feature(Icons.Rounded.Map, "Turn-by-turn with lane guidance", "Know which lane to be in before the turn")
                    }
                    1 -> {
                        Text("Your day", style = TimelyType.TitleL, color = TimelyColors.TextPrimary)
                        Spacer(Modifier.height(Space.s))
                        Text("Auto-plan fits work between these times.", style = TimelyType.Body, color = TimelyColors.TextSecondary)
                        Spacer(Modifier.height(Space.xl))
                        GlassCard(Modifier.fillMaxWidth()) {
                            Column {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text("Starts", style = TimelyType.Body, color = TimelyColors.TextSecondary, modifier = Modifier.weight(1f))
                                    Stepper(dayStart, { dayStart = it }, 0..(dayEnd - 60), 30, Dates::formatTime)
                                }
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text("Ends", style = TimelyType.Body, color = TimelyColors.TextSecondary, modifier = Modifier.weight(1f))
                                    Stepper(dayEnd, { dayEnd = it }, (dayStart + 60)..1439, 30, Dates::formatTime)
                                }
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Column(Modifier.weight(1f)) {
                                        Text("Arrive early by", style = TimelyType.Body, color = TimelyColors.TextSecondary)
                                        Text("Added to every leave time", style = TimelyType.Caption, color = TimelyColors.TextMuted)
                                    }
                                    Stepper(buffer, { buffer = it }, 0..60, 5) { "$it min" }
                                }
                            }
                        }
                    }
                    else -> {
                        Text("Stay on time", style = TimelyType.TitleL, color = TimelyColors.TextPrimary)
                        Spacer(Modifier.height(Space.s))
                        Text("Timely needs two things to warn you when to leave. You can change these later.", style = TimelyType.Body, color = TimelyColors.TextSecondary)
                        Spacer(Modifier.height(Space.xl))
                        GlassCard(Modifier.fillMaxWidth()) {
                            Column {
                                Text("Notifications", style = TimelyType.BodyStrong, color = TimelyColors.TextPrimary)
                                Text("For reminders and leave alerts.", style = TimelyType.Caption, color = TimelyColors.TextMuted)
                                TextAction(if (askedNotifications) "Asked" else "Allow", { permissions.notifications(); askedNotifications = true }, enabled = !askedNotifications)
                            }
                        }
                        Spacer(Modifier.height(Space.m))
                        GlassCard(Modifier.fillMaxWidth()) {
                            Column {
                                Text("Location", style = TimelyType.BodyStrong, color = TimelyColors.TextPrimary)
                                Text("Measures the drive from where you are. Never leaves your phone except to ask the route server.", style = TimelyType.Caption, color = TimelyColors.TextMuted)
                                TextAction(if (askedLocation) "Asked" else "Allow", { permissions.location(); askedLocation = true }, enabled = !askedLocation)
                            }
                        }
                    }
                }
            }
        }
        Row(Modifier.fillMaxWidth().padding(vertical = Space.l), horizontalArrangement = Arrangement.spacedBy(Space.s)) {
            if (step > 0) SecondaryButton("Back", { step-- }, Modifier.weight(1f))
            PrimaryButton(
                if (step < 2) "Continue" else "Start using Timely",
                { if (step < 2) step++ else planner.finishOnboarding(dayStart, dayEnd, buffer) },
                Modifier.weight(if (step > 0) 2f else 1f)
            )
        }
    }
}

@Composable
private fun Feature(icon: ImageVector, title: String, body: String) {
    Row(Modifier.padding(vertical = Space.m)) {
        Box(Modifier.size(40.dp).clip(CircleShape).background(TimelyColors.Raised), contentAlignment = Alignment.Center) {
            Icon(icon, null, tint = TimelyColors.TextPrimary, modifier = Modifier.size(20.dp))
        }
        Spacer(Modifier.width(Space.l))
        Column {
            Text(title, style = TimelyType.BodyStrong, color = TimelyColors.TextPrimary)
            Text(body, style = TimelyType.Label, color = TimelyColors.TextMuted)
        }
    }
}
