package com.example

import androidx.compose.ui.test.*
import androidx.work.testing.WorkManagerTestInitHelper
import com.example.domain.ai.ModelManager
import com.example.ui.viewmodel.Tab
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Assert.*
import org.junit.Test

class CodexF3OfferTest : UiFlow() {
    override val populate = false

    @Test fun settingsDownloadAndCancel() {
        WorkManagerTestInitHelper.initializeTestWorkManager(app)
        launch(Tab.TODAY)
        planner.openProfile(true)
        planner.openProfilePage(com.example.ui.viewmodel.ProfilePage.SETTINGS)
        settle()
        assertEquals(ModelManager.State.NotDownloaded, planner.aiState.value)
        compose.onNodeWithText("Download smart model").performScrollTo().performClick()
        settle()
        assertTrue(planner.aiState.value is ModelManager.State.Downloading)
        compose.onNodeWithText("Cancel download").performScrollTo().performClick()
        waitFor("cancelled") { planner.aiState.value == ModelManager.State.NotDownloaded }
        compose.onNodeWithText("Download smart model").assertExists()
    }

    @Test fun offerVisibility() {
        launch(Tab.TODAY)
        fun shown(expected: Boolean) {
            settle()
            val offer = compose.onNodeWithText("Turn on smart AI")
            if (expected) offer.assertExists() else offer.assertDoesNotExist()
        }
        shown(true)
        planner.ai.setEnabled(false)
        shown(false)
        planner.ai.setEnabled(true)
        shown(true)
        // Drive UI states without copying a 1.6 GB model into the Robolectric sandbox.
        @Suppress("UNCHECKED_CAST")
        val state = ModelManager::class.java.getDeclaredField("_state").apply { isAccessible = true }
            .get(planner.ai) as MutableStateFlow<ModelManager.State>
        for (value in listOf(ModelManager.State.Importing(100), ModelManager.State.Ready(1597913616L))) {
            state.value = value
            shown(false)
            state.value = ModelManager.State.NotDownloaded
            shown(true)
        }
        compose.onNodeWithContentDescription("Hide").performClick()
        shown(false)
        assertTrue(planner.ai.offerDismissed)
    }
}
