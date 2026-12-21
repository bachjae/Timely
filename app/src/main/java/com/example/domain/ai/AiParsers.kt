package com.example.domain.ai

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
    val repeatDetail: String,
    val type: com.example.domain.reminders.QuickAddType =
        if (isEvent) com.example.domain.reminders.QuickAddType.EVENT else com.example.domain.reminders.QuickAddType.REMINDER,
    val category: String = "Essential",
    val timeOfDayPreference: String = "ANY",
    val placeTrigger: String = "NONE",
    val isHighPriority: Boolean = false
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

    private fun Map<String, Any?>.int(key: String): Int? = when (val v = this[key]) {
        is Number -> v.toInt()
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

    /** True when most of [phrase]'s words were actually typed, so the model didn't invent it. */
    internal fun grounded(phrase: String, input: String): Boolean {
        val typed = WORD.findAll(input.lowercase()).map { it.value }.toSet()
        val words = WORD.findAll(phrase.lowercase()).map { it.value }.filter { it.length > 1 }.toList()
        if (words.isEmpty()) return false
        return words.count { it in typed } * 2 >= words.size
    }

    /** [title] without the place the model found, so "Coffee at Blue Bottle" reads "Coffee". */
    internal fun withoutPlace(title: String, place: String): String = title
        .replace(Regex("(?i)(?<![\\p{L}\\d])(?:(?:at|in)\\s+|@\\s*)?(?:the\\s+)?" + Regex.escape(place) + "(?![\\p{L}\\d])"), " ")
        .replace(Regex("\\s+"), " ").trim(' ', ',', '-')
        .ifBlank { title }

    /**
     * Merges the model's reading of [input] with [QuickAddClassifier]'s. The rules win on anything
     * they recognised (they are exact); the model only fills gaps: a date, whether this is a
     * calendar block, its length, the place, how to get there and a repeat.
     */
    fun parseSmartAdd(output: String, input: String, now: LocalDateTime): SmartAddProposal? {
        val obj = parseObject(output) ?: return null
        val base = com.example.domain.reminders.QuickAddClassifier.classify(input, now)
        if (base.title.isBlank()) return null

        // Dates: the rules' reading if they had one; otherwise the model's, within the next year.
        var dueAt = base.dueAt
        var allDay = base.isAllDay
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

        var repeat = base.repeatRule
        var repeatDetail = base.repeatDetail
        if (repeat == Repeat.NONE) {
            when (obj.str("repeat")?.lowercase()) {
                "daily" -> repeat = Repeat.DAILY
                "monthly" -> repeat = Repeat.MONTHLY
                "yearly" -> repeat = Repeat.YEARLY
                "weekly" -> {
                    repeat = Repeat.WEEKLY
                    val days = (obj["days"] as? List<*>)?.mapNotNull { (it as? Number)?.toInt() }?.filter { it in 1..7 }?.distinct()?.sorted()
                    repeatDetail = days?.joinToString(",").orEmpty()
                }
            }
        }

        // A block on the calendar needs a start time.
        val wantsEvent = obj.str("kind")?.lowercase() == "event" && dueAt != null && !allDay
        val type = when {
            base.typeIsExplicit -> base.type
            wantsEvent -> com.example.domain.reminders.QuickAddType.EVENT
            else -> base.type
        }
        val duration = base.durationMinutes ?: obj.int("duration")?.takeIf { it in 5..720 } ?: 60

        val modelPlace = if (base.place != null) null else obj.str("place")?.take(100)?.takeIf { grounded(it, input) }
        val title = modelPlace?.let { withoutPlace(base.title, it) } ?: base.title

        val mode = if (base.travelMode != "DRIVING") base.travelMode else when (obj.str("mode")?.lowercase()) {
            "walk", "walking" -> "WALKING"
            "cycle", "cycling", "bike" -> "CYCLING"
            else -> "DRIVING"
        }

        return SmartAddProposal(
            isEvent = type == com.example.domain.reminders.QuickAddType.EVENT,
            title = title,
            dueAt = dueAt,
            isAllDay = allDay,
            durationMinutes = duration,
            place = base.place ?: modelPlace,
            travelMode = mode,
            repeatRule = repeat,
            repeatDetail = repeatDetail,
            type = type,
            category = base.category,
            timeOfDayPreference = base.timeOfDayPreference,
            placeTrigger = base.placeTrigger,
            isHighPriority = base.isHighPriority
        )
    }

    /** `{"plan":[{"id":3,"start":"09:30"}, ...]}` → slots, skipping malformed entries. */
    fun parsePlan(output: String): List<PlanSlot>? {
        val obj = parseObject(output) ?: return null
        val items = obj["plan"] as? List<*> ?: return null
        return items.mapNotNull { item ->
            val m = item as? Map<*, *> ?: return@mapNotNull null
            val id = (m["id"] as? Number)?.toLong() ?: (m["id"] as? String)?.toLongOrNull() ?: return@mapNotNull null
            val start = parseTime(m["start"] as? String) ?: return@mapNotNull null
            PlanSlot(id, start.hour * 60 + start.minute)
        }
    }
}
