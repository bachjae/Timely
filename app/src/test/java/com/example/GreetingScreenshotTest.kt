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

    private fun capture(name: String) {
        composeTestRule.waitForIdle()
        composeTestRule.onRoot().captureRoboImage(filePath = "src/test/screenshots/$name.png")
    }

    private fun tap(testTag: String) {
        composeTestRule.onNodeWithTag(testTag).performClick()
        composeTestRule.waitForIdle()
    }

    @Test
    fun captureAllScreens() {
        capture("1_today_screen")

        tap("nav_tab_calendar")
        capture("2_calendar_screen")

        tap("nav_tab_timmy")
        capture("3_timmy_screen")

        // Timmy's other two tabs -- wardrobe economy and the daily contract.
        tap("timmy_tab_wardrobe")
        capture("3b_timmy_wardrobe")

        tap("timmy_tab_contract")
        capture("3c_timmy_contract")

        tap("nav_tab_stats")
        capture("4_analytics_screen")

        tap("nav_tab_settings")
        capture("5_settings_screen")

        // Connected-calendars hub, opened from Today's header (the settings entry point sits
        // below the fold in a lazy list, so it isn't composed for the test to reach).
        tap("nav_tab_today")
        tap("btn_top_sync_hub")
        capture("6_sync_hub")
        tap("btn_close_sync_hub")

        // Habits: routed off Today rather than the nav, so it needs its own path here.
        tap("btn_open_habits")
        capture("7_habits_screen")
    }
}
