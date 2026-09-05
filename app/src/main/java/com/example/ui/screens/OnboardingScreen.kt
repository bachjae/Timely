package com.example.ui.screens

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.DirectionsWalk
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.filled.EditNote
import androidx.compose.material.icons.filled.FitnessCenter
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.SelfImprovement
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.domain.onboarding.HabitChoice
import com.example.domain.onboarding.HabitPreset
import com.example.domain.onboarding.HabitPresets
import com.example.domain.onboarding.OnboardingDraft
import com.example.domain.onboarding.OnboardingStep
import com.example.ui.mascot.TimmyArt
import com.example.ui.theme.AccentIndigo
import com.example.ui.theme.AccentIndigoBg
import com.example.ui.theme.AccentIndigoBorder
import com.example.ui.theme.OnIndigoTint
import com.example.ui.theme.Slate100
import com.example.ui.theme.Slate200
import com.example.ui.theme.Slate300
import com.example.ui.theme.Slate400
import com.example.ui.theme.Slate450
import com.example.ui.theme.Slate500
import com.example.ui.theme.Slate600
import com.example.ui.theme.Slate900
import com.example.ui.viewmodel.PlannerUiState
import com.example.ui.viewmodel.PlannerViewModel
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.outlined.Circle
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.example.domain.engine.DeviceCalendarReader
import com.example.ui.components.TimeWheelDialog
import com.example.ui.components.formatClockTime
import java.util.Locale

/**
 * First-run setup. Only the working-hours step is compulsory -- everything else can be skipped,
 * and the welcome screen's skip abandons the whole flow, so nobody is trapped behind a wizard
 * before they have seen the app.
 *
 * [onRequestNotificationPermission] and [onRequestCalendarPermission] are fired only after the
 * user has said yes in the app's own words, so an OS dialog never arrives cold.
 */
@Composable
fun OnboardingScreen(
    uiState: PlannerUiState,
    viewModel: PlannerViewModel,
    onRequestNotificationPermission: () -> Unit,
    onRequestCalendarPermission: () -> Unit,
    modifier: Modifier = Modifier
) {
    val draft = uiState.onboarding

    // Look for the phone's calendars as soon as setup opens. If permission was granted on a
    // previous run this fills the picker before the user reaches that step.
    LaunchedEffect(Unit) { viewModel.scanDeviceCalendars() }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding()
            .testTag("onboarding_screen")
    ) {
        OnboardingHeader(
            step = draft.step,
            onBack = { viewModel.onboardingBack() }
        )

        AnimatedContent(
            targetState = draft.step,
            transitionSpec = { fadeIn(tween(180)) togetherWith fadeOut(tween(120)) },
            label = "onboarding_step",
            modifier = Modifier.weight(1f)
        ) { step ->
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(start = 24.dp, end = 24.dp, top = 8.dp, bottom = 24.dp)
            ) {
                item {
                    when (step) {
                        OnboardingStep.WELCOME -> WelcomeStep()
                        OnboardingStep.CALENDAR -> CalendarStep(
                            draft = draft,
                            uiState = uiState,
                            viewModel = viewModel,
                            onRequestCalendarPermission = onRequestCalendarPermission
                        )
                        OnboardingStep.HOURS -> HoursStep(draft, viewModel)
                        OnboardingStep.NOTIFICATIONS -> NotificationsStep(draft, viewModel)
                        OnboardingStep.FIRST_TASK -> FirstTaskStep(draft, viewModel)
                        OnboardingStep.HABITS -> HabitsStep(draft, viewModel)
                        OnboardingStep.SUMMARY -> SummaryStep(
                            draft = draft,
                            onNameChange = { viewModel.setCompanionName(it) }
                        )
                    }
                }
            }
        }

        OnboardingFooter(
            draft = draft,
            onPrimary = {
                if (draft.step == OnboardingStep.NOTIFICATIONS && draft.notificationsRequested) {
                    onRequestNotificationPermission()
                }
                viewModel.onboardingNext()
            },
            onSkip = { viewModel.onboardingSkip() }
        )
    }
}

@Composable
private fun OnboardingHeader(step: OnboardingStep, onBack: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        IconButton(
            onClick = onBack,
            enabled = step != OnboardingStep.WELCOME,
            modifier = Modifier
                .alpha(if (step == OnboardingStep.WELCOME) 0f else 1f)
                .testTag("onboarding_back")
        ) {
            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = Slate900)
        }

        Row(
            modifier = Modifier.weight(1f),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            // SUMMARY is a result screen, not a step, so it gets no segment.
            OnboardingStep.entries.take(OnboardingStep.workingStepCount).forEach { entry ->
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(4.dp)
                        .clip(RoundedCornerShape(100.dp))
                        .background(if (entry.ordinal <= step.ordinal) AccentIndigo else Slate200)
                )
            }
        }

        Text(
            text = if (step.isLast) "Done" else "${step.ordinal + 1} of ${OnboardingStep.workingStepCount}",
            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
            color = Slate450,
            modifier = Modifier.width(52.dp),
            textAlign = TextAlign.End
        )
    }
}

@Composable
private fun OnboardingFooter(
    draft: OnboardingDraft,
    onPrimary: () -> Unit,
    onSkip: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(start = 24.dp, end = 24.dp, top = 8.dp, bottom = 16.dp)
    ) {
        Button(
            onClick = onPrimary,
            enabled = !draft.isWorking,
            colors = ButtonDefaults.buttonColors(containerColor = Slate900, contentColor = Color.White),
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 56.dp)
                .testTag("onboarding_primary")
        ) {
            if (draft.isWorking) {
                CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp, color = Color.White)
            } else {
                Text(primaryLabel(draft), fontSize = 15.sp, fontWeight = FontWeight.ExtraBold)
            }
        }

        Box(modifier = Modifier.fillMaxWidth().height(44.dp), contentAlignment = Alignment.Center) {
            skipLabel(draft.step)?.let { label ->
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                    color = Slate450,
                    modifier = Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .clickable(enabled = !draft.isWorking, onClick = onSkip)
                        .padding(horizontal = 16.dp, vertical = 10.dp)
                        .testTag("onboarding_skip")
                )
            }
        }
    }
}

private fun primaryLabel(draft: OnboardingDraft): String = when (draft.step) {
    OnboardingStep.WELCOME -> "Set up Timely"
    OnboardingStep.CALENDAR -> if (draft.hasCalendarUrl) "Connect calendar" else "Continue"
    OnboardingStep.HOURS -> "Continue"
    OnboardingStep.NOTIFICATIONS -> if (draft.notificationsRequested) "Allow notifications" else "Continue"
    OnboardingStep.FIRST_TASK -> if (draft.hasFirstTask) "Add it" else "Continue"
    OnboardingStep.HABITS -> "Continue"
    OnboardingStep.SUMMARY -> "Open Timely"
}

private fun skipLabel(step: OnboardingStep): String? = when (step) {
    OnboardingStep.WELCOME -> "Skip — I'll explore first"
    OnboardingStep.CALENDAR -> "I'll add one later"
    OnboardingStep.NOTIFICATIONS -> "Not now"
    OnboardingStep.FIRST_TASK, OnboardingStep.HABITS -> "Skip this"
    OnboardingStep.HOURS, OnboardingStep.SUMMARY -> null
}

// --- Steps ---

@Composable
private fun WelcomeStep() {
    Column(
        modifier = Modifier.fillMaxWidth().padding(top = 56.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Image(
            painter = painterResource(id = TimmyArt.poseFlowHappy),
            contentDescription = "Timmy",
            modifier = Modifier.size(176.dp)
        )
        Text(
            text = "TIMELY",
            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.ExtraBold, letterSpacing = 3.sp),
            color = AccentIndigo,
            modifier = Modifier.padding(top = 20.dp)
        )
        Text(
            text = "Someone to keep an eye on your day.",
            style = MaterialTheme.typography.displayLarge.copy(fontSize = 28.sp, lineHeight = 34.sp),
            color = Slate900,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(top = 10.dp)
        )
        Text(
            text = "This is Timmy. He rides along with your schedule, speaks up before two " +
                "things collide, and earns a seed every time you finish a block.",
            style = MaterialTheme.typography.bodyLarge,
            color = Slate600,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(top = 12.dp)
        )
        Row(
            modifier = Modifier
                .padding(top = 20.dp)
                .clip(RoundedCornerShape(100.dp))
                .background(AccentIndigoBg)
                .padding(horizontal = 16.dp, vertical = 9.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Icon(Icons.Filled.Lock, contentDescription = null, tint = AccentIndigo, modifier = Modifier.size(14.dp))
            Text(
                text = "Everything stays on this device",
                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                color = OnIndigoTint
            )
        }
    }
}

@Composable
private fun CalendarStep(
    draft: OnboardingDraft,
    uiState: PlannerUiState,
    viewModel: PlannerViewModel,
    onRequestCalendarPermission: () -> Unit
) {
    val hasCalendars = uiState.deviceCalendars.isNotEmpty()

    StepColumn(
        title = "Bring your calendar in.",
        body = if (hasCalendars) {
            "These are already on your phone. Pick the ones Timely should plan around — it only " +
                "reads them, and never writes anything back."
        } else {
            "Timely can read the calendars your phone already syncs — Google, Samsung, Outlook, " +
                "whatever you're signed into. No new account, nothing to look up."
        }
    ) {
        if (hasCalendars) {
            Spacer(modifier = Modifier.height(20.dp))
            uiState.deviceCalendars.forEach { calendar ->
                DeviceCalendarRow(
                    calendar = calendar,
                    selected = calendar.id in draft.selectedDeviceCalendarIds,
                    onToggle = { viewModel.toggleOnboardingDeviceCalendar(calendar.id) }
                )
                Spacer(modifier = Modifier.height(10.dp))
            }
        } else {
            Spacer(modifier = Modifier.height(24.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(18.dp))
                    .background(Color.White)
                    .clickable { onRequestCalendarPermission() }
                    .padding(18.dp)
                    .testTag("onboarding_allow_calendars"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(42.dp)
                        .clip(CircleShape)
                        .background(AccentIndigoBg),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Filled.CalendarMonth,
                        contentDescription = null,
                        tint = AccentIndigo,
                        modifier = Modifier.size(21.dp)
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Use my phone's calendars",
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                        color = Slate900
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = if (uiState.deviceCalendarsScanned) {
                            "Tap to allow read access"
                        } else {
                            "Checking…"
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = Slate500
                    )
                }
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.ArrowForward,
                    contentDescription = null,
                    tint = Slate400,
                    modifier = Modifier.size(18.dp)
                )
            }
        }

        // The link path still exists for calendars the phone does not sync -- a shared team
        // calendar, a fixture list -- but it is no longer what a first-time user is confronted
        // with, because finding an .ics address usually means going to a desktop.
        Spacer(modifier = Modifier.height(18.dp))
        Text(
            text = if (draft.showLinkEntry) "Calendar link" else "Add a link instead",
            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
            color = AccentIndigo,
            modifier = Modifier
                .clip(RoundedCornerShape(8.dp))
                .clickable { viewModel.toggleOnboardingLinkEntry() }
                .padding(vertical = 8.dp)
                .testTag("onboarding_toggle_link_entry")
        )

        if (draft.showLinkEntry) {
            OutlinedTextField(
                value = draft.calendarUrl,
                onValueChange = { viewModel.setOnboardingCalendarUrl(it) },
                placeholder = { Text("https://…/basic.ics", fontSize = 13.sp) },
                singleLine = true,
                isError = draft.calendarError.isNotBlank(),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 10.dp)
                    .testTag("onboarding_calendar_url"),
                shape = RoundedCornerShape(14.dp),
                colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = AccentIndigo)
            )

            if (draft.calendarError.isNotBlank()) {
                Text(
                    text = draft.calendarError,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.error,
                    modifier = Modifier.padding(top = 10.dp)
                )
            }

            Text(
                text = "WHERE TO FIND IT",
                style = MaterialTheme.typography.labelSmall.copy(
                    fontWeight = FontWeight.ExtraBold,
                    letterSpacing = 1.5.sp
                ),
                color = Slate450,
                modifier = Modifier.padding(top = 22.dp, bottom = 6.dp)
            )
            listOf(
                "Google Calendar" to "Settings → Secret address in iCal format",
                "Outlook" to "Settings → Publish a calendar → ICS",
                "Apple Calendar" to "Share Calendar → Public Calendar"
            ).forEach { (name, path) ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 7.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .padding(top = 7.dp)
                            .size(6.dp)
                            .clip(CircleShape)
                            .background(AccentIndigoBorder)
                    )
                    Text(
                        text = "$name — $path",
                        style = MaterialTheme.typography.bodyMedium,
                        color = Slate600
                    )
                }
            }
        }
    }
}

@Composable
private fun DeviceCalendarRow(
    calendar: DeviceCalendarReader.DeviceCalendar,
    selected: Boolean,
    onToggle: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(if (selected) AccentIndigoBg else Color.White)
            .clickable(onClick = onToggle)
            .padding(horizontal = 16.dp, vertical = 15.dp)
            .testTag("onboarding_device_calendar_${calendar.id}"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Box(
            modifier = Modifier
                .size(12.dp)
                .clip(CircleShape)
                .background(calendar.colorArgb?.let { Color(it) } ?: AccentIndigo)
        )
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = calendar.displayName,
                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                color = Slate900
            )
            if (calendar.subtitle.isNotBlank()) {
                Spacer(modifier = Modifier.height(3.dp))
                Text(
                    text = calendar.subtitle,
                    style = MaterialTheme.typography.labelMedium,
                    color = Slate500
                )
            }
        }
        Icon(
            imageVector = if (selected) Icons.Filled.CheckCircle else Icons.Outlined.Circle,
            contentDescription = null,
            tint = if (selected) AccentIndigo else Slate300,
            modifier = Modifier.size(22.dp)
        )
    }
}

@Composable
private fun HoursStep(draft: OnboardingDraft, viewModel: PlannerViewModel) {
    var editing by remember { mutableStateOf<String?>(null) }

    StepColumn(
        title = "When is your day?",
        body = "Auto-Schedule only places blocks inside this window. Any time works — set it to " +
            "your actual hours, night shifts included."
    ) {
        Spacer(modifier = Modifier.height(24.dp))

        TimeWindowRow(
            label = "Day starts",
            value = formatClockTime(draft.dayStartMinutes),
            testTag = "onboarding_start_time",
            onClick = { editing = "start" }
        )
        Spacer(modifier = Modifier.height(12.dp))
        TimeWindowRow(
            label = "Day ends",
            value = formatClockTime(draft.dayEndMinutes),
            testTag = "onboarding_end_time",
            onClick = { editing = "end" }
        )

        // A window that ends before it starts is a night shift, not a mistake, so it is measured
        // by wrapping past midnight rather than rejected.
        val spanMinutes = if (draft.dayEndMinutes > draft.dayStartMinutes) {
            draft.dayEndMinutes - draft.dayStartMinutes
        } else {
            (1440 - draft.dayStartMinutes) + draft.dayEndMinutes
        }
        val spanHours = spanMinutes / 60
        val overnight = draft.dayEndMinutes <= draft.dayStartMinutes

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 26.dp)
                .clip(RoundedCornerShape(16.dp))
                .background(Color.White)
                .padding(16.dp),
            horizontalArrangement = Arrangement.spacedBy(13.dp)
        ) {
            Image(
                painter = painterResource(
                    id = TimmyArt.forMood(com.example.domain.gamification.HamsterMood.WORKING)
                ),
                contentDescription = null,
                modifier = Modifier.size(34.dp)
            )
            Text(
                text = when {
                    overnight ->
                        "\"An overnight $spanHours-hour window. Noted — I'll plan across midnight " +
                            "rather than stopping at it.\""
                    spanHours >= 14 ->
                        "\"That's a $spanHours-hour runway. Generous — I'll still keep your " +
                            "evenings out of the deep work pile.\""
                    else ->
                        "\"A $spanHours-hour runway. Tight and honest. I'll protect it.\""
                },
                style = MaterialTheme.typography.bodyMedium,
                color = Slate600
            )
        }
    }

    if (editing != null) {
        val isStart = editing == "start"
        TimeWheelDialog(
            title = if (isStart) "Day starts" else "Day ends",
            initialMinutes = if (isStart) draft.dayStartMinutes else draft.dayEndMinutes,
            onDismiss = { editing = null },
            onConfirm = { minutes ->
                if (isStart) {
                    viewModel.setOnboardingHours(minutes, draft.dayEndMinutes)
                } else {
                    viewModel.setOnboardingHours(draft.dayStartMinutes, minutes)
                }
                editing = null
            }
        )
    }
}

@Composable
private fun TimeWindowRow(
    label: String,
    value: String,
    testTag: String,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(Color.White)
            .clickable(onClick = onClick)
            .padding(horizontal = 18.dp, vertical = 18.dp)
            .testTag(testTag),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = Icons.Filled.Schedule,
            contentDescription = null,
            tint = Slate500,
            modifier = Modifier.size(20.dp)
        )
        Spacer(modifier = Modifier.width(16.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.bodyLarge,
            color = Slate600,
            modifier = Modifier.weight(1f)
        )
        Spacer(modifier = Modifier.width(16.dp))
        Text(
            text = value,
            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.ExtraBold),
            color = Slate900
        )
    }
}

@Composable
private fun NotificationsStep(draft: OnboardingDraft, viewModel: PlannerViewModel) {
    StepColumn(
        title = "Should Timmy speak up?",
        body = "Every alert is posted on this device by the app itself. There is no server and no push service."
    ) {
        Spacer(modifier = Modifier.height(20.dp))
        OnboardingSwitchCard(
            title = "Block reminders",
            body = "A heads-up before a block starts, and when it's time to leave for one.",
            checked = draft.remindersEnabled,
            testTag = "onboarding_switch_reminders",
            onCheckedChange = { viewModel.setOnboardingReminders(it) }
        )
        Spacer(modifier = Modifier.height(10.dp))
        OnboardingSwitchCard(
            title = "Timmy's nudges",
            body = "He speaks up about an overdue block or a schedule collision.",
            checked = draft.nudgesEnabled,
            testTag = "onboarding_switch_nudges",
            onCheckedChange = { viewModel.setOnboardingNudges(it) }
        )

        if (draft.remindersEnabled) {
            Text(
                text = "Warn me ${draft.reminderLeadMinutes} minutes before a block",
                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.ExtraBold),
                color = Slate900,
                modifier = Modifier.padding(top = 22.dp, bottom = 8.dp)
            )
            OnboardingChipRow(
                options = listOf(5, 10, 15, 30),
                selected = draft.reminderLeadMinutes,
                label = { "${it}m" },
                testTagPrefix = "onboarding_lead",
                onSelect = { viewModel.setOnboardingReminderLead(it) }
            )
        }
    }
}

@Composable
private fun FirstTaskStep(draft: OnboardingDraft, viewModel: PlannerViewModel) {
    StepColumn(
        title = "What's one thing for tomorrow?",
        body = "Just one. Timely finds it a slot that matches the energy it needs."
    ) {
        OutlinedTextField(
            value = draft.firstTaskTitle,
            onValueChange = { viewModel.setOnboardingTaskTitle(it) },
            placeholder = { Text("Draft the Q3 planning doc", fontSize = 14.sp) },
            singleLine = true,
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 20.dp)
                .testTag("onboarding_task_title"),
            shape = RoundedCornerShape(14.dp),
            colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = AccentIndigo)
        )

        SectionLabel("CATEGORY", topPadding = 22.dp)
        OnboardingChipRow(
            options = listOf("Deep Work", "Work", "Health", "Essential"),
            selected = draft.firstTaskCategory,
            label = { it },
            testTagPrefix = "onboarding_category",
            onSelect = { viewModel.setOnboardingTaskCategory(it) }
        )

        SectionLabel("HOW LONG", topPadding = 22.dp)
        OnboardingChipRow(
            options = listOf(30, 45, 60, 120),
            selected = draft.firstTaskDurationMinutes,
            label = { if (it >= 60) "${it / 60}h" else "${it}m" },
            testTagPrefix = "onboarding_duration",
            onSelect = { viewModel.setOnboardingTaskDuration(it) }
        )
    }
}

@Composable
private fun HabitsStep(draft: OnboardingDraft, viewModel: PlannerViewModel) {
    StepColumn(
        title = "Anything you do most days?",
        body = "Habits get slotted around your blocks automatically, and build a streak when you keep them."
    ) {
        Spacer(modifier = Modifier.height(20.dp))
        HabitPresets.all.forEach { preset ->
            val choice = draft.habitChoices[preset.id] ?: return@forEach
            HabitPresetCard(
                preset = preset,
                choice = choice,
                onToggle = { viewModel.toggleOnboardingHabit(preset.id) },
                onFrequency = { viewModel.setOnboardingHabitFrequency(preset.id, it) },
                onDuration = { viewModel.setOnboardingHabitDuration(preset.id, it) }
            )
            Spacer(modifier = Modifier.height(8.dp))
        }
    }
}

@Composable
private fun HabitPresetCard(
    preset: HabitPreset,
    choice: HabitChoice,
    onToggle: () -> Unit,
    onFrequency: (Int) -> Unit,
    onDuration: (Int) -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(Color.White)
            .testTag("onboarding_habit_${preset.id}")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(onClick = onToggle)
                .padding(horizontal = 15.dp, vertical = 13.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(34.dp)
                    .clip(CircleShape)
                    .background(if (choice.selected) AccentIndigoBg else Slate100),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = habitIcon(preset.id),
                    contentDescription = null,
                    tint = if (choice.selected) AccentIndigo else Slate400,
                    modifier = Modifier.size(17.dp)
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = preset.title,
                    style = MaterialTheme.typography.titleMedium.copy(fontSize = 14.sp, fontWeight = FontWeight.Bold),
                    color = Slate900
                )
                Text(
                    text = if (choice.selected) {
                        val freq = if (choice.frequencyPerWeek >= 7) "Every day" else "${choice.frequencyPerWeek}x a week"
                        "$freq · ${choice.durationMinutes}m"
                    } else {
                        "Tap to add"
                    },
                    style = MaterialTheme.typography.labelMedium,
                    color = if (choice.selected) Slate500 else Slate400
                )
            }
            Box(
                modifier = Modifier
                    .size(22.dp)
                    .clip(RoundedCornerShape(7.dp))
                    .background(if (choice.selected) AccentIndigo else Color.White)
                    .then(
                        if (choice.selected) Modifier
                        else Modifier.background(Slate100, RoundedCornerShape(7.dp))
                    ),
                contentAlignment = Alignment.Center
            ) {
                if (choice.selected) {
                    Icon(
                        Icons.Filled.Check,
                        contentDescription = "Selected",
                        tint = Color.White,
                        modifier = Modifier.size(14.dp)
                    )
                }
            }
        }

        // Frequency and length are editable here rather than fixed presets the user can't argue with.
        if (choice.selected) {
            Column(modifier = Modifier.padding(start = 15.dp, end = 15.dp, bottom = 14.dp)) {
                Box(modifier = Modifier.fillMaxWidth().height(1.dp).background(Slate100))
                SectionLabel("HOW OFTEN", topPadding = 12.dp)
                OnboardingChipRow(
                    options = listOf(2, 3, 5, 7),
                    selected = choice.frequencyPerWeek,
                    label = { if (it >= 7) "Daily" else "${it}x" },
                    testTagPrefix = "onboarding_freq_${preset.id}",
                    compact = true,
                    onSelect = onFrequency
                )
                SectionLabel("HOW LONG", topPadding = 12.dp)
                OnboardingChipRow(
                    options = listOf(10, 20, 30, 45),
                    selected = choice.durationMinutes,
                    label = { "${it}m" },
                    testTagPrefix = "onboarding_dur_${preset.id}",
                    compact = true,
                    onSelect = onDuration
                )
            }
        }
    }
}

@Composable
private fun SummaryStep(draft: OnboardingDraft, onNameChange: (String) -> Unit) {
    Column(
        modifier = Modifier.fillMaxWidth().padding(top = 20.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Image(
            painter = painterResource(id = TimmyArt.levelUp),
            contentDescription = null,
            modifier = Modifier.size(132.dp)
        )
        Text(
            text = "You're set.",
            style = MaterialTheme.typography.displayLarge.copy(fontSize = 28.sp),
            color = Slate900,
            modifier = Modifier.padding(top = 14.dp)
        )
        Text(
            text = if (draft.connectedCalendarCount > 0) {
                "Your calendar is syncing in. Timmy will lay tomorrow out and tell you if " +
                    "anything collides."
            } else {
                "Timmy will lay tomorrow out from what you add. You can connect a calendar any " +
                    "time from Settings."
            },
            style = MaterialTheme.typography.bodyMedium,
            color = Slate600,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(top = 12.dp)
        )

        // Naming him, last.
        //
        // A companion you named is a different thing from a mascot the app named for you, and
        // asking here rather than on the welcome screen means the name is given to someone the
        // user has already watched react to their own schedule.
        OutlinedTextField(
            value = draft.companionName,
            onValueChange = onNameChange,
            label = { Text("What will you call him?") },
            placeholder = { Text("Timmy") },
            singleLine = true,
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 20.dp)
                .testTag("input_companion_name")
        )
        Text(
            text = "You can change it any time in Settings.",
            style = MaterialTheme.typography.labelSmall,
            color = Slate600,
            modifier = Modifier.padding(top = 6.dp)
        )

        Row(
            modifier = Modifier
                .padding(top = 18.dp)
                .clip(RoundedCornerShape(100.dp))
                .background(AccentIndigoBg)
                .padding(horizontal = 18.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text("🌻", fontSize = 15.sp)
            Text(
                text = "+${PlannerViewModel.ONBOARDING_SEED_REWARD} seeds for setting me up",
                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                color = OnIndigoTint,
                modifier = Modifier.testTag("onboarding_seed_reward")
            )
        }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 22.dp)
                .clip(RoundedCornerShape(18.dp))
                .background(Color.White)
                .padding(horizontal = 16.dp)
        ) {
            val weeklyHours = HabitPresets.weeklyMinutes(draft.habitChoices) / 60
            SummaryRow(
                "Calendars",
                when (draft.connectedCalendarCount) {
                    0 -> "Not connected"
                    1 -> "1 connected"
                    else -> "${draft.connectedCalendarCount} connected"
                },
                draft.connectedCalendarCount > 0
            )
            SummaryRow(
                "Your day",
                "${formatClockTime(draft.dayStartMinutes)} – ${formatClockTime(draft.dayEndMinutes)}",
                true
            )
            SummaryRow(
                "Alerts",
                when {
                    draft.remindersEnabled -> "${draft.reminderLeadMinutes}m before a block"
                    draft.nudgesEnabled -> "Nudges only"
                    else -> "Off"
                },
                draft.notificationsRequested
            )
            SummaryRow(
                "First task",
                draft.firstTaskTitle.ifBlank { "None yet" },
                draft.hasFirstTask
            )
            SummaryRow(
                "Habits",
                if (draft.selectedHabitCount > 0) "${draft.selectedHabitCount} · ${weeklyHours}h a week" else "None yet",
                draft.selectedHabitCount > 0,
                isLast = true
            )
        }
    }
}

@Composable
private fun SummaryRow(label: String, value: String, isSet: Boolean, isLast: Boolean = false) {
    Column {
        Row(
            modifier = Modifier.fillMaxWidth().padding(vertical = 13.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge,
                color = Slate500,
                modifier = Modifier.weight(1f)
            )
            Text(
                text = value,
                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.ExtraBold),
                color = if (isSet) Slate900 else Slate400,
                textAlign = TextAlign.End
            )
        }
        if (!isLast) {
            Box(modifier = Modifier.fillMaxWidth().height(1.dp).background(Slate100))
        }
    }
}

// --- Shared pieces ---

@Composable
private fun StepColumn(title: String, body: String, content: @Composable () -> Unit) {
    Column(modifier = Modifier.fillMaxWidth().padding(top = 24.dp)) {
        Text(
            text = title,
            style = MaterialTheme.typography.displayMedium.copy(fontSize = 26.sp, lineHeight = 32.sp),
            color = Slate900
        )
        Text(
            text = body,
            style = MaterialTheme.typography.bodyLarge,
            color = Slate600,
            modifier = Modifier.padding(top = 10.dp)
        )
        content()
    }
}

@Composable
private fun SectionLabel(text: String, topPadding: androidx.compose.ui.unit.Dp) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.ExtraBold, letterSpacing = 1.4.sp),
        color = Slate450,
        modifier = Modifier.padding(top = topPadding, bottom = 8.dp)
    )
}

@Composable
private fun OnboardingSwitchCard(
    title: String,
    body: String,
    checked: Boolean,
    testTag: String,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(Color.White)
            .clickable { onCheckedChange(!checked) }
            .padding(16.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium.copy(fontSize = 14.sp, fontWeight = FontWeight.Bold),
                color = Slate900
            )
            Text(text = body, style = MaterialTheme.typography.labelMedium, color = Slate500)
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(checkedThumbColor = Slate900, checkedTrackColor = AccentIndigo),
            modifier = Modifier.testTag(testTag)
        )
    }
}

@Composable
private fun <T> OnboardingChipRow(
    options: List<T>,
    selected: T,
    label: (T) -> String,
    testTagPrefix: String,
    onSelect: (T) -> Unit,
    compact: Boolean = false
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(if (compact) 6.dp else 8.dp)
    ) {
        options.forEach { option ->
            val isSelected = option == selected
            Box(
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(if (compact) 9.dp else 12.dp))
                    .background(if (isSelected) Slate900 else Color.White)
                    .clickable { onSelect(option) }
                    .testTag("${testTagPrefix}_$option")
                    .padding(vertical = if (compact) 8.dp else 12.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = label(option),
                    color = if (isSelected) Color.White else Slate900,
                    fontWeight = FontWeight.Bold,
                    fontSize = if (compact) 11.sp else 12.sp,
                    maxLines = 1
                )
            }
        }
    }
}

private fun habitIcon(presetId: String): ImageVector = when (presetId) {
    "walk" -> Icons.AutoMirrored.Filled.DirectionsWalk
    "workout" -> Icons.Filled.FitnessCenter
    "read" -> Icons.AutoMirrored.Filled.MenuBook
    "journal" -> Icons.Filled.EditNote
    "language" -> Icons.Filled.Language
    else -> Icons.Filled.SelfImprovement
}

private fun formatMinutes(minutes: Int): String {
    val hours24 = (minutes / 60) % 24
    val mins = minutes % 60
    val amPm = if (hours24 >= 12) "PM" else "AM"
    val hours12 = if (hours24 % 12 == 0) 12 else hours24 % 12
    return if (mins == 0) "$hours12 $amPm" else String.format(Locale.getDefault(), "%d:%02d %s", hours12, mins, amPm)
}
