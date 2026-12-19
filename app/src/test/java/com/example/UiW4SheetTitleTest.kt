package com.example

import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.height
import com.example.ui.components.TimelySheet
import com.example.ui.theme.TimelyTheme
import org.junit.Assert.assertTrue
import org.junit.Test

/** A long sheet title at 1.5x font scale wraps instead of being clipped to a 48dp row. */
class UiW4SheetTitleTest : ScreenshotTest() {
    @Test fun longTitleIsNotClipped() {
        val title = "A very long sheet title that must wrap onto several lines instead of being clipped, because a larger font scale needs more than one fixed 48dp row to show every word of it"
        compose.setContent {
            CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, 1.5f)) {
                TimelyTheme { TimelySheet(title, {}) { } }
            }
        }
        compose.waitForIdle()
        val h = compose.onNodeWithText(title).getUnclippedBoundsInRoot().let { it.bottom - it.top }
        assertTrue("title height $h should show 3+ lines", h > 72.dp)
    }
}
