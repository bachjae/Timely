package com.example.domain.engine

import com.example.data.local.HabitEntity
import com.example.data.local.TaskBlockEntity
import kotlin.math.max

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
        bufferPaddingMinutes: Int = 10,
        notBeforeMinutes: Int = 0
    ): List<TimeSlot> {
        val windows = if (dayEndMinutes > dayStartMinutes) {
            listOf(dayStartMinutes to dayEndMinutes)
        } else {
            listOf(dayStartMinutes to 1440, 0 to dayEndMinutes)
        }

        // Time already gone today is never free, including the early part of an overnight window.
        return windows.map { (s, e) -> maxOf(s, notBeforeMinutes) to e }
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
            .filter { !it.isBacklog }
            .sortedBy { it.startTimeMinutes - max(it.travelTimeMinutes, 0) }

        val openSlots = mutableListOf<TimeSlot>()
        var currentPointer = windowStart

        for (event in fixedEvents) {
            val travelLead = if (event.travelTimeMinutes > 0) event.travelTimeMinutes else 0
            val eventEnd = event.startTimeMinutes + event.durationMinutes +
                (if (event.bufferMinutes > 0) event.bufferMinutes else bufferPaddingMinutes)
            // Blocks outside this window (an evening dinner after working hours) don't occupy it.
            if (event.startTimeMinutes - travelLead >= windowEnd || eventEnd <= windowStart) continue
            val eventStart = max(windowStart, event.startTimeMinutes - travelLead)

            if (eventStart > currentPointer + 5) {
                openSlots.add(TimeSlot(currentPointer, eventStart))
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

    /**
     * Circadian-aware auto scheduler: Takes backlog items and schedules them into the best open slots
     * according to energy level, preference, buffers, and habit windows.
     */
    fun autoScheduleDay(
        dateString: String,
        currentScheduled: List<TaskBlockEntity>,
        backlogTasks: List<TaskBlockEntity>,
        habits: List<HabitEntity> = emptyList(),
        allowSplitting: Boolean = true,
        dayStartMinutes: Int = 480,
        dayEndMinutes: Int = 1290,
        notBeforeMinutes: Int = 0
    ): List<TaskBlockEntity> {
        // Keep pinned and hard-locked meetings as anchors
        val fixedTasks = currentScheduled.filter { it.isPinned || it.isMeeting }
        val flexibleTasks = (currentScheduled.filter { !it.isPinned && !it.isMeeting } + backlogTasks)
            .sortedWith(
                compareByDescending<TaskBlockEntity> { it.isDefensiveLocked }
                    .thenByDescending { it.energyLevel == "HIGH_DEEP" }
                    .thenByDescending { it.durationMinutes }
            )

        val scheduledResult = fixedTasks.toMutableList()

        for (task in flexibleTasks) {
            val openSlots = findAvailableSlots(scheduledResult, dayStartMinutes, dayEndMinutes, notBeforeMinutes = notBeforeMinutes)
            
            // Check if task needs splitting
            if (allowSplitting && task.durationMinutes > 120) {
                val maxGap = openSlots.maxOfOrNull { it.duration } ?: 0
                if (maxGap < task.durationMinutes && maxGap >= 60) {
                    // Split task into 2 sub-blocks
                    val part1Duration = maxGap - 10
                    val part2Duration = task.durationMinutes - part1Duration
                    
                    val part1 = task.copy(
                        title = "${task.title} (Part 1)",
                        durationMinutes = part1Duration,
                        isSplitSubtask = true,
                        isBacklog = false
                    )
                    // A new row: sharing part 1's id would make Room's REPLACE keep only one part.
                    val part2 = task.copy(
                        id = 0,
                        title = "${task.title} (Part 2)",
                        durationMinutes = part2Duration,
                        isSplitSubtask = true,
                        isBacklog = false
                    )

                    scheduleSingleTask(part1, scheduledResult, dayStartMinutes, dayEndMinutes, notBeforeMinutes)
                    if (scheduledResult.last().isBacklog) {
                        // Not even the first half fits (its journey takes the room): keep the
                        // block whole in Backlog rather than splitting it for nothing.
                        scheduledResult.removeAt(scheduledResult.lastIndex)
                        scheduledResult.add(task.copy(isBacklog = true))
                        continue
                    }
                    scheduleSingleTask(part2, scheduledResult, dayStartMinutes, dayEndMinutes, notBeforeMinutes)
                    continue
                }
            }

            scheduleSingleTask(task.copy(isBacklog = false), scheduledResult, dayStartMinutes, dayEndMinutes, notBeforeMinutes)
        }

        // Auto-schedule habits if not already placed
        for (habit in habits) {
            val alreadyScheduled = scheduledResult.any { it.title.contains(habit.title, ignoreCase = true) }
            if (!alreadyScheduled) {
                val habitSlot = findSlotForHabit(habit, scheduledResult, dayStartMinutes, dayEndMinutes, notBeforeMinutes)
                if (habitSlot != null) {
                    scheduledResult.add(
                        TaskBlockEntity(
                            title = habit.title,
                            category = habit.category,
                            dateString = dateString,
                            startTimeMinutes = habitSlot.start,
                            durationMinutes = habit.targetDurationMinutes,
                            energyLevel = "EVENING_ROUTINE",
                            timeOfDayPreference = "EVENING",
                            isDefensiveLocked = false,
                            bufferMinutes = 5
                        )
                    )
                }
            }
        }

        // Apply automatic travel time buffer calculation & schedule insertion for consecutive location shifts
        val withBuffers = insertTravelBuffers(scheduledResult)
        return withBuffers.sortedBy { it.startTimeMinutes }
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
     * Where a journey does not fit before its block, a flexible block is pushed later; pinned and
     * meeting blocks stay where they are and the conflict is left visible.
     */
    fun insertTravelBuffers(tasks: List<TaskBlockEntity>): List<TaskBlockEntity> {
        val nonBacklog = tasks.filter { !it.isBacklog }.sortedBy { it.startTimeMinutes }
        if (nonBacklog.isEmpty()) return tasks

        val backlog = tasks.filter { it.isBacklog }
        val adjustedTasks = mutableListOf<TaskBlockEntity>()
        var currentLocation = ""

        for (task in nonBacklog) {
            var curr = task
            val destination = curr.location.trim()

            if (destination.isBlank()) {
                // No destination: you stay wherever the last block left you.
                adjustedTasks.add(curr.copy(originLocation = currentLocation))
                continue
            }

            val origin = curr.originLocation.trim().ifBlank { currentLocation }
            val arrivingSomewhereNew = !destination.equals(origin, ignoreCase = true)
            val travelMinutes = if (arrivingSomewhereNew) curr.travelTimeMinutes else 0

            curr = curr.copy(originLocation = origin, travelTimeMinutes = travelMinutes)

            if (travelMinutes > 0 && adjustedTasks.isNotEmpty()) {
                val prev = adjustedTasks.last()
                val prevEnd = prev.startTimeMinutes + prev.durationMinutes + prev.bufferMinutes
                val requiredDeparture = curr.startTimeMinutes - travelMinutes
                if (requiredDeparture < prevEnd && !curr.isPinned && !curr.isMeeting) {
                    curr = curr.copy(startTimeMinutes = prevEnd + travelMinutes)
                }
            }

            currentLocation = destination
            adjustedTasks.add(curr)
        }

        return (adjustedTasks + backlog).sortedWith(
            compareBy<TaskBlockEntity> { it.isBacklog }.thenBy { it.startTimeMinutes }
        )
    }

    private fun scheduleSingleTask(
        task: TaskBlockEntity,
        scheduledList: MutableList<TaskBlockEntity>,
        dayStartMinutes: Int,
        dayEndMinutes: Int,
        notBeforeMinutes: Int
    ) {
        val openSlots = findAvailableSlots(scheduledList, dayStartMinutes, dayEndMinutes, notBeforeMinutes = notBeforeMinutes)
        val circadianTarget = when (task.energyLevel) {
            "HIGH_DEEP" -> 540 // 9:00 AM (Morning deep focus window)
            "MEDIUM_COLLAB" -> 780 // 1:00 PM (Mid-day collaborative)
            "LOW_SHALLOW" -> 960 // 4:00 PM (Afternoon admin)
            "EVENING_ROUTINE" -> 1080 // 6:00 PM
            else -> 600
        }
        // An overnight window has no single span to clamp into -- and coerceIn would throw on a
        // range whose end precedes its start. The open slots already bound where a block can go,
        // so the target is left as the ideal and the nearest fitting slot wins.
        val preferredTargetTime = if (dayEndMinutes > dayStartMinutes) {
            circadianTarget.coerceIn(dayStartMinutes, dayEndMinutes)
        } else {
            circadianTarget
        }

        val requiredSlotDuration = task.durationMinutes + (if (task.travelTimeMinutes > 0) task.travelTimeMinutes else 0)
        // Find slot that can fit the task and travel lead time, and is closest to preferred time
        val fittingSlots = openSlots.filter { it.duration >= requiredSlotDuration }
        if (fittingSlots.isNotEmpty()) {
            val bestSlot = fittingSlots.minByOrNull { slot ->
                kotlin.math.abs(slot.start - preferredTargetTime)
            }!!
            
            val chosenStart = max(bestSlot.start + task.travelTimeMinutes, preferredTargetTime.coerceIn(bestSlot.start + task.travelTimeMinutes, bestSlot.end - task.durationMinutes))
            scheduledList.add(
                task.copy(
                    startTimeMinutes = chosenStart,
                    isBacklog = false
                )
            )
        } else {
            // Keep in backlog if no slot fits
            scheduledList.add(task.copy(isBacklog = true))
        }
    }

    private fun findSlotForHabit(
        habit: HabitEntity,
        scheduledList: List<TaskBlockEntity>,
        dayStartMinutes: Int,
        dayEndMinutes: Int,
        notBeforeMinutes: Int
    ): TimeSlot? {
        val openSlots = findAvailableSlots(scheduledList, dayStartMinutes, dayEndMinutes, notBeforeMinutes = notBeforeMinutes)
        for (slot in openSlots) {
            val overlapStart = max(slot.start, habit.preferredWindowStart)
            val overlapEnd = kotlin.math.min(slot.end, habit.preferredWindowEnd)
            if (overlapEnd - overlapStart >= habit.targetDurationMinutes) {
                return TimeSlot(overlapStart, overlapStart + habit.targetDurationMinutes)
            }
        }
        return openSlots.firstOrNull { it.duration >= habit.targetDurationMinutes }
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
