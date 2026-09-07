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
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Repeat
import androidx.compose.material.icons.automirrored.filled.FormatListBulleted
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.NightsStay
import androidx.compose.material.icons.filled.WbSunny
import androidx.compose.material.icons.filled.CloudSync
import androidx.compose.material.icons.filled.DirectionsCar
import androidx.compose.material.icons.filled.FormatListBulleted
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.BookmarkBorder
import androidx.compose.material.icons.filled.Insights
import androidx.compose.material.icons.filled.MoveDown
import androidx.compose.material.icons.filled.RunningWithErrors
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.ViewAgenda
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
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
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.local.TaskBlockEntity
import com.example.domain.engine.TravelTimeManager
import com.example.domain.gamification.dialogueFor
import com.example.ui.components.BacklogDockDrawer
import com.example.ui.components.CircadianPillTabs
import com.example.ui.components.TaskBlockCard
import com.example.ui.components.WeekCalendarStrip
import com.example.domain.gamification.GamificationEngine
import com.example.ui.components.TimmyStatusHero
import com.example.ui.mascot.TimmyMoodPortrait
import com.example.ui.schedule.VisibleHourRange
import com.example.ui.theme.AccentEmerald
import com.example.ui.theme.AccentIndigo
import com.example.ui.theme.BorderCrisp
import com.example.ui.theme.DarkCharcoal
import com.example.ui.theme.LightNeutralCard
import com.example.ui.theme.OnLightNeutral
import com.example.ui.theme.Slate100
import com.example.ui.theme.Slate200
import com.example.ui.theme.Slate400
import com.example.ui.theme.Slate450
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
    val searchBarVisible = uiState.isSearchOpen
    var overflowOpen by remember { mutableStateOf(false) }
    var viewMode by remember { mutableStateOf("LIST") } // "LIST" or "TIMELINE"
    val coroutineScope = rememberCoroutineScope()
    var celebrationActive by remember { mutableStateOf(false) }

    val autoScheduleSubtitle = when {
        uiState.backlogTasks.isNotEmpty() ->
            "Place ${uiState.backlogTasks.size} backlog item${if (uiState.backlogTasks.size == 1) "" else "s"} around your energy"
        uiState.scheduledTasks.isEmpty() -> "Lay out your day around your energy and travel"
        else -> "Re-flow today around your energy and travel"
    }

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

    val timelineHours = remember(uiState.scheduledTasks, uiState.settings) {
        VisibleHourRange.forDay(uiState.scheduledTasks, uiState.settings).toList()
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
            val sdf = SimpleDateFormat("yyyy-MM-dd", Locale.US)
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
            // 1. Top bar.
            //
            //    This carried four controls plus a mascot: view toggle, search, sync, add -- and
            //    an add button that duplicated the floating one below. All that height pushed
            //    Auto-Schedule Day down to the fold, where the floating button sat on top of its
            //    right-hand edge. Two controls stay on the face; the rest moved into an overflow.
            item {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 16.dp, end = 4.dp, top = 8.dp, bottom = 4.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                text = uiState.mascotProfile.name,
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

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        IconButton(
                            // Closing the bar drops the term with it, and both live in one place
                            // so leaving the tab cannot separate them.
                            onClick = { viewModel.setSearchOpen(!searchBarVisible) },
                            modifier = Modifier
                                .size(44.dp)
                                .testTag("btn_top_search")
                        ) {
                            Icon(
                                if (searchBarVisible) Icons.Filled.Close else Icons.Filled.Search,
                                contentDescription = if (searchBarVisible) "Close search" else "Search",
                                tint = Slate700,
                                modifier = Modifier.size(20.dp)
                            )
                        }

                        IconButton(
                            // A whole form to add "gym at 7" is why things do not get added. One
                            // line, parsed, with the reading shown before it commits.
                            onClick = { viewModel.setQuickAddOpen(!uiState.isQuickAddOpen) },
                            modifier = Modifier
                                .size(44.dp)
                                .testTag("btn_quick_add_toggle")
                        ) {
                            Icon(
                                if (uiState.isQuickAddOpen) Icons.Filled.Close else Icons.Filled.Bolt,
                                contentDescription = if (uiState.isQuickAddOpen) "Close quick add" else "Quick add",
                                tint = Slate700,
                                modifier = Modifier.size(20.dp)
                            )
                        }

                        Box {
                            IconButton(
                                onClick = { overflowOpen = true },
                                modifier = Modifier
                                    .size(44.dp)
                                    .testTag("btn_today_overflow")
                            ) {
                                Icon(
                                    Icons.Filled.MoreVert,
                                    contentDescription = "More",
                                    tint = Slate700,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                            DropdownMenu(
                                expanded = overflowOpen,
                                onDismissRequest = { overflowOpen = false }
                            ) {
                                DropdownMenuItem(
                                    text = { Text(if (viewMode == "LIST") "Timeline view" else "Card view") },
                                    onClick = {
                                        viewMode = if (viewMode == "LIST") "TIMELINE" else "LIST"
                                        overflowOpen = false
                                    },
                                    leadingIcon = {
                                        Icon(
                                            if (viewMode == "LIST") Icons.Filled.CalendarMonth else Icons.Filled.ViewAgenda,
                                            contentDescription = null
                                        )
                                    },
                                    modifier = Modifier.testTag("btn_toggle_view_mode")
                                )
                                DropdownMenuItem(
                                    text = {
                                        Text(
                                            if (uiState.currentRitual?.morningKickoffCompleted == true) {
                                                "Morning kick-off ✓"
                                            } else {
                                                "Morning kick-off"
                                            }
                                        )
                                    },
                                    onClick = {
                                        viewModel.setMorningKickoffVisible(true)
                                        overflowOpen = false
                                    },
                                    leadingIcon = { Icon(Icons.Filled.WbSunny, contentDescription = null) },
                                    modifier = Modifier.testTag("btn_morning_kickoff")
                                )
                                DropdownMenuItem(
                                    text = {
                                        Text(
                                            if (uiState.currentRitual?.eveningWrapupCompleted == true) {
                                                "Evening wrap-up ✓"
                                            } else {
                                                "Evening wrap-up"
                                            }
                                        )
                                    },
                                    onClick = {
                                        viewModel.setEveningWrapupVisible(true)
                                        overflowOpen = false
                                    },
                                    leadingIcon = { Icon(Icons.Filled.NightsStay, contentDescription = null) },
                                    modifier = Modifier.testTag("btn_evening_wrapup")
                                )
                                DropdownMenuItem(
                                    text = { Text("I'm running late") },
                                    enabled = uiState.selectedDate == uiState.todayDateString,
                                    onClick = {
                                        viewModel.setRunningLateOpen(true)
                                        overflowOpen = false
                                    },
                                    leadingIcon = { Icon(Icons.Filled.RunningWithErrors, contentDescription = null) },
                                    modifier = Modifier.testTag("btn_running_late")
                                )
                                DropdownMenuItem(
                                    text = {
                                        Text(
                                            if (uiState.backlogTasks.isEmpty()) "Fill my gaps"
                                            else "Fill my gaps (${uiState.backlogTasks.size} waiting)"
                                        )
                                    },
                                    enabled = uiState.backlogTasks.isNotEmpty(),
                                    onClick = {
                                        viewModel.fillGapsOnSelectedDay()
                                        overflowOpen = false
                                    },
                                    leadingIcon = { Icon(Icons.Filled.MoveDown, contentDescription = null) },
                                    modifier = Modifier.testTag("btn_fill_gaps")
                                )
                                DropdownMenuItem(
                                    text = { Text("Saved days (${uiState.dayTemplates.size})") },
                                    onClick = {
                                        viewModel.setDayTemplateSheetOpen(true)
                                        overflowOpen = false
                                    },
                                    leadingIcon = { Icon(Icons.Filled.BookmarkBorder, contentDescription = null) },
                                    modifier = Modifier.testTag("btn_day_templates")
                                )
                                DropdownMenuItem(
                                    text = { Text("Weekly review") },
                                    onClick = {
                                        viewModel.openWeeklyReview()
                                        overflowOpen = false
                                    },
                                    leadingIcon = { Icon(Icons.Filled.Insights, contentDescription = null) },
                                    modifier = Modifier.testTag("btn_weekly_review")
                                )
                                DropdownMenuItem(
                                    text = { Text("Connected calendars") },
                                    onClick = {
                                        viewModel.setSyncHubVisible(true)
                                        overflowOpen = false
                                    },
                                    leadingIcon = { Icon(Icons.Filled.CloudSync, contentDescription = null) },
                                    modifier = Modifier.testTag("btn_top_sync_hub")
                                )
                                DropdownMenuItem(
                                    text = { Text("Unscheduled (${uiState.backlogTasks.size})") },
                                    onClick = {
                                        viewModel.toggleBacklogDrawer()
                                        overflowOpen = false
                                    },
                                    leadingIcon = {
                                        Icon(Icons.AutoMirrored.Filled.FormatListBulleted, contentDescription = null)
                                    },
                                    modifier = Modifier.testTag("btn_toggle_backlog_dock")
                                )
                                DropdownMenuItem(
                                    text = { Text("Habits (${uiState.habits.size})") },
                                    onClick = {
                                        viewModel.setActiveTab(NavigationTab.EXPLORE)
                                        overflowOpen = false
                                    },
                                    leadingIcon = { Icon(Icons.Filled.Repeat, contentDescription = null) },
                                    modifier = Modifier.testTag("btn_open_habits")
                                )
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
                            placeholder = { Text("Search tasks, categories, or locations…") },
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("input_search_tasks"),
                            singleLine = true,
                            shape = RoundedCornerShape(12.dp),
                            trailingIcon = {
                                if (uiState.searchQuery.isNotEmpty()) {
                                    IconButton(
                                        onClick = { viewModel.clearSearch() },
                                        modifier = Modifier.testTag("btn_clear_search")
                                    ) {
                                        Icon(Icons.Filled.Close, contentDescription = "Clear search", tint = Slate500)
                                    }
                                }
                            }
                        )
                    }
                }
            }

            // Quick add: one line, with the app's reading of it shown before anything is saved.
            if (uiState.isQuickAddOpen) {
                item {
                    QuickAddRow(
                        text = uiState.quickAddText,
                        onTextChange = { viewModel.setQuickAddText(it) },
                        preview = if (uiState.quickAddText.isBlank()) null else viewModel.previewQuickAdd(uiState.quickAddText),
                        todayDateString = uiState.todayDateString,
                        onSubmit = { viewModel.submitQuickAdd() }
                    )
                }
            }

            // 2. Timmy's status hero -- how much of today is done, and the day's three checks
            item {
                TimmyStatusHero(
                    greeting = "Good ${timeOfDayGreeting()}",
                    subtitle = uiState.mascotMood.dialogueFor(
                        uiState.moodContext,
                        uiState.mascotProfile.name
                    ),
                    progress = uiState.dayProgress,
                    contractProgress = uiState.contractProgress,
                    streakDays = uiState.mascotProfile.currentStreakDays,
                    streakFreezes = uiState.mascotProfile.streakFreezes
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

            // 4. The day's primary action. Auto-Schedule is what the app is FOR, so it gets
            //    its own full-width surface rather than competing as one button among several.
            item {
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 8.dp)
                        .clip(RoundedCornerShape(18.dp))
                        .clickable { viewModel.runAutoSchedule() }
                        .testTag("btn_auto_schedule_day"),
                    shape = RoundedCornerShape(18.dp),
                    color = Slate900
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(40.dp)
                                .clip(RoundedCornerShape(100.dp))
                                .background(AccentIndigo),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                Icons.Filled.AutoAwesome,
                                contentDescription = null,
                                tint = Color.White,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Auto-Schedule Day",
                                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.ExtraBold),
                                color = Color.White
                            )
                            Text(
                                text = autoScheduleSubtitle,
                                style = MaterialTheme.typography.labelMedium,
                                color = Color.White.copy(alpha = 0.7f)
                            )
                        }
                        Icon(
                            Icons.AutoMirrored.Filled.ArrowForward,
                            contentDescription = null,
                            tint = Color.White.copy(alpha = 0.55f),
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }

            // 5. One row: status filters plus the two side drawers they used to sit above.
            item {
                CircadianPillTabs(
                    selectedFilter = uiState.selectedTimeFilter,
                    onFilterSelected = { viewModel.setSelectedTimeFilter(it) },
                    inProgressCount = inProgressCount,
                    completedCount = completedCount,
                    allCount = totalCount
                )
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
                                    val measured = commuteTrips.count { it.isGeocoded }
                                    Text(
                                        text = if (totalTravelMinutes >= 60) {
                                            "${totalTravelMinutes / 60}h ${totalTravelMinutes % 60}m travelling"
                                        } else {
                                            "${totalTravelMinutes}m travelling"
                                        },
                                        style = MaterialTheme.typography.titleSmall.copy(
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 13.sp
                                        ),
                                        color = Slate900
                                    )
                                    Text(
                                        // Says which journeys were actually measured by road, so
                                        // a time entered by hand is not passed off as routed.
                                        text = "${commuteTrips.size} journey${if (commuteTrips.size == 1) "" else "s"}" +
                                            if (measured > 0) " · $measured measured by route" else "",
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
                                    text = "Re-fit",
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
                            .padding(top = 20.dp, bottom = 168.dp, start = 20.dp, end = 20.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(14.dp)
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
                                text = "Tap Auto-Schedule Day above, or + to add one yourself.",
                                style = MaterialTheme.typography.bodySmall,
                                color = Slate500,
                                textAlign = TextAlign.Center,
                                // Held inside the floating add button's left edge (56.dp of
                                // button plus a 20.dp margin off the right of the screen), which
                                // this line was otherwise running underneath.
                                modifier = Modifier.padding(horizontal = 72.dp)
                            )
                        }
                    }
                }
            } else if (viewMode == "TIMELINE") {
                // Vertical timeline. The range is derived from the working window and every block
                // on the day, so it always agrees with the calendar grid -- these two views used
                // to hardcode different windows (08:00-19:00 here, 07:00-22:00 there), which meant
                // the same block could appear on one and be invisible on the other.
                val hours = timelineHours

                items(hours) { hour ->
                    val hourStartMins = hour * 60
                    val hourEndMins = (hour + 1) * 60
                    val hourLabel = String.format(
                        Locale.getDefault(),
                        "%02d:00 %s",
                        if (hour % 12 == 0) 12 else hour % 12,
                        if (hour >= 12) "PM" else "AM"
                    )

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
                                color = Slate450,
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
                                        // Travel shows in the timeline too. It only appeared on
                                        // the card list, so switching views made the day's
                                        // journeys vanish while still occupying the schedule.
                                        if (task.travelTimeMinutes > 0) {
                                            Row(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .padding(vertical = 2.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                                            ) {
                                                Text(
                                                    text = TravelTimeManager.getTravelModeEmoji(task.travelMode),
                                                    fontSize = 12.sp
                                                )
                                                Text(
                                                    text = "${task.travelTimeMinutes}m travel · leave " +
                                                        TravelTimeManager.formatMinutesToTime(
                                                            (task.startTimeMinutes - task.travelTimeMinutes).coerceAtLeast(0)
                                                        ),
                                                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp),
                                                    color = Slate500
                                                )
                                            }
                                        }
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
                                            onStopRepeating = { viewModel.deleteSeriesFromHere(task) },
                                            items = uiState.blockItems[task.id].orEmpty(),
                                            itemsExpanded = task.id in uiState.expandedBlockIds,
                                            onToggleItemsExpanded = { viewModel.toggleBlockExpanded(task.id) },
                                            onToggleItem = { item, done -> viewModel.setBlockItemDone(item, done) },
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
                        // The journey that has to happen before this block starts.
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
                                            // Bound to a local: the entity now lives in :shared,
                                            // and Kotlin will not smart-cast a public property
                                            // declared in another module.
                                            val km = task.distanceKm
                                            val distanceLabel = if (km != null && km > 0.0) {
                                                " • ${TravelTimeManager.formatDistance(km)}"
                                            } else ""
                                            Text(
                                                text = "${task.travelTimeMinutes}m travel$distanceLabel",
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
                            onStopRepeating = { viewModel.deleteSeriesFromHere(task) },
                            items = uiState.blockItems[task.id].orEmpty(),
                            itemsExpanded = task.id in uiState.expandedBlockIds,
                            onToggleItemsExpanded = { viewModel.toggleBlockExpanded(task.id) },
                            onToggleItem = { item, done -> viewModel.setBlockItemDone(item, done) },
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
                onScheduleTask = { task -> viewModel.scheduleBacklogTask(task) },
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

/**
 * The quick-add line.
 *
 * The interpretation is shown as it is typed, and that is the whole design: a parser guessing
 * silently is worse than a form, because a wrong time reads exactly like a right one until the
 * day it matters. Here the user sees "Gym · Tomorrow · 7:00 PM · 1h" before committing to it.
 */
@Composable
private fun QuickAddRow(
    text: String,
    onTextChange: (String) -> Unit,
    preview: com.example.domain.quickadd.QuickAddParser.Parsed?,
    todayDateString: String,
    onSubmit: () -> Unit
) {
    Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)) {
        OutlinedTextField(
            value = text,
            onValueChange = onTextChange,
            placeholder = { Text("gym 7pm 1h · dentist tue 2:30 · email 30m") },
            modifier = Modifier
                .fillMaxWidth()
                .testTag("input_quick_add"),
            singleLine = true,
            shape = RoundedCornerShape(12.dp),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = { onSubmit() }),
            trailingIcon = {
                IconButton(
                    onClick = onSubmit,
                    enabled = preview?.isUsable == true,
                    modifier = Modifier.testTag("btn_quick_add_submit")
                ) {
                    Icon(
                        Icons.AutoMirrored.Filled.ArrowForward,
                        contentDescription = "Add",
                        tint = if (preview?.isUsable == true) AccentIndigo else Slate400
                    )
                }
            }
        )

        if (preview != null && preview.isUsable) {
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = describeParsed(preview, todayDateString),
                fontSize = 12.sp,
                color = Slate500,
                modifier = Modifier
                    .padding(start = 4.dp)
                    .testTag("text_quick_add_preview")
            )
        }
    }
}

/** The parse, in words. Says what was *not* found too, since that is what the user needs to know. */
private fun describeParsed(
    parsed: com.example.domain.quickadd.QuickAddParser.Parsed,
    todayDateString: String
): String {
    val day = when {
        parsed.dateString == todayDateString -> "Today"
        else -> friendlyDate(parsed.dateString)
    }
    val time = parsed.startMinutes?.let { formatMinutes(it) } ?: "Timely picks a time"
    val length = parsed.durationMinutes?.let { formatDuration(it) } ?: "default length"
    val category = parsed.category?.let { " · $it" }.orEmpty()
    return "${parsed.title} · $day · $time · $length$category"
}

private fun formatMinutes(minutes: Int): String {
    val hour24 = minutes / 60
    val minute = minutes % 60
    val hour12 = when {
        hour24 == 0 -> 12
        hour24 > 12 -> hour24 - 12
        else -> hour24
    }
    val suffix = if (hour24 < 12) "AM" else "PM"
    return String.format(Locale.getDefault(), "%d:%02d %s", hour12, minute, suffix)
}

private fun formatDuration(minutes: Int): String = when {
    minutes < 60 -> "${minutes}m"
    minutes % 60 == 0 -> "${minutes / 60}h"
    else -> "${minutes / 60}h ${minutes % 60}m"
}

private fun friendlyDate(dateString: String): String = runCatching {
    val parsed = SimpleDateFormat("yyyy-MM-dd", Locale.US).parse(dateString)!!
    SimpleDateFormat("EEE d MMM", Locale.getDefault()).format(parsed)
}.getOrDefault(dateString)
