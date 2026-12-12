package com.nurva.app.ui.pages

import android.net.Uri
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assertExists
import androidx.compose.ui.test.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.unit.Density
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.nurva.app.ui.theme.NurvaTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class NurvaMosaicPreviewAccessibilityTest {
    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun previewExposesImageDeviceOrderAndActions() {
        composeRule.setContent {
            NurvaTheme(darkTheme = false) {
                NurvaMosaicPreviewDialog(
                    imageUri = Uri.parse("content://com.nurva.test/panorama"),
                    orderedDeviceNames = listOf("Living room", "Bedroom"),
                    screenAspectRatio = 0.45f,
                    onDismiss = {},
                    onConfirm = {},
                )
            }
        }

        composeRule.onNodeWithContentDescription("Panorama image preview").assertExists()
        composeRule.onNodeWithText("1. Living room").assertExists()
        composeRule.onNodeWithText("2. Bedroom").assertExists()
        composeRule.onNodeWithText("Upload panorama").assertExists()
        composeRule.onNodeWithText("Cancel").assertExists()
    }

    @Test
    fun largeTextAndDarkThemeKeepPreviewActionsAvailable() {
        composeRule.setContent {
            CompositionLocalProvider(LocalDensity provides Density(density = 1f, fontScale = 1.6f)) {
                NurvaTheme(darkTheme = true) {
                    NurvaMosaicPreviewDialog(
                        imageUri = Uri.parse("content://com.nurva.test/panorama"),
                        orderedDeviceNames = listOf("Living room", "Bedroom"),
                        screenAspectRatio = 0.45f,
                        onDismiss = {},
                        onConfirm = {},
                    )
                }
            }
        }

        composeRule.onNodeWithText("Preview panorama").assertExists()
        composeRule.onNodeWithText("Upload panorama").assertExists()
        composeRule.onNodeWithText("Cancel").assertExists()
    }
}
