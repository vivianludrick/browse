package com.vivianludrick.browse.ui.browser

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Public
import com.vivianludrick.browse.Features
import com.vivianludrick.browse.ui.theme.BrowseMotion
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.rounded.ChevronLeft
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import com.vivianludrick.browse.ui.components.CircleButton
import com.vivianludrick.browse.ui.components.floatingSurface
import com.vivianludrick.browse.ui.theme.BrowseTheme
import com.vivianludrick.browse.ui.theme.BrowseTokens
import com.vivianludrick.browse.util.UrlUtil

/**
 * Floating controls over the page (DESIGN.md §9.1): back (only when there is somewhere to go
 * back to; otherwise the URL pill takes its space), the URL pill, the page ⇄ AI toggle, and the
 * tab count.
 */
@Composable
internal fun FloatingControls(
  url: String,
  secure: Boolean,
  tabCount: Int,
  canGoBack: Boolean,
  showingAi: Boolean,
  onBack: () -> Unit,
  onOpenSearch: () -> Unit,
  onOpenMenu: () -> Unit,
  onToggleAi: () -> Unit,
  onOpenTabs: () -> Unit,
  modifier: Modifier = Modifier,
) {
  Row(
    modifier
      .fillMaxWidth()
      .windowInsetsPadding(WindowInsets.navigationBars)
      .padding(start = BrowseTokens.Space.screen, end = BrowseTokens.Space.screen, bottom = BrowseTokens.Space.md),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    AnimatedVisibility(
      visible = canGoBack,
      enter = expandHorizontally(BrowseMotion.enter(BrowseTokens.Motion.medium)) + fadeIn(BrowseMotion.enter(BrowseTokens.Motion.medium)),
      exit = shrinkHorizontally(BrowseMotion.exit()) + fadeOut(BrowseMotion.exit()),
    ) {
      Row {
        CircleButton(Icons.Rounded.ChevronLeft, "Back", onBack, size = BrowseTokens.Size.floatingControl)
        Spacer(Modifier.width(BrowseTokens.Space.md))
      }
    }
    UrlPill(url, secure, showingAi, onOpenSearch, onOpenMenu, Modifier.weight(1f))
    if (Features.AI_ASSISTANT) {
    Spacer(Modifier.width(BrowseTokens.Space.md))
    CircleButton(
      icon = if (showingAi) Icons.Rounded.Public else Icons.Rounded.AutoAwesome,
      contentDescription = if (showingAi) "Back to the page" else "Ask AI about this page",
      onClick = onToggleAi,
      size = BrowseTokens.Size.floatingControl,
      contentColor = if (showingAi) BrowseTheme.colors.textPrimary else BrowseTheme.colors.accent,
    )
    }
    Spacer(Modifier.width(BrowseTokens.Space.md))
    TabCountButton(tabCount, onOpenTabs)
  }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
/** Tap or swipe up: search drawer (edit address / open something). Long-press: options menu. */
private fun UrlPill(url: String, secure: Boolean, ai: Boolean, onOpenSearch: () -> Unit, onOpenMenu: () -> Unit, modifier: Modifier = Modifier) {
  val colors = BrowseTheme.colors
  val openSearch by rememberUpdatedState(onOpenSearch)
  Row(
    modifier
      .height(BrowseTokens.Size.floatingControl)
      .floatingSurface(BrowseTokens.Shape.pill, colors.fieldSubtle)
      .pointerInput(Unit) {
        val threshold = BrowserDimens.swipeUpThreshold.toPx()
        var total = 0f
        var fired = false
        detectVerticalDragGestures(
          onDragStart = { total = 0f; fired = false },
          onVerticalDrag = { change, dy ->
            change.consume()
            total += dy
            if (!fired && total < -threshold) { fired = true; openSearch() }
          },
        )
      }
      .combinedClickable(
        role = Role.Button,
        onClickLabel = "Edit address or search",
        onLongClickLabel = "Open menu",
        onLongClick = onOpenMenu,
        onClick = onOpenSearch,
      )
      .padding(horizontal = BrowseTokens.Space.lg),
    horizontalArrangement = Arrangement.Center,
    verticalAlignment = Alignment.CenterVertically,
  ) {
    Icon(
      when {
        ai -> Icons.Rounded.AutoAwesome
        secure -> Icons.Rounded.Lock
        else -> Icons.Outlined.Info
      },
      contentDescription = when {
        ai -> "AI for this tab"
        secure -> "Secure connection"
        else -> "Connection not secure"
      },
      modifier = Modifier.size(BrowserDimens.lockIcon),
      tint = if (ai) colors.accent else colors.textSecondary,
    )
    Spacer(Modifier.width(BrowseTokens.Space.sm))
    Text(
      UrlUtil.displayHost(url),
      style = MaterialTheme.typography.bodyLarge,
      color = colors.textPrimary,
      maxLines = 1,
      overflow = TextOverflow.Ellipsis,
    )
  }
}

@Composable
private fun TabCountButton(count: Int, onClick: () -> Unit) {
  val colors = BrowseTheme.colors
  val label = if (count == 1) "1 open tab" else "$count open tabs"
  Box(
    Modifier.size(BrowseTokens.Size.floatingControl)
      .floatingSurface(BrowseTokens.Shape.circle, colors.card)
      .clickable(role = Role.Button, onClickLabel = "Show tabs", onClick = onClick)
      .semantics { contentDescription = label },
    contentAlignment = Alignment.Center,
  ) {
    Box(
      Modifier.size(BrowserDimens.tabCountBox)
        .border(BrowserDimens.tabCountStroke, colors.textPrimary, RoundedCornerShape(BrowserDimens.tabCountRadius))
        .clearAndSetSemantics {},
      contentAlignment = Alignment.Center,
    ) {
      Text(
        if (count > 99) "99+" else count.toString(),
        style = MaterialTheme.typography.labelMedium,
        color = colors.textPrimary,
        maxLines = 1,
      )
    }
  }
}
