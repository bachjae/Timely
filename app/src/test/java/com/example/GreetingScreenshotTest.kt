package com.example

import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import com.github.takahirom.roborazzi.RobolectricDeviceQualifiers
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = RobolectricDeviceQualifiers.Pixel8, sdk = [34])
class GreetingScreenshotTest {

    @get:Rule
    val composeTestRule = createAndroidComposeRule<MainActivity>()

    @Test
    fun captureAllScreens() {
        composeTestRule.waitForIdle()

        // 1. Today Screen
        composeTestRule.onRoot().captureRoboImage(filePath = "src/test/screenshots/1_today_screen.png")

        // 2. Time-Blocked Calendar Screen
        composeTestRule.onNodeWithTag("nav_tab_calendar").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onRoot().captureRoboImage(filePath = "src/test/screenshots/2_calendar_screen.png")

        // 3. Timmy Screen (center nav tab -- mood, energy, seed dock)
        composeTestRule.onNodeWithTag("nav_tab_timmy").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onRoot().captureRoboImage(filePath = "src/test/screenshots/3_timmy_screen.png")

        // 4. Analytics Screen
        composeTestRule.onNodeWithTag("nav_tab_stats").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onRoot().captureRoboImage(filePath = "src/test/screenshots/4_analytics_screen.png")

        // 5. Settings Screen
        composeTestRule.onNodeWithTag("nav_tab_settings").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onRoot().captureRoboImage(filePath = "src/test/screenshots/5_settings_screen.png")
    }
}
