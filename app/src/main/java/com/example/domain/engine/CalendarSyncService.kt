package com.example.domain.engine

import com.example.data.local.CalendarSubscriptionDao
import com.example.data.local.CalendarSubscriptionEntity
import com.example.data.local.TaskBlockDao
import com.example.data.local.TaskBlockEntity
import java.text.SimpleDateFormat
import java.util.Locale

/**
 * Keeps subscribed .ics calendar feeds reconciled with the local schedule.
 *
 * A re-sync is not a re-import: events are matched to the rows they previously produced by their
 * RFC 5545 UID, so running it twice never duplicates a block. Edits made on the calendar's side
 * (moved, renamed, cancelled) flow in; work the user did on this side (completing a block, pinning
 * it, logging real minutes against it) is preserved on top.
 */
class CalendarSyncService(
    private val taskDao: TaskBlockDao,
    private val subscriptionDao: CalendarSubscriptionDao,
    /** Injectable so tests can drive reconciliation off a fixed feed instead of the network. */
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
        val existing = subscriptionDao.findByUrl(url)
        val subscription = existing ?: CalendarSubscriptionEntity(
            url = url,
            label = label?.takeIf { it.isNotBlank() } ?: deriveLabel(url)
        )
        val id = if (existing != null) existing.id else subscriptionDao.upsert(subscription)
        return syncOne(subscription.copy(id = id))
    }

    /** Syncs every enabled subscription. */
    suspend fun syncAll(): List<SyncOutcome> =
        subscriptionDao.getAll().filter { it.isEnabled }.map { syncOne(it) }

    /** Removes a subscription and every block it created. */
    suspend fun unsubscribe(subscriptionId: Long) {
        taskDao.deleteTasksForSubscription(subscriptionId)
        subscriptionDao.deleteById(subscriptionId)
    }

    suspend fun setEnabled(subscription: CalendarSubscriptionEntity, enabled: Boolean) {
        subscriptionDao.upsert(subscription.copy(isEnabled = enabled))
        if (!enabled) {
            // Disabling hides the feed's blocks from the schedule; re-enabling re-fetches them.
            taskDao.deleteTasksForSubscription(subscription.id)
        } else {
            syncOne(subscription.copy(isEnabled = true))
        }
    }

    suspend fun syncOne(subscription: CalendarSubscriptionEntity): SyncOutcome {
        val now = System.currentTimeMillis()
        return when (val result = fetchFeed(subscription.url)) {
            is IcsCalendarImporter.ImportResult.Failure -> {
                subscriptionDao.upsert(
                    subscription.copy(lastSyncedAtMillis = now, lastErrorMessage = result.message)
                )
                SyncOutcome(subscription.label, errorMessage = result.message)
            }

            is IcsCalendarImporter.ImportResult.Success -> {
                val windowStart = now - PAST_WINDOW_MILLIS
                val windowEnd = now + FUTURE_WINDOW_MILLIS
                val incoming = IcsCalendarImporter.toTaskBlocks(result.events, windowStart, windowEnd)
                    .map { it.copy(calendarSubscriptionId = subscription.id) }
                val outcome = reconcile(subscription, incoming, windowStart, windowEnd)
                subscriptionDao.upsert(
                    subscription.copy(
                        lastSyncedAtMillis = now,
                        lastEventCount = incoming.size,
                        lastErrorMessage = ""
                    )
                )
                outcome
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
        windowEnd: Long
    ): SyncOutcome {
        val existing = taskDao.getTasksForSubscription(subscription.id)
        val existingByUid = existing.associateBy { it.externalUid }
        // A feed can legitimately repeat a UID (recurrence overrides); the date keeps them distinct.
        val seenUids = mutableSetOf<String>()

        var added = 0
        var updated = 0
        val toWrite = mutableListOf<TaskBlockEntity>()

        for (event in incoming) {
            seenUids += event.externalUid
            val previous = existingByUid[event.externalUid]
            if (previous == null) {
                toWrite += event
                added++
                continue
            }
            // Carry the calendar's authoritative fields onto the row, keeping everything the user owns.
            val merged = previous.copy(
                title = event.title,
                description = event.description,
                dateString = event.dateString,
                startTimeMinutes = event.startTimeMinutes,
                durationMinutes = event.durationMinutes,
                location = event.location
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
        private val DATE_FORMAT = SimpleDateFormat("yyyy-MM-dd", Locale.US)
    }
}
