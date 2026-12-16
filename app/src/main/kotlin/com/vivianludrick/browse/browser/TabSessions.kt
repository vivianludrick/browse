package com.vivianludrick.browse.browser

import android.app.Activity
import android.app.ActivityManager
import android.content.ActivityNotFoundException
import android.content.ComponentCallbacks2
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.graphics.Bitmap
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.lifecycleScope
import com.vivianludrick.browse.data.AppContainer
import com.vivianludrick.browse.data.SeedData
import com.vivianludrick.browse.data.model.BrowserSettings
import com.vivianludrick.browse.data.model.BrowserState
import com.vivianludrick.browse.data.model.Tab
import com.vivianludrick.browse.engine.BrowserEngine
import com.vivianludrick.browse.engine.ContentBlocking
import com.vivianludrick.browse.engine.DownloadRequest
import com.vivianludrick.browse.engine.EngineCapability
import com.vivianludrick.browse.engine.EngineSession
import com.vivianludrick.browse.engine.EngineSessionState
import com.vivianludrick.browse.engine.FilePickerRequest
import com.vivianludrick.browse.engine.PermissionRequest
import com.vivianludrick.browse.engine.SessionConfig
import com.vivianludrick.browse.engine.SessionDelegate
import com.vivianludrick.browse.engine.StorageProfile
import com.vivianludrick.browse.util.UrlUtil
import java.net.URISyntaxException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Storage container for a browsing space: Personal → Default, other spaces → Named, incognito → Private. */
fun storageProfileFor(profileId: String, incognito: Boolean = false): StorageProfile =
  when {
    incognito -> StorageProfile.Private
    profileId == SeedData.PERSONAL -> StorageProfile.Default
    else -> StorageProfile.Named(profileId)
  }

/**
 * Engine-agnostic tab ↔ session controller (activity-scoped). Talks only to the engine contract.
 *
 * - Sessions are created lazily per tab ([sessionFor]) and capped (8 live sessions, 4 on low-RAM
 *   devices); least-recently-used background tabs are closed and their saved state kept in
 *   memory (LRU, [MAX_SAVED_STATES]). Under memory pressure ([ComponentCallbacks2]) every
 *   background session is dropped the same way.
 * - The engine is created on first use (the first page render), never at startup: a new-tab
 *   page doesn't load the engine. Settings are applied when it is created.
 * - Titles come from the session state ([com.vivianludrick.browse.engine.SessionState.title]);
 *   history is written once per navigation commit (SessionDelegate.onPageVisited).
 * - The repository is the source of truth: a changed `Tab.url` that the session didn't report
 *   itself is a navigation request; pages the session commits are reported back.
 * - Private storage is deleted when the last incognito tab closes, Named storage when its
 *   profile is deleted.
 */
class TabSessions(private val activity: ComponentActivity, private val container: AppContainer) {
  private val repository = container.repository

  private var engineReady = false

  /** The engine, created on first access (settings are pushed to it then). Main thread. */
  val engine: BrowserEngine
    get() {
      val e = container.engine
      if (!engineReady) {
        engineReady = true
        settings?.let { pushSettings(e, it) }
      }
      return e
    }

  /** Low-RAM devices keep fewer live WebViews. */
  private val lowRam: Boolean =
    activity.getSystemService(ActivityManager::class.java)?.let { it.isLowRamDevice || it.memoryClass < LOW_RAM_MEMORY_CLASS_MB } ?: true
  private val maxLiveSessions = if (lowRam) 4 else 8
  private val maxAiSessions = if (lowRam) 1 else 3

  private val sessions = HashMap<String, EngineSession>()
  private val lastUsed = HashMap<String, Long>()
  private var useCounter = 0L
  /** Saved back/forward state of closed sessions, least-recently-used first, capped. */
  private val savedStates =
    object : LinkedHashMap<String, EngineSessionState>(16, 0.75f, true) {
      override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, EngineSessionState>): Boolean = size > MAX_SAVED_STATES
    }
  /** URL each session last loaded or reported; a different Tab.url means "navigate". */
  private val engineUrls = HashMap<String, String>()
  private val appliedDesktop = HashMap<String, Boolean>()
  private val sessionJobs = HashMap<String, Job>()
  /** Per-tab AI companions (the tab's "AI side"), least-recently-used first. */
  private val aiSessions = LinkedHashMap<String, EngineSession>(4, 0.75f, true)

  private val _generation = MutableStateFlow(0)
  /** Bumped when sessions are replaced behind the UI's back (renderer crash) so it re-renders. */
  val generation: StateFlow<Int> = _generation.asStateFlow()

  /**
   * Permission hook. Pages asking for camera / mic / location are denied for now; replace this
   * to show a prompt (answer the request exactly once).
   */
  var onPermissionRequest: (tab: Tab?, request: PermissionRequest) -> Unit = { _, request -> request.deny() }

  private var settings: BrowserSettings? = null
  private var activeTabId: String? = null
  private var knownTabIds: Set<String>? = null
  private var knownProfileIds: Set<String>? = null
  private var privateInUse = false
  private var resumed = false
  private var destroyed = false

  // --------------------------------------------------------------- file picker

  private var pendingPicker: FilePickerRequest? = null
  private val pickerLauncher =
    activity.registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
      val request = pendingPicker ?: return@registerForActivityResult
      pendingPicker = null
      val data = result.data
      if (result.resultCode != Activity.RESULT_OK || data == null) {
        request.cancel()
        return@registerForActivityResult
      }
      val uris = buildList {
        data.clipData?.let { clip -> for (i in 0 until clip.itemCount) add(clip.getItemAt(i).uri) }
        if (isEmpty()) data.data?.let(::add)
      }
      if (uris.isEmpty()) request.cancel() else request.confirm(uris)
    }

  // ---------------------------------------------------------------- fullscreen

  private var fullscreenSession: EngineSession? = null
  private var fullscreenBack: OnBackPressedCallback? = null

  // ---------------------------------------------------------------- thumbnails

  private val mainHandler = Handler(Looper.getMainLooper())
  /** Uptime at which the pending capture may run; pushed back by every [scheduleCapture]. */
  private var captureDueAt = 0L
  private var capturePosted = false
  private var captureInFlight = false
  private val captureRunnable = Runnable { runScheduledCapture() }
  /** Per tab: [EngineSession.thumbnailKey] of the last saved capture (skip identical ones). */
  private val capturedKeys = HashMap<String, Any>()

  // ------------------------------------------------------------------ memory

  private val memoryCallbacks =
    object : ComponentCallbacks2 {
      override fun onTrimMemory(level: Int) = trimMemory(level)

      override fun onConfigurationChanged(newConfig: Configuration) = Unit

      @Deprecated("Deprecated in Java")
      override fun onLowMemory() = trimMemory(@Suppress("DEPRECATION") ComponentCallbacks2.TRIM_MEMORY_COMPLETE)
    }

  /** Small flag file: "the private container may hold data" (so startup can skip the wipe). */
  private val housekeeping by lazy { activity.applicationContext.getSharedPreferences(HOUSEKEEPING_PREFS, Context.MODE_PRIVATE) }
  private var privateDirtyMarked = false

  init {
    // Stored only: the engine gets the settings when it is created (see [engine]).
    applySettings(repository.state.value.settings)
    // Incognito never survives process death: wipe any leftover private container, but only
    // after the first frame, when the main thread is idle, and only if one may exist.
    activity.window.decorView.post {
      Looper.myQueue().addIdleHandler {
        if (!destroyed) {
          container.appScope.launch {
            if (housekeeping.getBoolean(KEY_PRIVATE_DIRTY, true)) {
              withContext(Dispatchers.Main) { if (!destroyed && !privateInUse) wipePrivate() }
            }
          }
        }
        false
      }
    }
    activity.applicationContext.registerComponentCallbacks(memoryCallbacks)
    activity.lifecycle.addObserver(
      LifecycleEventObserver { _, event ->
        when (event) {
          Lifecycle.Event.ON_RESUME -> setResumed(true)
          Lifecycle.Event.ON_PAUSE -> setResumed(false)
          else -> Unit
        }
      }
    )
    activity.lifecycleScope.launch { repository.state.collect(::onState) }
  }

  // ================================================================ public API

  fun supports(capability: EngineCapability): Boolean = engine.supports(capability)

  /** The tab's session, created (and restored or loaded) if needed. Main thread only. */
  fun sessionFor(tab: Tab): EngineSession = sessionFor(tab, load = true)

  /** Live session for [tabId], without creating one. */
  fun session(tabId: String): EngineSession? = sessions[tabId]

  // ------------------------------------------------------------------ AI side

  /**
   * The tab's AI companion: a second session running the AI search engine in the tab's own
   * storage profile (so the user stays signed in per space). Created lazily; restores the tab's
   * last conversation ([Tab.aiUrl]). AI pages never enter history.
   */
  fun aiSessionFor(tab: Tab): EngineSession {
    aiSessions[tab.id]?.let { return it }
    val session = engine.createSession(SessionConfig(id = "ai:${tab.id}", storage = storageProfileFor(tab.profileId, tab.incognito)))
    session.delegate = AiDelegate(tab.id)
    aiSessions[tab.id] = session
    tab.aiUrl?.let(session::loadUrl)
    while (aiSessions.size > maxAiSessions) aiSessions.entries.first().let { (id, s) -> aiSessions.remove(id); s.close() }
    return session
  }

  /**
   * Ask the tab's AI: the page (converted to Markdown) plus [question] go to the AI engine as one
   * prompt, and the tab flips to its AI side. With no question it asks for a summary.
   */
  fun askAi(tab: Tab, question: String?) {
    activity.lifecycleScope.launch {
      val page = if (tab.url != null) sessions[tab.id]?.let { runCatching { it.pageContent(AI_CONTEXT_CHARS) }.getOrNull() } else null
      val prompt = AiPrompt.build(page, fallbackUrl = tab.url, fallbackTitle = tab.title, question = question)
      val url = com.vivianludrick.browse.util.UrlUtil.searchUrl(prompt, repository.state.value.settings.aiSearchUrlTemplate)
      repository.updateTab(tab.id) { it.copy(showingAi = true, aiUrl = url) }
      aiSessionFor(tab).loadUrl(url)
    }
  }

  /** Flip the tab between its page and its AI side (first open asks for a summary of the page). */
  fun toggleAi(tab: Tab) {
    when {
      tab.showingAi -> repository.updateTab(tab.id) { it.copy(showingAi = false) }
      tab.aiUrl == null -> askAi(tab, question = null)
      else -> repository.updateTab(tab.id) { it.copy(showingAi = true) }
    }
  }

  /** Foreground whichever side of the active tab is visible; background the other. */
  fun setAiVisible(tab: Tab, visible: Boolean) {
    if (!resumed) return
    sessions[tab.id]?.setActive(!visible)
    if (visible) aiSessions[tab.id]?.setActive(true) else aiSessions[tab.id]?.setActive(false)
  }


  /**
   * Capture the active page's thumbnail once it has settled ([delayMs] after the last call).
   * Cheap enough to call on every scroll event: it only moves a deadline (one posted runnable,
   * no allocation). The capture itself runs only if the app is resumed, the page is idle (not
   * loading, not fullscreen) and fully on screen, and the page changed since the last capture
   * (URL, scroll position...). Pixels are copied off the main thread where the engine can.
   */
  fun scheduleCapture(delayMs: Long = CAPTURE_SETTLE_MS) {
    captureDueAt = SystemClock.uptimeMillis() + delayMs
    if (!capturePosted) {
      capturePosted = true
      mainHandler.postAtTime(captureRunnable, captureDueAt)
    }
  }

  /** Leaving the page: drop any pending capture so nothing runs during the transition. */
  fun cancelPendingCapture() {
    mainHandler.removeCallbacks(captureRunnable)
    capturePosted = false
  }

  fun destroy() {
    destroyed = true
    cancelPendingCapture()
    activity.applicationContext.unregisterComponentCallbacks(memoryCallbacks)
    fullscreenSession?.exitFullscreen()
    pendingPicker?.cancel()
    pendingPicker = null
    sessions.keys.toList().forEach(::closeSession)
    aiSessions.values.forEach { it.close() }
    aiSessions.clear()
    // Never create the engine just to wipe: without it no private data was written this run
    // (a leftover is wiped at the next start).
    if (engineReady) wipePrivate()
  }

  // ============================================================= state observer

  private fun onState(s: BrowserState) {
    if (destroyed) return
    applySettings(s.settings)
    val tabsById = s.tabs.associateBy { it.id }

    // Closed tabs (and their AI sides).
    sessions.keys.filter { it !in tabsById }.forEach(::closeSession)
    aiSessions.keys.filter { it !in tabsById }.forEach { aiSessions.remove(it)?.close() }
    if (tabsById.keys != knownTabIds) {
      val ids = tabsById.keys.toSet()
      knownTabIds = ids
      savedStates.keys.retainAll(ids)
      capturedKeys.keys.retainAll(ids)
      engineUrls.keys.retainAll(ids)
      appliedDesktop.keys.retainAll(ids)
      lastUsed.keys.retainAll(ids)
      container.appScope.launch { runCatching { container.thumbnails.retainOnly(ids) } }
    }

    // Last incognito tab closed: its sessions are gone; wipe the private container.
    if (privateInUse && s.tabs.none { it.incognito }) {
      privateInUse = false
      wipePrivate()
    }

    // Deleted profiles: drop their storage container.
    val profileIds = s.profiles.map { it.id }.toSet()
    knownProfileIds?.minus(profileIds)?.forEach { removed ->
      val profile = storageProfileFor(removed)
      if (profile is StorageProfile.Named) activity.lifecycleScope.launch { runCatching { engine.storage.delete(profile) } }
    }
    knownProfileIds = profileIds

    // Active tab switch: background the outgoing page. No capture here: the switch starts a
    // transition; the outgoing page was captured when it last settled.
    val newActive = s.activeTab?.id
    if (newActive != activeTabId) {
      cancelPendingCapture()
      activeTabId?.let { prev -> sessions[prev]?.setActive(false) }
      activeTabId = newActive
      if (resumed) newActive?.let { sessions[it]?.setActive(true) }
    }

    // Navigations and desktop mode for live sessions.
    for ((id, session) in sessions.entries.toList()) {
      val tab = tabsById[id] ?: continue
      if (appliedDesktop[id] != tab.desktopMode) {
        appliedDesktop[id] = tab.desktopMode
        session.setDesktopMode(tab.desktopMode)
      }
      val url = tab.url
      if (url != null && url != engineUrls[id]) load(session, id, url)
    }
  }

  private fun applySettings(new: BrowserSettings) {
    val old = settings
    if (old == new) return
    settings = new
    if (!engineReady) return // applied when the engine is created
    pushSettings(container.engine, new)
    if (old != null && old.adBlock != new.adBlock) activeTabId?.let { sessions[it]?.reload() }
  }

  private fun pushSettings(engine: BrowserEngine, new: BrowserSettings) {
    engine.settings =
      engine.settings.copy(
        textZoomPercent = new.textZoom,
        contentBlocking = if (new.adBlock) ContentBlocking.STANDARD else ContentBlocking.OFF,
        forceDarkContent = new.forceDarkPages,
      )
  }

  private fun setResumed(value: Boolean) {
    // Going to the background is a good moment to refresh the thumbnail (no transition running;
    // the page is still on screen at ON_PAUSE).
    if (!value) {
      cancelPendingCapture()
      activeTabId?.let(::capture)
    }
    resumed = value
    activeTabId?.let { sessions[it]?.setActive(value) }
  }

  /** Deletes the private container (async), then clears the "may hold data" flag. */
  private fun wipePrivate() {
    val e = engine
    container.appScope.launch {
      withContext(Dispatchers.Main) {
        runCatching { e.storage.delete(StorageProfile.Private) }
          .onSuccess {
            if (!privateInUse) {
              privateDirtyMarked = false
              housekeeping.edit().putBoolean(KEY_PRIVATE_DIRTY, false).apply()
            }
          }
      }
    }
  }

  private fun markPrivateDirty() {
    if (privateDirtyMarked) return
    privateDirtyMarked = true
    housekeeping.edit().putBoolean(KEY_PRIVATE_DIRTY, true).apply()
  }

  /** Memory pressure: drop every background session (keeping its saved state) and AI side. */
  private fun trimMemory(level: Int) {
    if (destroyed) return
    if (engineReady) container.engine.onTrimMemory(level)
    @Suppress("DEPRECATION")
    val severe =
      level >= ComponentCallbacks2.TRIM_MEMORY_BACKGROUND ||
        level == ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW ||
        level == ComponentCallbacks2.TRIM_MEMORY_RUNNING_CRITICAL
    if (!severe) return
    sessions.keys.filter { it != activeTabId }.forEach { id ->
      sessions[id]?.saveState()?.let { savedStates[id] = it }
      closeSession(id)
    }
    aiSessions.keys.filter { it != activeTabId }.forEach { aiSessions.remove(it)?.close() }
  }

  // =================================================================== sessions

  private fun sessionFor(tab: Tab, load: Boolean): EngineSession {
    lastUsed[tab.id] = ++useCounter
    sessions[tab.id]?.let { return it }
    val storage = storageProfileFor(tab.profileId, tab.incognito)
    if (storage == StorageProfile.Private) {
      privateInUse = true
      markPrivateDirty()
    }
    val session = engine.createSession(SessionConfig(id = tab.id, storage = storage, desktopMode = tab.desktopMode))
    session.delegate = TabDelegate(tab.id)
    sessions[tab.id] = session
    appliedDesktop[tab.id] = tab.desktopMode
    if (load) {
      val restored = savedStates.remove(tab.id)?.let(session::restoreState) == true
      when {
        restored -> tab.url?.let { engineUrls[tab.id] = it }
        tab.url != null -> load(session, tab.id, tab.url)
      }
    }
    if (resumed && repository.state.value.activeTab?.id == tab.id) session.setActive(true)
    watchPage(tab.id, session)
    trimToCap(keep = tab.id)
    return session
  }

  private fun load(session: EngineSession, tabId: String, url: String) {
    engineUrls[tabId] = url
    session.loadUrl(url)
  }

  private fun trimToCap(keep: String) {
    while (sessions.size > maxLiveSessions) {
      val victim = sessions.keys.filter { it != keep && it != activeTabId }.minByOrNull { lastUsed[it] ?: 0L } ?: return
      sessions[victim]?.saveState()?.let { savedStates[victim] = it }
      closeSession(victim)
    }
  }

  private fun closeSession(tabId: String) {
    sessionJobs.remove(tabId)?.cancel()
    val session = sessions.remove(tabId) ?: return
    if (fullscreenSession === session) onFullscreen(session, false)
    session.close()
  }

  /**
   * Mirrors the session's title and description (snippet) onto the tab. Reads the published
   * state only (no page script) and writes only when a value actually differs, so title changes
   * never touch history.
   */
  private fun watchPage(tabId: String, session: EngineSession) {
    sessionJobs.remove(tabId)?.cancel()
    sessionJobs[tabId] =
      activity.lifecycleScope.launch {
        session.state.map { Triple(it.url, it.title, it.description) }.distinctUntilChanged().collect { (url, title, description) ->
          if (url != null) syncTab(tabId, url, title.trim(), description)
        }
      }
  }

  private fun syncTab(tabId: String, url: String, title: String, description: String?) {
    val tab = tabOf(tabId) ?: return
    if (tab.url != url) return // not committed yet (or a stale state): the commit sets the tab
    val newTitle = title.isNotEmpty() && title != tab.title
    val snippet = description?.trim()?.takeIf { it.isNotEmpty() && UrlUtil.isWebUrl(url) }?.let(::snippetOf)
    val newSnippet = snippet != null && snippet != tab.snippet
    if (!newTitle && !newSnippet) return
    // The visit was recorded at commit with a placeholder title; give it the real one.
    if (newTitle && !tab.incognito) repository.retitleLatestVisit(tab.profileId, url, title)
    repository.updateTab(tabId) {
      if (it.url != url) it
      else it.copy(title = if (newTitle) title else it.title, snippet = if (newSnippet) snippet!! else it.snippet)
    }
  }

  private fun snippetOf(text: String): String =
    if (text.length <= SNIPPET_MAX_CHARS) text
    else text.take(SNIPPET_MAX_CHARS).substringBeforeLast(' ').trimEnd(',', '.', ';', ':') + "…"

  private fun runScheduledCapture() {
    capturePosted = false
    if (SystemClock.uptimeMillis() < captureDueAt) {
      // Rescheduled since this was posted (still scrolling): wait for the new deadline.
      capturePosted = true
      mainHandler.postAtTime(captureRunnable, captureDueAt)
      return
    }
    activeTabId?.let(::capture)
  }

  /** Captures [tabId]'s page if it is the visible, idle, changed page. Main thread. */
  private fun capture(tabId: String) {
    if (destroyed || !resumed || captureInFlight || tabId != activeTabId || !engineReady) return
    val session = sessions[tabId] ?: return
    if (!engine.supports(EngineCapability.THUMBNAILS)) return
    val page = session.state.value
    if (page.loading || page.fullscreen) return
    val key = session.thumbnailKey()
    if (key != null && key == capturedKeys[tabId]) return
    captureInFlight = true
    activity.lifecycleScope.launch {
      val bitmap =
        try {
          runCatching { session.captureThumbnail(THUMB_WIDTH_PX, THUMB_HEIGHT_PX) }.getOrNull()
        } finally {
          captureInFlight = false
        }
      if (bitmap == null) return@launch
      if (key != null) capturedKeys[tabId] = key
      withContext(Dispatchers.IO) {
        runCatching { container.thumbnails.save(tabId, bitmap) }
          .onSuccess { repository.updateTab(tabId) { it.copy(thumbnailVersion = repository.now()) } }
          .onFailure { Log.w(TAG, "Thumbnail save failed", it) }
        bitmap.recycle()
      }
    }
  }

  private fun tabOf(tabId: String): Tab? = repository.state.value.tabs.firstOrNull { it.id == tabId }

  private fun toast(text: String) = Toast.makeText(activity, text, Toast.LENGTH_SHORT).show()

  // ================================================================== delegate

  private open inner class TabDelegate(protected val tabId: String) : SessionDelegate {
    override fun onPageVisited(session: EngineSession, url: String, title: String) {
      if (url == "about:blank" && engineUrls[tabId] != "about:blank") return
      engineUrls[tabId] = url
      // The repository updates the tab and skips history for incognito tabs.
      repository.onPageVisited(tabId, url, title)
    }

    override fun onIconReceived(session: EngineSession, pageUrl: String, icon: Bitmap) {
      if (session.config.storage == StorageProfile.Private) return
      val copy = icon.copy(Bitmap.Config.ARGB_8888, false) ?: return
      container.appScope.launch { runCatching { container.favicons.save(pageUrl, copy) } }
    }

    override fun onNewWindowRequested(session: EngineSession, url: String?, userGesture: Boolean): EngineSession? {
      if (!userGesture) return null
      val opener = tabOf(tabId) ?: return null
      val target = url ?: "about:blank"
      val newId = repository.newTabFrom(opener, target)
      engineUrls[newId] = target
      val tab = tabOf(newId) ?: return null
      // The engine loads the page into the returned session itself.
      return sessionFor(tab, load = false)
    }

    override fun onCloseRequested(session: EngineSession) = repository.closeTab(tabId)

    override fun onDownloadRequested(session: EngineSession, request: DownloadRequest) {
      val profileId = tabOf(tabId)?.profileId ?: repository.state.value.activeProfileId
      try {
        container.downloads.enqueue(request, profileId)
      } catch (e: RuntimeException) {
        Log.w(TAG, "Download failed", e)
        toast("Couldn't start download")
      }
    }

    override fun onExternalUrl(session: EngineSession, url: String): Boolean {
      openExternal(session, url)
      return true
    }

    override fun onFilePickerRequested(session: EngineSession, request: FilePickerRequest) {
      pendingPicker?.cancel()
      pendingPicker = request
      val types = request.mimeTypes.filter { it.isNotBlank() }
      val intent =
        Intent(Intent.ACTION_GET_CONTENT).apply {
          addCategory(Intent.CATEGORY_OPENABLE)
          type = types.singleOrNull() ?: "*/*"
          if (types.size > 1) putExtra(Intent.EXTRA_MIME_TYPES, types.toTypedArray())
          putExtra(Intent.EXTRA_ALLOW_MULTIPLE, request.allowMultiple)
        }
      try {
        pickerLauncher.launch(intent)
      } catch (e: ActivityNotFoundException) {
        pendingPicker = null
        request.cancel()
        toast("No app can pick files")
      }
    }

    override fun onPermissionRequested(session: EngineSession, request: PermissionRequest) =
      onPermissionRequest(tabOf(tabId), request)

    override fun onFullscreenChanged(session: EngineSession, fullscreen: Boolean) = onFullscreen(session, fullscreen)

    override fun onRenderProcessGone(session: EngineSession, crashed: Boolean) {
      Log.w(TAG, "Renderer gone (crashed=$crashed) for tab $tabId")
      closeSession(tabId)
      engineUrls.remove(tabId)
      // The UI re-renders and sessionFor() creates a fresh session (from saved state or the URL).
      _generation.update { it + 1 }
    }
  }

  // ================================================================== helpers

  /**
   * Delegate for a tab's AI side: same downloads / external links / pickers as the page, but the
   * conversation URL is remembered on the tab instead of entering history, and links the AI
   * opens become normal tabs.
   */
  private inner class AiDelegate(tabId: String) : TabDelegate(tabId) {
    override fun onPageVisited(session: EngineSession, url: String, title: String) {
      repository.updateTab(tabId) { it.copy(aiUrl = url) }
    }

    override fun onIconReceived(session: EngineSession, pageUrl: String, icon: Bitmap) = Unit

    override fun onNewWindowRequested(session: EngineSession, url: String?, userGesture: Boolean): EngineSession? {
      if (url != null) repository.newTab(url)
      return null
    }

    override fun onCloseRequested(session: EngineSession) {
      repository.updateTab(tabId) { it.copy(showingAi = false) }
    }

    override fun onRenderProcessGone(session: EngineSession, crashed: Boolean) {
      aiSessions.remove(tabId)?.close()
      _generation.value++
    }
  }

  private fun onFullscreen(session: EngineSession, fullscreen: Boolean) {
    val window = activity.window
    val insets = WindowCompat.getInsetsController(window, window.decorView)
    if (fullscreen) {
      fullscreenSession = session
      insets.hide(WindowInsetsCompat.Type.systemBars())
      insets.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
      fullscreenBack?.remove()
      // Added last so it wins over Compose BackHandlers while fullscreen.
      fullscreenBack =
        object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
              session.exitFullscreen()
            }
          }
          .also { activity.onBackPressedDispatcher.addCallback(it) }
    } else if (fullscreenSession === session) {
      fullscreenSession = null
      fullscreenBack?.remove()
      fullscreenBack = null
      insets.show(WindowInsetsCompat.Type.systemBars())
    }
  }

  /** Non-web schemes (intent:, mailto:, tel:, market:, ...) go to other apps. */
  private fun openExternal(session: EngineSession, url: String) {
    val intent =
      try {
        if (url.startsWith("intent:", ignoreCase = true)) Intent.parseUri(url, Intent.URI_INTENT_SCHEME)
        else Intent(Intent.ACTION_VIEW, Uri.parse(url))
      } catch (e: URISyntaxException) {
        toast("Can't open this link")
        return
      }
    intent.addCategory(Intent.CATEGORY_BROWSABLE)
    intent.component = null
    intent.selector = null
    try {
      activity.startActivity(intent)
    } catch (e: ActivityNotFoundException) {
      val fallback = intent.getStringExtra("browser_fallback_url")
      val pkg = intent.`package`
      when {
        fallback != null && UrlUtil.isWebUrl(fallback) -> session.loadUrl(fallback)
        pkg != null ->
          try {
            activity.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("market://details?id=$pkg")))
          } catch (e2: ActivityNotFoundException) {
            toast("No app can open this link")
          }
        else -> toast("No app can open this link")
      }
    } catch (e: SecurityException) {
      toast("No app can open this link")
    }
  }

  private companion object {
    const val CAPTURE_SETTLE_MS = 1_000L
    const val TAG = "TabSessions"
    /** Saved states of closed background sessions kept in memory (LRU). */
    const val MAX_SAVED_STATES = 20
    /** Below this per-app heap (MB), treat the device as low-RAM. */
    const val LOW_RAM_MEMORY_CLASS_MB = 256
    const val HOUSEKEEPING_PREFS = "tab_sessions"
    const val KEY_PRIVATE_DIRTY = "private_container_dirty"
    /** Page text sent to the AI (kept short enough for the engine URL's query parameter). */
    const val AI_CONTEXT_CHARS = 5_000
    /** Thumbnail bounds: portrait card aspect (3:4), about 360 px wide. */
    const val THUMB_WIDTH_PX = 360
    const val THUMB_HEIGHT_PX = 480
    const val SNIPPET_MAX_CHARS = 160
  }
}

