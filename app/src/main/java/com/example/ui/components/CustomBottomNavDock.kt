package com.example.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BarChart
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.outlined.BarChart
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.theme.AccentIndigo
import com.example.ui.theme.BorderCrisp
import com.example.ui.theme.Slate100
import com.example.ui.theme.Slate400
import com.example.ui.theme.Slate500
import com.example.ui.theme.Slate700
import com.example.ui.theme.Slate900
import com.example.ui.viewmodel.NavigationTab

@Composable
fun CustomBottomNavDock(
    currentTab: NavigationTab,
    onTabSelected: (NavigationTab) -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        color = Color.White,
        shadowElevation = 4.dp
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
        ) {
            HorizontalDivider(
                thickness = 1.dp,
                color = BorderCrisp
            )

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically
            ) {
                NavBottomBarItem(
                    title = "Today",
                    iconFilled = Icons.Filled.CheckCircle,
                    iconOutlined = Icons.Outlined.CheckCircle,
                    isSelected = currentTab == NavigationTab.TODAY,
                    onClick = { onTabSelected(NavigationTab.TODAY) },
                    testTag = "nav_tab_today",
                    modifier = Modifier.weight(1f)
                )

                NavBottomBarItem(
                    title = "Calendar",
                    iconFilled = Icons.Filled.CalendarMonth,
                    iconOutlined = Icons.Outlined.CalendarMonth,
                    isSelected = currentTab == NavigationTab.CALENDAR,
                    onClick = { onTabSelected(NavigationTab.CALENDAR) },
                    testTag = "nav_tab_calendar",
                    modifier = Modifier.weight(1f)
                )

                NavBottomBarItem(
                    title = "Focus",
                    iconFilled = Icons.Filled.PlayArrow,
                    iconOutlined = Icons.Outlined.PlayArrow,
                    isSelected = currentTab == NavigationTab.FOCUS,
                    onClick = { onTabSelected(NavigationTab.FOCUS) },
                    testTag = "nav_tab_focus",
                    modifier = Modifier.weight(1f)
                )

                NavBottomBarItem(
                    title = "Stats",
                    iconFilled = Icons.Filled.BarChart,
                    iconOutlined = Icons.Outlined.BarChart,
                    isSelected = currentTab == NavigationTab.ANALYTICS,
                    onClick = { onTabSelected(NavigationTab.ANALYTICS) },
                    testTag = "nav_tab_stats",
                    modifier = Modifier.weight(1f)
                )

                NavBottomBarItem(
                    title = "Settings",
                    iconFilled = Icons.Filled.Settings,
                    iconOutlined = Icons.Outlined.Settings,
                    isSelected = currentTab == NavigationTab.SETTINGS,
                    onClick = { onTabSelected(NavigationTab.SETTINGS) },
                    testTag = "nav_tab_settings",
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }
}

@Composable
private fun NavBottomBarItem(
    title: String,
    iconFilled: ImageVector,
    iconOutlined: ImageVector,
    isSelected: Boolean,
    onClick: () -> Unit,
    testTag: String,
    modifier: Modifier = Modifier
) {
    val interactionSource = remember { MutableInteractionSource() }

    Column(
        modifier = modifier
            .testTag(testTag)
            .clip(RoundedCornerShape(12.dp))
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick
            )
            .height(52.dp)
            .padding(horizontal = 4.dp, vertical = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Box(
            modifier = Modifier
                .size(width = 44.dp, height = 26.dp)
                .clip(RoundedCornerShape(13.dp))
                .background(if (isSelected) Slate900 else Color.Transparent),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = if (isSelected) iconFilled else iconOutlined,
                contentDescription = title,
                tint = if (isSelected) Color.White else Slate400,
                modifier = Modifier.size(18.dp)
            )
        }

        Text(
            text = title,
            style = MaterialTheme.typography.labelSmall.copy(
                fontSize = 11.sp,
                fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal
            ),
            color = if (isSelected) Slate900 else Slate500,
            maxLines = 1
        )
    }
}
