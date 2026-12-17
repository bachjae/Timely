package com.example.domain.alarm

import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import kotlinx.coroutines.delay
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import com.example.domain.time.Dates
import com.example.ui.components.PrimaryButton
import com.example.ui.components.SecondaryButton
import com.example.ui.theme.*
import java.time.LocalTime

class RingActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (Build.VERSION.SDK_INT >= 27) {
            setShowWhenLocked(true)
            setTurnScreenOn(true)
        } else {
            window.addFlags(WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON)
        }
        setContent {
            val active by AlarmService.ringing.collectAsState()
            val clock by produceState(LocalTime.now()) {
                while (true) {
                    value = LocalTime.now()
                    delay(1_000L - System.currentTimeMillis() % 1_000L)
                }
            }
            LaunchedEffect(active) { if (active.isEmpty()) finish() }
            TimelyTheme {
                Column(Modifier.fillMaxSize().background(TimelyColors.Canvas).safeDrawingPadding()
                    .verticalScroll(rememberScrollState()).padding(Space.xxl),
                    horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                    Text("TIMELY  /  ALARM", style = TimelyType.Caption, color = TimelyColors.Accent)
                    Spacer(Modifier.height(Space.l))
                    Text(Dates.formatTime(clock), style = TimelyType.Display)
                    Text(active.joinToString { it.label.ifBlank { "Alarm" } }, textAlign = TextAlign.Center, style = TimelyType.TitleM)
                    Spacer(Modifier.height(Space.x4))
                    PrimaryButton("Snooze 9 min", { startService(AlarmService.action(this@RingActivity, AlarmService.SNOOZE)) }, Modifier.fillMaxWidth())
                    Spacer(Modifier.height(Space.m))
                    SecondaryButton("Dismiss", { startService(AlarmService.action(this@RingActivity, AlarmService.DISMISS)) }, Modifier.fillMaxWidth())
                }
            }
        }
    }
}
