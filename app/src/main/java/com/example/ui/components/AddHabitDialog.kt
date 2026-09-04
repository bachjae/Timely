package com.example.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Repeat
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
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
import com.example.data.local.HabitEntity
import com.example.ui.theme.DarkCharcoal
import com.example.ui.theme.LightNeutralCard
import com.example.ui.theme.LimeChartreuse
import com.example.ui.theme.OnLightNeutral
import com.example.ui.theme.OnAccentSolid
import com.example.ui.theme.OnLimeContainer
import com.example.ui.theme.SoftLavender

@Composable
fun AddHabitDialog(
    onDismiss: () -> Unit,
    onSaveHabit: (HabitEntity) -> Unit
) {
    var title by remember { mutableStateOf("") }
    var category by remember { mutableStateOf("Health") }
    var frequencyPerWeek by remember { mutableIntStateOf(5) }
    var durationMinutes by remember { mutableIntStateOf(30) }
    var windowStartHour by remember { mutableIntStateOf(16) } // 4 PM
    var windowEndHour by remember { mutableIntStateOf(19) } // 7 PM

    val categories = listOf("Health", "Exercise", "Deep Work", "Essential", "Relationship", "Home")
    val frequencies = listOf(3, 4, 5, 6, 7)
    val durations = listOf(15, 20, 30, 45, 60)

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
                    .verticalScroll(rememberScrollState())
            ) {
                // Header
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(Icons.Filled.Repeat, contentDescription = null, tint = DarkCharcoal)
                        Text(
                            text = "New Adaptive Routine",
                            style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                            color = DarkCharcoal
                        )
                    }
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Filled.Close, contentDescription = "Close", tint = DarkCharcoal)
                    }
                }

                Text(
                    text = "The AI auto-scheduler automatically finds open slots inside your flexible window each day.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = OnLightNeutral
                )

                Spacer(modifier = Modifier.height(14.dp))

                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    label = { Text("Habit Name") },
                    placeholder = { Text("e.g., Workout / Jogging") },
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = DarkCharcoal,
                        focusedLabelColor = DarkCharcoal,
                        unfocusedContainerColor = LightNeutralCard,
                        focusedContainerColor = LightNeutralCard
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("input_habit_title"),
                    singleLine = true
                )

                Spacer(modifier = Modifier.height(12.dp))

                // Category
                Text("Category", style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold), color = DarkCharcoal)
                Spacer(modifier = Modifier.height(6.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    categories.forEach { cat ->
                        val selected = category == cat
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(12.dp))
                                .background(if (selected) DarkCharcoal else LightNeutralCard)
                                .clickable { category = cat }
                                .padding(horizontal = 12.dp, vertical = 6.dp)
                        ) {
                            Text(cat, color = if (selected) Color.White else DarkCharcoal, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))

                // Frequency Per Week
                Text("Frequency: $frequencyPerWeek days/week", style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold), color = DarkCharcoal)
                Spacer(modifier = Modifier.height(6.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    frequencies.forEach { freq ->
                        val selected = frequencyPerWeek == freq
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(12.dp))
                                .background(if (selected) LimeChartreuse else LightNeutralCard)
                                .clickable { frequencyPerWeek = freq }
                                .padding(vertical = 8.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text("${freq}x", color = if (selected) OnAccentSolid else DarkCharcoal, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))

                // Duration
                Text("Target Duration: $durationMinutes min", style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold), color = DarkCharcoal)
                Spacer(modifier = Modifier.height(6.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    durations.forEach { dur ->
                        val selected = durationMinutes == dur
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(12.dp))
                                .background(if (selected) DarkCharcoal else LightNeutralCard)
                                .clickable { durationMinutes = dur }
                                .padding(vertical = 8.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text("${dur}m", color = if (selected) Color.White else DarkCharcoal, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))

                // Preferred Flexible Time Window
                Text("Flexible Daily Window", style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold), color = DarkCharcoal)
                Spacer(modifier = Modifier.height(6.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Earliest Start (Hour 0-23)", style = MaterialTheme.typography.labelSmall, color = OnLightNeutral)
                        OutlinedTextField(
                            value = windowStartHour.toString(),
                            onValueChange = { windowStartHour = it.toIntOrNull()?.coerceIn(0, 23) ?: 16 },
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = DarkCharcoal,
                                unfocusedContainerColor = LightNeutralCard,
                                focusedContainerColor = LightNeutralCard
                            ),
                            singleLine = true
                        )
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Latest End (Hour 0-23)", style = MaterialTheme.typography.labelSmall, color = OnLightNeutral)
                        OutlinedTextField(
                            value = windowEndHour.toString(),
                            onValueChange = { windowEndHour = it.toIntOrNull()?.coerceIn(0, 23) ?: 19 },
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = DarkCharcoal,
                                unfocusedContainerColor = LightNeutralCard,
                                focusedContainerColor = LightNeutralCard
                            ),
                            singleLine = true
                        )
                    }
                }

                Spacer(modifier = Modifier.height(18.dp))

                Button(
                    onClick = {
                        if (title.isNotBlank()) {
                            val habit = HabitEntity(
                                title = title.trim(),
                                category = category,
                                frequencyPerWeek = frequencyPerWeek,
                                targetDurationMinutes = durationMinutes,
                                preferredWindowStart = windowStartHour * 60,
                                preferredWindowEnd = windowEndHour * 60
                            )
                            onSaveHabit(habit)
                        }
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .testTag("btn_save_habit"),
                    colors = ButtonDefaults.buttonColors(containerColor = DarkCharcoal, contentColor = Color.White),
                    shape = RoundedCornerShape(20.dp)
                ) {
                    Text(
                        text = "Create Adaptive Habit",
                        color = Color.White,
                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                        modifier = Modifier.padding(vertical = 4.dp)
                    )
                }
            }
        }
    }
}

