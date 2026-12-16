package com.vivianludrick.browse.ui.bookmarks

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.rounded.ChevronLeft
import androidx.compose.material.icons.rounded.DeleteOutline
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
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withLink
import androidx.compose.ui.text.withStyle
import com.vivianludrick.browse.data.model.Bookmark
import com.vivianludrick.browse.data.model.BookmarkFolder
import com.vivianludrick.browse.data.model.Site
import com.vivianludrick.browse.ui.components.CountBadge
import com.vivianludrick.browse.ui.components.MenuAction
import com.vivianludrick.browse.ui.components.OverflowMenu
import com.vivianludrick.browse.ui.components.PinnedTile
import com.vivianludrick.browse.ui.components.SiteIcon
import com.vivianludrick.browse.ui.components.StackedThumbnails
import com.vivianludrick.browse.ui.components.ThumbSource
import com.vivianludrick.browse.ui.components.browseCard
import com.vivianludrick.browse.ui.theme.BrowseTheme
import com.vivianludrick.browse.ui.theme.BrowseTokens
import com.vivianludrick.browse.util.Format
import com.vivianludrick.browse.util.UrlUtil

/**
 * Bookmark card (DESIGN.md §9.7): favicon + ⋮, title (max 2 lines), `wikipedia.org • Saved`.
 * Same fixed height as folder cards (and tab cards) so the grid stays even; text ellipsises.
 * Gestures (tap / long-press menu / drag) come from the caller via [modifier]; [menu] is the
 * dropdown anchored to the card, which the ⋮ ([onMenu]) also opens. [onMenu] null = no ⋮ (ghost).
 */
@Composable
internal fun BookmarkCard(
  bookmark: Bookmark,
  modifier: Modifier = Modifier,
  onMenu: (() -> Unit)? = null,
  menu: @Composable () -> Unit = {},
) {
  val colors = BrowseTheme.colors
  Box(modifier) {
    Column(
      Modifier.fillMaxWidth()
        .height(BrowseTokens.Size.tabCardHeight)
        .browseCard(BrowseTokens.Shape.lg)
        .padding(BrowseTokens.Space.md),
    ) {
      Row(Modifier.height(BrowseTokens.Size.icon).padding(end = BrowseTokens.Space.xxl), verticalAlignment = Alignment.CenterVertically) {
        SiteIcon(bookmark.url, BrowseTokens.Size.iconXs, label = bookmark.title)
      }
      Spacer(Modifier.height(BrowseTokens.Space.xs))
      Text(
        bookmark.title,
        style = MaterialTheme.typography.titleSmall,
        color = colors.textPrimary,
        maxLines = 2,
        overflow = TextOverflow.Ellipsis,
      )
      Spacer(Modifier.weight(1f))
      Text(
        UrlUtil.displayHost(bookmark.url) + Format.SEP + "Saved",
        style = MaterialTheme.typography.bodySmall,
        color = colors.textSecondary,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
      )
    }
    if (onMenu != null) CardMenuButton("More options for ${bookmark.title}", onMenu, Modifier.align(Alignment.TopEnd))
    menu()
  }
}

/**
 * Folder card (DESIGN.md §9.7 / §9.4 group card): folder glyph + name + ⋮, then stacked previews
 * of the bookmarks in its subtree with a "6 bookmarks" badge. Tap opens the folder in place.
 */
@Composable
internal fun FolderCard(
  folder: BookmarkFolder,
  count: Int,
  previews: List<ThumbSource>,
  modifier: Modifier = Modifier,
  onMenu: (() -> Unit)? = null,
  menu: @Composable () -> Unit = {},
) {
  val colors = BrowseTheme.colors
  Box(modifier) {
    Column(
      Modifier.fillMaxWidth()
        .height(BrowseTokens.Size.tabCardHeight)
        .browseCard(BrowseTokens.Shape.lg)
        .padding(BrowseTokens.Space.md),
    ) {
      Row(Modifier.height(BrowseTokens.Size.icon).padding(end = BrowseTokens.Space.xxl), verticalAlignment = Alignment.CenterVertically) {
        Icon(Icons.Outlined.Folder, null, Modifier.size(BrowseTokens.Size.iconXs), tint = colors.textPrimary)
        Spacer(Modifier.width(BrowseTokens.Space.sm))
        Text(folder.name, style = MaterialTheme.typography.titleSmall, color = colors.textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
      }
      Spacer(Modifier.height(BrowseTokens.Space.sm))
      Box(Modifier.fillMaxWidth().weight(1f)) {
        if (previews.isNotEmpty()) StackedThumbnails(previews, Modifier.fillMaxSize().padding(start = BrowseTokens.Space.lg))
        CountBadge(Format.count(count, "bookmark"), Modifier.align(Alignment.TopStart))
      }
    }
    if (onMenu != null) CardMenuButton("More options for folder ${folder.name}", onMenu, Modifier.align(Alignment.TopEnd))
    menu()
  }
}

/** ⋮ with a 48 dp touch target overlaid on the card's top-end corner. */
@Composable
private fun CardMenuButton(description: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
  IconButton(onClick = onClick, modifier = modifier.size(BrowseTokens.Size.minTouch)) {
    Icon(Icons.Rounded.MoreVert, description, Modifier.size(BrowseTokens.Size.iconSmall), tint = BrowseTheme.colors.textSecondary)
  }
}

/** A dropdown of [actions], anchored to the enclosing Box (a card). */
@Composable
internal fun CardActionsDropdown(expanded: Boolean, onDismiss: () -> Unit, actions: List<MenuAction>) {
  DropdownMenu(expanded = expanded, onDismissRequest = onDismiss, shape = BrowseTokens.Shape.md) {
    actions.forEach { action ->
      val color = if (action.destructive) MaterialTheme.colorScheme.error else BrowseTheme.colors.textPrimary
      DropdownMenuItem(
        text = { Text(action.label, color = color) },
        leadingIcon = action.icon?.let { { Icon(it, null, tint = color) } },
        onClick = { onDismiss(); action.onClick() },
      )
    }
  }
}

/**
 * The opened folder, shown above its contents (bookmark twin of ui/tabs FolderHeader): back
 * chevron, folder icon, the path ("Bookmarks" › ancestors › current, ancestors tappable), the
 * number of bookmarks in its subtree, and a ⋮ menu.
 */
@Composable
internal fun BookmarkFolderBar(
  path: List<BookmarkFolder>,
  bookmarkCount: Int,
  onBack: () -> Unit,
  onNavigate: (String?) -> Unit,
  actions: List<MenuAction>,
  modifier: Modifier = Modifier,
  root: String = "Bookmarks",
) {
  val colors = BrowseTheme.colors
  val linkStyle = TextLinkStyles(SpanStyle(color = colors.textSecondary))
  val crumbs = buildAnnotatedString {
    val ancestors = listOf<Pair<String?, String>>(null to root) + path.dropLast(1).map { it.id to it.name }
    ancestors.forEach { (id, name) ->
      withLink(LinkAnnotation.Clickable("crumb:${id ?: "top"}", linkStyle) { onNavigate(id) }) { append(name) }
      withStyle(SpanStyle(color = colors.textTertiary)) { append(" › ") }
    }
    withStyle(SpanStyle(color = colors.textPrimary)) { append(path.lastOrNull()?.name.orEmpty()) }
  }
  Row(
    modifier
      .fillMaxWidth()
      .heightIn(min = BrowseTokens.Size.searchBar)
      .browseCard(BrowseTokens.Shape.lg)
      .padding(horizontal = BrowseTokens.Space.xs),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    IconButton(onClick = onBack) {
      Icon(Icons.Rounded.ChevronLeft, "Close folder view", tint = colors.textPrimary)
    }
    Icon(Icons.Outlined.Folder, null, Modifier.size(BrowseTokens.Size.iconXs), tint = colors.textPrimary)
    Spacer(Modifier.width(BrowseTokens.Space.sm))
    Text(
      crumbs,
      style = MaterialTheme.typography.titleSmall,
      maxLines = 1,
      overflow = TextOverflow.StartEllipsis,
      modifier = Modifier.weight(1f),
    )
    Spacer(Modifier.width(BrowseTokens.Space.sm))
    CountBadge(Format.count(bookmarkCount, "bookmark"))
    OverflowMenu(actions, contentDescription = "Folder options")
  }
}

/**
 * Favorites: the same 4-column tiles as PinnedGrid, but each tile anchors its own long-press menu
 * (PinnedGrid exposes only a callback, so a menu could not be positioned on the pressed tile).
 */
@Composable
internal fun FavoritesGrid(
  sites: List<Site>,
  onOpen: (Site, inNewTab: Boolean) -> Unit,
  onRemove: (Site) -> Unit,
  modifier: Modifier = Modifier,
  columns: Int = 4,
) {
  var menuFor by remember { mutableStateOf<String?>(null) }
  val haptics = LocalHapticFeedback.current
  Column(modifier, verticalArrangement = Arrangement.spacedBy(BrowseTokens.Space.gutter)) {
    sites.chunked(columns).forEach { row ->
      Row(horizontalArrangement = Arrangement.spacedBy(BrowseTokens.Space.gutter)) {
        row.forEach { site ->
          Box(Modifier.weight(1f)) {
            PinnedTile(
              site = site,
              onClick = { onOpen(site, false) },
              onLongClick = {
                haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                menuFor = site.id
              },
            )
            FavoriteMenu(
              expanded = menuFor == site.id,
              onDismiss = { menuFor = null },
              onOpenInNewTab = { menuFor = null; onOpen(site, true) },
              onRemove = { menuFor = null; onRemove(site) },
            )
          }
        }
        repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
      }
    }
  }
}

@Composable
private fun FavoriteMenu(expanded: Boolean, onDismiss: () -> Unit, onOpenInNewTab: () -> Unit, onRemove: () -> Unit) {
  val textColor = BrowseTheme.colors.textPrimary
  val destructive = MaterialTheme.colorScheme.error
  DropdownMenu(expanded = expanded, onDismissRequest = onDismiss, shape = BrowseTokens.Shape.md) {
    DropdownMenuItem(
      text = { Text("Open in new tab", color = textColor) },
      leadingIcon = { Icon(Icons.AutoMirrored.Rounded.OpenInNew, null, tint = textColor) },
      onClick = onOpenInNewTab,
    )
    DropdownMenuItem(
      text = { Text("Remove from favorites", color = destructive) },
      leadingIcon = { Icon(Icons.Rounded.DeleteOutline, null, tint = destructive) },
      onClick = onRemove,
    )
  }
}
