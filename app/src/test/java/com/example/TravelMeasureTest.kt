package com.example

import android.app.Application
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.AppDatabase
import com.example.data.local.AppSettingsEntity
import com.example.data.local.ReminderEntity
import com.example.data.local.SavedPlaceEntity
import com.example.data.local.TaskBlockEntity
import com.example.data.remote.LatLng
import com.example.data.remote.ResolvedLocation
import com.example.data.remote.RouteSummary
import com.example.data.repository.PlannerRepository
import com.example.data.repository.TravelServices
import com.example.domain.location.Fix
import com.example.domain.time.Dates
import com.example.domain.travel.TravelMode
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class TravelMeasureTest {

    private val app = ApplicationProvider.getApplicationContext<Application>()
    private lateinit var db: AppDatabase
    private lateinit var repo: PlannerRepository
    private val routed = mutableListOf<Triple<LatLng, LatLng, TravelMode>>()
    private var routerUp = true
    private var positionAsked = 0
    private val date = Dates.offset(3)

    @Before fun setUp() {
        db = Room.inMemoryDatabaseBuilder(app, AppDatabase::class.java).allowMainThreadQueries().build()
        repo = PlannerRepository(db, app, TravelServices(
            route = { _, from, to, mode ->
                if (!routerUp) null else RouteSummary(601.0, 5000.0, mode).also { routed += Triple(from, to, mode) }
            },
            geocode = { q -> if (q == "Nowhere") null else ResolvedLocation(q, "$q, Street, City", 52.6, 13.5) },
            position = { positionAsked++; Fix(LatLng(52.3, 13.2), System.currentTimeMillis(), 5f) }
        ))
        runBlocking {
            db.appSettingsDao().upsert(AppSettingsEntity())
            db.savedPlaceDao().upsert(SavedPlaceEntity(name = "Home", address = "Home St", latitude = 52.0, longitude = 13.0))
        }
    }

    @After fun tearDown() {
        runBlocking { repo.seeding.join() }
        db.close()
    }

    private fun block(
        id: Long, start: Int = 600, location: String = "Studio", travel: Int = 0, origin: String = "",
        source: String = "", mode: String = "DRIVING", backlog: Boolean = false, done: Boolean = false,
        parent: Long? = null
    ) = TaskBlockEntity(
        id = id, title = "Block $id", dateString = date, startTimeMinutes = start, durationMinutes = 60,
        location = location, travelTimeMinutes = travel, originLocation = origin, travelSource = source,
        travelMode = mode, isBacklog = backlog, isCompleted = done, parentTaskId = parent
    )

    private fun row(id: Long) = runBlocking { db.taskBlockDao().getTaskById(id)!! }
    private fun add(vararg t: TaskBlockEntity) = runBlocking { db.taskBlockDao().insertTasks(t.toList()) }

    @Test fun `measuring saves coordinates, minutes, origin and source`() = runBlocking {
        add(block(1), block(2, 720, location = "Gym"))
        repo.measureTravel(date)
        assertEquals(11, row(1).travelTimeMinutes)
        assertEquals("Home", row(1).originLocation)
        assertEquals("MEASURED", row(1).travelSource)
        assertEquals(5.0, row(1).distanceKm!!, 0.001)
        assertEquals(52.6, row(1).latitude!!, 0.001)
        assertEquals(600, row(1).startTimeMinutes)
        // Both geocode to the same point, so the second needs no journey.
        assertEquals(0, row(2).travelTimeMinutes)
        assertEquals(1, routed.size)
        assertEquals("a later day never asks for the position", 0, positionAsked)
    }

    @Test fun `typed times and transit are left alone`() = runBlocking {
        add(block(1, travel = 45, source = "USER"), block(2, 720, location = "Home", travel = 30, origin = "X", source = "MEASURED", mode = "TRANSIT"))
        repo.measureTravel(date)
        assertEquals(45, row(1).travelTimeMinutes)
        assertEquals("USER", row(1).travelSource)
        assertEquals("a drive time must not pose as transit", 0, row(2).travelTimeMinutes)
        assertTrue(routed.isEmpty())
    }

    @Test fun `switched off means no lookups and no departures`() = runBlocking {
        db.appSettingsDao().upsert(AppSettingsEntity(autoTravelEnabled = false))
        add(block(1))
        repo.measureTravel(date)
        assertTrue(repo.refreshDepartures().isEmpty())
        val input = listOf(block(9, backlog = true))
        assertEquals(input, repo.withTravelTimes(input))
        assertEquals(0, row(1).travelTimeMinutes)
        assertNull(row(1).latitude)
        assertTrue(routed.isEmpty())
        assertEquals(0, positionAsked)
    }

    @Test fun `an unfindable place gets no coordinates and no time`() = runBlocking {
        add(block(1, location = "Nowhere"))
        repo.measureTravel(date)
        assertNull(row(1).latitude)
        assertEquals(0, row(1).travelTimeMinutes)
    }

    @Test fun `when routing fails a stale origin is cleared and a matching or older one kept`() = runBlocking {
        routerUp = false
        add(
            block(1, travel = 20, origin = "Work", source = "MEASURED"),
            block(2, 720, location = "Nowhere", travel = 15, origin = "Studio", source = "MEASURED"),
            block(3, 840, location = "Cafe", travel = 12)
        )
        repo.measureTravel(date)
        assertEquals(0, row(1).travelTimeMinutes)
        assertEquals("", row(1).travelSource)
        assertEquals(15, row(2).travelTimeMinutes)
        assertEquals(12, row(3).travelTimeMinutes)
    }

    @Test fun `withTravelTimes measures copies in order and writes nothing`() = runBlocking {
        add(block(1, location = "Office"))
        val input = listOf(
            block(5, location = "", backlog = true), block(6, location = "Pool", backlog = true),
            block(0, 900, location = "Home")
        )
        val out = repo.withTravelTimes(input)
        assertEquals(input.map { it.id }, out.map { it.id })
        assertEquals("Home", out[1].originLocation)
        assertEquals(11, out[1].travelTimeMinutes)
        assertEquals("Office", out[2].originLocation)
        assertEquals(0, row(1).travelTimeMinutes)
        assertNull(db.taskBlockDao().getTaskById(6))
    }

    @Test fun `applying a plan keeps finished backlog rows and removes only the split original`() = runBlocking {
        add(block(1, location = "", backlog = true, done = true), block(2, location = "", backlog = true), block(3, location = ""))
        val plan = listOf(block(3, location = ""), block(10, location = "", parent = 2), block(11, 700, location = "", parent = 2))
        repo.applySchedule(date, plan)
        repo.applySchedule(date, plan)
        val ids = db.taskBlockDao().getAllTasks().first().map { it.id }.sorted()
        assertEquals(listOf(1L, 3L, 10L, 11L), ids)
    }

    @Test fun `completing an overdue repeat jumps to the next time still to come`() = runBlocking {
        val start = System.currentTimeMillis() - 10 * 86_400_000L - 3_600_000L
        val id = db.reminderDao().upsert(ReminderEntity(title = "Water", dueAtMillis = start, repeatRule = "DAILY"))
        repo.completeReminder(id)
        val due = db.reminderDao().getById(id)!!.dueAtMillis!!
        assertTrue(due > System.currentTimeMillis())
        assertTrue(due < System.currentTimeMillis() + 86_400_000L)
    }
}
