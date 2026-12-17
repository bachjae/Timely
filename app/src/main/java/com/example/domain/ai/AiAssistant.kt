package com.example.domain.ai

import com.example.data.local.HabitEntity
import com.example.data.local.TaskBlockEntity
import com.example.domain.engine.AutoSchedulerEngine
import java.time.LocalDateTime

/**
 * The three AI features. In each, the model only proposes; the engine checks the proposal and
 * falls back to its own deterministic answer when the model is off, slow, or wrong.
 */
class AiAssistant(private val generator: TextGenerator, private val offline: OfflinePlanner?) {
    constructor(generator: TextGenerator) : this(generator, null)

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
        earliestMinutes: Int
    ): DayPlan? {
        if (flexible.isEmpty()) return null
        val prompt = AiPrompts.planDay(date, fixed, flexible, dayStartMinutes, dayEndMinutes, earliestMinutes)
        fun check(slots: List<PlanSlot>?) = slots?.takeIf { it.isNotEmpty() }
            ?.let { PlanVerifier.verify(it, fixed, flexible, dayStartMinutes, dayEndMinutes, earliestMinutes) }
            ?.takeIf { it.accepted.isNotEmpty() }
        // The generative model first; if it gives nothing that passes the checks, the bundled one.
        val outcome = check(generator.generate(prompt)?.let(AiParsers::parsePlan))
            ?: check(offline?.suggest(fixed, flexible, maxOf(dayStartMinutes, earliestMinutes), dayEndMinutes))
            ?: return null

        // Hold fixed and accepted blocks in place while the engine fills the rest, then restore flags.
        val anchors = (fixed + outcome.accepted).map { it.copy(isPinned = true) }
        val originalPin = (fixed + outcome.accepted).associate { it.id to it.isPinned }
        val result = AutoSchedulerEngine.autoScheduleDay(
            dateString = date,
            currentScheduled = anchors,
            backlogTasks = outcome.leftover,
            habits = habits,
            allowSplitting = true,
            dayStartMinutes = maxOf(dayStartMinutes, earliestMinutes),
            dayEndMinutes = dayEndMinutes
        ).map { t -> originalPin[t.id]?.let { t.copy(isPinned = it) } ?: t }
        return DayPlan(result, outcome.accepted.size, outcome.rejected)
    }

    /** Travel advice: engine facts, reworded by the model only if the wording passes the check. */
    suspend fun travelBrief(facts: List<TravelAdvisor.Fact>, useModel: Boolean): TravelAdvisor.Brief? {
        if (facts.isEmpty()) return null
        val template = TravelAdvisor.template(facts)
        // Only plain departures are reworded; warnings always use the engine's exact wording.
        if (!useModel || facts.singleOrNull() !is TravelAdvisor.Fact.Leave) return TravelAdvisor.Brief(facts, template, byAi = false)
        val worded = generator.generate(AiPrompts.travelBrief(facts))
            ?.trim()?.removeSurrounding("\"")?.lines()?.joinToString(" ") { it.trim().removePrefix("- ") }?.trim()
        return if (worded != null && TravelAdvisor.acceptPhrasing(worded, facts)) {
            TravelAdvisor.Brief(facts, worded, byAi = true)
        } else {
            TravelAdvisor.Brief(facts, template, byAi = false)
        }
    }
}
