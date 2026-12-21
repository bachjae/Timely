package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.LocalPermissions
import com.example.domain.schedule.WorkHours
import com.example.ui.components.IconAction
import com.example.ui.components.PrimaryButton
import com.example.ui.components.glass
import com.example.ui.screens.onboarding.AiSetup
import com.example.ui.screens.onboarding.DaySetup
import com.example.ui.screens.onboarding.PermissionSetup
import com.example.ui.screens.onboarding.WelcomePreview
import com.example.ui.screens.onboarding.WorkSetup
import com.example.ui.screens.onboarding.clampWorkToDay
import com.example.ui.theme.Radii
import com.example.ui.theme.Space
import com.example.ui.theme.TimelyColors
import com.example.ui.theme.TimelyType
import com.example.ui.viewmodel.PlannerViewModel

private const val StepCount = 5

@Composable
fun OnboardingScreen(planner: PlannerViewModel) {
    var step by rememberSaveable { mutableIntStateOf(0) }
    var dayStart by rememberSaveable { mutableIntStateOf(420) }
    var dayEnd by rememberSaveable { mutableIntStateOf(1320) }
    var workStart by rememberSaveable { mutableIntStateOf(540) }
    var workEnd by rememberSaveable { mutableIntStateOf(1020) }
    var workDays by rememberSaveable { mutableStateOf("1,2,3,4,5") }
    var buffer by rememberSaveable { mutableIntStateOf(10) }
    var askedNotifications by rememberSaveable { mutableStateOf(false) }
    var askedLocation by rememberSaveable { mutableStateOf(false) }
    // Keep an unfinished secret out of saved instance state and preferences.
    var token by remember(planner) { mutableStateOf(planner.ai.token) }
    val permissions = LocalPermissions.current
    val focus = LocalFocusManager.current
    val back = {
        focus.clearFocus()
        step = (step - 1).coerceAtLeast(0)
    }
    val finish = {
        focus.clearFocus()
        val days = WorkHours.parseDays(workDays)
        // With no work days the stored hours are unused, so leave them as they are.
        val (from, to) = if (days.isEmpty()) workStart to workEnd else clampWorkToDay(dayStart, dayEnd, workStart, workEnd)
        planner.finishOnboarding(dayStart, dayEnd, buffer, WorkHours(from, to, days))
    }
    BackHandler(enabled = step > 0, onBack = back)

    BoxWithConstraints(
        Modifier.fillMaxSize().background(TimelyColors.Canvas).safeDrawingPadding().imePadding(),
        contentAlignment = Alignment.TopCenter
    ) {
        val width = minOf(maxWidth, 480.dp)
        val height = maxHeight
        val gutter = if (width < 360.dp) Space.m else Space.Gutter
        val compactHeight = height < 660.dp
        Column(Modifier.widthIn(max = 480.dp).fillMaxSize()) {
            StepProgress(step, Modifier.padding(horizontal = gutter, vertical = if (compactHeight) Space.s else Space.xl))
            AnimatedContent(
                targetState = step,
                modifier = Modifier.weight(1f).fillMaxWidth(),
                transitionSpec = {
                    val direction = if (targetState > initialState) 1 else -1
                    (slideInHorizontally(tween(320)) { direction * it / 5 } + fadeIn(tween(220, 60)))
                        .togetherWith(slideOutHorizontally(tween(240)) { -direction * it / 5 } + fadeOut(tween(140)))
                },
                label = "Onboarding step"
            ) { page ->
                Column(
                    Modifier.fillMaxSize().verticalScroll(rememberScrollState())
                        .padding(if (page == 0) PaddingValues(0.dp) else PaddingValues(gutter, Space.l)),
                    verticalArrangement = Arrangement.Center,
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    when (page) {
                        0 -> {
                            WelcomePreview(width < 396.dp, height)
                            OnboardingTitle(
                                "Welcome to Timely", "Plan your day. Know when to leave.",
                                Modifier.padding(horizontal = gutter, vertical = Space.s),
                                small = width < 360.dp
                            )
                        }
                        1 -> DaySetup(dayStart, dayEnd, buffer, { dayStart = it }, { dayEnd = it }, { buffer = it })
                        2 -> WorkSetup(
                            dayStart, dayEnd, workStart, workEnd, WorkHours.parseDays(workDays),
                            onHours = { from, to -> workStart = from; workEnd = to },
                            onDays = { workDays = WorkHours.formatDays(it) }
                        )
                        3 -> PermissionSetup(
                            askedNotifications, askedLocation, compactHeight,
                            onNotifications = { askedNotifications = true; permissions.notifications() },
                            onLocation = { askedLocation = true; permissions.location() }
                        )
                        4 -> AiSetup(planner, token, { token = it }, onSkip = finish)
                    }
                }
            }
            Row(
                Modifier.fillMaxWidth().padding(horizontal = gutter, vertical = if (compactHeight) Space.s else Space.l),
                horizontalArrangement = Arrangement.spacedBy(Space.m),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (step > 0) {
                    IconAction(
                        Icons.AutoMirrored.Rounded.ArrowBack, "Back", back,
                        Modifier.size(52.dp).glass(RoundedCornerShape(Radii.Button), shadow = false)
                    )
                }
                val last = step == StepCount - 1
                val label = if (last) "Start using Timely" else "Continue"
                // PrimaryButton is single-line. Let the longer final label wrap at large text sizes.
                if (last && width - gutter * 2 - 104.dp < 144.dp * LocalDensity.current.fontScale) {
                    Text(
                        label,
                        Modifier.weight(1f).clip(RoundedCornerShape(Radii.Button))
                            .background(TimelyColors.TextPrimary).clickable(role = Role.Button, onClick = finish)
                            .padding(Space.m),
                        style = TimelyType.BodyStrong, color = TimelyColors.Inverse, textAlign = TextAlign.Center
                    )
                } else {
                    PrimaryButton(label, { if (last) finish() else step++ }, Modifier.weight(1f))
                }
            }
        }
    }
}

@Composable
private fun StepProgress(step: Int, modifier: Modifier) {
    Row(
        modifier.semantics { contentDescription = "Step ${step + 1} of $StepCount" },
        horizontalArrangement = Arrangement.spacedBy(Space.s)
    ) {
        repeat(StepCount) { index ->
            val color by animateColorAsState(
                when {
                    index == step -> TimelyColors.Accent
                    index < step -> TimelyColors.TextPrimary
                    else -> TimelyColors.Raised
                },
                tween(180), label = "Step color"
            )
            Spacer(Modifier.weight(1f).height(4.dp).background(color, CircleShape))
        }
    }
}

@Composable
internal fun OnboardingTitle(title: String, subtitle: String, modifier: Modifier = Modifier, small: Boolean = false) {
    Column(modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            title, Modifier.semantics { heading() },
            style = if (small || LocalDensity.current.fontScale > 1.3f) TimelyType.TitleL else TimelyType.Display,
            color = TimelyColors.TextPrimary, textAlign = TextAlign.Center
        )
        Spacer(Modifier.height(Space.s))
        Text(subtitle, style = if (small) TimelyType.Label else TimelyType.Body, color = TimelyColors.TextSecondary, textAlign = TextAlign.Center)
    }
}
