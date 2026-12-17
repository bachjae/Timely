package com.example

import com.example.data.local.CalendarSubscriptionDao
import com.example.data.local.CalendarSubscriptionEntity
import com.example.data.local.TaskBlockDao
import com.example.data.local.TaskBlockEntity
import com.example.domain.engine.CalendarSyncService
import com.example.domain.engine.IcsCalendarImporter
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Covers the part of calendar sync that is easy to get wrong: running it twice must not duplicate,
 * upstream edits must land, upstream deletions must clean up, and the user's own work on an
 * imported block must survive.
 */
class CalendarSyncServiceTest {

    @Test fun syncRepairsHiddenEventsAndRetainedHistory() = runTest {
        val event = eventAt("a", "Meeting", 24)
        val history = eventAt("b", "Done", 12)
        val (service, tasks, _) = serviceFor(listOf(event, history), listOf(event))
        service.subscribeAndSync("https://example.com", null)
        val expected = tasks.tasks.mapValues { (_, row) -> row.copy(isCompleted = row.title == "Done") }
        expected.forEach { (id, row) -> tasks.tasks[id] = row.copy(isBacklog = true) }

        assertEquals(2, service.syncAll().single().updated)
        assertEquals(expected, tasks.tasks)
        assertEquals(0, service.syncAll().single().changeCount)
    }

    @Test fun discardResultsAfterSubscriptionChangesDuringFetch() = runTest {
        for (change in listOf("remove", "disable", "replace", "toggle", "failure")) {
            val tasks = FakeTaskDao()
            val subs = FakeSubscriptionDao()
            lateinit var service: CalendarSyncService
            var first = true
            service = CalendarSyncService(tasks, subs) {
                if (!first) return@CalendarSyncService IcsCalendarImporter.ImportResult.Success(emptyList())
                first = false
                val row = subs.rows.values.single()
                when (change) {
                    "remove", "failure" -> service.unsubscribe(row.id)
                    "disable" -> service.setEnabled(row, false)
                    "replace" -> subs.upsert(row.copy(url = "https://new"))
                    "toggle" -> {
                        service.setEnabled(row, false)
                        service.setEnabled(row, true)
                    }
                }
                if (change == "failure") IcsCalendarImporter.ImportResult.Failure("offline")
                else IcsCalendarImporter.ImportResult.Success(listOf(eventAt("a", "Old", 24)))
            }
            service.subscribeAndSync("https://old", null)
            assertTrue(change, tasks.tasks.isEmpty())
            when (change) {
                "remove", "failure" -> assertTrue(subs.rows.isEmpty())
                "disable" -> assertTrue(!subs.rows.values.single().isEnabled)
                "replace" -> assertEquals("https://new", subs.rows.values.single().url)
                "toggle" -> assertEquals(0, subs.rows.values.single().lastEventCount)
            }
        }
    }

    @Test fun migrateOnlyMatchingOriginalSlotAndRetainCompletedHistory() = runTest {
        val old = eventAt("series", "Old", 24)
        val history = eventAt("other", "Done", 12)
        val moved = eventAt("series#${old.startMillis}", "Moved", 36)
        val later = eventAt("series#${eventAt("", "", 48).startMillis}", "Next", 48)
        val next = later.copy(uid = later.uid.replace("series", "other"))
        val (service, tasks, _) = serviceFor(listOf(old, history), listOf(later, next, moved))
        service.subscribeAndSync("https://example.com", null)
        tasks.tasks.toMap().forEach { (id, row) ->
            tasks.tasks[id] = row.copy(isCompleted = true, isPinned = true, actualMinutesSpent = 42)
        }
        val original = tasks.tasks.values.single { it.externalUid == "series" }
        val done = tasks.tasks.values.single { it.externalUid == "other" }
        val outcome = service.syncAll().single()
        assertEquals(2, outcome.added)
        assertEquals(1, outcome.updated)
        assertEquals(done, tasks.tasks[done.id])
        val adopted = tasks.tasks.getValue(original.id)
        assertEquals(moved.uid, adopted.externalUid)
        assertTrue(adopted.isCompleted && adopted.isPinned)
        assertEquals(42, adopted.actualMinutesSpent)
        assertEquals(0, service.syncAll().single().changeCount)
    }

    @Test fun truncatedFeedPreservesRows() = runTest {
        val tasks = FakeTaskDao()
        val subs = FakeSubscriptionDao()
        var result: IcsCalendarImporter.ImportResult = IcsCalendarImporter.ImportResult.Success(listOf(eventAt("a", "Meeting", 24)))
        val service = CalendarSyncService(tasks, subs) { result }
        service.subscribeAndSync("https://example.com", null)
        result = IcsCalendarImporter.parseFeed("BEGIN:VCALENDAR\nBEGIN:VEVENT", 0, Long.MAX_VALUE)
        assertTrue(!service.syncAll().single().isSuccess)
        assertEquals(1, tasks.tasks.size)
    }

    @Test fun locationChangeClearsGeocoding() = runTest {
        val event = eventAt("a", "Meeting", 24).copy(location = "A")
        val (service, tasks, _) = serviceFor(listOf(event), listOf(event), listOf(event.copy(location = "B")))
        service.subscribeAndSync("https://example.com", null)
        val row = tasks.tasks.values.single()
        tasks.tasks[row.id] = row.copy(latitude = 1.0, longitude = 2.0, formattedAddress = "A Street")
        service.syncAll()
        assertNotNull(tasks.tasks[row.id]!!.latitude)
        service.syncAll()
        val moved = tasks.tasks.values.single()
        assertNull(moved.latitude)
        assertNull(moved.longitude)
        assertNull(moved.formattedAddress)
    }


    private val nowMillis = System.currentTimeMillis()

    private fun eventAt(uid: String, summary: String, offsetHours: Long, durationMinutes: Int = 60) =
        IcsCalendarImporter.IcsEvent(
            uid = uid,
            summary = summary,
            description = "",
            location = "",
            startMillis = nowMillis + offsetHours * 60 * 60 * 1000,
            endMillis = nowMillis + offsetHours * 60 * 60 * 1000 + durationMinutes * 60 * 1000,
            isAllDay = false
        )

    private fun serviceFor(vararg feeds: List<IcsCalendarImporter.IcsEvent>): Triple<CalendarSyncService, FakeTaskDao, FakeSubscriptionDao> {
        val taskDao = FakeTaskDao()
        val subscriptionDao = FakeSubscriptionDao()
        var call = 0
        val service = CalendarSyncService(taskDao, subscriptionDao) {
            IcsCalendarImporter.ImportResult.Success(feeds[minOf(call++, feeds.lastIndex)])
        }
        return Triple(service, taskDao, subscriptionDao)
    }

    @Test
    fun `first sync imports every event in the window`() = runTest {
        val (service, taskDao, _) = serviceFor(
            listOf(eventAt("a", "Standup", 2), eventAt("b", "Review", 4))
        )

        val outcome = service.subscribeAndSync("https://cal.example.com/feed.ics", null)

        assertEquals(2, outcome.added)
        assertEquals(2, taskDao.tasks.size)
        assertTrue(outcome.isSuccess)
    }

    @Test
    fun `re-syncing an unchanged feed adds nothing`() = runTest {
        val feed = listOf(eventAt("a", "Standup", 2))
        val (service, taskDao, subscriptionDao) = serviceFor(feed, feed)

        service.subscribeAndSync("https://cal.example.com/feed.ics", null)
        val second = service.syncOne(subscriptionDao.rows.values.first())

        assertEquals(0, second.added)
        assertEquals(0, second.updated)
        assertEquals(1, taskDao.tasks.size)
    }

    @Test
    fun `an event moved upstream updates the existing block instead of duplicating`() = runTest {
        val (service, taskDao, subscriptionDao) = serviceFor(
            listOf(eventAt("a", "Standup", 2)),
            listOf(eventAt("a", "Standup (moved)", 5))
        )

        service.subscribeAndSync("https://cal.example.com/feed.ics", null)
        val second = service.syncOne(subscriptionDao.rows.values.first())

        assertEquals(0, second.added)
        assertEquals(1, second.updated)
        assertEquals(1, taskDao.tasks.size)
        assertEquals("Standup (moved)", taskDao.tasks.values.first().title)
    }

    @Test
    fun `an event deleted upstream is removed locally`() = runTest {
        val (service, taskDao, subscriptionDao) = serviceFor(
            listOf(eventAt("a", "Standup", 2), eventAt("b", "Review", 4)),
            listOf(eventAt("a", "Standup", 2))
        )

        service.subscribeAndSync("https://cal.example.com/feed.ics", null)
        val second = service.syncOne(subscriptionDao.rows.values.first())

        assertEquals(1, second.removed)
        assertEquals(1, taskDao.tasks.size)
        assertNotNull(taskDao.tasks.values.find { it.externalUid == "a" })
        assertNull(taskDao.tasks.values.find { it.externalUid == "b" })
    }

    @Test
    fun `a block the user already completed survives upstream deletion`() = runTest {
        val (service, taskDao, subscriptionDao) = serviceFor(
            listOf(eventAt("a", "Standup", 2)),
            emptyList()
        )

        service.subscribeAndSync("https://cal.example.com/feed.ics", null)
        val imported = taskDao.tasks.values.first()
        taskDao.tasks[imported.id] = imported.copy(isCompleted = true, actualMinutesSpent = 45)

        val second = service.syncOne(subscriptionDao.rows.values.first())

        assertEquals(0, second.removed)
        assertEquals(1, taskDao.tasks.size)
    }

    @Test
    fun `user edits to an imported block are preserved when the calendar updates it`() = runTest {
        val (service, taskDao, subscriptionDao) = serviceFor(
            listOf(eventAt("a", "Standup", 2)),
            listOf(eventAt("a", "Standup renamed", 2))
        )

        service.subscribeAndSync("https://cal.example.com/feed.ics", null)
        val imported = taskDao.tasks.values.first()
        taskDao.tasks[imported.id] = imported.copy(isPinned = true, actualMinutesSpent = 20, notes = "prep slides")

        service.syncOne(subscriptionDao.rows.values.first())

        val merged = taskDao.tasks.values.single()
        assertEquals("Standup renamed", merged.title) // calendar wins on calendar-owned fields
        assertTrue(merged.isPinned)                   // user's own state is kept
        assertEquals(20, merged.actualMinutesSpent)
        assertEquals("prep slides", merged.notes)
    }

    @Test
    fun `a failing feed is still stored with its error so the user can retry`() = runTest {
        val taskDao = FakeTaskDao()
        val subscriptionDao = FakeSubscriptionDao()
        val service = CalendarSyncService(taskDao, subscriptionDao) {
            IcsCalendarImporter.ImportResult.Failure("Calendar server returned 404.")
        }

        val outcome = service.subscribeAndSync("https://cal.example.com/gone.ics", null)

        assertTrue(!outcome.isSuccess)
        assertEquals(1, subscriptionDao.rows.size)
        assertEquals("Calendar server returned 404.", subscriptionDao.rows.values.first().lastErrorMessage)
    }

    @Test
    fun `connecting the same url twice reuses the existing subscription`() = runTest {
        val feed = listOf(eventAt("a", "Standup", 2))
        val (service, taskDao, subscriptionDao) = serviceFor(feed, feed)

        service.subscribeAndSync("https://cal.example.com/feed.ics", null)
        service.subscribeAndSync("https://cal.example.com/feed.ics", null)

        assertEquals(1, subscriptionDao.rows.size)
        assertEquals(1, taskDao.tasks.size)
    }

    @Test
    fun `disconnecting removes the feed and everything it imported`() = runTest {
        val (service, taskDao, subscriptionDao) = serviceFor(
            listOf(eventAt("a", "Standup", 2), eventAt("b", "Review", 4))
        )
        service.subscribeAndSync("https://cal.example.com/feed.ics", null)
        val id = subscriptionDao.rows.keys.first()

        service.unsubscribe(id)

        assertTrue(taskDao.tasks.isEmpty())
        assertTrue(subscriptionDao.rows.isEmpty())
    }

    @Test
    fun `locally created blocks are never touched by a sync`() = runTest {
        val (service, taskDao, subscriptionDao) = serviceFor(
            listOf(eventAt("a", "Standup", 2)),
            emptyList()
        )
        taskDao.tasks[99L] = TaskBlockEntity(
            id = 99, title = "My own deep work", dateString = "2026-09-03",
            startTimeMinutes = 540, durationMinutes = 90
        )

        service.subscribeAndSync("https://cal.example.com/feed.ics", null)
        service.syncOne(subscriptionDao.rows.values.first())

        assertNotNull(taskDao.tasks[99L])
        assertEquals("My own deep work", taskDao.tasks[99L]!!.title)
    }

    // --- in-memory fakes ---

    private class FakeTaskDao : TaskBlockDao {
        val tasks = linkedMapOf<Long, TaskBlockEntity>()
        private var nextId = 1L

        override suspend fun getTasksForSubscription(subscriptionId: Long): List<TaskBlockEntity> =
            tasks.values.filter { it.calendarSubscriptionId == subscriptionId }

        override suspend fun deleteTasksForSubscription(subscriptionId: Long) {
            tasks.values.filter { it.calendarSubscriptionId == subscriptionId }
                .forEach { tasks.remove(it.id) }
        }

        override suspend fun planInputs(dateString: String): List<TaskBlockEntity> =
            tasks.values.filter { (it.dateString == dateString && !it.isBacklog) || (it.isBacklog && !it.isCompleted && it.calendarSource == "LOCAL") }

        override suspend fun insertTasks(tasksToInsert: List<TaskBlockEntity>): List<Long> =
            tasksToInsert.map { task ->
                val id = if (task.id == 0L) nextId++ else task.id
                tasks[id] = task.copy(id = id)
                id
            }

        override suspend fun insertTask(task: TaskBlockEntity): Long {
            val id = if (task.id == 0L) nextId++ else task.id
            tasks[id] = task.copy(id = id)
            return id
        }

        override suspend fun deleteTask(task: TaskBlockEntity) { tasks.remove(task.id) }
        override suspend fun updateTask(task: TaskBlockEntity) { tasks[task.id] = task }
        override suspend fun getTaskById(id: Long): TaskBlockEntity? = tasks[id]
        override suspend fun deleteTaskById(id: Long) { tasks.remove(id) }
        override suspend fun deleteTasksForDate(dateString: String) {
            tasks.values.filter { it.dateString == dateString }.forEach { tasks.remove(it.id) }
        }

        override fun getTasksForDate(dateString: String): Flow<List<TaskBlockEntity>> =
            flowOf(tasks.values.filter { it.dateString == dateString })
        override fun getBacklogTasks(): Flow<List<TaskBlockEntity>> =
            flowOf(tasks.values.filter { it.isBacklog })
        override fun getAllTasks(): Flow<List<TaskBlockEntity>> = flowOf(tasks.values.toList())
    }

    private class FakeSubscriptionDao : CalendarSubscriptionDao {
        val rows = linkedMapOf<Long, CalendarSubscriptionEntity>()
        private var nextId = 1L

        override suspend fun subscriptionById(id: Long) = rows[id]
        override suspend fun updateEnabled(id: Long, enabled: Boolean) {
            rows[id]?.let { rows[id] = it.copy(isEnabled = enabled) }
        }
        override suspend fun updateSyncStatus(id: Long, atMillis: Long, error: String, eventCount: Int?) {
            rows[id]?.let {
                rows[id] = it.copy(lastSyncedAtMillis = atMillis, lastErrorMessage = error,
                    lastEventCount = eventCount ?: it.lastEventCount)
            }
        }

        override fun observeAll(): Flow<List<CalendarSubscriptionEntity>> = flowOf(rows.values.toList())
        override suspend fun getAll(): List<CalendarSubscriptionEntity> = rows.values.toList()
        override suspend fun findByUrl(url: String): CalendarSubscriptionEntity? =
            rows.values.find { it.url == url }

        override suspend fun findByDeviceCalendarId(deviceCalendarId: Long): CalendarSubscriptionEntity? =
            rows.values.find {
                it.sourceType == CalendarSubscriptionEntity.SOURCE_DEVICE &&
                    it.deviceCalendarId == deviceCalendarId
            }

        override suspend fun upsert(subscription: CalendarSubscriptionEntity): Long {
            val id = if (subscription.id == 0L) nextId++ else subscription.id
            rows[id] = subscription.copy(id = id)
            return id
        }

        override suspend fun deleteById(id: Long) { rows.remove(id) }
    }
}
