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
    private val fetchFeed: suspend (String) -> IcsCalendarImporter.ImportResult =
        IcsCalendarImporter::fetchAndParse
) {

    data class SyncOutcome(
        val label: String,
        val added: Int = 0,
        val updated: Int = 0,
        val removed: Int = 0,
        /** Events skipped because another connected calendar already had the same meeting. */
        val suppressedDuplicates: Int = 0,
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
        val windowStartMillis = now - PAST_WINDOW_MILLIS
        val windowEndMillis = now + FUTURE_WINDOW_MILLIS
        val fetched = if (subscription.sourceType == CalendarSubscriptionEntity.SOURCE_DEVICE) {
            fetchDeviceCalendar(subscription.deviceCalendarId, windowStartMillis, windowEndMillis)
        } else {
            fetchFeed(subscription.url)
        }
        return when (val result = fetched) {
            is IcsCalendarImporter.ImportResult.Failure -> {
                subscriptionDao.upsert(
                    subscription.copy(lastSyncedAtMillis = now, lastErrorMessage = result.message)
                )
                SyncOutcome(subscription.label, errorMessage = result.message)
            }

            is IcsCalendarImporter.ImportResult.Success -> {
                val windowStart = windowStartMillis
                val windowEnd = windowEndMillis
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

        // What the *other* connected calendars already put on the schedule.
        //
        // UID matching only ever protected one feed from itself. Connect a personal and a work
        // calendar that both carry the same shared meeting and it arrives under two different
        // UIDs, so the schedule showed it twice with no way to tell which copy to delete. Anything
        // the user created or edited by hand is excluded: their own block is not a duplicate to be
        // suppressed, and the imported copy losing to it is the right way round.
        val fromOtherCalendars = taskDao.getImportedTasksExcludingSubscription(subscription.id)

        // Locations the user has already set, indexed by the series they belong to. A weekly gym
        // session should be addressed once, not every week -- so a new occurrence inherits the
        // place from any earlier occurrence of the same event.
        val locationsBySeries = taskDao.getTasksWithLocation()
            .mapNotNull { row ->
                ActivityMatcher.seriesKeyOf(row.externalUid, row.title)?.let { it to row }
            }
            .toMap()

        var added = 0
        var updated = 0
        var suppressed = 0
        val toWrite = mutableListOf<TaskBlockEntity>()

        for (event in incoming) {
            seenUids += event.externalUid
            val previous = existingByUid[event.externalUid]
            if (previous == null) {
                // First sighting of this event -- but possibly not of this *meeting*.
                if (fromOtherCalendars.any { ActivityMatcher.isDuplicateOf(event, it) }) {
                    suppressed++
                    continue
                }
                toWrite += event.withInferredCategory().withRememberedLocation(locationsBySeries)
                added++
                continue
            }
            // Carry the calendar's authoritative fields onto the row, keeping everything the user
            // owns. A location the user set by hand outranks a blank one from the feed: most
            // calendar events carry no location at all, and overwriting theirs with "" every sync
            // is how the address they typed kept disappearing.
            val merged = previous.copy(
                title = event.title,
                description = event.description,
                dateString = event.dateString,
                startTimeMinutes = event.startTimeMinutes,
                durationMinutes = event.durationMinutes,
                location = event.location.ifBlank { previous.location },
                category = previous.category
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

        return SyncOutcome(
            subscription.label,
            added = added,
            updated = updated,
            removed = stale.size,
            suppressedDuplicates = suppressed
        )
    }

    /**
     * Gives an imported event a category from its title.
     *
     * Everything arrived as the entity default, "Work", so the scheduler treated a gym session as
     * work -- which meant it was skipped on a day off, counted in meeting load, and never
     * recognised as the exercise the user had already planned.
     */
    private fun TaskBlockEntity.withInferredCategory(): TaskBlockEntity {
        val inferred = ActivityMatcher.inferCategory(title) ?: return this
        return copy(category = inferred, energyLevel = energyLevelFor(inferred))
    }

    private fun energyLevelFor(category: String): String = when (category) {
        "Deep Work" -> "HIGH_DEEP"
        "Work" -> "MEDIUM_COLLAB"
        "Exercise", "Health" -> "EVENING_ROUTINE"
        "Home", "Relationship" -> "EVENING_ROUTINE"
        else -> "LOW_SHALLOW"
    }

    /** Inherits the place from an earlier occurrence of the same repeating event. */
    private fun TaskBlockEntity.withRememberedLocation(
        locationsBySeries: Map<String, TaskBlockEntity>
    ): TaskBlockEntity {
        if (location.isNotBlank()) return this
        val series = ActivityMatcher.seriesKeyOf(externalUid, title) ?: return this
        val remembered = locationsBySeries[series] ?: return this
        return copy(
            location = remembered.location,
            latitude = remembered.latitude,
            longitude = remembered.longitude,
            formattedAddress = remembered.formattedAddress,
            travelMode = remembered.travelMode,
            originLocation = remembered.originLocation,
            travelTimeMinutes = remembered.travelTimeMinutes,
            distanceKm = remembered.distanceKm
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
        private const val PAST_WINDOW_MILLIS = 7L * 24 * 60 * 60 * 1000    // last week
        private const val FUTURE_WINDOW_MILLIS = 60L * 24 * 60 * 60 * 1000 // next two months
        private val DATE_FORMAT = SimpleDateFormat("yyyy-MM-dd", Locale.US)
    }
}
