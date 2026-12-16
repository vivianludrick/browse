package com.vivianludrick.browse.data.model

import kotlinx.serialization.Serializable

/** A browsing space (Personal, Work, ...). Each has its own tabs, pins, history, bookmarks and cookies. */
@Serializable
data class Profile(
  val id: String,
  val name: String,
  /** Index into BrowseTokens.profileGradients. */
  val gradientIndex: Int,
)

/** A pinned site (shown as "Pinned tabs" on new-tab/tabs and "Favorites" in bookmarks). */
@Serializable
data class Site(val id: String, val title: String, val url: String)

@Serializable
data class Tab(
  val id: String,
  val profileId: String,
  /** Always set for live tabs (there are no empty tabs). Nullable only to read old saved data. */
  val url: String? = null,
  val title: String = "",
  /** Short page description shown on tab cards. */
  val snippet: String = "",
  val groupId: String? = null,
  val incognito: Boolean = false,
  val desktopMode: Boolean = false,
  val lastAccessed: Long = 0L,
  /** Bumped whenever a new thumbnail is captured, so image loaders can invalidate. */
  val thumbnailVersion: Long = 0L,
  /** The tab is showing its AI side (the companion assistant) instead of the page. */
  val showingAi: Boolean = false,
  /** Last URL of this tab's AI conversation (restored when the AI side is reopened). */
  val aiUrl: String? = null,
)

@Serializable
data class TabGroup(
  val id: String,
  val profileId: String,
  val name: String,
  val createdAt: Long = 0L,
  /** Enclosing group (folders can contain folders); null = top level of the tabs view. */
  val parentId: String? = null,
)

@Serializable
data class HistoryEntry(
  val id: String,
  val profileId: String,
  val url: String,
  val title: String,
  val visitedAt: Long,
)

@Serializable
data class BookmarkFolder(
  val id: String,
  val profileId: String,
  val name: String,
  val createdAt: Long = 0L,
  /** Enclosing folder (folders can contain folders, like tab folders); null = top level. */
  val parentId: String? = null,
)

@Serializable
data class Bookmark(
  val id: String,
  val profileId: String,
  val title: String,
  val url: String,
  /** null = top level ("All Bookmarks"). */
  val folderId: String? = null,
  val createdAt: Long = 0L,
)

@Serializable
enum class DownloadStatus { PENDING, RUNNING, PAUSED, COMPLETED, FAILED, CANCELLED }

@Serializable
data class Download(
  val id: String,
  val profileId: String,
  val fileName: String,
  val sourceUrl: String,
  val mimeType: String = "",
  val totalBytes: Long = -1L,
  /**
   * Bytes on disk as of the last status transition (pause, failure, completion). Live progress
   * of a running download is not stored here: see DownloadsController.progress.
   */
  val downloadedBytes: Long = 0L,
  val status: DownloadStatus = DownloadStatus.PENDING,
  val startedAt: Long = 0L,
  /** android.app.DownloadManager id; null for seeded sample rows. */
  val systemId: Long? = null,
  /** content:// or file:// uri once completed. */
  val localUri: String? = null,
  /** Seeded demo row: no file exists on disk. */
  val sample: Boolean = false,
)

@Serializable
data class BrowserSettings(
  /** WebView textZoom percent, 50..200. */
  val textZoom: Int = 100,
  val adBlock: Boolean = true,
  /** Placeholder toggle until an extensions system exists. */
  val extensions: Boolean = true,
  /** Algorithmic darkening of web content. */
  val forceDarkPages: Boolean = false,
  /** %s is replaced by the URL-encoded query. */
  val searchUrlTemplate: String = "https://www.google.com/search?q=%s",
  /** Used by the ✨ button in the search drawer. %s is replaced by the URL-encoded query. */
  val aiSearchUrlTemplate: String = DEFAULT_AI_SEARCH,
) {
  companion object {
    const val DEFAULT_AI_SEARCH = "https://chatgpt.com/?q=%s"
  }
}

@Serializable
data class BrowserState(
  val profiles: List<Profile> = emptyList(),
  val activeProfileId: String = "",
  /** When true, the UI shows the incognito space instead of activeProfileId's tabs. */
  val incognito: Boolean = false,
  /** Active tab per profile id; key INCOGNITO_KEY for the incognito space. */
  val activeTabIds: Map<String, String> = emptyMap(),
  val tabs: List<Tab> = emptyList(),
  val groups: List<TabGroup> = emptyList(),
  val pinned: Map<String, List<Site>> = emptyMap(),
  val recentSearches: Map<String, List<String>> = emptyMap(),
  val history: List<HistoryEntry> = emptyList(),
  val folders: List<BookmarkFolder> = emptyList(),
  val bookmarks: List<Bookmark> = emptyList(),
  val downloads: List<Download> = emptyList(),
  val settings: BrowserSettings = BrowserSettings(),
) {
  val activeProfile: Profile? get() = profiles.firstOrNull { it.id == activeProfileId }

  /** Key into [activeTabIds] for the currently visible space. */
  val spaceKey: String get() = if (incognito) INCOGNITO_KEY else activeProfileId

  /** Tabs of the visible space (current profile, or incognito), most recent first. */
  val visibleTabs: List<Tab>
    get() = tabs.filter { if (incognito) it.incognito else (!it.incognito && it.profileId == activeProfileId) }

  val activeTab: Tab? get() = activeTabIds[spaceKey]?.let { id -> tabs.firstOrNull { it.id == id } }

  fun tabsOf(profileId: String): List<Tab> = tabs.filter { !it.incognito && it.profileId == profileId }

  fun pinnedOf(profileId: String): List<Site> = pinned[profileId].orEmpty()

  fun historyOf(profileId: String): List<HistoryEntry> = history.filter { it.profileId == profileId }

  fun bookmarksOf(profileId: String): List<Bookmark> = bookmarks.filter { it.profileId == profileId }

  fun foldersOf(profileId: String): List<BookmarkFolder> = folders.filter { it.profileId == profileId }

  fun downloadsOf(profileId: String): List<Download> = downloads.filter { it.profileId == profileId }

  companion object {
    const val INCOGNITO_KEY = "__incognito__"
  }
}
