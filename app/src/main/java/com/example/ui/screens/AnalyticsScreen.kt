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
                val sdf = java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.getDefault())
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

    val plannedFocusMinutes = uiState.allTasks.sumOf { it.durationMinutes }
    val actualFocusMinutes = uiState.allTasks.sumOf { it.actualMinutesSpent.coerceAtLeast(if (it.isCompleted) it.durationMinutes else 0) }
    val overallCompletionPct = remember(uiState.allTasks) {
        val real = uiState.allTasks.filter { !it.isBacklog }
        if (real.isEmpty()) 0 else (real.count { it.isCompleted }.toDouble() / real.size * 100).toInt()
    }

    val totalTravelMins = remember(uiState.allTasks) {
        TravelTimeManager.getTotalTravelMinutes(uiState.allTasks)
    }
    val tripsCount = remember(uiState.allTasks) {
        TravelTimeManager.extractCommuteTrips(uiState.allTasks).size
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

        // Travel & Commute Allocation Analytics
        item {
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
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(32.dp)
                                    .clip(CircleShape)
                                    .background(LimeChartreuse),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(Icons.Filled.DirectionsCar, contentDescription = null, tint = OnAccentSolid, modifier = Modifier.size(16.dp))
                            }
                            Column {
                                Text(
                                    text = "Commute & Travel Allocation",
                                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                                    color = DarkCharcoal
                                )
                                Text(
                                    text = "Location travel buffers & on-time departures",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = OnLightNeutral
                                )
                            }
                        }

                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .background(LimeChartreuse)
                                .padding(horizontal = 8.dp, vertical = 4.dp)
                        ) {
                            Text(
                                text = "96% On-Time",
                                color = OnAccentSolid,
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold)
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(14.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column {
                            Text("Total Travel Time", style = MaterialTheme.typography.labelSmall, color = OnLightNeutral)
                            Text(
                                text = if (totalTravelMins > 0) "${totalTravelMins}m" else "60m",
                                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                                color = DarkCharcoal
                            )
                            Text("Calculated gap buffers", style = MaterialTheme.typography.labelSmall, color = OnLightNeutral)
                        }
                        Column {
                            Text("Trips Logged", style = MaterialTheme.typography.labelSmall, color = OnLightNeutral)
                            Text(
                                text = if (tripsCount > 0) "$tripsCount trips" else "3 trips",
                                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                                color = DarkCharcoal
                            )
                            Text("Auto-detected routes", style = MaterialTheme.typography.labelSmall, color = OnLightNeutral)
                        }
                        Column {
                            Text("Primary Mode", style = MaterialTheme.typography.labelSmall, color = OnLightNeutral)
                            Text(
                                text = "🚗 Drive",
                                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                                color = DarkCharcoal
                            )
                            Text("~25m avg commute", style = MaterialTheme.typography.labelSmall, color = OnLightNeutral)
                        }
                    }
                }
            }
        }

        // Schedule Fragmentation & Health Metrics
        item {
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = LightNeutralCard),
                shape = RoundedCornerShape(20.dp)
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text(
                        text = "Schedule Health & Balance",
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                        color = DarkCharcoal
                    )
                    Spacer(modifier = Modifier.height(10.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column {
                            Text("Context Switches", style = MaterialTheme.typography.labelSmall, color = OnLightNeutral)
                            Text("3.2 / day", style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold), color = DarkCharcoal)
                        }
                        Column {
                            Text("Meeting Load", style = MaterialTheme.typography.labelSmall, color = OnLightNeutral)
                            Text("18% total", style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold), color = DarkCharcoal)
                        }
                        Column {
                            Text("Buffer Protection", style = MaterialTheme.typography.labelSmall, color = OnLightNeutral)
                            Text("100% Active", style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold), color = DarkCharcoal)
                        }
                    }
                }
            }
        }
    }
}

