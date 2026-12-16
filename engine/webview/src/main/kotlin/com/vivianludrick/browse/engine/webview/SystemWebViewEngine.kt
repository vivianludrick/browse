package com.vivianludrick.browse.engine.webview

import android.content.Context
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.view.ContextThemeWrapper
import android.webkit.WebSettings
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import com.vivianludrick.browse.engine.BrowserEngine
import com.vivianludrick.browse.engine.ContentBlocking
import com.vivianludrick.browse.engine.EngineCapability
import com.vivianludrick.browse.engine.EngineInfo
import com.vivianludrick.browse.engine.EngineSession
import com.vivianludrick.browse.engine.EngineSettings
import com.vivianludrick.browse.engine.EngineStorage
import com.vivianludrick.browse.engine.EngineView
import com.vivianludrick.browse.engine.ExtensionManager
import com.vivianludrick.browse.engine.SessionConfig
import com.vivianludrick.browse.engine.StorageProfile

/**
 * Android System WebView implementation of the engine contract. One WebView per session.
 *
 * Storage isolation uses the androidx.webkit multi-profile API (`ProfileStore`,
 * `WebViewCompat.setProfile`) when `WebViewFeature.MULTI_PROFILE` is supported; otherwise every
 * session shares the default cookie jar and STORAGE_PROFILES / PRIVATE_BROWSING are not
 * advertised.
 *
 * Construction is cheap and never loads the WebView provider: feature checks, the provider
 * version and [info] are computed on first use (startup, docs/ARCHITECTURE.md §3.3).
 */
class SystemWebViewEngine(context: Context) : BrowserEngine {
  internal val appContext: Context = context.applicationContext

  internal val multiProfile: Boolean by lazy {
    runCatching { WebViewFeature.isFeatureSupported(WebViewFeature.MULTI_PROFILE) }.getOrDefault(false)
  }

  /**
   * Dark web content. With targetSdk >= 33 the old FORCE_DARK setting is a no-op and algorithmic
   * darkening only applies when the WebView's context theme is dark (`isLightTheme=false`, which
   * WebView reads on API 29+). The app theme is light, so dark sessions get their WebView built
   * on a dark ContextThemeWrapper with algorithmic darkening allowed; because the theme is read
   * when the WebView is created, toggling recreates each session's WebView (history kept through
   * saveState). On API < 29 or WebView without ALGORITHMIC_DARKENING, an invert/hue-rotate
   * stylesheet is injected instead.
   */
  internal val algorithmicDarkening: Boolean by lazy {
    Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q &&
      runCatching { WebViewFeature.isFeatureSupported(WebViewFeature.ALGORITHMIC_DARKENING) }.getOrDefault(false)
  }

  override val info: EngineInfo by lazy {
    EngineInfo(
      id = ENGINE_ID,
      name = "Android System WebView",
      version = runCatching { WebViewCompat.getCurrentWebViewPackage(appContext)?.versionName }.getOrNull().orEmpty(),
      capabilities =
        buildSet {
          add(EngineCapability.CONTENT_BLOCKING)
          add(EngineCapability.FORCE_DARK_CONTENT)
          add(EngineCapability.FIND_IN_PAGE)
          add(EngineCapability.DESKTOP_MODE)
          add(EngineCapability.THUMBNAILS)
          add(EngineCapability.SESSION_STATE)
          add(EngineCapability.FULLSCREEN)
          if (multiProfile) {
            add(EngineCapability.STORAGE_PROFILES)
            add(EngineCapability.PRIVATE_BROWSING)
          }
        },
    )
  }

  /** Background thread for thumbnail pixel copies (created on first capture). */
  internal val captureHandler: Handler by lazy {
    Handler(HandlerThread("browse-thumbnails").apply { start() }.looper)
  }

  private val sessions = LinkedHashSet<WebViewSession>()
  private var activeCount = 0
  private var timersPaused = false

  /** Read from WebView's network thread in shouldInterceptRequest. */
  @Volatile internal var blockingEnabled: Boolean = true
    private set

  override var settings: EngineSettings = EngineSettings()
    set(value) {
      val old = field
      if (old == value) return
      field = value
      blockingEnabled = value.contentBlocking != ContentBlocking.OFF
      sessions.toList().forEach { it.applySettings(value, darkChanged = old.forceDarkContent != value.forceDarkContent) }
    }

  override val storage: EngineStorage = WebViewStorage(this)

  override val extensions: ExtensionManager? = null

  internal val desktopUserAgent: String by lazy {
    WebSettings.getDefaultUserAgent(appContext)
      .replace(Regex("\\([^)]*Android[^)]*\\)"), "(X11; Linux x86_64)")
      .replace(Regex(" Version/\\S+"), "")
      .replace(" Mobile", "")
  }

  override fun createSession(config: SessionConfig): EngineSession = WebViewSession(this, config).also { sessions += it }

  override fun createView(context: Context): EngineView = WebViewEngineView(context)

  override fun shutdown() {
    sessions.toList().forEach { it.close() }
    sessions.clear()
  }

  // ------------------------------------------------------------------ internal

  /** WebView profile name for [profile], or null for the default profile / no multi-profile. */
  internal fun profileName(profile: StorageProfile): String? =
    when {
      !multiProfile -> null
      profile is StorageProfile.Named -> PROFILE_PREFIX + profile.name
      profile is StorageProfile.Private -> PRIVATE_PROFILE
      else -> null
    }

  /** [base] wrapped in a dark theme when dark content is on and algorithmic darkening is used. */
  internal fun themed(base: Context): Context =
    if (settings.forceDarkContent && algorithmicDarkening) ContextThemeWrapper(base, android.R.style.Theme_DeviceDefault) else base

  internal fun onClosed(session: WebViewSession) {
    sessions -= session
  }

  /** WebView timers are process-global: pause them when no session is in the foreground. */
  internal fun onActiveChanged(session: WebViewSession, active: Boolean) {
    activeCount = (activeCount + if (active) 1 else -1).coerceAtLeast(0)
    if (activeCount == 0 && !timersPaused) {
      session.webView.pauseTimers()
      timersPaused = true
    } else if (activeCount > 0 && timersPaused) {
      session.webView.resumeTimers()
      timersPaused = false
    }
  }

  companion object {
    const val ENGINE_ID = "system-webview"
    internal const val PROFILE_PREFIX = "browse-"
    internal const val PRIVATE_PROFILE = "browse-private"
  }
}
