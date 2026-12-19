package com.example.domain.ai

import com.example.domain.reminders.QuickAddParser
import com.example.domain.reminders.Repeat
import com.squareup.moshi.Moshi
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime

/** What the model thinks a quick-add line means, after the engine has checked every field. */
data class SmartAddProposal(
    val isEvent: Boolean,
    val title: String,
    val dueAt: LocalDateTime?,
    val isAllDay: Boolean,
    val durationMinutes: Int,
    val place: String?,
    val travelMode: String,
    val repeatRule: String,
    val repeatDetail: String
) {
    /** Nothing to confirm: no place to geocode and not a calendar block. Saved straight away. */
    val isSimple: Boolean get() = !isEvent && place == null
}

/** One block the model wants placed, by id, at a start minute of the day. */
data class PlanSlot(val id: Long, val startMinutes: Int)

/**
 * Reads model output. A small model wraps JSON in prose or code fences and sometimes invents
 * values, so everything here is defensive: unknown fields are ignored, bad values are dropped,
 * and a missing or broken object gives null so the caller falls back to the deterministic engine.
 */
object AiParsers {

    private val anyAdapter = Moshi.Builder().build().adapter(Any::class.java)

    /** The first balanced `{...}` in [text], skipping braces inside strings. */
    fun extractJsonObject(text: String): String? {
        val start = text.indexOf('{')
        if (start < 0) return null
        var depth = 0
        var inString = false
        var escaped = false
        for (i in start until text.length) {
            val c = text[i]
            if (inString) {
                when {
                    escaped -> escaped = false
                    c == '\\' -> escaped = true
                    c == '"' -> inString = false
                }
                continue
            }
            when (c) {
                '"' -> inString = true
                '{' -> depth++
                '}' -> if (--depth == 0) return text.substring(start, i + 1)
            }
        }
        return null
    }

    @Suppress("UNCHECKED_CAST")
    fun parseObject(text: String): Map<String, Any?>? {
        val json = extractJsonObject(text) ?: return null
        return runCatching { anyAdapter.lenient().fromJson(json) as? Map<String, Any?> }.getOrNull()
    }

    private fun Map<String, Any?>.str(key: String): String? =
        (this[key] as? String)?.trim()?.takeIf { it.isNotEmpty() && !it.equals("null", ignoreCase = true) }

    // Moshi decodes untyped JSON numbers as Double. Never truncate a fractional
    // value or use a rounded identifier outside the exact integer range.
    private fun Number.exactInteger(): Long? = toDouble()
        .takeIf { kotlin.math.abs(it) < 9007199254740992.0 && it % 1.0 == 0.0 }?.toLong()

    private fun Map<String, Any?>.int(key: String): Int? = when (val v = this[key]) {
        is Number -> v.exactInteger()?.takeIf { it in Int.MIN_VALUE.toLong()..Int.MAX_VALUE.toLong() }?.toInt()
        is String -> v.trim().toIntOrNull()
        else -> null
    }

    fun parseTime(value: String?): LocalTime? {
        val m = Regex("^(\\d{1,2}):(\\d{2})$").find(value?.trim() ?: return null) ?: return null
        val h = m.groupValues[1].toInt()
        val min = m.groupValues[2].toInt()
        return if (h in 0..23 && min in 0..59) LocalTime.of(h, min) else null
    }

    private fun parseDate(value: String?): LocalDate? =
        value?.let { runCatching { LocalDate.parse(it.trim()) }.getOrNull() }

    private val WORD = Regex("[\\p{L}\\d]+")

    /**
     * True when every word of [phrase] was actually typed, so the model didn't invent or swap any
     * of it ("Call Bob" for "Call Alice"). The model may only drop words, never add them.
     */
    internal fun grounded(phrase: String, input: String): Boolean {
        val typed = WORD.findAll(input.lowercase()).map { it.value }.iterator()
        val words = WORD.findAll(phrase.lowercase()).map { it.value }.toList()
        if (words.isEmpty()) return false
        // Each word, single letters and numbers included, in the order it was typed.
        return words.all { w -> typed.asSequence().any { it == w } }
    }

    /**
     * Merges the model's reading of [input] with [QuickAddParser]'s. The parser wins on anything
     * it recognised (it is exact); the model fills what the parser can't read: whether this is a
     * calendar block, its length, the place and how to get there.
     */
    fun parseSmartAdd(output: String, input: String, now: LocalDateTime): SmartAddProposal? {
        val obj = parseObject(output) ?: return null
        // No recognisable answer: let the bundled model and the rule parser handle it.
        val kind = obj.str("kind")?.lowercase()?.takeIf { it == "event" || it == "reminder" } ?: return null
        val rule = QuickAddParser.parse(input, now)

        val place = obj.str("place")?.take(100)?.takeIf { grounded(it, input) }
        val modelTitle = obj.str("title")?.take(120)?.takeIf { grounded(it, input) }
        val title = modelTitle ?: rule.title
        if (title.isBlank()) return null

        // Dates: the parser's reading if it had one; otherwise the model's, within the next year.
        var dueAt = rule.dueAt
        var allDay = rule.isAllDay
        if (dueAt == null) {
            val date = parseDate(obj.str("date"))?.takeIf { !it.isBefore(now.toLocalDate()) && it.isBefore(now.toLocalDate().plusYears(1)) }
            val time = parseTime(obj.str("time"))
            when {
                date != null && time != null -> { dueAt = date.atTime(time); allDay = false }
                date != null -> { dueAt = date.atStartOfDay(); allDay = true }
                time != null -> {
                    val today = now.toLocalDate().atTime(time)
                    dueAt = if (today.isAfter(now)) today else today.plusDays(1); allDay = false
                }
            }
        }

        val wantsEvent = kind == "event"
        val duration = (obj.int("duration") ?: 60).let { if (it in 5..720) it else 60 }

        val mode = when (obj.str("mode")?.lowercase()) {
            "walk", "walking" -> "WALKING"
            "cycle", "cycling", "bike" -> "CYCLING"
            else -> "DRIVING"
        }

        var repeat = rule.repeatRule
        var repeatDetail = rule.repeatDetail
        if (repeat == Repeat.NONE) {
            when (obj.str("repeat")?.lowercase()) {
                "daily" -> repeat = Repeat.DAILY
                "monthly" -> repeat = Repeat.MONTHLY
                "yearly" -> repeat = Repeat.YEARLY
                "weekly" -> {
                    repeat = Repeat.WEEKLY
                    val days = (obj["days"] as? List<*>)?.mapNotNull { (it as? Number)?.exactInteger() }?.filter { it in 1L..7L }?.distinct()?.sorted()
                    repeatDetail = days?.joinToString(",").orEmpty()
                }
            }
        }

        // A block on the calendar needs a start time, and blocks don't repeat: a repeating line
        // stays a reminder so its repeat isn't lost.
        val isEvent = wantsEvent && dueAt != null && !allDay && repeat == Repeat.NONE
        return SmartAddProposal(
            isEvent = isEvent,
            title = title,
            dueAt = dueAt,
            isAllDay = allDay,
            durationMinutes = duration,
            place = place,
            travelMode = mode,
            repeatRule = repeat,
            repeatDetail = repeatDetail
        )
    }

    /** `{"plan":[{"id":3,"start":"09:30"}, ...]}` → slots, skipping malformed entries. */
    fun parsePlan(output: String): List<PlanSlot>? {
        val obj = parseObject(output) ?: return null
        val items = obj["plan"] as? List<*> ?: return null
        return items.mapNotNull { item ->
            val m = item as? Map<*, *> ?: return@mapNotNull null
            val id = (m["id"] as? Number)?.exactInteger() ?: (m["id"] as? String)?.toLongOrNull() ?: return@mapNotNull null
            val start = parseTime(m["start"] as? String) ?: return@mapNotNull null
            PlanSlot(id, start.hour * 60 + start.minute)
        }
    }
}
