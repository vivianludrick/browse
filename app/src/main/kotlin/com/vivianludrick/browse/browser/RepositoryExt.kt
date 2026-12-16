package com.vivianludrick.browse.browser

import com.vivianludrick.browse.util.UrlUtil
import com.vivianludrick.browse.data.BrowserRepository
import com.vivianludrick.browse.data.model.BrowserState
import com.vivianludrick.browse.data.model.Tab

/**
 * Opens a tab in the same space (profile / incognito) and group as [opener], makes it active and
 * returns its id. Used for target=_blank / window.open, where the new WebView must share the
 * opener's profile.
 */
fun BrowserRepository.newTabFrom(opener: Tab, url: String): String {
  val id = BrowserRepository.newId()
  update { s ->
    val tab =
      Tab(
        id = id,
        profileId = opener.profileId,
        url = url,
        groupId = opener.groupId,
        incognito = opener.incognito,
        lastAccessed = now(),
      )
    val key = if (opener.incognito) BrowserState.INCOGNITO_KEY else opener.profileId
    s.copy(tabs = s.tabs + tab, activeTabIds = s.activeTabIds + (key to id))
  }
  return id
}

/** Bookmark state of [url] in [profileId]. */
fun BrowserState.isBookmarked(profileId: String, url: String): Boolean =
  bookmarks.any { it.profileId == profileId && it.url == url }

/**
 * Gives the newest history entry for [url] its real title once the page reports it. Visits are
 * recorded at commit, usually before the title exists, so they start with a placeholder (empty or
 * the host). Only looks at the newest [RETITLE_WINDOW] entries (history is newest-first) and never
 * adds a row, so it stays cheap and can't create duplicates.
 */
fun BrowserRepository.retitleLatestVisit(profileId: String, url: String, title: String) = update { s ->
  val i = s.history.asSequence().take(RETITLE_WINDOW).indexOfFirst { it.profileId == profileId && it.url == url }
  if (i < 0) return@update s
  val entry = s.history[i]
  // WebView reports the address as the title before the page loads (with or without scheme).
  val placeholder =
    entry.title.isBlank() || entry.title == url || entry.title == UrlUtil.displayHost(url) ||
      entry.title == UrlUtil.displayUrl(url) || entry.title == url.substringAfter("://")
  if (!placeholder || entry.title == title) return@update s
  s.copy(history = s.history.toMutableList().also { it[i] = entry.copy(title = title) })
}

private const val RETITLE_WINDOW = 50
