package com.example.domain.engine

import java.time.*
import java.time.format.DateTimeFormatter
import java.time.zone.ZoneOffsetTransitionRule
import java.time.zone.ZoneRules

/** Feed-local rules avoid registering untrusted TZIDs in the process-wide zone provider. */
internal class CalendarZones(lines: List<String>) {
    private val custom = mutableMapOf<String, ZoneRules>()

    init {
        var id = ""
        val parts = mutableListOf<MutableMap<String, String>>()
        var part: MutableMap<String, String>? = null
        var active = false
        for (line in lines) {
            when (line) {
                "BEGIN:VTIMEZONE" -> {
                    active = true
                    parts.clear()
                    id = ""
                    part = null
                }
                "END:VTIMEZONE" -> {
                    if (active && id.isNotEmpty()) buildRules(parts)?.let { custom[id] = it }
                    active = false
                }
                else -> if (active) when (line) {
                    "BEGIN:STANDARD", "BEGIN:DAYLIGHT" -> {
                        part = mutableMapOf("type" to line.substringAfter(':'))
                        parts.add(part)
                    }
                    "END:STANDARD", "END:DAYLIGHT" -> part = null
                    else -> if (line.startsWith("TZID:")) id = line.substringAfter(':').removePrefix("/")
                        else part?.put(line.substringBefore(';').substringBefore(':'), line.substringAfter(':'))
                }
            }
        }
    }

    fun rules(raw: String): ZoneRules {
        val id = raw.removePrefix("/")
        return try {
            ZoneId.of(windows[id] ?: id).rules
        } catch (e: DateTimeException) {
            custom[id] ?: throw e
        }
    }

    private fun buildRules(parts: List<Map<String, String>>): ZoneRules? {
        val standard = parts.lastOrNull { it["type"] == "STANDARD" } ?: return null
        val offset = runCatching { ZoneOffset.of(standard.getValue("TZOFFSETTO")) }.getOrNull() ?: return null
        val daylight = parts.lastOrNull { it["type"] == "DAYLIGHT" } ?: return ZoneRules.of(offset)
        return runCatching {
            val rules = listOf(standard, daylight).map { transition(it, offset) }
                .sortedBy { it.createTransition(1900).instant }
            require(rules.first().offsetBefore == rules.last().offsetAfter &&
                rules.first().offsetAfter == rules.last().offsetBefore)
            // ZoneRules needs concrete transitions before it will consult recurring rules.
            val seed = rules.map { it.createTransition(1900) }
            ZoneRules.of(offset, seed.first().offsetBefore, emptyList(), seed, rules)
        }.getOrElse { ZoneRules.of(offset) }
    }

    private fun transition(part: Map<String, String>, standard: ZoneOffset): ZoneOffsetTransitionRule {
        val rule = part.getValue("RRULE").split(';').associate {
            it.substringBefore('=') to it.substringAfter('=')
        }
        require(rule["FREQ"] == "YEARLY" && (rule["INTERVAL"] ?: "1") == "1")
        val day = rule.getValue("BYDAY")
        val ordinal = day.dropLast(2).toInt()
        require(ordinal in 1..4 || ordinal in -4..-1)
        val indicator = if (ordinal > 0) 1 + 7 * (ordinal - 1) else -1 + 7 * (ordinal + 1)
        val weekday = DayOfWeek.values().first { it.name.startsWith(day.takeLast(2)) }
        val time = LocalTime.parse(part.getValue("DTSTART").substringAfter('T'), DateTimeFormatter.ofPattern("HHmmss"))
        return ZoneOffsetTransitionRule.of(
            Month.of(rule.getValue("BYMONTH").toInt()), indicator, weekday, time, false,
            ZoneOffsetTransitionRule.TimeDefinition.WALL, standard,
            ZoneOffset.of(part.getValue("TZOFFSETFROM")), ZoneOffset.of(part.getValue("TZOFFSETTO"))
        )
    }

    companion object {
        private val windows = mapOf(
            "Pacific Standard Time" to "America/Los_Angeles",
            "Eastern Standard Time" to "America/New_York",
            "Central Standard Time" to "America/Chicago",
            "Mountain Standard Time" to "America/Denver",
            "US Mountain Standard Time" to "America/Phoenix",
            "Alaskan Standard Time" to "America/Anchorage",
            "Hawaiian Standard Time" to "Pacific/Honolulu",
            "Atlantic Standard Time" to "America/Halifax",
            "W. Europe Standard Time" to "Europe/Berlin",
            "GMT Standard Time" to "Europe/London",
            "Romance Standard Time" to "Europe/Paris",
            "Central Europe Standard Time" to "Europe/Budapest",
            "Central European Standard Time" to "Europe/Warsaw",
            "India Standard Time" to "Asia/Kolkata",
            "Tokyo Standard Time" to "Asia/Tokyo",
            "China Standard Time" to "Asia/Shanghai",
            "Singapore Standard Time" to "Asia/Singapore",
            "AUS Eastern Standard Time" to "Australia/Sydney",
            "New Zealand Standard Time" to "Pacific/Auckland"
        )
    }
}
