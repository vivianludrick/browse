package com.vivianludrick.browse.util

import java.net.URI
import java.net.URLEncoder

/** Pure-JVM URL helpers (unit tested; no android.net.Uri so they run in local tests). */
object UrlUtil {
  private val schemeRegex = Regex("^[a-zA-Z][a-zA-Z0-9+.-]*:")
  private val hostLike = Regex("^(localhost|[\\w-]+(\\.[\\w-]+)+|\\d{1,3}(\\.\\d{1,3}){3})(:\\d+)?(/.*)?$")

  /** True if the omnibox input should be treated as an address rather than a search. */
  fun looksLikeUrl(input: String): Boolean {
    val s = input.trim()
    if (s.isEmpty() || s.contains(' ')) return false
    if (s.startsWith("about:") || s.startsWith("data:") || s.startsWith("file:")) return true
    if (s.startsWith("http://", true) || s.startsWith("https://", true)) return true
    return hostLike.matches(s)
  }

  /** Turns omnibox input into a loadable URL: adds https:// or builds a search URL. */
  fun toUrl(input: String, searchUrlTemplate: String): String {
    val s = input.trim()
    return when {
      !looksLikeUrl(s) -> searchUrl(s, searchUrlTemplate)
      schemeRegex.containsMatchIn(s) && !hostLike.matches(s) -> s
      s.startsWith("http://", true) || s.startsWith("https://", true) -> s
      else -> "https://$s"
    }
  }

  /** Always a search: [query] goes into the %s of [template], even if it looks like a URL. */
  fun searchUrl(query: String, template: String): String =
    template.replace("%s", URLEncoder.encode(query.trim(), "UTF-8"))

  /** A usable search template: http(s) and contains exactly the %s placeholder. */
  fun isValidSearchTemplate(template: String): Boolean {
    val t = template.trim()
    return isWebUrl(t) && t.contains("%s") && looksLikeUrl(t.replace("%s", "q"))
  }

  fun isWebUrl(url: String): Boolean = url.startsWith("http://", true) || url.startsWith("https://", true)

  fun host(url: String): String =
    runCatching { URI(url.trim()).host }.getOrNull()?.lowercase()
      ?: url.substringAfter("://").substringBefore('/').substringBefore('?').lowercase()

  /** "en.m.wikipedia.org" -> "wikipedia.org" for meta lines and the URL pill. */
  fun displayHost(url: String): String {
    var h = host(url)
    for (prefix in listOf("www.", "m.", "mobile.", "en.", "en.m.")) if (h.startsWith(prefix) && h.count { it == '.' } > 1) h = h.removePrefix(prefix)
    return h
  }

  /** Full URL without scheme or trailing slash: "wikipedia.org/wiki/Web_browser". */
  fun displayUrl(url: String): String =
    url.substringAfter("://").removePrefix("www.").removeSuffix("/")

  fun isSecure(url: String?): Boolean = url?.startsWith("https://", true) == true

  fun sameSite(a: String, b: String): Boolean = displayHost(a) == displayHost(b)

  /** Human site name for tiles: "stackoverflow.com" -> "Stackoverflow". Prefer stored titles where available. */
  fun siteName(url: String): String =
    displayHost(url).substringBeforeLast('.').substringAfterLast('.').replaceFirstChar { it.uppercase() }
}
