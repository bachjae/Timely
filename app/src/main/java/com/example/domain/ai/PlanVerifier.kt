package com.example.domain.ai

import com.example.data.local.TaskBlockEntity

/**
 * Checks a day plan proposed by the model. Each slot is accepted only if the block exists and is
 * movable, fits inside the working day, starts after now, overlaps nothing already placed, and
 * leaves room for its journey. Rejected and unmentioned blocks are left for the deterministic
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
        earliestMinutes: Int = dayStartMinutes
    ): Outcome {
        val byId = flexible.associateBy { it.id }
        // A fixed block also occupies its journey there and any buffer after it.
        val placed = fixed.map {
            it.startTimeMinutes.toLong() - it.travelTimeMinutes.coerceAtLeast(0) to
                it.startTimeMinutes.toLong() + it.durationMinutes + it.bufferMinutes.coerceAtLeast(0)
        }.toMutableList()
        val accepted = mutableListOf<TaskBlockEntity>()
        val used = mutableSetOf<Long>()
        var rejected = 0
        val floor = maxOf(dayStartMinutes, earliestMinutes)

        for (slot in slots.sortedBy { it.startMinutes }) {
            val task = byId[slot.id]
            if (task == null || slot.id in used) { rejected++; continue }
            val start = slot.startMinutes.toLong()
            val end = start + task.durationMinutes
            // A block with a journey needs that much free time before it, after whatever precedes it.
            val travel = if (task.travelTimeMinutes > 0) task.travelTimeMinutes else 0
            // Every block holds its journey before it and its buffer after it, as in the engine.
            val buffer = task.bufferMinutes.coerceAtLeast(0)
            val ok = task.durationMinutes > 0 && start - travel >= floor && end <= dayEndMinutes &&
                placed.none { (s, e) -> start - travel < e && s < end + buffer }
            if (!ok) { rejected++; continue }
            placed += start - travel to end + buffer
            used += slot.id
            accepted += task.copy(startTimeMinutes = slot.startMinutes, isBacklog = false)
        }
        return Outcome(accepted, flexible.filter { it.id !in used }, rejected)
    }
}
