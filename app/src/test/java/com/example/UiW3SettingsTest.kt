package com.example

import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.text.AnnotatedString
import com.example.ui.viewmodel.ProfilePage
import com.example.ui.viewmodel.Tab
import org.junit.Test

/** Settings and Places copy and fields. One test per class (own JVM), as for the other UI flows. */
abstract class UiW3SettingsFlow : UiFlow() {
    override val populate = false

    protected fun open(page: ProfilePage) {
        launch(Tab.TODAY)
        planner.openProfile(true)
        planner.openProfilePage(page)
        settle()
    }
}

class UiW3SettingsTest : UiW3SettingsFlow() {
    /** Saving the trimmed name used to rewrite the field, eating the space before a surname. */
    @Test fun nameFieldKeepsSpacesWhileTyping() {
        open(ProfilePage.SETTINGS)
        val name = hasSetTextAction() and hasContentDescription("Your name")
        compose.onNode(name).performTextClearance()
        compose.onNode(name).performTextInput("Ann ")
        settle()
        compose.onNode(name).performTextInput("Lee")
        settle()
        compose.onNode(name).assert(SemanticsMatcher.expectValue(SemanticsProperties.EditableText, AnnotatedString("Ann Lee")))
    }
}

class UiW3RoutingAddressTest : UiW3SettingsFlow() {
    @Test fun insecureRoutingAddressExplainsWhySaveIsOff() {
        open(ProfilePage.SETTINGS)
        val message = "The address needs to start with https://"
        compose.onNodeWithText(message).assertDoesNotExist()
        val server = hasSetTextAction() and hasContentDescription("Valhalla server")
        compose.onNode(server).performScrollTo().performTextClearance()
        compose.onNode(server).performTextInput("http://x.test")
        settle()
        compose.onNodeWithText(message).assertExists()
    }
}

class UiW3EmptyPlacesTest : UiW3SettingsFlow() {
    @Test fun emptyHabitsAndPlacesExplain() {
        open(ProfilePage.HABITS)
        compose.onNodeWithText("No habits yet. Add one below to build a streak.").assertExists()
        planner.openProfilePage(ProfilePage.PLACES)
        settle()
        compose.onNodeWithText("Nothing saved yet. Add places like Gym or School below.").assertExists()
    }
}
