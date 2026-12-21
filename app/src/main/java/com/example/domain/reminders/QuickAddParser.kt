package com.example.domain.reminders

import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.temporal.TemporalAdjusters

/**
 * Reads the date, time, duration and repeat out of a one-line reminder, the way Samsung Reminder
 * does: "Call mom tomorrow 5pm" becomes "Call mom", due tomorrow at 17:00.
 *
 * Only phrases it is sure about are consumed. Anything ambiguous stays in the title, so the user
 * never loses words they typed. A time on its own means its next occurrence; a date on its own
 * means an all-day reminder. A bare number is never a time without "at", "by", "@" or range words.
 *
 * A time without am/pm follows a part-of-day word if there is one. Otherwise, for today, it is the
 * next 7am-or-later or afternoon reading still to come; on another day 1-6 is afternoon and 7-11
 * morning.
 */
object QuickAddParser {

    data class Result(
        /** The text with every accepted phrase removed. Never blank if the input wasn't. */
        val title: String,
        val dueAt: LocalDateTime?,
        val isAllDay: Boolean,
        val repeatRule: String,
        /** WEEKLY: ISO weekday numbers "1,3"; EVERY_N_DAYS: N. */
        val repeatDetail: String,
        /** Character ranges of the input that were interpreted, for highlighting. */
        val matched: List<IntRange>,
        /** From "for 30 min", "2h" or a time range; null when not typed. */
        val durationMinutes: Int? = null,
        /** An hour was actually stated (not just "morning" or "tonight"). */
        val hasClockTime: Boolean = false,
        /** A day was stated, or follows from a repeat. */
        val hasDate: Boolean = false,
        /** MORNING, MID_DAY, AFTERNOON, EVENING or ANY, from words like "tonight". */
        val partOfDay: String = "ANY"
    ) {
        val hasInterpretation: Boolean get() = dueAt != null || repeatRule != Repeat.NONE
    }

    /** A clock reading before am/pm is settled. [offset] carries "quarter to" and "half past". */
    private data class Clock(val hour: Int, val minute: Int, val meridiem: Char?, val literal: Boolean = false, val offset: Int = 0)

    private class Builder(val now: LocalDateTime) {
        val today: LocalDate = now.toLocalDate()
        var date: LocalDate? = null
        var clock: Clock? = null
        /** Set by ranges, which fix am/pm themselves. */
        var time: LocalTime? = null
        var relative: LocalDateTime? = null
        var duration: Int? = null
        var part: String = "ANY"
        var partTime: LocalTime? = null
        var repeat: String = Repeat.NONE
        var repeatDetail: String = ""

        val hasTime get() = clock != null || time != null || relative != null

        fun part(name: String) {
            val (pref, at) = when (name) {
                "morning" -> "MORNING" to LocalTime.of(9, 0)
                "lunchtime" -> "MID_DAY" to LocalTime.NOON
                "afternoon" -> "AFTERNOON" to LocalTime.of(14, 0)
                "evening" -> "EVENING" to LocalTime.of(18, 0)
                else -> "EVENING" to LocalTime.of(20, 0)
            }
            part = pref
            partTime = at
        }

        fun repeat(rule: String, detail: String = ""): Boolean {
            if (repeat != Repeat.NONE) return false
            repeat = rule
            repeatDetail = detail
            return true
        }
    }

    private class Rule(pattern: String, val apply: (MatchResult, Builder, Text) -> Boolean) {
        val regex = Regex(pattern)
    }

    /** The lowercased input and which of its characters are already interpreted. */
    private class Text(val input: String, val taken: BooleanArray)

    private fun rule(pattern: String, apply: (MatchResult, Builder) -> Boolean) =
        Rule(pattern) { m, b, _ -> apply(m, b) }

    private val WEEKDAYS: Map<String, DayOfWeek> = buildMap {
        fun day(d: DayOfWeek, names: String) = names.split(' ').forEach { put(it, d) }
        day(DayOfWeek.MONDAY, "monday mondy")
        day(DayOfWeek.TUESDAY, "tuesday tuseday teusday tue tues")
        day(DayOfWeek.WEDNESDAY, "wednesday wensday wendsday wednsday weds")
        day(DayOfWeek.THURSDAY, "thursday thurday thrusday thursdy thu thur thurs")
        day(DayOfWeek.FRIDAY, "friday firday fridy fri")
        day(DayOfWeek.SATURDAY, "saturday saterday satuday")
        day(DayOfWeek.SUNDAY, "sunday")
    }

    /** Also ordinary words, so they only count where they read as a day. */
    private val SHORT_DAYS = mapOf(
        "mon" to DayOfWeek.MONDAY, "wed" to DayOfWeek.WEDNESDAY,
        "sat" to DayOfWeek.SATURDAY, "sun" to DayOfWeek.SUNDAY
    )

    private val MONTHS = mapOf(
        "january" to 1, "jan" to 1, "february" to 2, "feb" to 2, "march" to 3, "mar" to 3,
        "april" to 4, "apr" to 4, "may" to 5, "june" to 6, "jun" to 6, "july" to 7, "jul" to 7,
        "august" to 8, "aug" to 8, "september" to 9, "sep" to 9, "sept" to 9, "october" to 10,
        "oct" to 10, "november" to 11, "nov" to 11, "december" to 12, "dec" to 12
    )

    private val NOT_BEFORE_BARE_RANGE =
        setOf("chapter", "chapters", "ch", "page", "pages", "pp", "score", "aged", "ages", "my", "a", "the")

    private val NUMBER_WORDS = listOf(
        "one", "two", "three", "four", "five", "six", "seven", "eight", "nine", "ten", "eleven", "twelve"
    )

    private val WEEKDAY_ALT = WEEKDAYS.keys.sortedByDescending { it.length }.joinToString("|")
    private val ANY_DAY_ALT = (WEEKDAYS.keys + SHORT_DAYS.keys).sortedByDescending { it.length }.joinToString("|")
    private val MONTH_ALT = MONTHS.keys.sortedByDescending { it.length }.joinToString("|")
    private val HOUR_WORD = "\\d{1,2}|" + NUMBER_WORDS.joinToString("|")
    private const val B = "(?<![\\p{L}\\d])"   // word start
    private const val E = "(?![\\p{L}\\d])"    // word end
    private const val LEAD = "(?:(?:at|on|by|due|this|until)\\s+)?"
    private const val NEXT = "(?:next|nxt)"
    private const val TOMORROW = "(?:tomorrow|tomorow|tommorow|tommorrow|tomorrrow|tomorro|tomoro|2morrow|2moro|tmrw|tmrow|tmr|tmw)"
    private const val MERIDIEM = "(a\\.?m\\.?|p\\.?m\\.?)"
    private const val COUNT = "(?:\\d{1,3}(?:\\.\\d)?|an?|one|two|three|four|five|six|seven|eight|nine|ten|a\\s+couple\\s+(?:of\\s+)?|a\\s+few|half\\s+an?)"
    private const val UNIT = "(?:minutes?|mins?|hours?|hrs?|h|m|days?|weeks?|wks?|months?|fortnight)"
    private const val NOT_A_TIME =
        "(?!\\s*(?:%|percent|people|persons|options|things|items|pages|km|kms|miles|kg|dollars|pounds|years|mins?${E}|minutes|hours|hrs|days|of${E}))"

    private val DAY_NEXT = Regex("^\\s+(?:on\\s+)?(?:today|tonight|$TOMORROW|$ANY_DAY_ALT)$E")

    private fun dayOf(name: String): DayOfWeek = WEEKDAYS[name] ?: SHORT_DAYS.getValue(name)

    private fun count(text: String): Double? {
        val t = text.trim().replace(Regex("\\s+"), " ")
        return when {
            t == "a" || t == "an" -> 1.0
            t.startsWith("a couple") -> 2.0
            t == "a few" -> 3.0
            t.startsWith("half") -> 0.5
            else -> t.toDoubleOrNull() ?: (NUMBER_WORDS.indexOf(t) + 1).takeIf { it > 0 }?.toDouble()
        }
    }

    /** "2" + "hours" (+ 30 extra) in minutes, or null for units that are not clock units. */
    private fun minutesOf(amount: Double, unit: String): Int? = when {
        unit.startsWith("h") -> (amount * 60).toInt()
        unit == "m" || unit.startsWith("min") -> amount.toInt()
        else -> null
    }

    private val RULES: List<Rule> = listOf(
        // Repeats first, so "every monday" is not also read as "monday".
        rule("${B}every\\s+other\\s+(day|week|$ANY_DAY_ALT)$E") { m, b ->
            val what = m.groupValues[1]
            when (what) {
                "day" -> b.repeat(Repeat.EVERY_N_DAYS, "2")
                "week" -> b.repeat(Repeat.EVERY_N_DAYS, "14")
                else -> b.repeat(Repeat.EVERY_N_DAYS, "14").also {
                    if (it) b.date = b.today.with(TemporalAdjusters.nextOrSame(dayOf(what)))
                }
            }
        },
        rule("${B}(?:(?:every|each)(?:\\s+single)?\\s*day|daily)$E") { _, b -> b.repeat(Repeat.DAILY) },
        rule("${B}(?:every|each)\\s+(morning|afternoon|evening|night)$E") { m, b ->
            b.repeat(Repeat.DAILY).also { if (it) b.part(m.groupValues[1]) }
        },
        rule("${B}(?:(?:every|each)\\s+(?:weekday|week\\s+day|work\\s*day)|(?:on\\s+)?weekdays)$E") { _, b ->
            b.repeat(Repeat.WEEKLY, "1,2,3,4,5")
        },
        rule("${B}(?:(?:every|each)\\s+weekend|(?:on\\s+)?weekends)$E") { _, b -> b.repeat(Repeat.WEEKLY, "6,7") },
        rule("${B}(?:(?:every|each)\\s+|on\\s+(?=(?:$WEEKDAY_ALT)s$E))(?:$ANY_DAY_ALT)s?(?:(?:\\s*(?:,|and|&|\\+)\\s*)+(?:$ANY_DAY_ALT)s?$E)*$E") { m, b ->
            val days = Regex("$B($ANY_DAY_ALT)s?$E").findAll(m.value)
                .map { dayOf(it.groupValues[1]).value }.distinct().sorted().toList()
            days.isNotEmpty() && b.repeat(Repeat.WEEKLY, days.joinToString(","))
        },
        rule("${B}(?:fortnightly|bi-?weekly|every\\s+fortnight)$E") { _, b -> b.repeat(Repeat.EVERY_N_DAYS, "14") },
        rule("${B}every\\s+(\\d{1,3}|${NUMBER_WORDS.joinToString("|")})\\s+(days?|weeks?|wks?)$E") { m, b ->
            val n = count(m.groupValues[1])?.toInt() ?: 0
            val days = if (m.groupValues[2].startsWith("d")) n else n * 7
            days > 0 && b.repeat(Repeat.EVERY_N_DAYS, days.toString())
        },
        rule("${B}(?:(?:every|each)\\s+week|weekly)$E") { _, b -> b.repeat(Repeat.WEEKLY) },
        rule("${B}(?:(?:every|each)\\s+month|monthly)$E") { _, b -> b.repeat(Repeat.MONTHLY) },
        rule("${B}(?:(?:every|each)\\s+year|yearly|annually)$E") { _, b -> b.repeat(Repeat.YEARLY) },

        // Relative offsets: "in 20 min", "in an hour and a half", "in 1h30", "in 3 days".
        rule("${B}in\\s+($COUNT)(\\s+and\\s+a\\s+half)?\\s*($UNIT)(\\s+and\\s+a\\s+half|\\s*(?:and\\s+)?\\d{1,2}\\s*(?:m|mins?|minutes?)?)?(?:'?\\s+time)?$E") { m, b ->
            relative(b, m.groupValues[1], m.groupValues[2], m.groupValues[3], m.groupValues[4])
        },
        rule("${B}($COUNT)(\\s+and\\s+a\\s+half)?\\s*($UNIT)\\s+from\\s+now$E") { m, b ->
            relative(b, m.groupValues[1], m.groupValues[2], m.groupValues[3], "")
        },

        // Ranges, before single times so "5-6pm" is not read as "6pm".
        Rule("(?<![\\p{L}\\d:./-])(?:(from|between|at|@)\\s*)?(\\d{1,2})(?:[:.](\\d\\d))?\\s*$MERIDIEM?\\s*(-|–|—|to${E}|till?${E}|until${E}|and${E})\\s*(\\d{1,2})(?:[:.](\\d\\d))?\\s*$MERIDIEM?(?![\\p{L}\\d:/]|[.-]\\d)$NOT_A_TIME") { m, b, text ->
            range(m, b, text.input.substring(0, m.range.first), text.input.substring(m.range.last + 1))
        },

        // Durations: "for 30 min", "for an hour and a half".
        rule("${B}for\\s+(?:about\\s+|around\\s+)?($COUNT)(\\s+and\\s+a\\s+half)?[\\s-]*($UNIT)(\\s+and\\s+a\\s+half|\\s*(?:and\\s+)?\\d{1,2}\\s*(?:m|mins?|minutes?)?)?$E") { m, b ->
            duration(b, m.groupValues[1], m.groupValues[2], m.groupValues[3], m.groupValues[4])
        },

        rule("${B}${LEAD}(?:the\\s+)?day\\s+after\\s+$TOMORROW$E") { _, b -> b.date = b.today.plusDays(2); true },
        rule("${B}${LEAD}$TOMORROW(?:'s)?$E") { _, b -> b.date = b.today.plusDays(1); true },
        rule("${B}${LEAD}(?:today|2day|tdy)(?:'s)?$E") { _, b -> b.date = b.today; true },
        rule("${B}(?:tonight|tonite|2night|2nite)$E") { _, b -> b.date = b.today; b.part("night"); true },
        rule("${B}${LEAD}(?:(?:the\\s+)?end\\s+of\\s+(?:the\\s+)?(?:work\\s*)?day|eod|cob)$E") { _, b ->
            b.date = b.today; b.clock = Clock(17, 0, null, literal = true); true
        },
        rule("${B}${LEAD}(?:(?:the\\s+)?end\\s+of\\s+(?:the\\s+)?week|eow)$E") { _, b ->
            b.date = b.today.with(TemporalAdjusters.nextOrSame(DayOfWeek.FRIDAY)); true
        },
        rule("${B}${LEAD}(?:(?:the\\s+)?end\\s+of\\s+(?:the\\s+)?month|eom)$E") { _, b ->
            b.date = b.today.with(TemporalAdjusters.lastDayOfMonth()); true
        },
        rule("${B}(?:(?:on|at|over|by)\\s+)?(?:(this|$NEXT|the)\\s+)weekend$E") { m, b ->
            val sat = if (b.today.dayOfWeek == DayOfWeek.SUNDAY) b.today
            else b.today.with(TemporalAdjusters.nextOrSame(DayOfWeek.SATURDAY))
            val next = m.groupValues[1].startsWith("n")
            b.date = if (next) b.today.with(TemporalAdjusters.nextOrSame(DayOfWeek.SATURDAY)).plusWeeks(1) else sat
            true
        },
        rule("${B}$NEXT\\s+week$E") { _, b -> b.date = b.today.with(TemporalAdjusters.next(DayOfWeek.MONDAY)); true },
        rule("${B}$NEXT\\s+month$E") { _, b -> b.date = b.today.plusMonths(1); true },
        rule("${B}${LEAD}($NEXT\\s+)?($WEEKDAY_ALT)(?:'s)?$E") { m, b ->
            b.date = weekday(b.today, dayOf(m.groupValues[2]), m.groupValues[1].isNotEmpty()); true
        },
        // "jan 5", "january 5th", "5 jan", "5th of january"
        rule("${B}${LEAD}($MONTH_ALT)\\.?\\s+(\\d{1,2})(?:st|nd|rd|th)?(?![\\p{L}\\d:])(?!\\.\\d)") { m, b ->
            b.setDate(futureDate(b.today, MONTHS.getValue(m.groupValues[1]), m.groupValues[2].toInt()))
        },
        rule("${B}${LEAD}(?:the\\s+)?(\\d{1,2})(?:st|nd|rd|th)?\\s+(?:of\\s+)?($MONTH_ALT)$E") { m, b ->
            b.setDate(futureDate(b.today, MONTHS.getValue(m.groupValues[2]), m.groupValues[1].toInt()))
        },
        // "on the 5th"
        rule("${B}(?:on|by|due)\\s+the\\s+(\\d{1,2})(?:st|nd|rd|th)$E") { m, b ->
            b.setDate(futureDate(b.today, b.today.monthValue, m.groupValues[1].toInt(), rollByMonth = true))
        },
        rule("${B}${LEAD}(20\\d\\d)-(\\d{1,2})-(\\d{1,2})$E") { m, b ->
            b.setDate(runCatching {
                LocalDate.of(m.groupValues[1].toInt(), m.groupValues[2].toInt(), m.groupValues[3].toInt())
            }.getOrNull())
        },
        // "12/25" (month/day), or "25/12" when the first number cannot be a month.
        rule("${B}${LEAD}(?<!/)(\\d{1,2})/(\\d{1,2})(?![\\p{L}\\d/])") { m, b ->
            var month = m.groupValues[1].toInt()
            var day = m.groupValues[2].toInt()
            if (month > 12 && day <= 12) month = day.also { day = month }
            b.setDate(futureDate(b.today, month, day))
        },

        // Times.
        rule("${B}(?:(?:at|by|@)\\s*)?(half\\s+past|(?:a\\s+)?quarter\\s+(?:past|to))\\s+($HOUR_WORD)(?:\\s*$MERIDIEM)?$E") { m, b ->
            val h = count(m.groupValues[2])?.toInt() ?: 0
            val words = m.groupValues[1]
            val offset = when {
                words.startsWith("half") -> 30
                words.endsWith("past") -> 15
                else -> -15
            }
            (h in 1..12).also { if (it) b.clock = Clock(h, 0, m.groupValues[3].firstOrNull(), offset = offset) }
        },
        rule("${B}(?:(?:at|by|@)\\s*)?($HOUR_WORD)\\s*o'?\\s*clock$E") { m, b ->
            val h = count(m.groupValues[1])?.toInt() ?: 0
            (h in 1..12).also { if (it) b.clock = Clock(h, 0, null) }
        },
        rule("${B}(?:(?:at|by|@|around)\\s*)?(\\d{1,2})(?:[:.]([0-5]\\d))?\\s*$MERIDIEM(?![\\p{L}])") { m, b ->
            val h = m.groupValues[1].toInt()
            val min = m.groupValues[2].ifEmpty { "0" }.toInt()
            (h in 1..12).also { if (it) b.clock = Clock(h, min, m.groupValues[3].first()) }
        },
        rule("${B}(?:(at|by|@|around)\\s*)?([01]?\\d|2[0-3])(?::|(?<=(?:at|by|@)\\s{0,3}\\d{1,2})\\.)([0-5]\\d)(?![\\p{L}\\d:]|\\.\\d)") { m, b ->
            val text = m.groupValues[2]
            val h = text.toInt()
            // "5:30" means the afternoon; "05:30" and "9:00" are read as written.
            val literal = h == 0 || h > 6 || text.startsWith("0")
            b.clock = Clock(h, m.groupValues[3].toInt(), null, literal = literal)
            true
        },
        rule("${B}(?:(?:at|by|@|around)\\s*)(\\d{1,2})(?![\\p{L}\\d:/]|\\.\\d)$NOT_A_TIME") { m, b ->
            val h = m.groupValues[1].toInt()
            when {
                b.clock != null || b.time != null -> false
                h in 1..12 -> { b.clock = Clock(h, 0, null); true }
                h in 13..23 -> { b.clock = Clock(h, 0, null, literal = true); true }
                else -> false
            }
        },
        rule("${B}(?:(?:at|by)\\s+)?(?:12\\s*)?(?:noon|midday)$E") { _, b -> b.clock = Clock(12, 0, null, literal = true); true },
        rule("${B}(?:(?:at|by)\\s+)?(?:12\\s*)?midnight$E") { _, b -> b.clock = Clock(23, 59, null, literal = true); true },
        Rule("${B}(?:(in\\s+the|this|at|during\\s+the)\\s+)?(morning|afternoon|evening|night|lunch\\s*time)$E") { m, b, text ->
            val input = text.input
            val taken = text.taken
            val lead = m.groups[1]?.value.orEmpty()
            val word = m.groupValues[2].let { if (it.startsWith("lunch")) "lunchtime" else it }
            val before = input.substring(0, m.range.first).trimEnd()
            val after = input.substring(m.range.last + 1).trim()
            // "Morning run" or "date night" are names; a part of day next to a date or time is not.
            val accepted = when {
                word == "night" -> lead.isNotEmpty() || (before.isNotEmpty() && taken[before.length - 1])
                lead.isNotEmpty() || word == "lunchtime" -> true
                before.isNotEmpty() && taken[before.length - 1] -> true
                after.isEmpty() -> !before.endsWith("good")
                else -> taken[input.indexOf(after, m.range.last + 1)]
            }
            if (accepted) {
                b.part(word)
                if (lead == "this" && b.date == null) b.date = b.today
            }
            accepted
        },

        // Bare durations: "2h", "45 mins", "1h30", "1.5 hours", "an hour and a half".
        rule("(?<![\\p{L}\\d.:])(\\d{1,2})\\s*h\\s*([0-5]\\d)(?:\\s*m(?:ins?)?)?$E") { m, b ->
            setDuration(b, m.groupValues[1].toInt() * 60 + m.groupValues[2].toInt())
        },
        rule("(?<![\\p{L}\\d.:])(\\d{1,3}(?:\\.\\d)?|an|half\\s+an?)(\\s+and\\s+a\\s+half)?(?:\\s*|-)(minutes?|mins?|hours?|hrs?|h)(\\s+and\\s+a\\s+half|\\s*(?:and\\s+)?\\d{1,2}\\s*(?:m|mins?|minutes?))?$E(?!\\s+(?:before|after|ago|early|late|earlier|later))") { m, b ->
            val words = m.groupValues[1]
            // "an hour" alone is too common in ordinary text; it needs "and a half" or "half".
            if (words == "an" && m.groupValues[2].isEmpty() && m.groupValues[4].isEmpty()) false
            else duration(b, words, m.groupValues[2], m.groupValues[3], m.groupValues[4])
        },

        Rule("${B}(?:(on|$NEXT|this|by)\\s+)?(mon|wed|sat|sun)$E") { m, b, text ->
            val input = text.input
            val taken = text.taken
            val lead = m.groups[1]?.value.orEmpty()
            val before = input.substring(0, m.range.first).trimEnd()
            val after = input.substring(m.range.last + 1).trim()
            val previousWord = before.takeLastWhile { it.isLetter() }
            val accepted = previousWord !in setOf("with", "the", "a", "an", "my", "our") && b.date == null && (
                lead.isNotEmpty() ||
                    (before.isNotEmpty() && taken[before.length - 1]) ||
                    (after.isNotEmpty() && taken[input.indexOf(after, m.range.last + 1)]) ||
                    (after.isEmpty() && before.isNotEmpty())
                )
            if (accepted) b.date = weekday(b.today, dayOf(m.groupValues[2]), lead.startsWith("n"))
            accepted
        }
    )

    private fun Builder.setDate(value: LocalDate?): Boolean {
        if (value != null) date = value
        return value != null
    }

    /** "next friday" means the Friday of next week, not the one in three days. */
    private fun weekday(today: LocalDate, day: DayOfWeek, next: Boolean): LocalDate {
        val upcoming = today.with(TemporalAdjusters.next(day))
        val sameWeek = upcoming.with(DayOfWeek.MONDAY) == today.with(DayOfWeek.MONDAY)
        return if (next && sameWeek) upcoming.plusWeeks(1) else upcoming
    }

    private fun relative(b: Builder, amount: String, half: String, unit: String, tail: String): Boolean {
        var n = count(amount) ?: return false
        if (half.isNotEmpty() || (tail.contains("half"))) n += 0.5
        val extra = if (tail.contains("half")) 0 else tail.filter(Char::isDigit).toIntOrNull() ?: 0
        val minutes = minutesOf(n, unit)
        when {
            minutes != null -> b.relative = b.now.plusMinutes((minutes + extra).toLong())
            unit.startsWith("d") -> b.date = b.today.plusDays(n.toLong())
            unit.startsWith("w") -> b.date = b.today.plusWeeks(n.toLong())
            unit == "fortnight" -> b.date = b.today.plusWeeks((n * 2).toLong())
            else -> b.date = b.today.plusMonths(n.toLong())
        }
        return true
    }

    private fun duration(b: Builder, amount: String, half: String, unit: String, tail: String): Boolean {
        var n = count(amount) ?: return false
        if (half.isNotEmpty() || tail.contains("half")) n += 0.5
        val extra = if (tail.contains("half")) 0 else tail.filter(Char::isDigit).toIntOrNull() ?: 0
        return setDuration(b, (minutesOf(n, unit) ?: return false) + extra)
    }

    private fun setDuration(b: Builder, minutes: Int): Boolean {
        if (minutes !in 1..1440 || b.duration != null) return false
        b.duration = minutes
        return true
    }

    private fun range(m: MatchResult, b: Builder, before: String, after: String): Boolean {
        val (lead, h1Text, m1Text, mer1, joiner) = m.destructured
        val h2Text = m.groupValues[6]
        val m2Text = m.groupValues[7]
        val mer2 = m.groupValues[8]
        if (joiner == "and" && lead != "between") return false
        val cued = lead.isNotEmpty() || mer1.isNotEmpty() || mer2.isNotEmpty() || m1Text.isNotEmpty() || m2Text.isNotEmpty()
        val h1 = h1Text.toInt()
        val h2 = h2Text.toInt()
        // A bare "11-1" runs across noon and counts; "chapter 5-6", a "10-2" score or "my 9-5" do not count.
        // So does one followed by a day: "gym 6-7 tomorrow".
        val bare = m.value == "$h1Text$joiner$h2Text" && (joiner == "-" || joiner == "–") &&
            before.trimEnd().takeLastWhile { it.isLetter() } !in NOT_BEFORE_BARE_RANGE
        val acrossNoon = h1 in 7..11 && h2 in 1..6
        val dayFollows = h1 in 1..12 && h2 in 1..12 && h1 < h2 && DAY_NEXT.containsMatchIn(after)
        if (!(cued || bare && (acrossNoon || dayFollows)) || b.time != null) return false
        val min1 = m1Text.ifEmpty { "0" }.toInt()
        val min2 = m2Text.ifEmpty { "0" }.toInt()
        if (h1 > 23 || h2 > 23 || min1 > 59 || min2 > 59) return false
        if ((mer1.isNotEmpty() && h1 !in 1..12) || (mer2.isNotEmpty() && h2 !in 1..12)) return false

        fun at(h: Int, min: Int, pm: Boolean) = (h % 12 + if (pm) 12 else 0) * 60 + min
        val start: Int = when {
            mer1.isNotEmpty() -> at(h1, min1, mer1.startsWith("p"))
            mer2.isNotEmpty() && h1 in 1..12 -> {
                // "5-6pm" shares the pm; "11-1pm" starts in the morning.
                val pm = mer2.startsWith("p")
                val end = at(h2, min2, pm)
                at(h1, min1, pm).takeIf { it < end } ?: at(h1, min1, !pm)
            }
            h1 > 12 || h1 == 0 || h1Text.startsWith("0") -> h1 * 60 + min1
            else -> at(h1, min1, h1 == 12 || h1 <= 6 || b.part == "EVENING")
        }
        var end: Int = when {
            mer2.isNotEmpty() -> at(h2, min2, mer2.startsWith("p"))
            h2 > 12 || h2 == 0 -> h2 * 60 + min2
            else -> listOf(at(h2, min2, false), at(h2, min2, true)).firstOrNull { it > start } ?: at(h2, min2, false)
        }
        if (end <= start) end += 24 * 60
        b.time = LocalTime.of(start / 60, start % 60)
        b.duration = end - start
        return true
    }

    private fun futureDate(today: LocalDate, month: Int, day: Int, rollByMonth: Boolean = false): LocalDate? {
        if (month !in 1..12 || day !in 1..31) return null
        val candidate = runCatching { LocalDate.of(today.year, month, day) }.getOrNull()
        if (candidate != null && !candidate.isBefore(today)) return candidate
        return if (rollByMonth) {
            runCatching { today.plusMonths(1).withDayOfMonth(day) }.getOrNull()
        } else {
            runCatching { LocalDate.of(today.year + 1, month, day) }.getOrNull()
        }
    }

    /** Settles am/pm for a stated time on [date] (null when no day was typed). */
    private fun resolve(clock: Clock, date: LocalDate?, b: Builder): LocalTime {
        val h = clock.hour
        val hour = when {
            clock.meridiem != null -> h % 12 + if (clock.meridiem == 'p') 12 else 0
            clock.literal || h !in 1..12 -> h
            b.part == "MORNING" -> h % 12
            b.part == "AFTERNOON" || b.part == "EVENING" -> h % 12 + 12
            h == 12 -> 12
            else -> {
                val usual = if (h <= 6) h + 12 else h
                if (date != null && date != b.today) usual
                else {
                    val now = b.now.toLocalTime()
                    val am = LocalTime.of(h, clock.minute)
                    val pm = LocalTime.of(h + 12, clock.minute)
                    when {
                        h >= 7 && am.isAfter(now) -> h
                        pm.isAfter(now) -> h + 12
                        else -> usual
                    }
                }
            }
        }
        return LocalTime.of(hour, clock.minute).plusMinutes(clock.offset.toLong())
    }

    fun parse(input: String, now: LocalDateTime = LocalDateTime.now()): Result {
        // Per character, so indices into the lowercased text are indices into the input.
        val lower = String(CharArray(input.length) { input[it].lowercaseChar() }).replace('’', '\'')
        val builder = Builder(now)
        val taken = BooleanArray(input.length)
        val matched = mutableListOf<IntRange>()

        val text = Text(lower, taken)
        for (rule in RULES) {
            for (m in rule.regex.findAll(lower)) {
                if (m.range.any { taken[it] }) continue
                if (!rule.apply(m, builder, text)) continue
                m.range.forEach { taken[it] = true }
                matched += m.range
            }
        }

        val title = buildString {
            input.forEachIndexed { i, c -> append(if (taken[i]) ' ' else c) }
        }.replace(Regex("\\s+"), " ").trim()
            .replace(Regex("(?i)(\\s+(at|on|by|due|this|until|for|from|@))+$"), "")
            .trim(' ', ',', '-', '–')
            .ifBlank { input.trim() }

        val today = builder.today
        val repeats = builder.repeat != Repeat.NONE
        val days = if (builder.repeat == Repeat.WEEKLY) {
            builder.repeatDetail.split(',').mapNotNull { it.toIntOrNull() }
        } else emptyList()
        var date = builder.date
        val hasDate = date != null || repeats
        if (date == null && days.isNotEmpty()) {
            date = days.map { today.with(TemporalAdjusters.nextOrSame(DayOfWeek.of(it))) }.minOrNull()
        }
        val time = builder.time
            ?: builder.clock?.let { resolve(it, date, builder) }
            ?: builder.partTime

        val dueAt: LocalDateTime?
        val allDay: Boolean
        when {
            builder.relative != null -> { dueAt = builder.relative; allDay = false }
            time != null -> {
                var at = (date ?: today).atTime(time)
                // With no day typed, a time that has passed means the next one.
                if (builder.date == null && !at.isAfter(now)) {
                    at = if (days.isEmpty()) at.plusDays(1)
                    else days.map { today.plusDays(1).with(TemporalAdjusters.nextOrSame(DayOfWeek.of(it))) }.min().atTime(time)
                }
                dueAt = at
                allDay = false
            }
            date != null -> { dueAt = date.atStartOfDay(); allDay = true }
            repeats -> { dueAt = today.atStartOfDay(); allDay = true }
            else -> { dueAt = null; allDay = false }
        }

        return Result(
            title = title,
            dueAt = dueAt,
            isAllDay = allDay,
            repeatRule = builder.repeat,
            repeatDetail = builder.repeatDetail,
            matched = matched.sortedBy { it.first },
            durationMinutes = builder.duration,
            hasClockTime = builder.hasTime,
            hasDate = hasDate,
            partOfDay = builder.part
        )
    }
}
