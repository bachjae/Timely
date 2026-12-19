package com.example

import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertWidthIsAtLeast
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.unit.dp
import com.example.ui.viewmodel.Tab
import org.junit.Assert.assertEquals
import org.junit.Test

class QaW3QuickAddA11yTest : UiFlow() {
    override val populate = false

    @Test fun sendButtonIsAButtonWith48dpTargetAndParsedChipIsAnnounced() {
        launch(Tab.TODAY)
        compose.onNode(hasSetTextAction()).performTextInput("gym tomorrow 7-8am")
        settle(800)
        val send = compose.onNodeWithContentDescription("Add")
        send.assertHeightIsAtLeast(48.dp).assertWidthIsAtLeast(48.dp)
        assertEquals(Role.Button, send.fetchSemanticsNode().config[SemanticsProperties.Role])
        compose.onNodeWithContentDescription("Understood as", substring = true).assertExists()
        compose.onNode(hasText("Exercise", substring = true)).assertExists()
    }
}
