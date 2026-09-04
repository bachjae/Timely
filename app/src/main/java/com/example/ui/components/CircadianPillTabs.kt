package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.FormatListBulleted
import androidx.compose.material.icons.filled.Repeat
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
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
import com.example.ui.theme.BorderCrisp
import com.example.ui.theme.Slate100
import com.example.ui.theme.Slate200
import com.example.ui.theme.Slate400
import com.example.ui.theme.Slate500
import com.example.ui.theme.Slate700
import com.example.ui.theme.Slate900

@Composable
fun CircadianPillTabs(
    selectedFilter: String,
    onFilterSelected: (String) -> Unit,
    inProgressCount: Int = 0,
    inReviewCount: Int = 0,
    completedCount: Int = 0,
    allCount: Int = 0,
    backlogCount: Int = 0,
    habitCount: Int = 0,
    onBacklogClick: () -> Unit = {},
    onHabitsClick: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    // Three status chips, sized to fit without scrolling. The old row also carried
    // Morning/Afternoon/Evening, which say little on a single day the list already
    // shows in time order -- the Calendar tab is where the day is read by hour.
    val filters = listOf(
        "ALL" to "All ($allCount)",
        "IN_PROGRESS" to "To do ($inProgressCount)",
        "COMPLETED" to "Done ($completedCount)"
    )

    Row(
        modifier = modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        filters.forEach { (key, label) ->
            val isSelected = selectedFilter == key

            Surface(
                shape = RoundedCornerShape(10.dp),
                color = if (isSelected) Slate900 else Slate100,
                border = BorderStroke(1.dp, if (isSelected) Slate900 else BorderCrisp),
                modifier = Modifier
                    .clip(RoundedCornerShape(10.dp))
                    .clickable { onFilterSelected(key) }
                    .testTag("filter_pill_$key")
            ) {
                Text(
                    text = label,
                    color = if (isSelected) Color.White else Slate700,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                    style = MaterialTheme.typography.labelMedium.copy(
                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                        fontSize = 12.sp
                    )
                )
            }
        }

        Box(
            modifier = Modifier
                .padding(horizontal = 2.dp)
                .size(width = 1.dp, height = 22.dp)
                .background(Slate200)
        )

        UtilityChip(
            label = "$backlogCount",
            contentDescription = "Backlog, $backlogCount items",
            icon = Icons.AutoMirrored.Filled.FormatListBulleted,
            onClick = onBacklogClick,
            testTag = "btn_toggle_backlog_dock"
        )

        // The bottom nav is full at five tabs, so habits hangs off Today.
        UtilityChip(
            label = "$habitCount",
            contentDescription = "Habits, $habitCount",
            icon = Icons.Filled.Repeat,
            onClick = onHabitsClick,
            testTag = "btn_open_habits"
        )
    }
}

@Composable
private fun UtilityChip(
    label: String,
    contentDescription: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    onClick: () -> Unit,
    testTag: String
) {
    Surface(
        modifier = Modifier
            .clip(RoundedCornerShape(10.dp))
            .clickable(onClick = onClick)
            .testTag(testTag),
        shape = RoundedCornerShape(10.dp),
        color = Slate100,
        border = BorderStroke(1.dp, BorderCrisp)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Icon(icon, contentDescription = contentDescription, tint = Slate700, modifier = Modifier.size(15.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold, fontSize = 12.sp),
                color = Slate900,
                maxLines = 1
            )
        }
    }
}
