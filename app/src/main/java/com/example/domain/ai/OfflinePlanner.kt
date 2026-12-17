package com.example.domain.ai

import com.example.data.local.TaskBlockEntity
import com.example.domain.engine.AutoSchedulerEngine
import com.example.domain.reminders.QuickAddParser
import com.example.domain.reminders.Repeat
import kotlin.math.abs
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class OfflinePlanner(private val model: MiniLm) {
    suspend fun smartAdd(text: String, savedNames: List<String>): SmartAddProposal? = withContext(Dispatchers.Default) {
        val rule = QuickAddParser.parse(text)
        var title = rule.title
        val place = savedNames.firstOrNull { name ->
            listOf("at", "near", "to").firstOrNull { title.endsWith(" $it $name", ignoreCase = true) }
                ?.also { title = title.dropLast(" $it $name".length).trim() } != null
        }
        if (title.isBlank()) title = rule.title
        val event = rule.dueAt != null && !rule.isAllDay && rule.repeatRule == Repeat.NONE &&
            model.classify(title) == MiniLm.Intent.EVENT
        if (!event && place == null) return@withContext null
        SmartAddProposal(event, title, rule.dueAt, rule.isAllDay, 60, place,
            "DRIVING", rule.repeatRule, rule.repeatDetail)
    }

    /** Infer a preferred start for flexible tasks, then reserve real gaps including travel. */
    suspend fun suggest(
        fixed: List<TaskBlockEntity>, flexible: List<TaskBlockEntity>, start: Int, end: Int
    ): List<PlanSlot> = withContext(Dispatchers.Default) {
        if (end <= start) return@withContext emptyList()
        val occupied = fixed.toMutableList()
        val slots = mutableListOf<PlanSlot>()
        for (task in flexible.sortedByDescending { it.durationMinutes }.take(32)) {
            val target = model.classify(task.title)?.preferredMinute ?: continue
            val travel = task.travelTimeMinutes.coerceAtLeast(0)
            val time = AutoSchedulerEngine.findAvailableSlots(occupied, start, end)
                .filter { it.duration >= task.durationMinutes + travel }
                .map { target.coerceIn(it.start + travel, it.end - task.durationMinutes) }
                .minByOrNull { abs(it - target) } ?: continue
            slots += PlanSlot(task.id, time)
            occupied += task.copy(isBacklog = false, startTimeMinutes = time)
        }
        slots
    }
}
