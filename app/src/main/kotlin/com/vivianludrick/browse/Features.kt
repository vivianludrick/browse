package com.vivianludrick.browse

/**
 * Compile-time feature switches. Disabled features keep their code (and tests) but expose no UI.
 * See docs/ARCHITECTURE.md for how each is meant to be integrated before it is switched on.
 */
object Features {
  /**
   * Per-tab AI assistant (page ⇄ AI side, ✨ in the search field, AI search engine setting).
   * Off until the assistant integration is redesigned (docs/ARCHITECTURE.md, "AI assistant").
   */
  const val AI_ASSISTANT = false
}
