package com.example

import com.example.data.remote.LatLng
import com.example.data.remote.OpenStreetMapGeocodingService
import com.example.data.remote.coordinateSearch
import com.example.domain.location.Locations
import org.junit.Assert.*
import org.junit.Test

class LocW1LocationTest {
    @Test fun nearbyBiasRejectsStaleFutureAndInvalidFixes() {
        val point = LatLng(0.0, 0.0)
        val now = 1_000_000L
        assertTrue(Locations.usableFix(point, now - 300_000, now))
        assertFalse(Locations.usableFix(point, now - 300_001, now))
        assertTrue(Locations.usableFix(point, now + 60_000, now))
        assertFalse(Locations.usableFix(point, now + 60_001, now))
        assertFalse(Locations.usableFix(LatLng(Double.NaN, 0.0), now, now))
        assertFalse(Locations.usableFix(LatLng(0.0, 181.0), now, now))
    }

    @Test fun addressSuffixesAreNotCoordinates() {
        assertNull(coordinateSearch("12F, 34"))
        assertNull(coordinateSearch("12, 34D"))
        val pin = requireNotNull(coordinateSearch(" -.5, +1.25 "))
        assertEquals(-0.5, pin.latitude, 0.0)
        assertEquals(1.25, pin.longitude, 0.0)
    }

    @Test fun nearbyViewBoxStaysWithinWorldBounds() {
        val service = OpenStreetMapGeocodingService
        assertEquals("179.25,90.0,180.0,89.25", service.nearbyViewBox(LatLng(89.75, 179.75)))
        assertEquals("-180.0,-89.25,-179.25,-90.0", service.nearbyViewBox(LatLng(-89.75, -179.75)))
        assertEquals("-1.5,51.5,-0.5,50.5", service.nearbyViewBox(LatLng(51.0, -1.0)))
    }
}
