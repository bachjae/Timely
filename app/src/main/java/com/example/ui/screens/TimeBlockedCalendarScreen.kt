package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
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
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.sp
import com.example.data.local.BlockItemEntity
import com.example.data.local.TaskBlockEntity
import com.example.domain.engine.TravelTimeManager
import com.example.data.repository.SampleDataProvider
import com.example.ui.components.TaskBlockCard
import com.example.ui.theme.AccentEmerald
import com.example.ui.theme.AccentIndigo
import com.example.ui.theme.BorderCrisp
import com.example.ui.theme.Slate100
import com.example.ui.theme.Slate200
import com.example.ui.theme.Slate400
import com.example.ui.theme.Slate450
import com.example.ui.theme.Slate500
import com.example.ui.theme.Slate700
import com.example.ui.theme.Slate900
import com.example.ui.schedule.VisibleHourRange
import com.example.ui.schedule.DragReschedule
import com.example.ui.viewmodel.NavigationTab
import com.example.ui.viewmodel.PlannerUiState
import com.example.ui.viewmodel.PlannerViewModel
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

@Composable
fun TimeBlockedCalendarScreen(
    uiState: PlannerUiState,
    viewModel: PlannerViewModel,
    modifier: Modifier = Modifier
) {
    val listState = rememberLazyListState()

    // Derived from the working window and widened to cover every block on the day, so nothing
    // scheduled can fall outside the grid. This was hardcoded 07:00-22:00, which silently hid
    // early-morning and late-night blocks with no indication they existed.
    val visibleHours = remember(uiState.scheduledTasks, uiState.settings) {
        VisibleHourRange.forDay(uiState.scheduledTasks, uiState.settings)
    }
    val startHour = visibleHours.first
    val hoursRange = remember(visibleHours) { visibleHours.toList() }

    // The clock is read from the ViewModel's minute tick rather than captured once at composition.
    // A remembered Calendar froze "now" at whatever time the screen first opened, so the
    // current-time line and today's highlight stopped moving -- and stayed on yesterday's date
    // after midnight.
    val nowMinutes = uiState.currentMinuteOfDay
    val currentHourNow = nowMinutes / 60
    val currentMinuteNow = nowMinutes % 60
    val isTodaySelected = uiState.selectedDate == uiState.todayDateString

    // Filter mode: ALL, PENDING, COMPLETED
    var statusFilter by remember { mutableStateOf("ALL") }

    // Filter tasks for the selected date
    val dayTasks = remember(uiState.scheduledTasks, statusFilter) {
        val filtered = when (statusFilter) {
            "PENDING" -> uiState.scheduledTasks.filter { !it.isCompleted }
            "COMPLETED" -> uiState.scheduledTasks.filter { it.isCompleted }
            else -> uiState.scheduledTasks
        }
        filtered.sortedBy { it.startTimeMinutes }
    }

    val totalPlannedMinutes = remember(uiState.scheduledTasks) {
        uiState.scheduledTasks.sumOf { it.durationMinutes }
    }
    val completedCount = remember(uiState.scheduledTasks) {
        uiState.scheduledTasks.count { it.isCompleted }
    }

    // The day's journeys, so travel is visible on the calendar rather than only in analytics.
    val dayTrips = remember(uiState.scheduledTasks) {
        TravelTimeManager.extractCommuteTrips(uiState.scheduledTasks)
    }
    val dayTravelMinutes = remember(dayTrips) { dayTrips.sumOf { it.travelTimeMinutes } }

    // Auto-scroll to current hour slot on launch or date change
    LaunchedEffect(uiState.selectedDate, hoursRange.size) {
        if (hoursRange.isEmpty()) return@LaunchedEffect
        val targetSlotIndex = (currentHourNow - startHour).coerceIn(0, hoursRange.size - 1)
        // Offset past the header items (top bar, week strip, metrics) that precede the hour rows.
        listState.animateScrollToItem((targetSlotIndex + HEADER_ITEM_COUNT).coerceAtLeast(0))
    }

    // Date formatting helpers
    val displayMonthYear = remember(uiState.selectedDate) {
        try {
            val sdf = SimpleDateFormat("yyyy-MM-dd", Locale.US)
            val date = sdf.parse(uiState.selectedDate) ?: Date()
            val monthSdf = SimpleDateFormat("MMMM yyyy", Locale.getDefault())
            monthSdf.format(date)
        } catch (e: Exception) {
            "Calendar"
        }
    }

    // 7-day week strip centered around selected date
    val weekDays = remember(uiState.selectedDate) {
        generateWeekDays(uiState.selectedDate)
    }

    LazyColumn(
        state = listState,
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding()
            .testTag("time_blocked_calendar_view"),
        contentPadding = PaddingValues(bottom = 120.dp)
    ) {
        // 1. Top Header: Navigation Bar & Actions
        item(key = "header_bar") {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text(
                            text = displayMonthYear,
                            style = MaterialTheme.typography.headlineMedium.copy(
                                fontWeight = FontWeight.Bold,
                                fontSize = 22.sp
                            ),
                            color = Slate900
                        )
                        Text(
                            text = "Time-Blocked Schedule",
                            style = MaterialTheme.typography.bodyMedium,
                            color = Slate500
                        )
                    }

                    // Navigation Controls & Actions
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        // Previous Day Button (touch target >= 48.dp)
                        IconButton(
                            onClick = {
                                val prevDate = SampleDataProvider.getDateOffset(-1, uiState.selectedDate)
                                viewModel.setSelectedDate(prevDate)
                            },
                            modifier = Modifier
                                .size(48.dp)
                                .testTag("btn_prev_day")
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                                contentDescription = "Previous Day",
                                tint = Slate700,
                                modifier = Modifier.size(20.dp)
                            )
                        }

                        // "Today" Button
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = if (isTodaySelected) Slate900 else Slate100,
                            border = BorderStroke(1.dp, if (isTodaySelected) Slate900 else BorderCrisp),
                            modifier = Modifier
                                .clickable { viewModel.setSelectedDate(uiState.todayDateString) }
                                .testTag("btn_jump_today")
                        ) {
                            Text(
                                text = "Today",
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontWeight = FontWeight.SemiBold,
                                    fontSize = 12.sp
                                ),
                                color = if (isTodaySelected) Color.White else Slate700
                            )
                        }

                        // Next Day Button (touch target >= 48.dp)
                        IconButton(
                            onClick = {
                                val nextDate = SampleDataProvider.getDateOffset(1, uiState.selectedDate)
                                viewModel.setSelectedDate(nextDate)
                            },
                            modifier = Modifier
                                .size(48.dp)
                                .testTag("btn_next_day")
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.ArrowForward,
                                contentDescription = "Next Day",
                                tint = Slate700,
                                modifier = Modifier.size(20.dp)
                            )
                        }

                        // New Task Add Button
                        IconButton(
                            onClick = { viewModel.openAddTaskDialog() },
                            modifier = Modifier
                                .size(48.dp)
                                .testTag("btn_add_task_calendar")
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(36.dp)
                                    .clip(CircleShape)
                                    .background(Slate900),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Add,
                                    contentDescription = "New Block",
                                    tint = Color.White,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }
                    }
                }
            }
        }

        // 2. Interactive Week Day Strip
        item(key = "week_strip") {
            LazyRow(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(weekDays) { day ->
                    val isSelected = day.dateString == uiState.selectedDate
                    val isDayToday = day.dateString == uiState.todayDateString
                    val hasTasks = uiState.allTasks.any { it.dateString == day.dateString }

                    Column(
                        modifier = Modifier
                            .clip(RoundedCornerShape(12.dp))
                            .background(if (isSelected) Slate900 else Color.White)
                            .border(
                                width = 1.dp,
                                color = if (isSelected) Slate900 else BorderCrisp,
                                shape = RoundedCornerShape(12.dp)
                            )
                            .clickable { viewModel.setSelectedDate(day.dateString) }
                            .padding(horizontal = 12.dp, vertical = 10.dp)
                            .testTag("day_chip_${day.dateString}"),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text(
                            text = day.dayName,
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontWeight = FontWeight.Medium,
                                fontSize = 11.sp
                            ),
                            color = if (isSelected) Color(0xFFCBD5E1) else Slate500
                        )

                        Spacer(modifier = Modifier.height(4.dp))

                        Text(
                            text = day.dayNumber,
                            style = MaterialTheme.typography.titleMedium.copy(
                                fontWeight = FontWeight.Bold,
                                fontSize = 16.sp
                            ),
                            color = if (isSelected) Color.White else Slate900
                        )

                        Spacer(modifier = Modifier.height(4.dp))

                        // Event indicator dot
                        Box(
                            modifier = Modifier
                                .size(5.dp)
                                .clip(CircleShape)
                                .background(
                                    when {
                                        isSelected -> AccentEmerald
                                        hasTasks -> AccentIndigo
                                        isDayToday -> Slate400
                                        else -> Color.Transparent
                                    }
                                )
                        )
                    }
                }
            }
        }

        // 3. Daily summary, then the filter.
        //
        //    These shared one `SpaceBetween` row: three stat columns on the left and three chips
        //    on the right, all fighting for the same width. The chips were squeezed to a few
        //    characters and the stat labels wrapped into each other. They are two different
        //    things, so they get two rows.
        item(key = "metrics_bar") {
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                colors = CardDefaults.cardColors(containerColor = Color.White),
                shape = RoundedCornerShape(18.dp),
                border = BorderStroke(1.dp, BorderCrisp)
            ) {
                Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(16.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "${uiState.scheduledTasks.size} block${if (uiState.scheduledTasks.size == 1) "" else "s"}",
                                style = MaterialTheme.typography.titleMedium.copy(
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 15.sp
                                ),
                                color = Slate900,
                                maxLines = 1
                            )
                            val durationFormatted = if (totalPlannedMinutes >= 60) {
                                "${totalPlannedMinutes / 60}h ${totalPlannedMinutes % 60}m"
                            } else {
                                "${totalPlannedMinutes}m"
                            }
                            Text(
                                text = "$durationFormatted planned",
                                style = MaterialTheme.typography.bodySmall,
                                color = Slate500,
                                maxLines = 1
                            )
                        }

                        Box(
                            modifier = Modifier
                                .width(1.dp)
                                .height(30.dp)
                                .background(BorderCrisp)
                        )

                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "$completedCount done",
                                style = MaterialTheme.typography.titleMedium.copy(
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 15.sp
                                ),
                                color = AccentEmerald,
                                maxLines = 1
                            )
                            val progressPercent = if (uiState.scheduledTasks.isNotEmpty()) {
                                (completedCount * 100) / uiState.scheduledTasks.size
                            } else 0
                            Text(
                                text = "$progressPercent% complete",
                                style = MaterialTheme.typography.bodySmall,
                                color = Slate500,
                                maxLines = 1
                            )
                        }

                        if (dayTravelMinutes > 0) {
                            Box(
                                modifier = Modifier
                                    .width(1.dp)
                                    .height(30.dp)
                                    .background(BorderCrisp)
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = if (dayTravelMinutes >= 60) {
                                        "${dayTravelMinutes / 60}h ${dayTravelMinutes % 60}m"
                                    } else {
                                        "${dayTravelMinutes}m"
                                    },
                                    style = MaterialTheme.typography.titleMedium.copy(
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 15.sp
                                    ),
                                    color = Slate900,
                                    maxLines = 1
                                )
                                Text(
                                    text = "travelling",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = Slate500,
                                    maxLines = 1
                                )
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(14.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        listOf("ALL" to "All", "PENDING" to "To do", "COMPLETED" to "Done").forEach { (key, label) ->
                            val active = statusFilter == key
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = if (active) Slate900 else Slate100,
                                border = BorderStroke(1.dp, if (active) Slate900 else BorderCrisp),
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(10.dp))
                                    .clickable { statusFilter = key }
                                    .testTag("calendar_filter_$key")
                            ) {
                                Text(
                                    text = label,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 9.dp),
                                    style = MaterialTheme.typography.labelMedium.copy(
                                        fontWeight = FontWeight.SemiBold,
                                        fontSize = 12.sp
                                    ),
                                    color = if (active) Color.White else Slate700,
                                    textAlign = TextAlign.Center,
                                    maxLines = 1
                                )
                            }
                        }
                    }
                }
            }
        }

        // 4. Hourly timeline, over the derived visible range
        items(hoursRange, key = { "hour_slot_$it" }) { hour ->
            val slotStartMinutes = hour * 60
            val slotEndMinutes = (hour + 1) * 60

            // Find tasks that start in this exact hourly block
            val tasksInSlot = dayTasks.filter { task: TaskBlockEntity ->
                task.startTimeMinutes in slotStartMinutes until slotEndMinutes
            }

            val isCurrentHour = isTodaySelected && currentHourNow == hour

            HourlySlotRow(
                hour = hour,
                isCurrentHour = isCurrentHour,
                currentMinute = if (isCurrentHour) currentMinuteNow else null,
                tasks = tasksInSlot,
                onSlotClick = {
                    viewModel.openAddTaskDialogForSlot(slotStartMinutes)
                },
                onToggleCompletion = { task -> viewModel.toggleTaskCompletion(task) },
                onTogglePin = { task -> viewModel.toggleTaskPin(task) },
                onToggleDefensiveLock = { task -> viewModel.toggleDefensiveLock(task) },
                onStartFocus = { task ->
                    viewModel.startFocusSession(task, task.durationMinutes)
                },
                onMeetingRanLong = { task, extra -> viewModel.handleMeetingRanLong(task, extra) },
                onDeferToTomorrow = { task -> viewModel.snoozeTaskToTomorrow(task) },
                onMoveToBacklog = { task -> viewModel.moveTaskToBacklog(task) },
                onEdit = { task -> viewModel.openAddTaskDialog(task) },
                onDelete = { task -> viewModel.deleteTask(task) },
                onStopRepeating = { task -> viewModel.deleteSeriesFromHere(task) },
                onRescheduleTo = { task, minutes -> viewModel.rescheduleTaskTo(task, minutes) },
                blockItems = uiState.blockItems,
                expandedBlockIds = uiState.expandedBlockIds,
                onToggleItemsExpanded = { id -> viewModel.toggleBlockExpanded(id) },
                onToggleItem = { item, done -> viewModel.setBlockItemDone(item, done) },
                maskTitles = uiState.settings.privacyMaskingEnabled
            )
        }
    }
}

@Composable
private fun HourlySlotRow(
    hour: Int,
    isCurrentHour: Boolean,
    currentMinute: Int?,
    tasks: List<TaskBlockEntity>,
    onSlotClick: () -> Unit,
    onRescheduleTo: (TaskBlockEntity, Int) -> Unit,
    onToggleCompletion: (TaskBlockEntity) -> Unit,
    onTogglePin: (TaskBlockEntity) -> Unit,
    onToggleDefensiveLock: (TaskBlockEntity) -> Unit,
    onStartFocus: (TaskBlockEntity) -> Unit,
    onMeetingRanLong: (TaskBlockEntity, Int) -> Unit,
    onDeferToTomorrow: (TaskBlockEntity) -> Unit,
    onMoveToBacklog: (TaskBlockEntity) -> Unit,
    onEdit: (TaskBlockEntity) -> Unit,
    onDelete: (TaskBlockEntity) -> Unit,
    onStopRepeating: (TaskBlockEntity) -> Unit,
    /**
     * What lives inside each block, keyed by block.
     *
     * Threaded through rather than looked up per row: the hour grid renders every hour of the day,
     * and a subscription per row would be dozens of them for a handful of blocks.
     */
    blockItems: Map<Long, List<BlockItemEntity>>,
    expandedBlockIds: Set<Long>,
    onToggleItemsExpanded: (Long) -> Unit,
    onToggleItem: (BlockItemEntity, Boolean) -> Unit,
    maskTitles: Boolean
) {
    val displayTimeLabel = remember(hour) {
        val displayHour = when {
            hour == 0 -> 12
            hour > 12 -> hour - 12
            else -> hour
        }
        val amPm = if (hour >= 12) "PM" else "AM"
        String.format(Locale.getDefault(), "%02d:00 %s", displayHour, amPm)
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 4.dp),
        verticalAlignment = Alignment.Top
    ) {
        // Left Column: Crisp Tabular Time Label
        Box(
            modifier = Modifier
                .width(64.dp)
                .padding(top = 2.dp)
        ) {
            Text(
                text = displayTimeLabel,
                style = MaterialTheme.typography.labelMedium.copy(
                    fontWeight = if (isCurrentHour) FontWeight.Bold else FontWeight.Medium,
                    fontSize = 12.sp
                ),
                color = if (isCurrentHour) AccentIndigo else Slate400
            )
        }

        // Right Column: Timeline Slot Content & Tasks
        Column(
            modifier = Modifier
                .weight(1f)
                .padding(start = 8.dp)
        ) {
            // Horizontal Guideline with live indicator if current time
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 4.dp),
                contentAlignment = Alignment.CenterStart
            ) {
                HorizontalDivider(
                    thickness = 1.dp,
                    color = if (isCurrentHour) AccentIndigo.copy(alpha = 0.4f) else BorderCrisp
                )

                // Current time red/indigo dot on the guideline
                if (isCurrentHour && currentMinute != null) {
                    Box(
                        modifier = Modifier
                            .size(8.dp)
                            .clip(CircleShape)
                            .background(AccentIndigo)
                    )
                }
            }

            // If tasks are present in this hour, render task cards
            if (tasks.isNotEmpty()) {
                Column(
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.padding(top = 4.dp, bottom = 8.dp)
                ) {
                    tasks.forEach { task ->
                        // The journey to a block belongs on the calendar next to it, not only in
                        // analytics. Travel time was being held open in the schedule and shown
                        // nowhere in the day, so the gap before a block looked like dead space.
                        if (task.travelTimeMinutes > 0) {
                            TravelLegRow(task)
                        }
                        DraggableBlock(
                            task = task,
                            onRescheduleTo = { minutes -> onRescheduleTo(task, minutes) }
                        ) {
                            TaskBlockCard(
                                task = task,
                                onToggleCompletion = { onToggleCompletion(task) },
                                onTogglePin = { onTogglePin(task) },
                                onToggleDefensiveLock = { onToggleDefensiveLock(task) },
                                onStartFocus = { onStartFocus(task) },
                                onMeetingRanLong = { extra -> onMeetingRanLong(task, extra) },
                                onDeferToTomorrow = { onDeferToTomorrow(task) },
                                onMoveToBacklog = { onMoveToBacklog(task) },
                                onEdit = { onEdit(task) },
                                onDelete = { onDelete(task) },
                                onStopRepeating = { onStopRepeating(task) },
                                items = blockItems[task.id].orEmpty(),
                                itemsExpanded = task.id in expandedBlockIds,
                                onToggleItemsExpanded = { onToggleItemsExpanded(task.id) },
                                onToggleItem = onToggleItem,
                                maskTitle = maskTitles
                            )
                        }
                    }
                }
            } else {
                // Empty Hour Slot with clean tap-to-add action
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(44.dp)
                        .padding(vertical = 2.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .clickable(onClick = onSlotClick)
                        .testTag("slot_add_$hour"),
                    shape = RoundedCornerShape(8.dp),
                    color = Color.Transparent,
                    border = BorderStroke(1.dp, Slate200.copy(alpha = 0.5f))
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(horizontal = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Add,
                            contentDescription = "Add task at $displayTimeLabel",
                            tint = Slate400,
                            modifier = Modifier.size(14.dp)
                        )
                        Text(
                            text = "Add block at $displayTimeLabel",
                            style = MaterialTheme.typography.bodySmall.copy(fontSize = 11.sp),
                            color = Slate450
                        )
                    }
                }
            }
        }
    }
}

/**
 * Wraps a block so it can be picked up and moved to another time.
 *
 * Long-press to lift, drag to move. A long press rather than a plain drag because the grid is
 * inside a vertically scrolling list, and a bare drag gesture would fight the scroll — pressing
 * first is what tells the two apart.
 *
 * A pinned block refuses to move: the pin is a promise that Auto-Schedule will not move it, and a
 * gesture that quietly overrode that would make the pin meaningless. Everything else lifts.
 */
@Composable
private fun DraggableBlock(
    task: TaskBlockEntity,
    onRescheduleTo: (Int) -> Unit,
    content: @Composable () -> Unit
) {
    val haptics = LocalHapticFeedback.current
    val density = LocalDensity.current
    val pxPerHour = with(density) { DragReschedule.DP_PER_HOUR.dp.toPx() }

    var dragPx by remember(task.id) { mutableFloatStateOf(0f) }
    var isDragging by remember(task.id) { mutableStateOf(false) }

    val proposedStart = DragReschedule.startForDrag(
        originalStartMinutes = task.startTimeMinutes,
        dragPx = dragPx,
        pxPerHour = pxPerHour,
        durationMinutes = task.durationMinutes
    )

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .zIndex(if (isDragging) 1f else 0f)
            .offset { IntOffset(0, dragPx.roundToInt()) }
            .pointerInput(task.id, task.isPinned) {
                if (task.isPinned) return@pointerInput
                detectDragGesturesAfterLongPress(
                    onDragStart = {
                        isDragging = true
                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                    },
                    onDrag = { change, amount ->
                        change.consume()
                        dragPx += amount.y
                    },
                    onDragEnd = {
                        isDragging = false
                        val landedOn = DragReschedule.startForDrag(
                            task.startTimeMinutes, dragPx, pxPerHour, task.durationMinutes
                        )
                        dragPx = 0f
                        if (DragReschedule.isRealMove(task.startTimeMinutes, landedOn)) {
                            onRescheduleTo(landedOn)
                        }
                    },
                    onDragCancel = {
                        isDragging = false
                        dragPx = 0f
                    }
                )
            }
    ) {
        content()

        // The time it will land on, following the finger. Dragging without this is guesswork.
        if (isDragging) {
            Surface(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(top = 6.dp, end = 10.dp),
                shape = RoundedCornerShape(8.dp),
                color = Slate900
            ) {
                Text(
                    text = TravelTimeManager.formatMinutesToTime(proposedStart),
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                    color = Color.White
                )
            }
        }
    }
}

/**
 * The journey that has to happen before a block starts: how long, how far, and when to leave.
 *
 * Only rendered for a block that actually carries a measured or entered travel time -- the app
 * never invents one, so an empty leg means "we do not know", not "no distance".
 */
@Composable
private fun TravelLegRow(task: TaskBlockEntity) {
    val departure = (task.startTimeMinutes - task.travelTimeMinutes).coerceAtLeast(0)
    val origin = task.originLocation.trim().ifBlank { "your last stop" }
    val destination = task.location.trim().ifBlank { "there" }
    val distance = task.distanceKm
        ?.takeIf { it > 0.0 }
        ?.let { " · ${TravelTimeManager.formatDistance(it)}" }
        .orEmpty()

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(Slate100)
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Text(text = TravelTimeManager.getTravelModeEmoji(task.travelMode), fontSize = 14.sp)
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = "${task.travelTimeMinutes}m to $destination$distance",
                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold, fontSize = 12.sp),
                color = Slate900,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = "from $origin",
                style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp),
                color = Slate500,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        Text(
            text = "Leave ${TravelTimeManager.formatMinutesToTime(departure)}",
            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold, fontSize = 11.sp),
            color = Slate700,
            maxLines = 1
        )
    }
}

private data class DayInfo(
    val dayName: String,
    val dayNumber: String,
    val dateString: String
)

private fun generateWeekDays(centerDate: String): List<DayInfo> {
    val sdf = SimpleDateFormat("yyyy-MM-dd", Locale.US)
    val cal = Calendar.getInstance()
    try {
        cal.time = sdf.parse(centerDate) ?: Date()
    } catch (e: Exception) {
        cal.time = Date()
    }

    // Set to Monday of the week
    cal.firstDayOfWeek = Calendar.MONDAY
    cal.set(Calendar.DAY_OF_WEEK, Calendar.MONDAY)

    val days = mutableListOf<DayInfo>()
    val dayNameFormat = SimpleDateFormat("EEE", Locale.getDefault())
    val dayNumFormat = SimpleDateFormat("d", Locale.getDefault())

    for (i in 0 until 7) {
        val dStr = sdf.format(cal.time)
        days.add(
            DayInfo(
                dayName = dayNameFormat.format(cal.time),
                dayNumber = dayNumFormat.format(cal.time),
                dateString = dStr
            )
        )
        cal.add(Calendar.DAY_OF_MONTH, 1)
    }
    return days
}

/**
 * Header rows that precede the hour grid in the calendar's LazyColumn (top bar, week strip,
 * metrics). Auto-scroll skips past them to land on the current hour.
 */
private const val HEADER_ITEM_COUNT = 3
