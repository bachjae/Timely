package com.example

import androidx.compose.ui.test.ComposeTimeoutException
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import com.github.takahirom.roborazzi.RobolectricDeviceQualifiers
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Walks the real first-run path: a fresh install now starts empty and lands in onboarding, so the
 * app screens are only reachable by actually completing setup. That makes this a smoke test of the
 * whole flow as well as a screenshot baseline.
 */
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

    /**
     * Waits for a tagged node to exist, then acts on it.
     *
     * `waitForIdle` settles composition and animations, but it does not cover the round trip this
     * app makes on nearly every action: a write to Room, a Flow emission, a StateFlow update, and
     * only then a recomposition. A tap issued immediately after the previous one can therefore
     * land before the screen it targets exists -- which is machine-speed dependent, so it passes
     * locally and fails on a CI runner.
     *
     * The failure also names the tag. A bare `performClick` on a missing node throws an
     * AssertionError whose message says nothing about which node was missing, which makes a CI-only
     * failure very hard to place.
     */
    private fun awaitNode(testTag: String): SemanticsNodeInteraction {
        try {
            composeTestRule.waitUntil(timeoutMillis = NODE_TIMEOUT_MILLIS) {
                composeTestRule.onAllNodesWithTag(testTag).fetchSemanticsNodes().isNotEmpty()
            }
        } catch (e: ComposeTimeoutException) {
            throw AssertionError("No node tagged '$testTag' appeared within ${NODE_TIMEOUT_MILLIS}ms", e)
        }
        return composeTestRule.onNodeWithTag(testTag)
    }

    private fun tap(testTag: String) {
        awaitNode(testTag).performClick()
        composeTestRule.waitForIdle()
    }

    private fun type(testTag: String, text: String) {
        awaitNode(testTag).performTextInput(text)
        composeTestRule.waitForIdle()
    }

    @Test
    fun captureAllScreens() {
        // --- First-run setup ---
        capture("0a_onboarding_welcome")

        tap("onboarding_primary")
        capture("0b_onboarding_calendar")

        // Skip connecting: the test grants no calendar permission and has no network, and
        // skipping is the path plenty of first runs take anyway.
        tap("onboarding_skip")
        capture("0c_onboarding_hours")

        tap("onboarding_primary")
        capture("0d_onboarding_notifications")

        tap("onboarding_primary")
        type("onboarding_task_title", "Draft the Q3 planning doc")
        capture("0e_onboarding_first_task")

        tap("onboarding_primary")
        tap("onboarding_habit_walk")
        tap("onboarding_habit_read")
        capture("0f_onboarding_habits")

        tap("onboarding_primary")
        capture("0g_onboarding_summary")

        // --- The app proper, entered by finishing setup ---
        // Finishing writes to the database and the gate only flips once that comes back through
        // the flow, which waitForIdle does not cover -- so wait for the app's nav to actually exist.
        tap("onboarding_primary")
        // Finishing setup writes to the database; the gate only flips once that returns through
        // the flow. awaitNode covers this for every subsequent step too.
        awaitNode("nav_tab_today")
        capture("1_today_screen")

        // The task editor, which is where a block is actually created. Captured because the Save
        // button used to render below the bottom of the screen with no way to scroll to it.
        tap("fab_add_task")
        type("input_task_title", "Review the design doc")
        capture("1b_add_task_dialog")
        tap("btn_more_options")
        capture("1c_add_task_more_options")
        tap("btn_cancel_task")

        tap("nav_tab_calendar")
        capture("2_calendar_screen")

        tap("nav_tab_timmy")
        capture("3_timmy_screen")

        tap("timmy_tab_wardrobe")
        capture("3b_timmy_wardrobe")

        tap("timmy_tab_contract")
        capture("3c_timmy_contract")

        tap("nav_tab_stats")
        capture("4_analytics_screen")

        tap("nav_tab_settings")
        capture("5_settings_screen")

        // Connected-calendars hub, opened from Today's overflow menu (the settings entry point
        // sits below the fold in a lazy list, so it isn't composed for the test to reach).
        tap("nav_tab_today")
        tap("btn_today_overflow")
        capture("5b_today_overflow_menu")
        tap("btn_top_sync_hub")
        capture("6_sync_hub")
        tap("btn_close_sync_hub")

        // Habits: routed off Today's overflow rather than the nav, so it needs its own path here.
        tap("btn_today_overflow")
        tap("btn_open_habits")
        capture("7_habits_screen")
    }
}

/** How long a screen gets to appear before the step is considered genuinely broken. */
private const val NODE_TIMEOUT_MILLIS = 10_000L
