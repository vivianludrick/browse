package com.vivianludrick.browse.browser

import com.vivianludrick.browse.data.BrowserRepository
import com.vivianludrick.browse.data.SeedData.PERSONAL
import java.io.File
import java.nio.file.Files
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test

class RetitleTest {
  @Test fun placeholderTitleIsReplacedOnceAndNoRowAdded() = runTest {
    val r = BrowserRepository(File(Files.createTempDirectory("retitle").toFile(), "s.json"), backgroundScope) { 1L }
    val tab = r.newTab("https://new.example/")
    r.onPageVisited(tab, "https://news.example/a", "") // commit: no title yet
    val size = r.state.value.history.size
    r.retitleLatestVisit(PERSONAL, "https://news.example/a", "Real title")
    r.retitleLatestVisit(PERSONAL, "https://news.example/a", "Later SPA title") // not a placeholder any more
    val h = r.state.value.history
    assertEquals(size, h.size)
    assertEquals("Real title", h.first().title)
  }

  @Test fun schemelessAddressTitleCountsAsPlaceholder() = runTest {
    val r = BrowserRepository(File(Files.createTempDirectory("retitle2").toFile(), "s.json"), backgroundScope) { 1L }
    val tab = r.newTab("https://start.example/")
    val url = "https://en.wikipedia.org/wiki/Quantum_computing"
    r.onPageVisited(tab, url, "en.wikipedia.org/wiki/Quantum_computing") // WebView's pre-load title
    r.retitleLatestVisit(PERSONAL, url, "Quantum computing - Wikipedia")
    assertEquals("Quantum computing - Wikipedia", r.state.value.history.first().title)
  }
}
