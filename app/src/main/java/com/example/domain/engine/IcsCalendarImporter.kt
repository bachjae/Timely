package com.example.domain.engine

import com.example.domain.reminders.CategoryClassifier
import com.example.data.local.TaskBlockEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale
import java.time.*
import java.time.format.DateTimeFormatter
import java.time.format.ResolverStyle
import java.time.temporal.ChronoUnit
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
    suspend fun fetchAndParse(url: String, fromMillis: Long, toMillis: Long): ImportResult = withContext(Dispatchers.IO) {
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
                parseFeed(body, fromMillis, toMillis)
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

    internal fun parseFeed(body: String, fromMillis: Long, toMillis: Long): ImportResult {
        val lines = unfoldLines(body.trim().removePrefix("\uFEFF"))
        if (lines.firstOrNull() != "BEGIN:VCALENDAR" || lines.lastOrNull() != "END:VCALENDAR") {
            return ImportResult.Failure("Invalid or incomplete calendar feed.")
        }
        return ImportResult.Success(parseEvents(lines, fromMillis, toMillis))
    }

    fun parseIcs(rawText: String, fromMillis: Long = Long.MIN_VALUE, toMillis: Long = Long.MAX_VALUE) =
        parseEvents(unfoldLines(rawText), fromMillis, toMillis)

    private val timestamp = DateTimeFormatter.ofPattern("uuuuMMdd'T'HHmmss", Locale.US)
        .withResolverStyle(ResolverStyle.STRICT)

    private data class Field(val header: String, val value: String, val zones: CalendarZones) {
        val name = header.substringBefore(';').uppercase()
        val dateOnly get() = value.length == 8

        fun rules(defaultZone: java.time.zone.ZoneRules = ZoneId.systemDefault().rules): java.time.zone.ZoneRules {
            val params = header.split(';').drop(1).associate {
                it.substringBefore('=').uppercase() to it.substringAfter('=').trim('"')
            }
            if ("VALUE" in params) require(params["VALUE"] == if (dateOnly) "DATE" else "DATE-TIME")
            if (dateOnly) return ZoneId.systemDefault().rules
            if (value.endsWith('Z')) return ZoneOffset.UTC.rules
            return params["TZID"]?.let { zones.rules(it) } ?: defaultZone
        }

        fun local(): LocalDateTime = if (dateOnly)
            LocalDate.parse(value, DateTimeFormatter.BASIC_ISO_DATE).atStartOfDay()
        else LocalDateTime.parse(value.removeSuffix("Z"), timestamp)

        fun instant(zone: java.time.zone.ZoneRules = rules()) = local().resolve(zone)
    }

    // getOffset uses the earlier offset at overlaps and the pre-gap offset in gaps, like atZone.
    private fun LocalDateTime.resolve(zone: java.time.zone.ZoneRules) = toInstant(zone.getOffset(this))

    private fun parseEvents(lines: List<String>, from: Long, to: Long): List<IcsEvent> {
        val events = linkedMapOf<String, IcsEvent>()
        val overrides = mutableMapOf<String, IcsEvent?>()
        val zones = CalendarZones(lines)
        val fields = mutableListOf<Field>()
        var depth = 0
        for (line in lines) {
            when {
                line == "BEGIN:VEVENT" -> { fields.clear(); depth = 1 }
                depth == 0 -> continue
                line.startsWith("BEGIN:") -> depth++
                line.startsWith("END:") -> {
                    depth--
                    if (depth == 0 && line == "END:VEVENT") {
                        try {
                            expand(fields, from, to, events, overrides)
                        } catch (_: DateTimeException) {
                            // Invalid dates or unknown zones invalidate only this event.
                        } catch (_: IllegalArgumentException) {
                            // Invalid value type or recurrence parameter.
                        }
                    }
                }
                depth == 1 -> fields += Field(line.substringBefore(':'), line.substringAfter(':').trim(), zones)
            }
        }
        for ((id, replacement) in overrides) {
            if (replacement == null) events.remove(id) else events[id] = replacement
        }
        return events.values.toList()
    }

    private fun expand(
        fields: List<Field>, from: Long, to: Long,
        events: MutableMap<String, IcsEvent>, overrides: MutableMap<String, IcsEvent?>
    ) {
        fun field(name: String) = fields.firstOrNull { it.name == name }
        fun text(name: String) = unescapeText(field(name)?.value.orEmpty())
        val original = field("RECURRENCE-ID")?.instant()?.toEpochMilli()
        val uid = text("UID")
        if (text("STATUS") == "CANCELLED") {
            if (original != null) overrides["$uid#$original"] = null
            return
        }
        val startField = field("DTSTART") ?: return
        val zone = startField.rules()
        val start = startField.local()
        val startInstant = start.resolve(zone)
        val allDay = startField.dateOnly
        val end = field("DTEND")?.instant() ?: if (allDay) start.plusDays(1).resolve(zone) else startInstant.plusSeconds(3600)
        val duration = Duration.between(startInstant, end).toMillis()
        if (duration < 0) return
        val base = uid.ifBlank { "${text("SUMMARY")}_${startInstant.toEpochMilli()}" }
        val event = IcsEvent(base, text("SUMMARY").ifBlank { "Untitled event" }, text("DESCRIPTION"),
            text("LOCATION"), startInstant.toEpochMilli(), end.toEpochMilli(), allDay)
        if (original != null) {
            val id = "$base#$original"
            overrides[id] = event.copy(uid = id).takeIf { it.startMillis in from until to }
            return
        }
        val rule = field("RRULE")?.value?.uppercase()?.split(';')?.associate {
            it.substringBefore('=') to it.substringAfter('=')
        }
        if (rule == null) {
            if (event.startMillis in from until to) events[base] = event
            return
        }
        val excluded = fields.filter { it.name == "EXDATE" }.flatMap { f ->
            f.value.split(',').map { f.copy(value = it.trim()).run { instant(rules(zone)).toEpochMilli() } }
        }.toSet()
        val until = rule["UNTIL"]?.let {
            val limit = Field("", it, startField.zones)
            if (limit.dateOnly) LocalDate.parse(it, DateTimeFormatter.BASIC_ISO_DATE)
                .plusDays(1).atStartOfDay().resolve(zone).minusMillis(1)
            else limit.instant(limit.rules(zone))
        }
        val count = rule["COUNT"]?.toInt() ?: Int.MAX_VALUE
        val interval = rule["INTERVAL"]?.toInt() ?: 1
        require(interval > 0 && count > 0)
        val weekly = rule["FREQ"] == "WEEKLY"
        val days = if (weekly && "BYDAY" in rule) {
            val names = listOf("MO", "TU", "WE", "TH", "FR", "SA", "SU")
            val weekStart = names.indexOf(rule["WKST"]).coerceAtLeast(0)
            val startIndex = (start.dayOfWeek.value - 1 - weekStart + 7) % 7
            rule.getValue("BYDAY").split(',').map {
                val index = names.indexOf(it)
                require(index >= 0)
                (index - weekStart + 7) % 7 - startIndex
            }.distinct().sorted()
        } else listOf(0)
        val span = ChronoUnit.DAYS.between(start.toLocalDate(), field("DTEND")?.local()?.toLocalDate() ?: start.toLocalDate().plusDays(1))
        // Anchor each period to DTSTART so February cannot shift a Jan 31 series.
        // COUNT includes earlier, excluded occurrences. Otherwise seek near the window.
        val unit = when (rule["FREQ"]) {
            "DAILY" -> ChronoUnit.DAYS
            "WEEKLY" -> ChronoUnit.WEEKS
            "MONTHLY" -> ChronoUnit.MONTHS
            "YEARLY" -> ChronoUnit.YEARS
            else -> null
        }
        val lower = Instant.ofEpochMilli(from).let { LocalDateTime.ofInstant(it, zone.getOffset(it)) }
        var period = if (unit != null && "COUNT" !in rule && lower > start) {
            (unit.between(start, lower) / interval - 1).coerceAtLeast(0) * interval
        } else 0L
        var emitted = 0
        while (emitted < count) {
            val anchor = if (unit != null) start.plus(period, unit)
                else if (period == 0L) start else return
            period += interval
            if (anchor.minusDays(7).resolve(zone) >= Instant.ofEpochMilli(to)) return
            if ((unit == ChronoUnit.MONTHS || unit == ChronoUnit.YEARS) && anchor.dayOfMonth != start.dayOfMonth) continue
            for (offset in days) {
                val occurrence = anchor.plusDays(offset.toLong())
                if (occurrence < start) continue
                val instant = occurrence.resolve(zone)
                if (instant >= Instant.ofEpochMilli(to) || (until != null && instant > until) || emitted >= count) return
                val ms = instant.toEpochMilli()
                emitted++
                if (ms < from || ms in excluded) continue
                val id = "$base#$ms"
                val finish = if (allDay) occurrence.plusDays(span).resolve(zone).toEpochMilli() else ms + duration
                events[id] = event.copy(uid = id, startMillis = ms, endMillis = finish)
                // Bound open-ended rules when parsing outside the sync service.
                if (to == Long.MAX_VALUE && emitted >= 1000) return
            }
        }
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

    private fun unescapeText(value: String): String =
        value.trim().replace("\\n", " ").replace("\\,", ",").replace("\\;", ";").replace("\\\\", "\\")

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
                    category = CategoryClassifier.classify(event.summary, event.location),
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
