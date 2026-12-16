package com.vivianludrick.browse.ui.newtab

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.unit.IntOffset
import com.vivianludrick.browse.appContainer
import com.vivianludrick.browse.data.collectSlice
import com.vivianludrick.browse.ui.browser.LocalTabSessions
import com.vivianludrick.browse.ui.theme.BrowseMotion
import com.vivianludrick.browse.ui.theme.BrowseTheme
import com.vivianludrick.browse.ui.theme.BrowseTokens
import kotlin.math.roundToInt
import kotlinx.coroutines.launch

/**
 * The search drawer is ONE thing everywhere (new tab from Tabs "+", a space's home, the URL bar on
 * a page): same height (65 %), same slide in/out, drag-down / Back / tap-above to close, same
 * focus, same footer. The only differences are what sits above it and what submit does.
 */
sealed interface DrawerMode {
  /** Open something in a NEW tab (created only on submit), inside [groupId] if given. */
  data class NewTab(val groupId: String? = null) : DrawerMode

  /** Change the current tab's address; the field starts with [url], selected. */
  data class EditUrl(val url: String) : DrawerMode
}

/** Opens / closes the app-wide drawer. Provided by navigation as [LocalDrawer]. */
@Stable
class DrawerController {
  var mode by mutableStateOf<DrawerMode?>(null)
    private set

  fun openNewTab(groupId: String? = null) {
    mode = DrawerMode.NewTab(groupId)
  }

  fun editUrl(url: String) {
    mode = DrawerMode.EditUrl(url)
  }

  fun close() {
    mode = null
  }
}

val LocalDrawer = staticCompositionLocalOf<DrawerController> { error("No DrawerController provided") }

/** Fraction of the screen above the drawer (the drawer itself is 65 %). */
private const val ABOVE_DRAWER_FRACTION = 0.35f
private const val DISMISS_DRAG_PX = 240f
private const val DISMISS_VELOCITY = 1800f

/**
 * App-level host, drawn above every screen. [onOpened]: a tab was created (show the browser).
 * [onOpenTabs]: the footer's tab-count button.
 */
@Composable
fun DrawerHost(controller: DrawerController, onOpened: () -> Unit, onOpenTabs: () -> Unit) {
  val mode = controller.mode
  // Keep the last mode while the exit animation runs.
  var shown by remember { mutableStateOf<DrawerMode?>(null) }
  if (mode != null) shown = mode
  BackHandler(enabled = mode != null) { controller.close() }
  // One pager shared by the space name above and the dots in the footer.
  val spaces = rememberProfileSpaces(appContainer().repository)

  AnimatedVisibility(mode != null, enter = fadeIn(BrowseMotion.enter(BrowseTokens.Motion.medium)), exit = fadeOut(BrowseMotion.exit())) {
    shown?.let { Backdrop(it, spaces, onTapEmpty = controller::close) }
  }
  AnimatedVisibility(
    visible = mode != null,
    enter = slideInVertically(BrowseMotion.enter()) { it },
    exit = slideOutVertically(BrowseMotion.exit()) { it },
  ) {
    shown?.let {
      DrawerPanel(
        mode = it,
        spaces = spaces,
        onClose = controller::close,
        onOpened = {
          controller.close()
          onOpened()
        },
        onOpenTabs = {
          controller.close()
          onOpenTabs()
        },
      )
    }
  }
}

/**
 * A space's home when it has no tabs: the same backdrop and drawer, just not dismissible
 * (there's nothing to go back to). Opening something creates the space's first tab.
 */
@Composable
fun NewTabPage(onOpenTabs: () -> Unit, modifier: Modifier = Modifier) {
  val spaces = rememberProfileSpaces(appContainer().repository)
  Box(modifier.fillMaxSize()) {
    Backdrop(DrawerMode.NewTab(), spaces, onTapEmpty = null)
    DrawerPanel(mode = DrawerMode.NewTab(), spaces = spaces, onClose = null, onOpened = {}, onOpenTabs = onOpenTabs)
  }
}

/** What's above the drawer: the space's gradient and name (new tab), or the dimmed page (edit URL). */
@Composable
private fun Backdrop(mode: DrawerMode, spaces: ProfileSpaces, onTapEmpty: (() -> Unit)?) {
  when (mode) {
    is DrawerMode.EditUrl ->
      Box(
        Modifier.fillMaxSize()
          .background(Color.Black.copy(alpha = BrowseTokens.Elevation.scrimAlpha))
          .then(
            if (onTapEmpty != null) Modifier.clickable(interactionSource = null, indication = null, onClickLabel = "Close", onClick = onTapEmpty)
            else Modifier
          )
      )
    is DrawerMode.NewTab -> {
      val repository = appContainer().repository
      val incognito by repository.collectSlice { it.incognito }
      var showSpaces by rememberSaveable { mutableStateOf(false) }
      StatusBarIcons(darkIcons = !incognito)
      BoxWithConstraints(Modifier.fillMaxSize()) {
        val aboveDrawer = maxHeight * ABOVE_DRAWER_FRACTION
        BrowseTheme(darkTheme = incognito) {
          SpaceGradient(spaces, Modifier.fillMaxSize())
          // The space switcher fills the area above the drawer; tapping its empty part closes.
          ProfileHeader(
            spaces = spaces,
            onOpenSpaces = { showSpaces = true },
            modifier = Modifier.fillMaxWidth().height(aboveDrawer),
            titleTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding() + BrowseTokens.Space.xxxl,
            onTapEmpty = onTapEmpty,
          )
        }
      }
      if (showSpaces) SpacesSheet(repository, onDismiss = { showSpaces = false })
    }
  }
}

/** The drawer itself: identical geometry, gestures, focus and footer in every mode. */
@Composable
private fun DrawerPanel(mode: DrawerMode, spaces: ProfileSpaces, onClose: (() -> Unit)?, onOpened: () -> Unit, onOpenTabs: () -> Unit) {
  val repository = appContainer().repository
  val sessions = LocalTabSessions.current
  val incognito by repository.collectSlice { it.incognito }
  val tabCount by repository.collectSlice { it.visibleTabs.size }
  val systemDark = isSystemInDarkTheme()
  val scope = rememberCoroutineScope()
  val dragOffset = remember(mode) { Animatable(0f) }

  fun toggleIncognito() {
    repository.setIncognito(!incognito)
    // Over a page, close so the incognito space itself shows.
    if (mode is DrawerMode.EditUrl) onClose?.invoke()
  }

  BoxWithConstraints(Modifier.fillMaxSize()) {
    val aboveDrawer = maxHeight * ABOVE_DRAWER_FRACTION
    Column(Modifier.fillMaxSize()) {
      Spacer(Modifier.height(aboveDrawer))
      BrowseTheme(darkTheme = incognito || systemDark) {
        SearchDrawer(
          initialText = (mode as? DrawerMode.EditUrl)?.url.orEmpty(),
          // Over the gradient the drawer is translucent; over a page it's opaque.
          surfaceAlpha = if (mode is DrawerMode.EditUrl) 1f else BrowseTokens.Elevation.newTabSheetAlpha,
          // Opening the drawer is always for typing: focus at once (a URL starts selected).
          autoFocus = true,
          focusKey = mode,
          onNavigate = { input ->
            when (mode) {
              is DrawerMode.NewTab -> {
                repository.openNewTab(input, mode.groupId)
                onOpened()
              }
              is DrawerMode.EditUrl -> {
                repository.navigateActiveTab(input)
                onClose?.invoke()
              }
            }
          },
          onAsk = { query ->
            when (mode) {
              is DrawerMode.NewTab -> {
                repository.openNewTab(query, mode.groupId, ai = true)
                onOpened()
              }
              is DrawerMode.EditUrl -> {
                repository.state.value.activeTab?.let { sessions.askAi(it, query) }
                onClose?.invoke()
              }
            }
          },
          onIncognito = ::toggleIncognito,
          footer = { editPins, setEditPins ->
            Footer(
              spaces = spaces.takeIf { mode is DrawerMode.NewTab },
              tabCount = tabCount,
              incognito = incognito,
              editPins = editPins,
              onEditPinsChange = setEditPins,
              onIncognito = ::toggleIncognito,
              onOpenTabs = onOpenTabs,
            )
          },
          modifier =
            Modifier.weight(1f)
              .fillMaxWidth()
              .offset { IntOffset(0, dragOffset.value.roundToInt()) }
              .then(
                if (onClose == null) Modifier
                else
                  Modifier.draggable(
                    orientation = Orientation.Vertical,
                    state = rememberDraggableState { dy -> scope.launch { dragOffset.snapTo((dragOffset.value + dy).coerceAtLeast(0f)) } },
                    onDragStopped = { velocity ->
                      if (dragOffset.value > DISMISS_DRAG_PX || velocity > DISMISS_VELOCITY) onClose()
                      else dragOffset.animateTo(0f, BrowseMotion.standard())
                    },
                  )
              ),
        )
      }
    }
  }
}

/** Same footer in every mode: incognito, edit pins, (space dots for new tab), tab count. */
@Composable
private fun Footer(
  spaces: ProfileSpaces?,
  tabCount: Int,
  incognito: Boolean,
  editPins: Boolean,
  onEditPinsChange: (Boolean) -> Unit,
  onIncognito: () -> Unit,
  onOpenTabs: () -> Unit,
) {
  Box(
    Modifier.fillMaxWidth().height(BrowseTokens.Size.topBar).padding(horizontal = BrowseTokens.Space.sm),
    contentAlignment = Alignment.Center,
  ) {
    Box(Modifier.align(Alignment.CenterStart)) { IncognitoFooterButton(incognito, onIncognito) }
    Row(verticalAlignment = Alignment.CenterVertically) {
      if (!incognito) EditPinsFooterButton(editPins, onEditPinsChange)
      if (spaces != null) ProfilePageDots(spaces)
    }
    TabCountButton(tabCount, onOpenTabs, Modifier.align(Alignment.CenterEnd))
  }
}

/** Compact version of the §9.1 tab-count control. */
@Composable
private fun TabCountButton(count: Int, onClick: () -> Unit, modifier: Modifier = Modifier) {
  val colors = BrowseTheme.colors
  Box(
    modifier.size(BrowseTokens.Size.minTouch)
      .clip(BrowseTokens.Shape.circle)
      .clickable(role = Role.Button, onClickLabel = "Show tabs", onClick = onClick),
    contentAlignment = Alignment.Center,
  ) {
    Box(
      Modifier.size(BrowseTokens.Size.tabCountGlyph)
        .border(BrowseTokens.Size.tabCountStroke, colors.textPrimary, RoundedCornerShape(BrowseTokens.Size.tabCountRadius)),
      contentAlignment = Alignment.Center,
    ) {
      Text(
        if (count > 99) "∞" else count.toString(),
        style = MaterialTheme.typography.labelMedium,
        color = colors.textPrimary,
        modifier = Modifier.clearAndSetSemantics { contentDescription = "Show tabs, $count open" },
      )
    }
  }
}
