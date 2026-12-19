package com.example.ui.screens

import android.app.NotificationManager
import android.content.Intent
import android.content.SharedPreferences
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Alarm
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.example.LocalPermissions
import com.example.domain.alarm.AlarmService
import com.example.domain.alarm.Alarms
import com.example.domain.alarm.ClockAlarm
import com.example.domain.notifications.AppNotifications
import com.example.domain.time.Dates
import com.example.ui.components.*
import com.example.ui.theme.*
import java.time.DayOfWeek
import java.time.LocalTime
import java.time.format.TextStyle
import java.util.Locale

internal fun repeatLabel(days: Int) = when (days) {
    0 -> "Once"
    127 -> "Every day"
    31 -> "Weekdays"
    else -> DayOfWeek.entries.filter { days and (1 shl it.ordinal) != 0 }
        .joinToString(" · ") { it.getDisplayName(TextStyle.SHORT, Locale.getDefault()) }
}

/** Screen-reader name for an alarm's on/off switch, so rows are distinguishable. */
internal fun alarmSwitchDescription(time: String, label: String) =
    if (label.isBlank()) "Alarm $time" else "Alarm $time, $label"

@Composable
fun AlarmSheet(close: () -> Unit) {
    val context = LocalContext.current
    val permissions = LocalPermissions.current
    val notifications = remember { context.getSystemService(NotificationManager::class.java) }
    var alarms by remember { mutableStateOf(Alarms.all(context)) }
    // Saved as JSON so a rotation keeps an unsaved edit.
    var edit by rememberSaveable(stateSaver = Saver<ClockAlarm?, String>(
        save = { it?.let { a -> a.id + "\n" + Alarms.encode(a) } },
        restore = { Alarms.decode(it.substringBefore('\n'), it.substringAfter('\n')) }
    )) { mutableStateOf(null) }
    var canSchedule by remember { mutableStateOf(false) }
    var canNotify by remember { mutableStateOf(false) }
    var canWake by remember { mutableStateOf(true) }
    var asked by remember { mutableStateOf(false) }
    val active by AlarmService.ringing.collectAsState()
    var channelOff by remember { mutableStateOf(false) }
    LifecycleResumeEffect(context) {
        AlarmService.ensureChannel(context)
        channelOff = AlarmService.channelBlocked(context)
        canSchedule = Alarms.allowed(context)
        canNotify = AppNotifications.canPost(context) && notifications.areNotificationsEnabled() && !channelOff
        canWake = Build.VERSION.SDK_INT < 34 || notifications.canUseFullScreenIntent()
        alarms = Alarms.all(context)
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, _ -> alarms = Alarms.all(context) }
        Alarms.prefs(context).registerOnSharedPreferenceChangeListener(listener)
        onPauseOrDispose { Alarms.prefs(context).unregisterOnSharedPreferenceChangeListener(listener) }
    }
    fun settings(action: String) {
        val data = Uri.parse("package:${context.packageName}")
        runCatching { context.startActivity(Intent(action, data)) }.onFailure {
            context.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, data))
        }
    }
    val alarm = edit
    val allowed = canSchedule && canNotify
    fun save(value: ClockAlarm) {
        if (Alarms.save(context, value)) edit = null else canSchedule = false
    }
    TimelySheet(if (alarm == null) "Alarms" else "Set alarm", close,
        onBack = if (alarm == null) null else ({ edit = null }), footer = {
        if (alarm == null) {
            PrimaryButton("Add alarm", { edit = ClockAlarm() }, Modifier.fillMaxWidth(), Icons.Rounded.Alarm)
        } else {
            PrimaryButton("Save alarm", { save(alarm.copy(enabled = true, snoozeUntil = 0)) },
                Modifier.fillMaxWidth(), enabled = allowed)
        }
    }) {
        if (!canNotify) {
            Text("Allow notifications so you can dismiss or snooze a ringing alarm.", style = TimelyType.Label)
            TextAction("Allow notifications", {
                when {
                    channelOff && AppNotifications.canPost(context) && notifications.areNotificationsEnabled() -> runCatching {
                        context.startActivity(Intent(Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS)
                            .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
                            .putExtra(Settings.EXTRA_CHANNEL_ID, AlarmService.CHANNEL_ID))
                    }.onFailure { settings(Settings.ACTION_APPLICATION_DETAILS_SETTINGS) }
                    asked || Build.VERSION.SDK_INT < 33 -> settings(Settings.ACTION_APPLICATION_DETAILS_SETTINGS)
                    else -> { asked = true; permissions.notifications() }
                }
            })
        }
        if (!canSchedule) TextAction("Allow alarms and reminders", { settings(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM) })
        if (!canWake && Build.VERSION.SDK_INT >= 34) TextAction("Allow full-screen alarms", { settings(Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT) })
        if (active.isNotEmpty()) PrimaryButton(if (active.size > 1) "Dismiss ringing alarms" else "Dismiss ringing alarm", { context.startService(AlarmService.action(context, AlarmService.DISMISS)) })
        if (alarm == null) {
            if (alarms.isEmpty()) EmptyState(Icons.Rounded.Alarm, "No alarms yet", "Set a wake-up time for one day or a weekly routine.")
            alarms.forEach { item ->
                Row(Modifier.fillMaxWidth().padding(vertical = Space.xs).glass(RoundedCornerShape(Radii.Card))
                    .padding(Space.m), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f).clickable { edit = item }) {
                        Text(Dates.formatTime(item.minute), style = TimelyType.TitleL,
                            color = if (item.enabled) TimelyColors.TextPrimary else TimelyColors.TextDisabled)
                        if (item.label.isNotEmpty()) Text(item.label, style = TimelyType.Label)
                        val summary = if (item.snoozeUntil > System.currentTimeMillis())
                            "Snoozed until ${Dates.formatTime(Dates.toLocalDateTime(item.snoozeUntil).toLocalTime())}" else repeatLabel(item.days)
                        Text(summary, style = TimelyType.Caption, color = TimelyColors.TextMuted)
                    }
                    Switch(item.enabled, {
                        if (!it) Alarms.silence(context, item.id)
                        save(item.copy(enabled = it, snoozeUntil = 0))
                    }, Modifier.semantics {
                        contentDescription = alarmSwitchDescription(Dates.formatTime(item.minute), item.label)
                    }, enabled = allowed || item.enabled)
                    IconAction(Icons.Rounded.Delete, "Delete alarm", { Alarms.remove(context, item) })
                }
            }
        } else {
            var picking by remember { mutableStateOf(false) }
            Column(Modifier.fillMaxWidth().padding(vertical = Space.s).clip(RoundedCornerShape(Radii.Card))
                .background(TimelyColors.Raised).clickable { picking = true }.padding(Space.xl)) {
                Text("Tap to change time", style = TimelyType.Label, color = TimelyColors.TextSecondary)
                Text(Dates.formatTime(alarm.minute), style = TimelyType.Display, color = TimelyColors.TextPrimary)
            }
            if (picking) TimePickerSheet(LocalTime.ofSecondOfDay(alarm.minute * 60L), { picking = false }) {
                edit = alarm.copy(minute = it.hour * 60 + it.minute)
            }
            TimelyField(alarm.label, { edit = alarm.copy(label = it.take(60)) }, "Label", placeholder = "Wake up")
            Text(repeatLabel(alarm.days), style = TimelyType.BodyStrong, modifier = Modifier.padding(top = Space.l))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(Space.xs)) {
                DayOfWeek.entries.forEach { day ->
                    val bit = 1 shl day.ordinal
                    TimelyChip(day.getDisplayName(TextStyle.SHORT, Locale.getDefault()), selected = alarm.days and bit != 0) {
                        edit = alarm.copy(days = alarm.days xor bit)
                    }
                }
            }
        }
    }
}
