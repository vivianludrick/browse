package com.vivianludrick.browse.data

import com.vivianludrick.browse.data.model.Bookmark
import com.vivianludrick.browse.data.model.BookmarkFolder
import com.vivianludrick.browse.data.model.BrowserState
import com.vivianludrick.browse.data.model.Download
import com.vivianludrick.browse.data.model.DownloadStatus
import com.vivianludrick.browse.data.model.HistoryEntry
import com.vivianludrick.browse.data.model.Profile
import com.vivianludrick.browse.data.model.Site
import com.vivianludrick.browse.data.model.Tab
import com.vivianludrick.browse.data.model.TabGroup
import java.time.Instant
import java.time.LocalTime
import java.time.ZoneId

/**
 * First-launch content mirroring mobile_browser_concept.png, so every screen is populated.
 * Deterministic ids ("seed-…") make the sample rows easy to identify and remove later.
 */
object SeedData {
  const val PERSONAL = "personal"
  const val WORK = "work"

  fun create(now: Long, zone: ZoneId = ZoneId.systemDefault()): BrowserState {
    val today = Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
    fun at(daysAgo: Long, h: Int, m: Int): Long {
      val t = today.minusDays(daysAgo).atTime(LocalTime.of(h, m)).atZone(zone).toInstant().toEpochMilli()
      // Seeded "today" times must not be in the future when the app is first opened early in the day.
      return if (daysAgo == 0L && t > now) now - (h * 60L + m) * 1000 else t
    }

    var n = 0
    fun id(prefix: String) = "seed-$prefix-${n++}"

    fun pins(profile: String, vararg sites: Pair<String, String>) = sites.map { (t, u) -> Site(id("pin"), t, u) }

    val commonPins =
      arrayOf(
        "Wikipedia" to "https://en.wikipedia.org/",
        "YouTube" to "https://m.youtube.com/",
        "Reddit" to "https://www.reddit.com/",
        "GitHub" to "https://github.com/",
        "StackOverflow" to "https://stackoverflow.com/",
        "Medium" to "https://medium.com/",
        "MDN" to "https://developer.mozilla.org/",
        "Figma" to "https://www.figma.com/",
      )

    // ------------------------------------------------------------------ tabs
    val groups = mutableListOf<TabGroup>()
    val tabs = mutableListOf<Tab>()
    var access = now - 60_000L
    fun tab(profile: String, url: String, title: String, snippet: String = "", group: String? = null) {
      tabs += Tab(id("tab"), profile, url, title, snippet, group, lastAccessed = access)
      access -= 60_000L
    }
    fun group(profile: String, name: String, vararg pages: Pair<String, String>) {
      val g = TabGroup(id("group"), profile, name, access)
      groups += g
      pages.forEach { (url, title) -> tab(profile, url, title, group = g.id) }
    }

    group(
      PERSONAL, "Research",
      "https://en.wikipedia.org/wiki/Web_browser" to "Web browser - Wikipedia",
      "https://en.wikipedia.org/wiki/Qubit" to "Qubit - Wikipedia",
      "https://arxiv.org/list/quant-ph/recent" to "Quantum Physics - arXiv",
      "https://www.nature.com/subjects/quantum-physics" to "Quantum physics - Nature",
    )
    tab(
      PERSONAL, "https://en.wikipedia.org/wiki/Quantum_computing", "Quantum computing",
      "A quantum computer is a computer that exploits quantum mechanical phenomena.",
    )
    tab(
      PERSONAL, "https://m.youtube.com/results?search_query=android+ui+design+trends", "Android UI Design Trends",
      "Android UI design trends: highlights from the latest Material releases.",
    )
    group(
      PERSONAL, "Japan Trip 2026",
      "https://www.japan-guide.com/e/e2164.html" to "Tokyo Travel Guide",
      "https://en.wikivoyage.org/wiki/Kyoto" to "Kyoto - Wikivoyage",
      "https://en.wikivoyage.org/wiki/Osaka" to "Osaka - Wikivoyage",
      "https://www.japan.travel/en/" to "Japan Travel",
      "https://www.japan-guide.com/e/e2361.html" to "Japan Rail Pass",
    )
    tab(
      PERSONAL, "https://www.reddit.com/r/androiddev/", "r/androiddev • Weekly thread",
      "r/androiddev weekly thread: questions, tips and discussion for Android developers.",
    )
    group(
      PERSONAL, "Work & Tech",
      "https://developer.android.com/compose" to "Jetpack Compose",
      "https://kotlinlang.org/docs/home.html" to "Kotlin Docs",
      "https://github.com/mozilla-mobile/firefox-android" to "mozilla-mobile/firefox-android",
    )
    tab(
      PERSONAL, "https://stackoverflow.com/questions/tagged/android-jetpack-compose", "Jetpack Compose state management",
      "Jetpack Compose state management questions on Stack Overflow.",
    )
    group(
      PERSONAL, "Shopping",
      "https://www.ikea.com/" to "IKEA",
      "https://www.muji.com/" to "MUJI",
      "https://www.uniqlo.com/" to "UNIQLO",
      "https://www.etsy.com/" to "Etsy",
      "https://www.apple.com/shop" to "Apple Store",
      "https://www.bellroy.com/" to "Bellroy",
    )
    tab(WORK, "https://github.com/mozilla-mobile/geckoview", "mozilla-mobile/geckoview", "GeckoView is an Android library for embedding Gecko.")
    tab(WORK, "https://developer.mozilla.org/en-US/docs/Web/API", "Web APIs | MDN", "Reference for the Web APIs you can use in JavaScript.")
    tab(WORK, "https://developer.android.com/develop/ui/views/layout/webapps/webview", "Build web apps in WebView", "Embed web content in your Android app with WebView.")

    val personalActive = tabs.first { it.profileId == PERSONAL && it.groupId == null }.id
    val workActive = tabs.first { it.profileId == WORK }.id

    // --------------------------------------------------------------- history
    val history =
      listOf(
        Triple(at(0, 10, 42), "https://en.wikipedia.org/wiki/Web_browser", "Web browser"),
        Triple(at(0, 9, 15), "https://m.youtube.com/results?search_query=building+a+browser+android", "Building a Browser: Android UI Best Practices"),
        Triple(at(0, 8, 30), "https://www.reddit.com/r/Android/search/?q=offline+maps", "Best offline map apps for Android"),
        Triple(at(0, 7, 45), "https://github.com/mozilla-mobile/geckoview", "mozilla-mobile / geckoview"),
        Triple(at(0, 7, 15), "https://stackoverflow.com/questions/tagged/android-jetpack-compose", "Jetpack Compose state management guide"),
        Triple(at(1, 16, 30), "https://medium.com/tag/ux-design", "The Future of Minimalist Browsing UI"),
        Triple(at(1, 14, 15), "https://www.figma.com/community", "Mobile Browser Design System — Final V2"),
        Triple(at(1, 11, 10), "https://www.space.com/news", "International Space Station News & Mission Updates"),
        Triple(at(2, 18, 5), "https://developer.mozilla.org/en-US/docs/Web/API", "Web Browser APIs & GeckoView Architecture"),
      ).map { (t, u, title) -> HistoryEntry(id("hist"), PERSONAL, u, title, t) }

    // -------------------------------------------------------------- bookmarks
    val folders = mutableListOf<BookmarkFolder>()
    val bookmarks = mutableListOf<Bookmark>()
    fun folder(name: String, vararg items: Pair<String, String>) {
      val f = BookmarkFolder(id("folder"), PERSONAL, name, now)
      folders += f
      items.forEach { (t, u) -> bookmarks += Bookmark(id("bm"), PERSONAL, t, u, f.id, now) }
    }
    folder(
      "Research",
      "Quantum computing" to "https://en.wikipedia.org/wiki/Quantum_computing",
      "Qubit" to "https://en.wikipedia.org/wiki/Qubit",
      "Quantum Physics - arXiv" to "https://arxiv.org/list/quant-ph/recent",
      "Quantum physics - Nature" to "https://www.nature.com/subjects/quantum-physics",
      "Web browser" to "https://en.wikipedia.org/wiki/Web_browser",
      "Browser engine" to "https://en.wikipedia.org/wiki/Browser_engine",
    )
    folder(
      "Japan Trip 2026",
      "Tokyo Travel Guide" to "https://www.japan-guide.com/e/e2164.html",
      "Kyoto - Wikivoyage" to "https://en.wikivoyage.org/wiki/Kyoto",
      "Osaka - Wikivoyage" to "https://en.wikivoyage.org/wiki/Osaka",
      "Japan Travel" to "https://www.japan.travel/en/",
      "Japan Rail Pass" to "https://www.japan-guide.com/e/e2361.html",
    )
    folder(
      "Work & Tech",
      "Jetpack Compose" to "https://developer.android.com/compose",
      "Kotlin Docs" to "https://kotlinlang.org/docs/home.html",
      "Android WebView" to "https://developer.android.com/develop/ui/views/layout/webapps/webview",
      "Material Design 3" to "https://m3.material.io/",
    )
    folder(
      "Shopping",
      "IKEA" to "https://www.ikea.com/",
      "MUJI" to "https://www.muji.com/",
      "UNIQLO" to "https://www.uniqlo.com/",
    )
    folder(
      "Design Resources",
      "Material Symbols" to "https://fonts.google.com/icons",
      "Figma Community" to "https://www.figma.com/community",
      "Dribbble" to "https://dribbble.com/",
    )
    listOf(
        "Quantum computing" to "https://en.wikipedia.org/wiki/Quantum_computing",
        "Android UI Design Trends" to "https://m.youtube.com/results?search_query=android+ui+design+trends",
        "r/androiddev • Weekly thread" to "https://www.reddit.com/r/androiddev/",
        "mozilla-mobile / geckoview" to "https://github.com/mozilla-mobile/geckoview",
        "Jetpack Compose state management" to "https://stackoverflow.com/questions/tagged/android-jetpack-compose",
      )
      .forEach { (t, u) -> bookmarks += Bookmark(id("bm"), PERSONAL, t, u, null, now) }

    // -------------------------------------------------------------- downloads
    // Completed sample rows only: a fake "active" download would never progress.
    val downloads =
      listOf(
        Download(id("dl"), PERSONAL, "Architecture_Shot_4K.jpg", "https://www.figma.com/", "image/jpeg", 12_400_000, 12_400_000, DownloadStatus.COMPLETED, at(0, 9, 2), sample = true),
        Download(id("dl"), PERSONAL, "ISS_Space_Walk_720p.mp4", "https://www.nasa.gov/", "video/mp4", 142_000_000, 142_000_000, DownloadStatus.COMPLETED, at(0, 8, 41), sample = true),
        Download(id("dl"), PERSONAL, "Quantum_Computing_Brief.pdf", "https://arxiv.org/", "application/pdf", 3_200_000, 3_200_000, DownloadStatus.COMPLETED, at(0, 8, 12), sample = true),
        Download(id("dl"), PERSONAL, "GeckoView_Engine_v124.aar", "https://github.com/", "application/octet-stream", 45_200_000, 45_200_000, DownloadStatus.COMPLETED, at(1, 17, 20), sample = true),
      )

    return BrowserState(
      profiles = listOf(Profile(PERSONAL, "Personal", 0), Profile(WORK, "Work", 1)),
      activeProfileId = PERSONAL,
      activeTabIds = mapOf(PERSONAL to personalActive, WORK to workActive),
      tabs = tabs,
      groups = groups,
      pinned =
        mapOf(
          PERSONAL to pins(PERSONAL, *commonPins),
          WORK to
            pins(
              WORK,
              "GitHub" to "https://github.com/",
              "MDN" to "https://developer.mozilla.org/",
              "Android" to "https://developer.android.com/",
              "Kotlin" to "https://kotlinlang.org/",
              "StackOverflow" to "https://stackoverflow.com/",
              "Figma" to "https://www.figma.com/",
              "Material" to "https://m3.material.io/",
              "Medium" to "https://medium.com/",
            ),
        ),
      recentSearches =
        mapOf(PERSONAL to listOf("best offline map apps", "latest space station news", "kotlin jetpack compose tutorial")),
      history = history,
      folders = folders,
      bookmarks = bookmarks,
      downloads = downloads,
    )
  }
}
