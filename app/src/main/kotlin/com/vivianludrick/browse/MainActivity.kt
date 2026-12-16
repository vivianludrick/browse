package com.vivianludrick.browse

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import com.vivianludrick.browse.browser.TabSessions
import com.vivianludrick.browse.ui.browser.LocalTabSessions
import com.vivianludrick.browse.ui.theme.BrowseTheme
import com.vivianludrick.browse.util.UrlUtil
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
  /** Maps tabs to engine sessions. Activity-scoped (config changes are handled in-place, see manifest). */
  private lateinit var tabSessions: TabSessions
  private val showBrowserRequests = MutableSharedFlow<Unit>(extraBufferCapacity = 1)

  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)
    enableEdgeToEdge()
    tabSessions = TabSessions(this, appContainer)
    if (savedInstanceState == null) handleViewIntent(intent)

    setContent {
      BrowseTheme {
        CompositionLocalProvider(LocalTabSessions provides tabSessions) {
          Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            MainNavigation(showBrowserRequests)
          }
        }
      }
    }
  }

  override fun onNewIntent(intent: Intent) {
    super.onNewIntent(intent)
    handleViewIntent(intent)
  }

  /** Write pending state now: the process may be killed any time after the app leaves the screen. */
  override fun onStop() {
    super.onStop()
    val container = appContainer
    container.appScope.launch { container.repository.flush() }
  }

  override fun onDestroy() {
    tabSessions.destroy()
    super.onDestroy()
  }

  /** Links opened from other apps load in a new tab of the current profile. */
  private fun handleViewIntent(intent: Intent?) {
    if (intent?.action != Intent.ACTION_VIEW) return
    val url = intent.dataString ?: return
    if (!UrlUtil.isWebUrl(url)) return
    appContainer.repository.openUrl(url, inNewTab = true)
    showBrowserRequests.tryEmit(Unit)
  }
}
