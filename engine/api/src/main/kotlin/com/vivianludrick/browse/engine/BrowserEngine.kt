package com.vivianludrick.browse.engine

import android.content.Context

/**
 * The contract every browser engine implements (System WebView, GeckoView, a Chromium build...).
 *
 * The app talks to engines only through this module. Swapping engines means providing a
 * different [BrowserEngine] in the app's AppContainer; no UI code changes.
 *
 * Threading: every non-suspend member is called on, and calls back on, the main thread.
 * Optional features are declared in [EngineInfo.capabilities]. Callers must check
 * [supports] before relying on one; unsupported calls are no-ops, never crashes.
 */
interface BrowserEngine {
  val info: EngineInfo

  /** Global settings, applied live to every open session. */
  var settings: EngineSettings

  /** Cookie/storage containers (one per browsing space, plus private browsing). */
  val storage: EngineStorage

  /** Web-extension support, or null if the engine has none ([EngineCapability.EXTENSIONS]). */
  val extensions: ExtensionManager?

  /** A new, unattached page. Nothing loads until [EngineSession.loadUrl] or [EngineSession.restoreState]. */
  fun createSession(config: SessionConfig): EngineSession

  /** The view that displays a session. Usually one per screen; see [EngineView.render]. */
  fun createView(context: Context): EngineView

  /** Releases memory held by background sessions. Pass ComponentCallbacks2 trim levels through. */
  fun onTrimMemory(level: Int) {}

  /** Process is going away: close all sessions and release native resources. */
  fun shutdown()

  fun supports(capability: EngineCapability): Boolean = capability in info.capabilities
}

data class EngineInfo(
  /** Stable id, e.g. "system-webview", "gecko". Stored with opaque session state. */
  val id: String,
  val name: String,
  val version: String,
  val capabilities: Set<EngineCapability>,
)

enum class EngineCapability {
  /** [EngineStorage] really isolates cookies/storage per [StorageProfile]. */
  STORAGE_PROFILES,
  /** [StorageProfile.Private] data is isolated and wiped by [EngineStorage.delete]. */
  PRIVATE_BROWSING,
  /** [BrowserEngine.extensions] is non-null. */
  EXTENSIONS,
  /** [EngineSettings.contentBlocking] has an effect. */
  CONTENT_BLOCKING,
  /** [EngineSettings.forceDarkContent] has an effect. */
  FORCE_DARK_CONTENT,
  FIND_IN_PAGE,
  DESKTOP_MODE,
  /** [EngineSession.captureThumbnail] returns images. */
  THUMBNAILS,
  /** [EngineSession.saveState] / [EngineSession.restoreState] keep back/forward history. */
  SESSION_STATE,
  /** Pages (e.g. video) can request fullscreen; see [SessionDelegate.onFullscreenChanged]. */
  FULLSCREEN,
}

data class EngineSettings(
  val javascriptEnabled: Boolean = true,
  /** Page text scale in percent (50..300). */
  val textZoomPercent: Int = 100,
  val contentBlocking: ContentBlocking = ContentBlocking.STANDARD,
  /** Render pages dark even when they have no dark theme. */
  val forceDarkContent: Boolean = false,
)

enum class ContentBlocking {
  OFF,
  /** Ads and known trackers. */
  STANDARD,
  /** STANDARD plus social trackers, fingerprinters, cryptominers where supported. */
  STRICT,
}

/** Which cookie/storage container a session uses. */
sealed interface StorageProfile {
  /** The engine's default container. */
  data object Default : StorageProfile

  /** A persistent, isolated container (e.g. the "Work" browsing space). [name] is a stable id. */
  data class Named(val name: String) : StorageProfile

  /** Ephemeral container for private browsing. Wiped by [EngineStorage.delete]. */
  data object Private : StorageProfile
}

interface EngineStorage {
  /** Cookie header value for [url] in [profile], e.g. for handing a download to DownloadManager. */
  fun cookieHeader(url: String, profile: StorageProfile): String?

  suspend fun clearData(profile: StorageProfile, types: Set<BrowsingDataType>)

  /**
   * Deletes a container entirely (cookies, storage, cache). All sessions using it must be
   * closed first. Used when a browsing space is deleted and when private browsing ends.
   */
  suspend fun delete(profile: StorageProfile)
}

enum class BrowsingDataType { COOKIES, CACHE, SITE_STORAGE, PERMISSIONS }
