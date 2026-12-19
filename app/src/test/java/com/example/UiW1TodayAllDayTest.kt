package com.example

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onAllNodesWithText
import com.example.data.local.TaskBlockEntity
import com.example.domain.time.Dates
import com.example.ui.viewmodel.Tab
import kotlinx.coroutines.runBlocking
import org.junit.Test
import org.robolectric.annotation.Config

/** All-day imports, a very long title and 1.5x text on the Today screen. */
@Config(sdk = [34], qualifiers = "w360dp-h740dp-xhdpi", fontScale = 1.5f)
class UiW1TodayAllDayTest : ScreenshotTest() {
    override val populate = false

    @Test fun allDayBannerDoesNotReplaceTheNextRealEvent() {
        val minute = Dates.nowMinutesOfDay()
        val today = Dates.today()
        runBlocking {
            repo.insertTask(TaskBlockEntity(title = "Bank holiday", dateString = today, startTimeMinutes = 0, durationMinutes = 1440, calendarSource = "ICS_IMPORT"))
            repo.insertTask(TaskBlockEntity(title = "Quarterly planning review with the whole extended leadership team and partners", dateString = today,
                startTimeMinutes = maxOf(0, minute - 5), durationMinutes = 120, location = "The Long Named Conference Centre, Level 14, North Wing"))
        }
        shoot("UiW1_allday", Tab.TODAY)
        compose.onNodeWithText("In progress").assertIsDisplayed()
        compose.onAllNodesWithText("All day").fetchSemanticsNodes().let { check(it.size == 1) { "all-day label only on the banner row, got ${it.size}" } }
    }
}
