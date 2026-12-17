package com.example.domain.engine

import com.example.data.local.CalendarSubscriptionDao
import com.example.data.local.CalendarSubscriptionEntity
import com.example.data.local.TaskBlockDao
import com.example.data.local.TaskBlockEntity
import java.text.SimpleDateFormat
import java.util.Locale

/**
 * Keeps connected calendars reconciled with the local schedule.
 *
 * Two kinds of calendar arrive here and are treated identically once fetched: one the phone
 * already syncs (read through [DeviceCalendarReader]) and one subscribed by .ics URL. Both produce
 * the same event shape, so there is a single reconciliation path rather than two.
 *
 * A re-sync is not a re-import: events are matched to the rows they previously produced by their
 * UID, so running it twice never duplicates a block. Edits made on the calendar's side (moved,
 * renamed, cancelled) flow in; work the user did on this side (completing a block, pinning it,
 * logging real minutes against it) is preserved on top.
 */
class CalendarSyncService(
    private val taskDao: TaskBlockDao,
    private val subscriptionDao: CalendarSubscriptionDao,
    /**
     * Reads one of the phone's own calendars over a time window. Injectable so tests need no
     * ContentProvider. Defaults to failing, so a service built without a device reader reports
     * device calendars as unreadable rather than crashing.
     */
    private val fetchDeviceCalendar: suspend (Long, Long, Long) -> IcsCalendarImporter.ImportResult =
        { _, _, _ ->
            IcsCalendarImporter.ImportResult.Failure("No calendar access on this device.")
        },
    /**
     * Injectable so tests can drive reconciliation off a fixed feed instead of the network. Kept
     * last so the common test form -- a trailing lambda supplying the feed -- still reads well.
     */
    private val fetchFeed: (suspend (String) -> IcsCalendarImporter.ImportResult)? =
        null
) {

    data class SyncOutcome(
        val label: String,
        val added: Int = 0,
        val updated: Int = 0,
        val removed: Int = 0,
        val errorMessage: String? = null
    ) {
        val isSuccess: Boolean get() = errorMessage == null
        val changeCount: Int get() = added + updated + removed
    }

    /**
     * Adds a feed if it isn't already subscribed, then syncs it. Returns the outcome of that first
     * sync. A URL that fails to load is still stored, with the error recorded, so the user can see
     * it in the hub and retry rather than having to paste the link again.
     */
    suspend fun subscribeAndSync(rawUrl: String, label: String?): SyncOutcome {
        val url = rawUrl.trim()
        val existing = subscriptionDao.findByUrl(url)
        val subscription = existing ?: CalendarSubscriptionEntity(
            url = url,
            label = label?.takeIf { it.isNotBlank() } ?: deriveLabel(url),
            sourceType = CalendarSubscriptionEntity.SOURCE_ICS
        )
        val id = if (existing != null) existing.id else subscriptionDao.upsert(subscription)
        return syncOne(subscription.copy(id = id))
    }

    /**
     * Connects one of the phone's own calendars and pulls it in. Connecting the same calendar
     * twice reuses the existing subscription rather than making a duplicate.
     */
    suspend fun connectDeviceCalendarAndSync(
        deviceCalendarId: Long,
        label: String,
        accountName: String
    ): SyncOutcome {
        val existing = subscriptionDao.findByDeviceCalendarId(deviceCalendarId)
        val subscription = existing ?: CalendarSubscriptionEntity(
            url = "",
            label = label.ifBlank { "Calendar" },
            sourceType = CalendarSubscriptionEntity.SOURCE_DEVICE,
            deviceCalendarId = deviceCalendarId,
            accountName = accountName
        )
        val id = if (existing != null) existing.id else subscriptionDao.upsert(subscription)
        return syncOne(subscription.copy(id = id))
    }

    /** Syncs every enabled subscription. */
    suspend fun syncAll(): List<SyncOutcome> =
        subscriptionDao.getAll().filter { it.isEnabled }.map { syncOne(it) }

    /** Removes a subscription and every block it created. */
    suspend fun unsubscribe(subscriptionId: Long) {
        subscriptionDao.calendarWrite {
            generations.remove(subscriptionId)
            taskDao.deleteTasksForSubscription(subscriptionId)
            subscriptionDao.deleteById(subscriptionId)
        }
    }

    suspend fun setEnabled(subscription: CalendarSubscriptionEntity, enabled: Boolean) {
        val id = subscription.id
        var refresh: CalendarSubscriptionEntity? = null
        subscriptionDao.calendarWrite {
            val current = subscriptionDao.subscriptionById(id) ?: return@calendarWrite
            generations.remove(id)
            subscriptionDao.updateEnabled(id, enabled)
            if (enabled) refresh = current.copy(isEnabled = true)
            else taskDao.deleteTasksForSubscription(id)
        }
        refresh?.let { syncOne(it) }
    }

    suspend fun syncOne(subscription: CalendarSubscriptionEntity): SyncOutcome {
        val id = subscription.id
        val generation = generations.getOrPut(id) { Any() }
        val now = System.currentTimeMillis()
        val windowStartMillis = now - PAST_WINDOW_MILLIS
        val windowEndMillis = now + FUTURE_WINDOW_MILLIS
        val fetched = if (subscription.sourceType == CalendarSubscriptionEntity.SOURCE_DEVICE) {
            fetchDeviceCalendar(subscription.deviceCalendarId, windowStartMillis, windowEndMillis)
        } else {
            fetchFeed?.invoke(subscription.url)
                ?: IcsCalendarImporter.fetchAndParse(subscription.url, windowStartMillis, windowEndMillis)
        }
        val incoming = (fetched as? IcsCalendarImporter.ImportResult.Success)?.let {
            IcsCalendarImporter.toTaskBlocks(it.events, windowStartMillis, windowEndMillis)
                .map { row -> row.copy(calendarSubscriptionId = id) }
        }
        val error = (fetched as? IcsCalendarImporter.ImportResult.Failure)?.message
        var outcome = SyncOutcome(subscription.label)
        subscriptionDao.calendarWrite {
            val current = subscriptionDao.subscriptionById(id) ?: return@calendarWrite
            if (generations[id] !== generation || !current.isEnabled || current.url != subscription.url ||
                current.sourceType != subscription.sourceType || current.deviceCalendarId != subscription.deviceCalendarId
            ) return@calendarWrite
            outcome = if (incoming == null) SyncOutcome(current.label, errorMessage = error)
                else reconcile(current, incoming, windowStartMillis, windowEndMillis)
            subscriptionDao.updateSyncStatus(id, now, error.orEmpty(), incoming?.size)
        }
        return outcome
    }

    /**
     * Three-way merge between what the feed now says, what we imported from it last time, and what
     * the user has since done to those blocks.
     */
    private suspend fun reconcile(
        subscription: CalendarSubscriptionEntity,
        incoming: List<TaskBlockEntity>,
        windowStart: Long,
        windowEnd: Long
    ): SyncOutcome {
        val existing = taskDao.getTasksForSubscription(subscription.id)
        val existingByUid = existing.associateBy { it.externalUid }
        // A feed can legitimately repeat a UID (recurrence overrides); the date keeps them distinct.
        val seenUids = mutableSetOf<String>()

        var added = 0
        var updated = 0
        val toWrite = mutableListOf<TaskBlockEntity>()

        val incomingIds = incoming.mapTo(hashSetOf()) { it.externalUid }
        for (event in incoming) {
            seenUids += event.externalUid
            val previous = existingByUid[event.externalUid] ?: run {
                // Match the original slot even if a RECURRENCE-ID override moved the meeting.
                val base = event.externalUid.substringBeforeLast('#')
                val millis = event.externalUid.substringAfterLast('#', "").toLongOrNull()
                if (millis == null || base in incomingIds || base in seenUids) null
                else {
                    val slot = java.time.Instant.ofEpochMilli(millis).atZone(java.time.ZoneId.systemDefault())
                    existingByUid[base]?.takeIf {
                        it.dateString == slot.toLocalDate().toString() &&
                            it.startTimeMinutes == slot.hour * 60 + slot.minute
                    }?.also { seenUids += base }
                }
            }
            if (previous == null) {
                toWrite += event.copy(isBacklog = false)
                added++
                continue
            }
            // Carry the calendar's authoritative fields onto the row, keeping everything the user owns.
            val samePlace = previous.location == event.location
            val merged = previous.copy(
                externalUid = event.externalUid,
                isBacklog = false,
                title = event.title,
                description = event.description,
                dateString = event.dateString,
                startTimeMinutes = event.startTimeMinutes,
                durationMinutes = event.durationMinutes,
                location = event.location,
                latitude = previous.latitude.takeIf { samePlace },
                longitude = previous.longitude.takeIf { samePlace },
                formattedAddress = previous.formattedAddress.takeIf { samePlace }
            )
            if (merged != previous) {
                toWrite += merged
                updated++
            }
        }

        // Events deleted upstream should disappear here too -- but only inside the window we just
        // fetched (rows outside it simply weren't in this response), and never if the user already
        // completed the block, which would erase real history.
        val stale = existing.filter { row ->
            row.externalUid !in seenUids &&
                !row.isCompleted &&
                dateWithinWindow(row.dateString, windowStart, windowEnd)
        }

        // Older wrap-ups also hid completed history and events outside this fetch window.
        val handledIds = stale.mapTo(hashSetOf()) { it.id }
        toWrite.mapTo(handledIds) { it.id }
        for (row in existing) {
            if (row.isBacklog && row.id !in handledIds) {
                toWrite += row.copy(isBacklog = false)
                updated++
            }
        }

        if (toWrite.isNotEmpty()) taskDao.insertTasks(toWrite)
        for (row in stale) taskDao.deleteTask(row)

        return SyncOutcome(subscription.label, added = added, updated = updated, removed = stale.size)
    }

    private fun dateWithinWindow(dateString: String, windowStart: Long, windowEnd: Long): Boolean {
        val parsed = runCatching { DATE_FORMAT.parse(dateString)?.time }.getOrNull() ?: return false
        return parsed in windowStart..windowEnd
    }

    /** Turns a feed URL into something readable, e.g. "calendar.google.com". */
    private fun deriveLabel(url: String): String {
        val host = url.substringAfter("://", "").substringBefore("/")
        return host.ifBlank { "Calendar" }
    }

    companion object {
        private const val PAST_WINDOW_MILLIS = 7L * 24 * 60 * 60 * 1000    // last week
        private const val FUTURE_WINDOW_MILLIS = 60L * 24 * 60 * 60 * 1000 // next two months
        // Invalidate outstanding requests even across a rapid disable/re-enable.
        private val generations = java.util.concurrent.ConcurrentHashMap<Long, Any>()
        private val DATE_FORMAT = SimpleDateFormat("yyyy-MM-dd", Locale.US)
    }
}
