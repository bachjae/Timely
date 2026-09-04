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

/**
 * Connected-calendars hub. Timely talks to other calendar apps through their published iCalendar
 * (.ics) feed, which every major calendar can hand out, so there's no provider list to maintain
 * and nothing to sign into.
 */
@Composable
fun SyncHubDialog(
    subscriptions: List<CalendarSubscriptionEntity>,
    isSyncing: Boolean,
    privacyMaskingEnabled: Boolean,
    autoSyncEnabled: Boolean,
    onConnectCalendar: (String) -> Unit,
    onSyncAll: () -> Unit,
    onDisconnect: (Long) -> Unit,
    onToggleCalendar: (CalendarSubscriptionEntity, Boolean) -> Unit,
    onTogglePrivacyMasking: (Boolean) -> Unit,
    onToggleAutoSync: (Boolean) -> Unit,
    onDismiss: () -> Unit
) {
    var icsUrl by remember { mutableStateOf("") }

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
                        Box(
                            modifier = Modifier
                                .size(40.dp)
                                .clip(CircleShape)
                                .background(LimeChartreuse),
                            contentAlignment = Alignment.Center
                        ) {
                            TimmyPortrait(drawableRes = TimmyArt.forMood(HamsterMood.WORKING), size = 30.dp)
                        }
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

                Spacer(modifier = Modifier.height(12.dp))

                // Add a feed -- works with Google / Outlook / Apple / Notion / anything that
                // publishes an iCal link, with no sign-in.
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = LightNeutralCard),
                    shape = RoundedCornerShape(20.dp)
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(Icons.Filled.Link, contentDescription = null, tint = DarkCharcoal, modifier = Modifier.size(18.dp))
                            Text(
                                "Connect any calendar",
                                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold, fontSize = 14.sp),
                                color = DarkCharcoal
                            )
                        }
                        Text(
                            "Paste a public .ics link — Google's \"Secret address in iCal format\", Outlook's " +
                                "\"Publish a calendar\" link, Apple Calendar's share link, and so on. No sign-in needed, " +
                                "and Timely keeps it in sync from then on.",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(top = 2.dp, bottom = 10.dp)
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

                Spacer(modifier = Modifier.height(12.dp))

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
                "No calendars connected yet. Paste a feed link below and your real schedule will appear on the timeline.",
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
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                icon()
                Text(
                    title,
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold, fontSize = 14.sp),
                    color = DarkCharcoal
                )
            }
            Spacer(modifier = Modifier.height(2.dp))
            Text(subtitle, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(checkedThumbColor = DarkCharcoal, checkedTrackColor = LimeChartreuse),
            modifier = Modifier.testTag(testTag)
        )
    }
}
