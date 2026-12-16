package com.vivianludrick.browse.engine

import android.graphics.Bitmap
import android.net.Uri

/**
 * Engine → app callbacks: events the app records (history, favicons) and requests only the app
 * can fulfil (new tabs, downloads, pickers, permissions). Every method has a safe default.
 */
interface SessionDelegate {
  /**
   * A main-frame navigation committed. The app records history here (unless private).
   *
   * Semantics (every engine must follow them):
   * - Fires exactly once per committed main-frame navigation: a new document, a reload, a
   *   back/forward step, or a same-document navigation that changes the URL (pushState, fragment).
   * - Never fires for subframes or subresources, when a load finishes, or when the title changes.
   *   Engines must not re-report the same commit (e.g. from both "committed" and "finished").
   * - [title] is the title known at commit time and is often empty for a new document. Later
   *   titles arrive only through [EngineSession.state] ([SessionState.title]); apps that show a
   *   title should observe that state instead of waiting for another call here.
   */
  fun onPageVisited(session: EngineSession, url: String, title: String) {}

  fun onIconReceived(session: EngineSession, pageUrl: String, icon: Bitmap) {}

  /**
   * The page asked for a new window (target=_blank, window.open). Return a session created with
   * BrowserEngine.createSession (the app usually opens it as a new tab), or null to block it.
   * The engine loads [url] into the returned session.
   */
  fun onNewWindowRequested(session: EngineSession, url: String?, userGesture: Boolean): EngineSession? = null

  /** The page called window.close(). */
  fun onCloseRequested(session: EngineSession) {}

  fun onDownloadRequested(session: EngineSession, request: DownloadRequest) {}

  /**
   * A link to a non-web scheme (intent:, mailto:, tel:, market:...). Return true if the app
   * handled it (e.g. launched another app), false to let the engine fail the navigation.
   */
  fun onExternalUrl(session: EngineSession, url: String): Boolean = false

  fun onFilePickerRequested(session: EngineSession, request: FilePickerRequest) {
    request.cancel()
  }

  fun onPermissionRequested(session: EngineSession, request: PermissionRequest) {
    request.deny()
  }

  /** Enter/leave fullscreen (e.g. video). The EngineView shows the content; the app hides its chrome. */
  fun onFullscreenChanged(session: EngineSession, fullscreen: Boolean) {}

  /**
   * The renderer crashed or was killed. The session is unusable: close it and create a new one
   * (the app may restore from its last saved state).
   */
  fun onRenderProcessGone(session: EngineSession, crashed: Boolean) {}
}

data class DownloadRequest(
  val url: String,
  val userAgent: String?,
  val contentDisposition: String?,
  val mimeType: String?,
  /** -1 when unknown. */
  val contentLength: Long,
  /** Cookie header from the session's storage profile, so authenticated downloads work. */
  val cookies: String?,
  val referrer: String?,
  /** From a private-browsing session. */
  val private: Boolean,
)

/** Answer exactly once with [confirm] or [cancel]. */
class FilePickerRequest(
  val mimeTypes: List<String>,
  val allowMultiple: Boolean,
  /** The page asked for camera/microphone capture rather than a file. */
  val capture: Boolean,
  private val onResult: (List<Uri>?) -> Unit,
) {
  private var answered = false

  fun confirm(uris: List<Uri>) = answer(uris)

  fun cancel() = answer(null)

  private fun answer(uris: List<Uri>?) {
    if (answered) return
    answered = true
    onResult(uris)
  }
}

enum class PermissionResource { CAMERA, MICROPHONE, LOCATION, NOTIFICATIONS, PROTECTED_MEDIA, MIDI }

/** Answer exactly once with [grant] or [deny]. */
class PermissionRequest(
  val origin: String,
  val resources: Set<PermissionResource>,
  private val onGrant: (Set<PermissionResource>) -> Unit,
  private val onDeny: () -> Unit,
) {
  private var answered = false

  fun grant(granted: Set<PermissionResource> = resources) {
    if (answered) return
    answered = true
    onGrant(granted)
  }

  fun deny() {
    if (answered) return
    answered = true
    onDeny()
  }
}
