package com.vivianludrick.browse.browser

import com.vivianludrick.browse.engine.PageContent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AiPromptTest {
  private val page = PageContent("https://en.wikipedia.org/wiki/Qubit", "Qubit - Wikipedia", "# Qubit\n\nA qubit is a two-state system.")

  @Test fun includesPageMarkdownThenQuestion() {
    val p = AiPrompt.build(page, null, "", "What is a qubit?")
    assertTrue(p.startsWith("I'm reading this page: \"Qubit - Wikipedia\" (https://en.wikipedia.org/wiki/Qubit)."))
    assertTrue(p.contains("# Qubit\n\nA qubit is a two-state system."))
    assertTrue(p.endsWith("What is a qubit?"))
  }

  @Test fun noQuestionAsksForSummary() =
    assertTrue(AiPrompt.build(page, null, "", null).endsWith(AiPrompt.DEFAULT_QUESTION))

  @Test fun blankTabSendsOnlyTheQuestion() = assertEquals("hello", AiPrompt.build(null, null, "", "hello"))

  @Test fun unreadablePageStillGivesUrlAndTitle() {
    val p = AiPrompt.build(null, "https://x.example/", "X", "why?")
    assertEquals("I'm reading this page: \"X\" (https://x.example/).\n\nwhy?", p)
  }
}
