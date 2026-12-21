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

    // --- masking, moves, travel, disabling ---

    private fun feedService(
        vararg feeds: List<IcsCalendarImporter.IcsEvent>,
        masked: () -> Boolean = { false }
    ): Triple<CalendarSyncService, FakeTaskDao, FakeSubscriptionDao> {
        val taskDao = FakeTaskDao()
        val subscriptionDao = FakeSubscriptionDao()
        var call = 0
        val service = CalendarSyncService(taskDao, subscriptionDao, isMaskingEnabled = { masked() }) {
            IcsCalendarImporter.ImportResult.Success(feeds[minOf(call++, feeds.lastIndex)])
        }
        return Triple(service, taskDao, subscriptionDao)
    }

    private val url = "https://cal.example.com/feed.ics"

    @Test
    fun `masking hides imported details and turning it off restores them`() = runTest {
        var masked = true
        val feed = listOf(eventAt("a", "Therapy", 2).copy(description = "Dr X", location = "12 High St"))
        val (service, taskDao, subscriptions) = feedService(feed, feed, masked = { masked })

        service.subscribeAndSync(url, null)
        val hidden = taskDao.tasks.values.single()
        assertEquals("Busy", hidden.title)
        assertEquals("", hidden.description)
        assertEquals("", hidden.location)

        masked = false
        service.syncOne(subscriptions.rows.values.first())
        val shown = taskDao.tasks.values.single()
        assertEquals("Therapy", shown.title)
        assertEquals("12 High St", shown.location)
    }

    @Test
    fun `masking also covers old rows the feed no longer returns, even when the fetch fails`() = runTest {
        val taskDao = FakeTaskDao()
        val service = CalendarSyncService(taskDao, FakeSubscriptionDao(), isMaskingEnabled = { true }) {
            IcsCalendarImporter.ImportResult.Failure("offline")
        }
        taskDao.tasks[5] = TaskBlockEntity(
            id = 5, title = "Secret", dateString = "2020-01-01", startTimeMinutes = 60, durationMinutes = 30,
            calendarSubscriptionId = 1, externalUid = "s", calendarSource = "ICS_IMPORT", location = "Clinic"
        )

        service.subscribeAndSync(url, null)

        assertEquals("Busy", taskDao.tasks[5]!!.title)
        assertEquals("", taskDao.tasks[5]!!.location)
    }

    @Test
    fun `a new location drops the old coordinates and measured travel`() = runTest {
        val before = eventAt("a", "Visit", 2).copy(location = "Old Road")
        val (service, taskDao, subscriptions) = feedService(listOf(before), listOf(before.copy(location = "New Road")))
        service.subscribeAndSync(url, null)
        val row = taskDao.tasks.values.single()
        taskDao.tasks[row.id] = row.copy(
            latitude = 1.0, longitude = 2.0, formattedAddress = "Old Road, Town", distanceKm = 4.0,
            travelTimeMinutes = 25, travelSource = "MEASURED"
        )

        service.syncOne(subscriptions.rows.values.first())

        val merged = taskDao.tasks.values.single()
        assertNull(merged.latitude)
        assertNull(merged.longitude)
        assertNull(merged.formattedAddress)
        assertNull(merged.distanceKm)
        assertEquals(0, merged.travelTimeMinutes)
        assertEquals("", merged.travelSource)
    }

    @Test
    fun `a travel time the user typed survives a new location`() = runTest {
        val before = eventAt("a", "Visit", 2).copy(location = "Old Road")
        val (service, taskDao, subscriptions) = feedService(listOf(before), listOf(before.copy(location = "New Road")))
        service.subscribeAndSync(url, null)
        val row = taskDao.tasks.values.single()
        taskDao.tasks[row.id] = row.copy(latitude = 1.0, travelTimeMinutes = 25, travelSource = "USER")

        service.syncOne(subscriptions.rows.values.first())

        assertEquals(25, taskDao.tasks.values.single().travelTimeMinutes)
        assertNull(taskDao.tasks.values.single().latitude)
    }

    @Test
    fun `a pinned block survives upstream deletion`() = runTest {
        val (service, taskDao, subscriptions) = feedService(listOf(eventAt("a", "Standup", 2)), emptyList())
        service.subscribeAndSync(url, null)
        val row = taskDao.tasks.values.single()
        taskDao.tasks[row.id] = row.copy(isPinned = true)

        assertEquals(0, service.syncOne(subscriptions.rows.values.first()).removed)
        assertEquals(1, taskDao.tasks.size)
    }

    @Test
    fun `a moved phone event keeps the row and the user's notes`() = runTest {
        val first = eventAt("device:12:111", "Dentist", 2)
        val moved = eventAt("device:12:222", "Dentist", 26)
        val (service, taskDao, subscriptions) = feedService(listOf(first), listOf(moved))
        service.subscribeAndSync(url, null)
        val row = taskDao.tasks.values.single()
        taskDao.tasks[row.id] = row.copy(notes = "bring x-rays")

        val outcome = service.syncOne(subscriptions.rows.values.first())

        assertEquals(1, outcome.updated)
        assertEquals(0, outcome.added + outcome.removed)
        assertEquals("bring x-rays", taskDao.tasks.values.single().notes)
        assertEquals("device:12:222", taskDao.tasks.values.single().externalUid)
    }

    @Test
    fun `a removed occurrence of a repeating phone event is not mistaken for a move`() = runTest {
        val a = eventAt("device:12:1", "Gym", 2)
        val b = eventAt("device:12:2", "Gym", 26)
        val c = eventAt("device:12:3", "Gym", 50)
        val (service, taskDao, subscriptions) = feedService(listOf(a, b), listOf(a, c))
        service.subscribeAndSync(url, null)

        val outcome = service.syncOne(subscriptions.rows.values.first())

        assertEquals(1, outcome.added)
        assertEquals(1, outcome.removed)
        assertEquals(2, taskDao.tasks.size)
    }

    @Test
    fun `disabling keeps finished work and re-enabling does not duplicate it`() = runTest {
        val feed = listOf(eventAt("a", "Standup", 2), eventAt("b", "Review", 4))
        val (service, taskDao, subscriptions) = feedService(feed, feed)
        service.subscribeAndSync(url, null)
        val done = taskDao.tasks.values.first { it.externalUid == "a" }
        taskDao.tasks[done.id] = done.copy(isCompleted = true)

        service.setEnabled(subscriptions.rows.values.first(), false)
        assertEquals(listOf("a"), taskDao.tasks.values.map { it.externalUid })

        service.setEnabled(subscriptions.rows.values.first(), true)
        assertEquals(2, taskDao.tasks.size)
        assertTrue(taskDao.tasks.values.first { it.externalUid == "a" }.isCompleted)
    }

    @Test
    fun `a failed re-sync keeps what was already imported`() = runTest {
        val taskDao = FakeTaskDao()
        val subscriptions = FakeSubscriptionDao()
        var fail = false
        val service = CalendarSyncService(taskDao, subscriptions) {
            if (fail) IcsCalendarImporter.ImportResult.Failure("offline")
            else IcsCalendarImporter.ImportResult.Success(listOf(eventAt("a", "Standup", 2)))
        }
        service.subscribeAndSync(url, null)
        fail = true

        service.syncOne(subscriptions.rows.values.first())

        assertEquals(1, taskDao.tasks.size)
    }

    @Test
    fun `reconnecting a switched off calendar switches it on again`() = runTest {
        val (service, _, subscriptions) = feedService(listOf(eventAt("a", "Standup", 2)))
        service.subscribeAndSync(url, null)
        service.setEnabled(subscriptions.rows.values.first(), false)

        service.subscribeAndSync(url, null)

        assertTrue(subscriptions.rows.values.single().isEnabled)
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

        override suspend fun insertTasks(tasksToInsert: List<TaskBlockEntity>) {
            tasksToInsert.forEach { task ->
                val id = if (task.id == 0L) nextId++ else task.id
                tasks[id] = task.copy(id = id)
            }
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
