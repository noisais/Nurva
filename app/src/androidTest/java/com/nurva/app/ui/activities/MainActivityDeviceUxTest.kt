package com.nurva.app.ui.activities

import androidx.compose.ui.test.assertExists
import androidx.compose.ui.test.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class MainActivityDeviceUxTest {
    @get:Rule
    val composeRule = createAndroidComposeRule<MainActivity>()

    @Test
    fun mainNavigationHasScreenReaderLabels() {
        assertTrue(composeRule.onAllNodesWithText("Home").fetchSemanticsNodes().isNotEmpty())
        composeRule.onNodeWithContentDescription("Account and groups").assertExists()
    }

    @Test
    fun settingsExplainBackgroundBatteryRestrictions() {
        composeRule.onNodeWithContentDescription("Settings").performClick()
        composeRule.onNodeWithText("Background synchronization").assertExists()
        composeRule.onNodeWithText(
            "Android may delay or stop automatic wallpaper sync to save battery."
        ).assertExists()
    }
}
