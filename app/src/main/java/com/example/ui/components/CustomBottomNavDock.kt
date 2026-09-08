package com.example.ui.components

import androidx.compose.foundation.LocalIndication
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.QueryStats
import androidx.compose.material.icons.outlined.Settings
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
import com.example.ui.mascot.TimmyPortrait
import com.example.R
import com.example.ui.theme.AccentIndigo
import com.example.ui.theme.Slate400
import com.example.ui.theme.Slate900
import com.example.ui.viewmodel.NavigationTab

/**
 * Floating pill bottom nav. Timmy owns the center slot as his own full-color portrait --
 * every other tab is a plain outline icon, so his icon reads as the one splash of character.
 */
@Composable
fun CustomBottomNavDock(
    currentTab: NavigationTab,
    onTabSelected: (NavigationTab) -> Unit,
    /** What the user calls their companion -- the centre tab is named after him. */
    companionName: String = "Timmy",
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(horizontal = 20.dp, vertical = 14.dp)
    ) {
        Surface(
            modifier = Modifier.fillMaxWidth(),
            color = Slate900,
            shape = RoundedCornerShape(32.dp),
            shadowElevation = 14.dp
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 10.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically
            ) {
                NavIconItem(
                    title = "Today",
                    icon = Icons.Outlined.CheckCircle,
                    isSelected = currentTab == NavigationTab.TODAY,
                    onClick = { onTabSelected(NavigationTab.TODAY) },
                    testTag = "nav_tab_today"
                )
                NavIconItem(
                    title = "Calendar",
                    icon = Icons.Outlined.CalendarMonth,
                    isSelected = currentTab == NavigationTab.CALENDAR,
                    onClick = { onTabSelected(NavigationTab.CALENDAR) },
                    testTag = "nav_tab_calendar"
                )
                NavTimmyItem(
                    isSelected = currentTab == NavigationTab.TIMMY,
                    onClick = { onTabSelected(NavigationTab.TIMMY) },
                    companionName = companionName
                )
                NavIconItem(
                    title = "Stats",
                    icon = Icons.Outlined.QueryStats,
                    isSelected = currentTab == NavigationTab.ANALYTICS,
                    onClick = { onTabSelected(NavigationTab.ANALYTICS) },
                    testTag = "nav_tab_stats"
                )
                NavIconItem(
                    title = "Settings",
                    icon = Icons.Outlined.Settings,
                    isSelected = currentTab == NavigationTab.SETTINGS,
                    onClick = { onTabSelected(NavigationTab.SETTINGS) },
                    testTag = "nav_tab_settings"
                )
            }
        }
    }
}

@Composable
private fun NavIconItem(
    title: String,
    icon: ImageVector,
    isSelected: Boolean,
    onClick: () -> Unit,
    testTag: String
) {
    val interactionSource = remember { MutableInteractionSource() }
    Column(
        modifier = Modifier
            .testTag(testTag)
            .clip(RoundedCornerShape(100.dp))
            .clickable(
                interactionSource = interactionSource,
                indication = LocalIndication.current,
                onClick = onClick
            )
            .then(
                if (isSelected) Modifier.background(AccentIndigo, RoundedCornerShape(100.dp)) else Modifier
            )
            .padding(horizontal = 16.dp, vertical = 10.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        // The label was sitting on the icon and against the bottom of the pill at 2.dp.
        verticalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = title,
            tint = if (isSelected) Color.White else Slate400,
            modifier = Modifier.height(19.dp)
        )
        if (isSelected) {
            Text(
                text = title,
                style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp, fontWeight = FontWeight.Bold),
                color = Color.White,
                maxLines = 1
            )
        }
    }
}

@Composable
private fun NavTimmyItem(
    isSelected: Boolean,
    onClick: () -> Unit,
    companionName: String
) {
    val interactionSource = remember { MutableInteractionSource() }
    Column(
        modifier = Modifier
            .testTag("nav_tab_timmy")
            .clip(RoundedCornerShape(100.dp))
            .clickable(
                interactionSource = interactionSource,
                indication = LocalIndication.current,
                onClick = onClick
            )
            .then(
                if (isSelected) Modifier.background(AccentIndigo, RoundedCornerShape(100.dp)) else Modifier
            )
            .padding(horizontal = 12.dp, vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        // No plate behind him: the full body needed one to read against the dark dock, but
        // a head crop carries its own silhouette and sits like the other icons.
        TimmyPortrait(
            drawableRes = R.drawable.timmy_head,
            size = 30.dp,
            breathing = false
        )
        if (isSelected) {
            Text(
                text = companionName,
                style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp, fontWeight = FontWeight.Bold),
                color = Color.White,
                maxLines = 1
            )
        }
    }
}
