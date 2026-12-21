package com.example.domain.reminders

import java.time.LocalDateTime

enum class QuickAddType { REMINDER, TASK, EVENT }

data class QuickAdd(
    val type: QuickAddType,
    val title: String,                 // never blank if input isn't
    val dueAt: LocalDateTime?,         // date at 00:00 when isAllDay
    val isAllDay: Boolean,
    val durationMinutes: Int?,         // null = not typed
    val category: String,              // one of the 7 names
    val place: String?,
    val placeTrigger: String,          // "NONE" | "ARRIVE" | "LEAVE"
    val travelMode: String,            // "DRIVING" (default) | "WALKING" | "CYCLING" | "TRANSIT"
    val repeatRule: String,            // Repeat.*
    val repeatDetail: String,
    val timeOfDayPreference: String,   // MORNING|MID_DAY|AFTERNOON|EVENING|ANY
    val isHighPriority: Boolean,
    val typeIsExplicit: Boolean,       // decided by a cue (rules 1-5), not by a guess
    val matched: List<IntRange>
) {
    val energyLevel: String get() = when (category) {
        "Deep Work" -> "HIGH_DEEP"; "Work" -> "MEDIUM_COLLAB"
        "Essential", "Home" -> "LOW_SHALLOW"; else -> "EVENING_ROUTINE"
    }
}

/**
 * Decides what a quick-add line is (reminder, task or fixed event) and pulls out its details, on
 * top of [QuickAddParser]'s reading of dates and times. Deterministic; works with AI off.
 *
 * The type is the first of these that applies: a lead-in ("task:", "event:", "remind me to"); an
 * arrive/leave phrase (reminder); a repeat (reminder, since blocks can't repeat); a clock time with
 * a range, a duration or an appointment word (event); no clock time with a duration or an effort
 * word (task); otherwise reminder.
 */
object QuickAddClassifier {

    private const val B = "(?<![\\p{L}\\d])"
    private const val E = "(?![\\p{L}\\d])"

    private fun words(alternatives: String) = Regex("$B(?:$alternatives)$E")

    private val TASK_LEAD = Regex("^\\s*(?:(?:task|to[- ]?do)\\s*:|todo$E)\\s*")
    private val EVENT_LEAD = Regex("^\\s*event\\s*:\\s*")
    private val REMINDER_LEAD = Regex(
        "^\\s*reminder\\s*:\\s*|$B(?:(?:please\\s+|pls\\s+)?(?:remind|remid|rmind)\\s+me(?:\\s+(?:to|about|that))?|" +
            "(?:don'?t|do\\s+not)\\s+forget(?:\\s+(?:to|about))?|remember\\s+to)$E"
    )

    private val GENERIC_PLACES = ("home|work|office|gym|library|school|park|pharmacy|chemist|bank|shops?|store|supermarket|" +
        "grocery store|airport|station|cafe|café|hospital|clinic|pool|church|uni|university|college|mall|market|" +
        "dentist|dentists|doctors|surgery|post office|starbucks|costa|tesco|walmart|target|ikea|aldi|lidl|costco")
        .split('|')

    private const val WHEN = "(?:when|once|as\\s+soon\\s+as|next\\s+time|after)"
    private const val WHO = "(?:\\s+(?:i|we))?(?:'m|\\s+am)?"
    private val HOME_TRIGGER = Regex(
        "$B$WHEN$WHO\\s+(?:get(?:ting)?|arriv(?:e|ing)|am|i'?m)(?:\\s+back)?\\s+(?=home$E)"
    )
    private val ARRIVE = Regex(
        "$B(?:$WHEN$WHO\\s+(?:(?:get(?:ting)?|be(?:ing)?)(?:\\s+back)?\\s+(?:to|at|in)|arriv(?:e|ing)\\s+(?:at|in)|reach(?:ing)?|at)|" +
            "when\\s+i'?m\\s+(?:at|in)|on\\s+arriv(?:al|ing)\\s+(?:at|in))\\s+"
    )
    private val LEAVE = Regex(
        "$B(?:(?:$WHEN|before)$WHO\\s+(?:leav(?:e|ing)|get\\s+out\\s+of)|on\\s+leaving)\\s+"
    )
    private val AT = Regex("(?<![\\p{L}\\d])(?:at\\s+|@\\s*)")

    /** Words before "at" that make it part of a phrase, not a location. */
    private val NOT_BEFORE_PLACE = setOf(
        "good", "bad", "great", "best", "better", "terrible", "look", "looks", "looked", "looking",
        "aim", "shout", "yell", "laugh", "smile", "stare", "surprised", "angry", "point"
    )
    private val NOT_A_PLACE = setOf(
        "i", "the", "a", "an", "all", "least", "most", "first", "last", "once", "some", "this", "that", "my",
        "monday", "tuesday", "wednesday", "thursday", "friday", "saturday", "sunday", "christmas", "easter",
        "january", "february", "march", "april", "june", "july", "august", "september", "october",
        "november", "december", "noon", "midnight", "night", "lunch", "dinner", "breakfast", "weekend"
    )

    private val WALK = words("walk(?:ing)?\\s+to|on\\s+foot")
    private val CYCLE = words("(?:cycl(?:e|ing)|bik(?:e|ing))\\s+to|by\\s+(?:bike|bicycle)")
    private val TRANSIT = words("by\\s+(?:bus|train|tube|metro|tram|subway|public\\s+transport)")
    private val REMOVED_TRAVEL = words("on\\s+foot|by\\s+(?:bike|bicycle|car|bus|train|tube|metro|tram|subway|public\\s+transport)")

    private val PRIORITY = Regex(
        "$B(?:urgent(?:ly)?|asap|important|(?:high|top)[\\s-]+priority)$E|!{2,}"
    )

    private val APPOINTMENT = words(
        "meeting|meet|appointment|appt|dentist|doctor'?s?|dr|lunch|dinner|breakfast|brunch|coffee\\s+with|class|lesson|" +
            "lecture|seminar|interview|flight|party|wedding|concert|movie|cinema|(?:call|sync|chat|catch[\\s-]?up)\\s+with|" +
            "standup|stand-up|sync|1:1|one[\\s-]on[\\s-]one|conference|webinar|demo|session|training|haircut|physio|therapy|" +
            "reservation|match|gym|yoga|pilates|run|running|swim(?:ming)?|workout|football|tennis|study|write|draft|clean|" +
            "tidy|review|design|code|research|deep\\s+work|practi[sc]e"
    )
    /** "Call the dentist at 3" is something to do at 3, not an appointment at 3. */
    private val ERRAND_VERB = Regex(
        "^\\s*(?:to\\s+)?(?:call|phone|ring|text|email|message|msg|book|buy|pay|order|cancel|reschedule|confirm|send|take|" +
            "pick\\s+up|collect|drop\\s+off|check|ask|tell)$E"
    )
    private val MEETING_WITH = words("(?:call|sync|chat|catch[\\s-]?up)\\s+with|meeting")
    private val EFFORT = words(
        "write|writing|draft|prepare|prep|finish|study|studying|review|design|build|plan|clean|(?<!dry )cleaning|tidy|workout|gym|" +
            "run|practi[sc]e|read|fix|code|coding|research|deep\\s+work|report|presentation"
    )

    private val CATEGORIES: List<Pair<String, Regex>> = listOf(
        "Exercise" to words(
            "gym|run(?!\\s+(?:errands|out|to\\s+the\\s+(?:shop|store)))|running|jog(?:ging)?|yoga|pilates|swim(?:ming)?|" +
                "workout|work\\s+out|football|tennis|exercise"
        ),
        "Health" to words("doctor'?s?|dentist'?s?|pharmacy|chemist|meds|medication|medicine|pills?|vitamins?|therapy|therapist|meditat(?:e|ion)|physio"),
        "Work" to words("clients?|boss|meetings?|stand-?up|colleagues?|invoices?|work\\s+e-?mails?"),
        "Relationship" to words(
            "mum|mom|mother|dad|father|parents|family|grandma|grandpa|date\\s+night|birthday|bday|anniversary|friends?|" +
                "(?:dinner|drinks|lunch|coffee)\\s+with|wife|husband|partner|girlfriend|boyfriend"
        ),
        "Deep Work" to words("deep\\s+work|write|writing|draft|code|coding|design|research|study|studying|thesis|focus"),
        "Work" to words("reports?|presentation|e-?mails?|projects?|review"),
        "Home" to words("clean(?:ing)?|laundry|washing|recycling|mow(?:ing)?|dishes|dishwasher|bins|trash|rubbish|cook(?:ing)?|vacuum|hoover|plants?|tidy")
    )

    private class Place(val name: String, val trigger: String, val range: IntRange)

    fun classify(
        input: String,
        now: LocalDateTime = LocalDateTime.now(),
        savedPlaces: List<String> = emptyList(),
        forceType: QuickAddType? = null   // type, title and time-of-day handling follow it
    ): QuickAdd {
        val lower = String(CharArray(input.length) { input[it].lowercaseChar() }).replace('’', '\'')
        val removed = mutableListOf<IntRange>()

        // Lead-ins and arrive/leave phrases are read first and hidden from the date parser.
        val taskLead = TASK_LEAD.find(lower)
        val eventLead = EVENT_LEAD.find(lower)
        val reminderLeads = REMINDER_LEAD.findAll(lower).toList()
        listOfNotNull(taskLead, eventLead).plus(reminderLeads).forEach { removed += it.range }
        val trigger = findTrigger(input, lower, savedPlaces)
        trigger?.let { removed += it.range }
        REMOVED_TRAVEL.findAll(lower).forEach { removed += it.range }

        val visible = CharArray(input.length) { input[it] }
        removed.forEach { range -> range.forEach { visible[it] = ' ' } }
        val parsed = QuickAddParser.parse(String(visible), now)
        removed += parsed.matched

        val place = trigger ?: findPlace(input, lower, savedPlaces, removed)?.also { removed += it.range }
        val priority = PRIORITY.findAll(lower).map { it.range }.toList()

        // What is left to say what kind of thing this is.
        val rest = CharArray(lower.length) { lower[it] }
        (removed + priority).forEach { range -> range.forEach { rest[it] = ' ' } }
        val body = String(rest).trim()

        val clock = parsed.hasClockTime
        val duration = parsed.durationMinutes
        val appointment = APPOINTMENT.containsMatchIn(body) &&
            (!ERRAND_VERB.containsMatchIn(body) || MEETING_WITH.containsMatchIn(body))
        val cued: QuickAddType? = when {
            taskLead != null -> QuickAddType.TASK
            eventLead != null -> QuickAddType.EVENT
            reminderLeads.isNotEmpty() -> QuickAddType.REMINDER
            trigger != null -> QuickAddType.REMINDER
            parsed.repeatRule != Repeat.NONE -> QuickAddType.REMINDER
            clock && (duration != null || appointment) -> QuickAddType.EVENT
            !clock && (duration != null || EFFORT.containsMatchIn(body)) -> QuickAddType.TASK
            else -> null
        }
        val type = forceType ?: cued ?: QuickAddType.REMINDER

        if (type == QuickAddType.TASK) removed += priority

        // "morning" or "tonight" is a preference for blocks, but an alarm time for reminders.
        var dueAt = parsed.dueAt
        var allDay = parsed.isAllDay
        if (type != QuickAddType.REMINDER && !clock && parsed.partOfDay != "ANY") {
            dueAt = if (parsed.hasDate) dueAt?.toLocalDate()?.atStartOfDay() else null
            allDay = dueAt != null
        }
        val preference = parsed.partOfDay.takeIf { it != "ANY" }
            ?: if (type == QuickAddType.REMINDER) "ANY" else when {
                words("morning").containsMatchIn(body) -> "MORNING"
                words("afternoon").containsMatchIn(body) -> "AFTERNOON"
                words("evening").containsMatchIn(body) -> "EVENING"
                else -> "ANY"
            }

        val matched = merge(removed)
        return QuickAdd(
            type = type,
            title = title(input, matched, reminderLeads.isNotEmpty()),
            dueAt = dueAt,
            isAllDay = allDay,
            durationMinutes = duration,
            category = CATEGORIES.firstOrNull { it.second.containsMatchIn(lower) }?.first ?: "Essential",
            place = place?.name,
            placeTrigger = place?.trigger ?: "NONE",
            travelMode = when {
                TRANSIT.containsMatchIn(lower) -> "TRANSIT"
                WALK.containsMatchIn(lower) -> "WALKING"
                CYCLE.containsMatchIn(lower) -> "CYCLING"
                else -> "DRIVING"
            },
            repeatRule = parsed.repeatRule,
            repeatDetail = parsed.repeatDetail,
            timeOfDayPreference = preference,
            isHighPriority = priority.isNotEmpty(),
            typeIsExplicit = cued != null,
            matched = matched
        )
    }

    /** "when I get home", "when I leave work", "once I arrive at North Studio". */
    private fun findTrigger(input: String, lower: String, saved: List<String>): Place? {
        fun after(m: MatchResult, kind: String): Place? {
            val (name, end) = placeAt(input, lower, m.range.last + 1, saved, emptyList(), anyWord = true) ?: return null
            return Place(if (name.equals("home", true) && saved.none { it.equals(name, true) }) "Home" else name, kind, m.range.first..end)
        }
        LEAVE.find(lower)?.let { m -> after(m, "LEAVE")?.let { return it } }
        (HOME_TRIGGER.find(lower) ?: ARRIVE.find(lower))?.let { m -> after(m, "ARRIVE")?.let { return it } }
        return null
    }

    /** "at Starbucks", "@gym", "at the North Studio". */
    private fun findPlace(input: String, lower: String, saved: List<String>, taken: List<IntRange>): Place? {
        for (m in AT.findAll(lower)) {
            if (taken.any { m.range.first in it }) continue
            val previous = lower.substring(0, m.range.first).trimEnd().takeLastWhile { it.isLetter() }
            val atSign = lower[m.range.first] == '@'
            // Part of an email address.
            if (atSign && m.range.first > 0 && !lower[m.range.first - 1].isWhitespace()) continue
            if (!atSign && previous in NOT_BEFORE_PLACE) continue
            val (name, end) = placeAt(input, lower, m.range.last + 1, saved, taken, anyWord = atSign) ?: continue
            return Place(name, "NONE", m.range.first..end)
        }
        return null
    }

    /**
     * The place named at [from], with the index of its last character: a saved place, a known kind
     * of place, a run of capitalised words, "Sam's (house)", or with [anyWord] the next word.
     */
    private fun placeAt(
        input: String, lower: String, from: Int, saved: List<String>, taken: List<IntRange>, anyWord: Boolean
    ): Pair<String, Int>? {
        var start = from
        Regex("^(?:the\\s+)").find(lower.substring(start))?.let { start += it.value.length }
        fun free(index: Int) = taken.none { index in it }
        if (start >= input.length || !free(start)) return null
        fun boundary(end: Int) = end >= lower.length || !lower[end].isLetterOrDigit()

        saved.sortedByDescending { it.length }.firstOrNull {
            it.isNotBlank() && input.regionMatches(start, it, 0, it.length, ignoreCase = true) && boundary(start + it.length)
        }?.let { return it to start + it.length - 1 }

        val word = Regex("[\\p{L}\\d][\\p{L}\\d'’&.-]*")
        val tokens = mutableListOf<IntRange>()
        var at = start
        while (tokens.size < 5) {
            val m = word.find(input, at) ?: break
            if (m.range.first != at || !free(m.range.first) || !free(m.range.last)) break
            tokens += m.range
            at = m.range.last + 1
            while (at < input.length && input[at] == ' ') at++
        }
        if (tokens.isEmpty()) return null
        fun text(range: IntRange) = input.substring(range.first, range.last + 1).trimEnd('.', '-')
        fun result(count: Int): Pair<String, Int> {
            val value = input.substring(start, tokens[count - 1].last + 1).trimEnd('.', '-')
            return value to start + value.length - 1
        }

        val first = text(tokens[0])
        if (first.lowercase() in NOT_A_PLACE || first.first().isDigit()) return null
        var capitals = 0
        while (capitals < tokens.size) {
            val t = text(tokens[capitals])
            if (!t.first().isUpperCase() || t.lowercase() in NOT_A_PLACE) break
            capitals++
        }
        if (capitals > 0) return result(capitals)
        val two = if (tokens.size > 1) "${first.lowercase()} ${text(tokens[1]).lowercase()}" else null
        if (two != null && two in GENERIC_PLACES) return result(2)
        if (first.lowercase().replace('’', '\'').endsWith("'s")) {
            val house = tokens.size > 1 && text(tokens[1]).lowercase() in setOf("house", "place", "flat")
            return result(if (house) 2 else 1)
        }
        if (first.lowercase() in GENERIC_PLACES || anyWord) return result(1)
        return null
    }

    private fun merge(ranges: List<IntRange>): List<IntRange> {
        val out = mutableListOf<IntRange>()
        for (range in ranges.sortedBy { it.first }) {
            val last = out.lastOrNull()
            if (last != null && range.first <= last.last + 1) out[out.lastIndex] = last.first..maxOf(last.last, range.last)
            else out += range
        }
        return out
    }

    private fun title(input: String, removed: List<IntRange>, reminderLead: Boolean): String {
        if (removed.isEmpty()) return input.trim()
        val kept = CharArray(input.length) { input[it] }
        removed.forEach { range -> range.forEach { kept[it] = ' ' } }
        var title = String(kept).replace(Regex("\\s+"), " ").replace(Regex(" ([,.;:])"), "$1").trim()
        val edges = charArrayOf(' ', ',', ';', ':', '-', '–', '.')
        val dangling = Regex("(?i)(^|\\s+)(at|on|by|for|due|until|from|@)$")
        while (true) {
            var next = title.trim(*edges).replace(dangling, "")
            // "remind me tomorrow to call Sam"
            if (reminderLead) next = next.replace(Regex("(?i)^to\\s+"), "")
            if (next == title) break
            title = next
        }
        return title.ifBlank { input.trim() }
    }
}
