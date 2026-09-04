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
     * Finds open continuous gaps during the day (e.g., between 8:00 AM [480] and 9:30 PM [1290])
     * taking into account fixed/pinned meetings, buffers, and lunch break.
     */
    fun findAvailableSlots(
        existingTasks: List<TaskBlockEntity>,
        dayStartMinutes: Int = 480, // 8:00 AM
        dayEndMinutes: Int = 1290,  // 9:30 PM
        bufferPaddingMinutes: Int = 10
    ): List<TimeSlot> {
        val fixedEvents = existingTasks
            .filter { !it.isBacklog }
            .sortedBy { it.startTimeMinutes }

        val openSlots = mutableListOf<TimeSlot>()
        var currentPointer = dayStartMinutes

        for (event in fixedEvents) {
            val travelLead = if (event.travelTimeMinutes > 0) event.travelTimeMinutes else 0
            val eventStart = max(dayStartMinutes, event.startTimeMinutes - travelLead)
            val eventEnd = event.startTimeMinutes + event.durationMinutes + (if (event.bufferMinutes > 0) event.bufferMinutes else bufferPaddingMinutes)

            if (eventStart > currentPointer + 5) {
                openSlots.add(TimeSlot(currentPointer, eventStart))
            }
            if (eventEnd > currentPointer) {
                currentPointer = eventEnd
            }
        }

        if (currentPointer < dayEndMinutes) {
            openSlots.add(TimeSlot(currentPointer, dayEndMinutes))
        }

        return openSlots.filter { it.duration >= 15 }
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
        dayEndMinutes: Int = 1290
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
            val openSlots = findAvailableSlots(scheduledResult, dayStartMinutes, dayEndMinutes)
            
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
                    val part2 = task.copy(
                        title = "${task.title} (Part 2)",
                        durationMinutes = part2Duration,
                        isSplitSubtask = true,
                        isBacklog = false
                    )

                    scheduleSingleTask(part1, scheduledResult, dayStartMinutes, dayEndMinutes)
                    scheduleSingleTask(part2, scheduledResult, dayStartMinutes, dayEndMinutes)
                    continue
                }
            }

            scheduleSingleTask(task.copy(isBacklog = false), scheduledResult, dayStartMinutes, dayEndMinutes)
        }

        // Auto-schedule habits if not already placed
        for (habit in habits) {
            val alreadyScheduled = scheduledResult.any { it.title.contains(habit.title, ignoreCase = true) }
            if (!alreadyScheduled) {
                val habitSlot = findSlotForHabit(habit, scheduledResult, dayStartMinutes, dayEndMinutes)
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
        val withBuffers = calculateAndInsertTravelBuffers(scheduledResult)
        return withBuffers.sortedBy { it.startTimeMinutes }
    }

    /**
     * Travel Time Buffer Insertion Algorithm with Google Maps Geocoding:
     * Analyzes consecutive events throughout the day, resolves coordinate geography via Geocoding API,
     * calculates precise geodesic distance and realistic transit durations, and inserts non-conflicting calendar buffers.
     */
    suspend fun calculateAndInsertTravelBuffersWithGeocoding(
        tasks: List<TaskBlockEntity>,
        defaultStartingLocation: String = "Home"
    ): List<TaskBlockEntity> {
        val nonBacklog = tasks.filter { !it.isBacklog }.sortedBy { it.startTimeMinutes }
        if (nonBacklog.isEmpty()) return tasks

        val backlog = tasks.filter { it.isBacklog }
        val adjustedTasks = mutableListOf<TaskBlockEntity>()
        var currentLocation = defaultStartingLocation

        for (i in nonBacklog.indices) {
            var curr = nonBacklog[i]
            val destination = curr.location.trim()

            if (destination.isNotBlank()) {
                val origin = if (curr.originLocation.isNotBlank() && !curr.originLocation.equals("Auto-detected", ignoreCase = true)) {
                    curr.originLocation.trim()
                } else {
                    currentLocation
                }

                // If consecutive locations differ
                if (!destination.equals(origin, ignoreCase = true)) {
                    val (durationMins, distKm, resolvedDest) = TravelTimeManager.resolveAndEstimateTravel(
                        origin = origin,
                        destination = destination,
                        mode = curr.travelMode
                    )

                    val finalTransitMinutes = if (curr.travelTimeMinutes > 0 && curr.distanceKm != null) {
                        curr.travelTimeMinutes
                    } else {
                        durationMins
                    }

                    curr = curr.copy(
                        originLocation = origin,
                        travelTimeMinutes = finalTransitMinutes,
                        latitude = resolvedDest.latitude,
                        longitude = resolvedDest.longitude,
                        formattedAddress = resolvedDest.formattedAddress,
                        distanceKm = distKm
                    )

                    // Verify spacing with previous scheduled task
                    if (adjustedTasks.isNotEmpty()) {
                        val prev = adjustedTasks.last()
                        val prevEnd = prev.startTimeMinutes + prev.durationMinutes + (if (prev.bufferMinutes > 0) prev.bufferMinutes else 0)
                        val requiredDeparture = curr.startTimeMinutes - curr.travelTimeMinutes

                        if (requiredDeparture < prevEnd) {
                            if (!curr.isPinned && !curr.isMeeting) {
                                val resolvedStart = prevEnd + curr.travelTimeMinutes
                                curr = curr.copy(startTimeMinutes = resolvedStart)
                            }
                        }
                    }

                    currentLocation = destination
                } else {
                    // Same location: resolve coordinates if needed
                    val resolvedDest = if (curr.latitude == null) {
                        TravelTimeManager.resolveAndEstimateTravel(destination, destination).third
                    } else null

                    curr = curr.copy(
                        originLocation = origin,
                        travelTimeMinutes = if (curr.travelTimeMinutes > 0 && curr.originLocation.isNotBlank() && !curr.originLocation.equals(destination, ignoreCase = true)) curr.travelTimeMinutes else 0,
                        latitude = resolvedDest?.latitude ?: curr.latitude,
                        longitude = resolvedDest?.longitude ?: curr.longitude,
                        formattedAddress = resolvedDest?.formattedAddress ?: curr.formattedAddress,
                        distanceKm = 0.0
                    )
                    currentLocation = destination
                }
            } else {
                curr = curr.copy(originLocation = currentLocation)
            }

            adjustedTasks.add(curr)
        }

        return (adjustedTasks + backlog).sortedWith(
            compareBy<TaskBlockEntity> { it.isBacklog }.thenBy { it.startTimeMinutes }
        )
    }

    /**
     * Synchronous fallback buffer insertion
     */
    fun calculateAndInsertTravelBuffers(
        tasks: List<TaskBlockEntity>,
        defaultStartingLocation: String = "Home"
    ): List<TaskBlockEntity> {
        val nonBacklog = tasks.filter { !it.isBacklog }.sortedBy { it.startTimeMinutes }
        if (nonBacklog.isEmpty()) return tasks

        val backlog = tasks.filter { it.isBacklog }
        val adjustedTasks = mutableListOf<TaskBlockEntity>()
        var currentLocation = defaultStartingLocation

        for (i in nonBacklog.indices) {
            var curr = nonBacklog[i]
            val destination = curr.location.trim()

            if (destination.isNotBlank()) {
                val origin = if (curr.originLocation.isNotBlank() && !curr.originLocation.equals("Auto-detected", ignoreCase = true)) {
                    curr.originLocation.trim()
                } else {
                    currentLocation
                }

                // If consecutive locations differ
                if (!destination.equals(origin, ignoreCase = true)) {
                    val estimatedTransit = if (curr.travelTimeMinutes > 0) {
                        curr.travelTimeMinutes
                    } else {
                        TravelTimeManager.estimateTravelTime(origin, destination, curr.travelMode)
                    }

                    curr = curr.copy(
                        originLocation = origin,
                        travelTimeMinutes = estimatedTransit
                    )

                    // Verify spacing with previous scheduled task
                    if (adjustedTasks.isNotEmpty()) {
                        val prev = adjustedTasks.last()
                        val prevEnd = prev.startTimeMinutes + prev.durationMinutes + (if (prev.bufferMinutes > 0) prev.bufferMinutes else 0)
                        val requiredDeparture = curr.startTimeMinutes - curr.travelTimeMinutes

                        if (requiredDeparture < prevEnd) {
                            // Insufficient travel buffer gap!
                            // If current event is flexible, shift it forward to physically insert the transit buffer
                            if (!curr.isPinned && !curr.isMeeting) {
                                val resolvedStart = prevEnd + curr.travelTimeMinutes
                                curr = curr.copy(startTimeMinutes = resolvedStart)
                            }
                        }
                    }

                    currentLocation = destination
                } else {
                    // Same location: no travel buffer required
                    curr = curr.copy(
                        originLocation = origin,
                        travelTimeMinutes = if (curr.travelTimeMinutes > 0 && curr.originLocation.isNotBlank() && !curr.originLocation.equals(destination, ignoreCase = true)) curr.travelTimeMinutes else 0
                    )
                    currentLocation = destination
                }
            } else {
                // Task has no specific location, assume stays at current location
                curr = curr.copy(originLocation = currentLocation)
            }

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
        dayEndMinutes: Int
    ) {
        val openSlots = findAvailableSlots(scheduledList, dayStartMinutes, dayEndMinutes)
        val preferredTargetTime = when (task.energyLevel) {
            "HIGH_DEEP" -> 540 // 9:00 AM (Morning deep focus window)
            "MEDIUM_COLLAB" -> 780 // 1:00 PM (Mid-day collaborative)
            "LOW_SHALLOW" -> 960 // 4:00 PM (Afternoon admin)
            "EVENING_ROUTINE" -> 1080 // 6:00 PM
            else -> 600
        }.coerceIn(dayStartMinutes, dayEndMinutes)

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
        dayEndMinutes: Int
    ): TimeSlot? {
        val openSlots = findAvailableSlots(scheduledList, dayStartMinutes, dayEndMinutes)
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
