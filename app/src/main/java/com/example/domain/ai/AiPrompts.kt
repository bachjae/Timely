package com.example.domain.ai

import com.example.data.local.TaskBlockEntity
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale

/** Prompts for Gemma 3 1B. Short, one task each, with an example, and JSON-only answers. */
object AiPrompts {

    private val DAY = DateTimeFormatter.ofPattern("EEEE yyyy-MM-dd HH:mm", Locale.US)

    private fun hhmm(minutes: Int) = "%02d:%02d".format(minutes / 60, minutes % 60)

    fun smartAdd(input: String, now: LocalDateTime): String = """
        Turn the note into JSON for a planner app. Now is ${now.format(DAY)}.
        Fields: kind ("event" if it is an appointment or meeting with a time, "task" if it is a piece of work with no set time, else "reminder"), title (short, without the date, time or place), date (YYYY-MM-DD or null), time (HH:MM 24h or null), duration (minutes, events only), place (only a place named in the note, else null), mode ("drive", "walk" or "cycle"), repeat ("none", "daily", "weekly", "monthly", "yearly"), days (ISO weekdays 1-7 for weekly).
        Example note: Dentist at Bright Smile Clinic Friday 3pm for 45 minutes
        Example JSON: {"kind":"event","title":"Dentist","date":"2026-01-09","time":"15:00","duration":45,"place":"Bright Smile Clinic","mode":"drive","repeat":"none","days":[]}
        Answer with the JSON only.
        Note: ${input.replace("\n", " ").take(300)}
    """.trimIndent()

    fun planDay(
        date: String,
        fixed: List<TaskBlockEntity>,
        flexible: List<TaskBlockEntity>,
        dayStartMinutes: Int,
        dayEndMinutes: Int,
        earliestMinutes: Int,
        workHours: com.example.domain.schedule.WorkHours = com.example.domain.schedule.WorkHours.NONE
    ): String {
        val workDay = runCatching { java.time.LocalDate.parse(date) }.getOrNull()?.let(workHours::appliesOn) == true
        val work = if (workDay) {
            "Work hours ${hhmm(workHours.startMinutes)}-${hhmm(workHours.endMinutes)}: " +
                "Work and Deep Work only inside them, everything else outside."
        } else {
            ""
        }
        val busy = fixed.filterNot(com.example.domain.engine.AutoSchedulerEngine::isAllDayImport).sortedBy { it.startTimeMinutes }.joinToString("\n") {
            "- ${hhmm(it.startTimeMinutes)}-${hhmm(it.startTimeMinutes + it.durationMinutes)} ${it.title.take(40)}"
        }.ifBlank { "- none" }
        val todo = flexible.joinToString("\n") { t ->
            val pref = t.timeOfDayPreference.takeIf { it != "ANY" }?.lowercase()?.let { ", prefers $it" }.orEmpty()
            val energy = when (t.energyLevel) {
                "HIGH_DEEP" -> ", deep focus"
                "LOW_SHALLOW" -> ", light"
                else -> ""
            }
            val travel = if (t.travelTimeMinutes > 0) ", needs ${t.travelTimeMinutes} min travel before" else ""
            "- id ${t.id}: ${t.title.take(40)} (${t.category}), ${t.durationMinutes} min$pref$energy$travel"
        }
        return """
            Plan $date. Day ${hhmm(dayStartMinutes)}-${hhmm(dayEndMinutes)}. Nothing may start before ${hhmm(earliestMinutes)}.
            $work
            Busy (do not overlap):
            $busy
            To place:
            $todo
            Put deep focus work in the morning, light tasks later, leave travel time free before a task that needs it, and never overlap.
            Answer with JSON only, like {"plan":[{"id":1,"start":"09:00"}]}
        """.trimIndent()
    }

    fun travelBrief(facts: List<TravelAdvisor.Fact>): String = """
        Rewrite these travel notes as one or two short, friendly sentences for a phone notification card. Keep every time exactly as written. Do not add times, numbers or advice that are not in the notes.
        Notes:
        ${facts.joinToString("\n") { "- " + TravelAdvisor.describe(it) }}
    """.trimIndent()
}
