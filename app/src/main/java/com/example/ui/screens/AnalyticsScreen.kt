package com.example.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.material.icons.automirrored.filled.ArrowForward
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
import androidx.compose.material.icons.filled.FileDownload
import androidx.compose.material.icons.filled.TrendingUp
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.layout.heightIn
import com.example.domain.engine.TravelTimeManager
import com.example.ui.components.BarChartItem
import com.example.ui.components.PillBarChart
import com.example.ui.components.PlannedVsActualGauge
import com.example.ui.components.SmoothWaveLineChart
import com.example.R
import com.example.ui.theme.DarkCharcoal
import com.example.ui.theme.LightNeutralCard
import com.example.ui.theme.LimeChartreuse
import com.example.ui.theme.OnLightNeutral
import com.example.ui.theme.OnAccentSolid
import com.example.ui.theme.OnLimeContainer
import com.example.ui.theme.SoftLavender
import com.example.ui.viewmodel.PlannerUiState
import com.example.ui.viewmodel.PlannerViewModel

@Composable
fun AnalyticsScreen(
    uiState: PlannerUiState,
    viewModel: PlannerViewModel,
    modifier: Modifier = Modifier
) {
    // Real last-7-days data, grouped from the actual task log (no mock numbers).
    val last7Days = remember(uiState.allTasks) {
        (6 downTo 0).map { offset -> com.example.data.repository.SampleDataProvider.getDateOffset(-offset) }
    }
    val dayLabels = remember(last7Days) {
        last7Days.map { dateStr ->
            try {
                val sdf = java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US)
                val date = sdf.parse(dateStr) ?: java.util.Date()
                java.text.SimpleDateFormat("EEE", java.util.Locale.getDefault()).format(date).take(3)
            } catch (e: Exception) { "?" }
        }
    }
    val barItems = remember(uiState.allTasks, last7Days) {
        last7Days.mapIndexed { i, dateStr ->
            val dayTasks = uiState.allTasks.filter { it.dateString == dateStr && !it.isBacklog }
            val completion = if (dayTasks.isEmpty()) 0f else dayTasks.count { it.isCompleted }.toFloat() / dayTasks.size
            val hours = dayTasks.filter { it.isCompleted }.sumOf { it.actualMinutesSpent.coerceAtLeast(it.durationMinutes) } / 60f
            BarChartItem(dayLabels[i], completion, hours)
        }
    }
    val productivityTrendPoints = remember(barItems) { barItems.map { it.percentage * 100f } }
    val trendLabels = dayLabels
    val avgCompletionPct = remember(barItems) {
        if (barItems.isEmpty()) 0 else (barItems.sumOf { it.percentage.toDouble() } / barItems.size * 100).toInt()
    }
    val peakDayPct = remember(barItems) { ((barItems.maxOfOrNull { it.percentage } ?: 0f) * 100).toInt() }

    // Every figure on this screen covers the same seven days as the chart above it.
    //
    // These used to sum `allTasks` -- the entire history, growing forever. After a month of use
    // "Planned vs. Actual Focus" read in the hundreds of hours against a bar chart of one week,
    // so the two halves of the screen described different things and the gauge was permanently
    // pinned. A week is what the rest of the screen means by "recently".
    val windowTasks = remember(uiState.allTasks, last7Days) {
        val window = last7Days.toSet()
        uiState.allTasks.filter { !it.isBacklog && it.dateString in window }
    }

    val plannedFocusMinutes = remember(windowTasks) { windowTasks.sumOf { it.durationMinutes } }
    val actualFocusMinutes = remember(windowTasks) {
        // Only minutes genuinely logged against a block count as actual effort. A block that a
        // finished day settled on its own carries none, so time passing cannot inflate this.
        windowTasks.sumOf { it.actualMinutesSpent }
    }
    val overallCompletionPct = remember(windowTasks) {
        if (windowTasks.isEmpty()) 0
        else (windowTasks.count { it.isCompleted }.toDouble() / windowTasks.size * 100).toInt()
    }

    val commuteTrips = remember(windowTasks) { TravelTimeManager.extractCommuteTrips(windowTasks) }
    val totalTravelMins = remember(commuteTrips) { commuteTrips.sumOf { it.travelTimeMinutes } }
    val tripsCount = commuteTrips.size
    val averageTripMins = remember(commuteTrips) {
        if (commuteTrips.isEmpty()) 0 else totalTravelMins / commuteTrips.size
    }
    val dominantMode = remember(commuteTrips) {
        commuteTrips.groupingBy { it.travelMode }.eachCount().maxByOrNull { it.value }?.key
    }
    val measuredTripCount = remember(commuteTrips) { commuteTrips.count { it.isGeocoded } }

    // Schedule health, computed rather than asserted.
    val contextSwitchesPerDay = remember(windowTasks, last7Days) {
        val daysWithWork = windowTasks.map { it.dateString }.distinct().size
        if (daysWithWork == 0) 0f
        else windowTasks.map { it.category }.let { _ ->
            windowTasks.groupBy { it.dateString }.values.sumOf { day ->
                day.sortedBy { it.startTimeMinutes }
                    .zipWithNext()
                    .count { (a, b) -> a.category != b.category }
            }.toFloat() / daysWithWork
        }
    }
    val meetingLoadPct = remember(windowTasks) {
        val total = windowTasks.sumOf { it.durationMinutes }
        if (total == 0) 0 else windowTasks.filter { it.isMeeting }.sumOf { it.durationMinutes } * 100 / total
    }
    val bufferedSharePct = remember(windowTasks) {
        val moves = windowTasks.filter { it.location.isNotBlank() }
        if (moves.isEmpty()) 100 else moves.count { it.travelTimeMinutes > 0 } * 100 / moves.size
    }

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding(),
        contentPadding = PaddingValues(bottom = 120.dp, start = 20.dp, end = 20.dp, top = 12.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // Top Header
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    modifier = Modifier.weight(1f),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    androidx.compose.foundation.Image(
                        painter = androidx.compose.ui.res.painterResource(id = R.drawable.icon_harmony_badge),
                        contentDescription = null,
                        modifier = Modifier.size(36.dp)
                    )
                    // A short title keeps this on one line; at 26sp anything longer wrapped and
                    // collided with the export button.
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Analytics",
                            style = MaterialTheme.typography.displayLarge.copy(fontSize = 26.sp, fontWeight = FontWeight.Bold),
                            color = DarkCharcoal
                        )
                        Text(
                            text = "Focus scores & weekly audits",
                            style = MaterialTheme.typography.bodyMedium,
                            color = OnLightNeutral
                        )
                    }
                }

                Button(
                    onClick = { viewModel.triggerExportCsv() },
                    colors = ButtonDefaults.buttonColors(containerColor = DarkCharcoal, contentColor = Color.White),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("btn_export_csv_modal")
                ) {
                    Icon(Icons.Filled.FileDownload, contentDescription = "CSV", modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Export CSV", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                }
            }
        }

        // The weekly review, and what the app has learned about your estimates. Both live here
        // rather than on Today: they are things you look at deliberately, not glance at.
        item {
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { viewModel.openWeeklyReview() }
                    .testTag("card_open_weekly_review"),
                colors = CardDefaults.cardColors(containerColor = LightNeutralCard),
                shape = RoundedCornerShape(18.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            "Your week",
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            "Where the last seven days went, and what kept slipping.",
                            fontSize = 12.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Icon(
                        Icons.AutoMirrored.Filled.ArrowForward,
                        contentDescription = null,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
        }

        if (uiState.durationInsights.isNotEmpty()) {
            item {
                Card(
                    modifier = Modifier.fillMaxWidth().testTag("card_duration_insights"),
                    colors = CardDefaults.cardColors(containerColor = LightNeutralCard),
                    shape = RoundedCornerShape(18.dp)
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Text(
                            "What things actually take",
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            "Measured from blocks you finished and logged time against — not a guess.",
                            fontSize = 12.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        uiState.durationInsights.take(4).forEach { insight ->
                            Spacer(modifier = Modifier.height(10.dp))
                            Text(
                                insight.describe(),
                                fontSize = 13.sp,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                "${insight.medianPlannedMinutes}m planned · ${insight.medianActualMinutes}m actual · ${insight.sampleCount} blocks",
                                fontSize = 11.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        }

        // Highlight Summary Cards Row
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Card(
                    modifier = Modifier.weight(1f),
                    colors = CardDefaults.cardColors(containerColor = LightNeutralCard),
                    shape = RoundedCornerShape(18.dp)
                ) {
                    Column(modifier = Modifier.padding(14.dp)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(Icons.Filled.TrendingUp, contentDescription = null, tint = DarkCharcoal, modifier = Modifier.size(16.dp))
                            Text("Completion Rate", style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold), color = DarkCharcoal)
                        }
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = "$overallCompletionPct%",
                            style = MaterialTheme.typography.titleLarge.copy(fontSize = 22.sp, fontWeight = FontWeight.Bold),
                            color = DarkCharcoal
                        )
                        Text("Harmony today: ${uiState.harmony.total}%", style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold), color = OnLimeContainer)
                    }
                }

                Card(
                    modifier = Modifier.weight(1f),
                    colors = CardDefaults.cardColors(containerColor = LightNeutralCard),
                    shape = RoundedCornerShape(18.dp)
                ) {
                    Column(modifier = Modifier.padding(14.dp)) {
                        Text("Deep Focus Hours", style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold), color = DarkCharcoal)
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = "${"%.1f".format(actualFocusMinutes / 60f)} hrs",
                            style = MaterialTheme.typography.titleLarge.copy(fontSize = 22.sp, fontWeight = FontWeight.Bold),
                            color = DarkCharcoal
                        )
                        Text("🌻 ${uiState.mascotProfile.seedsAvailable} seeds banked", style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold), color = OnLimeContainer)
                    }
                }
            }
        }

        // Weekly Focus Hours Pill Bar Chart
        item {
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = LightNeutralCard),
                shape = RoundedCornerShape(22.dp)
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column {
                            Text(
                                text = "Weekly Task Completion",
                                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                                color = DarkCharcoal
                            )
                            Text(
                                text = "Daily percentage completion breakdown",
                                style = MaterialTheme.typography.labelSmall,
                                color = OnLightNeutral
                            )
                        }

                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(10.dp))
                                .background(LimeChartreuse)
                                .padding(horizontal = 8.dp, vertical = 4.dp)
                        ) {
                            Text(
                                text = "Avg $avgCompletionPct%",
                                color = OnAccentSolid,
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold)
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(12.dp))

                    PillBarChart(items = barItems)
                }
            }
        }

        // Productivity Trend Smooth Cubic Wave Chart
        item {
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = LightNeutralCard),
                shape = RoundedCornerShape(22.dp)
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column {
                            Text(
                                text = "Productivity Score Trend",
                                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                                color = DarkCharcoal
                            )
                            Text(
                                text = "Focus density & flow efficiency curve",
                                style = MaterialTheme.typography.labelSmall,
                                color = OnLightNeutral
                            )
                        }

                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(10.dp))
                                .background(SoftLavender)
                                .padding(horizontal = 8.dp, vertical = 4.dp)
                        ) {
                            Text(
                                text = "$peakDayPct High Peak",
                                color = DarkCharcoal,
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold)
                            )
                        }
                    }

                    SmoothWaveLineChart(
                        points = productivityTrendPoints,
                        labels = trendLabels
                    )
                }
            }
        }

        // Planned vs Actual Comparison Gauge
        item {
            // The real figures, whatever they are. These were floored at 180 and 160 minutes,
            // so a day with nothing scheduled and nothing logged reported 2h 40m of focus
            // against a 3h plan -- neither of which had happened.
            PlannedVsActualGauge(
                plannedMinutes = plannedFocusMinutes,
                actualMinutes = actualFocusMinutes
            )
        }

        // Travel & Commute Allocation
        //
        // Every number here used to fall back to an invented one when there was nothing to show:
        // "60m" of travel, "3 trips", "96% On-Time", "~25m avg commute". None of it was measured,
        // and the on-time figure was not even derived from anything -- there is no arrival log to
        // derive it from. A week with no journeys now says so.
        item {
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = LightNeutralCard),
                shape = RoundedCornerShape(20.dp)
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(32.dp)
                                .clip(CircleShape)
                                .background(LimeChartreuse),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                Icons.Filled.DirectionsCar,
                                contentDescription = null,
                                tint = OnAccentSolid,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Travel time",
                                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                                color = DarkCharcoal
                            )
                            Text(
                                text = "Journeys between your blocks, last 7 days",
                                style = MaterialTheme.typography.labelSmall,
                                color = OnLightNeutral
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(16.dp))

                    if (tripsCount == 0) {
                        Text(
                            text = "No journeys this week. Add a location to a block and Timely " +
                                "measures the route, then holds the time open to get there.",
                            style = MaterialTheme.typography.bodySmall,
                            color = OnLightNeutral
                        )
                    } else {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            MetricCell(
                                label = "Total",
                                value = formatSpan(totalTravelMins),
                                supporting = "held open in your day",
                                modifier = Modifier.weight(1f)
                            )
                            MetricCell(
                                label = "Journeys",
                                value = "$tripsCount",
                                supporting = if (measuredTripCount == tripsCount) "all measured"
                                    else "$measuredTripCount measured by route",
                                modifier = Modifier.weight(1f)
                            )
                            MetricCell(
                                label = "Typical",
                                value = "${averageTripMins}m",
                                supporting = dominantMode?.let {
                                    "${TravelTimeManager.getTravelModeEmoji(it)} ${TravelTimeManager.getTravelModeLabel(it)}"
                                } ?: "per journey",
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }
            }
        }

        // Schedule health.
        //
        // "3.2 / day", "18% total" and "100% Active" were hardcoded strings that never moved
        // whatever the user did. Each is now derived from the same seven days as everything else.
        item {
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = LightNeutralCard),
                shape = RoundedCornerShape(20.dp)
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text(
                        text = "Schedule health",
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                        color = DarkCharcoal
                    )
                    Spacer(modifier = Modifier.height(14.dp))

                    if (windowTasks.isEmpty()) {
                        Text(
                            text = "Nothing scheduled in the last 7 days yet.",
                            style = MaterialTheme.typography.bodySmall,
                            color = OnLightNeutral
                        )
                    } else {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            MetricCell(
                                label = "Context switches",
                                value = String.format(java.util.Locale.getDefault(), "%.1f", contextSwitchesPerDay),
                                supporting = "per day",
                                modifier = Modifier.weight(1f)
                            )
                            MetricCell(
                                label = "Meetings",
                                value = "$meetingLoadPct%",
                                supporting = "of planned time",
                                modifier = Modifier.weight(1f)
                            )
                            MetricCell(
                                label = "Travel covered",
                                value = "$bufferedSharePct%",
                                supporting = "of blocks with a place",
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }
            }
        }
    }
}

/**
 * One figure with its label and a line of context.
 *
 * The three-column rows on this screen were laid out with `SpaceBetween` and no width constraint,
 * so a long value pushed its neighbours out of the card. Equal weights and wrapping labels keep
 * every cell inside the card whatever the numbers do.
 */
@Composable
private fun MetricCell(
    label: String,
    value: String,
    supporting: String,
    modifier: Modifier = Modifier
) {
    Column(modifier = modifier) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = OnLightNeutral,
            maxLines = 2
        )
        Spacer(modifier = Modifier.height(2.dp))
        Text(
            text = value,
            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
            color = DarkCharcoal,
            maxLines = 1
        )
        Text(
            text = supporting,
            style = MaterialTheme.typography.labelSmall,
            color = OnLightNeutral,
            maxLines = 2
        )
    }
}

/** "1h 20m", or "45m" when there is no hour to show. */
private fun formatSpan(minutes: Int): String =
    if (minutes >= 60) "${minutes / 60}h ${minutes % 60}m" else "${minutes}m"
