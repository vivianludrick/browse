package com.vivianludrick.browse.baselineprofile

import androidx.benchmark.macro.junit4.BaselineProfileRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.uiautomator.By
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.Until
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Records the hot paths users hit first (docs/ARCHITECTURE.md §3.6): cold start, the tab
 * switcher (open, scroll), and the search drawer (open, type). Run: `mise run baseline-profile`.
 *
 * Compose re-creates accessibility nodes on recomposition, so elements are always looked up
 * fresh (never held), scrolling uses coordinate swipes, and a missing element skips that step
 * instead of failing the whole run.
 */
@RunWith(AndroidJUnit4::class)
class BaselineProfileGenerator {
  @get:Rule val rule = BaselineProfileRule()

  @Test
  fun generate() =
    rule.collect(
      packageName = "com.vivianludrick.browse",
      includeInStartupProfile = true,
      maxIterations = 4,
      stableIterations = 2,
    ) {
      pressHome()
      startActivityAndWait()

      // Tab switcher: open, scroll the grid, come back.
      if (device.tapDesc("open tab")) {
        device.waitForIdle()
        device.scrollDown(times = 3)
        device.scrollUp(times = 3)
        device.pressBack()
        device.waitForIdle()
      }

      // Search drawer: open from the URL pill (or the new-tab field) and type.
      if (device.tapDesc("Edit address") || device.tapText("Search or type a URL")) {
        device.wait(Until.hasObject(By.clazz("android.widget.EditText")), TIMEOUT_MS)
        runCatching { device.findObject(By.clazz("android.widget.EditText"))?.text = "wiki" }
        device.waitForIdle()
        device.pressBack()
        device.pressBack()
        device.waitForIdle()
      }
    }

  private fun UiDevice.tapDesc(fragment: String): Boolean =
    runCatching {
        wait(Until.hasObject(By.descContains(fragment)), TIMEOUT_MS)
        findObject(By.descContains(fragment))?.click() != null
      }
      .getOrDefault(false)

  private fun UiDevice.tapText(text: String): Boolean =
    runCatching { findObject(By.text(text))?.click() != null }.getOrDefault(false)

  private fun UiDevice.scrollDown(times: Int) = repeat(times) { swipe(displayWidth / 2, displayHeight * 3 / 4, displayWidth / 2, displayHeight / 4, SWIPE_STEPS) }

  private fun UiDevice.scrollUp(times: Int) = repeat(times) { swipe(displayWidth / 2, displayHeight / 4, displayWidth / 2, displayHeight * 3 / 4, SWIPE_STEPS) }

  private companion object {
    const val TIMEOUT_MS = 3_000L
    const val SWIPE_STEPS = 20
  }
}
