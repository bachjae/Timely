package com.example

import androidx.compose.ui.test.*
import com.example.data.local.*
import com.example.domain.time.Dates
import com.example.ui.viewmodel.Tab
import java.time.LocalDate
import kotlinx.coroutines.runBlocking
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import org.junit.Assert.*
import org.junit.Test

class CodexF8LifecycleTest : UiFlow() {
    override val populate = false

    @Test fun returnTripLifecycle() {
        val event = TaskBlockEntity(title = "Dinner", dateString = Dates.today(), startTimeMinutes = 1410,
            durationMinutes = 45, location = "Pier", latitude = 51.55, longitude = 0.1)
        MockWebServer().use { server ->
            server.start()
            repeat(30) {
                server.enqueue(MockResponse.Builder().body("""{"trip":{"summary":{"time":1020,"length":8}}}""").build())
            }
            val url = server.url("/").toString()
            runBlocking {
                repo.updateSettings { it.copy(routingServerUrl = url) }
                repo.savePlace(SavedPlaceEntity(name = "Home", address = "Flat", latitude = 51.5, longitude = 0.0))
            }
            launch(Tab.TODAY)
            waitFor("Home and routing") { planner.places.value.isNotEmpty() && planner.settings.value?.routingServerUrl == url }
            fun synced(n: Int) = tasks().size == n && planner.tasks.value.toSet() == tasks().toSet()
            fun leg() = tasks().single { it.title == "Back home" }
            planner.saveTask(event, returnHome = true)
            waitFor("added") { synced(2) && planner.chrome.value.toast?.message == "Block added" }
            val parent = tasks().single { it.title == "Dinner" }
            assertEquals(parent.id, leg().parentTaskId)
            assertEquals(17, leg().travelTimeMinutes)
            assertEquals(LocalDate.parse(event.dateString).plusDays(1).toString(), leg().dateString)
            assertEquals(32, leg().startTimeMinutes)
            planner.savePlace("Home", "New flat", 51.51, 0.2)
            waitFor("new destination") { synced(2) && leg().formattedAddress == "New flat" }
            assertEquals(0.2, leg().longitude!!, 0.0)
            planner.deleteTask(parent)
            waitFor("deleted") { synced(0) && planner.chrome.value.toast?.message == "Block deleted" }
            planner.chrome.value.toast!!.undo!!.invoke()
            waitFor("restored") { synced(2) }
            assertEquals(tasks().single { it.title == "Dinner" }.id, leg().parentTaskId)
            planner.saveTask(parent, returnHome = false)
            waitFor("off") { synced(1) && planner.chrome.value.toast?.message == "Block updated" }
            assertEquals("Dinner", tasks().single().title)
            planner.saveTask(parent, returnHome = true)
            waitFor("on") { synced(2) }
            planner.moveToBacklog(parent)
            waitFor("backlog") { synced(1) && planner.chrome.value.toast?.message == "Moved to Backlog" }
            assertTrue(tasks().single().isBacklog)
            planner.chrome.value.toast!!.undo!!.invoke()
            waitFor("back on calendar") { synced(2) }
            planner.completeWrapup("finished", listOf(parent))
            waitFor("wrapped up") { synced(1) && tasks().single().isBacklog }
            assertEquals(parent.id, tasks().single().id)
        }
    }

    @Test fun homeCoordinatesCannotOfferTripEvenUnderAlias() {
        runBlocking {
            repo.savePlace(SavedPlaceEntity(name = "Home", address = "Flat", latitude = 51.5, longitude = 0.0))
        }
        launch(Tab.TODAY)
        waitFor("home") { planner.places.value.isNotEmpty() }
        planner.editTask(TaskBlockEntity(title = "Nap", dateString = Dates.today(), startTimeMinutes = 720,
            durationMinutes = 30, location = "My flat", latitude = 51.5, longitude = 0.0))
        settle()
        compose.onNodeWithText("Get there by").assertExists()
        compose.onNodeWithText("Head home after").assertDoesNotExist()
    }

    @Test fun weeklyImportCannotAcquireReturnLeg() {
        val feed = """
            BEGIN:VEVENT
            UID:weekly-dinner
            SUMMARY:Dinner
            LOCATION:Pier
            DTSTART:20371210T180000
            DTEND:20371210T190000
            RRULE:FREQ=WEEKLY;COUNT=2
            END:VEVENT
        """.trimIndent()
        val importer = com.example.domain.engine.IcsCalendarImporter
        val occurrences = importer.toTaskBlocks(importer.parseIcs(feed), 0L, Long.MAX_VALUE)
        assertEquals(2, occurrences.size)
        MockWebServer().use { server ->
            server.start()
            server.enqueue(MockResponse.Builder().body("""{"trip":{"summary":{"time":1020,"length":8}}}""").build())
            val url = server.url("/").toString()
            val key = runBlocking {
                repo.updateSettings { it.copy(routingServerUrl = url) }
                repo.savePlace(SavedPlaceEntity(name = "Home", address = "Flat", latitude = 51.5, longitude = 0.0))
                repo.insertTask(occurrences.first())
            }
            launch(Tab.TODAY)
            waitFor("import loaded") {
                planner.places.value.isNotEmpty() && planner.settings.value?.routingServerUrl == url &&
                    planner.tasks.value.any { it.id == key }
            }
            val located = tasks().single().copy(latitude = 51.55, longitude = 0.1)
            planner.saveTask(located, returnHome = true)
            waitFor("calendar edit saved") { planner.chrome.value.toast?.message == "Block updated" }
            assertEquals(listOf("Dinner"), tasks().map { it.title })
        }
    }
}
