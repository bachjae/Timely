package com.example

import androidx.activity.BackEventCompat
import androidx.activity.ComponentDialog
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.junit4.createComposeRule
import com.example.ui.components.TimelySheet
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowDialog

/** System Back on a sheet's sub-page returns to the parent page instead of closing the sheet. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class SheetBackTest {
    @get:Rule val compose = createComposeRule()

    @Test fun backOnASubPageGoesUpAndThenCloses() {
        var open by mutableStateOf(true)
        var page by mutableStateOf<String?>("Calendars")
        compose.setContent {
            if (open) TimelySheet("Profile", { open = false }, onBack = page?.let { { page = null } }) {
                Text(page ?: "Main")
            }
        }
        compose.waitForIdle()
        val dialog = ShadowDialog.getLatestDialog() as ComponentDialog
        val back = dialog.onBackPressedDispatcher

        // Predictive gesture: start, progress, commit.
        compose.runOnIdle {
            back.dispatchOnBackStarted(BackEventCompat(0f, 0f, 0f, BackEventCompat.EDGE_LEFT))
            back.dispatchOnBackProgressed(BackEventCompat(10f, 0f, .5f, BackEventCompat.EDGE_LEFT))
            back.onBackPressed()
        }
        compose.waitForIdle()
        assertEquals(null, page)
        assertTrue("sheet should stay open on the sub-page back", open)

        // On the main page Back closes the sheet.
        compose.runOnIdle { back.onBackPressed() }
        compose.mainClock.advanceTimeBy(2_000)
        compose.waitForIdle()
        assertEquals(false, open)
    }
}
