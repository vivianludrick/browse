package com.vivianludrick.browse.engine.webview

import android.annotation.SuppressLint
import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.MutableContextWrapper
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Rect
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Message
import android.os.Parcel
import android.util.Log
import android.view.PixelCopy
import android.view.View
import android.view.ViewGroup
import android.webkit.GeolocationPermissions
import android.webkit.MimeTypeMap
import android.webkit.RenderProcessGoneDetail
import android.webkit.SslErrorHandler
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.annotation.RequiresApi
import androidx.webkit.ProfileStore
import androidx.webkit.WebSettingsCompat
import androidx.webkit.WebViewCompat
import com.vivianludrick.browse.engine.DownloadRequest
import com.vivianludrick.browse.engine.EngineSession
import com.vivianludrick.browse.engine.EngineSessionState
import com.vivianludrick.browse.engine.PageContent
import com.vivianludrick.browse.engine.EngineSettings
import com.vivianludrick.browse.engine.FilePickerRequest
import com.vivianludrick.browse.engine.FindResult
import com.vivianludrick.browse.engine.PermissionRequest
import com.vivianludrick.browse.engine.PermissionResource
import com.vivianludrick.browse.engine.SessionConfig
import com.vivianludrick.browse.engine.SessionDelegate
import com.vivianludrick.browse.engine.SessionState
import com.vivianludrick.browse.engine.StorageProfile
import kotlin.coroutines.resume
import kotlin.math.min
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import org.json.JSONObject
import org.json.JSONTokener

/**
 * One WebView-backed page. The WebView is built on a [MutableContextWrapper] around the
 * application context and re-pointed at the hosting view's (Activity) context when rendered,
 * so the session can exist before any UI does while popups / dialogs still get an Activity.
 */
internal class WebViewSession(private val engine: SystemWebViewEngine, override val config: SessionConfig) : EngineSession {
  override val id: String = config.id
  override var delegate: SessionDelegate? = null

  private val _state = MutableStateFlow(SessionState(desktopMode = config.desktopMode))
  override val state: StateFlow<SessionState> = _state.asStateFlow()

  private val contextWrapper = MutableContextWrapper(engine.themed(engine.appContext))
  /** Context of the view currently hosting us (unthemed), for re-theming on recreate. */
  private var hostContext: Context? = null

  private var desktop = config.desktopMode
  private var active = false
  private var closed = false
  private var findQuery = ""
  /** Last URL reported through onPageVisited (one report per commit). */
  private var committedUrl: String? = null
  /** Bumped on every main-frame load finish; part of [thumbnailKey] so a reload re-captures. */
  private var finishCount = 0

  internal var webView: WebView = createWebView()
    private set
  internal var host: WebViewEngineView? = null
  internal var customView: View? = null
    private set
  private var customViewCallback: WebChromeClient.CustomViewCallback? = null

  // ================================================================ contract

  override fun loadUrl(url: String, additionalHeaders: Map<String, String>) {
    if (closed) return
    if (additionalHeaders.isEmpty()) webView.loadUrl(url) else webView.loadUrl(url, additionalHeaders)
  }

  override fun reload(bypassCache: Boolean) {
    if (closed) return
    if (bypassCache) webView.settings.cacheMode = WebSettings.LOAD_NO_CACHE
    webView.reload()
    if (bypassCache) webView.post { if (!closed) webView.settings.cacheMode = defaultCacheMode() }
  }

  override fun stopLoading() {
    if (!closed) webView.stopLoading()
  }

  override fun goBack() {
    if (!closed && webView.canGoBack()) webView.goBack()
  }

  override fun goForward() {
    if (!closed && webView.canGoForward()) webView.goForward()
  }

  override fun setDesktopMode(enabled: Boolean) {
    if (closed || enabled == desktop) return
    desktop = enabled
    applyDesktop(webView)
    _state.update { it.copy(desktopMode = enabled) }
    webView.reload()
  }

  override fun setActive(active: Boolean) {
    if (closed || active == this.active) return
    this.active = active
    if (active) {
      webView.onResume()
    } else {
      // Background tabs stop playing media (like other browsers), which also tears down any
      // video overlay surface.
      webView.evaluateJavascript(Scripts.PAUSE_MEDIA, null)
      webView.onPause()
    }
    engine.onActiveChanged(this, active)
  }

  override fun findInPage(query: String) {
    if (closed) return
    findQuery = query
    if (query.isEmpty()) clearFindInPage() else webView.findAllAsync(query)
  }

  override fun findNext(forward: Boolean) {
    if (!closed && findQuery.isNotEmpty()) webView.findNext(forward)
  }

  override fun clearFindInPage() {
    findQuery = ""
    if (!closed) webView.clearMatches()
    _state.update { it.copy(find = null) }
  }

  override suspend fun captureThumbnail(maxWidthPx: Int, maxHeightPx: Int): Bitmap? {
    val (wv, height) =
      withContext(Dispatchers.Main.immediate) {
        val wv = webView
        if (closed || maxWidthPx <= 0 || maxHeightPx <= 0 || !isFullyOnScreen(wv)) return@withContext null
        // Fit the viewport's width; keep its top region when it is taller than the bounds.
        val scale = maxWidthPx.toFloat() / wv.width
        wv to min(maxHeightPx, (wv.height * scale).toInt()).coerceAtLeast(1)
      } ?: return null
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
      val window = withContext(Dispatchers.Main.immediate) { activityOf(wv.context)?.window }
      if (window != null) return pixelCopy(window, wv, maxWidthPx, height)
    }
    return withContext(Dispatchers.Main.immediate) { if (webView === wv && !closed) drawCapture(wv, maxWidthPx, height) else null }
  }

  override fun thumbnailKey(): Any? {
    if (closed) return null
    val wv = webView
    return listOf(_state.value.url, wv.scrollX, wv.scrollY, wv.width, wv.height, finishCount, engine.settings.forceDarkContent)
  }

  /**
   * GPU readback of the WebView's on-screen rect from the window surface into a small bitmap.
   * The copy and scaling run on the engine's capture thread; the main thread only computes the
   * rect. Returns null if the view moved off screen meanwhile or the copy failed.
   */
  @RequiresApi(Build.VERSION_CODES.O)
  private suspend fun pixelCopy(window: android.view.Window, wv: WebView, width: Int, height: Int): Bitmap? {
    val src =
      withContext(Dispatchers.Main.immediate) {
        if (closed || webView !== wv || !isFullyOnScreen(wv)) return@withContext null
        val loc = IntArray(2)
        wv.getLocationInWindow(loc)
        // Source height matching the bitmap's aspect: the top of the viewport.
        val srcHeight = min(wv.height, (height * wv.width.toFloat() / width).toInt()).coerceAtLeast(1)
        Rect(loc[0], loc[1], loc[0] + wv.width, loc[1] + srcHeight)
      } ?: return null
    val bmp = runCatching { Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888) }.getOrNull() ?: return null
    val ok =
      suspendCancellableCoroutine { cont ->
        try {
          PixelCopy.request(window, src, bmp, { result -> if (cont.isActive) cont.resume(result == PixelCopy.SUCCESS) }, engine.captureHandler)
        } catch (e: RuntimeException) {
          // e.g. the window has no surface (being torn down).
          if (cont.isActive) cont.resume(false)
        }
      }
    if (!ok) bmp.recycle()
    return if (ok) bmp else null
  }

  /** Software fallback below API 26: draws the WebView on the main thread. */
  private fun drawCapture(wv: WebView, width: Int, height: Int): Bitmap? =
    runCatching {
        val scale = width.toFloat() / wv.width
        val bmp = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        canvas.drawColor(android.graphics.Color.WHITE)
        canvas.scale(scale, scale)
        canvas.translate(-wv.scrollX.toFloat(), -wv.scrollY.toFloat())
        wv.draw(canvas)
        bmp
      }
      .getOrNull()

  /** Attached, visible, in a visible window and not clipped (e.g. mid-slide or scrolled away). */
  private fun isFullyOnScreen(wv: WebView): Boolean {
    if (!wv.isAttachedToWindow || !wv.isShown || wv.windowVisibility != View.VISIBLE || wv.width == 0 || wv.height == 0) return false
    if (customView != null) return false
    val r = Rect()
    return wv.getGlobalVisibleRect(r) && r.width() == wv.width && r.height() == wv.height
  }

  private fun activityOf(context: Context): Activity? {
    var c: Context? = context
    while (c != null) {
      if (c is Activity) return c
      c = (c as? ContextWrapper)?.baseContext
    }
    return null
  }

  override suspend fun pageDescription(): String? =
    withContext(Dispatchers.Main.immediate) {
      if (closed) return@withContext null
      val current = _state.value
      if (current.description != null && current.url == webView.url) return@withContext current.description
      suspendCancellableCoroutine { cont ->
        webView.evaluateJavascript(Scripts.PAGE_INFO) { raw -> if (cont.isActive) cont.resume(PageInfo.parse(raw)?.description) }
      }
    }

  /**
   * One script per page finish: description + theme colour, as JSON, into the state. Ignored if
   * the page navigated away before the result came back.
   */
  private fun readPageInfo(view: WebView, url: String?) {
    if (closed) return
    view.evaluateJavascript(Scripts.PAGE_INFO) { raw ->
      if (closed || view !== webView) return@evaluateJavascript
      val info = PageInfo.parse(raw) ?: return@evaluateJavascript
      _state.update {
        if (url != null && it.url != url) it
        else it.copy(themeColor = info.themeColor?.let(::parseCssColor), description = info.description)
      }
    }
  }

  override suspend fun pageContent(maxChars: Int): PageContent? =
    withContext(Dispatchers.Main.immediate) {
      if (closed) return@withContext null
      suspendCancellableCoroutine { cont ->
        webView.evaluateJavascript(Scripts.pageMarkdown(maxChars)) { raw ->
          val parsed =
            runCatching {
                val json = org.json.JSONObject(JSONTokener(raw).nextValue() as String)
                PageContent(json.optString("url"), json.optString("title"), json.optString("markdown").trim())
              }
              .getOrNull()
          if (cont.isActive) cont.resume(parsed?.takeIf { it.markdown.isNotEmpty() || it.title.isNotEmpty() })
        }
      }
    }

  override fun saveState(): EngineSessionState? {
    if (closed) return null
    val bundle = Bundle()
    if (webView.saveState(bundle) == null) return null
    val parcel = Parcel.obtain()
    return try {
      parcel.writeBundle(bundle)
      EngineSessionState(SystemWebViewEngine.ENGINE_ID, parcel.marshall())
    } catch (e: RuntimeException) {
      Log.w(TAG, "saveState failed", e)
      null
    } finally {
      parcel.recycle()
    }
  }

  override fun restoreState(state: EngineSessionState): Boolean {
    if (closed || state.engineId != SystemWebViewEngine.ENGINE_ID) return false
    val parcel = Parcel.obtain()
    return try {
      parcel.unmarshall(state.bytes, 0, state.bytes.size)
      parcel.setDataPosition(0)
      val bundle = parcel.readBundle(javaClass.classLoader) ?: return false
      webView.restoreState(bundle) != null
    } catch (e: RuntimeException) {
      Log.w(TAG, "restoreState failed", e)
      false
    } finally {
      parcel.recycle()
    }
  }

  override fun exitFullscreen() {
    val cb = customViewCallback ?: return
    // WebView answers with onHideCustomView, which tears the overlay down.
    cb.onCustomViewHidden()
    hideCustomView()
  }

  override fun close() {
    if (closed) return
    if (active) setActive(false)
    hideCustomView()
    host?.forget(this)
    host = null
    closed = true
    destroyWebView(webView)
    delegate = null
    engine.onClosed(this)
  }

  // ============================================================ engine hooks

  /** Re-point the WebView's context at the hosting Activity (themed for dark content). */
  internal fun bindContext(context: Context) {
    hostContext = context
    contextWrapper.baseContext = engine.themed(context)
  }

  internal fun applySettings(settings: EngineSettings, darkChanged: Boolean) {
    if (closed) return
    webView.settings.javaScriptEnabled = settings.javascriptEnabled
    webView.settings.textZoom = settings.textZoomPercent
    if (darkChanged) {
      if (engine.algorithmicDarkening) recreateWebView() else injectDarkCss(webView)
    }
  }

  // ================================================================ internal

  @SuppressLint("SetJavaScriptEnabled", "RequiresFeature")
  private fun createWebView(): WebView {
    val wv = WebView(contextWrapper)
    // The profile must be set before the WebView is used for anything else.
    engine.profileName(config.storage)?.let { name ->
      runCatching {
          ProfileStore.getInstance().getOrCreateProfile(name)
          WebViewCompat.setProfile(wv, name)
        }
        .onFailure { Log.w(TAG, "Could not set WebView profile $name", it) }
    }
    val settings = engine.settings
    wv.settings.apply {
      javaScriptEnabled = settings.javascriptEnabled
      domStorageEnabled = true
      textZoom = settings.textZoomPercent
      setSupportZoom(true)
      builtInZoomControls = true
      displayZoomControls = false
      useWideViewPort = true
      loadWithOverviewMode = true
      setSupportMultipleWindows(true)
      javaScriptCanOpenWindowsAutomatically = false
      allowFileAccess = false
      cacheMode = defaultCacheMode()
    }
    if (engine.algorithmicDarkening) {
      WebSettingsCompat.setAlgorithmicDarkeningAllowed(wv.settings, settings.forceDarkContent)
    }
    applyDesktop(wv)
    wv.webViewClient = Client()
    wv.webChromeClient = ChromeClient()
    wv.setFindListener { activeMatch, count, done ->
      if (findQuery.isEmpty()) return@setFindListener
      _state.update { it.copy(find = FindResult(findQuery, if (count == 0) -1 else activeMatch, count, done)) }
    }
    wv.setDownloadListener { url, userAgent, contentDisposition, mimeType, contentLength ->
      val request =
        DownloadRequest(
          url = url,
          userAgent = userAgent,
          contentDisposition = contentDisposition,
          mimeType = mimeType,
          contentLength = contentLength,
          cookies = engine.storage.cookieHeader(url, config.storage),
          referrer = webView.url,
          private = config.storage == StorageProfile.Private,
        )
      delegate?.onDownloadRequested(this, request)
    }
    if (!active) wv.onPause()
    return wv
  }

  /** Without profiles, private sessions at least stay out of the shared HTTP cache. */
  private fun defaultCacheMode() =
    if (config.storage == StorageProfile.Private && !engine.multiProfile) WebSettings.LOAD_NO_CACHE else WebSettings.LOAD_DEFAULT

  private fun applyDesktop(wv: WebView) {
    wv.settings.userAgentString = if (desktop) engine.desktopUserAgent else null
  }

  /** New WebView with the current theme; history carried over through saveState. */
  private fun recreateWebView() {
    val bundle = Bundle()
    val saved = webView.saveState(bundle) != null
    val url = _state.value.url
    hideCustomView()
    val old = webView
    hostContext?.let { contextWrapper.baseContext = engine.themed(it) } ?: run { contextWrapper.baseContext = engine.themed(engine.appContext) }
    webView = createWebView()
    host?.onWebViewReplaced(this, old)
    destroyWebView(old)
    if (!saved || webView.restoreState(bundle) == null) url?.let { webView.loadUrl(it) }
    if (active) webView.onResume()
  }

  private fun destroyWebView(wv: WebView) {
    (wv.parent as? ViewGroup)?.removeView(wv)
    wv.setFindListener(null)
    wv.setDownloadListener(null)
    wv.setOnScrollChangeListener(null)
    wv.stopLoading()
    wv.destroy()
  }

  private fun injectDarkCss(view: WebView) {
    if (engine.algorithmicDarkening) return
    view.evaluateJavascript(Scripts.darkCss(engine.settings.forceDarkContent), null)
  }

  /**
   * Publishes url / title / back-forward state. Only a commit ([commit] = true, from
   * doUpdateVisitedHistory) reports the visit to the delegate, once per commit; see
   * [SessionDelegate.onPageVisited].
   */
  private fun publishNavigation(view: WebView, url: String?, commit: Boolean, isReload: Boolean = false) {
    val current = url ?: view.url
    // WebView reports the URL as the title until the new document has one.
    val title = view.title?.takeIf { it.isNotBlank() && it != current }
    _state.update {
      val changed = current != null && current != it.url
      it.copy(
        url = current ?: it.url,
        title = title ?: if (changed) "" else it.title,
        canGoBack = view.canGoBack(),
        canGoForward = view.canGoForward(),
        secure = if (changed) current?.startsWith("https://", true) == true else it.secure,
        description = if (changed) null else it.description,
      )
    }
    if (!commit || current == null) return
    if (current == committedUrl && !isReload) return
    committedUrl = current
    delegate?.onPageVisited(this, current, title.orEmpty())
  }

  private fun hideCustomView() {
    val view = customView ?: return
    host?.hideOverlay(view)
    customView = null
    customViewCallback = null
    _state.update { it.copy(fullscreen = false) }
    delegate?.onFullscreenChanged(this, false)
  }

  private fun mimeTypesOf(params: WebChromeClient.FileChooserParams): List<String> =
    params.acceptTypes.orEmpty()
      .flatMap { it.split(',') }
      .map { it.trim().lowercase() }
      .filter { it.isNotEmpty() }
      .map { t -> if (t.startsWith('.')) MimeTypeMap.getSingleton().getMimeTypeFromExtension(t.drop(1)) ?: "*/*" else t }
      .distinct()

  // ================================================================ clients

  private inner class Client : WebViewClient() {
    override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
      val scheme = request.url.scheme?.lowercase()
      if (scheme == null || scheme in IN_PAGE_SCHEMES) return false
      // Hand off to other apps only on a user gesture or server redirect (OAuth / app links).
      if (request.hasGesture() || request.isRedirect) delegate?.onExternalUrl(this@WebViewSession, request.url.toString())
      return true
    }

    override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest): WebResourceResponse? {
      if (engine.blockingEnabled && !request.isForMainFrame && AdBlocker.isBlocked(request.url.host)) return AdBlocker.emptyResponse()
      return null
    }

    override fun onPageStarted(view: WebView, url: String?, favicon: Bitmap?) {
      if (view !== webView) return
      _state.update {
        it.copy(
          url = url ?: it.url,
          loading = true,
          progress = it.progress.coerceAtMost(10).coerceAtLeast(5),
          secure = url?.startsWith("https://", true) == true,
          find = null,
          description = if (url != null && url != it.url) null else it.description,
        )
      }
    }

    override fun onPageCommitVisible(view: WebView, url: String?) {
      if (view === webView && engine.settings.forceDarkContent) injectDarkCss(view)
    }

    override fun doUpdateVisitedHistory(view: WebView, url: String?, isReload: Boolean) {
      if (view === webView) publishNavigation(view, url, commit = true, isReload = isReload)
    }

    override fun onPageFinished(view: WebView, url: String?) {
      if (view !== webView) return
      finishCount++
      _state.update { it.copy(loading = false, progress = 100) }
      publishNavigation(view, url, commit = false)
      readPageInfo(view, url ?: view.url)
      // Mode-specific scripts only when the mode is on (injectDarkCss is a no-op with algorithmic darkening).
      if (engine.settings.forceDarkContent) injectDarkCss(view)
      if (desktop) view.evaluateJavascript(Scripts.DESKTOP_VIEWPORT, null)
    }

    @SuppressLint("WebViewClientOnReceivedSslError")
    override fun onReceivedSslError(view: WebView, handler: SslErrorHandler, error: android.net.http.SslError) {
      _state.update { it.copy(secure = false) }
      handler.cancel()
    }

    @RequiresApi(Build.VERSION_CODES.O)
    override fun onRenderProcessGone(view: WebView, detail: RenderProcessGoneDetail): Boolean {
      if (view === webView) delegate?.onRenderProcessGone(this@WebViewSession, detail.didCrash())
      // Handled: the app closes this session and creates a new one.
      return true
    }
  }

  private inner class ChromeClient : WebChromeClient() {
    override fun onProgressChanged(view: WebView, newProgress: Int) {
      if (view === webView) _state.update { it.copy(progress = newProgress, loading = newProgress < 100) }
    }

    override fun onReceivedTitle(view: WebView, title: String?) {
      if (view !== webView || title.isNullOrBlank()) return
      // State only: titles never re-report the visit (SessionDelegate.onPageVisited).
      if (title == view.url) return
      _state.update { if (it.title == title) it else it.copy(title = title) }
    }

    override fun onReceivedIcon(view: WebView, icon: Bitmap?) {
      val url = view.url ?: return
      if (icon != null) delegate?.onIconReceived(this@WebViewSession, url, icon)
    }

    override fun onCreateWindow(view: WebView, isDialog: Boolean, isUserGesture: Boolean, resultMsg: Message): Boolean {
      val transport = resultMsg.obj as? WebView.WebViewTransport ?: return false
      // Best-effort URL hint for the new tab (WebView only hands the URL to the new window).
      val hint = view.hitTestResult.extra?.takeIf { it.startsWith("http://", true) || it.startsWith("https://", true) }
      val target = delegate?.onNewWindowRequested(this@WebViewSession, hint, isUserGesture) as? WebViewSession ?: return false
      transport.webView = target.webView
      resultMsg.sendToTarget()
      return true
    }

    override fun onCloseWindow(window: WebView) {
      if (window === webView) delegate?.onCloseRequested(this@WebViewSession)
    }

    override fun onShowFileChooser(view: WebView, callback: ValueCallback<Array<Uri>>, params: FileChooserParams): Boolean {
      val d = delegate ?: return false
      val request =
        FilePickerRequest(
          mimeTypes = mimeTypesOf(params),
          allowMultiple = params.mode == FileChooserParams.MODE_OPEN_MULTIPLE,
          capture = params.isCaptureEnabled,
        ) { uris -> callback.onReceiveValue(uris?.toTypedArray()) }
      d.onFilePickerRequested(this@WebViewSession, request)
      return true
    }

    override fun onPermissionRequest(request: android.webkit.PermissionRequest) {
      val mapped = request.resources.mapNotNull(RESOURCE_TO_ENGINE::get).toSet()
      val d = delegate
      if (mapped.isEmpty() || d == null) {
        request.deny()
        return
      }
      d.onPermissionRequested(
        this@WebViewSession,
        PermissionRequest(
          origin = request.origin.toString(),
          resources = mapped,
          onGrant = { granted ->
            val res = request.resources.filter { RESOURCE_TO_ENGINE[it] in granted }.toTypedArray()
            if (res.isEmpty()) request.deny() else request.grant(res)
          },
          onDeny = { request.deny() },
        ),
      )
    }

    override fun onGeolocationPermissionsShowPrompt(origin: String, callback: GeolocationPermissions.Callback) {
      val d = delegate ?: return callback.invoke(origin, false, false)
      d.onPermissionRequested(
        this@WebViewSession,
        PermissionRequest(
          origin = origin,
          resources = setOf(PermissionResource.LOCATION),
          onGrant = { callback.invoke(origin, true, false) },
          onDeny = { callback.invoke(origin, false, false) },
        ),
      )
    }

    override fun onShowCustomView(view: View, callback: CustomViewCallback) {
      if (customView != null) {
        callback.onCustomViewHidden()
        return
      }
      customView = view
      customViewCallback = callback
      view.setBackgroundColor(android.graphics.Color.BLACK)
      host?.showOverlay(view)
      _state.update { it.copy(fullscreen = true) }
      delegate?.onFullscreenChanged(this@WebViewSession, true)
    }

    override fun onHideCustomView() = hideCustomView()
  }

  private companion object {
    const val TAG = "WebViewSession"
    val IN_PAGE_SCHEMES = setOf("http", "https", "about", "data", "blob", "javascript", "file")
    val RESOURCE_TO_ENGINE =
      mapOf(
        android.webkit.PermissionRequest.RESOURCE_VIDEO_CAPTURE to PermissionResource.CAMERA,
        android.webkit.PermissionRequest.RESOURCE_AUDIO_CAPTURE to PermissionResource.MICROPHONE,
        android.webkit.PermissionRequest.RESOURCE_PROTECTED_MEDIA_ID to PermissionResource.PROTECTED_MEDIA,
        android.webkit.PermissionRequest.RESOURCE_MIDI_SYSEX to PermissionResource.MIDI,
      )
  }
}

internal object Scripts {
  const val PAUSE_MEDIA = "document.querySelectorAll('video,audio').forEach(function(m){try{m.pause()}catch(e){}});"

  /**
   * Run once per page finish. JSON string {d, c}:
   * - d: meta description, else the first substantial paragraph; whitespace collapsed, ≤ 400 chars;
   * - c: meta theme-color, else the first opaque background among header/body/html (CSS colour).
   */
  const val PAGE_INFO =
    """(function(){
  var m=document.querySelector('meta[name="description"],meta[property="og:description"],meta[name="twitter:description"]');
  var d=m&&m.getAttribute('content');
  if(!d){var ps=document.querySelectorAll('p');for(var i=0;i<ps.length&&i<40;i++){var s=(ps[i].innerText||'').trim();if(s.length>40){d=s;break;}}}
  d=(d||'').replace(/\s+/g,' ').trim().substring(0,400);
  var c='',t=document.querySelector('meta[name="theme-color"]');
  if(t&&t.content)c=t.content;
  else{var els=[document.querySelector('header'),document.body,document.documentElement];
    for(var j=0;j<els.length;j++){var e=els[j];if(!e)continue;var b=getComputedStyle(e).backgroundColor;if(b&&b!=='transparent'&&b!=='rgba(0, 0, 0, 0)'){c=b;break;}}}
  return JSON.stringify({d:d,c:c});
})()"""

  /**
   * DOM → Markdown for AI context. Prefers <article>/<main>; skips scripts, navigation, forms and
   * hidden elements; keeps headings, paragraphs, lists, links, emphasis, code and tables.
   * Returns JSON {title, url, markdown}, markdown truncated to [max] chars.
   */
  fun pageMarkdown(max: Int): String =
    """
    (function(max){
      var skip={SCRIPT:1,STYLE:1,NOSCRIPT:1,NAV:1,FOOTER:1,HEADER:1,ASIDE:1,FORM:1,BUTTON:1,SVG:1,IFRAME:1,CANVAS:1,VIDEO:1,AUDIO:1,SELECT:1,TEXTAREA:1,INPUT:1};
      var NL=String.fromCharCode(10);
      function clean(s){return (s||'').replace(/\s+/g,' ').trim();}
      function hidden(el){var st=getComputedStyle(el);return st.display==='none'||st.visibility==='hidden';}
      function inline(el){
        var r='';
        el.childNodes.forEach(function(n){
          if(n.nodeType===3){r+=n.textContent;return;}
          if(n.nodeType!==1||skip[n.tagName])return;
          var t=n.tagName;
          if(t==='A'&&n.href&&n.href.indexOf('javascript:')!==0){var x=clean(inline(n));r+=x?'['+x+']('+n.href+')':'';}
          else if(t==='STRONG'||t==='B'){var b=clean(inline(n));r+=b?'**'+b+'**':'';}
          else if(t==='EM'||t==='I'){var e=clean(inline(n));r+=e?'*'+e+'*':'';}
          else if(t==='CODE'){r+='`'+n.textContent+'`';}
          else if(t==='BR'){r+=NL;}
          else r+=inline(n);
        });
        return r;
      }
      var out=[],len=0;
      function push(s){if(s){out.push(s);len+=s.length+2;}}
      function walk(el){
        for(var i=0;i<el.children.length&&len<=max;i++){
          var c=el.children[i],t=c.tagName;
          if(skip[t]||hidden(c))continue;
          if(/^H[1-6]$/.test(t)){var h=clean(c.innerText);if(h)push(new Array(+t[1]+1).join('#')+' '+h);}
          else if(t==='P'){push(clean(inline(c)));}
          else if(t==='BLOCKQUOTE'){var q=clean(inline(c));if(q)push('> '+q);}
          else if(t==='UL'||t==='OL'){var k=1;for(var j=0;j<c.children.length;j++){var li=c.children[j];if(li.tagName==='LI'){var v=clean(inline(li));if(v)push((t==='OL'?(k++)+'. ':'- ')+v);}}}
          else if(t==='PRE'){push('```'+NL+c.innerText.trim()+NL+'```');}
          else if(t==='TABLE'){c.querySelectorAll('tr').forEach(function(r){var cells=[].map.call(r.children,function(x){return clean(x.innerText);});if(cells.join(''))push('| '+cells.join(' | ')+' |');});}
          else if(t==='IMG'){if(c.alt)push('!['+clean(c.alt)+']');}
          else walk(c);
        }
      }
      var root=document.querySelector('article')||document.querySelector('main')||document.querySelector('[role=main]')||document.body;
      if(root)walk(root);
      var md=out.join(NL+NL);
      if(md.length>max)md=md.slice(0,max)+NL+NL+'…';
      return JSON.stringify({title:document.title||'',url:location.href,markdown:md});
    })($max);
    """.trimIndent()

  const val DESKTOP_VIEWPORT =
    """(function(){var m=document.querySelector('meta[name=viewport]');if(m)m.setAttribute('content','width=1024');})()"""

  /** Fallback dark mode when algorithmic darkening isn't available. */
  fun darkCss(on: Boolean): String =
    """(function(){var id='__browse_dark',e=document.getElementById(id);
if($on){if(!e){e=document.createElement('style');e.id=id;
e.textContent='html{filter:invert(1) hue-rotate(180deg)!important;background:#fff!important}img,video,picture,canvas,iframe,svg image,[style*="background-image"]{filter:invert(1) hue-rotate(180deg)!important}';
(document.head||document.documentElement).appendChild(e);}}else if(e){e.remove();}})()"""
}

/** Result of [Scripts.PAGE_INFO]. */
internal data class PageInfo(val description: String?, val themeColor: String?) {
  companion object {
    /** [raw] is evaluateJavascript's result: a JSON-encoded string holding the JSON object. */
    fun parse(raw: String?): PageInfo? =
      runCatching {
          val json = JSONObject(JSONTokener(raw).nextValue() as String)
          PageInfo(json.optString("d").trim().ifEmpty { null }, json.optString("c").trim().ifEmpty { null })
        }
        .getOrNull()
  }
}

/** "#rgb", "#rrggbb", "rgb(r, g, b)" or "rgba(r, g, b, a)" → opaque ARGB, or null. */
internal fun parseCssColor(css: String): Int? {
  val c = css.trim().lowercase()
  runCatching {
    if (c.startsWith("#")) {
      val hex = c.drop(1)
      val full = if (hex.length == 3) hex.map { "$it$it" }.joinToString("") else hex.take(6)
      if (full.length == 6) return (0xFF000000 or full.toLong(16)).toInt()
    }
    val m = Regex("""rgba?\(\s*(\d+)\s*,\s*(\d+)\s*,\s*(\d+)\s*(?:,\s*([\d.]+))?""").find(c) ?: return null
    val (r, g, b) = m.destructured.toList().take(3).map { it.toInt().coerceIn(0, 255) }
    val alpha = m.groupValues[4].toFloatOrNull() ?: 1f
    if (alpha < 0.5f) return null
    return (0xFF shl 24) or (r shl 16) or (g shl 8) or b
  }
  return null
}
