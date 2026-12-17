package com.example

import com.example.domain.navigation.LaneDirection
import com.example.domain.navigation.LaneGuidance
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LaneGuidanceTest {

    @Test fun `parses lane components left to right`() {
        val lanes = LaneGuidance.fromComponents(
            listOf(
                Triple(true, listOf("left"), "left"),
                Triple(true, listOf("left", "straight"), "left"),
                Triple(false, listOf("straight"), null),
                Triple(false, listOf("right"), null)
            )
        )
        assertEquals(4, lanes.size)
        assertEquals(listOf(LaneDirection.LEFT, LaneDirection.STRAIGHT), lanes[1].directions)
        assertEquals(LaneDirection.LEFT, lanes[1].activeDirection)
        assertTrue(lanes[0].recommended && !lanes[2].recommended)
        assertEquals("Use the two left lanes", LaneGuidance.summary(lanes))
    }

    @Test fun `no recommended lane means no bar`() {
        assertTrue(LaneGuidance.fromComponents(listOf(Triple(false, listOf("straight"), null))).isEmpty())
        assertTrue(LaneGuidance.fromComponents(emptyList()).isEmpty())
    }

    @Test fun `summaries`() {
        fun lanes(vararg rec: Boolean) = LaneGuidance.fromComponents(rec.map { Triple(it, listOf("straight"), null) })
        assertEquals("Use the right lane", LaneGuidance.summary(lanes(false, false, true)))
        assertEquals("Use lanes 2–3 of 10 from the left", LaneGuidance.summary(lanes(false, true, true, false, false, false, false, false, false, false)))
        assertEquals("Use lane 2 of 3 from the left", LaneGuidance.summary(lanes(false, true, false)))
    }

    @Test fun `direction strings`() {
        assertEquals(LaneDirection.SLIGHT_RIGHT, LaneDirection.parse("slight right"))
        assertEquals(LaneDirection.UTURN, LaneDirection.parse("uturn"))
        assertEquals(LaneDirection.UNKNOWN, LaneDirection.parse("none"))
    }
}
