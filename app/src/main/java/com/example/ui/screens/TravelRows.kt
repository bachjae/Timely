package com.example.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Navigation
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.local.TaskBlockEntity
import com.example.domain.displayTitle
import com.example.domain.time.Dates
import com.example.domain.travel.TravelLeg
import com.example.domain.travel.TravelPlanner
import com.example.domain.travel.TravelSource
import com.example.domain.travel.TravelTargets
import com.example.ui.theme.Radii
import com.example.ui.theme.Space
import com.example.ui.theme.TimelyColors
import com.example.ui.theme.TimelyType
import com.example.ui.viewmodel.NavigateRequest
import com.example.ui.viewmodel.PlannerViewModel

/** One row of a day's timeline, in the order it is drawn. */
sealed interface TimelineItem {
    data class Block(val task: TaskBlockEntity) : TimelineItem
    data class Travel(val leg: TravelLeg) : TimelineItem
    data class Free(val start: Int, val minutes: Int) : TimelineItem
    data class Now(val minute: Int) : TimelineItem
}

private fun TravelLeg.arrivesAt(task: TaskBlockEntity) =
    if (targetTaskId != 0L) targetTaskId == task.id
    else task.id == 0L && arriveMinutes == task.startTimeMinutes

/**
 * Blocks in start order, each journey straight before the block it leads to. Free time (30 minutes
 * or more) ends when you have to leave, not when the block starts. A null [dayStart] leaves out
 * free time, a null [nowMinute] the now-line.
 */
fun timelineItems(
    blocks: List<TaskBlockEntity>,
    legs: List<TravelLeg>,
    dayStart: Int?,
    dayEnd: Int,
    nowMinute: Int?
): List<TimelineItem> {
    val items = mutableListOf<TimelineItem>()
    val sorted = blocks.sortedBy { it.startTimeMinutes }
    var cursor = dayStart ?: 0
    var nowPlaced = nowMinute == null
    for (task in sorted) {
        val leg = legs.firstOrNull { it.arrivesAt(task) }
        val freeUntil = leg?.leaveMinutes ?: task.startTimeMinutes
        if (!nowPlaced && nowMinute!! < freeUntil) {
            if (nowMinute >= cursor) items += TimelineItem.Now(nowMinute)
            nowPlaced = true
        }
        if (dayStart != null && freeUntil - cursor >= 30) items += TimelineItem.Free(cursor, freeUntil - cursor)
        if (leg != null) items += TimelineItem.Travel(leg)
        // On the way: the now-line sits between the journey and the block it leads to.
        if (!nowPlaced && nowMinute!! < task.startTimeMinutes) {
            if (nowMinute >= cursor) items += TimelineItem.Now(nowMinute)
            nowPlaced = true
        }
        items += TimelineItem.Block(task)
        cursor = maxOf(cursor, task.startTimeMinutes + task.durationMinutes)
    }
    if (!nowPlaced && sorted.isNotEmpty() && nowMinute!! in cursor..dayEnd) items += TimelineItem.Now(nowMinute)
    return items
}

/** The journeys on [date], with privacy masking applied. Empty when automatic travel is off. */
@Composable
fun rememberDayLegs(planner: PlannerViewModel, date: String): List<TravelLeg> {
    val tasks by planner.tasks.collectAsState()
    val places by planner.places.collectAsState()
    val position by planner.travelPosition.collectAsState()
    val departures by planner.departuresByKey.collectAsState()
    val now by planner.now.collectAsState()
    val settings by planner.settings.collectAsState()
    return remember(date, tasks, places, position, departures, now, settings) {
        val s = settings
        if (s?.autoTravelEnabled == false) return@remember emptyList()
        val clock = Dates.toLocalDateTime(now)
        val legs = TravelPlanner.withDepartures(
            date,
            TravelPlanner.legs(
                date, tasks, TravelPlanner.homeOf(places), position,
                Dates.format(clock.toLocalDate()), clock.hour * 60 + clock.minute,
                s?.leaveBufferMinutes ?: 10
            ),
            departures
        )
        if (s?.privacyMaskingEnabled == true) legs.masked(tasks) else legs
    }
}

/** Hides the titles and places of imported events wherever a journey would repeat them. */
private fun List<TravelLeg>.masked(tasks: List<TaskBlockEntity>): List<TravelLeg> {
    val imported = tasks.filter { it.calendarSubscriptionId != 0L }
    val ids = imported.map { it.id }.toSet()
    val places = imported.filter(TravelPlanner::isLocated).map { TravelPlanner.placeName(it).lowercase() }.toSet()
    return map { leg ->
        val target = leg.targetTaskId in ids
        leg.copy(
            targetTitle = if (target) "Busy" else leg.targetTitle,
            destinationName = if (target) "Busy" else leg.destinationName,
            originName = if (leg.originName.lowercase() in places) "Busy" else leg.originName
        )
    }
}

fun travelVerb(mode: String) = when (mode.uppercase()) {
    "WALKING" -> "Walk"
    "CYCLING" -> "Cycle"
    "TRANSIT" -> "Transit"
    else -> "Drive"
}

/** "20 min · leave 9:10 AM · est.", or why there is no time. Never a made-up number. */
fun travelDetail(leg: TravelLeg): String {
    val minutes = leg.travelMinutes
    val leave = leg.leaveMinutes
    if (minutes == null || leave == null) return leg.problem ?: TravelPlanner.PROBLEM_UNKNOWN
    return Dates.formatDuration(minutes) +
        " · leave ${Dates.formatTime(leave)}" +
        (if (leave < 0) " the day before" else "") +
        when (leg.source) {
            TravelSource.MEASURED -> ""
            TravelSource.USER -> " · your time"
            else -> " · est."
        }
}

/** A journey between two places. Tap for directions, or to fill in what's missing. */
@Composable
fun TravelLegRow(leg: TravelLeg, onNavigate: (() -> Unit)?, onFix: () -> Unit, modifier: Modifier = Modifier) {
    val known = leg.travelMinutes != null && leg.leaveMinutes != null
    val navigate = onNavigate.takeIf { known }
    val name = leg.destinationName.ifBlank { leg.targetTitle }
    Row(
        modifier
            .fillMaxWidth()
            .heightIn(min = 52.dp)
            .clip(RoundedCornerShape(Radii.Field))
            .clickable(onClick = navigate ?: onFix)
            .padding(vertical = Space.xs),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(Modifier.width(72.dp)) {
            Icon(modeIcon(leg.travelMode), null, tint = TimelyColors.TextSecondary, modifier = Modifier.size(20.dp))
        }
        Column(Modifier.weight(1f)) {
            Text(
                "${travelVerb(leg.travelMode)} to $name",
                style = TimelyType.Label, color = TimelyColors.TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis
            )
            Text(
                travelDetail(leg), style = TimelyType.Caption,
                color = if (known) TimelyColors.TextMuted else TimelyColors.TextPrimary
            )
            val conflict = leg.problem.takeIf { known }
            if (conflict != null) Text(conflict, style = TimelyType.Caption, color = TimelyColors.Accent)
        }
        if (navigate != null) {
            Spacer(Modifier.width(Space.s))
            Icon(Icons.Rounded.Navigation, "Navigate", tint = TimelyColors.TextSecondary, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(Space.m))
        }
    }
}

/** Directions to the block a journey leads to; null when the block has no coordinates. */
fun legNavigate(leg: TravelLeg, blocks: List<TaskBlockEntity>): NavigateRequest? {
    val block = blocks.firstOrNull { leg.arrivesAt(it) } ?: return null
    val lat = block.latitude ?: return null
    val lon = block.longitude ?: return null
    return NavigateRequest(
        latitude = lat,
        longitude = lon,
        // A masked leg already says "Busy"; don't put the real place back.
        name = leg.destinationName.ifBlank { block.displayTitle(false) },
        mode = leg.travelMode,
        targetKey = block.id.takeIf { it != 0L }?.let(TravelTargets::taskKey)
    )
}
