package com.example.domain.ai

import com.example.data.local.TaskBlockEntity
import com.example.domain.engine.AutoSchedulerEngine
import com.example.domain.reminders.QuickAddParser
import com.example.domain.reminders.Repeat
import kotlin.math.abs
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class OfflinePlanner(private val model: MiniLm) {
    /**
     * Reads a quick-add line without a generative model: the rule parser finds dates, ranges,
     * durations and places; MiniLM (when [useModel]) adds "this sounds like an appointment" for
     * lines the rules can't call. Null when the line is a plain reminder.
     */
    suspend fun smartAdd(text: String, savedNames: List<String>, useModel: Boolean = true): SmartAddProposal? = withContext(Dispatchers.Default) {
        val rule = QuickAddParser.parse(text)
        var title = rule.title
        val saved = savedNames.sortedByDescending { it.length }.firstOrNull { name ->
            listOf("at", "near", "to", "@").firstOrNull { title.endsWith(" $it $name", ignoreCase = true) }
                ?.also { title = title.dropLast(" $it $name".length).trim() } != null
        } ?: rule.place?.let { p -> savedNames.firstOrNull { it.equals(p, ignoreCase = true) } }
        val place = saved ?: rule.place
        if (title.isBlank()) title = rule.title
        val timed = rule.dueAt != null && !rule.isAllDay
        // Blocks can't repeat yet, so anything with a repeat stays a reminder and keeps it.
        val event = timed && rule.repeatRule == Repeat.NONE && (rule.isEvent || (useModel &&
            runCatching { model.classify(title) }.getOrNull() == MiniLm.Intent.EVENT))
        if (!event && place == null) return@withContext null
        SmartAddProposal(event, title, rule.dueAt, rule.isAllDay, rule.durationMinutes ?: 60, place,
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
