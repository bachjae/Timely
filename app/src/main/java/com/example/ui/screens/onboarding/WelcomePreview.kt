package com.example.ui.screens.onboarding

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.components.ClockPhoto
import com.example.ui.components.TextAction
import com.example.ui.theme.Space
import com.example.ui.theme.TimelyColors
import com.example.ui.theme.TimelyType

@Composable
internal fun WelcomePreview(onContinue: () -> Unit, onSkip: () -> Unit) {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        ClockPhoto(Modifier.matchParentSize())
        Column(
            Modifier.safeDrawingPadding().widthIn(max = 480.dp).fillMaxSize()
                .verticalScroll(rememberScrollState()).padding(horizontal = Space.xxl, vertical = Space.xl)
        ) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Outlined.Schedule, null, tint = Color.White, modifier = Modifier.size(26.dp))
                Spacer(Modifier.width(Space.s))
                Text("Timely", Modifier.weight(1f), style = TimelyType.TitleM, color = Color.White)
                TextAction("Skip setup", onSkip, Modifier.background(Color.Black.copy(.52f), CircleShape))
            }
            Spacer(Modifier.weight(1f))
            Spacer(Modifier.height(Space.x5))
            Text(
                "Your day,\nin focus.", Modifier.semantics { heading() },
                style = TimelyType.Display.copy(fontSize = 42.sp, lineHeight = 46.sp, fontWeight = FontWeight.Medium),
                color = Color.White
            )
            Spacer(Modifier.height(Space.m))
            Text(
                "See your plans, fit in reminders and know when to leave.",
                style = TimelyType.Body, color = TimelyColors.TextSecondary
            )
            Spacer(Modifier.height(Space.x3))
            Row(
                Modifier.fillMaxWidth().clip(CircleShape).background(TimelyColors.TextPrimary)
                    .clickable(role = Role.Button, onClick = onContinue).padding(7.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Continue", Modifier.weight(1f).padding(start = Space.l),
                    style = TimelyType.BodyStrong, color = TimelyColors.Inverse)
                Icon(
                    Icons.AutoMirrored.Rounded.ArrowForward, null,
                    Modifier.background(TimelyColors.Inverse, CircleShape).padding(11.dp).size(22.dp),
                    tint = Color.White
                )
            }
            Spacer(Modifier.height(Space.l))
        }
    }
}
