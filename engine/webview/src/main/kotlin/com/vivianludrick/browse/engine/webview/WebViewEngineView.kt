package com.vivianludrick.browse.engine.webview

import android.annotation.SuppressLint
import android.content.Context
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.webkit.WebView
import android.widget.FrameLayout
import com.vivianludrick.browse.engine.EngineSession
import com.vivianludrick.browse.engine.EngineView
import kotlin.math.abs
import kotlin.math.sign

/**
 * FrameLayout that hosts the rendered session's WebView (index 0) and, while a page is
 * fullscreen, the page's custom view as an overlay on top.
 */
@SuppressLint("ViewConstructor")
internal class WebViewEngineView(context: Context) : FrameLayout(context), EngineView {
  override val asView: View get() = this

  private var session: WebViewSession? = null
  private var scrollListener: ((Int) -> Unit)? = null

  // Finger tracking for drags the WebView itself can't scroll (see dispatchTouchEvent).
  private var lastX = 0f
  private var lastY = 0f
  private val touchSlop = android.view.ViewConfiguration.get(context).scaledTouchSlop
  private var dragging = false
  private var downX = 0f
  private var downY = 0f

  /**
   * Scroll *intent*, not just scroll changes: when the page can't scroll in the drag direction
   * (short page, already at an edge, or the site scrolls an inner element instead of the
   * document), report the finger movement itself so the app's chrome still hides/shows.
   * Horizontal swipes and multi-touch (pinch zoom) are ignored. The event is never consumed.
   */
  override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
    val listener = scrollListener
    val wv = session?.webView
    if (listener != null && wv != null) {
      when (ev.actionMasked) {
        MotionEvent.ACTION_DOWN -> {
          downX = ev.x; downY = ev.y; lastX = ev.x; lastY = ev.y; dragging = false
        }
        MotionEvent.ACTION_MOVE -> if (ev.pointerCount == 1) {
          if (!dragging) {
            val dx = abs(ev.x - downX)
            val dy = abs(ev.y - downY)
            // Only a clearly vertical drag counts.
            if (dy > touchSlop && dy > dx) dragging = true
          }
          if (dragging) {
            val fingerDy = (lastY - ev.y).toInt() // > 0: finger moved up = content would move up
            if (fingerDy != 0 && !wv.canScrollVertically(fingerDy.sign)) listener(fingerDy)
          }
          lastX = ev.x; lastY = ev.y
        }
        MotionEvent.ACTION_POINTER_DOWN -> dragging = false
      }
    }
    return super.dispatchTouchEvent(ev)
  }

  override fun render(session: EngineSession?) {
    val next = session as? WebViewSession
    if (next === this.session && next?.webView?.parent === this) return
    this.session?.let { detach(it) }
    this.session = next
    next?.let { attach(it) }
  }

  override fun setOnScrollListener(listener: ((dy: Int) -> Unit)?) {
    scrollListener = listener
    session?.webView?.let(::bindScroll)
  }

  override fun release() {
    session?.let { detach(it) }
    session = null
    scrollListener = null
    removeAllViews()
  }

  // --------------------------------------------------------- session callbacks

  /** The session swapped its WebView (dark toggle recreate): put the new one in place. */
  internal fun onWebViewReplaced(s: WebViewSession, old: WebView) {
    old.setOnScrollChangeListener(null)
    removeView(old)
    if (session === s) attach(s)
  }

  internal fun showOverlay(view: View) {
    (view.parent as? ViewGroup)?.removeView(view)
    addView(view, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
  }

  internal fun hideOverlay(view: View) {
    removeView(view)
  }

  /** Called by a closing session. */
  internal fun forget(s: WebViewSession) {
    if (session === s) {
      detach(s)
      session = null
    }
  }

  // ------------------------------------------------------------------ internal

  private fun attach(s: WebViewSession) {
    s.host?.takeIf { it !== this }?.forget(s)
    s.host = this
    s.bindContext(context)
    val wv = s.webView
    (wv.parent as? ViewGroup)?.removeView(wv)
    wv.visibility = View.VISIBLE
    addView(wv, 0, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
    bindScroll(wv)
    s.customView?.let(::showOverlay)
  }

  private fun detach(s: WebViewSession) {
    if (s.host === this) s.host = null
    s.webView.setOnScrollChangeListener(null)
    // Hide before detaching: Chromium draws video through a window-level overlay that can outlive
    // a detached WebView (a playing video would float over the rest of the app).
    s.webView.visibility = View.INVISIBLE
    if (s.webView.parent === this) removeView(s.webView)
    s.customView?.let { if (it.parent === this) removeView(it) }
  }

  private fun bindScroll(wv: WebView) {
    val listener = scrollListener
    if (listener == null) wv.setOnScrollChangeListener(null)
    else wv.setOnScrollChangeListener { _, _, y, _, oldY -> listener(y - oldY) }
  }
}
