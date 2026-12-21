package com.example.domain.engine

import com.example.data.local.HabitEntity
import com.example.data.local.TaskBlockEntity
import com.example.domain.ai.PlanVerifier
import com.example.domain.schedule.WorkHours
import java.time.LocalDate
import kotlin.math.max
import kotlin.math.min

object AutoSchedulerEngine {

    // Morning peak: 8:30 AM (510 min) to 12:00 PM (720 min)
    // Mid-day: 12:30 PM (750 min) to 3:00 PM (900 min)
    // Afternoon: 3:00 PM (900 min) to 6:00 PM (1080 min)
    // Evening: 6:00 PM (1080 min) to 9:30 PM (1290 min)

    data class TimeSlot(val start: Int, val end: Int) {
        val duration: Int get() = end - start
    }

    /**
     * Finds open continuous gaps in the working window, allowing for fixed blocks, their travel
     * lead-in, and their buffers.
     *
     * A window whose end is at or before its start is a shift that runs past midnight, not a
     * mistake -- someone working 10 PM to 6 AM is entitled to say so. It is scanned as two
     * stretches of the same calendar day, evening and early morning, so the times that come back
     * are real clock times rather than minute counts past 1440.
     */
    fun findAvailableSlots(
        existingTasks: List<TaskBlockEntity>,
        dayStartMinutes: Int = 480, // 8:00 AM
        dayEndMinutes: Int = 1290,  // 9:30 PM
        bufferPaddingMinutes: Int = 10
    ): List<TimeSlot> {
        val windows = if (dayEndMinutes > dayStartMinutes) {
            listOf(dayStartMinutes to dayEndMinutes)
        } else {
            listOf(dayStartMinutes to 1440, 0 to dayEndMinutes)
        }

        return windows
            .flatMap { (windowStart, windowEnd) ->
                slotsWithin(existingTasks, windowStart, windowEnd, bufferPaddingMinutes)
            }
            .filter { it.duration >= 15 }
    }

    private fun slotsWithin(
        existingTasks: List<TaskBlockEntity>,
        windowStart: Int,
        windowEnd: Int,
        bufferPaddingMinutes: Int
    ): List<TimeSlot> {
        if (windowEnd <= windowStart) return emptyList()

        val fixedEvents = existingTasks
            .filter { !it.isBacklog && !isAllDayImport(it) }
            .sortedBy { it.startTimeMinutes - max(0, it.travelTimeMinutes) }

        val openSlots = mutableListOf<TimeSlot>()
        var currentPointer = windowStart

        for (event in fixedEvents) {
            val travelLead = if (event.travelTimeMinutes > 0) event.travelTimeMinutes else 0
            val eventStart = max(windowStart, event.startTimeMinutes - travelLead)
            val eventEnd = event.startTimeMinutes + event.durationMinutes +
                (if (event.bufferMinutes > 0) event.bufferMinutes else bufferPaddingMinutes)

            // An event that begins after the window closes must not take the window's tail with it.
            val gapEnd = min(eventStart, windowEnd)
            if (gapEnd > currentPointer + 5) {
                openSlots.add(TimeSlot(currentPointer, gapEnd))
            }
            if (eventEnd > currentPointer) {
                currentPointer = eventEnd
            }
        }

        if (currentPointer < windowEnd) {
            openSlots.add(TimeSlot(currentPointer, windowEnd))
        }

        return openSlots
    }

    /** An imported all-day entry labels the date; it does not occupy any of it. */
    fun isAllDayImport(t: TaskBlockEntity): Boolean =
        t.calendarSource != "LOCAL" && t.durationMinutes >= 1440

    /** A block on [date]'s schedule that has started but not finished at [earliestMinutes]. */
    internal fun isUnderWay(t: TaskBlockEntity, date: String, dayStartMinutes: Int, earliestMinutes: Int): Boolean =
        earliestMinutes != dayStartMinutes && !t.isBacklog && t.dateString == date &&
            t.startTimeMinutes < earliestMinutes && earliestMinutes < t.startTimeMinutes + t.durationMinutes

    /**
     * Circadian-aware auto scheduler: places backlog items and movable blocks into the best open
     * time according to category, preference, energy level, buffers and habit windows.
     *
     * Never moved: anything [PlanVerifier.isFixed] (pinned, meeting, completed, imported) and a
     * block already under way. Completed backlog rows and all-day imports come back unchanged.
     * Every input row comes back exactly once; a split adds one row with id 0. Placed blocks take
     * [dateString]; unplaced ones keep their own date and stay in the Backlog. Nothing is placed
     * before [earliestMinutes] (unless it equals [dayStartMinutes]) or ends after midnight.
     *
     * Work hours, on the days [workHours] applies to:
     * - Work and Deep Work go inside work hours only. If they don't fit, they stay in the Backlog.
     * - Every other category goes in the day outside work hours. Only if there is no room there
     *   may it use any open time in the day, free work time included. Work is placed first.
     * - Habits go outside work hours and never inside them. If there is no room, they are left out.
     *
     * On days off, or with [WorkHours.NONE], anything may go anywhere in the day.
     * [TaskBlockEntity.timeOfDayPreference] is a preference: it gives way before these rules do.
     */
    fun autoScheduleDay(
        dateString: String,
        currentScheduled: List<TaskBlockEntity>,
        backlogTasks: List<TaskBlockEntity>,
        habits: List<HabitEntity> = emptyList(),
        allowSplitting: Boolean = true,
        dayStartMinutes: Int = 480,
        dayEndMinutes: Int = 1290,
        workHours: WorkHours = WorkHours.NONE,
        earliestMinutes: Int = dayStartMinutes
    ): List<TaskBlockEntity> {
        val date = runCatching { LocalDate.parse(dateString) }.getOrNull()
        val workDay = date != null && workHours.appliesOn(date)

        val day = dayIntervals(dayStartMinutes, dayEndMinutes, earliestMinutes)
        val work = if (workDay) workIntervals(workHours.startMinutes, workHours.endMinutes) else emptyList()
        val workTime = intersect(day, work)
        val ownTime = intersect(day, complement(work))

        val currentIds = currentScheduled.mapTo(mutableSetOf()) { it.id }
        val incomingBacklog = backlogTasks.filter { it.id == 0L || it.id !in currentIds }

        val scheduled = mutableListOf<TaskBlockEntity>()
        val untouched = mutableListOf<TaskBlockEntity>()
        val movable = mutableListOf<TaskBlockEntity>()
        val underWay = mutableSetOf<Long>()
        for (task in currentScheduled + incomingBacklog) {
            val onSchedule = !task.isBacklog
            when {
                isAllDayImport(task) || (task.isBacklog && task.isCompleted) -> untouched.add(task)
                onSchedule && PlanVerifier.isFixed(task) -> scheduled.add(task)
                isUnderWay(task, dateString, dayStartMinutes, earliestMinutes) -> {
                    scheduled.add(task)
                    underWay.add(task.id)
                }
                else -> movable.add(task)
            }
        }

        fun habitFor(title: String) = habits.firstOrNull { it.title.equals(title, ignoreCase = true) }

        /** Where a block may go, best first: a later entry is used only when earlier ones are full. */
        fun allowedFor(task: TaskBlockEntity): List<List<TimeSlot>> = when {
            !workDay -> listOf(day)
            habitFor(task.title) != null -> listOf(ownTime)
            WorkHours.isWorkCategory(task.category) -> listOf(workTime)
            else -> listOf(ownTime, day)
        }

        // Work first so a personal fallback can't take work time, habits last.
        fun rank(task: TaskBlockEntity): Int = when {
            !workDay -> 0
            habitFor(task.title) != null -> 2
            WorkHours.isWorkCategory(task.category) -> 0
            else -> 1
        }

        val ordered = movable.sortedWith(
            compareBy<TaskBlockEntity> { rank(it) }
                .thenByDescending { it.isDefensiveLocked }
                .thenByDescending { it.energyLevel == "HIGH_DEEP" }
                .thenByDescending { it.durationMinutes }
        )

        val place = Placer(scheduled, dateString, dayStartMinutes, dayEndMinutes)
        for (task in ordered) {
            val habit = habitFor(task.title)
            val placed = allowedFor(task).any { allowed ->
                place.whole(task, allowed, habit) ||
                    (allowSplitting && task.durationMinutes > 120 && place.split(task, allowed))
            }
            if (!placed) scheduled.add(task.copy(isBacklog = true))
        }

        // Auto-schedule habits that aren't done or on the day already
        val habitTime = if (workDay) ownTime else day
        for (habit in habits) {
            val done = habit.completedDatesCsv.split(",").any { it.trim() == dateString }
            val alreadyThere = (scheduled + untouched).any { it.title.equals(habit.title, ignoreCase = true) }
            if (done || alreadyThere) continue
            place.whole(
                TaskBlockEntity(
                    title = habit.title,
                    category = habit.category,
                    dateString = dateString,
                    startTimeMinutes = 0,
                    durationMinutes = habit.targetDurationMinutes,
                    energyLevel = "EVENING_ROUTINE",
                    timeOfDayPreference = "EVENING",
                    isDefensiveLocked = false,
                    bufferMinutes = 5
                ),
                habitTime,
                habit
            )
        }

        // Apply travel spacing, without pushing anything out of the time it is allowed
        val before = scheduled.toList()
        val withBuffers = insertTravelBuffers(scheduled) { task, newStart ->
            if (task.id != 0L && task.id in underWay) return@insertTravelBuffers false
            val tiers = allowedFor(task)
            val original = before.firstOrNull {
                it.id == task.id && it.title == task.title
            } ?: return@insertTravelBuffers false
            val tier = tiers.indexOfFirst { fits(it, original.startTimeMinutes, task.durationMinutes) }
            tier >= 0 && tiers.take(tier + 1).any { fits(it, newStart, task.durationMinutes) }
        }
        return (withBuffers + untouched).sortedBy { it.startTimeMinutes }
    }

    /**
     * Spaces the day's blocks so the journeys between them physically fit.
     *
     * Works only from travel times already established on a block -- measured by the router in the
     * task editor, or entered by the user. It never invents one: a block with a location but no
     * travel time is treated as somewhere you are already standing, which is the honest reading
     * of "we don't know". The previous version filled the gap from a keyword table, so any pair
     * of blocks mentioning "home" and "work" got a 25-minute commute inserted into the schedule
     * whether or not that journey existed.
     *
     * Where a journey does not fit before its block, a movable block is pushed later, but only if
     * it then still ends by midnight and lands on nothing else. Otherwise, and for anything
     * [PlanVerifier.isFixed], it stays where it is and the conflict is left visible.
     */
    fun insertTravelBuffers(tasks: List<TaskBlockEntity>): List<TaskBlockEntity> =
        insertTravelBuffers(tasks) { _, _ -> true }

    private fun insertTravelBuffers(
        tasks: List<TaskBlockEntity>,
        canMoveTo: (TaskBlockEntity, Int) -> Boolean
    ): List<TaskBlockEntity> {
        val (nonBacklog, rest) = tasks.partition { !it.isBacklog && !isAllDayImport(it) }
        if (nonBacklog.isEmpty()) return tasks

        val sorted = nonBacklog.sortedBy { it.startTimeMinutes }
        val adjustedTasks = mutableListOf<TaskBlockEntity>()
        var currentLocation = ""

        for ((index, task) in sorted.withIndex()) {
            var curr = task
            val destination = curr.location.trim()

            if (destination.isBlank()) {
                // No destination: you stay wherever the last block left you.
                adjustedTasks.add(if (curr.isCompleted) curr else curr.copy(originLocation = currentLocation))
                continue
            }

            val origin = curr.originLocation.trim().ifBlank { currentLocation }
            val arrivingSomewhereNew = !destination.equals(origin, ignoreCase = true)
            val travelMinutes = if (arrivingSomewhereNew) curr.travelTimeMinutes else 0

            if (!curr.isCompleted) {
                // A time the user typed is theirs to keep, even when no journey is needed.
                curr = curr.copy(
                    originLocation = origin,
                    travelTimeMinutes = if (curr.travelSource == "USER") curr.travelTimeMinutes else travelMinutes
                )
            }

            if (travelMinutes > 0 && adjustedTasks.isNotEmpty() && !PlanVerifier.isFixed(curr)) {
                val prevEnd = adjustedTasks.maxOf { it.startTimeMinutes + it.durationMinutes + it.bufferMinutes }
                if (curr.startTimeMinutes - travelMinutes < prevEnd) {
                    val pushed = prevEnd + travelMinutes
                    val end = pushed + curr.durationMinutes
                    val collides = (adjustedTasks + sorted.drop(index + 1)).any {
                        pushed < it.startTimeMinutes + it.durationMinutes && it.startTimeMinutes < end
                    }
                    if (end <= 1440 && !collides && canMoveTo(curr, pushed)) {
                        curr = curr.copy(startTimeMinutes = pushed)
                    }
                }
            }

            currentLocation = destination
            adjustedTasks.add(curr)
        }

        return (adjustedTasks + rest).sortedWith(
            compareBy<TaskBlockEntity> { it.isBacklog }.thenBy { it.startTimeMinutes }
        )
    }

    /** Puts blocks into the open time of one day, adding each to [scheduled]. */
    private class Placer(
        val scheduled: MutableList<TaskBlockEntity>,
        val dateString: String,
        val dayStart: Int,
        val dayEnd: Int
    ) {
        /** Open time usable for a block with [travel] minutes of lead, within [allowed]. */
        private fun room(travel: Int, allowed: List<TimeSlot>): List<TimeSlot> =
            findAvailableSlots(scheduled, dayStart, dayEnd).flatMap { open ->
                allowed.mapNotNull { a ->
                    // The journey may start before the allowed time; the block itself may not.
                    val from = max(open.start + travel, a.start)
                    val to = min(open.end, a.end)
                    if (to > from) TimeSlot(from, to) else null
                }
            }

        /** The start inside [rooms] closest to [target], keeping the start within [startRange] and the end by [endBy]. */
        private fun closest(
            rooms: List<TimeSlot>,
            duration: Int,
            target: Int,
            startRange: IntRange = 0..1440,
            endBy: Int = 1440
        ): Int? = rooms.mapNotNull { r ->
            val low = max(r.start, startRange.first)
            val high = min(min(r.end, endBy) - duration, startRange.last)
            if (low <= high) target.coerceIn(low, high) else null
        }.minByOrNull { kotlin.math.abs(it - target) }

        fun whole(task: TaskBlockEntity, allowed: List<TimeSlot>, habit: HabitEntity?): Boolean {
            val rooms = room(max(0, task.travelTimeMinutes), allowed)
            val duration = task.durationMinutes
            val start = if (habit != null) {
                closest(rooms, duration, habit.preferredWindowStart, habit.preferredWindowStart..1440, habit.preferredWindowEnd)
                    ?: closest(rooms, duration, habit.preferredWindowStart)
            } else {
                val overnight = dayEnd <= dayStart
                val preferred = when (task.timeOfDayPreference) {
                    "MORNING" -> (if (overnight) 0 else dayStart) until 720
                    "MID_DAY" -> 660 until 840
                    "AFTERNOON" -> 720 until 1020
                    "EVENING" -> 1020 until (if (overnight) 1440 else dayEnd)
                    else -> null
                }
                val target = when (task.timeOfDayPreference) {
                    "MORNING" -> 540
                    "MID_DAY" -> 720
                    "AFTERNOON" -> 840
                    "EVENING" -> 1080
                    else -> when (task.energyLevel) {
                        "HIGH_DEEP" -> 540 // 9:00 AM (Morning deep focus window)
                        "MEDIUM_COLLAB" -> 780 // 1:00 PM (Mid-day collaborative)
                        "LOW_SHALLOW" -> 960 // 4:00 PM (Afternoon admin)
                        "EVENING_ROUTINE" -> 1080 // 6:00 PM
                        else -> 600
                    }
                }
                preferred?.let { closest(rooms, duration, target, it) } ?: closest(rooms, duration, target)
            }
            if (start == null) return false
            scheduled.add(task.copy(dateString = dateString, startTimeMinutes = start, isBacklog = false))
            return true
        }

        /** Two halves of at least 30 minutes, both placed, or neither. */
        fun split(task: TaskBlockEntity, allowed: List<TimeSlot>): Boolean {
            val largest = room(max(0, task.travelTimeMinutes), allowed).maxOfOrNull { it.duration } ?: return false
            val first = min(largest, task.durationMinutes - 30)
            if (first < 30) return false
            val part1 = task.copy(
                title = "${task.title} (Part 1)",
                durationMinutes = first,
                isSplitSubtask = true
            )
            val part2 = task.copy(
                id = 0,
                parentTaskId = if (task.id != 0L) task.id else task.parentTaskId,
                title = "${task.title} (Part 2)",
                durationMinutes = task.durationMinutes - first,
                actualMinutesSpent = 0,
                isSplitSubtask = true
            )
            val size = scheduled.size
            if (whole(part1, allowed, null) && whole(part2, allowed, null)) return true
            while (scheduled.size > size) scheduled.removeAt(scheduled.lastIndex)
            return false
        }
    }

    /** The day as clock-time stretches, cut at [earliest] when that differs from the day start. */
    internal fun dayIntervals(dayStart: Int, dayEnd: Int, earliest: Int): List<TimeSlot> {
        val windows = if (dayEnd > dayStart) listOf(dayStart to dayEnd) else listOf(dayStart to 1440, 0 to dayEnd)
        return windows.mapNotNull { (start, end) ->
            val from = if (earliest == dayStart) start else max(start, earliest)
            val to = min(end, 1440)
            if (to > from) TimeSlot(from, to) else null
        }
    }

    /** Work hours as clock-time stretches; a shift ending at or before its start runs past midnight. */
    internal fun workIntervals(start: Int, end: Int): List<TimeSlot> =
        (if (end > start) listOf(TimeSlot(start, end)) else listOf(TimeSlot(0, end), TimeSlot(start, 1440)))
            .filter { it.duration > 0 }

    internal fun fits(intervals: List<TimeSlot>, start: Int, duration: Int): Boolean =
        intervals.any { start >= it.start && start + duration <= it.end }

    private fun intersect(a: List<TimeSlot>, b: List<TimeSlot>): List<TimeSlot> = a.flatMap { x ->
        b.mapNotNull { y ->
            val from = max(x.start, y.start)
            val to = min(x.end, y.end)
            if (to > from) TimeSlot(from, to) else null
        }
    }

    /** The parts of the 24 hours not covered by [intervals], which must not overlap each other. */
    private fun complement(intervals: List<TimeSlot>): List<TimeSlot> {
        val gaps = mutableListOf<TimeSlot>()
        var pointer = 0
        for (i in intervals.sortedBy { it.start }) {
            if (i.start > pointer) gaps.add(TimeSlot(pointer, i.start))
            pointer = max(pointer, i.end)
        }
        if (pointer < 1440) gaps.add(TimeSlot(pointer, 1440))
        return gaps
    }

    /**
     * Dynamic Auto-Reschedule: When an event runs long or moves, smoothly shifts remaining flexible blocks down.
     */
    fun shiftScheduleForDelayedEvent(
        delayedEventId: Long,
        extendedMinutes: Int,
        currentSchedule: List<TaskBlockEntity>
    ): List<TaskBlockEntity> {
        val delayedEvent = currentSchedule.find { it.id == delayedEventId } ?: return currentSchedule
        val delayedEnd = delayedEvent.startTimeMinutes + delayedEvent.durationMinutes + extendedMinutes

        return currentSchedule.map { item ->
            if (item.id == delayedEventId) {
                item.copy(durationMinutes = item.durationMinutes + extendedMinutes)
            } else if (!item.isPinned && item.startTimeMinutes >= delayedEvent.startTimeMinutes && item.startTimeMinutes < delayedEnd) {
                // Shift down with buffer
                val newStart = delayedEnd + 10
                item.copy(startTimeMinutes = newStart)
            } else {
                item
            }
        }.sortedBy { it.startTimeMinutes }
    }

    /**
     * Defensive Locking: Evaluates whether tasks should transition from Free -> Busy/Hard Locked
     * based on time proximity or user preferences.
     */
    fun evaluateDefensiveLocks(tasks: List<TaskBlockEntity>, currentMinutes: Int = 600): List<TaskBlockEntity> {
        return tasks.map { task ->
            // If task is within 90 minutes of starting, lock it to protect focus
            val timeUntilStart = task.startTimeMinutes - currentMinutes
            if (timeUntilStart in 0..90 && !task.isDefensiveLocked) {
                task.copy(isDefensiveLocked = true)
            } else {
                task
            }
        }
    }
}
