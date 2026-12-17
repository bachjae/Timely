package com.example.domain.ai

import com.example.data.local.DepartureEstimateEntity
import com.example.data.local.TaskBlockEntity
import com.example.domain.time.Dates
import com.example.domain.travel.TravelTargets

/**
 * The facts behind today's travel brief, computed by the engine. The model may only reword them;
 * [acceptPhrasing] rejects any wording that mentions a time the facts don't contain.
 */
object TravelAdvisor {

    sealed interface Fact {
        /** Leave at [leaveMinutes] for [title]. */
        data class Leave(val title: String, val leaveMinutes: Int, val travelMinutes: Int, val mode: String, val live: Boolean) : Fact
        /** The journey into [next] doesn't fit after [previous] ends. */
        data class Tight(val previous: String, val next: String, val shortByMinutes: Int) : Fact
        /** Departure for [title] has already passed. */
        data class Late(val title: String, val minutesLate: Int) : Fact
    }

    data class Brief(val facts: List<Fact>, val text: String, val byAi: Boolean)

    private fun modeWord(mode: String) = when (mode.uppercase()) {
        "WALKING" -> "walk"
        "CYCLING" -> "ride"
        else -> "drive"
    }

    fun facts(
        todays: List<TaskBlockEntity>,
        departures: Map<String, DepartureEstimateEntity>,
        nowMinutes: Int,
        bufferMinutes: Int
    ): List<Fact> {
        val ordered = todays.filter { !it.isBacklog }.sortedBy { it.startTimeMinutes }
        val out = mutableListOf<Fact>()
        ordered.forEachIndexed { i, t ->
            if (t.isCompleted || t.startTimeMinutes <= nowMinutes) return@forEachIndexed
            val dep = departures[TravelTargets.taskKey(t.id)]
            val travel = dep?.travelMinutes ?: t.travelTimeMinutes
            if (travel <= 0) return@forEachIndexed
            // Minutes from the block's own midnight: a departure late the evening before is negative.
            val leave = dep?.let {
                val at = Dates.toLocalDateTime(it.departureMillis)
                val day = Dates.parseOrNull(t.dateString) ?: at.toLocalDate()
                at.hour * 60 + at.minute + 1440 * java.time.temporal.ChronoUnit.DAYS.between(day, at.toLocalDate()).toInt()
            } ?: (t.startTimeMinutes - travel - bufferMinutes)
            if (leave < nowMinutes) out += Fact.Late(t.title, nowMinutes - leave)
            else out += Fact.Leave(t.title, leave, travel, dep?.travelMode ?: t.travelMode, dep?.isLive == true)

            val prev = ordered.getOrNull(i - 1)
            if (prev != null && !prev.isCompleted) {
                val short = prev.startTimeMinutes + prev.durationMinutes + travel - t.startTimeMinutes
                if (short > 0) out += Fact.Tight(prev.title, t.title, short)
            }
        }
        return out
    }

    fun describe(fact: Fact): String = when (fact) {
        is Fact.Leave -> "Leave at ${Dates.formatTime(fact.leaveMinutes)} for ${fact.title} (${fact.travelMinutes} min ${modeWord(fact.mode)}${if (fact.live) ", live" else ""})."
        is Fact.Tight -> "${fact.previous} to ${fact.next} is ${fact.shortByMinutes} min short. Leave early or move ${fact.next}."
        is Fact.Late -> "You're ${fact.minutesLate} min past the time to leave for ${fact.title}."
    }

    /** Plain wording, used when the model is off or its wording fails the check. */
    fun template(facts: List<Fact>): String =
        facts.sortedBy { if (it is Fact.Leave) 1 else 0 }.take(3).joinToString(" ") { describe(it) }

    private val TIME = Regex("(?i)\\b\\d{1,2}(?::\\d{2})?\\s*(?:a\\.?m\\.?|p\\.?m\\.?)|\\b\\d{1,2}:\\d{2}\\b")
    private val NUMBER = Regex("\\b\\d+\\b")
    private val NEGATION = Regex("(?i)\\b(no|not|don't|dont|never|no need|skip|cancel\\w*)\\b")

    private fun normalise(time: String) = time.lowercase().replace(Regex("[\\s.]"), "")

    /**
     * True when [text] is a usable rewording: short, and every clock time and number in it comes
     * from the facts. A model that invents "leave at 9:40" is ignored.
     */
    fun acceptPhrasing(text: String, facts: List<Fact>): Boolean {
        if (text.isBlank() || text.length > 320) return false
        // Only a single plain departure is reworded. Warnings stay in the engine's words (a model
        // must not soften "you're late"), and with two trips it could swap their times.
        val trip = facts.singleOrNull() as? Fact.Leave ?: return false
        if (!text.contains(trip.title, ignoreCase = true)) return false
        if (NEGATION.containsMatchIn(text)) return false
        val source = facts.joinToString(" ") { describe(it) }
        val allowedTimes = TIME.findAll(source).map { normalise(it.value) }.toSet()
        val usedTimes = TIME.findAll(text).map { normalise(it.value) }.toSet()
        if (usedTimes != allowedTimes) return false
        val withoutTimes = TIME.replace(text, " ")
        val allowedNumbers = NUMBER.findAll(source).map { it.value }.toSet()
        return NUMBER.findAll(withoutTimes).all { it.value in allowedNumbers }
    }
}
