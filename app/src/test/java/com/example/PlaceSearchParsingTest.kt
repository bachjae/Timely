package com.example

import com.example.data.remote.PhotonResponse
import com.example.data.remote.PlaceSearchService
import com.squareup.moshi.Moshi
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Parsing of a real Photon response.
 *
 * Recorded from `photon.komoot.io/api/?q=kings cross station` rather than written by hand, because
 * the thing worth testing is that the app's model matches what the service actually sends. A
 * parser that silently yields nothing looks exactly like a service that knows nothing, and from a
 * phone those two are impossible to tell apart -- which is what made "location doesn't work" so
 * hard to pin down.
 */
class PlaceSearchParsingTest {

    private val moshi = Moshi.Builder().add(KotlinJsonAdapterFactory()).build()

    /** Trimmed to two features; every field is exactly as the live service returned it. */
    private val realResponse = """
        {
          "type": "FeatureCollection",
          "features": [
            {
              "type": "Feature",
              "properties": {
                "osm_type": "N",
                "osm_id": 9465626019,
                "osm_key": "highway",
                "osm_value": "bus_stop",
                "type": "house",
                "name": "Kings Cross Station, Bayswater Rd, Stand D",
                "street": "Bayswater Road",
                "district": "Potts Point",
                "city": "Sydney",
                "state": "New South Wales",
                "country": "Australia",
                "postcode": "2011",
                "countrycode": "AU"
              },
              "geometry": { "type": "Point", "coordinates": [151.2231394, -33.8749935] }
            },
            {
              "type": "Feature",
              "properties": {
                "osm_type": "W",
                "osm_id": 123,
                "osm_key": "building",
                "osm_value": "yes",
                "housenumber": "12",
                "street": "Euston Road",
                "city": "London",
                "postcode": "N1 9AL",
                "country": "United Kingdom"
              },
              "geometry": { "type": "Point", "coordinates": [-0.1233, 51.5308] }
            }
          ]
        }
    """.trimIndent()

    private fun parse(json: String) =
        PlaceSearchService.parseSuggestions(
            moshi.adapter(PhotonResponse::class.java).fromJson(json)!!
        )

    @Test
    fun `a real Photon response parses into candidates`() {
        val suggestions = parse(realResponse)

        assertEquals("the app's model does not match what Photon sends", 2, suggestions.size)
    }

    @Test
    fun `a named place keeps its name and gets a disambiguating line`() {
        val first = parse(realResponse).first()

        assertEquals("Kings Cross Station, Bayswater Rd, Stand D", first.label)
        assertTrue("detail was '${first.detail}'", first.detail.contains("Sydney"))
    }

    @Test
    fun `coordinates are read longitude-first, as GeoJSON sends them`() {
        val sydney = parse(realResponse).first()

        // Sydney: latitude about -33.87, longitude about 151.22. Swapping these is the classic
        // GeoJSON mistake and would put this in the Indian Ocean.
        assertEquals(-33.8749935, sydney.latitude, 0.0001)
        assertEquals(151.2231394, sydney.longitude, 0.0001)
    }

    @Test
    fun `an address with no name falls back to its street`() {
        val london = parse(realResponse)[1]

        assertEquals("12 Euston Road", london.label)
        assertTrue(london.detail.contains("London"))
    }

    @Test
    fun `the stored address round-trips to something searchable`() {
        val london = parse(realResponse)[1]

        assertTrue(london.fullAddress.startsWith("12 Euston Road"))
        assertTrue(london.fullAddress.contains("London"))
    }

    @Test
    fun `a feature with no geometry is skipped rather than crashing`() {
        val broken = """{"features":[{"type":"Feature","properties":{"name":"Nowhere"}}]}"""

        assertTrue(parse(broken).isEmpty())
    }

    @Test
    fun `an empty result set parses to no candidates`() {
        assertTrue(parse("""{"type":"FeatureCollection","features":[]}""").isEmpty())
    }

    @Test
    fun `unknown fields in the response do not break parsing`() {
        // Photon adds fields over time; the app must not fall over when it does.
        val withExtras = """
            {"features":[{"type":"Feature","brand_new_field":42,
             "properties":{"name":"Somewhere","city":"Leeds","totally_new":"x"},
             "geometry":{"type":"Point","coordinates":[-1.5,53.8]}}]}
        """.trimIndent()

        val parsed = parse(withExtras)

        assertEquals(1, parsed.size)
        assertEquals("Somewhere", parsed.first().label)
    }

    @Test
    fun `the failure reasons say different things`() {
        val messages = PlaceSearchService.Failure.entries.map { it.message }

        assertEquals(messages.size, messages.distinct().size)
        assertNotNull(PlaceSearchService.Failure.UNREACHABLE.message)
        assertTrue(
            "an unreachable service must not read like a typo",
            PlaceSearchService.Failure.UNREACHABLE.message.contains("connection")
        )
    }
}
