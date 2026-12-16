package com.vivianludrick.browse.engine

import android.view.View

/**
 * Displays one [EngineSession] at a time. Engines differ internally (WebView has one View per
 * session, GeckoView swaps sessions into one View); this hides that difference.
 * Host it in Compose with AndroidView { engineView.asView }.
 */
interface EngineView {
  val asView: View

  /** Show [session] (null = show nothing). Detaches the previous session. */
  fun render(session: EngineSession?)

  /**
   * Vertical scroll *intent* in px (positive = content moves up / user scrolls down), for
   * hide-on-scroll chrome. Engines report real scroll deltas AND vertical drags the page can't
   * scroll (short pages, at an edge, inner scrollers), so chrome responds on every page.
   */
  fun setOnScrollListener(listener: ((dy: Int) -> Unit)?)

  /** Detach and release. The view must not be used afterwards. Sessions are not closed. */
  fun release()
}
