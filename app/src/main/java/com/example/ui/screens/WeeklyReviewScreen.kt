package com.example.ui.screens

import androidx.compose.foundation.background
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.domain.schedule.DurationLearner
import com.example.domain.schedule.WeeklyReview
import com.example.ui.theme.AccentEmerald
import com.example.ui.theme.AccentIndigo
import com.example.ui.theme.BorderCrisp
import com.example.ui.theme.LightNeutralCard
import com.example.ui.theme.Slate100
import com.example.ui.theme.Slate200
import com.example.ui.theme.Slate500
import com.example.ui.theme.Slate700
import com.example.ui.theme.Slate900
import kotlin.math.roundToInt

/**
 * The last seven days, honestly.
 *
 * A planner shows tomorrow and hides last Tuesday, so the same mistake gets repeated weekly and
 * nobody sees the shape of it. Two things here are not visible anywhere else in the app: which
 * category quietly eats the time set aside for others, and which task has now been carried
 * forward four days without ever being done.
 *
 * Days settled by the clock count as not done. A review that congratulates you for days you did
 * not turn up is worth less than no review at all.
 */
@Composable
fun WeeklyReviewScreen(
    review: WeeklyReview.Review,
    insights: List<DurationLearner.Insight>,
    onClose: () -> Unit
) {
    Surface(modifier = Modifier.fillMaxSize(), color = LightNeutralCard) {
        Column(modifier = Modifier.fillMaxSize().statusBarsPadding()) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(start = 20.dp, end = 8.dp, top = 12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Your week", fontSize = 20.sp, fontWeight = FontWeight.Bold, color = Slate900)
                    Text(
                        "${review.startDate} → ${review.endDate}",
                        fontSize = 12.sp,
                        color = Slate500
                    )
                }
                IconButton(onClick = onClose, modifier = Modifier.testTag("btn_close_weekly_review")) {
                    Icon(Icons.Filled.Close, contentDescription = "Close", tint = Slate700)
                }
            }

            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(20.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                item {
                    Text(
                        review.headline(),
                        fontSize = 16.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = Slate900,
                        modifier = Modifier.testTag("text_review_headline")
                    )
                }

                if (!review.hasData) {
                    item {
                        Text(
                            "Nothing was on the calendar this week, so there's nothing to look back on. " +
                                "That's a fine week to have had.",
                            fontSize = 13.sp,
                            color = Slate500
                        )
                    }
                    return@LazyColumn
                }

                item { DayBars(review.days) }

                if (review.categories.isNotEmpty()) {
                    item { SectionTitle("Where the time went") }
                    items(review.categories.size) { index ->
                        CategoryRow(review.categories[index])
                    }
                }

                if (review.slips.isNotEmpty()) {
                    item { SectionTitle("Kept getting pushed") }
                    item {
                        Text(
                            "These appeared on several days and were never finished. Usually that " +
                                "means the block is too big, or it was never really going to happen.",
                            fontSize = 12.sp,
                            color = Slate500
                        )
                    }
                    items(review.slips.size) { index ->
                        val slip = review.slips[index]
                        Card(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(12.dp),
                            colors = CardDefaults.cardColors(containerColor = Slate100)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(14.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(slip.title, fontSize = 14.sp, color = Slate900, modifier = Modifier.weight(1f))
                                Text(
                                    "${slip.timesCarried} days",
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = Slate700
                                )
                            }
                        }
                    }
                }

                if (insights.isNotEmpty()) {
                    item { SectionTitle("What things actually take") }
                    item {
                        Text(
                            "Measured from blocks you finished and logged time against.",
                            fontSize = 12.sp,
                            color = Slate500
                        )
                    }
                    items(insights.size) { index ->
                        val insight = insights[index]
                        Card(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(12.dp),
                            colors = CardDefaults.cardColors(containerColor = Slate100)
                        ) {
                            Column(modifier = Modifier.padding(14.dp)) {
                                Text(insight.describe(), fontSize = 14.sp, color = Slate900)
                                Spacer(modifier = Modifier.height(2.dp))
                                Text(
                                    "${insight.medianPlannedMinutes}m planned · " +
                                        "${insight.medianActualMinutes}m actual · " +
                                        "${insight.sampleCount} blocks",
                                    fontSize = 12.sp,
                                    color = Slate500
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SectionTitle(text: String) {
    Text(
        text,
        fontSize = 15.sp,
        fontWeight = FontWeight.SemiBold,
        color = Slate900,
        modifier = Modifier.padding(top = 8.dp)
    )
}

/**
 * Seven bars, one per day.
 *
 * Height is completion, not volume: a day with two blocks both done reads as a good day, which is
 * the correct reading. A day with nothing planned is drawn as an empty track rather than a zero,
 * because rest is not a failure and should not look like one.
 */
@Composable
private fun DayBars(days: List<WeeklyReview.DaySummary>) {
    Card(
        modifier = Modifier.fillMaxWidth().testTag("card_review_days"),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = Slate100)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(16.dp),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.Bottom
        ) {
            days.forEach { day ->
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        if (day.hasPlan) "${(day.completionFraction * 100).roundToInt()}%" else "—",
                        fontSize = 10.sp,
                        color = Slate500
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Box(
                        modifier = Modifier
                            .width(20.dp)
                            .height(72.dp)
                            .clip(RoundedCornerShape(6.dp))
                            .background(Slate200),
                        contentAlignment = Alignment.BottomCenter
                    ) {
                        if (day.hasPlan) {
                            Box(
                                modifier = Modifier
                                    .width(20.dp)
                                    .height((72 * day.completionFraction).dp.coerceAtLeast(4.dp))
                                    .clip(RoundedCornerShape(6.dp))
                                    .background(if (day.completionFraction >= 0.8f) AccentEmerald else AccentIndigo)
                            )
                        }
                    }
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(day.label.take(3), fontSize = 10.sp, color = Slate700)
                }
            }
        }
    }
}

@Composable
private fun CategoryRow(category: WeeklyReview.CategorySummary) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
        colors = CardDefaults.cardColors(containerColor = LightNeutralCard),
        border = androidx.compose.foundation.BorderStroke(1.dp, BorderCrisp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(category.category, fontSize = 14.sp, fontWeight = FontWeight.Medium, color = Slate900)
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    "${category.completed}/${category.planned} done · " +
                        "${category.plannedMinutes / 60}h ${category.plannedMinutes % 60}m planned",
                    fontSize = 12.sp,
                    color = Slate500
                )
            }
            // Only shown when there is actually logged time to compare against: a drift of "-4h"
            // that only means "nobody started a timer" is worse than saying nothing.
            if (category.actualMinutes > 0) {
                val drift = category.driftMinutes
                Text(
                    text = if (drift >= 0) "+${drift}m" else "${drift}m",
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = if (drift > 0) Color(0xFFB45309) else AccentEmerald
                )
            }
        }
    }
}
