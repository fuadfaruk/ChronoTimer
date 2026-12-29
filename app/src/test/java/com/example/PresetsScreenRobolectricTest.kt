package com.example

import android.app.Application
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import com.example.model.IntervalConfig
import com.example.model.IntervalStep
import com.example.ui.screens.PresetsScreen
import com.example.ui.theme.MyApplicationTheme
import com.example.viewmodel.ChronoViewModel
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class PresetsScreenRobolectricTest {

  @get:Rule
  val composeRule = createComposeRule()

  @Test
  fun `remove preset controls are only visible in edit mode`() {
    val app = ApplicationProvider.getApplicationContext<Application>()
    val vm = ChronoViewModel(app)
    vm.addCustomPreset("Custom Essay", 1800L, "Custom", 0xFF00E5FFL)
    val customTimerId = vm.customPresets.value.first().id
    vm.saveCustomIntervalPreset(
      IntervalConfig(
        id = "custom_flow_1",
        name = "Custom Flow",
        repeatCount = 1,
        isCustom = true,
        steps = listOf(IntervalStep(id = "s1", name = "Focus", durationSeconds = 300))
      ),
      selectAfterSave = false
    )

    composeRule.setContent {
      MyApplicationTheme(darkTheme = true, dynamicColor = false) {
        PresetsScreen(viewModel = vm)
      }
    }

    // Default browsing mode: remove/delete controls must NOT exist
    composeRule.onNodeWithTag("presets_edit_mode_btn").assertIsDisplayed()
    composeRule.onNodeWithTag("presets_remove_defaults_btn").assertDoesNotExist()
    composeRule.onNodeWithTag("delete_timer_preset_$customTimerId").assertDoesNotExist()
    composeRule.onNodeWithTag("delete_timer_preset_preset_pomodoro").assertDoesNotExist()
    composeRule.onNodeWithTag("delete_interval_preset_custom_flow_1").assertDoesNotExist()
    composeRule.onNodeWithTag("edit_timer_preset_$customTimerId").assertDoesNotExist()
    composeRule.onNodeWithTag("edit_interval_preset_custom_flow_1").assertDoesNotExist()

    // Enter Edit Mode: edit and remove controls appear
    composeRule.onNodeWithTag("presets_edit_mode_btn").performClick()
    composeRule.waitForIdle()

    composeRule.onNodeWithTag("presets_edit_done_btn").assertIsDisplayed()
    composeRule.onNodeWithTag("presets_remove_defaults_btn").assertIsDisplayed()
    composeRule.onNodeWithTag("edit_timer_preset_$customTimerId").assertIsDisplayed()
    composeRule.onNodeWithTag("delete_timer_preset_$customTimerId").assertIsDisplayed()
    composeRule.onNodeWithTag("edit_interval_preset_custom_flow_1").assertIsDisplayed()
    composeRule.onNodeWithTag("delete_interval_preset_custom_flow_1").assertIsDisplayed()

    // Exit Edit Mode: remove/delete controls are hidden again
    composeRule.onNodeWithTag("presets_edit_done_btn").performClick()
    composeRule.waitForIdle()

    composeRule.onNodeWithTag("presets_edit_mode_btn").assertIsDisplayed()
    composeRule.onNodeWithTag("presets_remove_defaults_btn").assertDoesNotExist()
    composeRule.onNodeWithTag("delete_timer_preset_$customTimerId").assertDoesNotExist()
    composeRule.onNodeWithTag("delete_interval_preset_custom_flow_1").assertDoesNotExist()
  }

  @Test
  fun `updateCustomPreset updates existing custom timer preset`() {
    val app = ApplicationProvider.getApplicationContext<Application>()
    val vm = ChronoViewModel(app)
    vm.addCustomPreset("Drafting", 1500L, "Study", 0xFF00E5FFL)
    val id = vm.customPresets.value.first().id

    vm.updateCustomPreset(
      presetId = id,
      title = "Final Revision",
      durationSeconds = 3600L,
      category = "Custom",
      colorHex = 0xFFFF9100L
    )

    val updated = vm.customPresets.value.first { it.id == id }
    assertEquals("Final Revision", updated.title)
    assertEquals(3600L, updated.durationSeconds)
    assertEquals("Custom", updated.category)
    assertEquals(0xFFFF9100L, updated.colorHex)
  }
}
