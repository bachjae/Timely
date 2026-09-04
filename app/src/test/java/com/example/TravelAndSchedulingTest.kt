package com.example

import com.example.data.local.TaskBlockEntity
import com.example.domain.engine.AutoSchedulerEngine
import com.example.domain.engine.TravelEstimate
import com.example.domain.engine.TravelTimeManager
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Covers the two things the travel feature used to get wrong: inventing numbers when it did not
 * know, and refusing to accept a working day that runs past midnight.
 */
class TravelAndSchedulingTest {

    private fun task(
        id: Long = 0,
        title: String = "Block",
        startTimeMinutes: Int = 540,
        durationMinutes: Int = 60,
        location: String = "",
        originLocation: String = "",
        travelTimeMinutes: Int = 0,
        isPinned: Boolean = false,
        isBacklog: Boolean = false,
        bufferMinutes: Int = 0
    ) = TaskBlockEntity(
        id = id,
        title = title,
        dateString = "2026-09-04",
        startTimeMinutes = startTimeMinutes,
        durationMinutes = durationMinutes,
        location = location,
        originLocation = originLocation,
        travelTimeMinutes = travelTimeMinutes,
        isPinned = isPinned,
        isBacklog = isBacklog,
        bufferMinutes = bufferMinutes
    )

    // --- Refusing to guess ---

    @Test
    fun `an empty origin yields no estimate rather than a default`() = runTest {
        val estimate = TravelTimeManager.estimateRoute("", "Kings Cross Station")

        assertTrue(estimate is TravelEstimate.Unavailable)
    }

    @Test
    fun `the same place both ends means no journey`() = runTest {
        val estimate = TravelTimeManager.estimateRoute("Home", "home")

        assertTrue(estimate is TravelEstimate.Unavailable)
    }

    @Test
    fun `transit is refused outright rather than approximated`() = runTest {
        val estimate = TravelTimeManager.estimateRoute("Leeds", "Manchester", "TRANSIT")

        val reason = (estimate as TravelEstimate.Unavailable).reason
        assertTrue("reason should point at setting it manually", reason.contains("yourself"))
    }

    // --- Trips are only what was actually established ---

    @Test
    fun `a block with a location but no travel time produces no trip`() {
        val trips = TravelTimeManager.extractCommuteTrips(
            listOf(task(location = "Work", originLocation = "Home"))
        )

        assertTrue(trips.isEmpty())
    }

    @Test
    fun `a block with a measured travel time produces a trip with a departure`() {
        val trips = TravelTimeManager.extractCommuteTrips(
            listOf(
                task(
                    id = 1,
                    startTimeMinutes = 540,
                    location = "Work",
                    originLocation = "Home",
                    travelTimeMinutes = 25
                )
            )
        )

        assertEquals(1, trips.size)
        assertEquals(515, trips.single().departureMinutes)
    }

    @Test
    fun `backlog blocks are never journeys`() {
        val trips = TravelTimeManager.extractCommuteTrips(
            listOf(task(location = "Gym", travelTimeMinutes = 20, isBacklog = true))
        )

        assertTrue(trips.isEmpty())
    }

    // --- Travel buffers ---

    @Test
    fun `a block is pushed later when its journey does not fit`() {
        val first = task(id = 1, startTimeMinutes = 540, durationMinutes = 60)
        val second = task(
            id = 2,
            startTimeMinutes = 610,
            location = "Client",
            originLocation = "Office",
            travelTimeMinutes = 30
        )

        val adjusted = AutoSchedulerEngine.insertTravelBuffers(listOf(first, second))
        val moved = adjusted.single { it.id == 2L }

        // First block ends at 600; a 30-minute journey means the earliest arrival is 630.
        assertEquals(630, moved.startTimeMinutes)
    }

    @Test
    fun `a pinned block is left where it is`() {
        val first = task(id = 1, startTimeMinutes = 540, durationMinutes = 60)
        val second = task(
            id = 2,
            startTimeMinutes = 610,
            location = "Client",
            originLocation = "Office",
            travelTimeMinutes = 30,
            isPinned = true
        )

        val adjusted = AutoSchedulerEngine.insertTravelBuffers(listOf(first, second))

        assertEquals(610, adjusted.single { it.id == 2L }.startTimeMinutes)
    }

    @Test
    fun `no travel time means no block is moved`() {
        val first = task(id = 1, startTimeMinutes = 540, durationMinutes = 60)
        val second = task(id = 2, startTimeMinutes = 610, location = "Client", originLocation = "Office")

        val adjusted = AutoSchedulerEngine.insertTravelBuffers(listOf(first, second))

        assertEquals(610, adjusted.single { it.id == 2L }.startTimeMinutes)
    }

    // --- Working windows ---

    @Test
    fun `a normal day is one continuous window`() {
        val slots = AutoSchedulerEngine.findAvailableSlots(emptyList(), 480, 1290)

        assertEquals(1, slots.size)
        assertEquals(480, slots.single().start)
        assertEquals(1290, slots.single().end)
    }

    @Test
    fun `a night shift is scanned either side of midnight`() {
        // 10 PM to 6 AM.
        val slots = AutoSchedulerEngine.findAvailableSlots(emptyList(), 1320, 360)

        assertEquals(2, slots.size)
        assertEquals(1320 to 1440, slots[0].start to slots[0].end)
        assertEquals(0 to 360, slots[1].start to slots[1].end)
    }

    @Test
    fun `a night shift places blocks without crashing on the inverted range`() {
        val backlog = task(id = 1, title = "Stock check", isBacklog = true, durationMinutes = 60)

        val scheduled = AutoSchedulerEngine.autoScheduleDay(
            dateString = "2026-09-04",
            currentScheduled = emptyList(),
            backlogTasks = listOf(backlog),
            dayStartMinutes = 1320,
            dayEndMinutes = 360
        )

        val placed = scheduled.single { it.id == 1L }
        assertTrue(
            "expected a real clock time, got ${placed.startTimeMinutes}",
            placed.startTimeMinutes in 0..1439
        )
    }
}
