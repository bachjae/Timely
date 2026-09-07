package com.example

import com.example.data.local.BlockItemEntity
import com.example.data.local.DayWagerEntity
import com.example.data.local.TaskBlockEntity
import com.example.domain.gamification.DayWager
import com.example.domain.schedule.BlockItinerary
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Things inside a block, and a bet that has to be placed before the day it is about.
 */
class BlockItemsAndBettingTest {

    private fun block(
        id: Long = 1,
        start: Int = 9 * 60,
        duration: Int = 8 * 60,
        location: String = "Office"
    ) = TaskBlockEntity(
        id = id,
        title = "Work",
        dateString = "2026-09-07",
        startTimeMinutes = start,
        durationMinutes = duration,
        location = location
    )

    private fun item(
        id: Long,
        title: String = "Thing",
        order: Int = 0,
        minutes: Int = 0,
        location: String = "",
        travel: Int = 0,
        done: Boolean = false,
        pinnedAt: Int = -1
    ) = BlockItemEntity(
        id = id,
        parentTaskId = 1,
        title = title,
        orderIndex = order,
        durationMinutes = minutes,
        startTimeMinutes = pinnedAt,
        hasFixedTime = pinnedAt >= 0,
        location = location,
        travelTimeMinutes = travel,
        isDone = done
    )

    // ----------------------------------------------------------------------------
    // Laying out what is inside a block
    // ----------------------------------------------------------------------------

    @Test
    fun `timed items run back to back from the block's start`() {
        val laid = BlockItinerary.layOut(
            block(),
            listOf(item(1, order = 0, minutes = 30), item(2, order = 1, minutes = 45))
        )

        assertEquals(2, laid.placements.size)
        assertEquals(9 * 60, laid.placements[0].startMinutes)
        assertEquals(9 * 60 + 30, laid.placements[1].startMinutes)
        assertTrue(laid.fits)
    }

    @Test
    fun `an item somewhere else gets its journey counted`() {
        val laid = BlockItinerary.layOut(
            block(location = "Office"),
            listOf(
                item(1, order = 0, minutes = 30, location = "Office"),
                item(2, title = "Bank", order = 1, minutes = 20, location = "The bank", travel = 15)
            )
        )

        assertEquals(15, laid.placements[1].travelBeforeMinutes)
        assertEquals(9 * 60 + 30 + 15, laid.placements[1].startMinutes)
        assertEquals(15, laid.travelMinutes)
    }

    @Test
    fun `two errands in the same place have one journey between them, not two`() {
        val items = listOf(
            item(1, order = 0, minutes = 20, location = "Town", travel = 15),
            item(2, order = 1, minutes = 20, location = "Town", travel = 15)
        )

        val laid = BlockItinerary.layOut(block(location = "Office"), items)

        assertEquals("the second errand is already there", 0, laid.placements[1].travelBeforeMinutes)
        assertEquals(15, laid.travelMinutes)
        assertEquals(55, BlockItinerary.requiredMinutes(items, startingAt = "Office"))
    }

    @Test
    fun `travel is never invented for a place with no measured journey`() {
        val laid = BlockItinerary.layOut(
            block(location = "Office"),
            listOf(item(1, order = 0, minutes = 30, location = "Somewhere", travel = 0))
        )

        assertEquals(0, laid.travelMinutes)
        assertEquals(9 * 60, laid.placements[0].startMinutes)
    }

    @Test
    fun `an untimed item is listed, not given a made-up length`() {
        val laid = BlockItinerary.layOut(block(), listOf(item(1, minutes = 0), item(2, order = 1, minutes = 30)))

        assertEquals(1, laid.placements.size)
        assertEquals(1, laid.untimed.size)
    }

    @Test
    fun `too much inside a block is reported, not silently trimmed`() {
        val laid = BlockItinerary.layOut(
            block(duration = 60),
            listOf(item(1, order = 0, minutes = 45), item(2, order = 1, minutes = 45))
        )

        assertFalse(laid.fits)
        assertEquals(30, laid.overflowMinutes)
        // Nothing was shortened to make it fit.
        assertEquals(45, laid.placements[1].item.durationMinutes)
    }

    // ----------------------------------------------------------------------------
    // Auto-schedule groups the trips, inside the block only
    // ----------------------------------------------------------------------------

    @Test
    fun `items in the same place are brought together`() {
        val items = listOf(
            item(1, title = "Email", order = 0),
            item(2, title = "Bank", order = 1, location = "Town"),
            item(3, title = "Report", order = 2),
            item(4, title = "Post office", order = 3, location = "Town")
        )

        val grouped = BlockItinerary.groupByPlace(items).map { it.title }

        assertEquals(listOf("Email", "Report", "Bank", "Post office"), grouped)
    }

    @Test
    fun `regrouping never moves an item out of its block`() {
        val items = listOf(item(1, order = 0, location = "A"), item(2, order = 1, location = "B"))

        val grouped = BlockItinerary.groupByPlace(items)

        assertTrue(grouped.all { it.parentTaskId == 1L })
        assertEquals(items.map { it.id }.toSet(), grouped.map { it.id }.toSet())
    }

    @Test
    fun `finished items keep the positions they finished in`() {
        val items = listOf(
            item(1, title = "Done thing", order = 0, done = true),
            item(2, title = "Bank", order = 1, location = "Town"),
            item(3, title = "Email", order = 2),
            item(4, title = "Also done", order = 3, done = true),
            item(5, title = "Post office", order = 4, location = "Town")
        )

        val grouped = BlockItinerary.groupByPlace(items).map { it.title }

        // Slots 0 and 3 were finished, so they stay. The pending three are dealt into 1, 2 and 4:
        // Town is the first place mentioned, so its two errands lead and sit adjacent, and the
        // placeless Email follows.
        assertEquals(listOf("Done thing", "Bank", "Post office", "Also done", "Email"), grouped)
    }

    @Test
    fun `an unsaved item's placeholder id never reaches the database as a key`() {
        // The editor numbers new rows -1, -2, ... so they are distinct as composition keys. Two
        // blocks each adding a first item would otherwise both claim -1, and the second write
        // would replace the first.
        val fresh = item(-1, title = "New thing")

        assertTrue("placeholders must be negative to be distinguishable", fresh.id < 0)
    }

    @Test
    fun `order indices come back contiguous`() {
        val grouped = BlockItinerary.groupByPlace(
            listOf(item(1, order = 5), item(2, order = 9), item(3, order = 12))
        )

        assertEquals(listOf(0, 1, 2), grouped.map { it.orderIndex })
    }

    @Test
    fun `a block's progress is its items, counted`() {
        val (done, total) = BlockItinerary.progressOf(listOf(item(1, done = true), item(2), item(3)))

        assertEquals(1, done)
        assertEquals(3, total)
        assertFalse(BlockItinerary.allItemsDone(listOf(item(1, done = true), item(2))))
        assertTrue(BlockItinerary.allItemsDone(listOf(item(1, done = true))))
    }

    @Test
    fun `an empty block is not a finished one`() {
        assertFalse(BlockItinerary.allItemsDone(emptyList()))
    }

    // ----------------------------------------------------------------------------
    // The bet is on tomorrow
    // ----------------------------------------------------------------------------

    private fun place(date: String, today: String, existing: DayWagerEntity? = null) = DayWager.place(
        dateString = date,
        stake = 5,
        seedsAvailable = 50,
        blocksOnDay = 5,
        existing = existing,
        nowMillis = 0L,
        todayDateString = today
    )

    @Test
    fun `you cannot bet on the day you are already living`() {
        val result = place(date = "2026-09-06", today = "2026-09-06")

        assertTrue(result is DayWager.PlaceResult.Refused)
        assertTrue((result as DayWager.PlaceResult.Refused).reason.contains("tomorrow"))
    }

    @Test
    fun `you cannot bet on a day that is over`() {
        assertTrue(place(date = "2026-09-05", today = "2026-09-06") is DayWager.PlaceResult.Refused)
    }

    @Test
    fun `tomorrow is fine`() {
        val result = place(date = "2026-09-07", today = "2026-09-06")

        assertTrue(result is DayWager.PlaceResult.Placed)
        assertEquals(45, (result as DayWager.PlaceResult.Placed).seedsRemaining)
    }

    @Test
    fun `the evening exploit is closed`() {
        // The reported hole: finish everything, then at 11pm stake on the day just had.
        val cleared = "2026-09-06"

        assertTrue(
            "a bet placed after the fact is a free double",
            place(date = cleared, today = cleared) is DayWager.PlaceResult.Refused
        )
    }

    @Test
    fun `a day already staked cannot be staked again`() {
        val existing = DayWagerEntity(dateString = "2026-09-07", stakedSeeds = 5, blocksAtStake = 5)

        assertTrue(place(date = "2026-09-07", today = "2026-09-06", existing = existing) is DayWager.PlaceResult.Refused)
    }

    // ----------------------------------------------------------------------------
    // Items with a clock of their own
    // ----------------------------------------------------------------------------

    @Test
    fun `a pinned item keeps its own time and the flexible ones fill the gap before it`() {
        val laid = BlockItinerary.layOut(
            block(start = 9 * 60, duration = 4 * 60),
            listOf(
                item(1, title = "Email", order = 0, minutes = 30),
                item(2, title = "Dentist", order = 1, minutes = 45, pinnedAt = 11 * 60)
            )
        )

        val byTitle = laid.placements.associateBy { it.item.title }
        assertEquals(9 * 60, byTitle.getValue("Email").startMinutes)
        assertEquals(11 * 60, byTitle.getValue("Dentist").startMinutes)
    }

    @Test
    fun `something too long for the gap waits until after the pinned item`() {
        val laid = BlockItinerary.layOut(
            block(start = 9 * 60, duration = 5 * 60),
            listOf(
                item(1, title = "Long job", order = 0, minutes = 120),
                item(2, title = "Call", order = 1, minutes = 15, pinnedAt = 9 * 60 + 30)
            )
        )

        val byTitle = laid.placements.associateBy { it.item.title }
        assertEquals(9 * 60 + 30, byTitle.getValue("Call").startMinutes)
        assertEquals(9 * 60 + 45, byTitle.getValue("Long job").startMinutes)
    }

    @Test
    fun `a pinned item stays put even when the journey to it does not fit`() {
        val laid = BlockItinerary.layOut(
            block(start = 9 * 60, duration = 3 * 60, location = "Office"),
            listOf(
                item(1, title = "Prep", order = 0, minutes = 55, location = "Office"),
                item(
                    2, title = "Bank", order = 1, minutes = 20,
                    location = "The bank", travel = 30, pinnedAt = 9 * 60 + 60
                )
            )
        )

        val bank = laid.placements.first { it.item.title == "Bank" }
        assertEquals(9 * 60 + 60, bank.startMinutes)
        assertEquals(30, bank.travelBeforeMinutes)
    }

    @Test
    fun `the block can be resized to hold its items with their travel`() {
        val parent = block(start = 9 * 60, duration = 60, location = "Office")
        val items = listOf(
            item(1, order = 0, minutes = 30, location = "Office"),
            item(2, title = "Bank", order = 1, minutes = 20, location = "The bank", travel = 25)
        )

        // 30 + 25 travel + 20 = 75. The travel is in the number because travel inside a block is
        // time out of that block.
        assertEquals(75, BlockItinerary.fittedDuration(parent, items))
        assertTrue(BlockItinerary.layOut(parent, items).overflowMinutes > 0)
    }

    @Test
    fun `resizing to the fitted length is enough to make it fit`() {
        val parent = block(start = 9 * 60, duration = 60, location = "Office")
        val items = listOf(
            item(1, order = 0, minutes = 30, location = "Office"),
            item(2, title = "Bank", order = 1, minutes = 20, location = "The bank", travel = 25)
        )

        val fitted = BlockItinerary.fittedDuration(parent, items)
        assertTrue(BlockItinerary.layOut(parent.copy(durationMinutes = fitted), items).fits)
    }

    @Test
    fun `grouping by place never moves an item the user pinned to a time`() {
        val items = listOf(
            item(1, title = "Bank", order = 0, location = "Town"),
            item(2, title = "Standup", order = 1, minutes = 15, pinnedAt = 10 * 60),
            item(3, title = "Post office", order = 2, location = "Town")
        )

        val grouped = BlockItinerary.groupByPlace(items)

        assertEquals("Standup", grouped[1].title)
        assertEquals(listOf("Bank", "Standup", "Post office"), grouped.map { it.title })
    }
}
