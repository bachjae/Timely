package com.example

import androidx.compose.ui.test.*
import com.example.ui.viewmodel.ProfilePage
import com.example.ui.viewmodel.Tab
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class CodexF6PlacesTest : UiFlow() {
    override val populate = false

    @Test fun savedPlacesSurviveHomeMove() {
        launch(Tab.TODAY)
        val names = listOf("Home", "Work", "Music school")
        fun places() = runBlocking { repo.observePlaces().first() }
        names.forEachIndexed { i, name ->
            planner.savePlace(name, "$i Street", 40.0 + i, -72.0)
            waitFor(name) { places().any { it.name == name } }
        }
        planner.savePlace("Home", "New flat", 50.0, 1.0)
        waitFor("moved") { places().any { it.address == "New flat" } }
        val rows = places()
        assertEquals(3, rows.size)
        assertEquals(listOf(50.0, 41.0, 42.0), names.map { name -> rows.single { it.name == name }.latitude })
        assertEquals(1.0, rows.single { it.name == "Home" }.longitude, 0.0)
    }

    @Test fun reservedNamesWithWhitespace() {
        launch(Tab.TODAY)
        planner.openProfile(true)
        planner.openProfilePage(ProfilePage.PLACES)
        settle()
        val fields = compose.onAllNodes(hasSetTextAction())
        val name = fields[fields.fetchSemanticsNodes().size - 2]
        fields[fields.fetchSemanticsNodes().size - 1].performTextInput("51.5, -0.1")
        settle()
        compose.onNode(hasClickAction() and hasText("51.5, -0.1") and !hasSetTextAction()).performScrollTo().performClick()
        settle()
        compose.onNodeWithText("Save place").assertIsEnabled()
        for (word in listOf("WoRk", "hOME")) {
            name.performTextReplacement(" $word ")
            settle()
            compose.onNodeWithText("Set $word in its slot above.").assertExists()
            compose.onNodeWithText("Save place").assertIsNotEnabled()
        }
    }
}
