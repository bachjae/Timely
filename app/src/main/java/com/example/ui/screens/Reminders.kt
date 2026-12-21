package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Notes
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CheckBox
import androidx.compose.material.icons.rounded.CheckBoxOutlineBlank
import androidx.compose.material.icons.rounded.Checklist
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.Place
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material.icons.rounded.Timelapse
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.Text
import androidx.compose.material3.rememberSwipeToDismissBoxState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import com.example.data.local.ReminderEntity
import com.example.domain.ai.ModelManager
import com.example.domain.reminders.QuickAdd
import com.example.domain.reminders.QuickAddClassifier
import com.example.domain.reminders.QuickAddParser
import com.example.domain.reminders.QuickAddType
import com.example.domain.reminders.ReminderGrouping
import com.example.domain.reminders.Repeat
import com.example.domain.time.Dates
import com.example.ui.components.GlassLevel
import com.example.ui.components.SectionHeader
import com.example.ui.components.TimelyChip
import com.example.ui.components.glass
import com.example.ui.theme.Radii
import com.example.ui.theme.Space
import com.example.ui.theme.TimelyColors
import com.example.ui.theme.TimelyType
import com.example.ui.viewmodel.PlannerViewModel
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId

/** Human label for a reminder's due time, e.g. "Today 6:30 PM", "Tomorrow", "Mon 12 Jan 9:00 AM". */
fun dueLabel(r: ReminderEntity, zone: ZoneId = ZoneId.systemDefault()): String? {
    val due = r.dueAtMillis ?: return null
    val dt = Instant.ofEpochMilli(due).atZone(zone).toLocalDateTime()
    val day = Dates.relativeDay(dt.toLocalDate())
    return if (r.isAllDay) day else "$day ${Dates.formatTime(dt.toLocalTime())}"
}

private fun whenLabel(dt: LocalDateTime, allDay: Boolean): String {
    val day = Dates.relativeDay(dt.toLocalDate())
    return if (allDay) day else "$day ${Dates.formatTime(dt.toLocalTime())}"
}

fun parsedLabel(result: QuickAddParser.Result): String? {
    if (!result.hasInterpretation) return null
    val parts = mutableListOf<String>()
    result.dueAt?.let { parts += whenLabel(it, result.isAllDay) }
    if (result.repeatRule != Repeat.NONE) parts += Repeat.label(result.repeatRule, result.repeatDetail)
    return parts.joinToString(" · ")
}

/** When an event without a stated time starts: the next full hour today, else 09:00. */
fun quickAddEventStart(dueAt: LocalDateTime?, isAllDay: Boolean, now: LocalDateTime): LocalDateTime {
    if (dueAt != null && !isAllDay) return dueAt
    val date = dueAt?.toLocalDate() ?: now.toLocalDate()
    return when {
        date != now.toLocalDate() -> date.atTime(9, 0)
        now.hour >= 23 -> date.plusDays(1).atTime(9, 0)
        else -> date.atTime(now.hour + 1, 0)
    }
}

private fun typeName(type: QuickAddType) = when (type) {
    QuickAddType.REMINDER -> "Reminder"
    QuickAddType.TASK -> "Task"
    QuickAddType.EVENT -> "Event"
}

private fun durationLabel(minutes: Int): String {
    val h = minutes / 60
    val m = minutes % 60
    return when {
        h == 0 -> "$m min"
        m == 0 -> "$h h"
        else -> "$h h $m min"
    }
}

/** What will be saved, before it is saved. Tapping the type chip changes the type. */
@Composable
private fun Understood(q: QuickAdd, onType: (QuickAddType) -> Unit) {
    val isBlock = q.type != QuickAddType.REMINDER
    val now = LocalDateTime.now()
    Row(
        Modifier.padding(top = Space.xs).horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(Space.s)
    ) {
        TimelyChip(
            typeName(q.type),
            Modifier.testTag("quickadd-type"),
            icon = Icons.Rounded.SwapHoriz,
            selected = true,
            onClick = { onType(QuickAddType.entries[(q.type.ordinal + 1) % QuickAddType.entries.size]) }
        )
        val whenText = if (q.type == QuickAddType.EVENT) {
            whenLabel(quickAddEventStart(q.dueAt, q.isAllDay, now), false)
        } else q.dueAt?.let { whenLabel(it, q.isAllDay) }
        if (whenText != null) TimelyChip(whenText, icon = Icons.Rounded.Schedule)
        q.place?.let { place ->
            val prefix = when (q.placeTrigger) {
                ReminderEntity.TRIGGER_ARRIVE -> "Arrive · "
                ReminderEntity.TRIGGER_LEAVE -> "Leave · "
                else -> ""
            }
            TimelyChip(prefix + place, icon = Icons.Rounded.Place)
        }
        if (isBlock) TimelyChip(durationLabel(q.durationMinutes ?: 60), icon = Icons.Rounded.Timelapse)
        if (isBlock) TimelyChip(q.category)
        if (q.repeatRule != Repeat.NONE) {
            TimelyChip(if (isBlock) "Won’t repeat" else Repeat.label(q.repeatRule, q.repeatDetail), icon = Icons.Rounded.Repeat)
        }
    }
}

/**
 * Samsung Reminder-style quick add: type naturally and see what was understood (reminder, task or
 * event, when, where) before saving. The Time/Place/Repeat/Image/Checklist chips open the full
 * reminder editor with the draft filled in.
 */
@Composable
fun QuickAddComposer(planner: PlannerViewModel, modifier: Modifier = Modifier) {
    var text by remember { mutableStateOf("") }
    var pickedType by remember { mutableStateOf<QuickAddType?>(null) }
    var focused by remember { mutableStateOf(false) }
    val chrome by planner.chrome.collectAsState()
    val aiOn by planner.aiEnabled.collectAsState()
    val aiState by planner.aiState.collectAsState()
    val places by planner.places.collectAsState()
    val smart = aiOn && aiState is ModelManager.State.Ready
    val parsed = remember(text, pickedType, places) {
        if (text.isBlank()) null
        else QuickAddClassifier.classify(text, LocalDateTime.now(), places.map { it.name }, pickedType)
    }

    fun draft(): ReminderEntity {
        val p = parsed
        val zone = ZoneId.systemDefault()
        val known = p?.place?.let { name -> places.firstOrNull { it.name.equals(name, ignoreCase = true) } }
        return ReminderEntity(
            title = p?.title?.ifBlank { text.trim() } ?: text.trim(),
            dueAtMillis = p?.dueAt?.atZone(zone)?.toInstant()?.toEpochMilli(),
            isAllDay = p?.isAllDay ?: false,
            repeatRule = p?.repeatRule ?: Repeat.NONE,
            repeatDetail = p?.repeatDetail ?: "",
            placeName = p?.place.orEmpty(),
            placeAddress = known?.address.orEmpty(),
            placeLatitude = known?.latitude,
            placeLongitude = known?.longitude,
            placeTrigger = when {
                known == null -> ReminderEntity.TRIGGER_NONE
                p.placeTrigger != ReminderEntity.TRIGGER_NONE -> p.placeTrigger
                p.dueAt == null -> ReminderEntity.TRIGGER_ARRIVE
                else -> ReminderEntity.TRIGGER_NONE
            }
        )
    }

    fun clear() {
        text = ""
        pickedType = null
    }

    fun submit() {
        if (text.isBlank()) return
        planner.quickAdd(text.trim(), pickedType)
        clear()
    }

    fun openEditor() {
        planner.editReminder(if (text.isBlank()) ReminderEntity(title = "") else draft())
        clear()
    }

    Column(
        modifier
            .fillMaxWidth()
            .glass(RoundedCornerShape(Radii.Dock), GlassLevel.Two, blur = true)
            .padding(horizontal = Space.l, vertical = Space.m)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.weight(1f).heightIn(min = 40.dp), contentAlignment = Alignment.CenterStart) {
                if (text.isEmpty()) Text(
                    when {
                        chrome.aiBusy -> "Reading that on device…"
                        else -> "Add a reminder, task or event"
                    },
                    style = TimelyType.Body, color = TimelyColors.TextMuted
                )
                val highlighted = remember(text, parsed) {
                    buildAnnotatedString {
                        append(text)
                        parsed?.matched?.forEach { r ->
                            if (r.first >= 0 && r.last < text.length) addStyle(SpanStyle(color = TimelyColors.Accent), r.first, r.last + 1)
                        }
                    }
                }
                BasicTextField(
                    value = text,
                    onValueChange = { text = it; if (it.isBlank()) pickedType = null },
                    textStyle = TimelyType.Body.copy(color = TimelyColors.TextPrimary),
                    cursorBrush = SolidColor(TimelyColors.Accent),
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = { submit() }),
                    visualTransformation = { androidx.compose.ui.text.input.TransformedText(highlighted, androidx.compose.ui.text.input.OffsetMapping.Identity) },
                    modifier = Modifier.fillMaxWidth().testTag("quickadd-field").onFocus { focused = it }
                )
            }
            Spacer(Modifier.width(Space.s))
            Box(
                Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(if (text.isBlank()) TimelyColors.Raised else TimelyColors.TextPrimary)
                    .clickable(enabled = text.isNotBlank() && !chrome.aiBusy) { submit() },
                contentAlignment = Alignment.Center
            ) {
                if (chrome.aiBusy) {
                    CircularProgressIndicator(Modifier.size(18.dp), color = TimelyColors.Accent, strokeWidth = 2.dp)
                } else {
                    Icon(
                        if (smart && text.isNotBlank()) Icons.Rounded.AutoAwesome else Icons.Rounded.ArrowUpward, "Add",
                        tint = if (text.isBlank()) TimelyColors.TextDisabled else TimelyColors.Inverse,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
        }
        if (parsed != null) Understood(parsed) { pickedType = it }
        AnimatedVisibility(focused || text.isNotEmpty()) {
            Row(
                Modifier.padding(top = Space.s).horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(Space.s)
            ) {
                TimelyChip("Time", icon = Icons.Rounded.Schedule, onClick = ::openEditor)
                TimelyChip("Place", icon = Icons.Rounded.Place, onClick = ::openEditor)
                TimelyChip("Repeat", icon = Icons.Rounded.Repeat, onClick = ::openEditor)
                TimelyChip("Image", icon = Icons.Rounded.Image, onClick = ::openEditor)
                TimelyChip("Checklist", icon = Icons.Rounded.Checklist, onClick = ::openEditor)
            }
        }
    }
}

private fun Modifier.onFocus(onChange: (Boolean) -> Unit) =
    this.onFocusChanged { onChange(it.isFocused) }

/** Reminder list grouped Today / Scheduled / Places / Completed. */
@Composable
fun ReminderGroups(planner: PlannerViewModel, reminders: List<ReminderEntity>, nowMillis: Long) {
    val groups = remember(reminders, nowMillis / 60_000) { ReminderGrouping.group(reminders, nowMillis) }
    var showCompleted by remember { mutableStateOf(false) }
    if (groups.all { it.items.isEmpty() }) {
        com.example.ui.components.EmptyState(
            Icons.Rounded.CheckBox, "Nothing to remember",
            "Type a reminder below. Try “Call mum tomorrow 6pm”."
        )
        return
    }
    val today = LocalDate.now()
    val zone = ZoneId.systemDefault()
    for (g in groups) {
        if (g.items.isEmpty()) continue
        val completed = g.group == ReminderGrouping.Group.COMPLETED
        SectionHeader(g.group.label, g.items.size, Modifier.padding(top = Space.l)) {
            if (completed) com.example.ui.components.TextAction(if (showCompleted) "Hide" else "Show", { showCompleted = !showCompleted })
        }
        if (completed && !showCompleted) continue
        Column(verticalArrangement = Arrangement.spacedBy(Space.s)) {
            for (r in g.items) {
                androidx.compose.runtime.key(r.id) {
                    ReminderRow(planner, r, ReminderGrouping.isOverdue(r, nowMillis, today, zone))
                }
            }
        }
    }
}

@Composable
fun ReminderRow(planner: PlannerViewModel, r: ReminderEntity, overdue: Boolean) {
    val state = rememberSwipeToDismissBoxState()
    LaunchedEffect(state.currentValue) {
        when (state.currentValue) {
            SwipeToDismissBoxValue.StartToEnd -> { planner.completeReminder(r); state.snapTo(SwipeToDismissBoxValue.Settled) }
            SwipeToDismissBoxValue.EndToStart -> { planner.deleteReminder(r); state.snapTo(SwipeToDismissBoxValue.Settled) }
            else -> Unit
        }
    }
    SwipeToDismissBox(
        state = state,
        backgroundContent = {
            val toEnd = state.dismissDirection == SwipeToDismissBoxValue.StartToEnd
            Row(
                Modifier.fillMaxWidth().height(64.dp).clip(RoundedCornerShape(Radii.Card))
                    .background(if (toEnd) TimelyColors.Raised else TimelyColors.DestructiveFill)
                    .padding(horizontal = Space.xl),
                horizontalArrangement = if (toEnd) Arrangement.Start else Arrangement.End,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(if (toEnd) Icons.Rounded.CheckBox else Icons.Rounded.Delete, null, tint = TimelyColors.TextPrimary)
                Spacer(Modifier.width(Space.s))
                Text(if (toEnd) (if (r.isCompleted) "Reopen" else "Complete") else "Delete", style = TimelyType.Label, color = TimelyColors.TextPrimary)
            }
        }
    ) {
        Row(
            Modifier
                .fillMaxWidth()
                .heightIn(min = 64.dp)
                .glass(RoundedCornerShape(Radii.Card), GlassLevel.One, shadow = false)
                .clickable { planner.editReminder(r) }
                .padding(start = Space.xs, end = Space.l, top = Space.s, bottom = Space.s),
            verticalAlignment = Alignment.CenterVertically
        ) {
            com.example.ui.components.IconAction(
                if (r.isCompleted) Icons.Rounded.CheckBox else Icons.Rounded.CheckBoxOutlineBlank,
                if (r.isCompleted) "Mark not done" else "Mark done",
                { planner.completeReminder(r) },
                tint = if (r.isCompleted) TimelyColors.TextMuted else TimelyColors.TextPrimary
            )
            Column(Modifier.weight(1f)) {
                Text(
                    r.title, style = TimelyType.BodyStrong,
                    color = if (r.isCompleted) TimelyColors.TextMuted else TimelyColors.TextPrimary,
                    textDecoration = if (r.isCompleted) TextDecoration.LineThrough else null,
                    maxLines = 2, overflow = TextOverflow.Ellipsis
                )
                val meta = buildList {
                    dueLabel(r)?.let { add(if (overdue) "Overdue · $it" else it) }
                    if (r.repeatRule != Repeat.NONE) add(Repeat.label(r.repeatRule, r.repeatDetail))
                    if (r.placeName.isNotBlank()) {
                        add(when (r.placeTrigger) {
                            ReminderEntity.TRIGGER_ARRIVE -> "Arrive · "
                            ReminderEntity.TRIGGER_LEAVE -> "Leave · "
                            else -> ""
                        } + r.placeName)
                    }
                    val items = r.checklist.lines().filter { it.isNotBlank() }
                    if (items.isNotEmpty()) add("${items.count { it.startsWith("[x] ") }}/${items.size}")
                }
                if (meta.isNotEmpty()) {
                    Text(
                        meta.joinToString(" · "), style = TimelyType.Caption,
                        color = if (overdue) TimelyColors.TextPrimary else TimelyColors.TextMuted,
                        maxLines = 1, overflow = TextOverflow.Ellipsis
                    )
                }
            }
            if (r.notes.isNotBlank()) Icon(Icons.AutoMirrored.Rounded.Notes, null, tint = TimelyColors.TextMuted, modifier = Modifier.size(16.dp))
        }
    }
}
