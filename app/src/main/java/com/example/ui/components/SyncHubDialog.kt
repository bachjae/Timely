package com.example.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CloudSync
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Security
import androidx.compose.material.icons.outlined.Sync
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material.icons.filled.Link
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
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
import androidx.compose.foundation.layout.heightIn
import com.example.domain.engine.CalendarSyncManager
import com.example.domain.gamification.HamsterMood
import com.example.ui.mascot.TimmyArt
import com.example.ui.mascot.TimmyPortrait
import com.example.ui.theme.DarkCharcoal
import com.example.ui.theme.LightNeutralCard
import com.example.ui.theme.LimeChartreuse
import com.example.ui.theme.OnLimeContainer
import com.example.ui.theme.SoftLavender

@Composable
fun SyncHubDialog(
    syncStatus: CalendarSyncManager.SyncStatus,
    onTriggerSync: () -> Unit,
    onTogglePrivacyMasking: () -> Unit,
    onImportInbox: () -> Unit,
    onImportIcs: (String) -> Unit,
    isIcsImporting: Boolean,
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
                    .padding(20.dp)
            ) {
                // Title
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(Icons.Filled.CloudSync, contentDescription = "Sync", tint = DarkCharcoal)
                        Text(
                            text = "Calendar Ecosystem Sync",
                            style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                            color = DarkCharcoal
                        )
                    }
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Filled.Close, contentDescription = "Close", tint = DarkCharcoal)
                    }
                }

                Spacer(modifier = Modifier.height(14.dp))

                // 2-Way Google Calendar status card
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = LightNeutralCard),
                    shape = RoundedCornerShape(20.dp)
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                modifier = Modifier.weight(1f),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(44.dp)
                                        .clip(CircleShape)
                                        .background(LimeChartreuse),
                                    contentAlignment = Alignment.Center
                                ) {
                                    TimmyPortrait(drawableRes = TimmyArt.forMood(HamsterMood.WORKING), size = 32.dp)
                                }
                                Column {
                                    Text("Google Calendar", style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold), color = DarkCharcoal)
                                    Text("2-Way Continuous Sync", style = MaterialTheme.typography.labelSmall, color = OnLimeContainer)
                                }
                            }

                            if (syncStatus.isSyncing) {
                                CircularProgressIndicator(modifier = Modifier.size(24.dp), strokeWidth = 2.dp, color = DarkCharcoal)
                            } else {
                                Button(
                                    onClick = onTriggerSync,
                                    colors = ButtonDefaults.buttonColors(containerColor = DarkCharcoal, contentColor = Color.White),
                                    shape = RoundedCornerShape(14.dp),
                                    modifier = Modifier
                                        .heightIn(min = 48.dp)
                                        .testTag("btn_trigger_gcal_sync")
                                ) {
                                    Text("Sync Now", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))

                // Privacy Masking toggle
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = LightNeutralCard),
                    shape = RoundedCornerShape(20.dp)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Icon(Icons.Filled.Lock, contentDescription = null, tint = DarkCharcoal, modifier = Modifier.size(18.dp))
                                Text("Privacy Masking", style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold, fontSize = 14.sp), color = DarkCharcoal)
                            }
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(
                                "Show personal workouts & health blocks as generic 'Busy' on shared work calendars.",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }

                        Switch(
                            checked = syncStatus.isPrivacyMaskingEnabled,
                            onCheckedChange = { onTogglePrivacyMasking() },
                            colors = SwitchDefaults.colors(checkedThumbColor = DarkCharcoal, checkedTrackColor = LimeChartreuse),
                            modifier = Modifier.testTag("switch_privacy_masking")
                        )
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))

                // Task Inboxes (Linear, Todoist, Notion, Jira)
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = LightNeutralCard),
                    shape = RoundedCornerShape(20.dp)
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text("Task Inbox Connectors", style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold, fontSize = 14.sp), color = DarkCharcoal)
                                Text("Import from Linear, Todoist, Notion, Jira", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }

                            Button(
                                onClick = onImportInbox,
                                colors = ButtonDefaults.buttonColors(containerColor = LimeChartreuse, contentColor = OnLimeContainer),
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .testTag("btn_import_inbox_tasks")
                            ) {
                                Icon(Icons.Filled.Download, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("Import", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))

                // Universal .ics import -- works with Google/Outlook/Apple/any calendar app,
                // no login required (just a plain public "iCal format" feed URL).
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
                            Text("Connect Any Calendar", style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold, fontSize = 14.sp), color = DarkCharcoal)
                        }
                        Text(
                            "Paste a public .ics link (Google's \"Secret address in iCal format\", Outlook's \"Publish a calendar\" link, Apple Calendar's share link, etc). No sign-in needed.",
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
                            onClick = { if (icsUrl.isNotBlank()) onImportIcs(icsUrl) },
                            enabled = icsUrl.isNotBlank() && !isIcsImporting,
                            colors = ButtonDefaults.buttonColors(containerColor = DarkCharcoal, contentColor = Color.White),
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .testTag("btn_import_ics")
                        ) {
                            if (isIcsImporting) {
                                CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp, color = Color.White)
                            } else {
                                Icon(Icons.Filled.Download, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Import Calendar", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
            }
        }
    }
}
