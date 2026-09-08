package com.example.domain.engine

import com.example.data.local.HabitEntity
import com.example.data.local.TaskBlockEntity
import com.example.domain.schedule.WeeklyHours
import kotlin.math.max

object AutoSchedulerEngine {

    /** A gap shorter than this is not worth offering as a slot. */
    private const val MIN_USEFUL_GAP_MINUTES = 15

    /** Minutes in a day. Blocks are stored as an offset from local midnight. */
    private const val MINUTES_PER_DAY = 1440

    /** Nothing shorter than this can be scheduled; guards zero and negative durations. */
    private const val MIN_BLOCK_MINUTES = 5

    /** How far ahead of a block it starts defending its slot. */
    private const val DEFENSIVE_LOCK_LEAD_MINUTES = 90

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
     *
     * @param earliestStart the first minute that may be offered. Time that has already passed is
     *   not free time: with this at 0 the scheduler would happily re-place a missed 07:00 workout
     *   at 07:00 again at lunchtime, which is not a plan, it is a record of a failure.
     */
    fun findAvailableSlots(
        existingTasks: List<TaskBlockEntity>,
        dayStartMinutes: Int = 480, // 8:00 AM
        dayEndMinutes: Int = 1290,  // 9:30 PM
        bufferPaddingMinutes: Int = 10,
        earliestStart: Int = 0
    ): List<TimeSlot> {
        val windows = if (dayEndMinutes > dayStartMinutes) {
            listOf(dayStartMinutes to dayEndMinutes)
        } else {
            listOf(dayStartMinutes to 1440, 0 to dayEndMinutes)
        }

        val floor = earliestStart.coerceIn(0, MINUTES_PER_DAY)
        return windows
            .flatMap { (windowStart, windowEnd) ->
                slotsWithin(existingTasks, windowStart, windowEnd, bufferPaddingMinutes)
            }
            // Trimmed rather than dropped: an hour that is half gone still has half an hour in it.
            .mapNotNull { slot ->
                val trimmedStart = max(slot.start, floor)
                if (trimmedStart >= slot.end) null else TimeSlot(trimmedStart, slot.end)
            }
            .filter { it.duration >= MIN_USEFUL_GAP_MINUTES }
    }

    private fun slotsWithin(
        existingTasks: List<TaskBlockEntity>,
        windowStart: Int,
        windowEnd: Int,
        bufferPaddingMinutes: Int
    ): List<TimeSlot> {
        if (windowEnd <= windowStart) return emptyList()

        // Only blocks that actually overlap this window can occupy time in it. Without this
        // filter an overnight schedule loses its early-morning half entirely: scanning 00:00-06:00
        // would walk over a 22:00 block, push the cursor to 23:00, and conclude the window is
        // full -- so nothing could ever be placed before dawn.
        val fixedEvents = existingTasks
            .asSequence()
            .filter { !it.isBacklog }
            .map { it to occupiedSpan(it, bufferPaddingMinutes) }
            .filter { (_, span) -> span.second > windowStart && span.first < windowEnd }
            .sortedBy { (_, span) -> span.first }
            .toList()

        val openSlots = mutableListOf<TimeSlot>()
        var currentPointer = windowStart

        for ((_, span) in fixedEvents) {
            val (rawStart, rawEnd) = span
            val eventStart = rawStart.coerceIn(windowStart, windowEnd)
            val eventEnd = rawEnd.coerceIn(windowStart, windowEnd)

            if (eventStart > currentPointer + MIN_USEFUL_GAP_MINUTES) {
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
     * The stretch of the day a block genuinely occupies: its travel lead-in, the block itself, and
     * the buffer after it. Durations are floored at zero so a corrupt row cannot produce a span
     * that runs backwards and swallows the rest of the day.
     */
    private fun occupiedSpan(event: TaskBlockEntity, bufferPaddingMinutes: Int): Pair<Int, Int> {
        val travelLead = event.travelTimeMinutes.coerceAtLeast(0)
        val duration = event.durationMinutes.coerceAtLeast(0)
        val buffer = if (event.bufferMinutes > 0) event.bufferMinutes else bufferPaddingMinutes
        val start = (event.startTimeMinutes - travelLead).coerceAtLeast(0)
        val end = event.startTimeMinutes + duration + buffer
        return start to max(start, end)
    }

    /**
     * Circadian-aware auto scheduler: places whatever is flexible into the best open slots, around
     * everything the user has said should not move.
     *
     * @param earliestStartMinutes the first minute a block may be placed at. Callers pass the
     *   current time when scheduling *today*, so a missed morning workout is re-placed this
     *   evening rather than back into an hour that has already gone. Left at 0 for any other day,
     *   where the whole window is genuinely available.
     * @param dayOff when true, work blocks are left where they are and only personal ones are
     *   placed -- a day off should still fit the gym in, without filling up with work.
     */
    fun autoScheduleDay(
        dateString: String,
        currentScheduled: List<TaskBlockEntity>,
        backlogTasks: List<TaskBlockEntity>,
        habits: List<HabitEntity> = emptyList(),
        allowSplitting: Boolean = true,
        dayStartMinutes: Int = 480,
        dayEndMinutes: Int = 1290,
        earliestStartMinutes: Int = 0,
        dayOff: Boolean = false
    ): List<TaskBlockEntity> {
        // What Auto-Schedule is not allowed to move. Pinning and meetings were already honoured;
        // "show as busy" (the padlock on a card) and a finished block were not, so a block the user
        // had deliberately locked was picked up and re-placed, and this morning's completed work
        // was shuffled into the afternoon as though it had not happened yet.
        val fixedTasks = currentScheduled.filter { it.isImmovable(dayOff) }
        // A day off turns work away at the door, whether it was already on the day or waiting in
        // the backlog. Checking only the day's existing blocks let Auto-Schedule pull work off the
        // backlog onto a Saturday, which is exactly what marking it off is meant to prevent.
        val (deferredWork, schedulable) = (currentScheduled.filterNot { it.isImmovable(dayOff) } + backlogTasks)
            .partition { dayOff && WeeklyHours.isWorkCategory(it.category) }
        val flexibleTasks = schedulable
            .sortedWith(
                // A block the user timed themselves keeps priority over one they asked Timely to
                // place, so choosing a time still means something.
                compareByDescending<TaskBlockEntity> { it.hasFixedTime && !it.isBacklog }
                    .thenByDescending { it.energyLevel == "HIGH_DEEP" }
                    .thenByDescending { it.durationMinutes }
            )

        val scheduledResult = fixedTasks.toMutableList()

        for (task in flexibleTasks) {
            // Check if task needs splitting
            if (allowSplitting && task.durationMinutes > 120) {
                val openSlots = findAvailableSlots(
                    scheduledResult, dayStartMinutes, dayEndMinutes, earliestStart = earliestStartMinutes
                )
                val maxGap = openSlots.maxOfOrNull { it.duration } ?: 0
                if (maxGap < task.durationMinutes && maxGap >= 60) {
                    val part1Duration = (maxGap - 10).coerceAtLeast(MIN_BLOCK_MINUTES)
                    val part2Duration = (task.durationMinutes - part1Duration)
                        .coerceAtLeast(MIN_BLOCK_MINUTES)

                    // Both halves are new rows. Copying the source task kept its primary key, so
                    // inserting them replaced one another and Part 1 vanished the moment Part 2
                    // was written. The original row is superseded, and its id retired with it.
                    val part1 = task.copy(
                        id = 0L,
                        title = "${task.title} (Part 1)",
                        dateString = dateString,
                        durationMinutes = part1Duration,
                        isSplitSubtask = true,
                        parentTaskId = task.id.takeIf { it != 0L },
                        isBacklog = false
                    )
                    val part2 = task.copy(
                        id = 0L,
                        title = "${task.title} (Part 2)",
                        dateString = dateString,
                        durationMinutes = part2Duration,
                        isSplitSubtask = true,
                        parentTaskId = task.id.takeIf { it != 0L },
                        isBacklog = false
                    )

                    scheduleSingleTask(part1, scheduledResult, dayStartMinutes, dayEndMinutes, earliestStartMinutes)
                    scheduleSingleTask(part2, scheduledResult, dayStartMinutes, dayEndMinutes, earliestStartMinutes)
                    continue
                }
            }

            // Stamped with the day being scheduled. A backlog item carries whatever date it was
            // created on, so without this a task pulled off the backlog was written back under an
            // old date -- placed successfully, and then invisible on the day it was placed for.
            scheduleSingleTask(
                task.copy(isBacklog = false, dateString = dateString),
                scheduledResult,
                dayStartMinutes,
                dayEndMinutes,
                earliestStartMinutes
            )
        }

        // Auto-schedule habits if not already placed
        for (habit in habits) {
            // Matched by activity, not by string. Exact title equality meant a "Workout" habit did
            // not recognise the "Gym" block already on the day, so the scheduler added a second
            // exercise session on top of the one the user's calendar had already supplied.
            if (ActivityMatcher.dayAlreadyCovers(scheduledResult, habit.title)) continue

            val habitSlot = findSlotForHabit(
                habit, scheduledResult, dayStartMinutes, dayEndMinutes, earliestStartMinutes
            ) ?: continue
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

        // Apply automatic travel time buffer calculation & schedule insertion for consecutive location shifts
        val withBuffers = insertTravelBuffers(scheduledResult)
        val parked = deferredWork.map { it.copy(isBacklog = true) }
        return (withBuffers + parked).sortedBy { it.startTimeMinutes }
    }

    /**
     * Whether Auto-Schedule must leave a block exactly where it is.
     *
     * Four separate promises the app makes, all of which used to be broken by a single press:
     * a pin, a hard lock ("show as busy"), an imported meeting, and work that is already done.
     * On a day off, work blocks are immovable too -- they are not what Auto-Schedule is there to
     * arrange, so it leaves them alone rather than reflowing a day that is not a working one.
     */
    private fun TaskBlockEntity.isImmovable(dayOff: Boolean): Boolean =
        isPinned || isMeeting || isDefensiveLocked || isCompleted ||
            (dayOff && WeeklyHours.isWorkCategory(category))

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
        // The day starts at home, because almost every day does. Starting from "" meant the first
        // block of the day had no origin at all, so its journey was never measured.
        var currentLocation = TravelOrigin.HOME_LABEL

        for (task in nonBacklog) {
            var curr = task
            val destination = curr.location.trim()

            if (destination.isBlank()) {
                // No destination: you stay wherever the last block left you.
                adjustedTasks.add(curr.copy(originLocation = currentLocation))
                if (curr.returnsHomeAfter) currentLocation = TravelOrigin.HOME_LABEL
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
                    // Clamped inside the day: a long enough chain of journeys could otherwise push
                    // a block past midnight, where its start no longer reads as a clock time and
                    // the hour grid has nowhere to draw it.
                    val pushedStart = (prevEnd + travelMinutes)
                        .coerceAtMost(MINUTES_PER_DAY - curr.durationMinutes.coerceAtLeast(MIN_BLOCK_MINUTES))
                        .coerceAtLeast(0)
                    curr = curr.copy(startTimeMinutes = pushedStart)
                }
            }

            // Going home afterwards puts the next block's journey at home, not here.
            currentLocation = if (curr.returnsHomeAfter) TravelOrigin.HOME_LABEL else destination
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
        earliestStartMinutes: Int = 0
    ) {
        val openSlots = findAvailableSlots(
            scheduledList, dayStartMinutes, dayEndMinutes, earliestStart = earliestStartMinutes
        )
        // A time the user chose is the target; the circadian ideal is only a guess at one for a
        // block that has no time yet. Ignoring this meant Auto-Schedule dragged every deep-work
        // block to 09:00 whether or not the user had deliberately put it somewhere else.
        val circadianTarget = if (task.hasFixedTime) task.startTimeMinutes else when (task.energyLevel) {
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

        // A zero or negative duration would make every slot look like a fit and then place a block
        // of no length; a negative travel time would let one start before the slot it was given.
        val duration = task.durationMinutes.coerceAtLeast(MIN_BLOCK_MINUTES)
        val travelLead = task.travelTimeMinutes.coerceAtLeast(0)
        val requiredSlotDuration = duration + travelLead

        val fittingSlots = openSlots.filter { it.duration >= requiredSlotDuration }
        val bestSlot = fittingSlots.minByOrNull { slot ->
            kotlin.math.abs(slot.start - preferredTargetTime)
        }

        if (bestSlot != null) {
            val earliestStart = bestSlot.start + travelLead
            val latestStart = bestSlot.end - duration
            // The filter above guarantees earliestStart <= latestStart, but coerceIn throws on an
            // inverted range, so the order is enforced rather than assumed.
            val chosenStart = preferredTargetTime
                .coerceIn(earliestStart, max(earliestStart, latestStart))
                .coerceIn(0, MINUTES_PER_DAY - MIN_BLOCK_MINUTES)

            scheduledList.add(
                task.copy(
                    startTimeMinutes = chosenStart,
                    durationMinutes = duration,
                    travelTimeMinutes = travelLead,
                    isBacklog = false
                )
            )
        } else {
            // Nothing fits today; it stays in the backlog rather than being forced somewhere wrong.
            scheduledList.add(task.copy(isBacklog = true))
        }
    }

    private fun findSlotForHabit(
        habit: HabitEntity,
        scheduledList: List<TaskBlockEntity>,
        dayStartMinutes: Int,
        dayEndMinutes: Int,
        earliestStartMinutes: Int = 0
    ): TimeSlot? {
        val target = habit.targetDurationMinutes.coerceAtLeast(MIN_BLOCK_MINUTES)
        val openSlots = findAvailableSlots(
            scheduledList, dayStartMinutes, dayEndMinutes, earliestStart = earliestStartMinutes
        )
        for (slot in openSlots) {
            val overlapStart = max(slot.start, habit.preferredWindowStart)
            val overlapEnd = kotlin.math.min(slot.end, habit.preferredWindowEnd)
            if (overlapEnd - overlapStart >= target) {
                return TimeSlot(overlapStart, overlapStart + target)
            }
        }
        // No slot inside the habit's preferred window; any slot long enough will do.
        return openSlots.firstOrNull { it.duration >= target }
            ?.let { TimeSlot(it.start, it.start + target) }
    }

    /**
     * When a block runs long, walks the rest of the day forward to make room.
     *
     * Blocks are pushed one after another rather than all to the same time. The previous version
     * assigned every displaced block the identical new start, so a meeting overrunning by an hour
     * stacked the whole afternoon on top of itself -- three blocks all claiming 15:10 -- which then
     * read as a pile of collisions.
     *
     * A pinned block holds its ground and does not absorb the delay; blocks after it resume
     * cascading from whichever end is later, so a pin never silently swallows the overrun.
     */
    fun shiftScheduleForDelayedEvent(
        delayedEventId: Long,
        extendedMinutes: Int,
        currentSchedule: List<TaskBlockEntity>
    ): List<TaskBlockEntity> {
        val delayedEvent = currentSchedule.find { it.id == delayedEventId } ?: return currentSchedule
        val extension = extendedMinutes.coerceAtLeast(0)
        if (extension == 0) return currentSchedule

        val backlog = currentSchedule.filter { it.isBacklog }
        val scheduled = currentSchedule.filter { !it.isBacklog }.sortedBy { it.startTimeMinutes }

        val result = mutableListOf<TaskBlockEntity>()
        var cursor: Int? = null

        for (item in scheduled) {
            when {
                item.id == delayedEventId -> {
                    val extended = item.copy(durationMinutes = item.durationMinutes + extension)
                    cursor = extended.startTimeMinutes + extended.durationMinutes + extended.bufferMinutes
                    result.add(extended)
                }

                // Only blocks that come after the delayed one, and that started before the new
                // end, need moving. Anything already clear of it is left exactly where it was.
                cursor != null && !item.isPinned && !item.isMeeting &&
                    item.startTimeMinutes < cursor!! -> {
                    val newStart = cursor!!.coerceAtMost(MINUTES_PER_DAY - item.durationMinutes)
                    val moved = item.copy(startTimeMinutes = newStart.coerceAtLeast(0))
                    cursor = moved.startTimeMinutes + moved.durationMinutes + moved.bufferMinutes
                    result.add(moved)
                }

                else -> {
                    if (cursor != null) {
                        val itemEnd = item.startTimeMinutes + item.durationMinutes + item.bufferMinutes
                        cursor = max(cursor!!, itemEnd)
                    }
                    result.add(item)
                }
            }
        }

        return (result + backlog).sortedWith(
            compareBy<TaskBlockEntity> { it.isBacklog }.thenBy { it.startTimeMinutes }
        )
    }

    /**
     * Defensive Locking: Evaluates whether tasks should transition from Free -> Busy/Hard Locked
     * based on time proximity or user preferences.
     */
    fun evaluateDefensiveLocks(tasks: List<TaskBlockEntity>, currentMinutes: Int = 600): List<TaskBlockEntity> {
        return tasks.map { task ->
            // A finished block and an unscheduled one have no focus left to protect, and locking
            // them only made them harder to move out of the way.
            if (task.isCompleted || task.isBacklog) return@map task

            val timeUntilStart = task.startTimeMinutes - currentMinutes
            if (timeUntilStart in 0..DEFENSIVE_LOCK_LEAD_MINUTES && !task.isDefensiveLocked) {
                task.copy(isDefensiveLocked = true)
            } else {
                task
            }
        }
    }
}
