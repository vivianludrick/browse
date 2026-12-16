package com.vivianludrick.browse.ui.tabs

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ChevronLeft
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CreateNewFolder
import androidx.compose.material.icons.automirrored.rounded.DriveFileMove
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.FolderOff
import androidx.compose.material.icons.rounded.PushPin
import androidx.compose.material.icons.rounded.Tab
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withLink
import androidx.compose.ui.text.withStyle
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import com.vivianludrick.browse.appContainer
import com.vivianludrick.browse.data.model.Site
import com.vivianludrick.browse.data.model.Tab
import com.vivianludrick.browse.data.model.TabGroup
import com.vivianludrick.browse.data.model.TabTreeItem
import com.vivianludrick.browse.ui.components.CountBadge
import com.vivianludrick.browse.ui.components.MenuAction
import com.vivianludrick.browse.ui.components.OverflowMenu
import com.vivianludrick.browse.ui.components.SiteIcon
import com.vivianludrick.browse.ui.components.StackedThumbnails
import com.vivianludrick.browse.ui.components.rememberThumbnailFile
import com.vivianludrick.browse.ui.components.ThumbSource
import com.vivianludrick.browse.ui.components.browseCard
import com.vivianludrick.browse.ui.theme.BrowseTheme
import com.vivianludrick.browse.ui.theme.BrowseTokens
import com.vivianludrick.browse.util.Format
import com.vivianludrick.browse.util.UrlUtil

/** Site label for a tab header: the matching pinned site's title if any ("YouTube"), else from the host. */
internal fun siteLabel(url: String?, pinned: List<Site>): String {
  if (url == null) return "New tab"
  return pinned.firstOrNull { UrlUtil.sameSite(it.url, url) }?.title ?: UrlUtil.siteName(url).ifBlank { UrlUtil.displayHost(url) }
}

internal fun tabTitle(tab: Tab): String = tab.title.ifBlank { tab.url?.let(UrlUtil::displayUrl) ?: "New tab" }

/** ✕ with a 48 dp touch target overlaid on a card corner, so it doesn't inflate the header row. */
@Composable
private fun CardCloseButton(description: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
  Box(
    modifier.size(BrowseTokens.Size.minTouch).clip(BrowseTokens.Shape.circle).clickable(role = Role.Button, onClickLabel = description, onClick = onClick),
    contentAlignment = Alignment.Center,
  ) {
    Icon(Icons.Rounded.Close, description, Modifier.size(BrowseTokens.Size.iconXs), tint = BrowseTheme.colors.textSecondary)
  }
}

/** Tab card (DESIGN.md §9.4). [menu] is the long-press dropdown, anchored to the card. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun TabCard(
  tab: Tab,
  site: String,
  isCurrent: Boolean,
  onClose: () -> Unit,
  modifier: Modifier = Modifier,
  onClick: () -> Unit = {},
  onLongClick: () -> Unit = {},
  /** False when the caller supplies gestures (drag-and-drop) via [modifier], or for a drag ghost. */
  interactive: Boolean = true,
  menu: @Composable () -> Unit = {},
) {
  val colors = BrowseTheme.colors
  val thumb = rememberThumbnailFile(tab.id, tab.thumbnailVersion)
  val haptics = LocalHapticFeedback.current
  val title = tabTitle(tab)
  Box(modifier) {
    Column(
      Modifier.fillMaxWidth()
        .height(BrowseTokens.Size.tabCardHeight)
        .browseCard(BrowseTokens.Shape.lg)
        .then(if (isCurrent) Modifier.border(BrowseTokens.Size.currentTabOutline, colors.accent, BrowseTokens.Shape.lg) else Modifier)
        .then(
          if (!interactive) Modifier
          else Modifier.combinedClickable(
            onClickLabel = "Open tab",
          onLongClickLabel = "Tab options",
          onLongClick = { haptics.performHapticFeedback(HapticFeedbackType.LongPress); onLongClick() },
          onClick = onClick,
          )
        )
        .padding(BrowseTokens.Space.md)
    ) {
      Row(Modifier.padding(end = BrowseTokens.Space.xxl), verticalAlignment = Alignment.CenterVertically) {
        if (tab.url != null) SiteIcon(tab.url, BrowseTokens.Size.faviconSmall, label = site)
        else Icon(Icons.Rounded.Add, null, Modifier.size(BrowseTokens.Size.faviconSmall), tint = colors.textSecondary)
        Spacer(Modifier.width(BrowseTokens.Space.sm))
        Text(site, style = MaterialTheme.typography.titleSmall, color = colors.textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
      }
      Spacer(Modifier.height(BrowseTokens.Space.sm))
      Row(Modifier.weight(1f), verticalAlignment = Alignment.Bottom) {
        Column(Modifier.weight(1f)) {
          Text(title, style = MaterialTheme.typography.titleSmall, color = colors.textPrimary, maxLines = 2, overflow = TextOverflow.Ellipsis)
          val snippet = tab.snippet.ifBlank { tab.url?.let(UrlUtil::displayUrl).orEmpty() }
          if (snippet.isNotEmpty()) {
            Spacer(Modifier.height(BrowseTokens.Space.xxs))
            Text(snippet, style = MaterialTheme.typography.bodySmall, color = colors.textSecondary, maxLines = 3, overflow = TextOverflow.Ellipsis)
          }
        }
        if (thumb != null) {
          Spacer(Modifier.width(BrowseTokens.Space.sm))
          AsyncImage(
            model =
              ImageRequest.Builder(LocalContext.current)
                .data(thumb)
                .memoryCacheKey("${thumb.path}#${tab.thumbnailVersion}")
                .diskCacheKey("${thumb.path}#${tab.thumbnailVersion}")
                .build(),
            contentDescription = null,
            contentScale = ContentScale.Crop,
            alignment = Alignment.TopCenter,
            modifier = Modifier.size(BrowseTokens.Size.tabCardThumbWidth, BrowseTokens.Size.tabCardThumbHeight).clip(BrowseTokens.Shape.sm),
          )
        }
      }
    }
    CardCloseButton("Close $title", onClose, Modifier.align(Alignment.TopEnd))
    menu()
  }
}

/**
 * Group (folder) card (DESIGN.md §9.4): folder + name + ✕, stacked thumbnails of [item]'s first
 * tabs and a count badge for its whole subtree. Tap opens the folder in place; long-press opens [menu].
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun GroupCard(
  item: TabTreeItem.GroupItem,
  containsCurrent: Boolean,
  onClose: () -> Unit,
  modifier: Modifier = Modifier,
  onClick: () -> Unit = {},
  onLongClick: () -> Unit = {},
  interactive: Boolean = true,
  menu: @Composable () -> Unit = {},
) {
  val colors = BrowseTheme.colors
  val haptics = LocalHapticFeedback.current
  val group = item.group
  Box(modifier) {
    Column(
      Modifier.fillMaxWidth()
        .height(BrowseTokens.Size.tabCardHeight)
        .browseCard(BrowseTokens.Shape.lg)
        .then(if (containsCurrent) Modifier.border(BrowseTokens.Size.currentTabOutline, colors.accent, BrowseTokens.Shape.lg) else Modifier)
        .then(
          if (!interactive) Modifier
          else Modifier.combinedClickable(
            onClickLabel = "Open folder",
          onLongClickLabel = "Folder options",
          onLongClick = { haptics.performHapticFeedback(HapticFeedbackType.LongPress); onLongClick() },
          onClick = onClick,
          )
        )
        .padding(BrowseTokens.Space.md)
    ) {
      Row(Modifier.padding(end = BrowseTokens.Space.xxl), verticalAlignment = Alignment.CenterVertically) {
        Icon(Icons.Outlined.Folder, null, Modifier.size(BrowseTokens.Size.iconXs), tint = colors.textPrimary)
        Spacer(Modifier.width(BrowseTokens.Space.sm))
        Text(group.name, style = MaterialTheme.typography.titleSmall, color = colors.textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
      }
      Spacer(Modifier.height(BrowseTokens.Space.sm))
      Box(Modifier.fillMaxWidth().weight(1f)) {
        StackedThumbnails(
          item.previewTabs.map { ThumbSource(it.url.orEmpty(), it.id, it.thumbnailVersion) },
          Modifier.fillMaxSize().padding(start = BrowseTokens.Space.lg),
        )
        CountBadge(Format.count(item.tabCount, "tab"), Modifier.align(Alignment.TopStart))
      }
    }
    CardCloseButton("Close folder ${group.name}", onClose, Modifier.align(Alignment.TopEnd))
    menu()
  }
}

/** Long-press menu for a tab: Move to folder…, Remove from folder, Pin site, Close. */
@Composable
internal fun TabMenu(
  expanded: Boolean,
  onDismiss: () -> Unit,
  inFolder: Boolean,
  canPin: Boolean,
  onMoveTo: () -> Unit,
  onRemoveFromFolder: () -> Unit,
  onPin: () -> Unit,
  onClose: () -> Unit,
) {
  ActionsDropdown(
    expanded,
    onDismiss,
    buildList {
      add(MenuAction("Move to folder…", Icons.AutoMirrored.Rounded.DriveFileMove, onClick = onMoveTo))
      if (inFolder) add(MenuAction("Remove from folder", Icons.Rounded.FolderOff, onClick = onRemoveFromFolder))
      if (canPin) add(MenuAction("Pin site", Icons.Rounded.PushPin, onClick = onPin))
      add(MenuAction("Close", Icons.Rounded.Close, onClick = onClose))
    },
  )
}

/** Actions on a folder, shared by the group card's long-press menu and the in-folder ⋮ menu. */
internal fun folderActions(onRename: () -> Unit, onMove: () -> Unit, onClose: () -> Unit): List<MenuAction> =
  listOf(
    MenuAction("Rename", Icons.Rounded.Edit, onClick = onRename),
    MenuAction("Move to…", Icons.AutoMirrored.Rounded.DriveFileMove, onClick = onMove),
    MenuAction("Close folder", Icons.Rounded.Close, destructive = true, onClick = onClose),
  )

/** A dropdown of [actions], anchored to the enclosing Box (a card). */
@Composable
internal fun ActionsDropdown(expanded: Boolean, onDismiss: () -> Unit, actions: List<MenuAction>) {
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
 * "Move to…" picker: [options] (top level and folders, labelled by path), plus an optional
 * "New folder here…" row ([onNewFolder]).
 */
@Composable
internal fun FolderPickerDialog(
  title: String,
  options: List<FolderOption>,
  onPick: (String?) -> Unit,
  onDismiss: () -> Unit,
  onNewFolder: (() -> Unit)? = null,
) {
  val colors = BrowseTheme.colors
  AlertDialog(
    onDismissRequest = onDismiss,
    containerColor = colors.card,
    title = { Text(title, style = MaterialTheme.typography.titleLarge) },
    text = {
      LazyColumn(Modifier.fillMaxWidth()) {
        if (options.isEmpty() && onNewFolder == null) {
          item { Text("No other folders", style = MaterialTheme.typography.bodyMedium, color = colors.textSecondary) }
        }
        items(options, key = { it.groupId ?: "top" }, contentType = { "folder" }) { option ->
          PickerRow(
            icon = if (option.groupId == null) Icons.Rounded.Tab else Icons.Outlined.Folder,
            label = option.label,
            onClick = { onDismiss(); onPick(option.groupId) },
          )
        }
        if (onNewFolder != null) {
          item(key = "new") {
            PickerRow(Icons.Rounded.CreateNewFolder, "New folder here…", onClick = { onDismiss(); onNewFolder() }, color = colors.accent)
          }
        }
      }
    },
    confirmButton = {},
    dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
  )
}

@Composable
private fun PickerRow(icon: ImageVector, label: String, onClick: () -> Unit, color: Color = BrowseTheme.colors.textPrimary) {
  Row(
    Modifier.fillMaxWidth()
      .heightIn(min = BrowseTokens.Size.minTouch)
      .clip(BrowseTokens.Shape.sm)
      .clickable(role = Role.Button, onClick = onClick)
      .padding(horizontal = BrowseTokens.Space.sm),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    Icon(icon, null, Modifier.size(BrowseTokens.Size.iconSmall), tint = color)
    Spacer(Modifier.width(BrowseTokens.Space.md))
    // Long paths keep their end (the folder itself) visible.
    Text(label, style = MaterialTheme.typography.bodyLarge, color = color, maxLines = 1, overflow = TextOverflow.StartEllipsis)
  }
}

/**
 * The opened folder, shown above its tabs. It is the folder card "expanded" (it shares the card's
 * surface and is the target of the card's shared-bounds transform): back chevron, folder icon, the
 * path ([root] › ancestors › current, ancestors tappable), the tab count, and a ⋮ menu.
 */
@Composable
internal fun FolderHeader(
  root: String,
  path: List<TabGroup>,
  tabCount: Int,
  onBack: () -> Unit,
  onNavigate: (String?) -> Unit,
  actions: List<MenuAction>,
  modifier: Modifier = Modifier,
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
      .padding(start = BrowseTokens.Space.xs, end = BrowseTokens.Space.xs),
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
    CountBadge(Format.count(tabCount, "tab"))
    OverflowMenu(actions, contentDescription = "Folder options")
  }
}
