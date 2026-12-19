package com.example.domain.engine

import java.time.Instant
import java.time.ZoneId
import java.time.ZoneOffset
import android.Manifest
import android.content.ContentUris
import android.content.Context
import android.content.pm.PackageManager
import android.database.Cursor
import android.provider.CalendarContract
import android.util.Log
import androidx.core.content.ContextCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Reads the calendars already on the phone.
 *
 * Every calendar the user has signed into elsewhere -- Google, Samsung, Outlook, an Exchange work
 * account -- is synced by that app into a shared database on the device. Reading it needs one
 * permission and no account of our own, which is why this is the fast path: the alternative is
 * asking someone to find the secret .ics address of their calendar on a desktop and paste it in.
 *
 * Strictly read-only. Timely never writes to, edits, or deletes anything in the phone's calendar;
 * the app does not hold WRITE_CALENDAR at all, so it could not if it tried.
 */
object DeviceCalendarReader {
    // Android encodes all-day dates at UTC midnight. Keep the raw begin in the UID.
    internal fun localMidnight(millis: Long, zone: ZoneId): Long =
        Instant.ofEpochMilli(millis).atZone(ZoneOffset.UTC).toLocalDate()
            .atStartOfDay(zone).toInstant().toEpochMilli()


    private const val TAG = "DeviceCalendar"

    /** One calendar account the phone already syncs. */
    data class DeviceCalendar(
        val id: Long,
        val displayName: String,
        val accountName: String,
        val ownerAccount: String,
        val colorArgb: Int?
    ) {
        /**
         * Two calendars often share a display name across accounts ("Holidays" on both a personal
         * and a work login), so the account is what tells them apart in a picker.
         */
        val subtitle: String get() = accountName.ifBlank { ownerAccount }
    }

    fun hasPermission(context: Context): Boolean =
        ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CALENDAR) ==
            PackageManager.PERMISSION_GRANTED

    /**
     * Lists the calendars available to import. Returns empty if the permission has not been
     * granted -- the caller asks for it first rather than this throwing.
     */
    suspend fun listCalendars(context: Context): List<DeviceCalendar> = withContext(Dispatchers.IO) {
        if (!hasPermission(context)) return@withContext emptyList()

        val projection = arrayOf(
            CalendarContract.Calendars._ID,
            CalendarContract.Calendars.CALENDAR_DISPLAY_NAME,
            CalendarContract.Calendars.ACCOUNT_NAME,
            CalendarContract.Calendars.OWNER_ACCOUNT,
            CalendarContract.Calendars.CALENDAR_COLOR
        )

        val calendars = mutableListOf<DeviceCalendar>()
        try {
            context.contentResolver.query(
                CalendarContract.Calendars.CONTENT_URI,
                projection,
                null,
                null,
                "${CalendarContract.Calendars.CALENDAR_DISPLAY_NAME} ASC"
            )?.use { cursor ->
                while (cursor.moveToNext()) {
                    calendars.add(
                        DeviceCalendar(
                            id = cursor.getLong(0),
                            displayName = cursor.getStringOrBlank(1).ifBlank { "Calendar" },
                            accountName = cursor.getStringOrBlank(2),
                            ownerAccount = cursor.getStringOrBlank(3),
                            colorArgb = if (cursor.isNull(4)) null else cursor.getInt(4)
                        )
                    )
                }
            }
        } catch (e: Exception) {
            Log.w(TAG, "Could not list device calendars: ${e.message}")
        }
        calendars
    }

    /**
     * Reads the events of one calendar in a time window.
     *
     * Queries `Instances` rather than `Events`, so a weekly stand-up arrives as one entry per
     * week already expanded by the platform. Reading `Events` would return the single recurring
     * master and its RRULE, which Timely would then have to expand itself.
     *
     * The returned events reuse [IcsCalendarImporter.IcsEvent] so that device calendars and .ics
     * feeds converge on one reconciliation path. Each occurrence gets a UID of
     * `device:<eventId>:<startMillis>`, which is stable across syncs and distinct per occurrence.
     */
    suspend fun readEvents(
        context: Context,
        calendarId: Long,
        fromMillis: Long,
        toMillis: Long
    ): IcsCalendarImporter.ImportResult = withContext(Dispatchers.IO) {
        if (!hasPermission(context)) {
            return@withContext IcsCalendarImporter.ImportResult.Failure(
                "Timely doesn't have permission to read your calendars."
            )
        }

        val uri = CalendarContract.Instances.CONTENT_URI.buildUpon()
            .also {
                // Allow for either direction of the all-day date conversion.
                ContentUris.appendId(it, fromMillis.coerceAtLeast(Long.MIN_VALUE + 86400000L) - 86400000L)
                ContentUris.appendId(it, toMillis.coerceAtMost(Long.MAX_VALUE - 86400000L) + 86400000L)
            }
            .build()

        val projection = arrayOf(
            CalendarContract.Instances.EVENT_ID,
            CalendarContract.Instances.TITLE,
            CalendarContract.Instances.DESCRIPTION,
            CalendarContract.Instances.EVENT_LOCATION,
            CalendarContract.Instances.BEGIN,
            CalendarContract.Instances.END,
            CalendarContract.Instances.ALL_DAY,
            CalendarContract.Instances.STATUS
        )

        val events = mutableListOf<IcsCalendarImporter.IcsEvent>()
        try {
            context.contentResolver.query(
                uri,
                projection,
                "${CalendarContract.Instances.CALENDAR_ID} = ?",
                arrayOf(calendarId.toString()),
                "${CalendarContract.Instances.BEGIN} ASC"
            )?.use { cursor ->
                while (cursor.moveToNext()) {
                    val status = if (cursor.isNull(7)) null else cursor.getInt(7)
                    // A cancelled occurrence is still returned by the provider; it should not
                    // appear on the schedule as something to do.
                    if (status == CalendarContract.Instances.STATUS_CANCELED) continue

                    val eventId = cursor.getLong(0)
                    val begin = cursor.getLong(4)
                    val end = cursor.getLong(5)
                    val allDay = !cursor.isNull(6) && cursor.getInt(6) == 1
                    val zone = ZoneId.systemDefault()
                    val start = if (allDay) localMidnight(begin, zone) else begin
                    if (start !in fromMillis until toMillis) continue
                    events.add(
                        IcsCalendarImporter.IcsEvent(
                            uid = "device:$eventId:$begin",
                            summary = cursor.getStringOrBlank(1).ifBlank { "(No title)" },
                            description = cursor.getStringOrBlank(2),
                            location = cursor.getStringOrBlank(3),
                            startMillis = start,
                            endMillis = if (allDay) localMidnight(if (end > begin) end else begin + 86400000L, zone)
                                else if (end > begin) end else begin + 60 * 60 * 1000L,
                            isAllDay = allDay
                        )
                    )
                }
            }
        } catch (e: SecurityException) {
            return@withContext IcsCalendarImporter.ImportResult.Failure(
                "Timely doesn't have permission to read your calendars."
            )
        } catch (e: Exception) {
            Log.w(TAG, "Could not read calendar $calendarId: ${e.message}")
            return@withContext IcsCalendarImporter.ImportResult.Failure(
                "Couldn't read that calendar: ${e.message ?: "unknown error"}"
            )
        }

        IcsCalendarImporter.ImportResult.Success(events)
    }

    private fun Cursor.getStringOrBlank(index: Int): String =
        if (isNull(index)) "" else getString(index).orEmpty()
}
