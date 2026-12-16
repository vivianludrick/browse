package com.vivianludrick.browse.ui.tabs

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.DriveFileMove
import androidx.compose.material.icons.rounded.CreateNewFolder
import androidx.compose.material.icons.rounded.VerticalAlignTop
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.vivianludrick.browse.data.model.Site
import com.vivianludrick.browse.data.model.TabTreeItem
import com.vivianludrick.browse.ui.components.floatingSurface
import com.vivianludrick.browse.ui.theme.BrowseMotion
import com.vivianludrick.browse.ui.theme.BrowseTheme
import com.vivianludrick.browse.ui.theme.BrowseTokens
import kotlin.math.roundToInt

/**
 * Drop zones shown while dragging inside a folder: "Move out to ‹parent›", plus "Top level" when
 * nested deeper (full denesting in one move). At the top level it's a hint instead.
 */
@Composable
internal fun DragZones(drag: TabDragState, visible: Boolean, parentName: String?, showTopLevel: Boolean, modifier: Modifier = Modifier) {
  AnimatedVisibility(
    visible = visible,
    enter = fadeIn(BrowseMotion.enter(BrowseTokens.Motion.medium)) + slideInVertically(BrowseMotion.enter(BrowseTokens.Motion.medium)) { -it / 2 },
    exit = fadeOut(BrowseMotion.exit()),
    modifier = modifier,
  ) {
    Row(horizontalArrangement = Arrangement.spacedBy(BrowseTokens.Space.sm)) {
      if (parentName == null) {
        ZonePill("Drop on a tab to make a folder", Icons.Rounded.CreateNewFolder, hovered = false)
      } else {
        UnregisterOnDispose(drag, ZONE_PARENT)
        ZonePill("Move out to $parentName", Icons.AutoMirrored.Rounded.DriveFileMove, drag.hoverKey == ZONE_PARENT, Modifier.dropTarget(drag, ZONE_PARENT))
        if (showTopLevel) {
          UnregisterOnDispose(drag, ZONE_TOP)
          ZonePill("Top level", Icons.Rounded.VerticalAlignTop, drag.hoverKey == ZONE_TOP, Modifier.dropTarget(drag, ZONE_TOP))
        }
      }
    }
  }
}

@Composable
private fun ZonePill(text: String, icon: ImageVector, hovered: Boolean, modifier: Modifier = Modifier) {
  val colors = BrowseTheme.colors
  val container by animateColorAsState(if (hovered) colors.accentContainer else colors.card, BrowseMotion.standard(BrowseTokens.Motion.short), label = "zone")
  Row(
    modifier
      .heightIn(min = BrowseTokens.Size.actionPill)
      .floatingSurface(BrowseTokens.Shape.pill, container)
      .padding(horizontal = BrowseTokens.Space.lg),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    Icon(icon, null, Modifier.size(BrowseTokens.Size.iconSmall), tint = colors.textPrimary)
    Spacer(Modifier.width(BrowseTokens.Space.sm))
    Text(text, style = MaterialTheme.typography.labelLarge, color = colors.textPrimary)
  }
}

/** The lifted card following the finger (drawn above the grid; the original stays dimmed in place). */
@Composable
internal fun DragGhost(drag: TabDragState, subject: DragSubject, items: List<TabTreeItem>, currentTabId: String?, pinned: List<Site>) {
  val density = LocalDensity.current
  val size = drag.subjectBounds.size
  Box(
    // Pointer read in the placement lambda: following the finger doesn't recompose the card.
    Modifier.offset {
      val topLeft = drag.pointer - drag.grabOffset
      IntOffset(topLeft.x.roundToInt(), topLeft.y.roundToInt())
    }
      .size(with(density) { size.width.toDp() }, with(density) { size.height.toDp() })
      .graphicsLayer {
        scaleX = GHOST_SCALE
        scaleY = GHOST_SCALE
        shadowElevation = with(density) { GHOST_ELEVATION.toPx() }
        shape = BrowseTokens.Shape.lg
        clip = true
      }
  ) {
    when (subject) {
      is DragSubject.TabSubject ->
        TabCard(subject.tab, siteLabel(subject.tab.url, pinned), isCurrent = subject.tab.id == currentTabId, onClose = {}, interactive = false)
      is DragSubject.GroupSubject -> {
        val item = items.firstOrNull { it is TabTreeItem.GroupItem && it.group.id == subject.group.id } as? TabTreeItem.GroupItem
          ?: TabTreeItem.GroupItem(subject.group, 0, emptyList())
        GroupCard(item, containsCurrent = false, onClose = {}, interactive = false)
      }
    }
  }
}

private const val GHOST_SCALE = 1.05f
private val GHOST_ELEVATION = 12.dp
