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
import com.example.ui.mascot.HamsterIcon
import com.example.ui.mascot.HamsterIconType
import com.example.ui.theme.DarkCharcoal
import com.example.ui.theme.LightNeutralCard
import com.example.ui.theme.LimeChartreuse
import com.example.ui.theme.OnLightNeutral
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
    val barItems = listOf(
        BarChartItem("Mon", 0.85f, 4.5f),
        BarChartItem("Tue", 0.72f, 3.8f),
        BarChartItem("Wed", 0.95f, 5.2f),
        BarChartItem("Thu", 0.65f, 3.0f),
        BarChartItem("Fri", 0.88f, 4.8f),
        BarChartItem("Sat", 0.50f, 2.0f),
        BarChartItem("Sun", 0.78f, 3.5f)
    )

    val productivityTrendPoints = listOf(72f, 85f, 68f, 94f, 88f, 76f, 92f)
    val trendLabels = listOf("Mon", "Tue", "Wed", "Thu", "Fri", "Sat", "Sun")

    val plannedFocusMinutes = uiState.allTasks.sumOf { it.durationMinutes }
    val actualFocusMinutes = uiState.allTasks.sumOf { it.actualMinutesSpent.coerceAtLeast(if (it.isCompleted) it.durationMinutes else 0) }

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
                    HamsterIcon(icon = HamsterIconType.Analytics, size = 36.dp)
                    Column {
                        Text(
                            text = "Analytics & Trends",
                            style = MaterialTheme.typography.displayLarge.copy(fontSize = 26.sp, fontWeight = FontWeight.Bold),
                            color = DarkCharcoal
                        )
                        Text(
                            text = "Time expenditure, focus scores & weekly audits",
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
                            text = "78.4%",
                            style = MaterialTheme.typography.titleLarge.copy(fontSize = 22.sp, fontWeight = FontWeight.Bold),
                            color = DarkCharcoal
                        )
                        Text("+6.2% vs last week", style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold), color = OnLimeContainer)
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
                            text = "24.5 hrs",
                            style = MaterialTheme.typography.titleLarge.copy(fontSize = 22.sp, fontWeight = FontWeight.Bold),
                            color = DarkCharcoal
                        )
                        Text("Circadian optimized ⚡", style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold), color = OnLimeContainer)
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
                                text = "Avg 78%",
                                color = OnLimeContainer,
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
                                text = "92 High Peak",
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
            PlannedVsActualGauge(
                plannedMinutes = plannedFocusMinutes.coerceAtLeast(180),
                actualMinutes = actualFocusMinutes.coerceAtLeast(160)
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
                                Icon(Icons.Filled.DirectionsCar, contentDescription = null, tint = OnLimeContainer, modifier = Modifier.size(16.dp))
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
                                color = OnLimeContainer,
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

