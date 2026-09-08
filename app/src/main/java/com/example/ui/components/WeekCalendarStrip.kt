package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.Card
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import com.example.ui.theme.AccentEmerald
import com.example.ui.theme.BorderCrisp
import com.example.ui.theme.Slate100
import com.example.ui.theme.Slate200
import com.example.ui.theme.Slate400
import com.example.ui.theme.Slate500
import com.example.ui.theme.Slate700
import com.example.ui.theme.Slate900
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale

@Composable
fun WeekCalendarStrip(
    selectedDate: String,
    onDateSelected: (String) -> Unit,
    completedDates: Set<String> = emptySet(),
    modifier: Modifier = Modifier
) {
    val sdfDate = SimpleDateFormat("yyyy-MM-dd", Locale.US)
    val todayString = sdfDate.format(Calendar.getInstance().time)

    // The week containing the *selected* date, not always the current one.
    //
    // This was pinned to today's week, so there was no way to reach last Thursday or next Monday
    // at all: tapping around the strip could only ever land inside these seven days. Anchoring on
    // the selection, with arrows to step a week either way, makes the whole calendar reachable.
    val daysOfWeek = remember(selectedDate) {
        val cursor = Calendar.getInstance().apply {
            firstDayOfWeek = Calendar.MONDAY
            time = runCatching { sdfDate.parse(selectedDate) }.getOrNull() ?: time
            set(Calendar.DAY_OF_WEEK, Calendar.MONDAY)
        }
        val sdfDayName = SimpleDateFormat("EEE", Locale.getDefault()) // Mon, Tue, Wed...
        val sdfDayNum = SimpleDateFormat("d", Locale.getDefault())
        (0 until 7).map {
            val dateObj = cursor.time
            val dateStr = sdfDate.format(dateObj)
            val info = DayInfo(dateStr, sdfDayName.format(dateObj), sdfDayNum.format(dateObj), dateStr == todayString)
            cursor.add(Calendar.DAY_OF_YEAR, 1)
            info
        }
    }

    val shiftWeek: (Int) -> Unit = { weeks ->
        val cursor = Calendar.getInstance().apply {
            time = runCatching { sdfDate.parse(selectedDate) }.getOrNull() ?: time
            add(Calendar.DAY_OF_YEAR, weeks * 7)
        }
        onDateSelected(sdfDate.format(cursor.time))
    }

    Card(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 6.dp)
            .testTag("week_calendar_strip"),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, BorderCrisp),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 2.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(
                onClick = { shiftWeek(-1) },
                modifier = Modifier
                    .size(32.dp)
                    .testTag("btn_week_previous")
            ) {
                Icon(
                    Icons.AutoMirrored.Filled.KeyboardArrowLeft,
                    contentDescription = "Previous week",
                    tint = Slate500,
                    modifier = Modifier.size(20.dp)
                )
            }

            daysOfWeek.forEach { day ->
                val isSelected = day.dateString == selectedDate
                val isCompleted = completedDates.contains(day.dateString)
                val interactionSource = remember { MutableInteractionSource() }

                val containerBg = when {
                    isSelected -> Slate900
                    day.isToday -> Slate100
                    else -> Color.Transparent
                }

                val borderModifier = if (isSelected) {
                    Modifier.border(1.dp, Slate900, RoundedCornerShape(12.dp))
                } else if (day.isToday) {
                    Modifier.border(1.dp, BorderCrisp, RoundedCornerShape(12.dp))
                } else {
                    Modifier
                }

                Column(
                    modifier = Modifier
                        .clip(RoundedCornerShape(12.dp))
                        .then(borderModifier)
                        .background(containerBg)
                        .clickable(
                            interactionSource = interactionSource,
                            indication = null
                        ) { onDateSelected(day.dateString) }
                        .padding(horizontal = 8.dp, vertical = 8.dp)
                        .testTag("day_selector_${day.dateString}"),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    // Day of week abbreviation (Mon, Tue, etc.)
                    Text(
                        text = day.dayName,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = when {
                            isSelected -> Color(0xFFCBD5E1)
                            day.isToday -> Slate700
                            else -> Slate400
                        }
                    )

                    Spacer(modifier = Modifier.height(3.dp))

                    // Day Number
                    Text(
                        text = day.dayNumber,
                        fontSize = 15.sp,
                        fontWeight = if (isSelected || day.isToday) FontWeight.Bold else FontWeight.Medium,
                        color = when {
                            isSelected -> Color.White
                            day.isToday -> Slate900
                            else -> Slate700
                        }
                    )

                    Spacer(modifier = Modifier.height(4.dp))

                    // Completion or Today Dot Indicator
                    Box(
                        modifier = Modifier
                            .size(5.dp)
                            .clip(CircleShape)
                            .background(
                                when {
                                    isCompleted -> AccentEmerald
                                    isSelected -> Color.White.copy(alpha = 0.8f)
                                    day.isToday -> Slate400
                                    else -> Color.Transparent
                                }
                            )
                    )
                }
            }

            IconButton(
                onClick = { shiftWeek(1) },
                modifier = Modifier
                    .size(32.dp)
                    .testTag("btn_week_next")
            ) {
                Icon(
                    Icons.AutoMirrored.Filled.KeyboardArrowRight,
                    contentDescription = "Next week",
                    tint = Slate500,
                    modifier = Modifier.size(20.dp)
                )
            }
        }
    }
}

private data class DayInfo(
    val dateString: String,
    val dayName: String,
    val dayNumber: String,
    val isToday: Boolean
)
