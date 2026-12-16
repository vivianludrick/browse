package com.vivianludrick.browse.ui.bookmarks

import android.content.ClipData
import android.content.Intent
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.border
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.IntOffset
import com.vivianludrick.browse.data.model.bookmarkFolderPath
import com.vivianludrick.browse.data.model.bookmarkFolderSubtree
import com.vivianludrick.browse.data.model.bookmarksInSubtree
import com.vivianludrick.browse.ui.theme.BrowseMotion
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridItemScope
import androidx.compose.foundation.lazy.grid.LazyGridScope
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.DriveFileMove
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.outlined.BookmarkBorder
import androidx.compose.material.icons.outlined.DriveFileRenameOutline
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.SearchOff
import androidx.compose.material.icons.outlined.StarOutline
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.CreateNewFolder
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.ClipEntry
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.offset
import com.vivianludrick.browse.data.collectSlice
import com.vivianludrick.browse.data.model.BrowserState
import com.vivianludrick.browse.appContainer
import com.vivianludrick.browse.data.model.Bookmark
import com.vivianludrick.browse.data.model.BookmarkFolder
import com.vivianludrick.browse.ui.components.BrowseSearchBar
import com.vivianludrick.browse.ui.components.BrowseTopBar
import com.vivianludrick.browse.ui.components.CapsLabel
import com.vivianludrick.browse.ui.components.EmptyState
import com.vivianludrick.browse.ui.components.MenuAction
import com.vivianludrick.browse.ui.components.SectionHeader
import com.vivianludrick.browse.ui.components.ThumbSource
import com.vivianludrick.browse.ui.theme.BrowseTheme
import com.vivianludrick.browse.ui.theme.BrowseTokens
import com.vivianludrick.browse.util.Format
import com.vivianludrick.browse.util.UrlUtil
import kotlinx.coroutines.launch

/**
 * Bookmarks (DESIGN.md §9.7). One screen and one grid for every folder level, like the Tabs view:
 * the top bar, search and Favorites stay put; at the top level an "All Bookmarks" header, inside
 * a folder the folder bar (breadcrumbs, count, ⋮), then the level's folders and bookmarks. Opening
 * a folder swaps only the cards (calm fades, no shared elements). System back pops one level.
 * [folderId] is an optional initial level.
 */
@Composable
fun BookmarksScreen(
  onBack: () -> Unit,
  onOpenUrl: (url: String, inNewTab: Boolean) -> Unit,
  modifier: Modifier = Modifier,
  folderId: String? = null,
) {
  val repository = appContainer().repository
  val profileId by repository.collectSlice { it.activeProfileId }
  val bookmarks by repository.collectSlice(identity = true) { it.bookmarks }
  val folders by repository.collectSlice(identity = true) { it.folders }
  val pinned by repository.collectSlice(identity = true) { it.pinnedOf(it.activeProfileId) }
  // Just the bookmark data, so the shared BrowserState helpers (paths, subtrees, destinations) can
  // run on it. Page visits, tabs and downloads don't recompose this screen.
  val tree = remember(bookmarks, folders) { BrowserState(bookmarks = bookmarks, folders = folders) }

  // ------------------------------------------------------------- current level
  // null = top level. Falls back to the top level if the folder disappears or the profile changes.
  var currentFolderId by rememberSaveable { mutableStateOf(folderId) }
  val levelValid = currentFolderId == null || folders.any { it.id == currentFolderId && it.profileId == profileId }
  val level = if (levelValid) currentFolderId else null
  LaunchedEffect(levelValid) { if (!levelValid) currentFolderId = null }

  var query by rememberSaveable { mutableStateOf("") }
  var sort by rememberSaveable { mutableStateOf(BookmarkSort.Recent) }
  var dialog by remember { mutableStateOf<BookmarksDialog?>(null) }
  var menuKey by remember { mutableStateOf<String?>(null) }
  val snackbar = remember { SnackbarHostState() }
  val scope = rememberCoroutineScope()
  val context = LocalContext.current
  val clipboard = LocalClipboard.current
  val drag = remember { BookmarkDragState() }

  val profileBookmarks = remember(tree, profileId) { tree.bookmarksOf(profileId) }
  val profileFolders = remember(tree, profileId) { tree.foldersOf(profileId) }
  val trimmedQuery = query.trim()
  val searching = trimmedQuery.isNotEmpty()
  val path = remember(tree, level) { tree.bookmarkFolderPath(level) }
  val levelFolders = remember(profileFolders, level, sort) { profileFolders.filter { it.parentId == level }.sortedFoldersBy(sort) }
  val levelBookmarks = remember(profileBookmarks, level, sort) { profileBookmarks.filter { it.folderId == level }.sortedBookmarksBy(sort) }
  val parentOfLevel = path.dropLast(1).lastOrNull()?.id
  val results =
    remember(profileBookmarks, trimmedQuery, sort) {
      if (trimmedQuery.isEmpty()) emptyList() else profileBookmarks.filter { it.matches(trimmedQuery) }.sortedBookmarksBy(sort)
    }

  fun openLevel(id: String?) {
    menuKey = null
    currentFolderId = id
  }

  // Grid rows above the level's cards: top bar, Favorites (header + grid), All Bookmarks / folder bar.
  val cardsOffset = 1 + (if (pinned.isNotEmpty()) 2 else 0) + 1
  val gridState = rememberLazyGridState()
  // Entering a folder starts at the top; leaving one scrolls back to the folder's card.
  var shownLevel by remember { mutableStateOf(level) }
  LaunchedEffect(level) {
    val previous = shownLevel
    shownLevel = level
    if (previous == level || searching) return@LaunchedEffect
    val previousPath = tree.bookmarkFolderPath(previous)
    if (previousPath.size < path.size) {
      gridState.scrollToItem(0)
    } else {
      val leftFolder = previousPath.getOrNull(path.size)?.id
      val i = levelFolders.indexOfFirst { it.id == leftFolder }
      if (i >= CARDS_VISIBLE_UNDER_HEADER) gridState.scrollToItem(i + cardsOffset)
    }
  }

  // System back pops one folder level before leaving the screen.
  BackHandler(enabled = level != null && !searching) { openLevel(parentOfLevel) }

  fun showMessage(message: String, actionLabel: String? = null, onAction: () -> Unit = {}) {
    scope.launch {
      snackbar.currentSnackbarData?.dismiss()
      val duration = if (actionLabel != null) SnackbarDuration.Long else SnackbarDuration.Short
      if (snackbar.showSnackbar(message, actionLabel, duration = duration) == SnackbarResult.ActionPerformed) onAction()
    }
  }

  val currentOnOpenUrl by rememberUpdatedState(onOpenUrl)

  fun bookmarkActions(bookmark: Bookmark): List<MenuAction> =
    listOf(
      MenuAction("Open in new tab", Icons.AutoMirrored.Rounded.OpenInNew) { currentOnOpenUrl(bookmark.url, true) },
      MenuAction("Edit", Icons.Outlined.Edit) { dialog = BookmarksDialog.Edit(bookmark) },
      MenuAction("Move to…", Icons.AutoMirrored.Rounded.DriveFileMove) { dialog = BookmarksDialog.Move(bookmark) },
      MenuAction("Add to favorites", Icons.Outlined.StarOutline) {
        val already = pinned.any { UrlUtil.sameSite(it.url, bookmark.url) }
        repository.pin(profileId, bookmark.title, bookmark.url)
        showMessage(if (already) "${UrlUtil.displayHost(bookmark.url)} is already in favorites" else "Added to favorites")
      },
      MenuAction("Copy link", Icons.Rounded.ContentCopy) {
        scope.launch { clipboard.setClipEntry(ClipEntry(ClipData.newPlainText(bookmark.title, bookmark.url))) }
        // Android 13+ shows its own clipboard confirmation.
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) showMessage("Link copied")
      },
      MenuAction("Share", Icons.Rounded.Share) {
        val send =
          Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, bookmark.url)
            putExtra(Intent.EXTRA_SUBJECT, bookmark.title)
          }
        context.startActivity(Intent.createChooser(send, null))
      },
      MenuAction("Delete", Icons.Rounded.DeleteOutline, destructive = true) {
        val index = repository.state.value.bookmarks.indexOfFirst { it.id == bookmark.id }
        repository.deleteBookmark(bookmark.id)
        showMessage("Bookmark deleted", "Undo") { repository.restoreBookmark(bookmark, index) }
      },
    )

  fun folderActions(target: BookmarkFolder): List<MenuAction> =
    listOf(
      MenuAction("Rename", Icons.Outlined.DriveFileRenameOutline) { dialog = BookmarksDialog.RenameFolder(target) },
      MenuAction("Move to…", Icons.AutoMirrored.Rounded.DriveFileMove) { dialog = BookmarksDialog.MoveFolder(target) },
      MenuAction("Delete", Icons.Rounded.DeleteOutline, destructive = true) {
        dialog =
          BookmarksDialog.DeleteFolder(
            target,
            count = repository.state.value.bookmarksInSubtree(target.id).size,
            subfolders = repository.state.value.bookmarkFolderSubtree(target.id).size - 1,
          )
      },
    )

  /** Drag-and-drop: bookmark on bookmark = new folder; on a folder = move in; on a zone = move out. */
  fun handleDrop(subject: BookmarkDragSubject, targetKey: String?) {
    targetKey ?: return
    fun moveTo(folderId: String?) =
      when (subject) {
        is BookmarkDragSubject.BookmarkSubject -> repository.moveBookmark(subject.bookmark.id, folderId)
        is BookmarkDragSubject.FolderSubject -> repository.moveFolder(subject.folder.id, folderId)
      }
    when {
      targetKey == ZONE_PARENT -> moveTo(parentOfLevel)
      targetKey == ZONE_TOP -> moveTo(null)
      targetKey.startsWith(folderKey("")) -> moveTo(targetKey.removePrefix(folderKey("")))
      targetKey.startsWith(bookmarkKey("")) -> {
        val created = repository.createFolder(profileId, NEW_FOLDER_NAME, parentId = level)
        repository.moveBookmark(targetKey.removePrefix(bookmarkKey("")), created)
        moveTo(created)
        showMessage("Folder created", "Rename") {
          repository.state.value.folders.firstOrNull { it.id == created }?.let { dialog = BookmarksDialog.RenameFolder(it) }
        }
      }
    }
  }

  val safe = WindowInsets.safeDrawing.asPaddingValues()
  val layoutDirection = LocalLayoutDirection.current
  val contentPadding =
    PaddingValues(
      start = safe.calculateStartPadding(layoutDirection) + BrowseTokens.Space.screen,
      end = safe.calculateEndPadding(layoutDirection) + BrowseTokens.Space.screen,
      top = safe.calculateTopPadding(),
      bottom = safe.calculateBottomPadding() + BrowseTokens.Space.xxl,
    )
  val colors = BrowseTheme.colors

  Box(modifier.fillMaxSize().background(colors.canvas)) {
    // One grid for every level: the top bar, search and Favorites never move or animate; only the
    // level's header and cards change (old ones fade out, the new level's fade in).
    LazyVerticalGrid(
      columns = GridCells.Fixed(2),
      state = gridState,
      contentPadding = contentPadding,
      userScrollEnabled = drag.subject == null,
      verticalArrangement = Arrangement.spacedBy(BrowseTokens.Space.gutter),
      horizontalArrangement = Arrangement.spacedBy(BrowseTokens.Space.gutter),
      modifier = Modifier.fillMaxSize(),
    ) {
      fullSpan("bar") {
        Column {
          BrowseTopBar(
            title = "Bookmarks",
            onBack = onBack,
            modifier = Modifier.bleedHorizontally(BrowseTokens.Space.screen),
          )
          Spacer(Modifier.height(BrowseTokens.Space.sm))
          BrowseSearchBar(
            query = query,
            onQueryChange = { query = it },
            placeholder = "Search bookmarks...",
            onFieldColor = true,
            trailing = {
              TuneMenu(
                sort = sort,
                onSort = { sort = it },
                onNewFolder = { dialog = BookmarksDialog.NewFolder(level) },
              )
            },
          )
        }
      }

      if (!searching && pinned.isNotEmpty()) {
        sectionHeader("Favorites")
        fullSpan("favorites") {
          FavoritesGrid(
            sites = pinned,
            onOpen = { site, inNewTab -> onOpenUrl(site.url, inNewTab) },
            onRemove = { site ->
              val index = pinned.indexOfFirst { it.id == site.id }
              repository.unpin(profileId, site.id)
              showMessage("Removed from favorites", "Undo") { repository.restorePinned(profileId, site, index) }
            },
          )
        }
      }

      /** Card modifier: item fades, drop target, dimmed while lifted, outlined while hovered. */
      @Composable
      fun Modifier.cardChrome(key: String): Modifier {
        UnregisterOnDispose(drag, key)
        val dragging = drag.subject?.key == key
        val hovered = drag.hoverKey == key
        return this.dropTarget(drag, key)
          .graphicsLayer {
            alpha = if (dragging) DRAGGED_SOURCE_ALPHA else 1f
            val scale = if (hovered) HOVER_SCALE else 1f
            scaleX = scale
            scaleY = scale
          }
          .then(if (hovered) Modifier.border(BrowseTokens.Size.currentTabOutline, colors.accent, BrowseTokens.Shape.lg) else Modifier)
      }

      fun bookmarkItems(list: List<Bookmark>) =
        items(list, key = { bookmarkKey(it.id) }, contentType = { "bookmark" }) { bookmark ->
          val key = bookmarkKey(bookmark.id)
          BookmarkCard(
            bookmark = bookmark,
            onMenu = { menuKey = key },
            menu = { CardActionsDropdown(menuKey == key, { menuKey = null }, remember(bookmark, pinned, profileId) { bookmarkActions(bookmark) }) },
            modifier =
              Modifier.animateItem(fadeInSpec = cardFadeIn, placementSpec = cardPlacement, fadeOutSpec = cardFadeOut)
                .cardChrome(key)
                .cardGestures(
                  drag,
                  BookmarkDragSubject.BookmarkSubject(bookmark),
                  dragEnabled = !searching,
                  onTap = { onOpenUrl(bookmark.url, false) },
                  onMenu = { menuKey = key },
                  onDrop = ::handleDrop,
                ),
          )
        }

      if (searching) {
        if (results.isEmpty()) {
          fullSpan("empty") {
            EmptyState(Icons.Outlined.SearchOff, "No results", "No bookmarks match “$trimmedQuery”")
          }
        } else {
          sectionHeader(Format.count(results.size, "result"))
          bookmarkItems(results)
        }
      } else {
        if (level == null) {
          sectionHeader("All Bookmarks", animated = true)
        } else {
          fullSpan("folderBar:$level") {
            val folder = path.last()
            BookmarkFolderBar(
              path = path,
              bookmarkCount = tree.bookmarksInSubtree(folder.id).size,
              onBack = { openLevel(parentOfLevel) },
              onNavigate = ::openLevel,
              actions = remember(folder) { folderActions(folder) },
              modifier =
                Modifier.animateItem(fadeInSpec = cardFadeIn, placementSpec = cardPlacement, fadeOutSpec = cardFadeOut)
                  .padding(top = SECTION_GAP),
            )
          }
        }
        if (levelFolders.isEmpty() && levelBookmarks.isEmpty()) {
          fullSpan("empty:$level") {
            val emptyModifier = Modifier.animateItem(fadeInSpec = cardFadeIn, placementSpec = cardPlacement, fadeOutSpec = cardFadeOut)
            if (level == null) {
              EmptyState(Icons.Outlined.BookmarkBorder, "No bookmarks yet", "Tap ☆ in the page menu to save pages here", emptyModifier)
            } else {
              EmptyState(Icons.Outlined.FolderOpen, "This folder is empty", "Use “Move to…” on a bookmark, or drop one on a folder card", emptyModifier)
            }
          }
        }
        items(levelFolders, key = { folderKey(it.id) }, contentType = { "folder" }) { f ->
          val key = folderKey(f.id)
          val contents = remember(tree, f.id) { tree.bookmarksInSubtree(f.id) }
          FolderCard(
            folder = f,
            count = contents.size,
            previews = contents.take(PREVIEW_COUNT).map { ThumbSource(it.url) },
            onMenu = { menuKey = key },
            menu = { CardActionsDropdown(menuKey == key, { menuKey = null }, remember(f) { folderActions(f) }) },
            modifier =
              Modifier.animateItem(fadeInSpec = cardFadeIn, placementSpec = cardPlacement, fadeOutSpec = cardFadeOut)
                .cardChrome(key)
                .cardGestures(
                  drag,
                  BookmarkDragSubject.FolderSubject(f),
                  dragEnabled = true,
                  onTap = { openLevel(f.id) },
                  onMenu = { menuKey = key },
                  onDrop = ::handleDrop,
                ),
          )
        }
        bookmarkItems(levelBookmarks)
      }
    }

    // While dragging: drop zones (inside a folder) or a hint (top level), under the status bar.
    BookmarkDragZones(
      drag = drag,
      visible = drag.subject != null,
      parentName = if (level == null) null else path.dropLast(1).lastOrNull()?.name ?: "Bookmarks",
      showTopLevel = path.size >= 2,
      modifier = Modifier.align(Alignment.TopCenter).padding(top = safe.calculateTopPadding() + BrowseTokens.Space.sm),
    )

    // The lifted card follows the finger, drawn above everything.
    drag.subject?.let { subject ->
      BookmarkDragGhost(drag) {
        when (subject) {
          is BookmarkDragSubject.BookmarkSubject -> BookmarkCard(subject.bookmark)
          is BookmarkDragSubject.FolderSubject -> {
            val contents = tree.bookmarksInSubtree(subject.folder.id)
            FolderCard(subject.folder, contents.size, contents.take(PREVIEW_COUNT).map { ThumbSource(it.url) })
          }
        }
      }
    }

    SnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter).windowInsetsPadding(WindowInsets.safeDrawing))
  }

  when (val d = dialog) {
    null -> Unit
    is BookmarksDialog.NewFolder ->
      FolderNameDialog("New folder", "", "Create", onDismiss = { dialog = null }) { name ->
        repository.createFolder(profileId, name, parentId = d.parentId)
        dialog = null
      }
    is BookmarksDialog.RenameFolder ->
      FolderNameDialog("Rename folder", d.folder.name, "Rename", onDismiss = { dialog = null }) { name ->
        repository.renameFolder(d.folder.id, name)
        dialog = null
      }
    is BookmarksDialog.MoveFolder ->
      MoveToFolderDialog(
        title = "Move “${d.folder.name}” to",
        current = d.folder.parentId,
        options = remember(tree, d.folder) { tree.folderDestinations(d.folder) },
        onDismiss = { dialog = null },
      ) { target ->
        repository.moveFolder(d.folder.id, target)
        dialog = null
        showMessage("Moved to ${tree.bookmarkFolderLabel(target)}")
      }
    is BookmarksDialog.DeleteFolder ->
      DeleteFolderDialog(d.folder, d.count, d.subfolders, onDismiss = { dialog = null }) {
        dialog = null
        // Deleting the folder being viewed (or one of its ancestors) returns to its parent.
        if (path.any { it.id == d.folder.id }) openLevel(d.folder.parentId)
        repository.deleteFolder(d.folder.id)
      }
    is BookmarksDialog.Edit ->
      EditBookmarkDialog(
        d.bookmark,
        remember(tree, profileId) { tree.bookmarkDestinations(profileId) },
        repository.collectSlice { it.settings.searchUrlTemplate }.value,
        onDismiss = { dialog = null },
      ) { title, url, target ->
        repository.updateBookmark(d.bookmark.id) { it.copy(title = title, url = url, folderId = target) }
        dialog = null
      }
    is BookmarksDialog.Move ->
      MoveToFolderDialog(
        title = "Move to folder",
        current = d.bookmark.folderId,
        options = remember(tree, profileId) { tree.bookmarkDestinations(profileId) },
        onDismiss = { dialog = null },
      ) { target ->
        repository.moveBookmark(d.bookmark.id, target)
        dialog = null
        showMessage("Moved to ${tree.bookmarkFolderLabel(target)}")
      }
  }
}

private const val NEW_FOLDER_NAME = "Folder"
private const val PREVIEW_COUNT = 3
private const val DRAGGED_SOURCE_ALPHA = 0.3f
private const val HOVER_SCALE = 1.04f

/** Cards this early in the level are visible under the header, so leaving a folder keeps the top. */
private const val CARDS_VISIBLE_UNDER_HEADER = 4

/** Space above a section header / the folder bar: 24 dp, of which the grid's spacing supplies 12. */
private val SECTION_GAP = BrowseTokens.Space.xxl - BrowseTokens.Space.gutter
private val cardFadeIn = BrowseMotion.enter<Float>(BrowseTokens.Motion.medium)
private val cardFadeOut = BrowseMotion.exit<Float>()
private val cardPlacement = BrowseMotion.standard<IntOffset>()

/** Tune button: sort order, plus "New folder" (created at the current level). */
@Composable
private fun TuneMenu(sort: BookmarkSort, onSort: (BookmarkSort) -> Unit, onNewFolder: (() -> Unit)?) {
  var open by remember { mutableStateOf(false) }
  val colors = BrowseTheme.colors
  Box {
    IconButton(onClick = { open = true }) {
      Icon(Icons.Rounded.Tune, "Sort and organize", Modifier.size(BrowseTokens.Size.iconSmall), tint = colors.textSecondary)
    }
    DropdownMenu(expanded = open, onDismissRequest = { open = false }, shape = BrowseTokens.Shape.md) {
      CapsLabel("Sort by", Modifier.padding(horizontal = BrowseTokens.Space.lg, vertical = BrowseTokens.Space.sm))
      BookmarkSort.entries.forEach { option ->
        val isSelected = option == sort
        DropdownMenuItem(
          text = { Text(option.label, color = colors.textPrimary) },
          leadingIcon = {
            if (isSelected) Icon(Icons.Rounded.Check, null, tint = colors.accent)
            else Spacer(Modifier.size(BrowseTokens.Size.icon))
          },
          onClick = { open = false; onSort(option) },
          modifier = Modifier.semantics { selected = isSelected },
        )
      }
      if (onNewFolder != null) {
        DropdownMenuItem(
          text = { Text("New folder", color = colors.textPrimary) },
          leadingIcon = { Icon(Icons.Rounded.CreateNewFolder, null, tint = colors.textPrimary) },
          onClick = { open = false; onNewFolder() },
        )
      }
    }
  }
}

private fun LazyGridScope.fullSpan(key: String, content: @Composable LazyGridItemScope.() -> Unit) =
  item(key = key, span = { GridItemSpan(maxLineSpan) }, contentType = key, content = content)

/** `titleMedium` header: 24 dp above, 12 dp to the content (the grid's spacing supplies 12 dp of each). */
private fun LazyGridScope.sectionHeader(text: String, animated: Boolean = false) =
  fullSpan("header-$text") {
    val fade = if (animated) Modifier.animateItem(fadeInSpec = cardFadeIn, placementSpec = cardPlacement, fadeOutSpec = cardFadeOut) else Modifier
    SectionHeader(text, fade.fillMaxWidth().padding(top = SECTION_GAP))
  }

/** Lets a full-span item ignore the grid's horizontal content padding (the top bar has its own). */
private fun Modifier.bleedHorizontally(amount: Dp): Modifier = layout { measurable, constraints ->
  val extra = amount.roundToPx() * 2
  val placeable = measurable.measure(constraints.offset(horizontal = extra))
  layout(placeable.width - extra, placeable.height) { placeable.place(-amount.roundToPx(), 0) }
}
