package com.example.ui.screens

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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.mascot.TimmyArt
import com.example.ui.mascot.TimmyPortrait
import com.example.ui.theme.DarkCharcoal
import com.example.ui.theme.LightNeutralCard
import com.example.ui.theme.LimeChartreuse
import com.example.ui.theme.OnAccentSolid
import com.example.ui.theme.OnLightNeutral
import com.example.ui.viewmodel.NavigationTab
import com.example.ui.viewmodel.PlannerUiState
import com.example.ui.viewmodel.PlannerViewModel
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.example.ui.components.TimeWheelDialog
import com.example.ui.components.formatClockTime
import com.example.ui.theme.Slate50
import java.util.Locale

@Composable
fun SettingsScreen(
    uiState: PlannerUiState,
    viewModel: PlannerViewModel,
    modifier: Modifier = Modifier
) {
    val settings = uiState.settings
    // Which edge of the working-hours window the time picker is open for, if any.
    var editingWindowEdge by remember { mutableStateOf<String?>(null) }

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding(),
        contentPadding = PaddingValues(bottom = 120.dp, start = 20.dp, end = 20.dp, top = 12.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        item {
            Column {
                Text(
                    text = "Settings",
                    style = MaterialTheme.typography.displayLarge.copy(fontSize = 26.sp, fontWeight = FontWeight.Bold),
                    color = DarkCharcoal
                )
                Text(
                    text = "Your day's shape, reminders & connected calendars",
                    style = MaterialTheme.typography.bodyMedium,
                    color = OnLightNeutral
                )
            }
        }

        // Timmy rank & wardrobe entry
        item {
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { viewModel.setActiveTab(NavigationTab.TIMMY) }
                    .testTag("settings_timmy_row"),
                colors = CardDefaults.cardColors(containerColor = LightNeutralCard),
                shape = RoundedCornerShape(20.dp)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    TimmyPortrait(drawableRes = TimmyArt.poseFront, size = 44.dp, breathing = false)
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "${uiState.mascotProfile.name} — Rank ${uiState.mascotProfile.level}",
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                            color = DarkCharcoal
                        )
                        Text(
                            text = "🌻 ${uiState.mascotProfile.seedsAvailable} seeds · ${(uiState.currentEnergy * 100).toInt()}% energy",
                            style = MaterialTheme.typography.bodySmall,
                            color = OnLightNeutral
                        )
                    }
                }
            }
        }

        // Working hours -- the window the auto-scheduler is allowed to place blocks in.
        item {
            SettingsCard(icon = Icons.Filled.Schedule, title = "Working hours") {
                Text(
                    "Auto-Schedule only places blocks inside this window. Any time works — set " +
                        "it to your actual hours, night shifts included.",
                    style = MaterialTheme.typography.bodySmall,
                    color = OnLightNeutral
                )
                Spacer(modifier = Modifier.height(18.dp))

                SettingsTimeRow(
                    label = "Day starts",
                    value = formatClockTime(settings.dayStartMinutes),
                    testTag = "settings_day_start",
                    onClick = { editingWindowEdge = "start" }
                )
                Spacer(modifier = Modifier.height(10.dp))
                SettingsTimeRow(
                    label = "Day ends",
                    value = formatClockTime(settings.dayEndMinutes),
                    testTag = "settings_day_end",
                    onClick = { editingWindowEdge = "end" }
                )
            }
        }

        // Focus sprint length
        item {
            SettingsCard(icon = Icons.Filled.Timer, title = "Focus sprint length") {
                Text(
                    "The default length of a focus session started from a task.",
                    style = MaterialTheme.typography.bodySmall,
                    color = OnLightNeutral
                )
                Spacer(modifier = Modifier.height(12.dp))
                ChoiceChipRow(
                    options = listOf(15, 25, 45, 50),
                    selected = settings.defaultFocusMinutes,
                    label = { "${it}m" },
                    testTagPrefix = "chip_focus_len",
                    onSelect = { viewModel.setDefaultFocusMinutes(it) }
                )
            }
        }

        // Notifications -- every switch here gates a real local notification.
        item {
            SettingsCard(icon = Icons.Filled.NotificationsActive, title = "Notifications") {
                SettingsSwitchRow(
                    title = "Allow notifications",
                    subtitle = "Turns off everything Timely posts. All on-device — nothing is sent anywhere.",
                    checked = settings.notificationsEnabled,
                    onCheckedChange = { viewModel.setNotificationsEnabled(it) },
                    testTag = "switch_notifications"
                )
                Spacer(modifier = Modifier.height(14.dp))
                SettingsSwitchRow(
                    title = "Block reminders",
                    subtitle = "A heads-up ${settings.reminderLeadMinutes} min before a block, and when it's time to leave for one.",
                    checked = settings.taskRemindersEnabled,
                    enabled = settings.notificationsEnabled,
                    onCheckedChange = { viewModel.setTaskRemindersEnabled(it) },
                    testTag = "switch_task_reminders"
                )
                if (settings.taskRemindersEnabled && settings.notificationsEnabled) {
                    Spacer(modifier = Modifier.height(10.dp))
                    ChoiceChipRow(
                        options = listOf(5, 10, 15, 30),
                        selected = settings.reminderLeadMinutes,
                        label = { "${it}m" },
                        testTagPrefix = "chip_reminder_lead",
                        onSelect = { viewModel.setReminderLeadMinutes(it) }
                    )
                }
                Spacer(modifier = Modifier.height(14.dp))
                SettingsSwitchRow(
                    title = "${uiState.mascotProfile.name}'s nudges",
                    subtitle = "Let Timmy speak up about an overdue block or a schedule collision.",
                    checked = settings.moodNudgesEnabled,
                    enabled = settings.notificationsEnabled,
                    onCheckedChange = { viewModel.setMoodNudgesEnabled(it) },
                    testTag = "switch_mood_nudges"
                )
            }
        }

        // Connected calendars -- real count, opens the hub.
        item {
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { viewModel.setSyncHubVisible(true) }
                    .testTag("settings_calendars_row"),
                colors = CardDefaults.cardColors(containerColor = LightNeutralCard),
                shape = RoundedCornerShape(20.dp)
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(Icons.Filled.CalendarMonth, contentDescription = null, tint = DarkCharcoal)
                        Text(
                            "Connected calendars",
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                            color = DarkCharcoal
                        )
                    }
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = calendarSummary(uiState.calendarSubscriptions.size),
                        style = MaterialTheme.typography.bodySmall,
                        color = OnLightNeutral
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                    SettingsSwitchRow(
                        title = "Background sync",
                        subtitle = "Re-check connected feeds every few hours.",
                        checked = settings.autoSyncCalendarsEnabled,
                        onCheckedChange = { viewModel.setAutoSyncCalendarsEnabled(it) },
                        testTag = "switch_auto_sync_settings"
                    )
                    Spacer(modifier = Modifier.height(14.dp))
                    SettingsSwitchRow(
                        title = "Privacy masking",
                        subtitle = "Show imported events as \"Busy\" instead of their real titles.",
                        checked = settings.privacyMaskingEnabled,
                        onCheckedChange = { viewModel.setPrivacyMaskingEnabled(it) },
                        testTag = "switch_privacy_masking_settings"
                    )
                }
            }
        }

        // Where the data lives. Stated plainly, because it's a real property of the app.
        item {
            SettingsCard(icon = Icons.Filled.Shield, title = "Your data") {
                Text(
                    "Every task, habit and reflection lives in a database on this device. Timely has no " +
                        "account, no server and no analytics. The only time it reaches the network is to " +
                        "fetch a calendar feed you connected, or to look up a location for travel times.",
                    style = MaterialTheme.typography.bodySmall,
                    color = OnLightNeutral
                )
                Spacer(modifier = Modifier.height(12.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { viewModel.triggerExportCsv() }
                        .testTag("settings_export_row")
                        .padding(vertical = 4.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text(
                            "Export as CSV",
                            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                            color = DarkCharcoal
                        )
                        Text(
                            "Take your planned-vs-actual history with you.",
                            style = MaterialTheme.typography.labelSmall,
                            color = OnLightNeutral
                        )
                    }
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(10.dp))
                            .background(LimeChartreuse)
                            .padding(horizontal = 12.dp, vertical = 6.dp)
                    ) {
                        Text("Export", color = OnAccentSolid, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }

    if (editingWindowEdge != null) {
        val isStart = editingWindowEdge == "start"
        TimeWheelDialog(
            title = if (isStart) "Day starts" else "Day ends",
            initialMinutes = if (isStart) settings.dayStartMinutes else settings.dayEndMinutes,
            onDismiss = { editingWindowEdge = null },
            onConfirm = { minutes ->
                if (isStart) {
                    viewModel.setWorkdayWindow(minutes, settings.dayEndMinutes)
                } else {
                    viewModel.setWorkdayWindow(settings.dayStartMinutes, minutes)
                }
                editingWindowEdge = null
            }
        )
    }
}

private fun calendarSummary(count: Int): String = when (count) {
    0 -> "None yet — pull in the calendars already on this phone, or add one by link."
    1 -> "1 calendar connected."
    else -> "$count calendars connected."
}

private fun formatMinutes(minutes: Int): String {
    val hours24 = (minutes / 60) % 24
    val mins = minutes % 60
    val amPm = if (hours24 >= 12) "PM" else "AM"
    val hours12 = if (hours24 % 12 == 0) 12 else hours24 % 12
    return if (mins == 0) "$hours12 $amPm" else String.format(Locale.getDefault(), "%d:%02d %s", hours12, mins, amPm)
}

/**
 * A tappable time row. Replaces the four fixed chips this screen used to offer for each edge of
 * the working day, which could not express 7:30, a 5 AM start, or a shift that ends after
 * midnight -- so anyone on those hours found the control simply would not take their answer.
 */
@Composable
private fun SettingsTimeRow(
    label: String,
    value: String,
    testTag: String,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(Slate50)
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 16.dp)
            .testTag(testTag),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = OnLightNeutral,
            modifier = Modifier.weight(1f)
        )
        Spacer(modifier = Modifier.width(16.dp))
        Text(
            text = value,
            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.ExtraBold),
            color = DarkCharcoal
        )
    }
}

@Composable
private fun SettingsCard(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    content: @Composable () -> Unit
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = LightNeutralCard),
        shape = RoundedCornerShape(20.dp)
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(icon, contentDescription = null, tint = DarkCharcoal)
                Text(
                    title,
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                    color = DarkCharcoal
                )
            }
            Spacer(modifier = Modifier.height(8.dp))
            content()
        }
    }
}

@Composable
private fun SettingsSwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    testTag: String,
    enabled: Boolean = true
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                title,
                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                color = if (enabled) DarkCharcoal else OnLightNeutral
            )
            Spacer(modifier = Modifier.height(5.dp))
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = OnLightNeutral
            )
        }
        // Keeps the wrapped subtitle off the switch, which it was running into.
        Spacer(modifier = Modifier.width(20.dp))
        Switch(
            checked = checked && enabled,
            enabled = enabled,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(checkedThumbColor = DarkCharcoal, checkedTrackColor = LimeChartreuse),
            modifier = Modifier.testTag(testTag)
        )
    }
}

@Composable
private fun <T> ChoiceChipRow(
    options: List<T>,
    selected: T,
    label: (T) -> String,
    testTagPrefix: String,
    onSelect: (T) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        options.forEach { option ->
            val isSelected = option == selected
            Box(
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(12.dp))
                    .background(if (isSelected) DarkCharcoal else Color.White)
                    .clickable { onSelect(option) }
                    .testTag("${testTagPrefix}_$option")
                    .padding(vertical = 10.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = label(option),
                    color = if (isSelected) Color.White else DarkCharcoal,
                    fontWeight = FontWeight.Bold,
                    fontSize = 12.sp
                )
            }
        }
    }
}
