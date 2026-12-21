package com.example.domain.engine

import com.example.data.local.TaskBlockEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.text.SimpleDateFormat
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.YearMonth
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.time.format.ResolverStyle
import java.time.temporal.TemporalAdjusters
import java.util.Calendar
import java.util.Locale
import java.util.concurrent.TimeUnit

/**
 * Universal calendar import via the iCalendar (.ics / RFC 5545) format -- the one schedule
 * format every real calendar app can export or publish a subscription link for (Google
 * Calendar's "Secret address in iCal format", Outlook's "Publish a calendar" link, Apple
 * Calendar's public share link, Notion Calendar, Fastmail, etc). No OAuth, no per-provider
 * API, no account login -- just a plain HTTPS GET of a text feed, so it stays inside the
 * app's offline-first / zero-auth constraints (the fetch itself needs connectivity, same as
 * the OpenStreetMap geocoder already does; everything after that is stored locally).
 */
object IcsCalendarImporter {

    data class IcsEvent(
        val uid: String,
        val summary: String,
        val description: String,
        val location: String,
        val startMillis: Long,
        val endMillis: Long,
        val isAllDay: Boolean
    )

    sealed class ImportResult {
        data class Success(val events: List<IcsEvent>) : ImportResult()
        data class Failure(val message: String) : ImportResult()
    }

    private val client = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .build()

    /** Fetches the given .ics URL (plain HTTPS GET, no auth headers) and parses its VEVENTs. */
    suspend fun fetchAndParse(url: String): ImportResult = withContext(Dispatchers.IO) {
        val normalizedUrl = normalizeUrl(url.trim())
        if (normalizedUrl == null) {
            return@withContext ImportResult.Failure("That doesn't look like a calendar link. Paste the .ics / \"secret address in iCal format\" URL from your calendar app.")
        }
        try {
            val request = Request.Builder().url(normalizedUrl).header("User-Agent", "Timely-Android/1.0").build()
            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    return@withContext ImportResult.Failure("Calendar server returned ${response.code}. Check the link is still valid and publicly shared.")
                }
                val body = response.body?.string().orEmpty()
                if (body.isBlank() || !body.contains("BEGIN:VCALENDAR")) {
                    return@withContext ImportResult.Failure("That link didn't return a valid .ics calendar feed.")
                }
                val events = parseIcs(body)
                ImportResult.Success(events)
            }
        } catch (e: Exception) {
            ImportResult.Failure("Couldn't reach that calendar (${e.message ?: "network error"}). Check your connection and the link.")
        }
    }

    /** Some providers give you a webcal:// link -- that's just https:// with a different scheme label. */
    private fun normalizeUrl(raw: String): String? {
        if (raw.isBlank()) return null
        val withScheme = when {
            raw.startsWith("webcal://") -> "https://" + raw.removePrefix("webcal://")
            raw.startsWith("http://") || raw.startsWith("https://") -> raw
            else -> return null
        }
        return withScheme
    }

    private const val DAY_MILLIS = 24 * 60 * 60 * 1000L

    /** How far back and ahead recurring events are expanded, and what calendar sync asks for. */
    const val PAST_WINDOW_MILLIS = 7 * DAY_MILLIS
    const val FUTURE_WINDOW_MILLIS = 60 * DAY_MILLIS

    /** One content line: `NAME;PARAM=x;PARAM="y":VALUE`. */
    private data class Property(val name: String, val params: Map<String, String>, val value: String)

    /**
     * Minimal RFC 5545 parser: unfolds continuation lines, reads the VEVENT blocks, then expands
     * recurring ones. Single events are all returned; recurring events only contribute the
     * occurrences that start between [windowStartMillis] and [windowEndMillis]. Cancelled events and
     * events whose start can't be read are left out. `RANGE=THISANDFUTURE` overrides are not
     * supported (they change only the named occurrence).
     *
     * A single event keeps its UID; each occurrence of a series gets `uid:originalStartMillis`, so a
     * moved occurrence still matches the row it made last time.
     */
    fun parseIcs(
        rawText: String,
        windowStartMillis: Long = System.currentTimeMillis() - PAST_WINDOW_MILLIS - DAY_MILLIS,
        windowEndMillis: Long = System.currentTimeMillis() + FUTURE_WINDOW_MILLIS + DAY_MILLIS
    ): List<IcsEvent> {
        val components = mutableListOf<List<Property>>()
        var current: MutableList<Property>? = null
        var nested = 0 // VALARM and friends inside an event: their properties are not the event's
        for (line in unfoldLines(rawText)) {
            val property = parseProperty(line) ?: continue
            when {
                property.name == "BEGIN" && property.value.equals("VEVENT", ignoreCase = true) -> {
                    current = mutableListOf()
                    nested = 0
                }
                current == null -> Unit // VCALENDAR / VTIMEZONE properties
                property.name == "BEGIN" -> nested++
                property.name == "END" && property.value.equals("VEVENT", ignoreCase = true) -> {
                    components.add(current)
                    current = null
                }
                property.name == "END" -> nested--
                nested == 0 -> current.add(property)
            }
        }

        val events = mutableListOf<IcsEvent>()
        components.groupBy { it.text("UID") }.forEach { (uid, group) ->
            val (overrides, masters) = group.partition { it.first("RECURRENCE-ID") != null }
            val overridden = overrides.mapNotNull { o -> o.first("RECURRENCE-ID")?.let { parseTime(it) }?.millis }.toSet()
            var recurring = false

            for (master in masters) {
                val start = master.first("DTSTART")?.let { parseTime(it) } ?: continue
                if (master.isCancelled()) continue
                val rule = master.first("RRULE")?.value
                if (rule == null) {
                    events.add(toEvent(master, uid, start, start.millis))
                    continue
                }
                recurring = true
                val excluded = master.filter { it.name == "EXDATE" }
                    .flatMap { p -> p.value.split(",").mapNotNull { parseTime(p.copy(value = it)) } }
                    .map { it.millis }.toSet()
                val length = endMillis(master, start) - start.millis
                for (occurrence in expand(start, rule, windowStartMillis, windowEndMillis)) {
                    val millis = occurrence.atZone(start.zone).toInstant().toEpochMilli()
                    if (millis in excluded || millis in overridden) continue
                    val base = toEvent(master, uid, start, millis)
                    events.add(base.copy(uid = "${base.uid}:$millis", startMillis = millis, endMillis = millis + length))
                }
            }

            for (override in overrides) {
                val original = override.first("RECURRENCE-ID")?.let { parseTime(it) } ?: continue
                val start = override.first("DTSTART")?.let { parseTime(it) } ?: original
                if (override.isCancelled()) continue
                if (recurring || masters.isEmpty()) {
                    val base = toEvent(override, uid, start, start.millis)
                    events.add(base.copy(uid = "${uid.ifBlank { base.summary }}:${original.millis}"))
                }
            }
        }
        return events
    }

    private fun List<Property>.first(name: String): Property? = firstOrNull { it.name == name }

    private fun List<Property>.text(name: String): String = first(name)?.let { unescapeText(it.value) }.orEmpty()

    private fun List<Property>.isCancelled(): Boolean =
        first("STATUS")?.value?.trim().equals("CANCELLED", ignoreCase = true)

    private fun toEvent(component: List<Property>, uid: String, start: IcsTime, startMillis: Long): IcsEvent {
        val summary = component.text("SUMMARY")
        return IcsEvent(
            uid = uid.ifBlank { "${summary}_${start.millis}" },
            summary = summary.ifBlank { "Untitled event" },
            description = component.text("DESCRIPTION"),
            location = component.text("LOCATION"),
            startMillis = startMillis,
            endMillis = endMillis(component, start),
            isAllDay = start.isDate
        )
    }

    private fun endMillis(component: List<Property>, start: IcsTime): Long {
        val fromEnd = component.first("DTEND")?.let { parseTime(it) }?.millis
        val fromDuration = component.first("DURATION")?.let { parseDuration(it.value) }?.let { start.millis + it }
        return (fromEnd ?: fromDuration)?.takeIf { it > start.millis }
            ?: (start.millis + if (start.isDate) DAY_MILLIS else 60 * 60 * 1000L)
    }

    private fun parseProperty(line: String): Property? {
        var quoted = false
        var colon = -1
        val breaks = mutableListOf<Int>()
        for ((i, c) in line.withIndex()) {
            if (c == '"') quoted = !quoted
            if (quoted) continue
            if (c == ';') breaks.add(i)
            if (c == ':') {
                colon = i
                break
            }
        }
        if (colon < 0) return null
        val cuts = listOf(-1) + breaks + colon
        val parts = (0 until cuts.size - 1).map { line.substring(cuts[it] + 1, cuts[it + 1]) }
        val params = parts.drop(1).associate {
            it.substringBefore('=').uppercase(Locale.US) to it.substringAfter('=', "").trim('"')
        }
        return Property(parts.first().trim().uppercase(Locale.US), params, line.substring(colon + 1))
    }

    /** RFC 5545 line folding: a line starting with a space/tab is a continuation of the previous line. */
    private fun unfoldLines(rawText: String): List<String> {
        val rawLines = rawText.replace("\r\n", "\n").split("\n")
        val result = mutableListOf<String>()
        for (line in rawLines) {
            if ((line.startsWith(" ") || line.startsWith("\t")) && result.isNotEmpty()) {
                result[result.lastIndex] = result.last() + line.substring(1)
            } else if (line.isNotBlank()) {
                result.add(line)
            }
        }
        return result
    }

    private val ESCAPE = Regex("""\\(.)""")

    private fun unescapeText(value: String): String =
        ESCAPE.replace(value.trim()) { match ->
            val c = match.groupValues[1]
            if (c == "n" || c == "N") " " else c
        }

    private data class IcsTime(val local: LocalDateTime, val zone: ZoneId, val isDate: Boolean) {
        val millis: Long get() = local.atZone(zone).toInstant().toEpochMilli()
    }

    private val DATE = DateTimeFormatter.ofPattern("uuuuMMdd").withResolverStyle(ResolverStyle.STRICT)
    private val DATE_TIME = DateTimeFormatter.ofPattern("uuuuMMdd'T'HHmmss").withResolverStyle(ResolverStyle.STRICT)

    /**
     * Reads a date (all-day), UTC, zoned (`TZID=`) or floating value. Floating times and zones we
     * can't identify are taken as the device's. Returns null when the value isn't a date at all.
     */
    private fun parseTime(property: Property): IcsTime? {
        val value = property.value.trim()
        return runCatching {
            when {
                value.length == 8 -> IcsTime(LocalDate.parse(value, DATE).atStartOfDay(), ZoneId.systemDefault(), true)
                value.endsWith("Z") -> IcsTime(LocalDateTime.parse(value.dropLast(1), DATE_TIME), ZoneOffset.UTC, false)
                else -> IcsTime(LocalDateTime.parse(value, DATE_TIME), zoneFor(property.params["TZID"]), false)
            }
        }.getOrNull()
    }

    /** Outlook names zones the Windows way; these cover the common ones. */
    private val WINDOWS_ZONES = mapOf(
        "Hawaiian Standard Time" to "Pacific/Honolulu",
        "Alaskan Standard Time" to "America/Anchorage",
        "Pacific Standard Time" to "America/Los_Angeles",
        "US Mountain Standard Time" to "America/Phoenix",
        "Mountain Standard Time" to "America/Denver",
        "Central Standard Time" to "America/Chicago",
        "Eastern Standard Time" to "America/New_York",
        "Atlantic Standard Time" to "America/Halifax",
        "E. South America Standard Time" to "America/Sao_Paulo",
        "GMT Standard Time" to "Europe/London",
        "W. Europe Standard Time" to "Europe/Berlin",
        "Romance Standard Time" to "Europe/Paris",
        "Central Europe Standard Time" to "Europe/Budapest",
        "Central European Standard Time" to "Europe/Warsaw",
        "GTB Standard Time" to "Europe/Athens",
        "FLE Standard Time" to "Europe/Helsinki",
        "South Africa Standard Time" to "Africa/Johannesburg",
        "Israel Standard Time" to "Asia/Jerusalem",
        "Russian Standard Time" to "Europe/Moscow",
        "Arabian Standard Time" to "Asia/Dubai",
        "India Standard Time" to "Asia/Kolkata",
        "China Standard Time" to "Asia/Shanghai",
        "Singapore Standard Time" to "Asia/Singapore",
        "Tokyo Standard Time" to "Asia/Tokyo",
        "AUS Eastern Standard Time" to "Australia/Sydney",
        "New Zealand Standard Time" to "Pacific/Auckland"
    )

    private fun zoneFor(tzid: String?): ZoneId {
        if (tzid.isNullOrBlank()) return ZoneId.systemDefault()
        // Some exporters prefix a path, e.g. "/mozilla.org/.../America/New_York".
        val segments = tzid.split("/").filter { it.isNotBlank() }
        val candidates = listOfNotNull(
            tzid,
            WINDOWS_ZONES[tzid],
            segments.takeLast(3).joinToString("/").takeIf { segments.size > 3 },
            segments.takeLast(2).joinToString("/").takeIf { segments.size > 2 }
        )
        return candidates.firstNotNullOfOrNull { runCatching { ZoneId.of(it) }.getOrNull() }
            ?: ZoneId.systemDefault()
    }

    private val DURATION = Regex("""\+?P(?:(\d+)W)?(?:(\d+)D)?(?:T(?:(\d+)H)?(?:(\d+)M)?(?:(\d+)S)?)?""")

    private fun parseDuration(value: String): Long? {
        val match = DURATION.matchEntire(value.trim()) ?: return null
        val (weeks, days, hours, minutes, seconds) = match.destructured
        fun n(text: String) = text.toLongOrNull() ?: 0L
        val total = ((n(weeks) * 7 + n(days)) * 24 * 3600 + n(hours) * 3600 + n(minutes) * 60 + n(seconds)) * 1000
        return total.takeIf { it > 0 }
    }

    private val WEEKDAYS = listOf("MO", "TU", "WE", "TH", "FR", "SA", "SU")
    private val BY_DAY = Regex("""([+-]?\d+)?(MO|TU|WE|TH|FR|SA|SU)""")
    private const val MAX_PERIODS = 40_000

    /** One BYDAY entry: every [day] when [ordinal] is 0, else the nth (negative: from the end). */
    private data class ByDay(val ordinal: Int, val day: DayOfWeek)

    /**
     * Occurrence start times (in the event's own wall clock, so a 9:00 meeting stays 9:00 across a
     * clock change) that fall inside the window. Handles DAILY, WEEKLY, MONTHLY and YEARLY with
     * INTERVAL, COUNT, UNTIL, BYDAY, BYMONTHDAY, BYMONTH, BYSETPOS and WKST; any other frequency
     * yields just the first occurrence.
     */
    private fun expand(start: IcsTime, rrule: String, from: Long, to: Long): List<LocalDateTime> {
        val parts = rrule.trim().split(";").associate {
            it.substringBefore('=').uppercase(Locale.US) to it.substringAfter('=', "").uppercase(Locale.US)
        }
        val first = start.local
        fun millisOf(t: LocalDateTime) = t.atZone(start.zone).toInstant().toEpochMilli()

        val frequency = parts["FREQ"]
        if (frequency !in setOf("DAILY", "WEEKLY", "MONTHLY", "YEARLY")) {
            return listOf(first).filter { millisOf(it) in from..to }
        }
        val interval = parts["INTERVAL"]?.toLongOrNull()?.coerceAtLeast(1) ?: 1
        val count = parts["COUNT"]?.toIntOrNull()
        val until: Long? = parts["UNTIL"]?.let { text ->
            val time = parseTime(Property("UNTIL", emptyMap(), text))
            when {
                time == null -> null
                time.isDate -> millisOf(time.local.plusDays(1)) - 1
                text.endsWith("Z") -> time.millis
                else -> millisOf(time.local)
            }
        }
        val byDay = parts["BYDAY"]?.split(",")?.mapNotNull { entry ->
            BY_DAY.matchEntire(entry)?.let {
                ByDay(it.groupValues[1].toIntOrNull() ?: 0, DayOfWeek.of(WEEKDAYS.indexOf(it.groupValues[2]) + 1))
            }
        }.orEmpty()
        val byMonthDay = parts["BYMONTHDAY"]?.split(",")?.mapNotNull { it.toIntOrNull() }.orEmpty()
        val byMonth = parts["BYMONTH"]?.split(",")?.mapNotNull { it.toIntOrNull() }.orEmpty()
        val bySetPos = parts["BYSETPOS"]?.split(",")?.mapNotNull { it.toIntOrNull() }.orEmpty()
        val weekStart = DayOfWeek.of(WEEKDAYS.indexOf(parts["WKST"]).coerceAtLeast(0) + 1)

        fun daysOfMonth(month: YearMonth): List<LocalDate> {
            val all = (1..month.lengthOfMonth()).map { month.atDay(it) }
            val named = all.filter { day ->
                byDay.isEmpty() || byDay.any { rule ->
                    day.dayOfWeek == rule.day && (
                        rule.ordinal == 0 ||
                            (rule.ordinal > 0 && (day.dayOfMonth - 1) / 7 + 1 == rule.ordinal) ||
                            (rule.ordinal < 0 && (month.lengthOfMonth() - day.dayOfMonth) / 7 + 1 == -rule.ordinal)
                        )
                }
            }
            return when {
                byMonthDay.isNotEmpty() -> named.filter { day ->
                    byMonthDay.any { it == day.dayOfMonth || it == day.dayOfMonth - month.lengthOfMonth() - 1 }
                }
                byDay.isNotEmpty() -> named
                else -> all.filter { it.dayOfMonth == first.dayOfMonth } // none in short months
            }
        }

        fun datesIn(period: Long): List<LocalDate> {
            val base = first.toLocalDate()
            return when (frequency) {
                "DAILY" -> listOf(base.plusDays(period * interval)).filter { day ->
                    (byDay.isEmpty() || byDay.any { it.day == day.dayOfWeek }) &&
                        (byMonth.isEmpty() || day.monthValue in byMonth)
                }
                "WEEKLY" -> {
                    val monday = base.with(TemporalAdjusters.previousOrSame(weekStart)).plusWeeks(period * interval)
                    val days = byDay.map { it.day }.ifEmpty { listOf(base.dayOfWeek) }
                    (0L..6L).map { monday.plusDays(it) }.filter { it.dayOfWeek in days }
                }
                "MONTHLY" -> {
                    val month = YearMonth.from(base).plusMonths(period * interval)
                    if (byMonth.isNotEmpty() && month.monthValue !in byMonth) emptyList() else daysOfMonth(month)
                }
                else -> {
                    val year = base.year + (period * interval).toInt()
                    byMonth.ifEmpty { listOf(base.monthValue) }.sorted().flatMap { daysOfMonth(YearMonth.of(year, it)) }
                }
            }
        }

        val result = mutableListOf<LocalDateTime>()
        var produced = 0
        // DTSTART is always the first occurrence, whether or not the rule would pick it.
        fun emit(time: LocalDateTime): Boolean {
            val millis = millisOf(time)
            if (millis > to || (until != null && millis > until) || (count != null && produced >= count)) return false
            produced++
            if (millis >= from) result.add(time)
            return true
        }
        if (!emit(first)) return result
        for (period in 0L until MAX_PERIODS) {
            var dates = datesIn(period)
            if (bySetPos.isNotEmpty()) {
                dates = bySetPos.mapNotNull { dates.getOrNull(if (it > 0) it - 1 else dates.size + it) }.distinct().sorted()
            }
            for (date in dates) {
                val time = date.atTime(first.toLocalTime())
                if (time > first && !emit(time)) return result
            }
            // A rule that matches nothing must still stop once it has walked past the window.
            val past = first.toLocalDate().let {
                when (frequency) {
                    "DAILY" -> it.plusDays(period * interval)
                    "WEEKLY" -> it.plusWeeks(period * interval)
                    "MONTHLY" -> it.plusMonths(period * interval)
                    else -> it.plusYears(period * interval)
                }
            }
            if (millisOf(past.atStartOfDay()) > to) break
        }
        return result
    }

    /**
     * Converts parsed events within [fromMillis, toMillis) into [TaskBlockEntity] rows ready to
     * insert. Multi-day / all-day events are placed on their start date at the top of the day.
     */
    fun toTaskBlocks(events: List<IcsEvent>, fromMillis: Long, toMillis: Long): List<TaskBlockEntity> {
        val dateFmt = SimpleDateFormat("yyyy-MM-dd", Locale.US)
        return events
            .filter { it.startMillis in fromMillis until toMillis }
            .map { event ->
                val cal = Calendar.getInstance().apply { timeInMillis = event.startMillis }
                val dateString = dateFmt.format(cal.time)
                val startTimeMinutes = if (event.isAllDay) 0 else cal.get(Calendar.HOUR_OF_DAY) * 60 + cal.get(Calendar.MINUTE)
                val durationMinutes = if (event.isAllDay) {
                    1440
                } else {
                    ((event.endMillis - event.startMillis) / 60000L).toInt().coerceIn(5, 1440)
                }
                TaskBlockEntity(
                    title = event.summary,
                    description = event.description,
                    category = "Work",
                    dateString = dateString,
                    startTimeMinutes = startTimeMinutes,
                    durationMinutes = durationMinutes,
                    location = event.location,
                    calendarSource = "ICS_IMPORT",
                    externalUid = event.uid,
                    isMeeting = true,
                    energyLevel = "MEDIUM_COLLAB"
                )
            }
    }
}
