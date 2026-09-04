package com.example.ui.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.theme.DarkCharcoal
import com.example.ui.theme.LightNeutralCard
import com.example.ui.theme.LimeChartreuse
import com.example.ui.theme.OnAccentSolid
import com.example.ui.theme.OnLightNeutral
import com.example.ui.theme.OnLimeContainer
import com.example.ui.theme.Slate100
import com.example.ui.theme.Slate500
import com.example.ui.theme.SoftLavender

data class BarChartItem(
    val label: String,
    val percentage: Float, // 0.0 to 1.0
    val actualHours: Float
)

@Composable
fun PillBarChart(
    items: List<BarChartItem>,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(180.dp)
            .padding(horizontal = 16.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.Bottom
    ) {
        items.forEach { item ->
            val animatedHeightFraction by animateFloatAsState(
                // A trace floor keeps an empty day visible as a column, without reading as real progress.
                targetValue = item.percentage.coerceIn(0.03f, 1f),
                animationSpec = tween(durationMillis = 800),
                label = "bar_height"
            )

            // A short bar can't hold its own label, so low values print above the fill instead.
            val labelFitsInside = animatedHeightFraction > 0.22f

            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Bottom,
                modifier = Modifier
                    .fillMaxHeight()
                    .width(36.dp)
            ) {
                // The track needs its own tint: on a near-white card an unfilled column was
                // invisible, so a low-scoring week read as an empty panel rather than a chart.
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .width(28.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(Slate100),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    // Unfilled remainder: carries the label when the bar is too short for it.
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight((1f - animatedHeightFraction).coerceAtLeast(0.001f)),
                        contentAlignment = Alignment.BottomCenter
                    ) {
                        if (!labelFitsInside) {
                            Text(
                                text = "${(item.percentage * 100).toInt()}%",
                                color = Slate500,
                                fontSize = 9.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(bottom = 4.dp)
                            )
                        }
                    }

                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(animatedHeightFraction.coerceAtLeast(0.001f))
                            .clip(RoundedCornerShape(14.dp))
                            .background(LimeChartreuse),
                        contentAlignment = Alignment.TopCenter
                    ) {
                        if (labelFitsInside) {
                            Text(
                                text = "${(item.percentage * 100).toInt()}%",
                                color = OnAccentSolid,
                                fontSize = 9.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(top = 6.dp)
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(8.dp))

                Text(
                    text = item.label,
                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                    color = DarkCharcoal
                )
            }
        }
    }
}

@Composable
fun SmoothWaveLineChart(
    points: List<Float>, // 0f to 100f
    labels: List<String>,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(16.dp)
    ) {
        val lineColor = DarkCharcoal
        val solidFillColor = SoftLavender

        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(130.dp)
        ) {
            if (points.size < 2) return@Canvas

            val width = size.width
            val height = size.height
            val spacing = width / (points.size - 1)

            val maxVal = (points.maxOrNull() ?: 100f).coerceAtLeast(10f)
            val minVal = 0f

            val coordinates = points.mapIndexed { index, value ->
                val x = index * spacing
                val y = height - ((value - minVal) / (maxVal - minVal)) * (height * 0.85f) - (height * 0.08f)
                Offset(x, y)
            }

            val strokePath = Path().apply {
                moveTo(coordinates.first().x, coordinates.first().y)
                for (i in 0 until coordinates.size - 1) {
                    val p0 = coordinates[i]
                    val p1 = coordinates[i + 1]
                    val controlPoint1 = Offset(p0.x + (p1.x - p0.x) / 2, p0.y)
                    val controlPoint2 = Offset(p0.x + (p1.x - p0.x) / 2, p1.y)
                    cubicTo(controlPoint1.x, controlPoint1.y, controlPoint2.x, controlPoint2.y, p1.x, p1.y)
                }
            }

            val fillPath = Path().apply {
                addPath(strokePath)
                lineTo(coordinates.last().x, height)
                lineTo(coordinates.first().x, height)
                close()
            }

            // Solid Pastel Fill (No gradient)
            drawPath(path = fillPath, color = solidFillColor)
            drawPath(
                path = strokePath,
                color = lineColor,
                style = Stroke(width = 3.dp.toPx(), cap = StrokeCap.Round)
            )

            // Draw data dots
            coordinates.forEach { point ->
                drawCircle(
                    color = Color.White,
                    radius = 4.5.dp.toPx(),
                    center = point
                )
                drawCircle(
                    color = lineColor,
                    radius = 3.dp.toPx(),
                    center = point
                )
            }
        }

        Spacer(modifier = Modifier.height(8.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            labels.forEach { label ->
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                    color = DarkCharcoal
                )
            }
        }
    }
}


@Composable
fun PlannedVsActualGauge(
    plannedMinutes: Int,
    actualMinutes: Int,
    modifier: Modifier = Modifier
) {
    val maxMins = kotlin.math.max(plannedMinutes, actualMinutes).coerceAtLeast(60).toFloat()
    val plannedFraction = (plannedMinutes / maxMins).coerceIn(0f, 1f)
    val actualFraction = (actualMinutes / maxMins).coerceIn(0f, 1f)

    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .background(LightNeutralCard)
            .padding(16.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "Planned vs. Actual Focus",
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                color = DarkCharcoal
            )
            val delta = actualMinutes - plannedMinutes
            val deltaText = when {
                plannedMinutes == 0 && actualMinutes == 0 -> "Nothing logged yet"
                delta >= 0 -> "+${delta}m over"
                else -> "${delta}m under"
            }
            Text(
                text = deltaText,
                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                color = if (delta >= 0) OnLimeContainer else DarkCharcoal
            )
        }

        Spacer(modifier = Modifier.height(12.dp))

        // Planned Bar
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "Planned: ${plannedMinutes / 60}h ${plannedMinutes % 60}m",
                style = MaterialTheme.typography.labelSmall,
                color = OnLightNeutral,
                modifier = Modifier.width(110.dp)
            )
            Box(
                modifier = Modifier
                    .weight(1f)
                    .height(10.dp)
                    .clip(RoundedCornerShape(5.dp))
                    .background(Color.White)
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxHeight()
                        .fillMaxWidth(plannedFraction)
                        .clip(RoundedCornerShape(5.dp))
                        .background(SoftLavender)
                )
            }
        }

        Spacer(modifier = Modifier.height(8.dp))

        // Actual Bar
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "Actual: ${actualMinutes / 60}h ${actualMinutes % 60}m",
                style = MaterialTheme.typography.labelSmall,
                color = OnLightNeutral,
                modifier = Modifier.width(110.dp)
            )
            Box(
                modifier = Modifier
                    .weight(1f)
                    .height(10.dp)
                    .clip(RoundedCornerShape(5.dp))
                    .background(Color.White)
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxHeight()
                        .fillMaxWidth(actualFraction)
                        .clip(RoundedCornerShape(5.dp))
                        .background(LimeChartreuse)
                )
            }
        }
    }
}

