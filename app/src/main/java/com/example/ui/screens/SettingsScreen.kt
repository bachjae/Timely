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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DirectionsCar
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Security
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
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
import com.example.ui.theme.DarkCharcoal
import com.example.ui.theme.LightNeutralCard
import com.example.ui.theme.LimeChartreuse
import com.example.ui.theme.OnLightNeutral
import com.example.ui.theme.OnLimeContainer
import com.example.ui.theme.SoftLavender
import com.example.ui.viewmodel.PlannerUiState
import com.example.ui.viewmodel.PlannerViewModel

@Composable
fun SettingsScreen(
    uiState: PlannerUiState,
    viewModel: PlannerViewModel,
    modifier: Modifier = Modifier
) {
    var notificationsEnabled by remember { mutableStateOf(true) }
    var biometricLockEnabled by remember { mutableStateOf(true) }
    var teamWorkspaceMode by remember { mutableStateOf(false) }
    var bufferPrefMinutes by remember { mutableStateOf(10) }

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding(),
        contentPadding = PaddingValues(bottom = 120.dp, start = 20.dp, end = 20.dp, top = 12.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // Title Header
        item {
            Column {
                Text(
                    text = "Settings & Security",
                    style = MaterialTheme.typography.displayLarge.copy(fontSize = 26.sp, fontWeight = FontWeight.Bold),
                    color = DarkCharcoal
                )
                Text(
                    text = "Preferences, encryption & circadian configuration",
                    style = MaterialTheme.typography.bodyMedium,
                    color = OnLightNeutral
                )
            }
        }

        // User Profile Card
        item {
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
                    horizontalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(54.dp)
                            .clip(CircleShape)
                            .background(LimeChartreuse),
                        contentAlignment = Alignment.Center
                    ) {
                        Text("✨", fontSize = 28.sp)
                    }

                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Alex Sterling",
                            style = MaterialTheme.typography.titleLarge.copy(fontSize = 18.sp, fontWeight = FontWeight.Bold),
                            color = DarkCharcoal
                        )
                        Text(
                            text = "alex.sterling@autoplan.studio • Pro Architect",
                            style = MaterialTheme.typography.bodySmall,
                            color = OnLightNeutral
                        )
                    }
                }
            }
        }

        // Timmy rank & wardrobe entry
        item {
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { viewModel.setActiveTab(com.example.ui.viewmodel.NavigationTab.TIMMY) }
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
                    com.example.ui.mascot.TimmyPortrait(
                        drawableRes = com.example.ui.mascot.TimmyArt.poseFront,
                        size = 44.dp,
                        breathing = false
                    )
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

        // Circadian Engine Tuning Card
        item {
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
                        Icon(Icons.Filled.Schedule, contentDescription = null, tint = DarkCharcoal)
                        Text("Circadian Energy Schedule", style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold), color = DarkCharcoal)
                    }
                    Spacer(modifier = Modifier.height(10.dp))

                    CircadianSettingRow("Peak Deep Work", "09:00 - 11:30 AM", DarkCharcoal)
                    CircadianSettingRow("Mid-day Collab", "01:00 - 03:00 PM", SoftLavender)
                    CircadianSettingRow("Low Energy Admin", "03:00 - 05:00 PM", LimeChartreuse)
                    CircadianSettingRow("Evening Wind-down", "07:00 - 09:30 PM", DarkCharcoal)

                    Spacer(modifier = Modifier.height(10.dp))

                    Text("Smart Transition Buffer: $bufferPrefMinutes min", style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold), color = DarkCharcoal)
                    Spacer(modifier = Modifier.height(6.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        listOf(5, 10, 15, 20).forEach { mins ->
                            val isSelected = bufferPrefMinutes == mins
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(if (isSelected) DarkCharcoal else Color.White)
                                    .clickable { bufferPrefMinutes = mins }
                                    .padding(vertical = 8.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = "${mins}m",
                                    color = if (isSelected) Color.White else DarkCharcoal,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 12.sp
                                )
                            }
                        }
                    }
                }
            }
        }

        // Travel Time & Commute Allocation Settings
        item {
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
                        Icon(Icons.Filled.DirectionsCar, contentDescription = null, tint = DarkCharcoal)
                        Text("Commute & Travel Allocation", style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold), color = DarkCharcoal)
                    }
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = "Auto-calculate travel lead times between origin & target locations using OpenStreetMap",
                        style = MaterialTheme.typography.bodySmall,
                        color = OnLightNeutral
                    )

                    Spacer(modifier = Modifier.height(12.dp))

                    CircadianSettingRow("Home ↔ Work Office", "🚗 ~25 min (Drive)", DarkCharcoal)
                    CircadianSettingRow("Home ↔ Fitness / Gym", "🚗 ~15 min (Drive)", LimeChartreuse)
                    CircadianSettingRow("Work Office ↔ Coffee / Meeting", "🚶 ~10 min (Walk)", DarkCharcoal)
                    CircadianSettingRow("Home ↔ Airport / Client", "🚆 ~45 min (Transit)", SoftLavender)

                    Spacer(modifier = Modifier.height(10.dp))
                    Text("Auto Leave Alert: 10m before departure", style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold), color = DarkCharcoal)
                }
            }
        }

        // Privacy & Local Encryption Vault
        item {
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
                        Icon(Icons.Filled.Security, contentDescription = null, tint = DarkCharcoal)
                        Text("Security & Encryption", style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold), color = DarkCharcoal)
                    }
                    Spacer(modifier = Modifier.height(8.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column {
                            Text("AES-256 On-Device Vault", style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold), color = DarkCharcoal)
                            Text("All calendar events & habit logs encrypted locally", style = MaterialTheme.typography.labelSmall, color = OnLightNeutral)
                        }
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .background(LimeChartreuse)
                                .padding(horizontal = 8.dp, vertical = 4.dp)
                        ) {
                            Text("ACTIVE", color = OnLimeContainer, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                        }
                    }

                    Spacer(modifier = Modifier.height(14.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column {
                            Text("Biometric App Lock", style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold), color = DarkCharcoal)
                            Text("Require Fingerprint / Face ID upon launch", style = MaterialTheme.typography.labelSmall, color = OnLightNeutral)
                        }
                        Switch(
                            checked = biometricLockEnabled,
                            onCheckedChange = { biometricLockEnabled = it },
                            colors = SwitchDefaults.colors(checkedThumbColor = DarkCharcoal, checkedTrackColor = LimeChartreuse),
                            modifier = Modifier.testTag("switch_biometric_lock")
                        )
                    }
                }
            }
        }

        // Toggles: Notifications, Collaborative Workspace
        item {
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = LightNeutralCard),
                shape = RoundedCornerShape(20.dp)
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    // Mobile Push Notifications
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column {
                            Text("Mobile Push Notifications", style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold), color = DarkCharcoal)
                            Text("Timely reminders before deep work blocks", style = MaterialTheme.typography.labelSmall, color = OnLightNeutral)
                        }
                        Switch(
                            checked = notificationsEnabled,
                            onCheckedChange = { notificationsEnabled = it },
                            colors = SwitchDefaults.colors(checkedThumbColor = DarkCharcoal, checkedTrackColor = LimeChartreuse),
                            modifier = Modifier.testTag("switch_notifications")
                        )
                    }

                    Spacer(modifier = Modifier.height(14.dp))

                    // Collaborative Workspace Mode
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column {
                            Text("Collaborative Workspace Mode", style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold), color = DarkCharcoal)
                            Text("Share availability with teammates securely", style = MaterialTheme.typography.labelSmall, color = OnLightNeutral)
                        }
                        Switch(
                            checked = teamWorkspaceMode,
                            onCheckedChange = { teamWorkspaceMode = it },
                            colors = SwitchDefaults.colors(checkedThumbColor = DarkCharcoal, checkedTrackColor = LimeChartreuse),
                            modifier = Modifier.testTag("switch_workspace_mode")
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun CircadianSettingRow(
    label: String,
    timeRange: String,
    accentColor: Color
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Box(
                modifier = Modifier
                    .size(8.dp)
                    .clip(CircleShape)
                    .background(accentColor)
            )
            Text(label, style = MaterialTheme.typography.bodyMedium, color = DarkCharcoal)
        }
        Text(timeRange, style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold), color = OnLightNeutral)
    }
}

