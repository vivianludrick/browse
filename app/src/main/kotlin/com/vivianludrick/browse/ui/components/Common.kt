package com.vivianludrick.browse.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.vivianludrick.browse.appContainer
import com.vivianludrick.browse.ui.theme.BrowseTheme
import com.vivianludrick.browse.ui.theme.BrowseTokens

/** Pill badge over thumbnails: "4 tabs", "6 bookmarks". DESIGN.md §9.4. */
@Composable
fun CountBadge(text: String, modifier: Modifier = Modifier) {
  Text(
    text,
    style = MaterialTheme.typography.labelMedium,
    color = BrowseTheme.colors.textTertiary,
    modifier =
      modifier
        .clip(BrowseTokens.Shape.pill)
        .background(BrowseTheme.colors.card.copy(alpha = 0.92f))
        .border(1.dp, BrowseTheme.colors.hairline, BrowseTokens.Shape.pill)
        .padding(horizontal = 10.dp, vertical = 4.dp),
  )
}

/**
 * The captured thumbnail for ([tabId], [version]) if it exists. The disk check runs off Main and
 * is remembered per (tabId, version), so scrolling and recomposition never touch the disk.
 */
@Composable
fun rememberThumbnailFile(tabId: String?, version: Long): java.io.File? {
  if (tabId == null) return null
  val store = appContainer().thumbnails
  val state =
    androidx.compose.runtime.produceState(store.knownExisting(tabId, version)?.second, tabId, version) {
      if (store.knownExisting(tabId, version) == null) {
        value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { store.existing(tabId, version) }
      }
    }
  return state.value
}

/** One page in a stack: a captured screenshot if available, else the site's favicon. */
data class ThumbSource(val url: String, val tabId: String? = null, val version: Long = 0L)

/**
 * 2–3 overlapping, slightly rotated page previews for group / folder cards (DESIGN.md §9.4).
 * Fills the width given; height is set by the caller.
 */
@Composable
fun StackedThumbnails(pages: List<ThumbSource>, modifier: Modifier = Modifier) {
  val shown = pages.take(3)
  BoxWithConstraints(modifier) {
    val cardWidth = maxWidth * 0.52f
    val step = if (shown.size > 1) (maxWidth - cardWidth) / (shown.size - 1) else 0.dp
    val rotations = listOf(-4f, 0f, 4f)
    shown.forEachIndexed { i, page ->
      Box(
        Modifier.offset(x = step * i, y = if (i == 1) 0.dp else 6.dp)
          .rotate(if (shown.size == 1) 0f else rotations[i])
          .width(cardWidth)
          .fillMaxSize()
          .clip(BrowseTokens.Shape.sm)
          .background(BrowseTheme.colors.iconTile)
          .border(1.dp, BrowseTheme.colors.hairline, BrowseTokens.Shape.sm),
        contentAlignment = Alignment.Center,
      ) {
        val file = rememberThumbnailFile(page.tabId, page.version)
        if (file != null) {
          AsyncImage(
            model = coil3.request.ImageRequest.Builder(androidx.compose.ui.platform.LocalContext.current)
              .data(file)
              .memoryCacheKey("${file.path}#${page.version}")
              .build(),
            contentDescription = null,
            contentScale = ContentScale.Crop,
            alignment = Alignment.TopCenter,
            modifier = Modifier.fillMaxSize(),
          )
        } else {
          SiteIcon(page.url, 24.dp)
        }
      }
    }
  }
}

data class MenuAction(val label: String, val icon: ImageVector? = null, val destructive: Boolean = false, val onClick: () -> Unit)

/** ⋮ button with a dropdown. 48 dp touch target. */
@Composable
fun OverflowMenu(actions: List<MenuAction>, modifier: Modifier = Modifier, contentDescription: String = "More options") {
  var open by remember { mutableStateOf(false) }
  Box(modifier) {
    IconButton(onClick = { open = true }) {
      Icon(Icons.Rounded.MoreVert, contentDescription, tint = BrowseTheme.colors.textSecondary)
    }
    DropdownMenu(expanded = open, onDismissRequest = { open = false }, shape = BrowseTokens.Shape.md) {
      actions.forEach { action ->
        val color = if (action.destructive) MaterialTheme.colorScheme.error else BrowseTheme.colors.textPrimary
        DropdownMenuItem(
          text = { Text(action.label, color = color) },
          leadingIcon = action.icon?.let { { Icon(it, null, tint = color) } },
          onClick = { open = false; action.onClick() },
        )
      }
    }
  }
}

/** Centred empty state (DESIGN.md §9.8). */
@Composable
fun EmptyState(icon: ImageVector, title: String, hint: String, modifier: Modifier = Modifier) {
  Column(
    modifier.fillMaxWidth().padding(vertical = 48.dp, horizontal = BrowseTokens.Space.xxl),
    horizontalAlignment = Alignment.CenterHorizontally,
    verticalArrangement = Arrangement.spacedBy(BrowseTokens.Space.sm),
  ) {
    Icon(icon, null, Modifier.size(48.dp), tint = BrowseTheme.colors.textTertiary)
    Text(title, style = MaterialTheme.typography.titleMedium, color = BrowseTheme.colors.textPrimary, textAlign = TextAlign.Center)
    Text(hint, style = MaterialTheme.typography.bodyMedium, color = BrowseTheme.colors.textSecondary, textAlign = TextAlign.Center)
  }
}

/** Drag handle for sheets: 32×4 dp hairline pill. */
@Composable
fun DragHandle(modifier: Modifier = Modifier) {
  Box(
    modifier
      .padding(vertical = BrowseTokens.Space.sm)
      .size(BrowseTokens.Size.dragHandleWidth, BrowseTokens.Size.dragHandleHeight)
      .clip(BrowseTokens.Shape.pill)
      .background(BrowseTheme.colors.hairline)
  )
}

