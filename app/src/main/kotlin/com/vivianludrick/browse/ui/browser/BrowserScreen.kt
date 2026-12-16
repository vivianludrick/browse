package com.vivianludrick.browse.ui.browser

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.os.Build
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.layout.windowInsetsTopHeight
import androidx.compose.ui.graphics.luminance
import com.vivianludrick.browse.ui.newtab.StatusBarIcons
import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.offset
import androidx.compose.ui.unit.IntOffset
import kotlin.math.roundToInt
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.scaleIn
import androidx.compose.animation.togetherWith
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.rememberModalBottomSheetState
import com.vivianludrick.browse.ui.components.DragHandle
import com.vivianludrick.browse.ui.theme.BrowseMotion
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Size
import kotlinx.coroutines.flow.collectLatest
import com.vivianludrick.browse.data.collectSlice
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.vivianludrick.browse.Features
import com.vivianludrick.browse.appContainer
import com.vivianludrick.browse.browser.TabSessions
import com.vivianludrick.browse.browser.isBookmarked
import com.vivianludrick.browse.data.model.Tab
import com.vivianludrick.browse.engine.EngineCapability
import com.vivianludrick.browse.engine.EngineSession
import com.vivianludrick.browse.util.UrlUtil
import com.vivianludrick.browse.ui.newtab.LocalDrawer
import com.vivianludrick.browse.ui.newtab.NewTabPage
import com.vivianludrick.browse.ui.theme.BrowseTheme
import com.vivianludrick.browse.ui.theme.BrowseTokens
import java.net.URLEncoder
import java.util.Locale
import kotlinx.coroutines.launch

/** Drag distance / fling speed that dismisses the drawer. */
private const val DRAWER_DISMISS_DRAG_PX = 240f
private const val DRAWER_DISMISS_VELOCITY = 1800f

/** Above this luminance the status strip is light, so status-bar icons turn dark. */
private const val STATUS_ICON_LUMINANCE = 0.5f

/** The activity's tab ↔ engine-session controller. Provided by MainActivity. */
val LocalTabSessions = staticCompositionLocalOf<TabSessions> { error("No TabSessions provided") }

/** Shows the active tab's page, or NewTabPage when its url is null. */
@Composable
fun BrowserScreen(
  onOpenTabs: () -> Unit,
  onOpenDownloads: () -> Unit,
  onOpenHistory: () -> Unit,
  onOpenBookmarks: () -> Unit,
  onOpenSettings: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val repository = appContainer().repository
  val sessions = LocalTabSessions.current
  val tab by repository.collectSlice { it.activeTab }
  val url = tab?.url

  // Capture the page for its tab card before any navigation away from the browser.
  fun leaving(action: () -> Unit): () -> Unit = {
    sessions.cancelPendingCapture()
    action()
  }
  DisposableEffect(Unit) { onDispose { sessions.cancelPendingCapture() } }

  // New-tab page ⇄ web page. contentKey makes only that switch animate (page → page doesn't), and
  // each side renders the tab/url it was given, so the outgoing side never sees a null url.
  val page: Pair<Tab, String>? = tab?.let { t -> url?.let { t to it } }
  AnimatedContent(
    targetState = page,
    contentKey = { it == null },
    transitionSpec = {
      (fadeIn(BrowseMotion.enter(BrowseTokens.Motion.medium)) + scaleIn(BrowseMotion.enter(), initialScale = 0.96f)) togetherWith
        fadeOut(BrowseMotion.exit())
    },
    modifier = modifier,
    label = "newTabOrPage",
  ) { shown ->
    if (shown == null) {
      NewTabPage(onOpenTabs = leaving(onOpenTabs))
    } else {
      BrowserPage(
        tab = shown.first,
        url = shown.second,
        onOpenTabs = leaving(onOpenTabs),
        onOpenDownloads = leaving(onOpenDownloads),
        onOpenHistory = leaving(onOpenHistory),
        onOpenBookmarks = leaving(onOpenBookmarks),
        onOpenSettings = leaving(onOpenSettings),
      )
    }
  }
}

@OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3Api::class)
@Composable
private fun BrowserPage(
  tab: Tab,
  url: String,
  onOpenTabs: () -> Unit,
  onOpenDownloads: () -> Unit,
  onOpenHistory: () -> Unit,
  onOpenBookmarks: () -> Unit,
  onOpenSettings: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val context = LocalContext.current
  val repository = appContainer().repository
  val sessions = LocalTabSessions.current
  val settings by repository.collectSlice { it.settings }
  val incognito by repository.collectSlice { it.incognito }
  val tabCount by repository.collectSlice { it.visibleTabs.size }
  val bookmarked by repository.collectSlice(tab.profileId, url) { it.isBookmarked(tab.profileId, url) }
  val generation by sessions.generation.collectAsStateWithLifecycle()
  val session = remember(tab.id, generation) { sessions.sessionFor(tab) }
  val pageState = session.state.collectAsStateWithLifecycle()
  // The tab's AI side (companion session): shown instead of the page while tab.showingAi.
  val ai = Features.AI_ASSISTANT && tab.showingAi
  val aiSession = remember(tab.id, generation, ai) { if (ai) sessions.aiSessionFor(tab) else null }
  val aiPageState = aiSession?.state?.collectAsStateWithLifecycle()
  // Everything but the progress: loading ticks only recompose ProgressLine (it reads them itself).
  val page by remember(pageState) { derivedStateOf { pageState.value.copy(progress = 0) } }
  val aiPage = aiPageState?.let { st -> remember(st) { derivedStateOf { st.value.copy(progress = 0) } }.value }
  val visible = aiSession ?: session
  val visiblePage = aiPage ?: page
  val visiblePageState = aiPageState ?: pageState
  val colors = BrowseTheme.colors
  val scope = rememberCoroutineScope()
  val snackbar = remember { SnackbarHostState() }

  var menuOpen by rememberSaveable { mutableStateOf(false) }
  // The app-wide search drawer (same everywhere); here it edits this tab's address.
  val drawer = LocalDrawer.current
  val drawerOpen = drawer.mode != null
  var findOpen by rememberSaveable { mutableStateOf(false) }
  var controlsVisible by remember { mutableStateOf(true) }

  val canGoBack = visiblePage.canGoBack
  val progress = remember(visiblePageState) { { visiblePageState.value.let { if (it.loading) it.progress else null } } }
  val secure = if (page.url == url) page.secure else UrlUtil.isSecure(url)
  val pillUrl = if (ai) aiPage?.url ?: tab.aiUrl ?: settings.aiSearchUrlTemplate else url
  val fullscreen = page.fullscreen
  val imeVisible = WindowInsets.isImeVisible
  val features =
    remember(sessions) {
      MenuFeatures(
        extensions = sessions.supports(EngineCapability.EXTENSIONS),
        desktopMode = sessions.supports(EngineCapability.DESKTOP_MODE),
        contentBlocking = sessions.supports(EngineCapability.CONTENT_BLOCKING),
        forceDark = sessions.supports(EngineCapability.FORCE_DARK_CONTENT),
        findInPage = sessions.supports(EngineCapability.FIND_IN_PAGE),
      )
    }

  // New page or tab: bring the controls back.
  LaunchedEffect(tab.id, url, ai) { controlsVisible = true }
  // Thumbnail for the tab card once the page has finished loading (see TabSessions.scheduleCapture).
  LaunchedEffect(tab.id, page.loading) { if (!page.loading) sessions.scheduleCapture() }
  // Find state belongs to one tab.
  LaunchedEffect(tab.id) { findOpen = false }

  BackHandler(enabled = canGoBack && !findOpen && !drawerOpen) { visible.goBack() }
  // On the AI side with no AI history left, back returns to the page.
  BackHandler(enabled = ai && !canGoBack && !drawerOpen) { sessions.toggleAi(tab) }
  BackHandler(enabled = findOpen) { findOpen = false }
  LaunchedEffect(tab.id, ai) { sessions.setAiVisible(tab, ai) }

  val hideThreshold = with(LocalDensity.current) { BrowserDimens.scrollHideThreshold.toPx() }
  val scrollAccum = remember { floatArrayOf(0f) } // not state: no recomposition per scroll event

  Box(modifier.fillMaxSize().background(colors.canvas)) {
    // Page ⇄ AI: the AI side slides over the page (and back), like a sub-screen.
    AnimatedContent(
      targetState = visible,
      contentKey = { it === aiSession && aiSession != null },
      transitionSpec = { BrowseMotion.slideOver(push = targetState === aiSession && aiSession != null) },
      label = "pageOrAi",
    ) { shownSession ->
    EngineHost(
      session = shownSession,
      onScroll = { dy ->
        // Accumulate scrolling in one direction (a reversal restarts the count), so small jitters
        // and momentum wobble don't make the controls flicker.
        // The AI side keeps its controls (the AI page has its own composer just above them).
        if (!ai) {
          val acc = scrollAccum[0]
          scrollAccum[0] = if ((dy > 0) == (acc > 0) || acc == 0f) acc + dy else dy.toFloat()
          if (scrollAccum[0] > hideThreshold) controlsVisible = false
          else if (scrollAccum[0] < -hideThreshold) controlsVisible = true
          sessions.scheduleCapture() // re-capture once scrolling settles
        }
      },
      // Fullscreen video covers the whole screen (system bars are hidden by TabSessions).
      modifier =
        if (fullscreen) Modifier.fillMaxSize()
        else
          Modifier.fillMaxSize()
            .background(colors.canvas)
            .windowInsetsPadding(WindowInsets.statusBars)
            .imePadding()
            // The AI page has its own message box at the bottom: stop above our controls.
            .then(if (shownSession === aiSession && aiSession != null) Modifier.windowInsetsPadding(WindowInsets.navigationBars).padding(bottom = BrowseTokens.Size.floatingControl + BrowseTokens.Space.md * 2) else Modifier),
    )
    }

    // Under the status bar: the page's own colour (theme-color / top background), like Chrome,
    // instead of the app canvas, with matching light/dark status-bar icons.
    if (!fullscreen) {
      val stripTarget = visiblePage.themeColor?.let { Color(it) } ?: colors.canvas
      val strip by animateColorAsState(stripTarget, BrowseMotion.standard(BrowseTokens.Motion.medium), label = "statusStrip")
      Box(Modifier.fillMaxWidth().windowInsetsTopHeight(WindowInsets.statusBars).background(strip))
      StatusBarIcons(darkIcons = stripTarget.luminance() > STATUS_ICON_LUMINANCE)
    }

    if (!fullscreen) ProgressLine(progress, Modifier.align(Alignment.TopStart).windowInsetsPadding(WindowInsets.statusBars))

    if (findOpen && !fullscreen) {
      FindBar(
        session = session,
        result = page.find,
        onClose = { findOpen = false },
        modifier =
          Modifier.align(Alignment.TopCenter)
            .windowInsetsPadding(WindowInsets.statusBars)
            .padding(horizontal = BrowseTokens.Space.screen, vertical = BrowseTokens.Space.sm),
      )
    }

    SnackbarHost(
      snackbar,
      Modifier.align(Alignment.BottomCenter)
        .windowInsetsPadding(WindowInsets.navigationBars)
        .padding(bottom = if (controlsVisible) BrowseTokens.Size.floatingControl + BrowseTokens.Space.md else 0.dp),
    )

    AnimatedVisibility(
      visible = controlsVisible && !imeVisible && !fullscreen && !drawerOpen,
      enter = BrowseMotion.chromeEnter,
      exit = BrowseMotion.chromeExit,
      modifier = Modifier.align(Alignment.BottomCenter),
    ) {
      FloatingControls(
        url = pillUrl,
        secure = secure,
        tabCount = tabCount,
        canGoBack = canGoBack,
        showingAi = ai,
        onBack = { visible.goBack() },
        onOpenSearch = { drawer.editUrl(url) },
        onOpenMenu = { menuOpen = true },
        onToggleAi = { sessions.toggleAi(tab) },
        onOpenTabs = onOpenTabs,
      )
    }

  }

  // One instance per tab / url (callbacks read through rememberUpdatedState), so the open sheet
  // doesn't rebuild its action set on every BrowserPage recomposition.
  val currentOnOpenBookmarks by rememberUpdatedState(onOpenBookmarks)
  val currentOnOpenDownloads by rememberUpdatedState(onOpenDownloads)
  val currentOnOpenHistory by rememberUpdatedState(onOpenHistory)
  val currentOnOpenSettings by rememberUpdatedState(onOpenSettings)
  val menuActions =
    remember(tab, url) {
      MenuActions(
        onEditUrl = { drawer.editUrl(url) },
        onCopyUrl = { copyUrl(context, url) },
        onTextZoom = { zoom -> repository.updateSettings { it.copy(textZoom = zoom) } },
        onToggleExtensions = { repository.updateSettings { it.copy(extensions = !it.extensions) } },
        // The engine applies the UA / reloads when it sees the tab change.
        onToggleDesktop = { repository.updateTab(tab.id) { it.copy(desktopMode = !it.desktopMode) } },
        onToggleAdBlock = { repository.updateSettings { it.copy(adBlock = !it.adBlock) } },
        onToggleDark = { repository.updateSettings { it.copy(forceDarkPages = !it.forceDarkPages) } },
        onBookmark = {
          val wasBookmarked = repository.isBookmarked(tab.profileId, url)
          repository.toggleBookmark(tab.profileId, url, tab.title)
          scope.launch {
            snackbar.currentSnackbarData?.dismiss()
            if (wasBookmarked) {
              snackbar.showSnackbar("Removed from bookmarks")
            } else {
              val result = snackbar.showSnackbar("Saved to bookmarks", actionLabel = "View")
              if (result == SnackbarResult.ActionPerformed) currentOnOpenBookmarks()
            }
          }
        },
        onOpenBookmarks = { currentOnOpenBookmarks() },
        onShare = { shareUrl(context, url, tab.title) },
        onTranslate = { repository.navigateActiveTab(translateUrl(url)) },
        onFind = { findOpen = true },
        onDownloads = { currentOnOpenDownloads() },
        onHistory = { currentOnOpenHistory() },
        onSettings = { currentOnOpenSettings() },
      )
    }

  if (menuOpen) {
    MenuSheet(
      url = url,
      desktopMode = tab.desktopMode,
      bookmarked = bookmarked,
      settings = settings,
      features = features,
      onDismiss = { menuOpen = false },
      actions = menuActions,
    )
  }
}

/**
 * Hosts an engine view showing [session]. The engine view is created per host and released when
 * it leaves composition; sessions outlive it (they belong to [TabSessions]).
 */
@Composable
private fun EngineHost(session: EngineSession, onScroll: (dy: Int) -> Unit, modifier: Modifier = Modifier) {
  val sessions = LocalTabSessions.current
  val context = LocalContext.current
  val scrollCallback by rememberUpdatedState(onScroll)
  val engineView = remember { sessions.engine.createView(context) }
  DisposableEffect(engineView) {
    engineView.setOnScrollListener { dy -> scrollCallback(dy) }
    onDispose { engineView.release() }
  }
  AndroidView(factory = { engineView.asView }, update = { engineView.render(session) }, modifier = modifier)
}

/**
 * Thin accent line at the top while the page loads. [progress] (null = not loading) is read here
 * only: ticks recompose nothing but the visibility switch, and the width animates in draw.
 */
@Composable
private fun ProgressLine(progress: () -> Int?, modifier: Modifier = Modifier) {
  val loading by remember(progress) { derivedStateOf { progress() != null } }
  val fraction = remember { Animatable((progress() ?: 100) / 100f) }
  LaunchedEffect(progress) {
    snapshotFlow { (progress() ?: 100) / 100f }.collectLatest { fraction.animateTo(it, tween(BrowseTokens.Motion.short)) }
  }
  val accent = BrowseTheme.colors.accent
  AnimatedVisibility(loading, modifier = modifier, enter = fadeIn(), exit = fadeOut(tween(BrowseTokens.Motion.medium))) {
    Box(
      Modifier.fillMaxWidth().height(BrowserDimens.progressBar).drawBehind {
        drawRect(accent, size = Size(size.width * fraction.value, size.height))
      }
    )
  }
}

private fun copyUrl(context: Context, url: String) {
  val clipboard = context.getSystemService(ClipboardManager::class.java) ?: return
  clipboard.setPrimaryClip(ClipData.newPlainText("URL", url))
  // Android 13+ shows its own clipboard confirmation.
  if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) Toast.makeText(context, "Link copied", Toast.LENGTH_SHORT).show()
}

private fun shareUrl(context: Context, url: String, title: String) {
  val send =
    Intent(Intent.ACTION_SEND).apply {
      type = "text/plain"
      putExtra(Intent.EXTRA_TEXT, url)
      if (title.isNotBlank()) putExtra(Intent.EXTRA_SUBJECT, title)
    }
  runCatching { context.startActivity(Intent.createChooser(send, null)) }
}

private fun translateUrl(url: String): String {
  val target = Locale.getDefault().language.ifBlank { "en" }
  return "https://translate.google.com/translate?sl=auto&tl=$target&u=" + URLEncoder.encode(url, "UTF-8")
}

