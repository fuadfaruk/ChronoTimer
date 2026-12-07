package com.example

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ResponsiveLayoutTest {

  @get:Rule
  val composeTestRule = createAndroidComposeRule<MainActivity>()

  @Test
  @Config(qualifiers = "w412dp-h915dp-port")
  fun `portrait phone stopwatch dial clears top bar and bottom bar before and after laps`() {
    composeTestRule.mainClock.autoAdvance = false
    composeTestRule.mainClock.advanceTimeBy(1000L)

    composeTestRule.onNodeWithTag("nav_tab_stopwatch").performClick()
    composeTestRule.mainClock.advanceTimeBy(1000L)

    val topBarBounds = composeTestRule.onNodeWithTag("main_top_app_bar").getBoundsInRoot()
    val bottomBarBounds = composeTestRule.onNodeWithTag("main_bottom_nav_bar").getBoundsInRoot()
    val dialBounds = composeTestRule.onNodeWithTag("stopwatch_dial").getBoundsInRoot()
    val startBtnBounds = composeTestRule.onNodeWithTag("stopwatch_start_pause_btn").getBoundsInRoot()

    assertTrue(
      "Stopwatch dial top (${dialBounds.top}) must be below TopAppBar bottom (${topBarBounds.bottom})",
      dialBounds.top >= topBarBounds.bottom
    )
    assertTrue(
      "Stopwatch button bottom (${startBtnBounds.bottom}) must be above NavigationBar top (${bottomBarBounds.top})",
      startBtnBounds.bottom <= bottomBarBounds.top
    )

    // Start stopwatch, record a lap, pause, and verify dial still stays strictly below TopAppBar
    composeTestRule.onNodeWithTag("stopwatch_start_pause_btn").performClick()
    composeTestRule.mainClock.advanceTimeBy(500L)
    composeTestRule.onNodeWithTag("stopwatch_lap_btn").performClick()
    composeTestRule.mainClock.advanceTimeBy(600L)
    composeTestRule.onNodeWithTag("stopwatch_start_pause_btn").performClick()
    composeTestRule.mainClock.advanceTimeBy(600L)

    val dialBoundsWithLaps = composeTestRule.onNodeWithTag("stopwatch_dial").getBoundsInRoot()
    assertTrue(
      "Stopwatch dial top with laps (${dialBoundsWithLaps.top}) must remain below TopAppBar bottom (${topBarBounds.bottom})",
      dialBoundsWithLaps.top >= topBarBounds.bottom
    )
  }

  @Test
  @Config(qualifiers = "w320dp-h568dp-port")
  fun `narrow phone stopwatch dial and controls fit within screen without clipping`() {
    composeTestRule.mainClock.autoAdvance = false
    composeTestRule.mainClock.advanceTimeBy(1000L)

    composeTestRule.onNodeWithTag("nav_tab_stopwatch").performClick()
    composeTestRule.mainClock.advanceTimeBy(1000L)

    val topBarBounds = composeTestRule.onNodeWithTag("main_top_app_bar").getBoundsInRoot()
    val bottomBarBounds = composeTestRule.onNodeWithTag("main_bottom_nav_bar").getBoundsInRoot()
    val dialBounds = composeTestRule.onNodeWithTag("stopwatch_dial").getBoundsInRoot()
    val resetBtnBounds = composeTestRule.onNodeWithTag("stopwatch_reset_btn").getBoundsInRoot()
    val lapBtnBounds = composeTestRule.onNodeWithTag("stopwatch_lap_btn").getBoundsInRoot()

    assertTrue(
      "Dial top (${dialBounds.top}) must be below TopAppBar bottom (${topBarBounds.bottom})",
      dialBounds.top >= topBarBounds.bottom
    )
    assertTrue(
      "Lap button bottom (${lapBtnBounds.bottom}) must be above NavigationBar top (${bottomBarBounds.top})",
      lapBtnBounds.bottom <= bottomBarBounds.top
    )
    assertTrue("Reset button left (${resetBtnBounds.left}) must be >= 0.dp", resetBtnBounds.left >= 0.dp)
    assertTrue("Lap button right (${lapBtnBounds.right}) must be <= 320.dp", lapBtnBounds.right <= 320.dp)
  }

  @Test
  @Config(qualifiers = "w800dp-h360dp-land")
  fun `landscape phone uses navigation rail and keeps stopwatch and interval unobstructed`() {
    composeTestRule.mainClock.autoAdvance = false
    composeTestRule.mainClock.advanceTimeBy(1000L)

    composeTestRule.onNodeWithTag("main_nav_rail").assertIsDisplayed()
    composeTestRule.onNodeWithTag("nav_tab_stopwatch").performClick()
    composeTestRule.mainClock.advanceTimeBy(1000L)

    val topBarBounds = composeTestRule.onNodeWithTag("main_top_app_bar").getBoundsInRoot()
    val railBounds = composeTestRule.onNodeWithTag("main_nav_rail").getBoundsInRoot()
    val dialBounds = composeTestRule.onNodeWithTag("stopwatch_dial").getBoundsInRoot()
    val startBtnBounds = composeTestRule.onNodeWithTag("stopwatch_start_pause_btn").getBoundsInRoot()

    assertTrue(
      "Dial top (${dialBounds.top}) must be below TopAppBar bottom (${topBarBounds.bottom})",
      dialBounds.top >= topBarBounds.bottom
    )
    assertTrue(
      "Dial left (${dialBounds.left}) must be right of NavigationRail (${railBounds.right})",
      dialBounds.left >= railBounds.right
    )
    assertTrue(
      "Start button bottom (${startBtnBounds.bottom}) must fit within 360.dp",
      startBtnBounds.bottom <= Dp(360f)
    )

    composeTestRule.onNodeWithTag("nav_tab_interval").performClick()
    composeTestRule.mainClock.advanceTimeBy(1000L)
    composeTestRule.onNodeWithTag("interval_start_pause_btn").assertIsDisplayed()
  }

  @Test
  @Config(qualifiers = "w1024dp-h768dp-land")
  fun `tablet uses navigation rail and renders all tabs cleanly`() {
    composeTestRule.mainClock.autoAdvance = false
    composeTestRule.mainClock.advanceTimeBy(1000L)

    composeTestRule.onNodeWithTag("main_nav_rail").assertIsDisplayed()

    composeTestRule.onNodeWithTag("nav_tab_stopwatch").performClick()
    composeTestRule.mainClock.advanceTimeBy(1000L)
    val topBarBounds = composeTestRule.onNodeWithTag("main_top_app_bar").getBoundsInRoot()
    val railBounds = composeTestRule.onNodeWithTag("main_nav_rail").getBoundsInRoot()
    val dialBounds = composeTestRule.onNodeWithTag("stopwatch_dial").getBoundsInRoot()
    assertTrue(dialBounds.top >= topBarBounds.bottom)
    assertTrue(dialBounds.left >= railBounds.right)

    composeTestRule.onNodeWithTag("nav_tab_interval").performClick()
    composeTestRule.mainClock.advanceTimeBy(1000L)
    composeTestRule.onNodeWithTag("interval_start_pause_btn").assertIsDisplayed()

    composeTestRule.onNodeWithTag("nav_tab_presets").performClick()
    composeTestRule.mainClock.advanceTimeBy(1000L)
    composeTestRule.onNodeWithTag("add_custom_preset_fab").assertIsDisplayed()
  }
}
