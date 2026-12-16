package com.vivianludrick.browse.engine

import android.graphics.Bitmap
import kotlinx.coroutines.flow.StateFlow

/**
 * One page: a tab's browsing context with its own back/forward history.
 * The app maps tabs to sessions; sessions know nothing about tabs, profiles or the UI.
 */
interface EngineSession {
  val id: String
  val config: SessionConfig
  val state: StateFlow<SessionState>

  /** Callbacks for things the app must decide or record. */
  var delegate: SessionDelegate?

  fun loadUrl(url: String, additionalHeaders: Map<String, String> = emptyMap())

  fun reload(bypassCache: Boolean = false)

  fun stopLoading()

  fun goBack()

  fun goForward()

  /** Switches between mobile and desktop rendering, then reloads. [EngineCapability.DESKTOP_MODE] */
  fun setDesktopMode(enabled: Boolean)

  /**
   * Foreground (visible) or background. Background sessions may pause timers and media and
   * be throttled. Exactly one session per [EngineView] is active.
   */
  fun setActive(active: Boolean)

  /** Results arrive through [SessionState.find]. [EngineCapability.FIND_IN_PAGE] */
  fun findInPage(query: String)

  fun findNext(forward: Boolean)

  fun clearFindInPage()

  /**
   * Screenshot of the visible viewport, scaled to the bounds' width (keeping the top region when
   * taller), or null. Engines return null when the session is not attached and fully on screen,
   * so a capture never shows a half-transitioned or covered page. Engines should do the pixel work
   * off the main thread where they can. [EngineCapability.THUMBNAILS]
   */
  suspend fun captureThumbnail(maxWidthPx: Int, maxHeightPx: Int): Bitmap?

  /**
   * Cheap token describing what [captureThumbnail] would show right now (e.g. URL, scroll position,
   * viewport size, load count). Equal non-null tokens mean a new capture would look the same, so
   * the app can skip it. Null means unknown: always capture. Main thread. Default: null.
   */
  fun thumbnailKey(): Any? = null

  /**
   * Short description of the current page (meta description or first paragraph), or null.
   * Engines that publish [SessionState.description] answer from it without running page script.
   */
  suspend fun pageDescription(): String?

  /**
   * The readable content of the current page as Markdown (main/article text, headings, lists,
   * links, code, tables; no navigation chrome), truncated to about [maxChars]. Used to give an AI
   * assistant the page as context. Null if unavailable. Default: unsupported.
   */
  suspend fun pageContent(maxChars: Int): PageContent? = null

  /** Opaque back/forward state, or null if none or unsupported. [EngineCapability.SESSION_STATE] */
  fun saveState(): EngineSessionState?

  /** Returns false if [state] came from another engine or is unusable; then call [loadUrl] instead. */
  fun restoreState(state: EngineSessionState): Boolean

  /**
   * Leave page-requested fullscreen (e.g. the user pressed Back while a video is fullscreen).
   * No-op when not fullscreen. [EngineCapability.FULLSCREEN]
   */
  fun exitFullscreen() {}

  /** Releases the session. It must not be used afterwards. */
  fun close()
}

data class SessionConfig(
  /** Caller-chosen id; the app uses the tab id. */
  val id: String,
  val storage: StorageProfile = StorageProfile.Default,
  val desktopMode: Boolean = false,
)

data class SessionState(
  val url: String? = null,
  val title: String = "",
  /** 0..100 */
  val progress: Int = 0,
  val loading: Boolean = false,
  val canGoBack: Boolean = false,
  val canGoForward: Boolean = false,
  /** True when the main frame loaded over a valid TLS connection. */
  val secure: Boolean = false,
  val desktopMode: Boolean = false,
  val find: FindResult? = null,
  val fullscreen: Boolean = false,
  /**
   * The page's top colour as ARGB (its `theme-color`, else the top background colour), so the app
   * can tint the area under the status bar to match the page, like Chrome does. Null if unknown.
   */
  val themeColor: Int? = null,
  /**
   * Short description of the page at [url] (meta description, else the first substantial
   * paragraph; at most 400 chars), read once when the page finishes loading. Null until then,
   * and reset when the URL changes. Engines that don't publish it leave it null; use
   * [EngineSession.pageDescription] instead.
   */
  val description: String? = null,
)

data class FindResult(
  val query: String,
  /** 0-based index of the highlighted match, or -1 when there are none. */
  val activeMatch: Int,
  val totalMatches: Int,
  val done: Boolean,
)

/** A page's readable content as Markdown (see [EngineSession.pageContent]). */
data class PageContent(val url: String, val title: String, val markdown: String)

/** Engine-specific serialized session history. Persistable; only restorable by the same engine. */
class EngineSessionState(val engineId: String, val bytes: ByteArray)
