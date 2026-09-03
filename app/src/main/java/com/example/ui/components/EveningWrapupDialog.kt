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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.NightsStay
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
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
import com.example.data.local.TaskBlockEntity
import com.example.ui.mascot.HamsterIcon
import com.example.ui.mascot.HamsterIconType
import com.example.ui.theme.DarkCharcoal
import com.example.ui.theme.LightNeutralCard
import com.example.ui.theme.LimeChartreuse
import com.example.ui.theme.OnLightNeutral
import com.example.ui.theme.OnLimeContainer
import com.example.ui.theme.SoftLavender

@Composable
fun EveningWrapupDialog(
    tasks: List<TaskBlockEntity>,
    onDismiss: () -> Unit,
    onCompleteWrapup: (String) -> Unit
) {
    var reflection by remember { mutableStateOf("") }

    val completedCount = tasks.count { it.isCompleted }
    val totalCount = tasks.size
    val score = if (totalCount > 0) ((completedCount.toDouble() / totalCount) * 100).toInt() else 85
    val totalFocusMins = tasks.filter { it.isCompleted }.sumOf { it.actualMinutesSpent.coerceAtLeast(it.durationMinutes) }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth(0.92f)
                .clip(RoundedCornerShape(24.dp)),
            color = Color.White,
            tonalElevation = 6.dp
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(20.dp)
            ) {
                // Header Banner (Solid DarkCharcoal, zero gradients)
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(20.dp))
                        .background(DarkCharcoal)
                        .padding(16.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(48.dp)
                                .clip(CircleShape)
                                .background(SoftLavender),
                            contentAlignment = Alignment.Center
                        ) {
                            HamsterIcon(icon = HamsterIconType.ClockNight, size = 34.dp)
                        }
                        Column {
                            Text(
                                text = "Evening Wrap-Up & Reflection",
                                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                                color = Color.White
                            )
                            Text(
                                text = "Daily Score: $score% • ${totalFocusMins / 60}h ${totalFocusMins % 60}m logged",
                                style = MaterialTheme.typography.bodySmall,
                                color = Color.White.copy(alpha = 0.85f)
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(16.dp))

                // Stats row
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Card(
                        modifier = Modifier.weight(1f),
                        colors = CardDefaults.cardColors(containerColor = LightNeutralCard),
                        shape = RoundedCornerShape(14.dp)
                    ) {
                        Column(modifier = Modifier.padding(12.dp)) {
                            Text("Completed", style = MaterialTheme.typography.labelSmall, color = OnLightNeutral)
                            Text("$completedCount / $totalCount", style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold), color = DarkCharcoal)
                        }
                    }

                    Card(
                        modifier = Modifier.weight(1f),
                        colors = CardDefaults.cardColors(containerColor = LightNeutralCard),
                        shape = RoundedCornerShape(14.dp)
                    ) {
                        Column(modifier = Modifier.padding(12.dp)) {
                            Text("Focus Logged", style = MaterialTheme.typography.labelSmall, color = OnLightNeutral)
                            Text("${totalFocusMins}m", style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold), color = DarkCharcoal)
                        }
                    }
                }

                Spacer(modifier = Modifier.height(14.dp))

                val rolledOverCount = (totalCount - completedCount).coerceAtLeast(0)
                val wrapupMascotState = when {
                    totalCount == 0 -> com.example.ui.mascot.MascotState.RESTING
                    completedCount == totalCount -> com.example.ui.mascot.MascotState.CELEBRATION
                    rolledOverCount > 0 -> com.example.ui.mascot.MascotState.TASK_MISSED
                    else -> com.example.ui.mascot.MascotState.RESTING
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .background(SoftLavender)
                        .padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    com.example.ui.mascot.HamsterMascot(state = wrapupMascotState, size = 40.dp)
                    Text(
                        text = if (rolledOverCount > 0) {
                            "$rolledOverCount task${if (rolledOverCount == 1) "" else "s"} rolling over to tomorrow — no worries, rest up."
                        } else {
                            "Every block wrapped up today. Sweet dreams! 🌙"
                        },
                        style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.SemiBold),
                        color = DarkCharcoal,
                        modifier = Modifier.weight(1f)
                    )
                }

                Spacer(modifier = Modifier.height(14.dp))

                OutlinedTextField(
                    value = reflection,
                    onValueChange = { reflection = it },
                    label = { Text("Wins, learnings & rollover notes") },
                    placeholder = { Text("What went well today? Any blocker?") },
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = DarkCharcoal,
                        focusedLabelColor = DarkCharcoal,
                        unfocusedContainerColor = LightNeutralCard,
                        focusedContainerColor = LightNeutralCard
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("input_evening_reflection"),
                    maxLines = 3
                )

                Spacer(modifier = Modifier.height(18.dp))

                Button(
                    onClick = { onCompleteWrapup(reflection) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .testTag("btn_complete_evening_wrapup"),
                    colors = ButtonDefaults.buttonColors(containerColor = DarkCharcoal, contentColor = Color.White),
                    shape = RoundedCornerShape(20.dp)
                ) {
                    Icon(Icons.Filled.CheckCircle, contentDescription = "Finish", tint = LimeChartreuse)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "Complete Wrap-Up & Roll Over Unfinished",
                        color = Color.White,
                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold)
                    )
                }
            }
        }
    }
}

