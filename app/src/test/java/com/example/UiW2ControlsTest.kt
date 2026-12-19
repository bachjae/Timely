package com.example

import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.example.ui.components.Stepper
import com.example.ui.components.ToggleRow
import com.example.ui.theme.TimelyTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Editor controls speak for themselves: one labelled switch, steppers that say what they change. */
class UiW2ControlsTest : ScreenshotTest() {
    override val populate = false

    @Test fun toggleIsOneSwitchAndSteppersAreNamed() {
        // State lives outside composition, so every recomposition reads the latest value.
        val on = mutableStateOf(false)
        val minutes = mutableIntStateOf(30)
        compose.setContent {
            TimelyTheme {
                Column {
                    ToggleRow("All day", on.value, { on.value = it })
                    Stepper(minutes.intValue, { minutes.intValue = it }, 5..600, 5, "duration") { "$it min" }
                }
            }
        }
        compose.onNodeWithText("All day").performClick()
        compose.waitForIdle()
        assertTrue(on.value)
        compose.onNode(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Switch)).assertIsDisplayed()
        compose.onNodeWithContentDescription("Increase duration").performClick()
        compose.waitForIdle()
        assertEquals(35, minutes.intValue)
        compose.onNodeWithContentDescription("Decrease duration").performClick()
        compose.waitForIdle()
        assertEquals(30, minutes.intValue)
    }
}
