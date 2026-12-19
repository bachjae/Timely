package com.example

import androidx.compose.ui.test.*
import com.example.ui.viewmodel.Tab
import org.junit.Assert.*
import org.junit.Test

class CodexF5EditorTest : UiFlow() {
    override val populate = false

    @Test fun manualChoiceSurvivesRetitling() {
        launch(Tab.TODAY)
        planner.editTask(com.example.data.local.TaskBlockEntity(title = "Draft", dateString = com.example.domain.time.Dates.today(), startTimeMinutes = 720, durationMinutes = 30))
        settle()
        val title = compose.onNode(hasSetTextAction() and hasText("Draft"))
        title.performTextReplacement("Client meeting")
        settle()
        compose.onNodeWithText("Health").performScrollTo().performClick()
        settle()
        compose.onNode(hasSetTextAction() and hasText("Client meeting")).performTextReplacement("Dinner with friends")
        settle()
        compose.onNodeWithText("Save").performClick()
        waitFor("edited category") { tasks().isNotEmpty() }
        assertEquals("Dinner with friends", tasks().single().title)
        assertEquals("Health", tasks().single().category)
    }

    @Test fun automaticCategoryTracksTitle() {
        launch(Tab.TODAY)
        planner.editTask(com.example.data.local.TaskBlockEntity(title = "Client meeting",
            dateString = com.example.domain.time.Dates.today(), startTimeMinutes = 720, durationMinutes = 30))
        settle()
        compose.onNode(hasSetTextAction() and hasText("Client meeting")).performTextReplacement("Dentist")
        settle()
        compose.onNodeWithText("Save").performClick()
        waitFor("automatic category") { tasks().isNotEmpty() }
        assertEquals("Health", tasks().single().category)
    }
}
