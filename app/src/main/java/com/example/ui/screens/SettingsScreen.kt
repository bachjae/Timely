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
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.Place
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.example.ui.components.TimeWheelDialog
import com.example.ui.components.formatClockTime
import com.example.domain.schedule.DayHours
import androidx.compose.ui.platform.LocalContext
import com.example.domain.notifications.WhereYouAre
import com.example.domain.schedule.WeeklyHours
import com.example.ui.theme.Slate50
import java.util.Locale

@Composable
fun SettingsScreen(
    uiState: PlannerUiState,
    viewModel: PlannerViewModel,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    // Re-read on every recomposition rather than cached: the grant can change in system settings
    // while this screen is open, and a stale "granted" here would explain nothing to the user.
    var locationGrantTick by remember { mutableStateOf(0) }
    val locationGranted = remember(locationGrantTick, uiState.settings.locationAwareRemindersEnabled) {
        WhereYouAre.hasPermission(context)
    }
    val locationPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { locationGrantTick++ }
    val requestLocation = {
        locationPermissionLauncher.launch(
            buildList {
                // Both, because from Android 12 the user may grant only the approximate one and
                // asking for fine alone gives them no way to say yes to less.
                add(Manifest.permission.ACCESS_COARSE_LOCATION)
                add(Manifest.permission.ACCESS_FINE_LOCATION)
                // Background access is its own grant from Android 10, and a reminder worker is
                // very much a background read.
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    add(Manifest.permission.ACCESS_BACKGROUND_LOCATION)
                }
            }.toTypedArray()
        )
    }
    val settings = uiState.settings
    val weekHours = remember(settings) { WeeklyHours.parse(settings) }
    val settingsName = uiState.mascotProfile.name
    // Which weekday and which edge of its window the time picker is open for, if any.
    var editingDay by remember { mutableStateOf<Pair<String, Boolean>?>(null) }
    var newPlaceLabel by remember { mutableStateOf("") }
    var newPlaceAddress by remember { mutableStateOf("") }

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

        // Working hours, per weekday.
        //
        // One window for all seven days does not describe anyone's week. Auto-Schedule was
        // filling Saturdays with work, and someone whose Tuesday starts at 06:00 had no way to
        // say so. A day marked off still takes personal blocks -- see WeeklyHours.
        item {
            SettingsCard(icon = Icons.Filled.Schedule, title = "Working hours") {
                Text(
                    text = WeeklyHours.summarise(weekHours) { formatClockTime(it) },
                    style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = DarkCharcoal
                )
                Text(
                    "Auto-Schedule places work inside these hours. On a day off it still fits in " +
                        "health, exercise and home blocks — it just stops filling the day with work.",
                    style = MaterialTheme.typography.bodySmall,
                    color = OnLightNeutral,
                    modifier = Modifier.padding(top = 6.dp)
                )

                Spacer(modifier = Modifier.height(16.dp))

                WeeklyHours.DAY_KEYS.forEach { dayKey ->
                    val day = weekHours[dayKey] ?: return@forEach
                    DayHoursRow(
                        label = WeeklyHours.DAY_LABELS[dayKey].orEmpty(),
                        hours = day,
                        onToggleOff = { viewModel.setDayOff(dayKey, !day.isDayOff) },
                        onEditStart = { editingDay = dayKey to true },
                        onEditEnd = { editingDay = dayKey to false },
                        testTag = "settings_day_$dayKey"
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                }
            }
        }

        // Saved places -- named once, geocoded once, reusable everywhere a location is asked for.
        item {
            SettingsCard(icon = Icons.Filled.Place, title = "Your places") {
                Text(
                    "Name the places you go often. Timely measures travel between them by road, " +
                        "so a block just needs \"Gym\" rather than a full address.",
                    style = MaterialTheme.typography.bodySmall,
                    color = OnLightNeutral
                )
                Spacer(modifier = Modifier.height(14.dp))

                if (uiState.savedPlaces.isEmpty()) {
                    Text(
                        "Nothing saved yet.",
                        style = MaterialTheme.typography.bodySmall,
                        color = OnLightNeutral
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                } else {
                    uiState.savedPlaces.forEach { place ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 8.dp)
                                .testTag("saved_place_${place.id}"),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = place.label,
                                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                    color = DarkCharcoal,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = place.address.ifBlank { "No address — travel times need entering by hand" },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = OnLightNeutral,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            IconButton(
                                onClick = { viewModel.deleteSavedPlace(place.id) },
                                modifier = Modifier
                                    .size(44.dp)
                                    .testTag("btn_delete_place_${place.id}")
                            ) {
                                Icon(
                                    Icons.Filled.Close,
                                    contentDescription = "Remove ${place.label}",
                                    tint = OnLightNeutral,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                        HorizontalDivider(color = Slate50)
                    }
                    Spacer(modifier = Modifier.height(12.dp))
                }

                OutlinedTextField(
                    value = newPlaceLabel,
                    onValueChange = { newPlaceLabel = it },
                    label = { Text("Name") },
                    placeholder = { Text("Home, Work, Gym…") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("input_place_label")
                )
                Spacer(modifier = Modifier.height(8.dp))
                OutlinedTextField(
                    value = newPlaceAddress,
                    onValueChange = { newPlaceAddress = it },
                    label = { Text("Address") },
                    placeholder = { Text("Street, town or postcode") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("input_place_address")
                )
                Spacer(modifier = Modifier.height(12.dp))
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .clickable(enabled = newPlaceLabel.isNotBlank()) {
                            viewModel.saveSavedPlace(newPlaceLabel, newPlaceAddress)
                            newPlaceLabel = ""
                            newPlaceAddress = ""
                        }
                        .testTag("btn_save_place"),
                    color = if (newPlaceLabel.isNotBlank()) DarkCharcoal else Slate50
                ) {
                    Text(
                        text = "Save place",
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 13.dp),
                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                        color = if (newPlaceLabel.isNotBlank()) Color.White else OnLightNeutral,
                        textAlign = TextAlign.Center
                    )
                }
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
                if (settings.taskRemindersEnabled && settings.notificationsEnabled) {
                    Spacer(modifier = Modifier.height(14.dp))
                    SettingsSwitchRow(
                        title = "Check where I am",
                        subtitle = if (locationGranted) {
                            "Stay quiet when you're already there, and warn you when you're further out than the journey assumed."
                        } else {
                            "Needs location access. Without it, departure alerts just follow the clock."
                        },
                        checked = settings.locationAwareRemindersEnabled,
                        onCheckedChange = { wanted ->
                            // The setting records intent; the permission is asked for only when
                            // turning it on, and refusing it leaves the feature inert rather than
                            // broken -- the reminder still fires on the clock.
                            viewModel.setLocationAwareRemindersEnabled(wanted)
                            if (wanted && !locationGranted) requestLocation()
                        },
                        testTag = "switch_location_reminders"
                    )
                    if (settings.locationAwareRemindersEnabled && !locationGranted) {
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = "Location is off for Timely, so this is doing nothing. Nothing is stored either way — a reading decides one alert and is discarded.",
                            style = MaterialTheme.typography.bodySmall,
                            color = OnLightNeutral,
                            modifier = Modifier.testTag("text_location_inert")
                        )
                    }
                }
                Spacer(modifier = Modifier.height(14.dp))
                SettingsSwitchRow(
                    title = "${uiState.mascotProfile.name}'s nudges",
                    subtitle = "Let ${settingsName} speak up about an overdue block or a schedule collision.",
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
                Spacer(modifier = Modifier.height(16.dp))

                // Label above, full-width button below.
                //
                // These shared a `SpaceBetween` row: an unconstrained two-line label on the left
                // and a pill on the right, with nothing reserving room for either. The label ran
                // into the pill and the pill's own word wrapped mid-button. Stacked, neither can
                // squeeze the other.
                Text(
                    "Export as CSV",
                    style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = DarkCharcoal
                )
                Text(
                    "Take your planned-versus-actual history with you.",
                    style = MaterialTheme.typography.labelSmall,
                    color = OnLightNeutral,
                    modifier = Modifier.padding(top = 2.dp)
                )
                Spacer(modifier = Modifier.height(12.dp))
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .clickable { viewModel.triggerExportCsv() }
                        .testTag("settings_export_row"),
                    color = LimeChartreuse
                ) {
                    Text(
                        text = "Export",
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 13.dp),
                        color = OnAccentSolid,
                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                        textAlign = TextAlign.Center,
                        maxLines = 1,
                        softWrap = false
                    )
                }
            }
        }
    }

    editingDay?.let { (dayKey, isStart) ->
        val day = weekHours[dayKey]
        val dayLabel = WeeklyHours.DAY_LABELS[dayKey].orEmpty()
        TimeWheelDialog(
            title = if (isStart) "$dayLabel starts" else "$dayLabel ends",
            initialMinutes = if (isStart) (day?.start ?: settings.dayStartMinutes) else (day?.end ?: settings.dayEndMinutes),
            onDismiss = { editingDay = null },
            onConfirm = { minutes ->
                val start = if (isStart) minutes else (day?.start ?: settings.dayStartMinutes)
                val end = if (isStart) (day?.end ?: settings.dayEndMinutes) else minutes
                viewModel.setDayHours(dayKey, start, end)
                editingDay = null
            }
        )
    }
}

/**
 * One weekday's window, with a switch that turns it into a day off.
 *
 * The times stay visible and editable when a day is off, because a day off is not a day with no
 * hours -- personal blocks still land inside them.
 */
@Composable
private fun DayHoursRow(
    label: String,
    hours: DayHours,
    onToggleOff: () -> Unit,
    onEditStart: () -> Unit,
    onEditEnd: () -> Unit,
    testTag: String
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .testTag(testTag),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Text(
            text = label.take(3),
            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
            color = if (hours.isDayOff) OnLightNeutral else DarkCharcoal,
            modifier = Modifier.width(40.dp)
        )

        if (hours.isDayOff) {
            Text(
                text = "Day off",
                style = MaterialTheme.typography.bodyMedium,
                color = OnLightNeutral,
                modifier = Modifier.weight(1f)
            )
        } else {
            Row(
                modifier = Modifier.weight(1f),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                TimePill(formatClockTime(hours.start), onEditStart, "${testTag}_start", Modifier.weight(1f))
                Text("→", style = MaterialTheme.typography.bodySmall, color = OnLightNeutral)
                TimePill(formatClockTime(hours.end), onEditEnd, "${testTag}_end", Modifier.weight(1f))
            }
        }

        Switch(
            checked = !hours.isDayOff,
            onCheckedChange = { onToggleOff() },
            modifier = Modifier.testTag("${testTag}_switch")
        )
    }
}

@Composable
private fun TimePill(
    value: String,
    onClick: () -> Unit,
    testTag: String,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier
            .clip(RoundedCornerShape(10.dp))
            .clickable(onClick = onClick)
            .testTag(testTag),
        color = Slate50,
        shape = RoundedCornerShape(10.dp)
    ) {
        Text(
            text = value,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 9.dp),
            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
            color = DarkCharcoal,
            maxLines = 1,
            textAlign = TextAlign.Center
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
