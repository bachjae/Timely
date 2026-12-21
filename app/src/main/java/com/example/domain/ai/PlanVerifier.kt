package com.example.domain.ai

import com.example.data.local.TaskBlockEntity
import com.example.domain.engine.AutoSchedulerEngine
import com.example.domain.schedule.WorkHours

/**
 * Checks a day plan proposed by the model. Each slot is accepted only if the block exists and is
 * movable, fits inside the day, starts after now, overlaps nothing already placed, and leaves room
 * for its journey. When work hours are given (the caller passes them for work days only), Work and
 * Deep Work must sit inside them and everything else outside. Rejected and unmentioned blocks are left for the deterministic
 * scheduler.
 */
object PlanVerifier {

    data class Outcome(
        /** Accepted blocks, at their proposed start, no longer in the backlog. */
        val accepted: List<TaskBlockEntity>,
        /** Flexible blocks the model didn't place, or placed somewhere invalid. */
        val leftover: List<TaskBlockEntity>,
        val rejected: Int
    )

    fun isFixed(t: TaskBlockEntity): Boolean =
        t.isPinned || t.isMeeting || t.isCompleted || t.calendarSource != "LOCAL"

    fun verify(
        slots: List<PlanSlot>,
        fixed: List<TaskBlockEntity>,
        flexible: List<TaskBlockEntity>,
        dayStartMinutes: Int,
        dayEndMinutes: Int,
        earliestMinutes: Int = dayStartMinutes,
        workHours: WorkHours = WorkHours.NONE
    ): Outcome {
        val byId = flexible.associateBy { it.id }
        // A fixed block's journey is taken time too.
        val placed = fixed.filterNot(AutoSchedulerEngine::isAllDayImport)
            .map { it.startTimeMinutes - maxOf(0, it.travelTimeMinutes) to it.startTimeMinutes + it.durationMinutes }
            .toMutableList()
        val accepted = mutableListOf<TaskBlockEntity>()
        val used = mutableSetOf<Long>()
        var rejected = 0
        val day = AutoSchedulerEngine.dayIntervals(dayStartMinutes, dayEndMinutes, earliestMinutes)
        val work = if (workHours.days.isNotEmpty() && workHours.startMinutes != workHours.endMinutes) {
            AutoSchedulerEngine.workIntervals(workHours.startMinutes, workHours.endMinutes)
        } else {
            emptyList()
        }

        for (slot in slots.sortedBy { it.startMinutes }) {
            val task = byId[slot.id]
            if (task == null || slot.id in used || task.isCompleted) { rejected++; continue }
            val start = slot.startMinutes
            val end = start + task.durationMinutes
            // A block with a journey needs that much free time before it, after whatever precedes it.
            val travel = if (task.travelTimeMinutes > 0) task.travelTimeMinutes else 0
            val rightTime = work.isEmpty() || if (WorkHours.isWorkCategory(task.category)) {
                AutoSchedulerEngine.fits(work, start, task.durationMinutes)
            } else {
                work.none { start < it.end && it.start < end }
            }
            val ok = rightTime && AutoSchedulerEngine.fits(day, start - travel, travel + task.durationMinutes) &&
                placed.none { (s, e) -> start - travel < e && s < end }
            if (!ok) { rejected++; continue }
            placed += start - travel to end
            used += slot.id
            accepted += task.copy(startTimeMinutes = start, isBacklog = false)
        }
        return Outcome(accepted, flexible.filter { it.id !in used }, rejected)
    }
}
