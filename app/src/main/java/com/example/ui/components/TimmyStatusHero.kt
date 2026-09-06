package com.example.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.Icon
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.domain.gamification.GamificationEngine
import com.example.ui.theme.AccentIndigo
import kotlin.math.roundToInt

/**
 * The Today screen's greeting hero.
 *
 * The ring used to hold the Daily Harmony Score -- a weighted percentage whose largest single
 * component was two ceremonies reachable only by tapping the ring itself. It has been replaced by
 * the count it should always have been: how much of today is done, and how much time the rest of
 * it needs. Every part of that is checkable against the list directly below it.
 */
@Composable
fun TimmyStatusHero(
    /** Days in a row, shown beside him because that is where people look. */
    streakDays: Int = 0,
    streakFreezes: Int = 0,
    greeting: String,
    subtitle: String,
    progress: GamificationEngine.DayProgress,
    contractProgress: GamificationEngine.ContractProgress,
    modifier: Modifier = Modifier
) {
    Card(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp, vertical = 6.dp)
            .testTag("timmy_status_hero"),
        shape = RoundedCornerShape(26.dp),
        colors = CardDefaults.cardColors(containerColor = AccentIndigo),
        elevation = CardDefaults.cardElevation(defaultElevation = 8.dp)
    ) {
        Column(modifier = Modifier.padding(20.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                // The text column previously ran flush into the ring on a long line.
                horizontalArrangement = Arrangement.spacedBy(18.dp),
                verticalAlignment = Alignment.Top
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = greeting,
                        style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.ExtraBold),
                        color = Color.White
                    )
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.SemiBold),
                        color = Color.White.copy(alpha = 0.85f),
                        modifier = Modifier.padding(top = 4.dp)
                    )
                }

                if (streakDays > 0 || streakFreezes > 0) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier
                            .padding(end = 10.dp)
                            .testTag("hero_streak")
                    ) {
                        Text(
                            text = "🔥 $streakDays",
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.ExtraBold),
                            color = Color.White
                        )
                        Text(
                            // The freeze had nowhere to show itself before: buying one produced a
                            // toast and then vanished, so it read as money for nothing.
                            text = if (streakFreezes > 0) "❄️ $streakFreezes" else "day streak",
                            style = MaterialTheme.typography.labelSmall,
                            color = Color.White.copy(alpha = 0.7f),
                            maxLines = 1
                        )
                    }
                }

                Box(contentAlignment = Alignment.Center, modifier = Modifier.size(58.dp)) {
                    androidx.compose.foundation.Canvas(modifier = Modifier.size(58.dp)) {
                        val stroke = 6.dp.toPx()
                        drawArc(
                            color = Color.White.copy(alpha = 0.22f),
                            startAngle = -90f,
                            sweepAngle = 360f,
                            useCenter = false,
                            style = Stroke(stroke, cap = StrokeCap.Round),
                            size = Size(size.width - stroke, size.height - stroke),
                            topLeft = androidx.compose.ui.geometry.Offset(stroke / 2, stroke / 2)
                        )
                        drawArc(
                            color = Color.White,
                            startAngle = -90f,
                            sweepAngle = 360f * progress.fraction.coerceIn(0f, 1f),
                            useCenter = false,
                            style = Stroke(stroke, cap = StrokeCap.Round),
                            size = Size(size.width - stroke, size.height - stroke),
                            topLeft = androidx.compose.ui.geometry.Offset(stroke / 2, stroke / 2)
                        )
                    }
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(
                            progress.ringLabel,
                            color = Color.White,
                            fontWeight = FontWeight.ExtraBold,
                            fontSize = 13.sp,
                            modifier = Modifier.testTag("hero_progress_ring")
                        )
                    }
                }
            }

            // The day in words, next to the same day as a ring. No suggestion row: the old one
            // existed to explain a number that needed explaining, and this one does not.
            Text(
                text = progress.headline,
                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                color = Color.White.copy(alpha = 0.92f),
                modifier = Modifier
                    .padding(top = 14.dp)
                    .testTag("text_day_progress")
            )

            if (progress.overdue > 0) {
                Text(
                    text = "${progress.overdue} overdue",
                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                    color = Color(0xFFFFC9C9),
                    modifier = Modifier.padding(top = 2.dp)
                )
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 12.dp)
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                // Equal thirds could not hold these labels: "No clashes" and "PM triage" were
                // being cut mid-word, so the row read as three broken fragments. Each chip now
                // takes the width its own text needs, and the row scrolls if a long translation
                // ever overflows -- clipping a word is never the right answer.
                ContractChip("Morning", contractProgress.morningAnchorDone)
                ContractChip("No clashes", contractProgress.zeroOverlapsDone)
                ContractChip("Afternoon", contractProgress.afternoonTriageDone)
            }
        }
    }
}

@Composable
private fun ContractChip(label: String, done: Boolean, modifier: Modifier = Modifier) {
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(11.dp))
            .background(Color.White.copy(alpha = 0.16f))
            .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(7.dp)
    ) {
        Box(
            modifier = Modifier
                .size(16.dp)
                .clip(CircleShape)
                .background(if (done) Color(0xFF3FE0A0) else Color.White.copy(alpha = 0.22f)),
            contentAlignment = Alignment.Center
        ) {
            // A drawn tick, not the "✓" character. A glyph is centred on its text baseline, which
            // left the mark sitting low and right of the circle it was supposed to be inside.
            if (done) {
                Icon(
                    imageVector = Icons.Filled.Check,
                    contentDescription = null,
                    tint = Color(0xFF123829),
                    modifier = Modifier.size(11.dp)
                )
            }
        }
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold, fontSize = 11.sp),
            color = Color.White,
            textAlign = TextAlign.Start,
            maxLines = 1,
            softWrap = false
        )
    }
}

/** Compact seed/energy stat row shown just under the hero. */
@Composable
fun TimmyQuickStatsRow(
    seedsAvailable: Int,
    energy: Float,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Card(
            modifier = Modifier.weight(1f),
            shape = RoundedCornerShape(18.dp),
            colors = CardDefaults.cardColors(containerColor = Color.White),
            elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)
        ) {
            Column(modifier = Modifier.padding(14.dp)) {
                Text("$seedsAvailable", style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.ExtraBold))
                Text("🌻 Seeds banked", style = MaterialTheme.typography.labelSmall, color = com.example.ui.theme.Slate500)
            }
        }
        Card(
            modifier = Modifier.weight(1f),
            shape = RoundedCornerShape(18.dp),
            colors = CardDefaults.cardColors(containerColor = Color.White),
            elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)
        ) {
            Column(modifier = Modifier.padding(14.dp)) {
                Text("${(energy * 100).roundToInt()}%", style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.ExtraBold), color = AccentIndigo)
                Text("⚡ Autopilot", style = MaterialTheme.typography.labelSmall, color = com.example.ui.theme.Slate500)
            }
        }
    }
}
