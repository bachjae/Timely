package com.example.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.EventBusy
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.outlined.Sync
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.data.local.CalendarSubscriptionEntity
import com.example.domain.gamification.HamsterMood
import com.example.ui.mascot.TimmyArt
import com.example.ui.mascot.TimmyPortrait
import com.example.ui.theme.DarkCharcoal
import com.example.ui.theme.LightNeutralCard
import com.example.ui.theme.LimeChartreuse
import com.example.ui.theme.OnLightNeutral
import com.example.ui.theme.OnLimeContainer
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import androidx.compose.foundation.clickable
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import com.example.domain.engine.DeviceCalendarReader
import com.example.ui.theme.AccentIndigo
import com.example.ui.theme.Slate400
import com.example.ui.theme.Slate450

/**
 * Connected-calendars hub. Timely talks to other calendar apps through their published iCalendar
 * (.ics) feed, which every major calendar can hand out, so there's no provider list to maintain
 * and nothing to sign into.
 */
@Composable
fun SyncHubDialog(
    subscriptions: List<CalendarSubscriptionEntity>,
    deviceCalendars: List<DeviceCalendarReader.DeviceCalendar>,
    hasCalendarPermission: Boolean,
    isSyncing: Boolean,
    privacyMaskingEnabled: Boolean,
    autoSyncEnabled: Boolean,
    onRequestCalendarPermission: () -> Unit,
    onConnectDeviceCalendar: (DeviceCalendarReader.DeviceCalendar) -> Unit,
    onConnectCalendar: (String) -> Unit,
    onSyncAll: () -> Unit,
    onDisconnect: (Long) -> Unit,
    onToggleCalendar: (CalendarSubscriptionEntity, Boolean) -> Unit,
    onTogglePrivacyMasking: (Boolean) -> Unit,
    onToggleAutoSync: (Boolean) -> Unit,
    onDismiss: () -> Unit
) {
    var icsUrl by remember { mutableStateOf("") }
    var showLinkEntry by remember { mutableStateOf(false) }

    // Which of the phone's calendars are already pulled in, so the picker can say "Added"
    // instead of offering to add them twice.
    val connectedDeviceIds = subscriptions
        .filter { it.sourceType == CalendarSubscriptionEntity.SOURCE_DEVICE }
        .map { it.deviceCalendarId }
        .toSet()

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth(0.92f)
                .clip(RoundedCornerShape(24.dp)),
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 6.dp
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 620.dp)
                    .verticalScroll(rememberScrollState())
                    .padding(20.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        TimmyPortrait(drawableRes = TimmyArt.forMood(HamsterMood.WORKING), size = 40.dp)
                        Text(
                            text = "Connected Calendars",
                            style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                            color = DarkCharcoal
                        )
                    }
                    IconButton(onClick = onDismiss, modifier = Modifier.testTag("btn_close_sync_hub")) {
                        Icon(Icons.Filled.Close, contentDescription = "Close", tint = DarkCharcoal)
                    }
                }

                Spacer(modifier = Modifier.height(14.dp))

                if (subscriptions.isEmpty()) {
                    EmptyCalendarsCard()
                } else {
                    subscriptions.forEach { subscription ->
                        SubscriptionRow(
                            subscription = subscription,
                            onToggle = { enabled -> onToggleCalendar(subscription, enabled) },
                            onDisconnect = { onDisconnect(subscription.id) }
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                    }

                    Button(
                        onClick = onSyncAll,
                        enabled = !isSyncing,
                        colors = ButtonDefaults.buttonColors(containerColor = DarkCharcoal, contentColor = Color.White),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .testTag("btn_sync_all_calendars")
                    ) {
                        if (isSyncing) {
                            CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp, color = Color.White)
                        } else {
                            Icon(Icons.Outlined.Sync, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Sync all now", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }

                Spacer(modifier = Modifier.height(18.dp))

                // The fast path: calendars the phone already syncs. One permission, no link to
                // find, nothing to sign into. Read-only -- Timely never writes to them.
                DeviceCalendarSection(
                    deviceCalendars = deviceCalendars,
                    connectedIds = connectedDeviceIds,
                    hasPermission = hasCalendarPermission,
                    isSyncing = isSyncing,
                    onRequestPermission = onRequestCalendarPermission,
                    onConnect = onConnectDeviceCalendar
                )

                Spacer(modifier = Modifier.height(18.dp))

                // The link path stays for calendars the phone does not sync -- a shared team
                // calendar, a fixture list -- but it is folded away, because finding an .ics
                // address usually means going to a desktop first.
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .clickable { showLinkEntry = !showLinkEntry }
                        .padding(vertical = 10.dp)
                        .testTag("btn_toggle_link_entry"),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(
                        imageVector = Icons.Filled.Link,
                        contentDescription = null,
                        tint = AccentIndigo,
                        modifier = Modifier.size(17.dp)
                    )
                    Text(
                        text = "Add a calendar by link",
                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                        color = AccentIndigo,
                        modifier = Modifier.weight(1f)
                    )
                    Icon(
                        imageVector = if (showLinkEntry) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore,
                        contentDescription = null,
                        tint = AccentIndigo,
                        modifier = Modifier.size(18.dp)
                    )
                }

                if (showLinkEntry) {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = LightNeutralCard),
                    shape = RoundedCornerShape(20.dp)
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Text(
                            "For calendars this phone doesn't already sync. Paste a public .ics " +
                                "link — Google's \"Secret address in iCal format\", Outlook's " +
                                "\"Publish a calendar\" link, Apple Calendar's share link. No " +
                                "sign-in needed, and Timely keeps it in sync from then on.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(bottom = 14.dp)
                        )
                        OutlinedTextField(
                            value = icsUrl,
                            onValueChange = { icsUrl = it },
                            placeholder = { Text("https://calendar.google.com/.../basic.ics") },
                            singleLine = true,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("input_ics_url"),
                            colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = DarkCharcoal, focusedLabelColor = DarkCharcoal)
                        )
                        Spacer(modifier = Modifier.height(10.dp))
                        Button(
                            onClick = {
                                if (icsUrl.isNotBlank()) {
                                    onConnectCalendar(icsUrl)
                                    icsUrl = ""
                                }
                            },
                            enabled = icsUrl.isNotBlank() && !isSyncing,
                            colors = ButtonDefaults.buttonColors(containerColor = DarkCharcoal, contentColor = Color.White),
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .testTag("btn_connect_calendar")
                        ) {
                            if (isSyncing) {
                                CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp, color = Color.White)
                            } else {
                                Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Connect calendar", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
                }

                Spacer(modifier = Modifier.height(18.dp))

                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = LightNeutralCard),
                    shape = RoundedCornerShape(20.dp)
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        SwitchRow(
                            icon = { Icon(Icons.Outlined.Sync, contentDescription = null, tint = DarkCharcoal, modifier = Modifier.size(18.dp)) },
                            title = "Keep calendars in sync",
                            subtitle = "Re-check connected feeds in the background every few hours.",
                            checked = autoSyncEnabled,
                            onCheckedChange = onToggleAutoSync,
                            testTag = "switch_auto_sync"
                        )
                        Spacer(modifier = Modifier.height(14.dp))
                        SwitchRow(
                            icon = { Icon(Icons.Filled.Lock, contentDescription = null, tint = DarkCharcoal, modifier = Modifier.size(18.dp)) },
                            title = "Privacy masking",
                            subtitle = "Show imported events as \"Busy\" instead of their real titles.",
                            checked = privacyMaskingEnabled,
                            onCheckedChange = onTogglePrivacyMasking,
                            testTag = "switch_privacy_masking"
                        )
                    }
                }
            }
        }
    }
}

/**
 * The calendars this phone already syncs.
 *
 * Adding one is a tap. The alternative -- and what this replaced as the primary path -- is asking
 * someone to open their calendar's settings on a desktop, find its secret iCal address, and paste
 * that in. Read-only throughout: nothing here writes to the phone's calendar.
 */
@Composable
private fun DeviceCalendarSection(
    deviceCalendars: List<DeviceCalendarReader.DeviceCalendar>,
    connectedIds: Set<Long>,
    hasPermission: Boolean,
    isSyncing: Boolean,
    onRequestPermission: () -> Unit,
    onConnect: (DeviceCalendarReader.DeviceCalendar) -> Unit
) {
    Text(
        text = "ON THIS PHONE",
        style = MaterialTheme.typography.labelSmall.copy(
            fontWeight = FontWeight.ExtraBold,
            letterSpacing = 1.4.sp
        ),
        color = Slate450,
        modifier = Modifier.padding(bottom = 12.dp)
    )

    if (!hasPermission) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(18.dp))
                .background(LightNeutralCard)
                .clickable(enabled = !isSyncing, onClick = onRequestPermission)
                .padding(16.dp)
                .testTag("btn_allow_device_calendars"),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Icon(
                imageVector = Icons.Filled.CalendarMonth,
                contentDescription = null,
                tint = AccentIndigo,
                modifier = Modifier.size(20.dp)
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Use my phone's calendars",
                    style = MaterialTheme.typography.titleMedium.copy(
                        fontWeight = FontWeight.Bold,
                        fontSize = 14.sp
                    ),
                    color = DarkCharcoal
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = "Google, Samsung, Outlook — whatever you're already signed into. " +
                        "Timely only reads them.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        return
    }

    if (deviceCalendars.isEmpty()) {
        Text(
            text = "No calendars are synced to this phone yet. Add an account in your calendar " +
                "app, or connect one by link below.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        return
    }

    deviceCalendars.forEach { calendar ->
        val alreadyConnected = calendar.id in connectedIds
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 8.dp)
                .clip(RoundedCornerShape(16.dp))
                .background(LightNeutralCard)
                .clickable(enabled = !alreadyConnected && !isSyncing) { onConnect(calendar) }
                .padding(horizontal = 16.dp, vertical = 14.dp)
                .testTag("device_calendar_${calendar.id}"),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(11.dp)
                    .clip(CircleShape)
                    .background(calendar.colorArgb?.let { Color(it) } ?: AccentIndigo)
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = calendar.displayName,
                    style = MaterialTheme.typography.titleMedium.copy(
                        fontWeight = FontWeight.Bold,
                        fontSize = 14.sp
                    ),
                    color = DarkCharcoal
                )
                if (calendar.subtitle.isNotBlank()) {
                    Spacer(modifier = Modifier.height(3.dp))
                    Text(
                        text = calendar.subtitle,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            Spacer(modifier = Modifier.width(4.dp))
            Text(
                text = if (alreadyConnected) "Added" else "Add",
                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                color = if (alreadyConnected) Slate400 else AccentIndigo
            )
        }
    }
}

@Composable
private fun EmptyCalendarsCard() {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = LightNeutralCard),
        shape = RoundedCornerShape(20.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Icon(Icons.Filled.EventBusy, contentDescription = null, tint = OnLightNeutral)
            Text(
                "No calendars connected yet. Pick one from this phone below and your real " +
                    "schedule will appear on the timeline.",
                style = MaterialTheme.typography.bodySmall,
                color = OnLightNeutral
            )
        }
    }
}

@Composable
private fun SubscriptionRow(
    subscription: CalendarSubscriptionEntity,
    onToggle: (Boolean) -> Unit,
    onDisconnect: () -> Unit
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("calendar_row_${subscription.id}"),
        colors = CardDefaults.cardColors(containerColor = LightNeutralCard),
        shape = RoundedCornerShape(20.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = subscription.label,
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold, fontSize = 14.sp),
                    color = DarkCharcoal
                )
                Text(
                    text = subscriptionStatusLine(subscription),
                    style = MaterialTheme.typography.labelSmall,
                    color = if (subscription.lastErrorMessage.isNotBlank()) {
                        MaterialTheme.colorScheme.error
                    } else {
                        OnLimeContainer
                    }
                )
            }

            Switch(
                checked = subscription.isEnabled,
                onCheckedChange = onToggle,
                colors = SwitchDefaults.colors(checkedThumbColor = DarkCharcoal, checkedTrackColor = LimeChartreuse),
                modifier = Modifier.testTag("switch_calendar_${subscription.id}")
            )

            IconButton(
                onClick = onDisconnect,
                modifier = Modifier.testTag("btn_disconnect_${subscription.id}")
            ) {
                Icon(Icons.Filled.Close, contentDescription = "Disconnect ${subscription.label}", tint = OnLightNeutral)
            }
        }
    }
}

private fun subscriptionStatusLine(subscription: CalendarSubscriptionEntity): String = when {
    subscription.lastErrorMessage.isNotBlank() -> subscription.lastErrorMessage
    !subscription.isEnabled -> "Paused"
    subscription.lastSyncedAtMillis == 0L -> "Not synced yet"
    else -> {
        val time = SimpleDateFormat("MMM d, h:mm a", Locale.getDefault())
            .format(Date(subscription.lastSyncedAtMillis))
        "${subscription.lastEventCount} event${if (subscription.lastEventCount == 1) "" else "s"} · synced $time"
    }
}

@Composable
private fun SwitchRow(
    icon: @Composable () -> Unit,
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    testTag: String
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                icon()
                Text(
                    title,
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold, fontSize = 14.sp),
                    color = DarkCharcoal
                )
            }
            Spacer(modifier = Modifier.height(5.dp))
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        // Keeps the wrapped subtitle off the switch, which it was running into.
        Spacer(modifier = Modifier.width(20.dp))
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(checkedThumbColor = DarkCharcoal, checkedTrackColor = LimeChartreuse),
            modifier = Modifier.testTag(testTag)
        )
    }
}
