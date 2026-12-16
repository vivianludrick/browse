package com.vivianludrick.browse.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class UrlUtilTest {
  private val engine = "https://search.example/?q=%s"

  @Test fun bareDomainBecomesHttps() = assertEquals("https://wikipedia.org", UrlUtil.toUrl("wikipedia.org", engine))

  @Test fun explicitSchemeIsKept() = assertEquals("http://example.com/a", UrlUtil.toUrl("http://example.com/a", engine))

  @Test fun hostWithPathAndPort() = assertEquals("https://localhost:8080/x", UrlUtil.toUrl("localhost:8080/x", engine))

  @Test fun wordsBecomeSearch() =
    assertEquals("https://search.example/?q=kotlin+jetpack+compose", UrlUtil.toUrl("kotlin jetpack compose", engine))

  @Test fun singleWordIsSearch() {
    assertFalse(UrlUtil.looksLikeUrl("android"))
    assertEquals("https://search.example/?q=android", UrlUtil.toUrl("android", engine))
  }

  @Test fun specialCharactersAreEncoded() =
    assertEquals("https://search.example/?q=c%2B%2B+%26+rust", UrlUtil.toUrl("c++ & rust", engine))

  @Test fun aboutBlankIsUrl() = assertTrue(UrlUtil.looksLikeUrl("about:blank"))

  @Test fun displayHostStripsCommonPrefixes() {
    assertEquals("wikipedia.org", UrlUtil.displayHost("https://en.wikipedia.org/wiki/Web_browser"))
    assertEquals("youtube.com", UrlUtil.displayHost("https://m.youtube.com/watch?v=1"))
    assertEquals("github.com", UrlUtil.displayHost("https://www.github.com"))
    assertEquals("example.com", UrlUtil.displayHost("https://example.com"))
  }

  @Test fun displayUrlDropsSchemeAndTrailingSlash() =
    assertEquals("wikipedia.org/wiki/Web_browser", UrlUtil.displayUrl("https://www.wikipedia.org/wiki/Web_browser/"))

  @Test fun sameSiteIgnoresSubdomainPrefix() = assertTrue(UrlUtil.sameSite("https://m.youtube.com/a", "https://www.youtube.com/b"))

  @Test fun aiSearchAlwaysSearchesEvenForUrls() {
    val chatgpt = "https://chatgpt.com/?q=%s"
    assertEquals("https://chatgpt.com/?q=what+is+a+qubit", UrlUtil.searchUrl("what is a qubit", chatgpt))
    assertEquals("https://chatgpt.com/?q=https%3A%2F%2Fexample.com%2F", UrlUtil.searchUrl("https://example.com/", chatgpt))
  }

  @Test fun searchTemplateValidation() {
    assertTrue(UrlUtil.isValidSearchTemplate("https://chatgpt.com/?q=%s"))
    assertTrue(UrlUtil.isValidSearchTemplate("https://www.perplexity.ai/search?q=%s"))
    assertFalse(UrlUtil.isValidSearchTemplate("https://chatgpt.com/"))
    assertFalse(UrlUtil.isValidSearchTemplate("chatgpt %s"))
    assertFalse(UrlUtil.isValidSearchTemplate("javascript:alert(%s)"))
  }
}
