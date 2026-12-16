package com.vivianludrick.browse.data

import android.content.Context
import com.vivianludrick.browse.browser.storageProfileFor
import com.vivianludrick.browse.data.downloads.DownloadsController
import com.vivianludrick.browse.engine.BrowserEngine
import com.vivianludrick.browse.engine.webview.SystemWebViewEngine
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob

/** Manual DI: one instance per process, owned by BrowseApplication. */
class AppContainer(context: Context) {
  private val appContext = context.applicationContext

  /** Process-lifetime scope for background work (persistence, download polling). */
  val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

  /** State lives in files/state/ (core, history, bookmarks, downloads); browser_state.json is the legacy file. */
  val repository =
    BrowserRepository(File(appContext.filesDir, "browser_state.json"), appScope, dir = File(appContext.filesDir, "state"))

  val thumbnails = ThumbnailStore(File(appContext.filesDir, "thumbnails"))

  val favicons = FaviconStore(File(appContext.filesDir, "favicons"))

  /** The browser engine. The ONLY place in :app that names an implementation (docs/ENGINE.md). */
  val engine: BrowserEngine by lazy { SystemWebViewEngine(appContext) }

  val downloads =
    DownloadsController(appContext, repository, appScope) { url, profileId ->
      engine.storage.cookieHeader(url, storageProfileFor(profileId))
    }
}
