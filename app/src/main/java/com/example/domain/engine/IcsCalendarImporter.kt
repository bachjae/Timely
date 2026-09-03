package com.example.domain.engine

import com.example.data.local.TaskBlockEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale
import java.util.TimeZone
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

    /** Minimal RFC 5545 parser: unfolds continuation lines, then reads VEVENT blocks. */
    fun parseIcs(rawText: String): List<IcsEvent> {
        val unfolded = unfoldLines(rawText)
        val events = mutableListOf<IcsEvent>()

        var inEvent = false
        var uid = ""
        var summary = ""
        var description = ""
        var location = ""
        var dtStart: Long? = null
        var dtEnd: Long? = null
        var allDay = false

        for (line in unfolded) {
            when {
                line.startsWith("BEGIN:VEVENT") -> {
                    inEvent = true
                    uid = ""; summary = ""; description = ""; location = ""; dtStart = null; dtEnd = null; allDay = false
                }
                line.startsWith("END:VEVENT") -> {
                    if (inEvent && dtStart != null) {
                        val end = dtEnd ?: (dtStart + if (allDay) 24 * 60 * 60 * 1000L else 60 * 60 * 1000L)
                        events.add(
                            IcsEvent(
                                uid = uid.ifBlank { "${summary}_$dtStart" },
                                summary = summary.ifBlank { "Untitled event" },
                                description = description,
                                location = location,
                                startMillis = dtStart,
                                endMillis = end,
                                isAllDay = allDay
                            )
                        )
                    }
                    inEvent = false
                }
                !inEvent -> { /* ignore VCALENDAR/VTIMEZONE/etc properties */ }
                line.startsWith("UID:") -> uid = line.removePrefix("UID:").trim()
                line.startsWith("SUMMARY:") -> summary = unescapeText(line.removePrefix("SUMMARY:"))
                line.startsWith("DESCRIPTION:") -> description = unescapeText(line.removePrefix("DESCRIPTION:"))
                line.startsWith("LOCATION:") -> location = unescapeText(line.removePrefix("LOCATION:"))
                line.startsWith("DTSTART") -> {
                    val (millis, isDate) = parseIcsDateTime(line)
                    dtStart = millis
                    allDay = isDate
                }
                line.startsWith("DTEND") -> {
                    dtEnd = parseIcsDateTime(line).first
                }
            }
        }
        return events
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
     * Parses a `DTSTART[;params]:VALUE` / `DTEND[;params]:VALUE` line.
     * Returns (epochMillis, isDateOnly). Handles floating/UTC datetimes (YYYYMMDDTHHMMSS[Z])
     * and all-day dates (YYYYMMDD) -- ignores explicit TZID offsets (treated as device-local),
     * which is an acceptable approximation for a personal planner import.
     */
    private fun parseIcsDateTime(line: String): Pair<Long, Boolean> {
        val value = line.substringAfter(':').trim()
        return try {
            when {
                value.length == 8 -> { // YYYYMMDD (all-day)
                    val sdf = SimpleDateFormat("yyyyMMdd", Locale.US)
                    sdf.timeZone = TimeZone.getDefault()
                    (sdf.parse(value)?.time ?: System.currentTimeMillis()) to true
                }
                value.endsWith("Z") -> { // UTC datetime
                    val sdf = SimpleDateFormat("yyyyMMdd'T'HHmmss'Z'", Locale.US)
                    sdf.timeZone = TimeZone.getTimeZone("UTC")
                    (sdf.parse(value)?.time ?: System.currentTimeMillis()) to false
                }
                else -> { // floating local datetime
                    val sdf = SimpleDateFormat("yyyyMMdd'T'HHmmss", Locale.US)
                    sdf.timeZone = TimeZone.getDefault()
                    (sdf.parse(value)?.time ?: System.currentTimeMillis()) to false
                }
            }
        } catch (e: Exception) {
            System.currentTimeMillis() to false
        }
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
