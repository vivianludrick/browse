package com.vivianludrick.browse.browser

import com.vivianludrick.browse.engine.PageContent

/** Builds the prompt sent to a tab's AI side: the page as Markdown context, then the question. */
object AiPrompt {
  const val DEFAULT_QUESTION = "Summarize the key points of this page."

  fun build(page: PageContent?, fallbackUrl: String?, fallbackTitle: String, question: String?): String {
    val ask = question?.trim().orEmpty().ifEmpty { DEFAULT_QUESTION }
    val url = page?.url?.ifBlank { null } ?: fallbackUrl
    if (url == null) return ask // blank tab: nothing to give as context
    val title = page?.title?.ifBlank { null } ?: fallbackTitle
    return buildString {
      append("I'm reading this page")
      if (title.isNotBlank()) append(": \"").append(title).append('"')
      append(" (").append(url).append(").\n\n")
      val markdown = page?.markdown.orEmpty()
      if (markdown.isNotBlank()) append("Page content (Markdown):\n\n").append(markdown).append("\n\n---\n\n")
      append(ask)
    }
  }
}
