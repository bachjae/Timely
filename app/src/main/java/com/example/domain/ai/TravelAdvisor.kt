package com.example.domain.ai

import com.example.data.local.DepartureEstimateEntity
import com.example.data.local.TaskBlockEntity
import com.example.domain.time.Dates
import com.example.domain.travel.LeaveTimeCalculator
import com.example.domain.travel.TravelMode
import com.example.domain.travel.TravelSource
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
        "TRANSIT" -> "transit trip"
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
        ordered.forEach { t ->
            if (t.isCompleted || t.startTimeMinutes <= nowMinutes) return@forEach
            val dep = departures[TravelTargets.taskKey(t.id)]
            val stored = if (dep == null) plannedTravel(t, bufferMinutes) else null
            val travel = dep?.travelMinutes ?: stored?.first ?: return@forEach
            if (travel <= 0) return@forEach
            val leave = dep?.let { d ->
                // Against the block's own day, so a departure the evening before comes out negative.
                val arrival = Dates.toLocalDateTime(d.arrivalMillis)
                val departure = Dates.toLocalDateTime(d.departureMillis)
                t.startTimeMinutes - java.time.Duration.between(departure, arrival).toMinutes().toInt()
            } ?: stored!!.second
            if (leave < nowMinutes) out += Fact.Late(t.title, nowMinutes - leave)
            else out += Fact.Leave(t.title, leave, travel, dep?.travelMode ?: t.travelMode, dep?.isLive == true)

            val prev = ordered
                .filter { it !== t && !it.isCompleted && it.startTimeMinutes < t.startTimeMinutes }
                .maxByOrNull { it.startTimeMinutes + it.durationMinutes }
            if (prev != null) {
                val short = prev.startTimeMinutes + prev.durationMinutes + travel - t.startTimeMinutes
                if (short > 0) out += Fact.Tight(prev.title, t.title, short)
            }
        }
        return out
    }

    /** Travel minutes and leave minute from the block's own stored time, as the schedule shows them. */
    private fun plannedTravel(t: TaskBlockEntity, defaultBuffer: Int): Pair<Int, Int>? {
        if (t.travelTimeMinutes <= 0) return null
        val buffer = t.leaveAlertMinutes.takeIf { it >= 0 } ?: defaultBuffer
        val date = Dates.parseOrNull(t.dateString) ?: return t.travelTimeMinutes to
            (t.startTimeMinutes - t.travelTimeMinutes - buffer)
        val plan = LeaveTimeCalculator.plan(
            date.atStartOfDay().plusMinutes(t.startTimeMinutes.toLong()),
            t.travelTimeMinutes * 60.0,
            TravelMode.from(t.travelMode),
            buffer,
            trafficAdjusted = t.travelSource != TravelSource.MEASURED.name &&
                t.travelSource != TravelSource.ESTIMATED.name || t.travelMode.equals("TRANSIT", ignoreCase = true)
        )
        return plan.travelMinutes to (t.startTimeMinutes - plan.travelMinutes - buffer)
    }

    fun describe(fact: Fact): String = when (fact) {
        is Fact.Leave -> "Leave at ${Dates.formatTime(fact.leaveMinutes)} for ${fact.title} (${fact.travelMinutes} min ${modeWord(fact.mode)}${if (fact.live) ", live" else ""})."
        is Fact.Tight -> "${fact.previous} to ${fact.next} is ${fact.shortByMinutes} min short; leave early or move ${fact.next}."
        is Fact.Late -> "You're ${fact.minutesLate} min past the time to leave for ${fact.title}."
    }

    /** Plain wording, used when the model is off or its wording fails the check. */
    fun template(facts: List<Fact>): String =
        facts.sortedBy { if (it is Fact.Leave) 1 else 0 }.take(3).joinToString(" ") { describe(it) }

    private val TIME = Regex("(?i)\\b\\d{1,2}(?::\\d{2})?\\s*(?:a\\.?m\\.?|p\\.?m\\.?)|\\b\\d{1,2}:\\d{2}\\b")
    private val NUMBER = Regex("\\b\\d+\\b")

    private fun normalise(time: String) = time.lowercase().replace(Regex("[\\s.]"), "")

    /**
     * True when [text] is a usable rewording: short, and every clock time and number in it comes
     * from the facts. A model that invents "leave at 9:40" is ignored.
     */
    fun acceptPhrasing(text: String, facts: List<Fact>): Boolean {
        if (text.isBlank() || text.length > 320) return false
        val source = facts.joinToString(" ") { describe(it) }
        val allowedTimes = TIME.findAll(source).map { normalise(it.value) }.toSet()
        if (TIME.findAll(text).any { normalise(it.value) !in allowedTimes }) return false
        val withoutTimes = TIME.replace(text, " ")
        val allowedNumbers = NUMBER.findAll(source).map { it.value }.toSet()
        return NUMBER.findAll(withoutTimes).all { it.value in allowedNumbers }
    }
}
