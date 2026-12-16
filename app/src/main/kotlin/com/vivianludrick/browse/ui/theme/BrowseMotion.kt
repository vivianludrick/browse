package com.vivianludrick.browse.ui.theme

import androidx.compose.animation.ContentTransform
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import com.vivianludrick.browse.ui.theme.BrowseTokens.Motion

/** Ready-made transitions so every screen moves the same way (DESIGN.md §8). */
object BrowseMotion {
  fun <T> enter(duration: Int = Motion.long): FiniteAnimationSpec<T> = tween(duration, easing = Motion.enterEasing)

  fun <T> exit(duration: Int = Motion.exit): FiniteAnimationSpec<T> = tween(duration, easing = Motion.exitEasing)

  fun <T> standard(duration: Int = Motion.medium): FiniteAnimationSpec<T> = tween(duration, easing = Motion.easing)

  /** Material shared-axis X: small slide + fade-through. For moving deeper/shallower in a hierarchy. */
  fun sharedAxisX(forward: Boolean): ContentTransform {
    val sign = if (forward) 1 else -1
    val shift = { width: Int -> sign * width / SHARED_AXIS_DIVISOR }
    return (slideInHorizontally(standard(), shift) +
      fadeIn(tween(Motion.medium - FADE_OUT, delayMillis = FADE_OUT, easing = Motion.enterEasing))) togetherWith
      (slideOutHorizontally(standard()) { -shift(it) } + fadeOut(tween(FADE_OUT, easing = Motion.exitEasing)))
  }

  /**
   * Screen push/pop, Android-style "slide over": the incoming screen slides in fully opaque ON
   * TOP of the outgoing one, which shifts back a little (parallax). Nothing cross-fades, so there's
   * no mid-transition dip where both screens are half transparent. Pop is the exact mirror, with
   * the outgoing screen kept on top (z-index) as it slides away.
   */
  fun slideOver(push: Boolean): ContentTransform {
    val parallax = { width: Int -> width / PARALLAX_DIVISOR }
    return if (push) {
      slideInHorizontally(enter()) { it } togetherWith slideOutHorizontally(enter()) { -parallax(it) }
    } else {
      (slideInHorizontally(enter()) { -parallax(it) } togetherWith slideOutHorizontally(enter()) { it })
        .apply { targetContentZIndex = -1f }
    }
  }

  /**
   * Tab switcher as a layer over the page: opening, the overview fades/scales in ON TOP while the
   * page stays fully visible beneath; closing, it fades/scales away on top while the page is
   * already there. Only one layer ever changes opacity, so there's no cross-fade dip and nothing
   * is lifted out of either screen.
   */
  fun overlay(opening: Boolean): ContentTransform =
    if (opening) {
      (fadeIn(enter(Motion.medium)) + scaleIn(enter(Motion.medium), initialScale = OVERLAY_SCALE)) togetherWith
        fadeOut(tween(Motion.medium), targetAlpha = 1f) // the page stays fully visible underneath
    } else {
      (EnterTransition.None togetherWith (fadeOut(exit()) + scaleOut(exit(), targetScale = OVERLAY_SCALE)))
        .apply { targetContentZIndex = -1f }
    }

  /** Bottom-anchored chrome (floating controls). */
  val chromeEnter: EnterTransition = slideInVertically(enter(Motion.medium)) { it } + fadeIn(enter(Motion.medium))
  val chromeExit: ExitTransition = slideOutVertically(exit()) { it } + fadeOut(exit())

  /** Small in-place appear/disappear (footers, badges). */
  val quickEnter: EnterTransition = fadeIn(standard(Motion.short))
  val quickExit: ExitTransition = fadeOut(standard(Motion.short))

  private const val OVERLAY_SCALE = 0.94f
  private const val PARALLAX_DIVISOR = 4 // outgoing screen shifts ~25 %
  private const val SHARED_AXIS_DIVISOR = 10 // ~40 dp on a phone, like Material's 30 dp
  private const val FADE_OUT = 90 // Material fade-through: old content fades out first
}
