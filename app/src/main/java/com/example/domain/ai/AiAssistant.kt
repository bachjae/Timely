package com.example.domain.ai

import com.example.data.local.HabitEntity
import com.example.data.local.TaskBlockEntity
import com.example.domain.engine.AutoSchedulerEngine
import java.time.LocalDateTime

/**
 * The three AI features. In each, the model only proposes; the engine checks the proposal and
 * falls back to its own deterministic answer when the model is off, slow, or wrong.
 */
class AiAssistant(private val generator: TextGenerator) {

    /** Smart add: a checked reading of a quick-add line, or null to use [QuickAddParser] alone. */
    suspend fun smartAdd(input: String, now: LocalDateTime = LocalDateTime.now()): SmartAddProposal? {
        if (input.isBlank()) return null
        val output = generator.generate(AiPrompts.smartAdd(input, now)) ?: return null
        return AiParsers.parseSmartAdd(output, input, now)
    }

    data class DayPlan(
        val result: List<TaskBlockEntity>,
        val aiPlaced: Int,
        val rejected: Int
    )

    /**
     * Plan my day. The model places flexible blocks around fixed ones; [PlanVerifier] keeps only
     * valid placements; [AutoSchedulerEngine] places whatever is left. Null when the model gave
     * nothing usable, so the caller runs the plain engine.
     */
    suspend fun planDay(
        date: String,
        fixed: List<TaskBlockEntity>,
        flexible: List<TaskBlockEntity>,
        habits: List<HabitEntity>,
        dayStartMinutes: Int,
        dayEndMinutes: Int,
        earliestMinutes: Int,
        workHours: com.example.domain.schedule.WorkHours = com.example.domain.schedule.WorkHours.NONE
    ): DayPlan? {
        val workDay = runCatching { java.time.LocalDate.parse(date) }.getOrNull()?.let(workHours::appliesOn) == true
        // What the model may place. Blocks under way stay put; completed backlog rows and (on work
        // days) habits are left to the engine, which knows the rules for them.
        val (underWay, rest) = flexible.partition {
            AutoSchedulerEngine.isUnderWay(it, date, dayStartMinutes, earliestMinutes)
        }
        val (open, held) = rest.partition { t ->
            !t.isCompleted && !(workDay && habits.any { it.title.equals(t.title, ignoreCase = true) })
        }
        if (open.isEmpty()) return null
        val busy = fixed + underWay
        val prompt = AiPrompts.planDay(date, busy, open, dayStartMinutes, dayEndMinutes, earliestMinutes, workHours)
        val slots = generator.generate(prompt)?.let(AiParsers::parsePlan) ?: return null
        val outcome = PlanVerifier.verify(
            slots, busy, open, dayStartMinutes, dayEndMinutes, earliestMinutes,
            if (workDay) workHours else com.example.domain.schedule.WorkHours.NONE
        )
        if (outcome.accepted.isEmpty()) return null
        val accepted = outcome.accepted.map { it.copy(dateString = date) }

        // Hold fixed and accepted blocks in place while the engine fills the rest, then restore flags.
        val anchors = (busy + accepted).map { it.copy(isPinned = true) }
        val originalPin = (busy + accepted).associate { it.id to it.isPinned }
        val result = AutoSchedulerEngine.autoScheduleDay(
            dateString = date,
            currentScheduled = anchors,
            backlogTasks = outcome.leftover + held,
            habits = habits,
            allowSplitting = true,
            dayStartMinutes = dayStartMinutes,
            dayEndMinutes = dayEndMinutes,
            workHours = workHours,
            earliestMinutes = earliestMinutes
        ).map { t -> originalPin[t.id]?.let { t.copy(isPinned = it) } ?: t }
        return DayPlan(result, outcome.accepted.size, outcome.rejected)
    }

    /** Travel advice: engine facts, reworded by the model only if the wording passes the check. */
    suspend fun travelBrief(facts: List<TravelAdvisor.Fact>, useModel: Boolean): TravelAdvisor.Brief? {
        if (facts.isEmpty()) return null
        val template = TravelAdvisor.template(facts)
        if (!useModel) return TravelAdvisor.Brief(facts, template, byAi = false)
        val worded = generator.generate(AiPrompts.travelBrief(facts))
            ?.trim()?.removeSurrounding("\"")?.lines()?.joinToString(" ") { it.trim().removePrefix("- ") }?.trim()
        return if (worded != null && TravelAdvisor.acceptPhrasing(worded, facts)) {
            TravelAdvisor.Brief(facts, worded, byAi = true)
        } else {
            TravelAdvisor.Brief(facts, template, byAi = false)
        }
    }
}
