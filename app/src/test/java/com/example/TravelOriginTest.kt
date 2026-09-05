package com.example

import com.example.data.local.TaskBlockEntity
import com.example.domain.engine.AutoSchedulerEngine
import com.example.domain.engine.TravelOrigin
import com.example.domain.gamification.GamificationEngine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Working out where a journey starts, rather than asking for it.
 *
 * The defect this covers: travel was only measured when both ends were filled in by hand, so
 * entering just a destination -- which is what everybody does -- produced no journey at all and
 * made the whole location feature look broken.
 */
class TravelOriginTest {

    private fun task(
        id: Long = 0,
        title: String = "Block",
        start: Int = 540,
        duration: Int = 60,
        location: String = "",
        returnsHome: Boolean = false,
        isBacklog: Boolean = false
    ) = TaskBlockEntity(
        id = id,
        title = title,
        dateString = "2026-09-06",
        startTimeMinutes = start,
        durationMinutes = duration,
        bufferMinutes = 0,
        location = location,
        returnsHomeAfter = returnsHome,
        isBacklog = isBacklog
    )

    @Test
    fun `the first block of the day starts from home`() {
        assertEquals(
            TravelOrigin.HOME_LABEL,
            TravelOrigin.forBlock(dayBlocks = emptyList(), startMinutes = 540)
        )
    }

    @Test
    fun `a later block starts from wherever the last one left you`() {
        val gym = task(id = 1, title = "Gym", start = 420, location = "Vauxhall Leisure Centre")

        assertEquals(
            "Vauxhall Leisure Centre",
            TravelOrigin.forBlock(listOf(gym), startMinutes = 600)
        )
    }

    @Test
    fun `heading home afterwards puts the next journey back at home`() {
        val gym = task(id = 1, title = "Gym", start = 420, location = "The gym", returnsHome = true)

        assertEquals(
            TravelOrigin.HOME_LABEL,
            TravelOrigin.forBlock(listOf(gym), startMinutes = 600)
        )
    }

    @Test
    fun `what the user typed always wins`() {
        val gym = task(id = 1, start = 420, location = "The gym")

        assertEquals(
            "Paddington",
            TravelOrigin.forBlock(listOf(gym), 600, explicitOrigin = "Paddington")
        )
    }

    @Test
    fun `a block is not its own predecessor`() {
        val self = task(id = 7, start = 600, location = "The office")

        assertEquals(
            TravelOrigin.HOME_LABEL,
            TravelOrigin.forBlock(listOf(self), startMinutes = 600, excludeId = 7)
        )
    }

    @Test
    fun `blocks with no location are skipped when looking back`() {
        val gym = task(id = 1, title = "Gym", start = 420, location = "The gym")
        val email = task(id = 2, title = "Email", start = 500)

        assertEquals("The gym", TravelOrigin.forBlock(listOf(gym, email), 600))
    }

    @Test
    fun `only earlier blocks count`() {
        val later = task(id = 1, start = 900, location = "The office")

        assertEquals(TravelOrigin.HOME_LABEL, TravelOrigin.forBlock(listOf(later), 600))
    }

    @Test
    fun `unscheduled blocks are never a starting point`() {
        val parked = task(id = 1, start = 420, location = "Somewhere", isBacklog = true)

        assertEquals(TravelOrigin.HOME_LABEL, TravelOrigin.forBlock(listOf(parked), 600))
    }

    @Test
    fun `the description says where and why`() {
        val gym = task(id = 1, title = "Gym", start = 420, location = "The gym")

        assertTrue(TravelOrigin.describe(emptyList(), 540).contains("Home"))
        assertTrue(TravelOrigin.describe(listOf(gym), 600).contains("after Gym"))
    }

    // --- The scheduler agrees with the form ---

    @Test
    fun `the travel pass starts the day at home too`() {
        val office = task(id = 1, title = "Standup", start = 540, location = "The office")

        val adjusted = AutoSchedulerEngine.insertTravelBuffers(listOf(office))

        assertEquals(TravelOrigin.HOME_LABEL, adjusted.single { it.id == 1L }.originLocation)
    }

    @Test
    fun `going home resets the chain for the next block`() {
        val gym = task(id = 1, title = "Gym", start = 420, location = "The gym", returnsHome = true)
        val office = task(id = 2, title = "Work", start = 600, location = "The office")

        val adjusted = AutoSchedulerEngine.insertTravelBuffers(listOf(gym, office))

        assertEquals(TravelOrigin.HOME_LABEL, adjusted.single { it.id == 2L }.originLocation)
    }

    @Test
    fun `without the flag the chain carries on from the last place`() {
        val gym = task(id = 1, title = "Gym", start = 420, location = "The gym")
        val office = task(id = 2, title = "Work", start = 600, location = "The office")

        val adjusted = AutoSchedulerEngine.insertTravelBuffers(listOf(gym, office))

        assertEquals("The gym", adjusted.single { it.id == 2L }.originLocation)
    }

    // --- The score's advice can be acted on ---

    @Test
    fun `every suggestion the score makes names something the app can open`() {
        val stuck = GamificationEngine.HarmonyBreakdown(
            adherence = 100, buffers = 100, rituals = 0, breaks = 40
        )

        val step = stuck.nextStep
        assertNotNull(step)
        assertEquals(GamificationEngine.Kind.RITUAL, step!!.kind)
    }

    @Test
    fun `each shortfall routes somewhere different`() {
        val kinds = listOf(
            GamificationEngine.HarmonyBreakdown(100, 100, 0, 100).nextStep?.kind,
            GamificationEngine.HarmonyBreakdown(100, 100, 100, 0).nextStep?.kind,
            GamificationEngine.HarmonyBreakdown(0, 100, 100, 100).nextStep?.kind,
            GamificationEngine.HarmonyBreakdown(100, 0, 100, 100).nextStep?.kind
        )

        assertEquals(
            listOf(
                GamificationEngine.Kind.RITUAL,
                GamificationEngine.Kind.REST,
                GamificationEngine.Kind.FINISH,
                GamificationEngine.Kind.TRAVEL
            ),
            kinds
        )
    }
}
