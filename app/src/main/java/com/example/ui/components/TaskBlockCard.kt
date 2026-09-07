package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.MoreTime
import androidx.compose.material.icons.outlined.PushPin
import androidx.compose.material.icons.outlined.Redo
import androidx.compose.material.icons.outlined.Repeat
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.local.BlockItemEntity
import com.example.domain.schedule.BlockItinerary
import com.example.domain.schedule.Recurrence
import com.example.data.local.TaskBlockEntity
import com.example.domain.displayTitle
import com.example.domain.engine.TravelTimeManager
import com.example.ui.theme.AccentEmerald
import com.example.ui.theme.AccentEmeraldBg
import com.example.ui.theme.AccentEmeraldBorder
import com.example.ui.theme.AccentIndigo
import com.example.ui.theme.AccentIndigoBg
import com.example.ui.theme.AccentIndigoBorder
import com.example.ui.theme.AccentSky
import com.example.ui.theme.AccentSkyBg
import com.example.ui.theme.AccentSkyBorder
import com.example.ui.theme.AccentViolet
import com.example.ui.theme.AccentVioletBg
import com.example.ui.theme.AccentVioletBorder
import com.example.ui.theme.AccentAmber
import com.example.ui.theme.AccentAmberBg
import com.example.ui.theme.AccentAmberBorder
import com.example.ui.theme.Slate100
import com.example.ui.theme.Slate200
import com.example.ui.theme.OnIndigoTint
import com.example.ui.theme.OnNeutralTint
import com.example.ui.theme.Slate400
import com.example.ui.theme.Slate450
import com.example.ui.theme.Slate500
import com.example.ui.theme.Slate700
import com.example.ui.theme.Slate900
import java.util.Locale

@Composable
fun TaskBlockCard(
    task: TaskBlockEntity,
    onToggleCompletion: () -> Unit,
    onTogglePin: () -> Unit,
    onToggleDefensiveLock: () -> Unit,
    onStartFocus: () -> Unit,
    onMeetingRanLong: (Int) -> Unit,
    onDeferToTomorrow: () -> Unit,
    onMoveToBacklog: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
    /** Ends a repeating series here. Only offered on a block that is part of one. */
    onStopRepeating: () -> Unit = {},
    modifier: Modifier = Modifier,
    maskTitle: Boolean = false,
    /** What the user listed inside this block. Never scheduled in its own right -- see BlockItinerary. */
    items: List<BlockItemEntity> = emptyList(),
    itemsExpanded: Boolean = false,
    onToggleItemsExpanded: () -> Unit = {},
    onToggleItem: (BlockItemEntity, Boolean) -> Unit = { _, _ -> }
) {
    var menuExpanded by remember { mutableStateOf(false) }

    // Category accent: the fill/rail colour, its pale badge background, its border, and the text
    // colour that is legible *on* that background. Indigo and the neutral fallback need a darker
    // text variant than their rail colour -- AccentIndigo on AccentIndigoBg measured 3.55:1,
    // under the 4.5:1 AA floor for the 10sp label drawn on it.
    val (accentColor, badgeBg, badgeBorder, badgeText) = when (task.category.lowercase()) {
        "deep work", "deep" ->
            CategoryPalette(AccentIndigo, AccentIndigoBg, AccentIndigoBorder, OnIndigoTint)
        "health", "exercise", "wellness" ->
            CategoryPalette(AccentEmerald, AccentEmeraldBg, AccentEmeraldBorder, AccentEmerald)
        "essential", "urgent", "deadline" ->
            CategoryPalette(AccentAmber, AccentAmberBg, AccentAmberBorder, AccentAmber)
        "work", "collab", "meeting" ->
            CategoryPalette(AccentSky, AccentSkyBg, AccentSkyBorder, AccentSky)
        "personal", "routine", "home", "relationship" ->
            CategoryPalette(AccentViolet, AccentVioletBg, AccentVioletBorder, AccentViolet)
        else ->
            CategoryPalette(Slate500, Slate100, Slate200, OnNeutralTint)
    }

    val startHours = (task.startTimeMinutes / 60) % 24
    val startMins = task.startTimeMinutes % 60
    val endMinutesTotal = task.startTimeMinutes + task.durationMinutes
    val endHours = (endMinutesTotal / 60) % 24
    val endMins = endMinutesTotal % 60

    val timeString = String.format(Locale.getDefault(), "%02d:%02d %s – %02d:%02d %s",
        if (startHours == 0) 12 else if (startHours > 12) startHours - 12 else startHours,
        startMins,
        if (startHours >= 12) "PM" else "AM",
        if (endHours == 0) 12 else if (endHours > 12) endHours - 12 else endHours,
        endMins,
        if (endHours >= 12) "PM" else "AM"
    )

    val durationText = if (task.durationMinutes >= 60) {
        val h = task.durationMinutes / 60
        val m = task.durationMinutes % 60
        if (m == 0) "${h}h" else "${h}h ${m}m"
    } else {
        "${task.durationMinutes}m"
    }

    Card(
        modifier = modifier
            .fillMaxWidth()
            .testTag("task_card_${task.id}"),
        colors = CardDefaults.cardColors(
            containerColor = if (task.isCompleted) Color(0xFFFAFAFA) else Color.White
        ),
        shape = RoundedCornerShape(20.dp),
        border = BorderStroke(1.dp, if (task.isCompleted) Color(0xFFF1F5F9) else Slate200),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(IntrinsicSize.Min)
        ) {
            // Category Color Accent Strip on Left Border
            Box(
                modifier = Modifier
                    .width(4.dp)
                    .fillMaxHeight()
                    .background(if (task.isCompleted) Slate300 else accentColor)
            )

            Column(
                modifier = Modifier
                    .weight(1f)
                    .padding(horizontal = 16.dp, vertical = 12.dp)
            ) {
                // Top Meta Row: Time Range, Duration Badge, Status Indicators
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = timeString,
                            style = MaterialTheme.typography.labelMedium.copy(
                                fontWeight = FontWeight.Medium,
                                fontSize = 12.sp
                            ),
                            color = if (task.isCompleted) Slate400 else Slate500
                        )

                        // Duration Badge
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = Slate100,
                            border = BorderStroke(1.dp, Slate200)
                        ) {
                            Text(
                                text = durationText,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontWeight = FontWeight.SemiBold,
                                    fontSize = 11.sp
                                ),
                                color = if (task.isCompleted) Slate400 else Slate700
                            )
                        }

                        // Category Tag
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = if (task.isCompleted) Slate100 else badgeBg,
                            border = BorderStroke(1.dp, if (task.isCompleted) Slate200 else badgeBorder)
                        ) {
                            Text(
                                text = task.category,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontWeight = FontWeight.Medium,
                                    fontSize = 10.sp
                                ),
                                color = if (task.isCompleted) Slate450 else badgeText
                            )
                        }
                    }

                    // Pinned / Defensive Lock Icons
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        if (task.isPinned) {
                            Icon(
                                imageVector = Icons.Filled.PushPin,
                                contentDescription = "Pinned",
                                tint = AccentIndigo,
                                modifier = Modifier.size(14.dp)
                            )
                        }
                        if (task.isDefensiveLocked) {
                            Icon(
                                imageVector = Icons.Filled.Lock,
                                contentDescription = "Defensive Lock (Busy)",
                                tint = AccentAmber,
                                modifier = Modifier.size(14.dp)
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(6.dp))

                // Title and Actions Row
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    // Checkbox + Title
                    Row(
                        modifier = Modifier.weight(1f),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        // Accessible Checkbox (touch target >= 48.dp)
                        Box(
                            modifier = Modifier
                                .size(48.dp)
                                .testTag("task_checkbox_${task.id}")
                                .clickable(onClick = onToggleCompletion),
                            contentAlignment = Alignment.Center
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(22.dp)
                                    .clip(RoundedCornerShape(6.dp))
                                    .background(if (task.isCompleted) AccentEmerald else Color.Transparent)
                                    .border(
                                        width = 1.5.dp,
                                        color = if (task.isCompleted) AccentEmerald else Slate300,
                                        shape = RoundedCornerShape(6.dp)
                                    ),
                                contentAlignment = Alignment.Center
                            ) {
                                if (task.isCompleted) {
                                    Icon(
                                        imageVector = Icons.Filled.Check,
                                        contentDescription = "Completed",
                                        tint = Color.White,
                                        modifier = Modifier.size(14.dp)
                                    )
                                }
                            }
                        }

                        // Task Title
                        Text(
                            text = task.displayTitle(maskTitle),
                            style = MaterialTheme.typography.titleMedium.copy(
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 15.sp,
                                textDecoration = if (task.isCompleted) TextDecoration.LineThrough else TextDecoration.None
                            ),
                            color = if (task.isCompleted) Slate400 else Slate900,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    // Action Controls: Focus Play + More Menu
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(0.dp)
                    ) {
                        if (!task.isCompleted) {
                            IconButton(
                                onClick = onStartFocus,
                                modifier = Modifier
                                    .size(48.dp)
                                    .testTag("task_focus_${task.id}")
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.PlayArrow,
                                    contentDescription = "Start Focus",
                                    tint = AccentIndigo,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }

                        Box {
                            IconButton(
                                onClick = { menuExpanded = true },
                                modifier = Modifier
                                    .size(48.dp)
                                    .testTag("task_menu_${task.id}")
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.MoreVert,
                                    contentDescription = "Options",
                                    tint = Slate500,
                                    modifier = Modifier.size(20.dp)
                                )
                            }

                            DropdownMenu(
                                expanded = menuExpanded,
                                onDismissRequest = { menuExpanded = false }
                            ) {
                                DropdownMenuItem(
                                    text = { Text("Start Focus Sprint") },
                                    onClick = {
                                        menuExpanded = false
                                        onStartFocus()
                                    },
                                    leadingIcon = { Icon(Icons.Filled.PlayArrow, contentDescription = null) }
                                )
                                DropdownMenuItem(
                                    text = { Text(if (task.isPinned) "Unpin" else "Pin to slot") },
                                    onClick = {
                                        menuExpanded = false
                                        onTogglePin()
                                    },
                                    leadingIcon = { Icon(if (task.isPinned) Icons.Filled.PushPin else Icons.Outlined.PushPin, contentDescription = null) }
                                )
                                DropdownMenuItem(
                                    text = { Text(if (task.isDefensiveLocked) "Unlock time" else "Defensive lock (Busy)") },
                                    onClick = {
                                        menuExpanded = false
                                        onToggleDefensiveLock()
                                    },
                                    leadingIcon = { Icon(if (task.isDefensiveLocked) Icons.Filled.Lock else Icons.Filled.LockOpen, contentDescription = null) }
                                )
                                DropdownMenuItem(
                                    text = { Text("Meeting ran long (+30m)") },
                                    onClick = {
                                        menuExpanded = false
                                        onMeetingRanLong(30)
                                    },
                                    leadingIcon = { Icon(Icons.Outlined.MoreTime, contentDescription = null) }
                                )
                                DropdownMenuItem(
                                    text = { Text("Defer to Tomorrow") },
                                    onClick = {
                                        menuExpanded = false
                                        onDeferToTomorrow()
                                    },
                                    leadingIcon = { Icon(Icons.Outlined.Redo, contentDescription = null) }
                                )
                                DropdownMenuItem(
                                    text = { Text("Move to Backlog") },
                                    onClick = {
                                        menuExpanded = false
                                        onMoveToBacklog()
                                    }
                                )
                                DropdownMenuItem(
                                    text = { Text("Edit Task") },
                                    onClick = {
                                        menuExpanded = false
                                        onEdit()
                                    },
                                    leadingIcon = { Icon(Icons.Outlined.Edit, contentDescription = null) }
                                )
                                if (Recurrence.isPartOfSeries(task)) {
                                    DropdownMenuItem(
                                        text = { Text("Stop repeating from here") },
                                        onClick = {
                                            menuExpanded = false
                                            onStopRepeating()
                                        },
                                        leadingIcon = { Icon(Icons.Outlined.Repeat, contentDescription = null) },
                                        modifier = Modifier.testTag("btn_stop_repeating_${task.id}")
                                    )
                                }
                                DropdownMenuItem(
                                    text = { Text("Delete", color = MaterialTheme.colorScheme.error) },
                                    onClick = {
                                        menuExpanded = false
                                        onDelete()
                                    },
                                    leadingIcon = { Icon(Icons.Outlined.Delete, contentDescription = null, tint = MaterialTheme.colorScheme.error) }
                                )
                            }
                        }
                    }
                }

                // Description (if present)
                if (task.description.isNotBlank()) {
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = task.description,
                        style = MaterialTheme.typography.bodyMedium.copy(fontSize = 13.sp),
                        color = if (task.isCompleted) Slate400 else Slate500,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                // Location & Commute Info (OpenStreetMap geocoded)
                if (task.location.isNotBlank() || task.travelTimeMinutes > 0) {
                    Spacer(modifier = Modifier.height(6.dp))
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        if (task.location.isNotBlank()) {
                            Text(
                                text = "📍 ${task.location}",
                                style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp),
                                color = Slate500
                            )
                        }
                        if (task.travelTimeMinutes > 0) {
                            val depMinutes = (task.startTimeMinutes - task.travelTimeMinutes).coerceAtLeast(0)
                            val depTime = TravelTimeManager.formatMinutesToTime(depMinutes)
                            val modeEmoji = TravelTimeManager.getTravelModeEmoji(task.travelMode)
                            Text(
                                text = "$modeEmoji ${task.travelTimeMinutes}m travel (leave $depTime)",
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontWeight = FontWeight.SemiBold,
                                    fontSize = 11.sp
                                ),
                                color = AccentSky
                            )
                        }
                    }
                }

                // What is inside the block. Collapsed to a count by default: the card is a summary
                // of the day and a five-line checklist on every row would bury the day itself.
                if (items.isNotEmpty()) {
                    val done = items.count { it.isDone }
                    Spacer(modifier = Modifier.height(8.dp))
                    Row(
                        modifier = Modifier
                            .clickable { onToggleItemsExpanded() }
                            .testTag("btn_block_items_${task.id}"),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = "☰ $done/${items.size} inside",
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 11.sp
                            ),
                            color = if (done == items.size) AccentEmerald else Slate500
                        )
                        Text(
                            text = if (itemsExpanded) "▴" else "▾",
                            style = MaterialTheme.typography.labelSmall,
                            color = Slate400
                        )
                    }

                    if (itemsExpanded) {
                        // Laid out rather than merely listed: an item with a length falls at a real
                        // minute inside the block, and one somewhere else has a journey before it.
                        // Seeing "11:20, after 20m to the bank" is the difference between a
                        // checklist and a plan.
                        val itinerary = remember(task, items) {
                            BlockItinerary.layOut(task, items, startingAt = task.location)
                        }
                        val startsAt = itinerary.placements.associateBy({ it.item.id }, { it })

                        if (!itinerary.fits) {
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = "⚠ ${itinerary.overflowMinutes}m more than this block holds",
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontWeight = FontWeight.SemiBold,
                                    fontSize = 10.sp
                                ),
                                color = AccentAmber,
                                modifier = Modifier.testTag("text_block_overflow_${task.id}")
                            )
                        }

                        Spacer(modifier = Modifier.height(4.dp))
                        // Shown in the order they will actually happen, not the order they were
                        // typed: a task pinned to 2:15 sits where 2:15 falls, and the flexible
                        // ones read in the sequence the block will run them.
                        val running = itinerary.placements.map { it.item } + itinerary.untimed
                        running.forEach { item ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { onToggleItem(item, !item.isDone) }
                                    .padding(vertical = 3.dp)
                                    .testTag("row_block_item_${item.id}"),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text(
                                    text = if (item.isDone) "☑" else "☐",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = if (item.isDone) AccentEmerald else Slate400
                                )
                                Text(
                                    text = item.title,
                                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 12.sp),
                                    color = if (item.isDone) Slate400 else Slate700,
                                    textDecoration = if (item.isDone) TextDecoration.LineThrough else null,
                                    modifier = Modifier.weight(1f),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                val placement = startsAt[item.id]
                                val isPinned = item.hasFixedTime && item.startTimeMinutes >= 0
                                // A pinned time is a commitment, a flowed one is a consequence.
                                // Drawn differently so a glance tells you which of the two it is.
                                placement?.let {
                                    Text(
                                        text = TravelTimeManager.formatMinutesToTime(it.startMinutes),
                                        style = MaterialTheme.typography.labelSmall.copy(
                                            fontSize = 10.sp,
                                            fontWeight = if (isPinned) FontWeight.Bold else FontWeight.Normal
                                        ),
                                        color = if (isPinned) Slate700 else Slate400,
                                        maxLines = 1,
                                        modifier = Modifier.testTag("text_item_time_${item.id}")
                                    )
                                }
                                val detail = listOfNotNull(
                                    placement?.travelBeforeMinutes?.takeIf { it > 0 }?.let { "+${it}m" },
                                    item.location.takeIf { it.isNotBlank() },
                                    item.durationMinutes.takeIf { it > 0 }?.let { "${it}m" }
                                ).joinToString(" · ")
                                if (detail.isNotEmpty()) {
                                    Text(
                                        text = detail,
                                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                                        color = Slate400,
                                        maxLines = 1
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

val Slate300 = Color(0xFFCBD5E1)

/**
 * A category's four related colours: the rail/icon fill, its pale badge background, the badge
 * border, and the text colour that clears WCAG AA against that background. The last of these is
 * not always the same as the fill -- indigo and the neutral fallback need a darker text variant.
 */
private data class CategoryPalette(
    val accent: Color,
    val badgeBackground: Color,
    val badgeBorder: Color,
    val badgeText: Color
)
