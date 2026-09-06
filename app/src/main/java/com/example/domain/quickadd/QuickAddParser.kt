package com.example.domain.quickadd

import com.example.domain.engine.ActivityMatcher
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale

/**
 * Turns one typed line into a block.
 *
 * The add/edit form is the right tool for a block with a location, a travel buffer and a category
 * — and completely the wrong one for "gym at 7". Most of what anybody adds is a name and a time,
 * and making them cross a form for it is the reason things never get added at all.
 *
 * Everything here is pure and testable, which matters more than usual: a parser that quietly
 * mis-reads "9-11" is worse than no parser, because the user has already looked away.
 *
 * Deliberately conservative. A bare number is never a time — "level 7" and "chapter 3" are
 * ordinary words, and a parser that grabs them produces a block called "level" at seven in the
 * morning. A time needs a colon, an am/pm, or the word "at" in front of it.
 */
object QuickAddParser {

    /**
     * What one line asked for.
     *
     * [startMinutes] and [durationMinutes] are null when the line did not say, so the caller can
     * apply its own defaults (or leave the time for the scheduler to choose) rather than being
     * handed a guess it cannot distinguish from an instruction.
     */
    data class Parsed(
        val title: String,
        val dateString: String,
        val startMinutes: Int?,
        val durationMinutes: Int?,
        val category: String?,
        /** True when the user named a day other than today. */
        val dateWasStated: Boolean
    ) {
        val isUsable: Boolean get() = title.isNotBlank()
    }

    private val DAY_FORMAT = SimpleDateFormat("yyyy-MM-dd", Locale.US)

    private val WEEKDAYS = mapOf(
        "monday" to Calendar.MONDAY, "mon" to Calendar.MONDAY,
        "tuesday" to Calendar.TUESDAY, "tue" to Calendar.TUESDAY, "tues" to Calendar.TUESDAY,
        "wednesday" to Calendar.WEDNESDAY, "wed" to Calendar.WEDNESDAY,
        "thursday" to Calendar.THURSDAY, "thu" to Calendar.THURSDAY, "thur" to Calendar.THURSDAY,
        "thurs" to Calendar.THURSDAY,
        "friday" to Calendar.FRIDAY, "fri" to Calendar.FRIDAY,
        "saturday" to Calendar.SATURDAY, "sat" to Calendar.SATURDAY,
        "sunday" to Calendar.SUNDAY, "sun" to Calendar.SUNDAY
    )

    /** Words that carry a time of day but no clock reading. */
    private val TIME_WORDS = mapOf(
        "morning" to 9 * 60,
        "noon" to 12 * 60,
        "midday" to 12 * 60,
        "afternoon" to 14 * 60,
        "evening" to 18 * 60,
        "tonight" to 19 * 60,
        "night" to 20 * 60
    )

    /** Filler that only ever glued a time to a title: dropping it keeps the title readable. */
    private val CONNECTORS = setOf("at", "on", "from", "for", "@")

    private val DURATION = Regex("^(\\d+(?:\\.\\d+)?)(h|hr|hrs|hour|hours|m|min|mins|minute|minutes)$")
    private val HOURS_AND_MINUTES = Regex("^(\\d{1,2})h(\\d{1,2})m?$")
    private val CLOCK = Regex("^(\\d{1,2})(?::(\\d{2}))?(am|pm|a|p)?$")
    private val RANGE = Regex("^(\\d{1,2})(?::(\\d{2}))?(am|pm)?-(\\d{1,2})(?::(\\d{2}))?(am|pm)?$")
    private val ISO_DATE = Regex("^\\d{4}-\\d{2}-\\d{2}$")

    /**
     * Reads [input] against [todayDateString] as "now".
     *
     * @param nowMinutes the current minute of the day, used only to decide whether a bare "7pm"
     *   that has already gone by means tonight or tomorrow.
     */
    fun parse(input: String, todayDateString: String, nowMinutes: Int = -1): Parsed {
        val tokens = input.trim().split(Regex("\\s+")).filter { it.isNotBlank() }

        val titleWords = mutableListOf<String>()
        var start: Int? = null
        var end: Int? = null
        var duration: Int? = null
        var date: String? = null
        var pendingConnector = false

        var index = 0
        while (index < tokens.size) {
            val raw = tokens[index]
            val token = raw.lowercase(Locale.US).trim(',', '.', ';')

            val range = RANGE.matchEntire(token)
            if (range != null && start == null) {
                val (s, e) = readRange(range)
                start = s
                end = e
                pendingConnector = false
                index++
                continue
            }

            val hm = HOURS_AND_MINUTES.matchEntire(token)
            if (hm != null && duration == null) {
                duration = hm.groupValues[1].toInt() * 60 + hm.groupValues[2].toInt()
                pendingConnector = false
                index++
                continue
            }

            val dur = DURATION.matchEntire(token)
            if (dur != null && duration == null) {
                duration = readDuration(dur.groupValues[1], dur.groupValues[2])
                pendingConnector = false
                index++
                continue
            }

            if (token in CONNECTORS) {
                // Held rather than dropped: if nothing time-like follows, it belongs to the title
                // ("coffee with sam" keeps its "with", "lunch at nandos" keeps its "at").
                pendingConnector = true
                index++
                if (index >= tokens.size) titleWords += raw
                continue
            }

            val clock = CLOCK.matchEntire(token)
            if (clock != null && start == null && isDefinitelyATime(clock, pendingConnector)) {
                start = readClock(clock)
                pendingConnector = false
                index++
                continue
            }

            if (start == null && TIME_WORDS.containsKey(token)) {
                start = TIME_WORDS.getValue(token)
                if (token == "tonight" && date == null) date = todayDateString
                pendingConnector = false
                index++
                continue
            }

            val stated = readDate(token, todayDateString)
            if (stated != null && date == null) {
                date = stated
                pendingConnector = false
                index++
                continue
            }

            // Nothing time-like: the connector we were holding was part of the title after all.
            if (pendingConnector) {
                titleWords += tokens[index - 1]
                pendingConnector = false
            }
            titleWords += raw
            index++
        }

        if (start != null && end != null && duration == null) {
            duration = ((end!! - start!!) + 24 * 60) % (24 * 60)
            if (duration == 0) duration = null
        }

        // A time that has already passed today, with no day named, means tomorrow. Nobody types
        // "gym 7am" at nine in the morning meaning a block that is already over.
        var resolvedDate = date ?: todayDateString
        if (date == null && start != null && nowMinutes >= 0 && start!! < nowMinutes) {
            resolvedDate = addDays(todayDateString, 1) ?: resolvedDate
        }

        val title = titleWords.joinToString(" ").trim().trim(',', '-', ':')

        return Parsed(
            title = title,
            dateString = resolvedDate,
            startMinutes = start,
            durationMinutes = duration,
            category = ActivityMatcher.inferCategory(title),
            dateWasStated = date != null
        )
    }

    /**
     * Whether a clock-shaped token really is a clock.
     *
     * "7pm" and "14:30" are unambiguous. A bare "7" is only a time when something said so — "at
     * 7" — because otherwise every "chapter 7" and "week 3" becomes a block at seven in the
     * morning, and a wrong time is harder to notice than a missing one.
     */
    private fun isDefinitelyATime(match: MatchResult, afterConnector: Boolean): Boolean {
        val hasMeridiem = match.groupValues[3].isNotEmpty()
        val hasColon = match.groupValues[2].isNotEmpty()
        if (!hasMeridiem && !hasColon && !afterConnector) return false
        // "at 25" is not a time. readClock takes the hour modulo 24, so without this it would
        // quietly become one o'clock in the morning.
        return (match.groupValues[1].toIntOrNull() ?: 99) <= 24
    }

    private fun readClock(match: MatchResult): Int {
        var hour = match.groupValues[1].toInt()
        val minute = match.groupValues[2].ifEmpty { "0" }.toInt()
        val meridiem = match.groupValues[3]
        when {
            meridiem.startsWith("p") && hour < 12 -> hour += 12
            meridiem.startsWith("a") && hour == 12 -> hour = 0
        }
        return (hour % 24) * 60 + minute.coerceIn(0, 59)
    }

    private fun readRange(match: MatchResult): Pair<Int, Int> {
        val endMeridiem = match.groupValues[6]
        // "9-11am" states the meridiem once, at the end, and means it for both.
        val startMeridiem = match.groupValues[3].ifEmpty { endMeridiem }
        val start = clockOf(match.groupValues[1], match.groupValues[2], startMeridiem)
        var end = clockOf(match.groupValues[4], match.groupValues[5], endMeridiem)
        // "11-1" is late morning to early afternoon, not fourteen hours backwards: an end at or
        // before its start, with no meridiem to say otherwise, is the same clock twelve hours on.
        if (end <= start && endMeridiem.isEmpty()) end += 12 * 60
        return start to (end % (24 * 60))
    }

    private fun clockOf(hourText: String, minuteText: String, meridiem: String): Int {
        var hour = hourText.toInt()
        val minute = minuteText.ifEmpty { "0" }.toInt()
        when {
            meridiem.startsWith("p") && hour < 12 -> hour += 12
            meridiem.startsWith("a") && hour == 12 -> hour = 0
        }
        return (hour % 24) * 60 + minute.coerceIn(0, 59)
    }

    private fun readDuration(amount: String, unit: String): Int {
        val value = amount.toDoubleOrNull() ?: return 0
        return if (unit.startsWith("h")) (value * 60).toInt() else value.toInt()
    }

    /** A day word, a weekday, or an ISO date. Null when the token is not about a day at all. */
    private fun readDate(token: String, todayDateString: String): String? = when {
        token == "today" -> todayDateString
        token == "tomorrow" || token == "tmr" || token == "tmrw" -> addDays(todayDateString, 1)
        ISO_DATE.matches(token) -> token
        WEEKDAYS.containsKey(token) -> nextWeekday(todayDateString, WEEKDAYS.getValue(token))
        else -> null
    }

    /**
     * The next date falling on [weekday], counting today.
     *
     * "gym monday" typed on a Monday means today, not a week away — the alternative is silently
     * scheduling something seven days out.
     */
    private fun nextWeekday(todayDateString: String, weekday: Int): String? {
        val cursor = calendarAt(todayDateString) ?: return null
        repeat(8) {
            if (cursor.get(Calendar.DAY_OF_WEEK) == weekday) return DAY_FORMAT.format(cursor.time)
            cursor.add(Calendar.DAY_OF_YEAR, 1)
        }
        return null
    }

    private fun addDays(dateString: String, days: Int): String? {
        val cursor = calendarAt(dateString) ?: return null
        cursor.add(Calendar.DAY_OF_YEAR, days)
        return DAY_FORMAT.format(cursor.time)
    }

    private fun calendarAt(dateString: String): Calendar? {
        val parsed = runCatching { DAY_FORMAT.parse(dateString) }.getOrNull() ?: return null
        return Calendar.getInstance().apply { time = parsed }
    }
}
