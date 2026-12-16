package com.vivianludrick.browse

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import com.vivianludrick.browse.ui.newtab.StatusBarIcons
import com.vivianludrick.browse.ui.theme.BrowseTheme
import androidx.compose.ui.graphics.luminance
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.navigation3.runtime.NavBackStack
import androidx.navigation3.runtime.NavKey
import androidx.navigation3.runtime.entryProvider
import androidx.navigation3.runtime.rememberNavBackStack
import androidx.navigation3.ui.NavDisplay
import com.vivianludrick.browse.ui.bookmarks.BookmarksScreen
import com.vivianludrick.browse.ui.browser.BrowserScreen
import com.vivianludrick.browse.ui.downloads.DownloadsScreen
import com.vivianludrick.browse.ui.history.HistoryScreen
import com.vivianludrick.browse.ui.newtab.DrawerController
import com.vivianludrick.browse.ui.newtab.DrawerHost
import com.vivianludrick.browse.ui.newtab.LocalDrawer
import com.vivianludrick.browse.ui.settings.SettingsScreen
import com.vivianludrick.browse.ui.tabs.TabsScreen
import com.vivianludrick.browse.ui.theme.BrowseMotion
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow

/**
 * @param showBrowserRequests emits when something outside the UI (e.g. an ACTION_VIEW intent)
 *   opened a page and the browser should come to the front.
 */
@Composable
fun MainNavigation(showBrowserRequests: Flow<Unit> = emptyFlow()) {
  val backStack = rememberNavBackStack(Browser)
  val repository = appContainer().repository

  fun popToBrowser() {
    while (backStack.size > 1) backStack.removeAt(backStack.lastIndex)
  }

  fun openUrl(url: String, inNewTab: Boolean) {
    repository.openUrl(url, inNewTab)
    popToBrowser()
  }

  LaunchedEffect(showBrowserRequests) { showBrowserRequests.collect { popToBrowser() } }

  // The search drawer lives above every screen, so it behaves the same wherever it's opened.
  val drawer = remember { DrawerController() }
  CompositionLocalProvider(LocalDrawer provides drawer) {
    Box(Modifier.fillMaxSize()) {
        NavDisplay(
          backStack = backStack,
          onBack = { backStack.removeLastOrNull() },
          // Sub-screens slide over the previous one (pop and predictive back mirror it).
          transitionSpec = { BrowseMotion.slideOver(push = true) },
          popTransitionSpec = { BrowseMotion.slideOver(push = false) },
          predictivePopTransitionSpec = { BrowseMotion.slideOver(push = false) },
          entryProvider =
            entryProvider {
              entry<Browser> {
                Screen {
                BrowserScreen(
                  onOpenTabs = { backStack.add(Tabs) },
                  onOpenDownloads = { backStack.add(Downloads) },
                  onOpenHistory = { backStack.add(History) },
                  onOpenBookmarks = { backStack.add(Bookmarks()) },
                  onOpenSettings = { backStack.add(Settings) },
                )
                }
              }
              // Tab switcher: a layer that fades/scales over the page (no cross-fade, no shared elements).
              entry<Tabs>(
                metadata =
                  NavDisplay.transitionSpec { BrowseMotion.overlay(opening = true) } +
                    NavDisplay.popTransitionSpec { BrowseMotion.overlay(opening = false) } +
                    NavDisplay.predictivePopTransitionSpec { BrowseMotion.overlay(opening = false) }
              ) {
                Screen {
                  TabsScreen(
                    onBack = { backStack.pop() },
                    onShowBrowser = ::popToBrowser,
                    onOpenSettings = { backStack.add(Settings) },
                    onNewTab = { groupId -> drawer.openNewTab(groupId) },
                  )
                }
              }
              entry<Downloads> { Screen { DownloadsScreen(onBack = { backStack.pop() }) } }
              entry<History> { Screen { HistoryScreen(onBack = { backStack.pop() }, onOpenUrl = ::openUrl) } }
              entry<Bookmarks> { key ->
                // Folder levels open in place inside the screen; folderId is only an optional initial level.
                Screen {
                  BookmarksScreen(
                    onBack = { backStack.pop() },
                    onOpenUrl = ::openUrl,
                    folderId = key.folderId,
                  )
                }
              }
              entry<Settings> {
                Screen {
                  SettingsScreen(
                    onBack = { backStack.pop() },
                    onOpenBookmarks = { backStack.add(Bookmarks()) },
                    onOpenHistory = { backStack.add(History) },
                    onOpenDownloads = { backStack.add(Downloads) },
                  )
                }
              }
            },
        )
      DrawerHost(
        controller = drawer,
        onOpened = ::popToBrowser,
        onOpenTabs = {
          popToBrowser()
          backStack.add(Tabs)
        },
      )
    }
  }
}

/**
 * Every screen is an opaque layer. Screens slide over each other, so a screen without its own
 * background would let the previous one show through while it moves (content sliding over the
 * old screen). This guarantees a background no matter what a screen draws.
 */
@Composable
private fun Screen(content: @Composable () -> Unit) {
  // Status-bar icons readable on this screen's own background by default; screens drawn on a
  // gradient (tabs, new tab) request their own, which wins (most recent request).
  StatusBarIcons(darkIcons = BrowseTheme.colors.canvas.luminance() > 0.5f)
  Box(Modifier.fillMaxSize().background(BrowseTheme.colors.canvas)) { content() }
}

private fun NavBackStack<NavKey>.pop() {
  if (size > 1) removeAt(lastIndex)
}
