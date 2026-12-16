package com.vivianludrick.browse.ui.tabs

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ChevronLeft
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Tab
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.animation.core.animate
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import android.widget.Toast
import com.vivianludrick.browse.appContainer
import com.vivianludrick.browse.data.BrowserRepository
import com.vivianludrick.browse.data.collectSlice
import com.vivianludrick.browse.data.model.Tab
import com.vivianludrick.browse.data.model.TabGroup
import com.vivianludrick.browse.data.model.TabTreeItem
import com.vivianludrick.browse.data.model.groupPath
import com.vivianludrick.browse.data.model.tabLevel
import com.vivianludrick.browse.ui.components.CircleButton
import com.vivianludrick.browse.ui.components.EmptyState
import com.vivianludrick.browse.ui.components.PinnedGrid
import com.vivianludrick.browse.ui.newtab.IncognitoIcon
import com.vivianludrick.browse.ui.newtab.NameDialog
import com.vivianludrick.browse.ui.newtab.ProfileHeader
import com.vivianludrick.browse.ui.newtab.SpacesSheet
import com.vivianludrick.browse.ui.newtab.StatusBarIcons
import com.vivianludrick.browse.ui.newtab.SpaceGradient
import com.vivianludrick.browse.ui.newtab.rememberProfileSpaces
import com.vivianludrick.browse.ui.theme.BrowseTheme
import com.vivianludrick.browse.ui.theme.BrowseMotion
import com.vivianludrick.browse.ui.theme.BrowseTokens
import com.vivianludrick.browse.util.UrlUtil
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/**
 * Tabs overview (DESIGN.md §9.4). Profiles live here: the header pager switches spaces, the
 * incognito button toggles the incognito space. [onShowBrowser]: go back to the page after
 * selecting/creating a tab.
 */
@Composable
fun TabsScreen(
  onBack: () -> Unit,
  onShowBrowser: () -> Unit,
  onOpenSettings: () -> Unit,
  onNewTab: (groupId: String?) -> Unit,
  modifier: Modifier = Modifier,
) {
  val repository = appContainer().repository
  val incognito by repository.collectSlice { it.incognito }
  val dark = incognito || isSystemInDarkTheme()
  // The status bar sits on the space's gradient: pastel (dark icons) unless incognito.
  StatusBarIcons(darkIcons = !incognito)
  BrowseTheme(darkTheme = dark) {
    TabsContent(incognito, repository, onBack, onShowBrowser, onOpenSettings, onNewTab, modifier)
  }
}

@Composable
private fun TabsContent(
  incognito: Boolean,
  repository: BrowserRepository,
  onBack: () -> Unit,
  onShowBrowser: () -> Unit,
  onOpenSettings: () -> Unit,
  onNewTab: (groupId: String?) -> Unit,
  modifier: Modifier,
) {
  val colors = BrowseTheme.colors
  val context = LocalContext.current
  val spaces = rememberProfileSpaces(repository)
  // Horizontal swipe on the grid (px), for switching spaces.
  var spaceSwipe by remember { mutableFloatStateOf(0f) }
  val swipeLimit = with(LocalDensity.current) { SWIPE_LIMIT.toPx() }
  val snackbar = remember { SnackbarHostState() }
  val scope = rememberCoroutineScope()
  // Narrow slices: page visits, thumbnails and downloads don't recompose this screen unless they
  // change what it shows.
  val spaceKey by repository.collectSlice { it.spaceKey }
  val profileName by repository.collectSlice { it.activeProfile?.name }
  val pinned by repository.collectSlice(identity = true) { it.pinnedOf(it.activeProfileId) }
  val currentTabId by repository.collectSlice { it.activeTab?.id }
  val noVisibleTabs by repository.collectSlice { s -> s.visibleTabs.isEmpty() }
  // Folders on the path to the current tab: their cards get the current outline.
  val currentPathIds by repository.collectSlice { s -> s.groupPath(s.activeTab?.groupId).mapTo(HashSet()) { it.id } }

  // ------------------------------------------------------------- current level
  // null = top level. Reset when the space (profile / incognito) changes or the folder disappears.
  var currentGroupId by rememberSaveable { mutableStateOf<String?>(null) }
  var levelSpace by rememberSaveable { mutableStateOf(spaceKey) }
  val openGroupId = currentGroupId
  val groupExists by
    repository.collectSlice(openGroupId) { s -> openGroupId == null || s.groups.any { it.id == openGroupId && it.profileId == s.activeProfileId } }
  val levelValid = levelSpace == spaceKey && (currentGroupId == null || groupExists)
  val level = if (levelValid) currentGroupId else null
  LaunchedEffect(levelValid, spaceKey) {
    if (!levelValid) {
      currentGroupId = null
      levelSpace = spaceKey
    }
  }
  val path by repository.collectSlice(level) { it.groupPath(level) }
  val items by repository.collectSlice(level, heavy = true) { it.tabLevel(level) }
  val drag = remember { TabDragState() }
  // Open with the current tab's card (or the folder holding it) on screen.
  val gridState =
    rememberLazyGridState(
      initialFirstVisibleItemIndex =
        items.indexOfFirst { it is TabTreeItem.TabItem && it.tab.id == currentTabId || it is TabTreeItem.GroupItem && it.group.id in currentPathIds }
          .let { i -> if (i < CARDS_VISIBLE_UNDER_HEADER) 0 else i + 1 + (if (!incognito && pinned.isNotEmpty()) 1 else 0) }
    )
  // Entering a folder starts at its top; leaving one scrolls back to the folder's card.
  var shownLevel by remember { mutableStateOf(level) }
  LaunchedEffect(level) {
    val previous = shownLevel
    shownLevel = level
    if (previous == level) return@LaunchedEffect
    val state = repository.state.value
    val deeper = state.groupPath(level).size > state.groupPath(previous).size
    if (deeper) {
      gridState.scrollToItem(0)
    } else {
      val leftFolder = state.groupPath(previous).getOrNull(state.groupPath(level).size)?.id
      val i = items.indexOfFirst { it is TabTreeItem.GroupItem && it.group.id == leftFolder }
      if (i >= CARDS_VISIBLE_UNDER_HEADER) gridState.scrollToItem(i + 1 + (if (!incognito && pinned.isNotEmpty()) 1 else 0))
    }
  }

  var showSpaces by rememberSaveable { mutableStateOf(false) }
  var menuItemKey by remember { mutableStateOf<String?>(null) }
  var moveTabId by rememberSaveable { mutableStateOf<String?>(null) }
  var moveGroupId by rememberSaveable { mutableStateOf<String?>(null) }
  var newFolderForTab by rememberSaveable { mutableStateOf<String?>(null) }
  var renameGroupId by rememberSaveable { mutableStateOf<String?>(null) }

  // With no tabs the browser shows the space's new-tab home, so going back is always fine.
  fun back() = onBack()

  BackHandler(enabled = noVisibleTabs) { back() }
  // Registered later, so it wins: system back pops one folder level before leaving the screen.
  BackHandler(enabled = level != null) { currentGroupId = path.dropLast(1).lastOrNull()?.id }

  fun open(tab: Tab) {
    repository.selectTab(tab.id)
    onShowBrowser()
  }

  fun undoable(message: String, snapshot: ClosedSnapshot) {
    scope.showUndo(snackbar, message) { repository.restore(snapshot) }
  }

  fun closeTab(tab: Tab) = undoable("Tab closed", repository.closeTabsForUndo(setOf(tab.id)))

  fun closeFolder(group: TabGroup) {
    // Closing the folder being viewed returns to its parent.
    if (group.id == level) currentGroupId = group.parentId
    undoable("Closed “${group.name}”", repository.closeGroupForUndo(group.id))
  }

  fun actionsFor(group: TabGroup) =
    folderActions(
      onRename = { renameGroupId = group.id },
      onMove = { moveGroupId = group.id },
      onClose = { closeFolder(group) },
    )

  /** Drag-and-drop: tab on tab = new folder; on a folder = move in; on a zone = move out. */
  fun handleDrop(subject: DragSubject, targetKey: String?) {
    targetKey ?: return
    val parentOfLevel = path.dropLast(1).lastOrNull()?.id
    fun moveTo(groupId: String?) =
      when (subject) {
        is DragSubject.TabSubject -> repository.moveTabToGroup(subject.tab.id, groupId)
        is DragSubject.GroupSubject -> repository.moveGroup(subject.group.id, groupId)
      }
    when {
      targetKey == ZONE_PARENT -> moveTo(parentOfLevel)
      targetKey == ZONE_TOP -> moveTo(null)
      targetKey.startsWith("group:") -> moveTo(targetKey.removePrefix("group:"))
      targetKey.startsWith("tab:") -> {
        val targetTab = targetKey.removePrefix("tab:")
        val created =
          when (subject) {
            is DragSubject.TabSubject -> repository.createGroup(NEW_FOLDER_NAME, listOf(targetTab, subject.tab.id), parentId = level)
            is DragSubject.GroupSubject ->
              repository.createGroup(NEW_FOLDER_NAME, listOf(targetTab), parentId = level).also { repository.moveGroup(subject.group.id, it) }
          }
        scope.launch {
          snackbar.currentSnackbarData?.dismiss()
          val result = snackbar.showSnackbar("Folder created", actionLabel = "Rename", duration = SnackbarDuration.Short)
          if (result == SnackbarResult.ActionPerformed) renameGroupId = created
        }
      }
    }
  }

  val bars = WindowInsets.navigationBars.asPaddingValues()
  val bottomPadding = bars.calculateBottomPadding() + BrowseTokens.Size.bottomBarButton + BrowseTokens.Space.md * 2
  val statusTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()

  Box(modifier.fillMaxSize().background(colors.canvas)) {
    // The space's gradient (same as its new-tab page) fills the whole screen behind the cards, so
    // each space has its own colour. It cross-fades as you swipe between spaces.
    SpaceGradient(spaces, Modifier.fillMaxSize())

    // Opening a folder keeps the screen as it is (header, profiles, pinned, bottom bar): the folder
    // card expands into the folder bar (shared bounds) and only the cards below change.
    // One grid for every level: the header, profiles and pinned tabs never move or animate; only
    // the cards change (old ones fade out, the folder's fade in). No shared-element overlays.
    LazyVerticalGrid(
      columns = GridCells.Fixed(2),
      state = gridState,
      modifier =
        Modifier.fillMaxSize()
          // Swipe sideways anywhere to switch space. Independent of the header's pager, which may
          // be scrolled out of the grid (not composed); the cards follow the finger meanwhile.
          .draggable(
            orientation = Orientation.Horizontal,
            enabled = drag.subject == null,
            state = rememberDraggableState { dx -> spaceSwipe = (spaceSwipe + dx).coerceIn(-swipeLimit, swipeLimit) },
            onDragStopped = { velocity ->
              val direction =
                when {
                  velocity < -SWIPE_FLING_VELOCITY || spaceSwipe < -SWIPE_COMMIT_PX -> 1 // finger left → next space
                  velocity > SWIPE_FLING_VELOCITY || spaceSwipe > SWIPE_COMMIT_PX -> -1
                  else -> 0
                }
              val target = (spaces.activePage + direction).coerceIn(0, spaces.pageCount - 1)
              if (target != spaces.activePage) {
                spaces.switchTo(target)
                spaceSwipe = 0f
              } else {
                animate(spaceSwipe, 0f, animationSpec = BrowseMotion.standard()) { v, _ -> spaceSwipe = v }
              }
            },
          )
          // Feedback while dragging: the cards slide and fade a little (drawn in the layer).
          .graphicsLayer {
            translationX = spaceSwipe * SWIPE_CONTENT_SHIFT
            alpha = 1f - (kotlin.math.abs(spaceSwipe) / swipeLimit) * SWIPE_CONTENT_FADE
          },
      userScrollEnabled = drag.subject == null,
      contentPadding =
        PaddingValues(
          start = BrowseTokens.Space.screen,
          end = BrowseTokens.Space.screen,
          top = statusTop + BrowseTokens.Space.sm,
          bottom = bottomPadding,
        ),
      horizontalArrangement = Arrangement.spacedBy(BrowseTokens.Space.gutter),
      verticalArrangement = Arrangement.spacedBy(BrowseTokens.Space.gutter),
    ) {
      item(key = "header", span = { GridItemSpan(maxLineSpan) }, contentType = "header") {
        // Spaces pager only: incognito is its first page (swipe right from the first profile).
        // Drawn on the gradient, so it uses the gradient's theme (light pastel, dark in incognito)
        // rather than the system theme, exactly like the new-tab page header.
        BrowseTheme(darkTheme = incognito) {
          ProfileHeader(
            spaces = spaces,
            onOpenSpaces = { showSpaces = true },
            modifier = Modifier.fillMaxWidth().height(BrowseTokens.Size.topBar),
            // The grid has a screen margin; neighbours should still be cut by the real screen edge.
            screenEdgeOffset = BrowseTokens.Space.screen,
          )
        }
      }
      if (!incognito && pinned.isNotEmpty()) {
        item(key = "pinned", span = { GridItemSpan(maxLineSpan) }, contentType = "pinned") {
          PinnedGrid(
            sites = pinned,
            onClick = { site ->
              repository.newTab(site.url)
              onShowBrowser()
            },
          )
        }
      }
      if (level != null) {
        item(key = "folderHeader:$level", span = { GridItemSpan(maxLineSpan) }, contentType = "folderHeader") {
          val group = path.lastOrNull()
          FolderHeader(
            root = if (incognito) "Incognito" else profileName ?: "Tabs",
            path = path,
            tabCount = items.sumOf { if (it is TabTreeItem.GroupItem) it.tabCount else 1 },
            onBack = { currentGroupId = path.dropLast(1).lastOrNull()?.id },
            onNavigate = { currentGroupId = it },
            actions = if (group != null) actionsFor(group) else emptyList(),
            modifier = Modifier.animateItem(fadeInSpec = cardFadeIn, placementSpec = cardPlacement, fadeOutSpec = cardFadeOut),
          )
        }
      }
      if (items.isEmpty()) {
        item(key = "empty:$level", span = { GridItemSpan(maxLineSpan) }, contentType = "empty") {
          EmptyState(
            icon = if (level != null) Icons.Outlined.Folder else if (incognito) IncognitoIcon else Icons.Rounded.Tab,
            title =
              when {
                level != null -> "This folder is empty"
                incognito -> "No incognito tabs"
                else -> "No open tabs"
              },
            hint =
              when {
                level != null -> "Tap + to open a tab in this folder."
                incognito -> "Incognito tabs aren’t saved to history. Tap + to open one."
                else -> "Tap + to open a new tab in ${profileName ?: "this space"}."
              },
            modifier = Modifier.animateItem(fadeInSpec = cardFadeIn, placementSpec = cardPlacement, fadeOutSpec = cardFadeOut),
          )
        }
      }
      items(items, key = { it.key }, contentType = { if (it is TabTreeItem.TabItem) "tab" else "group" }) { item ->
        UnregisterOnDispose(drag, item.key)
        val dragging = drag.subject?.key == item.key
        val hovered = drag.hoverKey == item.key
        val cardModifier =
          Modifier.animateItem(fadeInSpec = cardFadeIn, placementSpec = cardPlacement, fadeOutSpec = cardFadeOut)
            .dropTarget(drag, item.key)
            .graphicsLayer {
              alpha = if (dragging) DRAGGED_SOURCE_ALPHA else 1f
              val scale = if (hovered) HOVER_SCALE else 1f
              scaleX = scale
              scaleY = scale
            }
            .then(if (hovered) Modifier.border(BrowseTokens.Size.currentTabOutline, colors.accent, BrowseTokens.Shape.lg) else Modifier)
        when (item) {
          is TabTreeItem.TabItem -> {
            val tab = item.tab
            TabCard(
              tab = tab,
              site = siteLabel(tab.url, pinned),
              isCurrent = tab.id == currentTabId,
              onClose = { closeTab(tab) },
              interactive = false,
              modifier =
                cardModifier.cardGestures(
                  drag,
                  DragSubject.TabSubject(tab),
                  onTap = { open(tab) },
                  onMenu = { menuItemKey = item.key },
                  onDrop = ::handleDrop,
                ),
              menu = {
                TabMenu(
                  expanded = menuItemKey == item.key,
                  onDismiss = { menuItemKey = null },
                  inFolder = tab.groupId != null,
                  canPin = tab.url != null && UrlUtil.isWebUrl(tab.url) && !tab.incognito,
                  onMoveTo = { moveTabId = tab.id },
                  onRemoveFromFolder = {
                    val parent = repository.state.value.groups.firstOrNull { it.id == tab.groupId }?.parentId
                    repository.moveTabToGroup(tab.id, parent)
                  },
                  onPin = {
                    val url = tab.url ?: return@TabMenu
                    val already = pinned.any { UrlUtil.sameSite(it.url, url) }
                    repository.pin(repository.state.value.activeProfileId, siteLabel(url, pinned), url)
                    Toast.makeText(context, if (already) "Already pinned" else "Pinned ${siteLabel(url, pinned)}", Toast.LENGTH_SHORT).show()
                  },
                  onClose = { closeTab(tab) },
                )
              },
            )
          }
          is TabTreeItem.GroupItem ->
            GroupCard(
              item = item,
              containsCurrent = item.group.id in currentPathIds,
              onClose = { closeFolder(item.group) },
              interactive = false,
              modifier =
                cardModifier.cardGestures(
                  drag,
                  DragSubject.GroupSubject(item.group),
                  onTap = { currentGroupId = item.group.id; levelSpace = spaceKey },
                  onMenu = { menuItemKey = item.key },
                  onDrop = ::handleDrop,
                ),
              menu = { ActionsDropdown(menuItemKey == item.key, { menuItemKey = null }, actionsFor(item.group)) },
            )
        }
      }
    }

    // While dragging: drop zones (inside a folder) or a hint (top level), pinned under the status bar.
    DragZones(
      drag = drag,
      visible = drag.subject != null,
      parentName = if (level == null) null else path.dropLast(1).lastOrNull()?.name ?: (if (incognito) "Incognito" else profileName ?: "Tabs"),
      showTopLevel = path.size >= 2,
      modifier = Modifier.align(Alignment.TopCenter).padding(top = statusTop + BrowseTokens.Space.sm),
    )

    // The lifted card follows the finger, drawn above everything.
    drag.subject?.let { subject ->
      DragGhost(drag, subject, items, currentTabId, pinned)
    }

    SnackbarHost(
      snackbar,
      Modifier.align(Alignment.BottomCenter).padding(bottom = bottomPadding),
    )

    // Floating bottom bar (§9.4).
    Row(
      Modifier.align(Alignment.BottomCenter)
        .fillMaxWidth()
        .windowInsetsPadding(WindowInsets.navigationBars)
        .padding(horizontal = BrowseTokens.Space.screen, vertical = BrowseTokens.Space.md),
      horizontalArrangement = Arrangement.SpaceBetween,
      verticalAlignment = Alignment.CenterVertically,
    ) {
      CircleButton(Icons.Rounded.ChevronLeft, "Back to page", ::back)
      // Opens the new-tab screen; the tab is created only when something is opened from it.
      CircleButton(Icons.Rounded.Add, if (level != null) "New tab in this folder" else "New tab", { onNewTab(level) })
      CircleButton(Icons.Rounded.Settings, "Settings", onOpenSettings)
    }
  }

  // ---------------------------------------------------------------- overlays
  if (showSpaces) SpacesSheet(repository, onDismiss = { showSpaces = false })

  moveTabId?.let { id ->
    // null = the tab is gone.
    val options = repository.collectSlice(id) { s -> s.tabs.firstOrNull { it.id == id }?.let { s.tabDestinations(it.groupId) } }.value
    if (options == null) {
      LaunchedEffect(id) { moveTabId = null }
    } else {
      FolderPickerDialog(
        title = "Move to folder",
        options = options,
        onPick = { repository.moveTabToGroup(id, it) },
        onDismiss = { moveTabId = null },
        onNewFolder = { newFolderForTab = id },
      )
    }
  }

  moveGroupId?.let { id ->
    val target = repository.collectSlice(id) { s -> s.groups.firstOrNull { it.id == id }?.let { it to s.groupDestinations(it) } }.value
    if (target == null) {
      LaunchedEffect(id) { moveGroupId = null }
    } else {
      val (group, options) = target
      FolderPickerDialog(
        title = "Move “${group.name}” to",
        options = options,
        onPick = { repository.moveGroup(id, it) },
        onDismiss = { moveGroupId = null },
      )
    }
  }

  newFolderForTab?.let { tabId ->
    NameDialog(
      title = "New folder",
      label = "Folder name",
      confirmLabel = "Create",
      onConfirm = { name -> repository.createGroup(name, listOf(tabId), parentId = level) },
      onDismiss = { newFolderForTab = null },
    )
  }

  renameGroupId?.let { id ->
    val group = repository.collectSlice(id) { s -> s.groups.firstOrNull { it.id == id } }.value
    if (group == null) {
      LaunchedEffect(id) { renameGroupId = null }
    } else {
      NameDialog(
        title = "Rename folder",
        label = "Folder name",
        confirmLabel = "Rename",
        initial = group.name,
        onConfirm = { repository.renameGroup(id, it) },
        onDismiss = { renameGroupId = null },
      )
    }
  }
}

private const val NEW_FOLDER_NAME = "Folder"
/** Space swipe on the grid: pager pages per screen-width of finger travel, fling speed, card feedback. */
private const val SWIPE_FLING_VELOCITY = 1200f
private const val SWIPE_COMMIT_PX = 160f
private val SWIPE_LIMIT = 160.dp
private const val SWIPE_CONTENT_SHIFT = 0.5f
private const val SWIPE_CONTENT_FADE = 0.6f
private const val DRAGGED_SOURCE_ALPHA = 0.3f
private const val HOVER_SCALE = 1.04f
private val cardFadeIn = BrowseMotion.enter<Float>(BrowseTokens.Motion.medium)
private val cardFadeOut = BrowseMotion.exit<Float>()
private val cardPlacement = BrowseMotion.standard<androidx.compose.ui.unit.IntOffset>()

/** Cards this early in the grid are visible without scrolling, so keep the header in view. */
private const val CARDS_VISIBLE_UNDER_HEADER = 4

private fun CoroutineScope.showUndo(snackbar: SnackbarHostState, message: String, onUndo: () -> Unit) {
  launch {
    snackbar.currentSnackbarData?.dismiss()
    val result = snackbar.showSnackbar(message, actionLabel = "Undo", withDismissAction = false, duration = SnackbarDuration.Short)
    if (result == SnackbarResult.ActionPerformed) onUndo()
  }
}

