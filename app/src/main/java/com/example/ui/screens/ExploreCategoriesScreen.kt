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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.DirectionsWalk
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FitnessCenter
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.LocalFireDepartment
import androidx.compose.material.icons.filled.MenuBook
import androidx.compose.material.icons.filled.SelfImprovement
import androidx.compose.material.icons.filled.Work
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.layout.heightIn
import com.example.data.repository.SampleDataProvider
import com.example.domain.gamification.HamsterMood
import com.example.ui.mascot.TimmyArt
import com.example.ui.mascot.TimmyPortrait
import com.example.ui.theme.DarkCharcoal
import com.example.ui.theme.LightNeutralCard
import com.example.ui.theme.LimeChartreuse
import com.example.ui.theme.OnLightNeutral
import com.example.ui.theme.OnAccentSolid
import com.example.ui.theme.OnLimeContainer
import com.example.ui.theme.SoftLavender
import com.example.ui.viewmodel.PlannerUiState
import com.example.ui.viewmodel.NavigationTab
import com.example.ui.viewmodel.PlannerViewModel

data class CategoryItem(
    val name: String,
    val icon: ImageVector,
    val color: Color,
    val activeTasksCount: Int
)

@Composable
fun ExploreCategoriesScreen(
    uiState: PlannerUiState,
    viewModel: PlannerViewModel,
    modifier: Modifier = Modifier
) {
    val categories = listOf(
        CategoryItem("Essential", Icons.Filled.CalendarMonth, DarkCharcoal, uiState.allTasks.count { it.category == "Essential" }),
        CategoryItem("Health", Icons.Filled.SelfImprovement, LimeChartreuse, uiState.allTasks.count { it.category == "Health" }),
        CategoryItem("Exercise", Icons.Filled.DirectionsWalk, SoftLavender, uiState.allTasks.count { it.category == "Exercise" }),
        CategoryItem("Relationship", Icons.Filled.Favorite, Color(0xFFF7B7B7), uiState.allTasks.count { it.category == "Relationship" }),
        CategoryItem("Home", Icons.Filled.Home, SoftLavender, uiState.allTasks.count { it.category == "Home" }),
        CategoryItem("Work", Icons.Filled.Work, DarkCharcoal, uiState.allTasks.count { it.category == "Work" }),
        CategoryItem("Deep Work", Icons.Filled.FitnessCenter, LimeChartreuse, uiState.allTasks.count { it.category == "Deep Work" })
    )

    val todayDate = SampleDataProvider.getTodayDateString()

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding(),
        contentPadding = PaddingValues(bottom = 120.dp, start = 20.dp, end = 20.dp, top = 12.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp)
    ) {
        // Top Header
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                // Habits isn't a nav destination, so it carries its own way back to Today.
                Row(
                    modifier = Modifier.weight(1f),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    IconButton(
                        onClick = { viewModel.setActiveTab(NavigationTab.TODAY) },
                        modifier = Modifier.testTag("btn_habits_back")
                    ) {
                        Icon(
                            Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "Back to Today",
                            tint = DarkCharcoal
                        )
                    }
                    Column {
                        Text(
                            text = "Habits",
                            style = MaterialTheme.typography.displayLarge.copy(fontSize = 24.sp, fontWeight = FontWeight.Bold),
                            color = DarkCharcoal
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            // Shortened so it fits beside the button instead of wrapping into it.
                            text = "Slotted for you automatically",
                            style = MaterialTheme.typography.bodyMedium,
                            color = OnLightNeutral
                        )
                    }
                }

                Spacer(modifier = Modifier.width(16.dp))

                Button(
                    onClick = { viewModel.setAddHabitVisible(true) },
                    colors = ButtonDefaults.buttonColors(containerColor = LimeChartreuse, contentColor = OnAccentSolid),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("btn_new_habit")
                ) {
                    Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("New Routine", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                }
            }
        }

        // Category Cards Grid
        item {
            Text(
                text = "Task Categories",
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                color = DarkCharcoal
            )
        }

        item {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                categories.chunked(2).forEach { rowItems ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        rowItems.forEach { cat ->
                            Card(
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("cat_card_${cat.name}")
                                    .clickable {
                                        viewModel.setSearchQuery(cat.name)
                                        viewModel.setActiveTab(com.example.ui.viewmodel.NavigationTab.TODAY)
                                    },
                                colors = CardDefaults.cardColors(containerColor = LightNeutralCard),
                                shape = RoundedCornerShape(20.dp)
                            ) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(16.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.Center
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(52.dp)
                                            .clip(CircleShape)
                                            .background(if (cat.color == LimeChartreuse) LimeChartreuse else (if (cat.color == DarkCharcoal) DarkCharcoal else SoftLavender)),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(
                                            imageVector = cat.icon,
                                            contentDescription = cat.name,
                                            tint = if (cat.color == LimeChartreuse) OnAccentSolid else if (cat.color == DarkCharcoal) Color.White else DarkCharcoal,
                                            modifier = Modifier.size(24.dp)
                                        )
                                    }

                                    Spacer(modifier = Modifier.height(10.dp))

                                    Text(
                                        text = cat.name,
                                        style = MaterialTheme.typography.titleMedium.copy(fontSize = 15.sp, fontWeight = FontWeight.Bold),
                                        color = DarkCharcoal
                                    )
                                    Text(
                                        text = "${cat.activeTasksCount} active task${if (cat.activeTasksCount == 1) "" else "s"}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = OnLightNeutral
                                    )
                                }
                            }
                        }
                        if (rowItems.size == 1) {
                            Spacer(modifier = Modifier.weight(1f))
                        }
                    }
                }
            }
        }

        // Adaptive Habit Routines Section
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Adaptive Recurring Habits",
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                    color = DarkCharcoal
                )
                Text(
                    text = "Auto-slotted",
                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                    color = OnLimeContainer
                )
            }
        }

        if (uiState.habits.isEmpty()) {
            item {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    TimmyPortrait(drawableRes = TimmyArt.forMood(HamsterMood.FLOW_HAPPY), size = 64.dp)
                    Text(
                        text = "No recurring habits yet",
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                        color = DarkCharcoal
                    )
                    Text(
                        text = "Tap \"New Routine\" to auto-slot your first habit.",
                        style = MaterialTheme.typography.bodySmall,
                        color = OnLightNeutral
                    )
                }
            }
        }

        items(uiState.habits, key = { it.id }) { habit ->
            val isCompletedToday = habit.completedDatesCsv.split(",").contains(todayDate)

            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("habit_card_${habit.id}"),
                colors = CardDefaults.cardColors(containerColor = LightNeutralCard),
                shape = RoundedCornerShape(18.dp)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(42.dp)
                                .clip(CircleShape)
                                .background(SoftLavender),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = when (habit.category) {
                                    "Exercise" -> Icons.Filled.DirectionsWalk
                                    "Health" -> Icons.Filled.SelfImprovement
                                    "Relationship" -> Icons.Filled.Favorite
                                    else -> Icons.Filled.MenuBook
                                },
                                contentDescription = null,
                                tint = DarkCharcoal,
                                modifier = Modifier.size(22.dp)
                            )
                        }

                        Column {
                            Text(
                                text = habit.title,
                                style = MaterialTheme.typography.titleMedium.copy(fontSize = 15.sp, fontWeight = FontWeight.Bold),
                                color = DarkCharcoal
                            )
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text(
                                    text = "${habit.frequencyPerWeek}x/wk • ${habit.targetDurationMinutes}m",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = OnLightNeutral
                                )
                                Text(
                                    text = "• ${habit.preferredWindowStart / 60}:00 - ${habit.preferredWindowEnd / 60}:00",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = DarkCharcoal
                                )
                            }
                        }
                    }

                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        // Streak Pill
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .clip(RoundedCornerShape(12.dp))
                                .background(Color.White)
                                .padding(horizontal = 8.dp, vertical = 4.dp)
                        ) {
                            Icon(Icons.Filled.LocalFireDepartment, contentDescription = null, tint = DarkCharcoal, modifier = Modifier.size(14.dp))
                            Spacer(modifier = Modifier.width(2.dp))
                            Text(
                                text = "${habit.currentStreak}d",
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                color = DarkCharcoal
                            )
                        }

                        // Check-in Button (48.dp minimum touch target)
                        Surface(
                            modifier = Modifier
                                .size(48.dp)
                                .clip(CircleShape)
                                .clickable { viewModel.toggleHabitToday(habit) }
                                .testTag("btn_check_habit_${habit.id}"),
                            color = if (isCompletedToday) LimeChartreuse else Color.White
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                if (isCompletedToday) {
                                    Icon(Icons.Outlined.Check, contentDescription = "Done", tint = OnAccentSolid, modifier = Modifier.size(20.dp))
                                } else {
                                    Icon(Icons.Filled.Add, contentDescription = "Check-in", tint = DarkCharcoal, modifier = Modifier.size(20.dp))
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

