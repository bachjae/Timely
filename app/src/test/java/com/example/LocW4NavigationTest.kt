package com.example

import com.example.data.remote.LatLng
import com.example.domain.navigation.LaneDirection
import com.example.domain.navigation.LaneGuidance
import com.example.ui.viewmodel.GuidanceUi
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LocW4NavigationTest {
    @Test fun etaRequiresLivePosition() {
        val pending = GuidanceUi()
        assertFalse(pending.showEta)
        val live = pending.copy(position = LatLng(51.5, -0.1))
        assertTrue(live.showEta)
        assertFalse(live.copy(gpsLost = true).showEta)
    }

    @Test fun arrivalClearsNavigationWarnings() {
        val arrived = GuidanceUi(gpsLost = true, rerouting = true, speedKmh = 10).onArrival()
        assertTrue(arrived.arrived)
        assertFalse(arrived.gpsLost)
        assertFalse(arrived.rerouting)
        assertNull(arrived.speedKmh)
    }

    @Test fun compactMergeDirections() {
        assertEquals(LaneDirection.MERGE_LEFT, LaneDirection.parse("mergeToLeft"))
        assertEquals(LaneDirection.MERGE_RIGHT, LaneDirection.parse("mergeRight"))
    }

    @Test fun unknownIsNeverAnActiveArrow() {
        val lanes = LaneGuidance.fromComponents(listOf(
            Triple(true, listOf("none"), null),
            Triple(true, listOf("none", "right"), null)
        ))
        assertNull(lanes.first().activeDirection)
        assertEquals(LaneDirection.RIGHT, lanes.last().activeDirection)
    }
}
