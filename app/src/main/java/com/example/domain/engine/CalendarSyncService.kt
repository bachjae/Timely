package com.example.domain.engine

import com.example.data.local.CalendarSubscriptionDao
import com.example.data.local.CalendarSubscriptionEntity
import com.example.data.local.TaskBlockDao
import com.example.data.local.TaskBlockEntity
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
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
    /** The "Hide event titles" setting: imported blocks are written as plain "Busy" while true. */
    private val isMaskingEnabled: suspend () -> Boolean = { false },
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
    private val fetchFeed: suspend (String) -> IcsCalendarImporter.ImportResult =
        IcsCalendarImporter::fetchAndParse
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
        // Pasting the link of a switched-off calendar again switches it back on.
        val existing = subscriptionDao.findByUrl(url)?.copy(isEnabled = true)
        val subscription = existing ?: CalendarSubscriptionEntity(
            url = url,
            label = label?.takeIf { it.isNotBlank() } ?: deriveLabel(url),
            sourceType = CalendarSubscriptionEntity.SOURCE_ICS
        )
        val id = subscriptionDao.upsert(subscription).let { inserted -> existing?.id ?: inserted }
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
        val existing = subscriptionDao.findByDeviceCalendarId(deviceCalendarId)?.copy(isEnabled = true)
        val subscription = existing ?: CalendarSubscriptionEntity(
            url = "",
            label = label.ifBlank { "Calendar" },
            sourceType = CalendarSubscriptionEntity.SOURCE_DEVICE,
            deviceCalendarId = deviceCalendarId,
            accountName = accountName
        )
        val id = subscriptionDao.upsert(subscription).let { inserted -> existing?.id ?: inserted }
        return syncOne(subscription.copy(id = id))
    }

    /** Syncs every enabled subscription. */
    suspend fun syncAll(): List<SyncOutcome> =
        subscriptionDao.getAll().filter { it.isEnabled }.map { syncOne(it) }

    /** Removes a subscription and every block it created. */
    suspend fun unsubscribe(subscriptionId: Long) = writeLock.withLock {
        taskDao.deleteTasksForSubscription(subscriptionId)
        subscriptionDao.deleteById(subscriptionId)
    }

    suspend fun setEnabled(subscription: CalendarSubscriptionEntity, enabled: Boolean) {
        if (enabled) {
            subscriptionDao.upsert(subscription.copy(isEnabled = true))
            syncOne(subscription.copy(isEnabled = true))
            return
        }
        writeLock.withLock {
            subscriptionDao.upsert(subscription.copy(isEnabled = false))
            // Disabling hides the feed's blocks; re-enabling re-fetches them. Work already done or
            // timed against a block is history, so that stays.
            taskDao.getTasksForSubscription(subscription.id)
                .filter { !it.isCompleted && it.actualMinutesSpent == 0 }
                .forEach { taskDao.deleteTask(it) }
        }
    }

    suspend fun syncOne(subscription: CalendarSubscriptionEntity): SyncOutcome {
        val now = System.currentTimeMillis()
        val windowStart = now - IcsCalendarImporter.PAST_WINDOW_MILLIS
        val windowEnd = now + IcsCalendarImporter.FUTURE_WINDOW_MILLIS
        val result = if (subscription.sourceType == CalendarSubscriptionEntity.SOURCE_DEVICE) {
            fetchDeviceCalendar(subscription.deviceCalendarId, windowStart, windowEnd)
        } else {
            fetchFeed(subscription.url)
        }
        val masked = isMaskingEnabled()
        return writeLock.withLock {
            // The fetch can take a while: don't bring back a calendar removed or switched off meanwhile.
            val current = subscriptionDao.getAll().firstOrNull { it.id == subscription.id }
            if (current == null || !current.isEnabled) return@withLock SyncOutcome(subscription.label)
            when (result) {
                is IcsCalendarImporter.ImportResult.Failure -> {
                    if (masked) maskRows(taskDao.getTasksForSubscription(current.id))
                    subscriptionDao.upsert(
                        current.copy(lastSyncedAtMillis = now, lastErrorMessage = result.message)
                    )
                    SyncOutcome(current.label, errorMessage = result.message)
                }

                is IcsCalendarImporter.ImportResult.Success -> {
                    val incoming = IcsCalendarImporter.toTaskBlocks(result.events, windowStart, windowEnd)
                        .map { it.copy(calendarSubscriptionId = current.id) }
                        .map { if (masked) mask(it) else it }
                        .distinctBy { it.externalUid }
                    val outcome = reconcile(current, incoming, windowStart, windowEnd, masked)
                    subscriptionDao.upsert(
                        current.copy(
                            lastSyncedAtMillis = now,
                            lastEventCount = incoming.size,
                            lastErrorMessage = ""
                        )
                    )
                    outcome
                }
            }
        }
    }

    /**
     * Three-way merge between what the feed now says, what we imported from it last time, and what
     * the user has since done to those blocks.
     */
    private suspend fun reconcile(
        subscription: CalendarSubscriptionEntity,
        incoming: List<TaskBlockEntity>,
        windowStart: Long,
        windowEnd: Long,
        masked: Boolean
    ): SyncOutcome {
        val existing = taskDao.getTasksForSubscription(subscription.id)
        val existingByUid = existing.associateBy { it.externalUid }
        val incomingUids = incoming.mapTo(mutableSetOf()) { it.externalUid }
        val existingPerEvent = existing.groupBy { phoneEventKey(it.externalUid) }
        val incomingPerEvent = incoming.groupBy { phoneEventKey(it.externalUid) }
        val matchedIds = mutableSetOf<Long>()

        var added = 0
        var updated = 0
        val toWrite = mutableListOf<TaskBlockEntity>()

        for (event in incoming) {
            var previous = existingByUid[event.externalUid]
            if (previous == null) {
                // A phone event's UID carries its start time, so moving a one-off event changes it.
                // With exactly one row and one occurrence for that event, it is the same event.
                val key = phoneEventKey(event.externalUid)
                if (key != null && incomingPerEvent[key]?.size == 1) {
                    previous = existingPerEvent[key]?.singleOrNull()?.takeIf { it.externalUid !in incomingUids }
                }
            }
            if (previous == null) {
                toWrite += event
                added++
                continue
            }
            matchedIds += previous.id
            // Carry the calendar's authoritative fields onto the row, keeping everything the user owns.
            var merged = previous.copy(
                title = event.title,
                description = event.description,
                dateString = event.dateString,
                startTimeMinutes = event.startTimeMinutes,
                durationMinutes = event.durationMinutes,
                location = event.location,
                externalUid = event.externalUid
            )
            if (merged.location != previous.location) merged = forgetPlace(merged)
            if (merged != previous) {
                toWrite += merged
                updated++
            }
        }

        // Events deleted upstream should disappear here too -- but only inside the window we just
        // fetched (rows outside it simply weren't in this response), and never if the user completed,
        // pinned or logged time against the block, which would erase real history.
        val unmatched = existing.filter { it.id !in matchedIds }
        val stale = unmatched.filter { row ->
            !row.isCompleted && !row.isPinned && row.actualMinutesSpent == 0 &&
                dateWithinWindow(row.dateString, windowStart, windowEnd)
        }

        if (toWrite.isNotEmpty()) taskDao.insertTasks(toWrite)
        for (row in stale) taskDao.deleteTask(row)
        if (masked) maskRows(unmatched - stale.toSet())

        return SyncOutcome(subscription.label, added = added, updated = updated, removed = stale.size)
    }

    /** "device:<eventId>" for a phone calendar occurrence, else null. */
    private fun phoneEventKey(uid: String): String? =
        if (uid.startsWith("device:")) uid.substringBeforeLast(':') else null

    private fun mask(block: TaskBlockEntity) = block.copy(title = MASKED_TITLE, description = "", location = "")

    private suspend fun maskRows(rows: List<TaskBlockEntity>) {
        val changed = rows.mapNotNull { row ->
            var hidden = mask(row)
            if (hidden.location != row.location) hidden = forgetPlace(hidden)
            hidden.takeIf { it != row }
        }
        if (changed.isNotEmpty()) taskDao.insertTasks(changed)
    }

    /** The location changed, so what was worked out for the old one is wrong. A typed time stays. */
    private fun forgetPlace(block: TaskBlockEntity): TaskBlockEntity {
        val typed = block.travelSource == com.example.domain.travel.TravelSource.USER.name
        return block.copy(
            latitude = null,
            longitude = null,
            formattedAddress = null,
            distanceKm = null,
            travelTimeMinutes = if (typed) block.travelTimeMinutes else 0,
            travelSource = if (typed) block.travelSource else ""
        )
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
        private const val MASKED_TITLE = "Busy"
        /** Shared, so a background sync and a tap on "Sync now" can't both import the same events. */
        private val writeLock = Mutex()
        private val DATE_FORMAT = SimpleDateFormat("yyyy-MM-dd", Locale.US)
    }
}
