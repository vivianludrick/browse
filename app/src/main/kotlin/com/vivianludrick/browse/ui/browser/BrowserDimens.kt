package com.vivianludrick.browse.ui.browser

import androidx.compose.ui.unit.dp
import com.vivianludrick.browse.ui.theme.BrowseTokens

/**
 * Component sizes from DESIGN.md §9.1 / §9.2 that have no slot in [BrowseTokens] yet. Kept here
 * because ui/theme is outside this workstream; candidates to move into Tokens.kt.
 */
internal object BrowserDimens {
  /** Page-load progress line under the status bar. */
  val progressBar = 2.dp
  /** Lock / info glyph in the URL pill and menu URL field. */
  val lockIcon = 16.dp
  /** Rounded square outline inside the tab-count button. */
  val tabCountBox = 22.dp
  val tabCountStroke = 1.5.dp
  val tabCountRadius = 6.dp
  /** Text-size slider. */
  val sliderTrack = 32.dp
  val sliderThumb = 28.dp
  val sliderRing = 3.dp
  /** Full-width Settings button in the menu sheet (52 dp, same as round actions). */
  val settingsButton = BrowseTokens.Size.roundAction
  /** Vertical drag on the URL pill that counts as "swipe up". */
  val swipeUpThreshold = 24.dp
  /** Scroll distance in one direction that hides (down) or shows (up) the floating controls. */
  val scrollHideThreshold = 32.dp

  /** Search drawer height over a page: the same 65 % cap as the new-tab screen's drawer. */
  const val drawerHeightFraction = 0.65f
}
