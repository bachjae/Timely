package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Repeat
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.CloudSync
import androidx.compose.material.icons.filled.DirectionsCar
import androidx.compose.material.icons.filled.FormatListBulleted
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.ViewAgenda
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.local.TaskBlockEntity
import com.example.domain.engine.TravelTimeManager
import com.example.domain.gamification.dialogueFor
import com.example.ui.components.BacklogDockDrawer
import com.example.ui.components.CircadianPillTabs
import com.example.ui.components.TaskBlockCard
import com.example.ui.components.WeekCalendarStrip
import com.example.ui.components.TimmyQuickStatsRow
import com.example.ui.components.TimmyStatusHero
import com.example.ui.mascot.TimmyMoodPortrait
import com.example.ui.theme.AccentEmerald
import com.example.ui.theme.AccentIndigo
import com.example.ui.theme.BorderCrisp
import com.example.ui.theme.DarkCharcoal
import com.example.ui.theme.LightNeutralCard
import com.example.ui.theme.OnLightNeutral
import com.example.ui.theme.Slate100
import com.example.ui.theme.Slate200
import com.example.ui.theme.Slate400
import com.example.ui.theme.Slate500
import com.example.ui.theme.Slate700
import com.example.ui.theme.Slate900
import com.example.ui.viewmodel.NavigationTab
import com.example.ui.viewmodel.PlannerUiState
import com.example.ui.viewmodel.PlannerViewModel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun TodayScreen(
    uiState: PlannerUiState,
    viewModel: PlannerViewModel,
    modifier: Modifier = Modifier
) {
    var searchBarVisible by remember { mutableStateOf(false) }
    var viewMode by remember { mutableStateOf("LIST") } // "LIST" or "TIMELINE"
    val coroutineScope = rememberCoroutineScope()
    var celebrationActive by remember { mutableStateOf(false) }

    val filteredTasks = remember(uiState.scheduledTasks, uiState.selectedTimeFilter, uiState.searchQuery) {
        uiState.scheduledTasks.filter { task ->
            val matchesFilter = when (uiState.selectedTimeFilter) {
                "IN_PROGRESS" -> !task.isCompleted
                "IN_REVIEW" -> task.isCompleted
                "COMPLETED" -> task.isCompleted
                "MORNING" -> task.startTimeMinutes in 360..719
                "MID_DAY" -> task.startTimeMinutes in 720..899
                "AFTERNOON" -> task.startTimeMinutes in 900..1079
                "EVENING" -> task.startTimeMinutes >= 1080
                else -> true
            }
            val matchesSearch = if (uiState.searchQuery.isBlank()) true else {
                task.title.contains(uiState.searchQuery, ignoreCase = true) ||
                        task.description.contains(uiState.searchQuery, ignoreCase = true) ||
                        task.category.contains(uiState.searchQuery, ignoreCase = true)
            }
            matchesFilter && matchesSearch
        }
    }

    val completedDates = remember(uiState.allTasks) {
        uiState.allTasks
            .filter { it.isCompleted }
            .map { it.dateString }
            .toSet()
    }

    val totalCount = uiState.scheduledTasks.size
    val completedCount = uiState.scheduledTasks.count { it.isCompleted }
    val inProgressCount = uiState.scheduledTasks.count { !it.isCompleted }

    val commuteTrips = remember(uiState.scheduledTasks) {
        TravelTimeManager.extractCommuteTrips(uiState.scheduledTasks)
    }
    val totalTravelMinutes = remember(commuteTrips) {
        commuteTrips.sumOf { it.travelTimeMinutes }
    }

    // Friendly date display
    val formattedDateHeader = remember(uiState.selectedDate) {
        try {
            val sdf = SimpleDateFormat("yyyy-MM-dd", Locale.getDefault())
            val date = sdf.parse(uiState.selectedDate) ?: Date()
            val outSdf = SimpleDateFormat("EEE, MMM d", Locale.getDefault())
            outSdf.format(date)
        } catch (e: Exception) {
            uiState.selectedDate
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding(),
            contentPadding = PaddingValues(bottom = 120.dp)
        ) {
            // 1. Redesigned Top Bar: Brand, Date, View Switcher & Actions
            item {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    // Left: App Name + Date
                    Column {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                text = "Timely",
                                style = MaterialTheme.typography.titleLarge.copy(
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 20.sp
                                ),
                                color = Slate900
                            )
                            // Timmy avatar -- tap to jump to his tab
                            Box(
                                modifier = Modifier
                                    .size(26.dp)
                                    .clip(CircleShape)
                                    .background(Color.White)
                                    .clickable { viewModel.setActiveTab(NavigationTab.TIMMY) }
                                    .testTag("btn_timmy_avatar"),
                                contentAlignment = Alignment.Center
                            ) {
                                TimmyMoodPortrait(
                                    mood = uiState.mascotMood,
                                    size = 22.dp
                                )
                            }
                        }
                        Text(
                            text = formattedDateHeader,
                            style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
                            color = Slate500
                        )
                    }

                    // Right: Actions (View Toggle, Search, Sync, Add)
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        // View Switcher (Feed / Timeline)
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = Slate100,
                            border = BorderStroke(1.dp, BorderCrisp),
                            modifier = Modifier
                                .clickable {
                                    viewMode = if (viewMode == "LIST") "TIMELINE" else "LIST"
                                }
                                .testTag("btn_toggle_view_mode")
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Icon(
                                    imageVector = if (viewMode == "LIST") Icons.Filled.CalendarMonth else Icons.Filled.ViewAgenda,
                                    contentDescription = "Toggle View",
                                    tint = Slate900,
                                    modifier = Modifier.size(15.dp)
                                )
                                Text(
                                    text = if (viewMode == "LIST") "Timeline" else "Cards",
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = Slate900
                                )
                            }
                        }

                        // Search Button (touch target >= 48.dp)
                        IconButton(
                            onClick = { searchBarVisible = !searchBarVisible },
                            modifier = Modifier
                                .size(48.dp)
                                .testTag("btn_top_search")
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(36.dp)
                                    .clip(CircleShape)
                                    .background(Slate100)
                                    .border(1.dp, BorderCrisp, CircleShape),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(Icons.Filled.Search, contentDescription = "Search", tint = Slate700, modifier = Modifier.size(18.dp))
                            }
                        }

                        // Sync Hub Button (touch target >= 48.dp)
                        IconButton(
                            onClick = { viewModel.setSyncHubVisible(true) },
                            modifier = Modifier
                                .size(48.dp)
                                .testTag("btn_top_sync_hub")
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(36.dp)
                                    .clip(CircleShape)
                                    .background(Slate100)
                                    .border(1.dp, BorderCrisp, CircleShape),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(Icons.Filled.CloudSync, contentDescription = "Sync Hub", tint = Slate700, modifier = Modifier.size(18.dp))
                            }
                        }

                        // Add Task Circle Button (touch target >= 48.dp)
                        IconButton(
                            onClick = { viewModel.openAddTaskDialog(null) },
                            modifier = Modifier
                                .size(48.dp)
                                .testTag("btn_top_add_task")
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(36.dp)
                                    .clip(CircleShape)
                                    .background(Slate900),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(Icons.Filled.Add, contentDescription = "Add Task", tint = Color.White, modifier = Modifier.size(20.dp))
                            }
                        }
                    }
                }
            }

            // Search Bar (Expandable with animation)
            if (searchBarVisible) {
                item {
                    Box(modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)) {
                        OutlinedTextField(
                            value = uiState.searchQuery,
                            onValueChange = { viewModel.setSearchQuery(it) },
                            placeholder = { Text("Search tasks, categories, or locations...") },
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("input_search_tasks"),
                            singleLine = true,
                            shape = RoundedCornerShape(12.dp)
                        )
                    }
                }
            }

            // 2. Timmy's status hero -- Harmony Score + Daily Contract, both computed live
            item {
                TimmyStatusHero(
                    greeting = "Good ${timeOfDayGreeting()}, Jae",
                    subtitle = uiState.mascotMood.dialogueFor(uiState.moodContext),
                    harmony = uiState.harmony,
                    contractProgress = uiState.contractProgress
                )
            }
            item {
                TimmyQuickStatsRow(
                    seedsAvailable = uiState.mascotProfile.seedsAvailable,
                    energy = uiState.currentEnergy
                )
            }

            // 3. Interactive Week Calendar Strip (Crisp cards with high-contrast text)
            item {
                WeekCalendarStrip(
                    selectedDate = uiState.selectedDate,
                    onDateSelected = { viewModel.setSelectedDate(it) },
                    completedDates = completedDates
                )
            }

            // 4. Circadian & Status Filter Tabs (Consistent spacing, no empty buttons)
            item {
                CircadianPillTabs(
                    selectedFilter = uiState.selectedTimeFilter,
                    onFilterSelected = { viewModel.setSelectedTimeFilter(it) },
                    inProgressCount = inProgressCount,
                    inReviewCount = completedCount,
                    completedCount = completedCount,
                    allCount = totalCount
                )
            }

            // 5. Action Row: Backlog Drawer & Auto-Schedule (Clean layout & high contrast)
            item {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    // Backlog Dock Toggle
                    Surface(
                        modifier = Modifier
                            .clip(RoundedCornerShape(12.dp))
                            .clickable { viewModel.toggleBacklogDrawer() }
                            .testTag("btn_toggle_backlog_dock"),
                        shape = RoundedCornerShape(12.dp),
                        color = Slate100,
                        border = BorderStroke(1.dp, BorderCrisp)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(Icons.Filled.FormatListBulleted, contentDescription = null, tint = Slate700, modifier = Modifier.size(16.dp))
                            Text(
                                text = "Backlog (${uiState.backlogTasks.size})",
                                style = MaterialTheme.typography.labelMedium.copy(
                                    fontWeight = FontWeight.SemiBold,
                                    fontSize = 12.sp
                                ),
                                color = Slate900
                            )
                        }
                    }

                    // Habits entry point. The bottom nav is full at five tabs, so the habits
                    // screen hangs off Today next to the backlog rather than taking a slot.
                    Surface(
                        modifier = Modifier
                            .clip(RoundedCornerShape(12.dp))
                            .clickable { viewModel.setActiveTab(NavigationTab.EXPLORE) }
                            .testTag("btn_open_habits"),
                        shape = RoundedCornerShape(12.dp),
                        color = Slate100,
                        border = BorderStroke(1.dp, BorderCrisp)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(Icons.Filled.Repeat, contentDescription = null, tint = Slate700, modifier = Modifier.size(16.dp))
                            Text(
                                text = "Habits (${uiState.habits.size})",
                                style = MaterialTheme.typography.labelMedium.copy(
                                    fontWeight = FontWeight.SemiBold,
                                    fontSize = 12.sp
                                ),
                                color = Slate900
                            )
                        }
                    }

                    // Auto-Schedule Day Button (Slate 900 with clear icon & high contrast)
                    Button(
                        onClick = { viewModel.runAutoSchedule() },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = Slate900,
                            contentColor = Color.White
                        ),
                        shape = RoundedCornerShape(14.dp),
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("btn_auto_schedule_day")
                    ) {
                        Icon(Icons.Filled.AutoAwesome, contentDescription = null, modifier = Modifier.size(15.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "Auto-Schedule Day",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }

            // 6. OpenStreetMap Commute & Travel Allocation Overview Banner
            if (totalTravelMinutes > 0) {
                item {
                    Card(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 4.dp),
                        shape = RoundedCornerShape(14.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        border = BorderStroke(1.dp, BorderCrisp)
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(12.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(36.dp)
                                        .clip(CircleShape)
                                        .background(Slate100),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.DirectionsCar,
                                        contentDescription = "Commute",
                                        tint = Slate900,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                                Column {
                                    Text(
                                        text = "OSM Travel Allocation: ${totalTravelMinutes}m",
                                        style = MaterialTheme.typography.titleSmall.copy(
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 13.sp
                                        ),
                                        color = Slate900
                                    )
                                    Text(
                                        text = "${commuteTrips.size} trips scheduled • OpenStreetMap Geocoded",
                                        style = MaterialTheme.typography.bodySmall.copy(fontSize = 11.sp),
                                        color = Slate500
                                    )
                                }
                            }

                            Surface(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(8.dp))
                                    .clickable { viewModel.autoCalculateAndInsertTravelBuffers() }
                                    .testTag("btn_recalc_travel_buffers"),
                                shape = RoundedCornerShape(8.dp),
                                color = Slate900
                            ) {
                                Text(
                                    text = "Auto-Pad",
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = Color.White
                                )
                            }
                        }
                    }
                }
            }

            // 7. Content Section (TIMELINE VIEW vs CARD LIST VIEW)
            if (filteredTasks.isEmpty()) {
                item {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 40.dp, horizontal = 20.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            TimmyMoodPortrait(
                                mood = uiState.mascotMood,
                                size = 64.dp
                            )
                            Text(
                                text = "No tasks for this filter",
                                style = MaterialTheme.typography.titleMedium.copy(
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 16.sp
                                ),
                                color = Slate900
                            )
                            Text(
                                text = "Tap 'Auto-Schedule Day' or '+' to plan your next block.",
                                style = MaterialTheme.typography.bodySmall,
                                color = Slate500
                            )
                        }
                    }
                }
            } else if (viewMode == "TIMELINE") {
                // Vertical Timeline View
                val hours = (8..19).toList() // 8 AM to 7 PM

                items(hours) { hour ->
                    val hourStartMins = hour * 60
                    val hourEndMins = (hour + 1) * 60
                    val hourLabel = String.format("%02d:00 %s", if (hour > 12) hour - 12 else hour, if (hour >= 12) "PM" else "AM")

                    val tasksInHour = filteredTasks.filter { task ->
                        task.startTimeMinutes in hourStartMins until hourEndMins
                    }

                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 4.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.Top
                        ) {
                            // Hour Marker
                            Text(
                                text = hourLabel,
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 11.sp
                                ),
                                color = Slate400,
                                modifier = Modifier.width(60.dp)
                            )

                            // Vertical divider & task capsules
                            Column(modifier = Modifier.weight(1f)) {
                                HorizontalDivider(
                                    thickness = 1.dp,
                                    color = BorderCrisp,
                                    modifier = Modifier.padding(bottom = 6.dp, top = 6.dp)
                                )

                                if (tasksInHour.isEmpty()) {
                                    Spacer(modifier = Modifier.height(24.dp))
                                } else {
                                    tasksInHour.forEach { task ->
                                        TaskBlockCard(
                                            task = task,
                                            onToggleCompletion = {
                                                viewModel.toggleTaskCompletion(task)
                                                if (!task.isCompleted) {
                                                    coroutineScope.launch {
                                                        celebrationActive = true
                                                        delay(1800L)
                                                        celebrationActive = false
                                                    }
                                                }
                                            },
                                            onTogglePin = { viewModel.toggleTaskPin(task) },
                                            onToggleDefensiveLock = { viewModel.toggleDefensiveLock(task) },
                                            onStartFocus = {
                                                viewModel.startFocusSession(task, task.durationMinutes)
                                            },
                                            onMeetingRanLong = { extra -> viewModel.handleMeetingRanLong(task, extra) },
                                            onDeferToTomorrow = { viewModel.snoozeTaskToTomorrow(task) },
                                            onMoveToBacklog = { viewModel.moveTaskToBacklog(task) },
                                            onEdit = { viewModel.openAddTaskDialog(task) },
                                            onDelete = { viewModel.deleteTask(task) },
                                            modifier = Modifier.padding(vertical = 4.dp),
                                            maskTitle = uiState.settings.privacyMaskingEnabled
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            } else {
                // Card List View
                items(filteredTasks, key = { it.id }) { task ->
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 4.dp)
                    ) {
                        // OpenStreetMap Transit Buffer Card
                        if (task.travelTimeMinutes > 0) {
                            val departureMinutes = (task.startTimeMinutes - task.travelTimeMinutes).coerceAtLeast(0)
                            val departureTime = TravelTimeManager.formatMinutesToTime(departureMinutes)
                            val arrivalTime = TravelTimeManager.formatMinutesToTime(task.startTimeMinutes)
                            val modeEmoji = TravelTimeManager.getTravelModeEmoji(task.travelMode)
                            val origin = if (task.originLocation.isNotBlank()) task.originLocation else "Origin"
                            val dest = if (task.location.isNotBlank()) task.location else "Destination"

                            Surface(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(bottom = 6.dp)
                                    .clip(RoundedCornerShape(12.dp)),
                                shape = RoundedCornerShape(12.dp),
                                color = Slate100,
                                border = BorderStroke(1.dp, BorderCrisp)
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 12.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Text(text = modeEmoji, fontSize = 16.sp)
                                        Column {
                                            val distanceLabel = if (task.distanceKm != null && task.distanceKm > 0.0) {
                                                " • ${TravelTimeManager.formatDistance(task.distanceKm)}"
                                            } else ""
                                            Text(
                                                text = "Transit Buffer • ${task.travelTimeMinutes}m$distanceLabel",
                                                style = MaterialTheme.typography.labelSmall.copy(
                                                    fontWeight = FontWeight.Bold,
                                                    fontSize = 11.sp
                                                ),
                                                color = Slate900
                                            )
                                            Text(
                                                text = "$origin ➔ $dest",
                                                style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                                                color = Slate500
                                            )
                                        }
                                    }

                                    Column(horizontalAlignment = Alignment.End) {
                                        Text(
                                            text = "Leave $departureTime",
                                            style = MaterialTheme.typography.labelSmall.copy(
                                                fontWeight = FontWeight.Bold,
                                                fontSize = 11.sp
                                            ),
                                            color = Slate900
                                        )
                                        Text(
                                            text = "Arrive $arrivalTime",
                                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                                            color = Slate500
                                        )
                                    }
                                }
                            }
                        }

                        // Main Task Block Card
                        TaskBlockCard(
                            task = task,
                            onToggleCompletion = {
                                viewModel.toggleTaskCompletion(task)
                                if (!task.isCompleted) {
                                    coroutineScope.launch {
                                        celebrationActive = true
                                        delay(1800L)
                                        celebrationActive = false
                                    }
                                }
                            },
                            onTogglePin = { viewModel.toggleTaskPin(task) },
                            onToggleDefensiveLock = { viewModel.toggleDefensiveLock(task) },
                            onStartFocus = {
                                viewModel.startFocusSession(task, task.durationMinutes)
                            },
                            onMeetingRanLong = { extra -> viewModel.handleMeetingRanLong(task, extra) },
                            onDeferToTomorrow = { viewModel.snoozeTaskToTomorrow(task) },
                            onMoveToBacklog = { viewModel.moveTaskToBacklog(task) },
                            onEdit = { viewModel.openAddTaskDialog(task) },
                            onDelete = { viewModel.deleteTask(task) },
                            maskTitle = uiState.settings.privacyMaskingEnabled
                        )
                    }
                }
            }
        }

        // Floating Action Button (+ New Block) with 48dp touch target
        FloatingActionButton(
            onClick = { viewModel.openAddTaskDialog(null) },
            containerColor = Slate900,
            contentColor = Color.White,
            shape = CircleShape,
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(end = 20.dp, bottom = 80.dp)
                .testTag("fab_add_task")
        ) {
            Icon(Icons.Filled.Add, contentDescription = "Add Task", modifier = Modifier.size(24.dp))
        }

        // Backlog Drawer Bottom Sheet Overlay
        AnimatedVisibility(
            visible = uiState.isBacklogDrawerOpen,
            enter = slideInVertically(initialOffsetY = { it }) + fadeIn(),
            exit = slideOutVertically(targetOffsetY = { it }) + fadeOut(),
            modifier = Modifier.align(Alignment.BottomCenter)
        ) {
            BacklogDockDrawer(
                backlogTasks = uiState.backlogTasks,
                onScheduleTask = { task, startTime ->
                    viewModel.scheduleBacklogTask(task, startTime)
                },
                onAddNewBacklogTask = {
                    viewModel.toggleBacklogDrawer()
                    viewModel.openAddTaskDialog(TaskBlockEntity(title = "", isBacklog = true, dateString = uiState.selectedDate, startTimeMinutes = 0, durationMinutes = 45))
                },
                onDeleteTask = { viewModel.deleteTask(it) },
                onClose = { viewModel.toggleBacklogDrawer() }
            )
        }
    }
}

private fun timeOfDayGreeting(): String {
    val hour = java.util.Calendar.getInstance().get(java.util.Calendar.HOUR_OF_DAY)
    return when {
        hour < 12 -> "morning"
        hour < 17 -> "afternoon"
        else -> "evening"
    }
}
