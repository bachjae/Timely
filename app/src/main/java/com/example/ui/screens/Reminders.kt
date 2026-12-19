package com.example.ui.screens

import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.Role

import androidx.compose.ui.semantics.semantics

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.material.icons.rounded.CheckBox
import androidx.compose.material.icons.rounded.CheckBoxOutlineBlank
import androidx.compose.material.icons.rounded.Checklist
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.Place
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.Schedule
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
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.local.ReminderEntity
import com.example.domain.reminders.QuickAddParser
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
import com.example.ui.viewmodel.ReminderShortcut
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/** Human label for a reminder's due time, e.g. "Today 6:30 PM", "Tomorrow", "Mon 12 Jan 9:00 AM". */
fun dueLabel(r: ReminderEntity, zone: ZoneId = ZoneId.systemDefault()): String? {
    val due = r.dueAtMillis ?: return null
    val dt = Instant.ofEpochMilli(due).atZone(zone).toLocalDateTime()
    val day = Dates.relativeDay(dt.toLocalDate())
    return if (r.isAllDay) day else "$day ${Dates.formatTime(dt.toLocalTime())}"
}

/**
 * What quick add understood, read before sending: "Event · Tomorrow 7:00–8:00 AM · Gym ·
 * Exercise". Shows the category only once something else was understood, so plain text stays quiet.
 */
fun parsedLabel(result: QuickAddParser.Result): String? {
    if (!result.hasInterpretation) return null
    val parts = mutableListOf<String>()
    // Blocks can't repeat yet, so a repeating line is saved as a reminder: say so.
    if (result.isEvent && result.repeatRule == Repeat.NONE) parts += "Event"
    result.dueAt?.let { dt ->
        val day = Dates.relativeDay(dt.toLocalDate())
        val end = result.endAt?.takeIf { !result.isAllDay }?.let { "–${Dates.formatTime(it.toLocalTime())}" }.orEmpty()
        parts += if (result.isAllDay) day else "$day ${Dates.formatTime(dt.toLocalTime())}$end"
    }
    if (result.dueAt == null) result.durationMinutes?.let { parts += Dates.formatDuration(it) }
    result.place?.let { parts += it }
    if (result.repeatRule != Repeat.NONE) parts += Repeat.label(result.repeatRule, result.repeatDetail)
    parts += result.category
    return parts.joinToString(" · ")
}

/**
 * Samsung Reminder-style quick add: type naturally, the parsed date shows as a chip, the
 * Time/Place/Repeat/Image/Checklist chips open the full editor with that field focused.
 */
@Composable
fun QuickAddComposer(planner: PlannerViewModel, modifier: Modifier = Modifier) {
    val focusManager = LocalFocusManager.current
    var text by rememberSaveable { mutableStateOf("") }
    var focused by remember { mutableStateOf(false) }
    val chrome by planner.chrome.collectAsState()
    val requester = remember { FocusRequester() }
    LaunchedEffect(chrome.focusQuickAdd) {
        if (chrome.focusQuickAdd) {
            requester.requestFocus()
            planner.quickAddFocused()
        }
    }
    val smart by planner.aiEnabled.collectAsState()
    val parsed = remember(text) { if (text.isBlank()) null else QuickAddParser.parse(text) }

    fun draft(): ReminderEntity {
        val p = parsed
        val zone = ZoneId.systemDefault()
        return ReminderEntity(
            title = p?.title?.ifBlank { text.trim() } ?: text.trim(),
            dueAtMillis = p?.dueAt?.atZone(zone)?.toInstant()?.toEpochMilli(),
            isAllDay = p?.isAllDay ?: false,
            repeatRule = p?.repeatRule ?: Repeat.NONE,
            repeatDetail = p?.repeatDetail ?: "",
            placeName = p?.place.orEmpty()
        )
    }

    fun submit() {
        if (text.isBlank() || chrome.aiBusy) return
        focusManager.clearFocus()
        planner.quickAdd(text.trim(), draft())
        text = ""
    }

    fun openEditor(shortcut: ReminderShortcut) {
        focusManager.clearFocus()
        planner.editReminder(if (text.isBlank()) ReminderEntity(title = "") else draft(), shortcut)
        text = ""
    }

    Column(
        modifier
            .fillMaxWidth()
            .glass(RoundedCornerShape(Radii.Dock), GlassLevel.Two, blur = false)
            .padding(horizontal = Space.l, vertical = Space.s)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.weight(1f).heightIn(min = 40.dp), contentAlignment = Alignment.CenterStart) {
                if (text.isEmpty()) Text(
                    when {
                        chrome.aiBusy -> "Reading that on device…"
                        smart -> "Try “Gym tomorrow 7–8am”"
                        else -> "Add a reminder or event"
                    },
                    style = TimelyType.Body, color = TimelyColors.TextMuted
                )
                val highlighted = remember(text, parsed) {
                    buildAnnotatedString {
                        append(text)
                        parsed?.matched?.forEach { r ->
                            if (r.first >= 0 && r.last < text.length) addStyle(SpanStyle(fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold, color = TimelyColors.Accent), r.first, r.last + 1)
                        }
                    }
                }
                BasicTextField(
                    value = text,
                    maxLines = 3,
                    onValueChange = { text = it },
                    textStyle = TimelyType.Body.copy(color = TimelyColors.TextPrimary),
                    cursorBrush = SolidColor(TimelyColors.Accent),
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = { submit() }),
                    visualTransformation = { androidx.compose.ui.text.input.TransformedText(highlighted, androidx.compose.ui.text.input.OffsetMapping.Identity) },
                    modifier = Modifier.fillMaxWidth().focusRequester(requester).onFocus { focused = it }
                        .semantics { contentDescription = "Quick add" }
                )
            }
            Spacer(Modifier.width(Space.s))
            val canSend = text.isNotBlank() && !chrome.aiBusy
            // 48dp touch target around the 40dp visual circle.
            Box(
                Modifier
                    .size(48.dp)
                    .clip(CircleShape)
                    .clickable(enabled = canSend, role = Role.Button) { submit() }
                    .semantics {
                        contentDescription = if (chrome.aiBusy) "Reading your reminder" else "Add"
                    },
                contentAlignment = Alignment.Center
            ) {
                Box(
                    Modifier.size(40.dp).clip(CircleShape)
                        .background(if (text.isBlank()) TimelyColors.Raised else TimelyColors.Accent),
                    contentAlignment = Alignment.Center
                ) {
                    if (chrome.aiBusy) {
                        CircularProgressIndicator(Modifier.size(18.dp), color = TimelyColors.Accent, strokeWidth = 2.dp)
                    } else {
                        Icon(
                            Icons.Rounded.ArrowUpward, null,
                            tint = if (text.isBlank()) TimelyColors.TextDisabled else TimelyColors.Inverse,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
            }
        }
        val label = parsed?.let(::parsedLabel)
        AnimatedVisibility(label != null) {
            Row(
                Modifier.padding(top = Space.s).semantics {
                    contentDescription = "Understood as ${label.orEmpty()}"
                    liveRegion = LiveRegionMode.Polite
                },
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    Modifier.clip(CircleShape).border(1.dp, TimelyColors.Accent.copy(alpha = 0.5f), CircleShape)
                        .padding(horizontal = Space.m, vertical = Space.xs)
                ) { Text(label.orEmpty(), style = TimelyType.Caption, color = TimelyColors.Accent) }
            }
        }
        AnimatedVisibility(focused || text.isNotEmpty()) {
            Row(
                Modifier.padding(top = Space.s).horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(Space.s)
            ) {
                TimelyChip("Time", icon = Icons.Rounded.Schedule) { openEditor(ReminderShortcut.TIME) }
                TimelyChip("Place", icon = Icons.Rounded.Place) { openEditor(ReminderShortcut.PLACE) }
                TimelyChip("Repeat", icon = Icons.Rounded.Repeat) { openEditor(ReminderShortcut.REPEAT) }
                TimelyChip("Image", icon = Icons.Rounded.Image) { openEditor(ReminderShortcut.IMAGE) }
                TimelyChip("Checklist", icon = Icons.Rounded.Checklist) { openEditor(ReminderShortcut.CHECKLIST) }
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
            if (state.dismissDirection == SwipeToDismissBoxValue.Settled) return@SwipeToDismissBox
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
                .clickable(onClickLabel = "Edit reminder", role = Role.Button) { planner.editReminder(r) }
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
                    if (r.placeTrigger != ReminderEntity.TRIGGER_NONE && r.placeName.isNotBlank()) {
                        add((if (r.placeTrigger == ReminderEntity.TRIGGER_ARRIVE) "Arrive · " else "Leave · ") + r.placeName)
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
