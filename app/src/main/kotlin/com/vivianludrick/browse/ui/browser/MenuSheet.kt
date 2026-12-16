package com.vivianludrick.browse.ui.browser

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.outlined.DesktopWindows
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Extension
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.StarOutline
import androidx.compose.material.icons.rounded.Translate
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import com.vivianludrick.browse.data.model.BrowserSettings
import com.vivianludrick.browse.ui.components.DragHandle
import com.vivianludrick.browse.ui.theme.BrowseTheme
import com.vivianludrick.browse.ui.theme.BrowseTokens
import com.vivianludrick.browse.util.UrlUtil
import kotlin.math.roundToInt
import kotlinx.coroutines.launch

/** Everything the menu sheet can do. Actions that leave the sheet are run after it hides. */
internal class MenuActions(
  val onEditUrl: () -> Unit,
  val onCopyUrl: () -> Unit,
  val onTextZoom: (Int) -> Unit,
  val onToggleExtensions: () -> Unit,
  val onToggleDesktop: () -> Unit,
  val onToggleAdBlock: () -> Unit,
  val onToggleDark: () -> Unit,
  val onBookmark: () -> Unit,
  val onOpenBookmarks: () -> Unit,
  val onShare: () -> Unit,
  val onTranslate: () -> Unit,
  val onFind: () -> Unit,
  val onDownloads: () -> Unit,
  val onHistory: () -> Unit,
  val onSettings: () -> Unit,
)

/** Which engine-dependent controls to show (engine.supports(...)). */
internal data class MenuFeatures(
  val extensions: Boolean,
  val desktopMode: Boolean,
  val contentBlocking: Boolean,
  val forceDark: Boolean,
  val findInPage: Boolean,
)

private const val TEXT_ZOOM_MIN = 50
private const val TEXT_ZOOM_MAX = 200
private const val TEXT_ZOOM_STEP = 10

/** Menu sheet (DESIGN.md §9.2). */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun MenuSheet(
  url: String,
  desktopMode: Boolean,
  bookmarked: Boolean,
  settings: BrowserSettings,
  features: MenuFeatures,
  actions: MenuActions,
  onDismiss: () -> Unit,
) {
  val colors = BrowseTheme.colors
  val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
  val scope = rememberCoroutineScope()
  fun dismissThen(action: () -> Unit): () -> Unit = {
    scope.launch { sheetState.hide() }.invokeOnCompletion {
      onDismiss()
      action()
    }
  }

  ModalBottomSheet(
    onDismissRequest = onDismiss,
    sheetState = sheetState,
    shape = BrowseTokens.Shape.sheetTop,
    containerColor = colors.card,
    contentColor = colors.textPrimary,
    scrimColor = Color.Black.copy(alpha = BrowseTokens.Elevation.scrimAlpha),
    dragHandle = { DragHandle() },
    contentWindowInsets = { WindowInsets(0, 0, 0, 0) },
  ) {
    Column(
      Modifier.fillMaxWidth()
        .verticalScroll(rememberScrollState())
        .windowInsetsPadding(WindowInsets.navigationBars)
        .padding(start = BrowseTokens.Space.screen, end = BrowseTokens.Space.screen, top = BrowseTokens.Space.sm, bottom = BrowseTokens.Space.xxl),
      verticalArrangement = Arrangement.spacedBy(BrowseTokens.Space.xl),
    ) {
      UrlField(url, onClick = dismissThen(actions.onEditUrl), onCopy = dismissThen(actions.onCopyUrl))

      Column(verticalArrangement = Arrangement.spacedBy(BrowseTokens.Space.md)) {
        Text(
          "Text Size (${settings.textZoom}%)",
          style = MaterialTheme.typography.titleSmall,
          color = colors.textPrimary,
          modifier = Modifier.padding(horizontal = BrowseTokens.Space.xs),
        )
        TextSizeSlider(settings.textZoom, actions.onTextZoom)
      }

      val chips =
        listOfNotNull(
          ChipSpec("Extensions", Icons.Rounded.Extension, settings.extensions, actions.onToggleExtensions).takeIf { features.extensions },
          ChipSpec("Desktop site", Icons.Outlined.DesktopWindows, desktopMode, actions.onToggleDesktop).takeIf { features.desktopMode },
          ChipSpec("Ad Blocker", Icons.Outlined.Shield, settings.adBlock, actions.onToggleAdBlock).takeIf { features.contentBlocking },
          ChipSpec("Dark Theme", Icons.Rounded.DarkMode, settings.forceDarkPages, actions.onToggleDark).takeIf { features.forceDark },
        )
      if (chips.isNotEmpty()) ChipGrid(chips)

      Row(Modifier.fillMaxWidth()) {
        RoundAction(
          label = "Bookmark",
          description = if (bookmarked) "Remove bookmark" else "Add bookmark",
          icon = if (bookmarked) Icons.Rounded.Star else Icons.Rounded.StarOutline,
          onClick = dismissThen(actions.onBookmark),
          onLongClick = dismissThen(actions.onOpenBookmarks),
          modifier = Modifier.weight(1f),
        )
        RoundAction("Share", "Share", Icons.Rounded.Share, dismissThen(actions.onShare), modifier = Modifier.weight(1f))
        RoundAction("Translate", "Translate page", Icons.Rounded.Translate, dismissThen(actions.onTranslate), modifier = Modifier.weight(1f))
        if (features.findInPage) {
          RoundAction("Find in Page", "Find in page", Icons.Rounded.Search, dismissThen(actions.onFind), modifier = Modifier.weight(1f))
        }
      }

      Row(horizontalArrangement = Arrangement.spacedBy(BrowseTokens.Space.gutter)) {
        ActionPill("Downloads", Icons.Rounded.Download, dismissThen(actions.onDownloads), Modifier.weight(1f))
        ActionPill("History", Icons.Rounded.History, dismissThen(actions.onHistory), Modifier.weight(1f))
      }

      SettingsButton(dismissThen(actions.onSettings))
    }
  }
}

@Composable
private fun UrlField(url: String, onClick: () -> Unit, onCopy: () -> Unit) {
  val colors = BrowseTheme.colors
  val secure = UrlUtil.isSecure(url)
  Row(
    Modifier.fillMaxWidth()
      .heightIn(min = BrowseTokens.Size.urlField)
      .clip(BrowseTokens.Shape.pill)
      .background(colors.field)
      .clickable(role = Role.Button, onClickLabel = "Edit address", onClick = onClick)
      .padding(start = BrowseTokens.Space.lg, end = BrowseTokens.Space.xs),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    Icon(
      if (secure) Icons.Rounded.Lock else Icons.Outlined.Info,
      contentDescription = if (secure) "Secure connection" else "Connection not secure",
      modifier = Modifier.size(BrowserDimens.lockIcon),
      tint = colors.textSecondary,
    )
    Spacer(Modifier.width(BrowseTokens.Space.md))
    Text(
      UrlUtil.displayUrl(url),
      style = MaterialTheme.typography.bodyLarge,
      color = colors.textPrimary,
      maxLines = 1,
      overflow = TextOverflow.MiddleEllipsis,
      modifier = Modifier.weight(1f),
    )
    IconButton(onClick = onCopy) {
      Icon(Icons.Rounded.ContentCopy, "Copy link", Modifier.size(BrowseTokens.Size.iconSmall), tint = colors.textSecondary)
    }
  }
}

/** Custom slider: 32 dp pill track with a filled part and a 28 dp ringed thumb. */
@Composable
private fun TextSizeSlider(value: Int, onValueChange: (Int) -> Unit) {
  val colors = BrowseTheme.colors
  val current by rememberUpdatedState(value)
  val onChange by rememberUpdatedState(onValueChange)
  val range = (TEXT_ZOOM_MAX - TEXT_ZOOM_MIN).toFloat()

  fun emit(v: Int) { if (v != current) onChange(v) }

  BoxWithConstraints(
    Modifier.fillMaxWidth()
      .height(BrowserDimens.sliderTrack)
      .semantics {
        contentDescription = "Text size"
        stateDescription = "$value%"
        progressBarRangeInfo = ProgressBarRangeInfo(value.toFloat(), TEXT_ZOOM_MIN.toFloat()..TEXT_ZOOM_MAX.toFloat(), steps = 14)
        setProgress { target -> emit(snap(target)); true }
      }
      .clip(BrowseTokens.Shape.pill)
      .background(colors.sliderTrack)
      .pointerInput(Unit) { detectTapGestures { emit(zoomAt(it.x, size.width)) } }
      .pointerInput(Unit) {
        detectHorizontalDragGestures { change, _ ->
          change.consume()
          emit(zoomAt(change.position.x, size.width))
        }
      }
  ) {
    val inset = (BrowserDimens.sliderTrack - BrowserDimens.sliderThumb) / 2
    val travel = maxWidth - inset * 2 - BrowserDimens.sliderThumb
    val fraction = (value - TEXT_ZOOM_MIN) / range
    val thumbStart = inset + travel * fraction
    // Fill runs from the start to the thumb's far edge, so its rounded end hides under the thumb.
    Box(
      Modifier.fillMaxHeight()
        .width(thumbStart + BrowserDimens.sliderThumb + inset)
        .clip(BrowseTokens.Shape.pill)
        .background(colors.sliderActive)
    )
    Box(
      Modifier.align(Alignment.CenterStart)
        .offset(x = thumbStart)
        .size(BrowserDimens.sliderThumb)
        .clip(BrowseTokens.Shape.circle)
        .background(colors.sliderActive)
        .border(BrowserDimens.sliderRing, colors.card, BrowseTokens.Shape.circle)
    )
  }
}

private fun snap(raw: Float): Int =
  ((raw / TEXT_ZOOM_STEP).roundToInt() * TEXT_ZOOM_STEP).coerceIn(TEXT_ZOOM_MIN, TEXT_ZOOM_MAX)

/** Slider value under pointer x (px) on a track [width] px wide; the thumb centre travels inside the insets. */
private fun Density.zoomAt(x: Float, width: Int): Int {
  val inset = ((BrowserDimens.sliderTrack - BrowserDimens.sliderThumb) / 2).toPx()
  val half = BrowserDimens.sliderThumb.toPx() / 2
  val travel = (width - 2 * (inset + half)).coerceAtLeast(1f)
  val f = ((x - inset - half) / travel).coerceIn(0f, 1f)
  return snap(TEXT_ZOOM_MIN + f * (TEXT_ZOOM_MAX - TEXT_ZOOM_MIN))
}

private class ChipSpec(val label: String, val icon: ImageVector, val checked: Boolean, val onToggle: () -> Unit)

@Composable
private fun ChipGrid(chips: List<ChipSpec>) {
  Column(verticalArrangement = Arrangement.spacedBy(BrowseTokens.Space.gutter)) {
    chips.chunked(2).forEach { row ->
      Row(horizontalArrangement = Arrangement.spacedBy(BrowseTokens.Space.gutter)) {
        row.forEach { ToggleChip(it, Modifier.weight(1f)) }
        if (row.size == 1) Spacer(Modifier.weight(1f))
      }
    }
  }
}

@Composable
private fun ToggleChip(spec: ChipSpec, modifier: Modifier = Modifier) {
  val colors = BrowseTheme.colors
  val anim = tween<Color>(BrowseTokens.Motion.short, easing = BrowseTokens.Motion.easing)
  val container by animateColorAsState(if (spec.checked) colors.mint else colors.field, anim, label = "chip")
  val iconTint by animateColorAsState(if (spec.checked) colors.mintIcon else colors.textPrimary, anim, label = "chipIcon")
  val textColor by animateColorAsState(if (spec.checked) colors.onMint else colors.textPrimary, anim, label = "chipText")
  Row(
    modifier
      .heightIn(min = BrowseTokens.Size.toggleChip)
      .clip(BrowseTokens.Shape.pill)
      .background(container)
      .toggleable(value = spec.checked, role = Role.Switch, onValueChange = { spec.onToggle() })
      .padding(start = BrowseTokens.Space.xl, end = BrowseTokens.Space.md, top = BrowseTokens.Space.sm, bottom = BrowseTokens.Space.sm),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    Icon(spec.icon, contentDescription = null, modifier = Modifier.size(BrowseTokens.Size.iconSmall), tint = iconTint)
    Spacer(Modifier.width(BrowseTokens.Space.md))
    Text(spec.label, style = MaterialTheme.typography.titleMedium, color = textColor, maxLines = 1, overflow = TextOverflow.Ellipsis)
  }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun RoundAction(
  label: String,
  description: String,
  icon: ImageVector,
  onClick: () -> Unit,
  modifier: Modifier = Modifier,
  onLongClick: (() -> Unit)? = null,
) {
  val colors = BrowseTheme.colors
  Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
    Box(
      Modifier.size(BrowseTokens.Size.roundAction)
        .clip(BrowseTokens.Shape.circle)
        .background(colors.field)
        .combinedClickable(
          role = Role.Button,
          onClickLabel = description,
          onLongClick = onLongClick,
          onLongClickLabel = if (onLongClick != null) "Open bookmarks" else null,
          onClick = onClick,
        ),
      contentAlignment = Alignment.Center,
    ) {
      Icon(icon, contentDescription = description, modifier = Modifier.size(BrowseTokens.Size.icon), tint = colors.textPrimary)
    }
    Spacer(Modifier.height(BrowseTokens.Space.xs))
    Text(
      label,
      style = MaterialTheme.typography.labelMedium,
      color = colors.textPrimary,
      textAlign = TextAlign.Center,
      maxLines = 1,
      overflow = TextOverflow.Ellipsis,
      modifier = Modifier.clearAndSetSemantics {},
    )
  }
}

@Composable
private fun ActionPill(label: String, icon: ImageVector, onClick: () -> Unit, modifier: Modifier = Modifier) {
  val colors = BrowseTheme.colors
  Row(
    modifier
      .heightIn(min = BrowseTokens.Size.actionPill)
      .clip(BrowseTokens.Shape.pill)
      .background(colors.field)
      .clickable(role = Role.Button, onClick = onClick)
      .padding(horizontal = BrowseTokens.Space.md, vertical = BrowseTokens.Space.sm),
    horizontalArrangement = Arrangement.Center,
    verticalAlignment = Alignment.CenterVertically,
  ) {
    Icon(icon, contentDescription = null, modifier = Modifier.size(BrowseTokens.Size.iconSmall), tint = colors.textPrimary)
    Spacer(Modifier.width(BrowseTokens.Space.sm))
    Text(label, style = MaterialTheme.typography.bodyLarge, color = colors.textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
  }
}

@Composable
private fun SettingsButton(onClick: () -> Unit) {
  val content = MaterialTheme.colorScheme.onPrimaryContainer
  Row(
    Modifier.fillMaxWidth()
      .heightIn(min = BrowserDimens.settingsButton)
      .clip(BrowseTokens.Shape.pill)
      .background(BrowseTheme.colors.accentContainer)
      .clickable(role = Role.Button, onClick = onClick)
      .padding(horizontal = BrowseTokens.Space.md, vertical = BrowseTokens.Space.sm),
    horizontalArrangement = Arrangement.Center,
    verticalAlignment = Alignment.CenterVertically,
  ) {
    Icon(Icons.Rounded.Settings, contentDescription = null, modifier = Modifier.size(BrowseTokens.Size.iconSmall), tint = content)
    Spacer(Modifier.width(BrowseTokens.Space.sm))
    Text("Settings", style = MaterialTheme.typography.bodyLarge, color = content)
  }
}

