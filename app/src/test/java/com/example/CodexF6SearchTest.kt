package com.example

import androidx.compose.ui.test.*
import com.example.data.remote.*
import com.example.ui.screens.PlaceSearchField
import com.example.ui.theme.TimelyTheme
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class CodexF6SearchTest : UiFlow() {
    override val populate = false

    // Replace only Retrofit endpoints. Keep the real debounce, service and field state.
    private fun replaceEndpoint(name: String, replacement: Any): () -> Unit {
        val service = OpenStreetMapGeocodingService
        val delegate = service.javaClass.getDeclaredField(name + "\$delegate")
            .apply { isAccessible = true }.get(service) as Lazy<*>
        val original = delegate.value
        val field = delegate.javaClass.getDeclaredField("_value").apply { isAccessible = true }
        field.set(delegate, replacement)
        return { field.set(delegate, original) }
    }

    @Test fun submittedSearchCannotOverwriteNewerInput() {
        val started = CompletableDeferred<Unit>()
        val response = CompletableDeferred<List<NominatimPlace>>()
        var requests = 0
        val undoPhoton = replaceEndpoint("photon", object : PhotonApi {
            override suspend fun suggest(query: String, limit: Int, lat: Double?, lon: Double?) = PhotonResponse(emptyList())
        })
        val undoFull = replaceEndpoint("geocodingApi", object : OpenStreetMapNominatimApi {
            override suspend fun searchPlace(query: String, format: String, addressDetails: Int, limit: Int,
                viewBox: String?, bounded: Int?): List<NominatimPlace> {
                requests++
                started.complete(Unit)
                return response.await()
            }

            override suspend fun reverse(lat: Double, lon: Double, format: String, zoom: Int) =
                NominatimPlace(displayName = "Pier, Bay")
        })
        try {
            compose.setContent {
                TimelyTheme { androidx.compose.foundation.layout.Column { PlaceSearchField("Address", "", emptyList(), onPick = {}, onClear = {}) } }
            }
            val field = compose.onNode(hasSetTextAction())
            field.performTextInput("1 Old Road")
            settle()
            assertEquals(0, requests)
            compose.onNodeWithText("Search full addresses for “1 Old Road”").performClick()
            waitFor("submitted lookup") { started.isCompleted }
            field.performTextReplacement("2 New Road")
            settle()
            response.complete(listOf(NominatimPlace(displayName = "Old bakery, Town", lat = "51", lon = "1")))
            settle()
            compose.onNodeWithText("Old bakery", substring = true).assertDoesNotExist()
            compose.onNodeWithText("Search full addresses for “2 New Road”").assertExists()
            assertEquals(1, requests)
            val reverse = runBlocking { OpenStreetMapGeocodingService.reverse(LatLng(51.0, 1.0)) }
            assertEquals("Pier, Bay", reverse?.formattedAddress)
        } finally {
            undoFull()
            undoPhoton()
        }
    }
}
