package com.example.ui.screens

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.DoNotDisturbOn
import androidx.compose.material.icons.filled.Headphones
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Replay
import androidx.compose.material.icons.filled.VolumeOff
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.domain.engine.FocusAudioSynthesizer
import com.example.ui.mascot.HamsterMascot
import com.example.ui.mascot.MascotState
import com.example.ui.theme.AccentEmerald
import com.example.ui.theme.AccentIndigo
import com.example.ui.theme.BorderCrisp
import com.example.ui.theme.Slate100
import com.example.ui.theme.Slate200
import com.example.ui.theme.Slate400
import com.example.ui.theme.Slate500
import com.example.ui.theme.Slate700
import com.example.ui.theme.Slate900
import com.example.ui.viewmodel.PlannerUiState
import com.example.ui.viewmodel.PlannerViewModel

@Composable
fun FocusPomodoroScreen(
    uiState: PlannerUiState,
    viewModel: PlannerViewModel,
    modifier: Modifier = Modifier
) {
    var notesText by remember { mutableStateOf("") }

    val remainingSecs = uiState.focusRemainingSeconds
    val totalSecs = uiState.focusTotalSeconds.coerceAtLeast(1)
    val progress = (remainingSecs.toFloat() / totalSecs.toFloat()).coerceIn(0f, 1f)
    val elapsedPercent = 1f - progress

    val animatedProgress by animateFloatAsState(
        targetValue = progress,
        animationSpec = tween(500),
        label = "timer_arc"
    )

    val minutes = remainingSecs / 60
    val seconds = remainingSecs % 60
    val formattedTime = String.format("%02d:%02d", minutes, seconds)

    val mascotState = when {
        remainingSecs == 0 -> MascotState.CELEBRATION
        uiState.focusTimerRunning -> MascotState.RUNNING_WHEEL
        remainingSecs < totalSecs -> MascotState.FOCUS_TIMER // started, then paused mid-session
        else -> MascotState.WORKING // not started yet
    }

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding(),
        contentPadding = PaddingValues(bottom = 120.dp, start = 16.dp, end = 16.dp, top = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // Title Header
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text(
                        text = "Focus & Pomodoro Hub",
                        style = MaterialTheme.typography.headlineMedium.copy(
                            fontSize = 22.sp,
                            fontWeight = FontWeight.Bold
                        ),
                        color = Slate900
                    )
                    Text(
                        text = "Distraction-free deep work session",
                        style = MaterialTheme.typography.bodyMedium,
                        color = Slate500
                    )
                }

                // DND Status Indicator
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = Slate100,
                    border = BorderStroke(1.dp, BorderCrisp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Icon(Icons.Filled.DoNotDisturbOn, contentDescription = "DND", tint = AccentIndigo, modifier = Modifier.size(15.dp))
                        Text("DND Active", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = Slate900)
                    }
                }
            }
        }

        // Active Task Card
        item {
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                shape = RoundedCornerShape(20.dp),
                border = BorderStroke(1.dp, BorderCrisp)
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text(
                        text = "CURRENT FOCUS BLOCK",
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold, fontSize = 11.sp),
                        color = Slate400
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = uiState.activeFocusTask?.title ?: "Deep Work Sprint",
                        style = MaterialTheme.typography.titleLarge.copy(fontSize = 17.sp, fontWeight = FontWeight.Bold),
                        color = Slate900
                    )
                    Text(
                        text = uiState.activeFocusTask?.description ?: "Flow state • Hamster Companion running pace",
                        style = MaterialTheme.typography.bodyMedium.copy(fontSize = 13.sp),
                        color = Slate500
                    )
                }
            }
        }

        // Circular Timer with Hamster Mascot Companion Inside
        item {
            Box(
                modifier = Modifier
                    .size(260.dp)
                    .padding(8.dp),
                contentAlignment = Alignment.Center
            ) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val strokeWidth = 12.dp.toPx()
                    // Track circle
                    drawCircle(
                        color = Slate100,
                        style = Stroke(width = strokeWidth)
                    )
                    // Animated Arc
                    drawArc(
                        color = Slate900,
                        startAngle = -90f,
                        sweepAngle = animatedProgress * 360f,
                        useCenter = false,
                        style = Stroke(width = strokeWidth, cap = StrokeCap.Round)
                    )
                }

                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    // Animated Mascot Companion
                    HamsterMascot(
                        state = mascotState,
                        size = 56.dp,
                        progressPercent = elapsedPercent,
                        isPaused = mascotState == MascotState.FOCUS_TIMER
                    )

                    Spacer(modifier = Modifier.height(6.dp))

                    Text(
                        text = formattedTime,
                        style = MaterialTheme.typography.displayLarge.copy(
                            fontSize = 38.sp,
                            fontWeight = FontWeight.Bold
                        ),
                        color = Slate900
                    )

                    Text(
                        text = if (uiState.focusTimerRunning) "Focus in progress..." else "Paused",
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = if (uiState.focusTimerRunning) AccentEmerald else Slate400
                    )
                }
            }
        }

        // Timer Duration Presets
        item {
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                listOf(15, 25, 45, 60, 90).forEach { mins ->
                    val isSelected = uiState.focusTotalSeconds == mins * 60
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = if (isSelected) Slate900 else Slate100,
                        border = BorderStroke(1.dp, if (isSelected) Slate900 else BorderCrisp),
                        modifier = Modifier
                            .clip(RoundedCornerShape(10.dp))
                            .clickable { viewModel.resetFocusTimer(mins) }
                    ) {
                        Text(
                            text = "${mins}m",
                            color = if (isSelected) Color.White else Slate700,
                            fontWeight = FontWeight.Bold,
                            fontSize = 12.sp,
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp)
                        )
                    }
                }
            }
        }

        // Timer Play / Pause / Reset Controls (Accessible 48dp+ targets)
        item {
            Row(
                horizontalArrangement = Arrangement.spacedBy(20.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                // Reset Button
                Surface(
                    modifier = Modifier
                        .size(50.dp)
                        .clip(CircleShape)
                        .clickable { viewModel.resetFocusTimer(uiState.focusTotalSeconds / 60) },
                    color = Slate100,
                    shape = CircleShape,
                    border = BorderStroke(1.dp, BorderCrisp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(Icons.Filled.Replay, contentDescription = "Reset", tint = Slate700)
                    }
                }

                // Play / Pause FAB
                Surface(
                    modifier = Modifier
                        .size(64.dp)
                        .clip(CircleShape)
                        .clickable { viewModel.toggleFocusTimer() }
                        .testTag("btn_toggle_focus_timer"),
                    color = Slate900,
                    shape = CircleShape
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = if (uiState.focusTimerRunning) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                            contentDescription = "Toggle",
                            tint = Color.White,
                            modifier = Modifier.size(30.dp)
                        )
                    }
                }

                // Complete Block Button
                Surface(
                    modifier = Modifier
                        .size(50.dp)
                        .clip(CircleShape)
                        .clickable {
                            val loggedMins = (uiState.focusTotalSeconds - uiState.focusRemainingSeconds) / 60
                            viewModel.finishFocusBlock(loggedMins.coerceAtLeast(1))
                        }
                        .testTag("btn_finish_focus_block"),
                    color = AccentEmerald,
                    shape = CircleShape
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(Icons.Filled.CheckCircle, contentDescription = "Complete Block", tint = Color.White)
                    }
                }
            }
        }

        // Synthesized Ambient Sound Generator Section
        item {
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                shape = RoundedCornerShape(20.dp),
                border = BorderStroke(1.dp, BorderCrisp)
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(Icons.Filled.Headphones, contentDescription = null, tint = Slate900)
                            Text(
                                text = "Ambient Sound Generator",
                                style = MaterialTheme.typography.titleMedium.copy(
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 15.sp
                                ),
                                color = Slate900
                            )
                        }

                        IconButton(
                            onClick = { viewModel.toggleFocusAudio(null) },
                            modifier = Modifier
                                .size(48.dp)
                                .testTag("btn_toggle_ambient_sound")
                        ) {
                            Icon(
                                imageVector = if (uiState.isFocusSoundPlaying) Icons.Filled.VolumeUp else Icons.Filled.VolumeOff,
                                contentDescription = "Sound Toggle",
                                tint = if (uiState.isFocusSoundPlaying) AccentEmerald else Slate400
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(8.dp))

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        FocusAudioSynthesizer.SoundType.values().forEach { soundType ->
                            val isSelected = uiState.focusSoundType == soundType && uiState.isFocusSoundPlaying
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = if (isSelected) Slate900 else Slate100,
                                border = BorderStroke(1.dp, if (isSelected) Slate900 else BorderCrisp),
                                modifier = Modifier
                                    .clip(RoundedCornerShape(10.dp))
                                    .clickable { viewModel.toggleFocusAudio(soundType) }
                            ) {
                                Text(
                                    text = soundType.displayName,
                                    color = if (isSelected) Color.White else Slate700,
                                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                                )
                            }
                        }
                    }
                }
            }
        }

        // Quick Focus Notes / Scratchpad
        item {
            OutlinedTextField(
                value = notesText,
                onValueChange = { notesText = it },
                label = { Text("Session Scratchpad & Micro-Notes") },
                placeholder = { Text("Log quick thoughts without context switching...") },
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("input_focus_scratchpad"),
                maxLines = 3,
                shape = RoundedCornerShape(14.dp)
            )
        }
    }
}
