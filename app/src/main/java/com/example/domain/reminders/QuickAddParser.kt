package com.example.domain.reminders

import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.temporal.TemporalAdjusters

/**
 * Reads the date, time and repeat out of a one-line reminder, the way Samsung Reminder does:
 * "Call mom tomorrow 5pm" becomes "Call mom", due tomorrow at 17:00.
 *
 * Only phrases it is sure about are consumed. Anything ambiguous stays in the title, so the user
 * never loses words they typed. A time on its own means its next occurrence; a date on its own
 * means an all-day reminder.
 */
object QuickAddParser {

    /** Parsed reminder or event, with optional scheduling and location details. */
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
        val place: String? = null,
        val endAt: LocalDateTime? = null,
        val durationMinutes: Int? = null,
        val isEvent: Boolean = false,
        val category: String = CategoryClassifier.classify(title, place.orEmpty())
    ) {
        val hasInterpretation: Boolean get() = dueAt != null || repeatRule != Repeat.NONE || place != null || durationMinutes != null
    }

    private val intro = Regex("""^\s*(?:remind me(?: to)?\b|don['’]t forget to\b|(?:i )?need to\b|todo\s*:)\s*""")
    private const val CLOCK = """(1[0-2]|0?[1-9])(?::([0-5]\d))?"""
    private val interval = Regex(
        """\b(?:from\s+|at\s+)?$CLOCK(?:\s*([ap]m))?\s*(?:[-–]|to)\s*$CLOCK\s*([ap]m)\b"""
    )
    private val duration = Regex(
        """(?<!every\s{1,9})\b(?:for\s+)?(?:(half\s+an\s+hour|an\s+hour\s+and\s+a\s+half)|""" +
            """(\d{1,3})h([0-5]\d)|(an?(?=\s)|\d{1,3}(?:\.\d+)?)\s*(hours?|hrs?|h|minutes?|mins?))\b"""
    )
    private val eventWords = Regex(
        """(?i)\b(?:meet|meeting|appointment|appt|class|lesson|lecture|lunch|brunch|breakfast|dinner|coffee|drinks|party|wedding|game|match|concert|movie|show|flight|interview|practice|rehearsal|session|workout|gym|dentist|doctor|haircut|massage|standup|sync)s?\b"""
    )

    /** Lines framed as a to-do ("call mum 5pm", "take meds 9pm") stay reminders even with a time. */
    private val taskVerb = Regex("""(?i)^(?:call|ring|phone|text|email|e-mail|message|pay|buy|order|send|submit|take|book|renew|cancel|reply|check|finish|remember)\b""")
    private val eventCategories = setOf("Exercise", "Health", "Relationship")

    private class Builder(val now: LocalDateTime) {
        var date: LocalDate? = null
        var time: LocalTime? = null
        var relative: LocalDateTime? = null
        var repeat: String = Repeat.NONE
        var repeatDetail: String = ""
    }

    private val WEEKDAYS = mapOf(
        "monday" to DayOfWeek.MONDAY,
        "tuesday" to DayOfWeek.TUESDAY, "tue" to DayOfWeek.TUESDAY, "tues" to DayOfWeek.TUESDAY,
        "wednesday" to DayOfWeek.WEDNESDAY, "wed" to DayOfWeek.WEDNESDAY,
        "thursday" to DayOfWeek.THURSDAY, "thu" to DayOfWeek.THURSDAY, "thur" to DayOfWeek.THURSDAY, "thurs" to DayOfWeek.THURSDAY,
        "friday" to DayOfWeek.FRIDAY, "fri" to DayOfWeek.FRIDAY,
        "saturday" to DayOfWeek.SATURDAY,
        "sunday" to DayOfWeek.SUNDAY
    )

    private val MONTHS = mapOf(
        "january" to 1, "jan" to 1, "february" to 2, "feb" to 2, "march" to 3, "mar" to 3,
        "april" to 4, "apr" to 4, "may" to 5, "june" to 6, "jun" to 6, "july" to 7, "jul" to 7,
        "august" to 8, "aug" to 8, "september" to 9, "sep" to 9, "sept" to 9, "october" to 10,
        "oct" to 10, "november" to 11, "nov" to 11, "december" to 12, "dec" to 12
    )

    private val WEEKDAY_ALT = WEEKDAYS.keys.sortedByDescending { it.length }.joinToString("|")
    /** "other" (and its usual typos), "2nd", "3", "three"... as a repeat interval. */
    private const val COUNT = "otehr|ohter|othet|[o09]t?h?[eo]?[rt]r?|\\d{1,3}(?:st|nd|rd|th)?|second|third|fourth|two|three|four|five|six|seven|eight|nine|ten|eleven|twelve"
    private val COUNT_WORDS = mapOf("second" to 2, "third" to 3, "fourth" to 4, "two" to 2, "three" to 3, "four" to 4, "five" to 5,
        "six" to 6, "seven" to 7, "eight" to 8, "nine" to 9, "ten" to 10, "eleven" to 11, "twelve" to 12)
    private const val WEEKS = "(?:weeks?|w(?:ee)?ks?)"
    private fun countOf(word: String): Int =
        COUNT_WORDS[word.lowercase()] ?: word.takeIf { Regex("\\d+(?:st|nd|rd|th)?").matches(it) }
            ?.takeWhile { it.isDigit() }?.toIntOrNull()?.coerceAtLeast(1) ?: 2 // "other", "9ther"…

    private val SHORT_DAYS = mapOf("mon" to DayOfWeek.MONDAY, "sat" to DayOfWeek.SATURDAY, "sun" to DayOfWeek.SUNDAY)
    private val ANY_DAY = (WEEKDAYS.keys + SHORT_DAYS.keys).sortedByDescending { it.length }.joinToString("|")
    private fun dayOf(word: String) = WEEKDAYS[word] ?: SHORT_DAYS.getValue(word)
    private val MONTH_ALT = MONTHS.keys.sortedByDescending { it.length }.joinToString("|")
    private val venueWord = """(?!(?i:$MONTH_ALT|$WEEKDAY_ALT|today|tomorrow|tonight|noon|midnight)\b)\p{Lu}[\p{L}\d'’.-]*"""
    private val venue = Regex(
        """(?i:\b(?:at|in)\s+|@\s*)(?i:the\s+)?""" +
            """($venueWord(?:\s+$venueWord)*|""" +
            """(?i:gym|office|school|airport|park|library|home|work|church|mall|store|hospital|clinic|cafe|café|restaurant|""" +
            """mechanic|salon|barber|studio|pool|beach|station|stadium|cinema|theater|theatre|bank|campus|court|field))\b"""
    )
    /** "at starbucks" before a time or at the end: a place typed in lower case. */
    private const val STOP = "(?:with|w/|for|and|to|about|then|re|on|by|at|in)"
    private const val LOOSE_WORD = "(?!$STOP\\b)[\\p{L}][\\p{L}\\d'’&-]*"
    private const val PLACE_END = """(?=\s*(?:#|$|[,!?;:]|\.(?:\s|$)|$STOP\b))"""
    private val looseVenue = Regex("""(?i)(?:\bat\s+|@\s*)(?:the\s+)?($LOOSE_WORD(?:\s+$LOOSE_WORD){0,2})\.?$PLACE_END""")
    /** "Blue bottle", "Cafe de Paris": lower-case words that finish a capitalised place name. */
    private val venueTail = Regex("""^((?:\s+$LOOSE_WORD){1,2})\.?$PLACE_END""", RegexOption.IGNORE_CASE)
    private val PARTICLES = setOf("de", "du", "la", "le", "of", "the", "van", "von", "da", "del", "y")
    private fun titleCase(name: String) = name.split(" ").mapIndexed { i, w ->
        if (i > 0 && w.lowercase() in PARTICLES) w.lowercase() else w.replaceFirstChar { it.titlecase() }
    }.joinToString(" ")
    /** "look at notes", "good at chess": "at" that isn't about a place. */
    private val notPlaceVerb = Regex("""(?i)\b(?:look(?:s|ing|ed)?|stare|staring|glance|laugh(?:ing)?|smil(?:e|ing)|point(?:ing)?|aim(?:ing)?|yell|shout|good|bad|great|better|best|worse)\s+(?:[\p{L}]+ly\s+)?(?:(?:at|@)\s*)?$""")
    private val notPlace = setOf("least", "most", "once", "all", "first", "last", "night", "noon", "midnight", "it", "this", "that",
        "me", "him", "her", "them", "you", "us", "random", "times", "some", "any", "anytime", "full", "beginning", "end", "start",
        "speed", "risk", "large", "length", "best", "worst", "work's", "your", "my", "our", "his", "their")
    private val VENUE_NOUNS = Regex("""(?i)^(?:gym|office|school|airport|park|library|church|mall|store|shop|hospital|clinic|cafe|café|restaurant|bar|pub|""" +
        """mechanic|salon|barber|studio|pool|beach|station|stadium|cinema|theater|theatre|bank|campus|court|field|hotel|market|diner)\b""")

    /** "look at notes", "good at Chess", "at least", "at a decision": "at" that isn't about a place. */
    private fun notAPlace(remaining: String, start: Int, name: String): Boolean {
        val words = name.lowercase().split(Regex("\\s+"))
        if (words.first() in notPlace && !(words.first() in setOf("my", "our", "your", "his", "their") && words.size > 1)) return true
        if (words.first() in setOf("a", "an") && !VENUE_NOUNS.containsMatchIn(words.drop(1).joinToString(" "))) return true
        return notPlaceVerb.containsMatchIn(remaining.substring(0, start))
    }

    private fun lowercaseVenue(remaining: String): Pair<IntRange, String>? {
        val m = looseVenue.findAll(remaining).lastOrNull() ?: return null
        val name = m.groupValues[1].trim()
        if (m.range.first == 0 || notAPlace(remaining, m.range.first, name)) return null
        return m.range to titleCase(name)
    }

    private const val B = "(?<![\\p{L}\\d])"   // word start
    private const val E = "(?![\\p{L}\\d])"    // word end
    private const val LEAD = "(?:(?:at|on|by|due|this|until)\\s+)?"

    private val RULES: List<Pair<Regex, (MatchResult, Builder) -> Unit>> = listOf(
        // Repeats first, so "every monday" is not also read as "monday".
        // Intervals: "every other week", "every 2 weeks", "every 3rd day", "every other monday".
        // "every 2 weeks on tue and thu", "biweekly mon and fri", "every other week mon, wed".
        Regex("${B}(?:every\\s+($COUNT)\\s*$WEEKS|bi-?weekly|fortnightly|every\\s+fortnight)(?:\\s+on)?\\s+($ANY_DAY)(?:(?:\\s*(?:,|and|&)\\s*|\\s+)($ANY_DAY))*$E") to { m, b ->
            val n = m.groupValues[1].takeIf { it.isNotEmpty() }?.let(::countOf) ?: 2
            val days = Regex("$B($ANY_DAY)$E").findAll(m.value.substringAfter(m.groupValues[1].ifEmpty { "ly" }))
                .map { dayOf(it.value).value }.distinct().sorted()
            b.repeat = Repeat.EVERY_N_WEEKS
            b.repeatDetail = "$n:" + days.joinToString(",")
        },
        Regex("${B}every\\s+($COUNT)\\s+weekends?$E") to { m, b ->
            b.repeat = Repeat.EVERY_N_WEEKS; b.repeatDetail = "${countOf(m.groupValues[1])}:6,7"
        },
        Regex("${B}(?:every\\s+weekend|weekends)$E") to { _, b -> b.repeat = Repeat.WEEKLY; b.repeatDetail = "6,7" },
        Regex("${B}every\\s+($COUNT)\\s*(d(?:ays?)?|$WEEKS|mo(?:nths?|s)?|y(?:ea)?rs?|years?)$E") to { m, b ->
            val n = countOf(m.groupValues[1])
            when (m.groupValues[2].first()) {
                'd' -> { b.repeat = Repeat.EVERY_N_DAYS; b.repeatDetail = n.toString() }
                'w' -> { b.repeat = Repeat.EVERY_N_WEEKS; b.repeatDetail = n.toString() }
                'm' -> { b.repeat = Repeat.EVERY_N_MONTHS; b.repeatDetail = n.toString() }
                else -> { b.repeat = Repeat.EVERY_N_MONTHS; b.repeatDetail = (12 * n).toString() }
            }
        },
        Regex("${B}every\\s+($COUNT)\\s+($ANY_DAY)(?:(?:\\s*(?:,|and|&)\\s*|\\s+)($ANY_DAY))*$E") to { m, b ->
            val days = Regex("$B($ANY_DAY)$E").findAll(m.value.substringAfter(m.groupValues[1]))
                .map { dayOf(it.value).value }.distinct().sorted()
            b.repeat = Repeat.EVERY_N_WEEKS
            b.repeatDetail = "${countOf(m.groupValues[1])}:" + days.joinToString(",")
        },
        Regex("${B}(?:bi-?weekly|fortnightly|every\\s+(?:fortnight|two\\s+weeks))$E") to { _, b ->
            b.repeat = Repeat.EVERY_N_WEEKS; b.repeatDetail = "2"
        },
        Regex("${B}(?:quarterly|every\\s+quarter)$E") to { _, b -> b.repeat = Repeat.EVERY_N_MONTHS; b.repeatDetail = "3" },
        Regex("${B}bi-?monthly$E") to { _, b -> b.repeat = Repeat.EVERY_N_MONTHS; b.repeatDetail = "2" },
        Regex("${B}(?:every\\s*day|daily)$E") to { _, b -> b.repeat = Repeat.DAILY },
        Regex("${B}(?:every\\s+weekday|weekdays)$E") to { _, b ->
            b.repeat = Repeat.WEEKLY; b.repeatDetail = "1,2,3,4,5"
        },
        // "every tue thu", "every mon, wed and fri". The first date is picked once the time is known.
        Regex("${B}every\\s+($ANY_DAY)(?:(?:\\s*(?:,|and|&)\\s*|\\s+)($ANY_DAY))*$E") to { m, b ->
            val days = Regex(ANY_DAY).findAll(m.value.removePrefix("every"))
                .map { dayOf(it.value).value }.distinct().sorted()
            b.repeat = Repeat.WEEKLY
            b.repeatDetail = days.joinToString(",")
        },
        Regex("${B}(?:every\\s+week|weekly)$E") to { _, b -> b.repeat = Repeat.WEEKLY },
        Regex("${B}(?:every\\s+month|monthly)$E") to { _, b -> b.repeat = Repeat.MONTHLY },
        Regex("${B}(?:every\\s+year|yearly|annually)$E") to { _, b -> b.repeat = Repeat.YEARLY },

        // Relative offsets: "in 20 min", "in 2 hours", "in 3 days", "in a week".
        Regex("${B}in\\s+(an?|\\d{1,3})\\s*(minutes?|mins?|hours?|hrs?|h|days?|weeks?)$E") to { m, b ->
            val n = m.groupValues[1].let { if (it.startsWith("a")) 1L else it.toLong() }
            val unit = m.groupValues[2]
            b.relative = when {
                unit.startsWith("m") -> b.now.plusMinutes(n)
                unit.startsWith("h") -> b.now.plusHours(n)
                unit.startsWith("d") -> { b.date = b.now.toLocalDate().plusDays(n); null }
                else -> { b.date = b.now.toLocalDate().plusWeeks(n); null }
            }
        },

        Regex("${B}${LEAD}(?:the\\s+)?day\\s+after\\s+tomorrow$E") to { _, b -> b.date = b.now.toLocalDate().plusDays(2) },
        Regex("${B}${LEAD}(?:tomorrow|tmrw?|tmw)$E") to { _, b -> b.date = b.now.toLocalDate().plusDays(1) },
        Regex("${B}${LEAD}today$E") to { _, b -> b.date = b.now.toLocalDate() },
        Regex("${B}tonight$E") to { _, b ->
            b.date = b.now.toLocalDate(); if (b.time == null) b.time = LocalTime.of(20, 0)
        },
        Regex("${B}next\\s+week$E") to { _, b ->
            b.date = b.now.toLocalDate().with(TemporalAdjusters.next(DayOfWeek.MONDAY))
        },
        // "class mon wed 9am": two or more weekdays mean every week on those days.
        Regex("${B}($ANY_DAY)(?:\\s*(?:,|and|&)?\\s*($ANY_DAY))+$E") to { m, b ->
            if (b.repeat == Repeat.NONE) {
                val days = Regex(ANY_DAY).findAll(m.value).map { dayOf(it.value).value }.distinct().sorted().toList()
                if (days.size >= 2) {
                    b.repeat = Repeat.WEEKLY
                    b.repeatDetail = days.joinToString(",")
                }
            }
        },
        // "sat", "sun" and "mon" are words too, so only with a time after them or "on/next/this" before.
        Regex("${B}(?:(on|this|next)\\s+)?(sat|sun|mon)(?=\\s+(?:at\\s+|@\\s*)?(?:\\d|noon|morning|afternoon|evening|night))$E|${B}(on|this|next)\\s+(sat|sun|mon)$E") to { m, b ->
            val word = m.groupValues[2].ifEmpty { m.groupValues[4] }
            val next = (m.groupValues[1].ifEmpty { m.groupValues[3] }) == "next"
            val today = b.now.toLocalDate()
            val upcoming = today.with(TemporalAdjusters.next(dayOf(word)))
            val sameWeek = upcoming.with(DayOfWeek.MONDAY) == today.with(DayOfWeek.MONDAY)
            b.date = if (next && sameWeek) upcoming.plusWeeks(1) else upcoming
        },
        Regex("${B}${LEAD}(next\\s+)?($WEEKDAY_ALT)$E") to { m, b ->
            val day = WEEKDAYS.getValue(m.groupValues[2])
            val today = b.now.toLocalDate()
            val upcoming = today.with(TemporalAdjusters.next(day))
            // "next friday" means the Friday of next week, not the one in three days.
            val sameWeek = upcoming.with(DayOfWeek.MONDAY) == today.with(DayOfWeek.MONDAY)
            b.date = if (m.groupValues[1].isNotEmpty() && sameWeek) upcoming.plusWeeks(1) else upcoming
        },
        // "jan 5", "january 5th", "5 jan", "5th of january"
        Regex("${B}${LEAD}($MONTH_ALT)\\.?\\s+(\\d{1,2})(?:st|nd|rd|th)?(?:,?\\s+(20\\d\\d))?(?![\\p{L}\\d:.])") to { m, b ->
            b.date = datedOrFuture(b.now.toLocalDate(), MONTHS.getValue(m.groupValues[1]), m.groupValues[2].toInt(), m.groupValues[3])
        },
        Regex("${B}${LEAD}(?:the\\s+)?(\\d{1,2})(?:st|nd|rd|th)?\\s+(?:of\\s+)?($MONTH_ALT)(?:,?\\s+(20\\d\\d))?$E") to { m, b ->
            b.date = datedOrFuture(b.now.toLocalDate(), MONTHS.getValue(m.groupValues[2]), m.groupValues[1].toInt(), m.groupValues[3])
        },
        // "on the 5th"
        Regex("${B}on\\s+the\\s+(\\d{1,2})(?:st|nd|rd|th)$E") to { m, b ->
            val today = b.now.toLocalDate()
            val d = m.groupValues[1].toInt()
            b.date = futureDate(today, today.monthValue, d, rollByMonth = true)
        },
        // "12/25" (month/day)
        Regex("${B}${LEAD}(\\d{1,2})/(\\d{1,2})(?:/(20\\d\\d|\\d\\d))?$E") to { m, b ->
            b.date = datedOrFuture(b.now.toLocalDate(), m.groupValues[1].toInt(), m.groupValues[2].toInt(), m.groupValues[3])
        },

        // Times. "5pm", "5:30 pm", "17:30", "at 9", "noon", "midnight".
        Regex("${B}(?:at\\s+|by\\s+|@\\s*)?(\\d{1,2})(?:[:.](\\d{2}))?\\s*([ap](?:m|\\.m\\.))(?![\\p{L}])") to { m, b ->
            var h = m.groupValues[1].toInt()
            val min = m.groupValues[2].ifEmpty { "0" }.toInt()
            val pm = m.groupValues[3].startsWith("p")
            if (h == 12) h = 0
            if (pm) h += 12
            if (m.groupValues[1].toInt() != 0 && h in 0..23 && min in 0..59) b.time = LocalTime.of(h, min)
        },
        Regex("${B}(?:at\\s+|by\\s+|@\\s*)?([01]?\\d|2[0-3]):([0-5]\\d)$E") to { m, b ->
            val hour = m.groupValues[1]
            val minute = m.groupValues[2].toInt()
            // "9:00" and "17:30" read as written; "3:30" is never 3:30 at night.
            b.time = if (hour.length == 1 && hour.toInt() in 1..6) LocalTime.of(hour.toInt() + 12, minute)
                else LocalTime.of(hour.toInt(), minute)
        },
        Regex("${B}(?:at\\s+|by\\s+|@\\s*)(\\d{1,2})$E") to { m, b ->
            // "at 5": the next 5 o'clock, morning or evening, that hasn't passed.
            val h = m.groupValues[1].toInt()
            if (h in 1..12) b.time = twelveHour(h, 0, b)
        },
        Regex("${B}(?:at\\s+)?noon$E") to { _, b -> b.time = LocalTime.NOON },
        Regex("${B}(?:at\\s+)?midnight$E") to { _, b -> b.time = LocalTime.of(23, 59) },
        Regex("${B}(?:in\\s+the\\s+|this\\s+)?morning$E") to { _, b -> if (b.time == null) b.time = LocalTime.of(9, 0) },
        Regex("${B}(?:in\\s+the\\s+|this\\s+)?afternoon$E") to { _, b -> if (b.time == null) b.time = LocalTime.of(14, 0) },
        Regex("${B}(?:in\\s+the\\s+|this\\s+)?evening$E") to { _, b -> if (b.time == null) b.time = LocalTime.of(18, 0) }
    )

    /**
     * A 12-hour time with no am/pm: 7 to 11 is the morning, 12 to 6 the afternoon. Today, a time
     * that has passed flips to the other half if that is still ahead ("at 9" at 10am is 9pm).
     */
    private fun twelveHour(h: Int, minute: Int, b: Builder): LocalTime {
        val am = LocalTime.of(h % 12, minute)
        val pm = LocalTime.of(h % 12 + 12, minute)
        val sensible = if (h in 7..11) am else pm
        val days = repeatDays(b)
        val today = (b.date == null && (days.isEmpty() || b.now.dayOfWeek.value in days)) || b.date == b.now.toLocalDate()
        if (!today) return sensible
        val nowT = b.now.toLocalTime()
        val other = if (sensible == am) pm else am
        return when {
            sensible.isAfter(nowT) -> sensible
            other.isAfter(nowT) && other == pm -> other
            else -> sensible
        }
    }

    private fun repeatDays(b: Builder): Set<Int> = when (b.repeat) {
        Repeat.WEEKLY -> b.repeatDetail.split(",").mapNotNull { it.toIntOrNull() }.toSet()
        Repeat.EVERY_N_WEEKS -> Repeat.weeksDetail(b.repeatDetail).second.map { it.value }.toSet()
        else -> emptySet()
    }

    private fun futureDate(today: LocalDate, month: Int, day: Int, rollByMonth: Boolean = false): LocalDate? {
        if (month !in 1..12 || day !in 1..31) return null
        if (rollByMonth) {
            // "on the 31st" in April means 31 May: the next month, from this one, that has that day.
            return (0L..12L).asSequence().map { today.withDayOfMonth(1).plusMonths(it) }
                .filter { day <= it.lengthOfMonth() }.map { it.withDayOfMonth(day) }
                .firstOrNull { !it.isBefore(today) }
        }
        // Up to 8 years ahead so "feb 29" finds the next leap year.
        return (0..8).asSequence().mapNotNull { runCatching { LocalDate.of(today.year + it, month, day) }.getOrNull() }
            .firstOrNull { !it.isBefore(today) }
    }

    /** An explicit year ("jan 5, 2027", "1/5/27") is used as written; otherwise the next occurrence. */
    private fun datedOrFuture(today: LocalDate, month: Int, day: Int, year: String): LocalDate? {
        if (year.isEmpty()) return futureDate(today, month, day)
        val y = year.toInt().let { if (it < 100) 2000 + it else it }
        return runCatching { LocalDate.of(y, month, day) }.getOrNull()
    }

    /** Extracts scheduling details while keeping highlight offsets in the original input. */
    fun parse(input: String, now: LocalDateTime = LocalDateTime.now()): Result {
        val lower = buildString { input.forEach { append(it.lowercaseChar()) } }
        val builder = Builder(now)
        val taken = BooleanArray(input.length)
        val matched = mutableListOf<IntRange>()

        fun accept(range: IntRange) {
            range.forEach { taken[it] = true }
            matched += range
        }

        val framedAsTodo = intro.find(lower)?.also { accept(it.range) } != null
        var minutes: Int? = null
        interval.find(lower)?.let { match ->
            val (h1, m1, suffix, h2, m2, endSuffix) = match.destructured
            fun clockMinutes(hour: String, minute: String, period: String): Int =
                (hour.toInt() % 12 + if (period == "pm") 12 else 0) * 60 + (minute.toIntOrNull() ?: 0)

            val end = clockMinutes(h2, m2, endSuffix)
            // Infer the nearest preceding half-day for ranges like "11-1pm".
            var start = clockMinutes(h1, m1, suffix.ifEmpty { endSuffix })
            if (suffix.isEmpty() && start >= end) start = (start + 720) % 1440
            builder.time = LocalTime.of(start / 60, start % 60)
            minutes = if (end > start) end - start else end + 1440 - start
            accept(match.range)
        }

        for ((regex, apply) in RULES) {
            for (m in regex.findAll(lower)) {
                if (m.range.any { taken[it] }) continue
                val before = Triple(builder.date, builder.time, builder.relative)
                val repeatBefore = builder.repeat
                apply(m, builder)
                val changed = before != Triple(builder.date, builder.time, builder.relative) ||
                    repeatBefore != builder.repeat
                if (!changed) continue
                accept(m.range)
            }
        }

        if (minutes == null) {
            duration.findAll(lower).firstOrNull { m -> m.range.none { taken[it] } }?.let { m ->
                val (phrase, hours, extra, amount, unit) = m.destructured
                val length = when {
                    phrase.startsWith("half") -> 30
                    phrase.isNotEmpty() -> 90
                    hours.isNotEmpty() -> hours.toInt() * 60 + extra.toInt()
                    else -> ((amount.toDoubleOrNull() ?: 1.0) * if (unit.startsWith("h")) 60 else 1).toInt()
                }
                if (length > 0) {
                    minutes = length
                    accept(m.range)
                }
            }
        }

        // Mask consumed phrases so a capitalized date cannot extend a place name.
        val remaining = buildString {
            input.forEachIndexed { i, c -> append(if (taken[i]) '#' else c) }
        }
        val place = venue.findAll(remaining).firstOrNull { !notAPlace(remaining, it.range.first, it.groupValues[1]) }?.let {
            val tail = venueTail.find(remaining.substring(it.range.last + 1))
                ?.takeIf { _ -> it.groupValues[1].first().isUpperCase() }
            accept(if (tail == null) it.range else it.range.first..(it.range.last + tail.groups[1]!!.range.last + 1))
            when (it.groupValues[1].lowercase()) {
                "home" -> "Home"
                "work" -> "Work"
                else -> if (tail == null) it.groupValues[1] else titleCase(it.groupValues[1] + tail.groupValues[1])
            }
        } ?: lowercaseVenue(remaining)?.let { (range, name) -> accept(range); name }

        val title = buildString {
            input.forEachIndexed { i, c -> append(if (taken[i]) ' ' else c) }
        }.replace(Regex("\\s+"), " ").trim()
            .replace(Regex("(?i)\\s+(at|on|by|due|this|until|in)$"), "")
            .trim(' ', ',', '-', '–', '.', '!', '?', ':', ';')
            .ifBlank { input.trim() }

        // A weekly repeat on set days starts on the first of those days still ahead.
        // An explicit start ("today", "tomorrow") moves to the first chosen day on or after it.
        val repeatDays = repeatDays(builder)
        if (builder.relative == null && repeatDays.isNotEmpty()) {
            val today = now.toLocalDate()
            val from = builder.date ?: today
            builder.date = (0L..7L).map { from.plusDays(it) }.first { d ->
                d.dayOfWeek.value in repeatDays && (d != today || builder.time?.let { it.isAfter(now.toLocalTime()) } ?: true)
            }
        }

        val dueAt: LocalDateTime?
        val allDay: Boolean
        when {
            builder.relative != null -> { dueAt = builder.relative; allDay = false }
            builder.date != null && builder.time != null -> { dueAt = builder.date!!.atTime(builder.time); allDay = false }
            builder.date != null -> { dueAt = builder.date!!.atStartOfDay(); allDay = true }
            builder.time != null -> {
                val todayAt = now.toLocalDate().atTime(builder.time)
                dueAt = if (todayAt.isAfter(now)) todayAt else todayAt.plusDays(1)
                allDay = false
            }
            builder.repeat != Repeat.NONE -> { dueAt = now.toLocalDate().atStartOfDay(); allDay = true }
            else -> { dueAt = null; allDay = false }
        }

        // "every 3 months" from the 31st keeps the 31st after a short month (Jan 31, Apr 30, Jul 31).
        if (builder.repeat == Repeat.EVERY_N_MONTHS && dueAt != null && dueAt.dayOfMonth > 28) {
            builder.repeatDetail = "${builder.repeatDetail.substringBefore(':')}:${dueAt.dayOfMonth}"
        }
        if ((builder.repeat == Repeat.MONTHLY || builder.repeat == Repeat.YEARLY) && dueAt != null && dueAt.dayOfMonth > 28) {
            builder.repeatDetail = dueAt.dayOfMonth.toString()
        }

        val timed = dueAt != null && !allDay
        return Result(
            title = title,
            dueAt = dueAt,
            isAllDay = allDay,
            repeatRule = builder.repeat,
            repeatDetail = builder.repeatDetail,
            matched = matched.sortedBy { it.first },
            place = place,
            durationMinutes = minutes,
            endAt = minutes?.let { if (timed) dueAt?.plusMinutes(it.toLong()) else null },
            isEvent = timed && !framedAsTodo && !taskVerb.containsMatchIn(title) &&
                (minutes != null || place != null || eventWords.containsMatchIn(title) ||
                    CategoryClassifier.classify(title, place.orEmpty()) in eventCategories)
        )
    }
}
