package com.vivianludrick.browse.data.persistence

import android.util.Log
import com.vivianludrick.browse.data.model.Bookmark
import com.vivianludrick.browse.data.model.BookmarkFolder
import com.vivianludrick.browse.data.model.BrowserSettings
import com.vivianludrick.browse.data.model.BrowserState
import com.vivianludrick.browse.data.model.Download
import com.vivianludrick.browse.data.model.HistoryEntry
import com.vivianludrick.browse.data.model.Profile
import com.vivianludrick.browse.data.model.Site
import com.vivianludrick.browse.data.model.Tab
import com.vivianludrick.browse.data.model.TabGroup
import java.io.File
import kotlinx.serialization.KSerializer
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json

/** `core.json`: the small, "hot" part of the state, loaded synchronously at startup. */
@Serializable
internal data class CoreFile(
  val profiles: List<Profile> = emptyList(),
  val activeProfileId: String = "",
  val activeTabIds: Map<String, String> = emptyMap(),
  val tabs: List<Tab> = emptyList(),
  val groups: List<TabGroup> = emptyList(),
  val pinned: Map<String, List<Site>> = emptyMap(),
  val recentSearches: Map<String, List<String>> = emptyMap(),
  val settings: BrowserSettings = BrowserSettings(),
) {
  fun applyTo(s: BrowserState): BrowserState =
    s.copy(
      profiles = profiles,
      activeProfileId = activeProfileId,
      activeTabIds = activeTabIds,
      tabs = tabs,
      groups = groups,
      pinned = pinned,
      recentSearches = recentSearches,
      settings = settings,
    )

  companion object {
    /** Incognito tabs and the incognito active tab are never written. */
    fun of(s: BrowserState) =
      CoreFile(
        profiles = s.profiles,
        activeProfileId = s.activeProfileId,
        activeTabIds = s.activeTabIds - BrowserState.INCOGNITO_KEY,
        tabs = s.tabs.filter { !it.incognito },
        groups = s.groups,
        pinned = s.pinned,
        recentSearches = s.recentSearches,
        settings = s.settings,
      )
  }
}

/** `bookmarks.json`. */
@Serializable
internal data class BookmarksFile(val folders: List<BookmarkFolder> = emptyList(), val bookmarks: List<Bookmark> = emptyList())

/**
 * The on-disk layout (docs/ARCHITECTURE.md §3.2): one file per slice in [dir], plus the legacy
 * single-file state at [legacy] (read once for migration, then deleted).
 */
internal class StateFiles(val dir: File, val legacy: File) {
  val core = File(dir, "core.json")
  val history = File(dir, "history.json")
  val bookmarks = File(dir, "bookmarks.json")
  val downloads = File(dir, "downloads.json")

  private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

  val historySerializer: KSerializer<List<HistoryEntry>> = ListSerializer(HistoryEntry.serializer())
  val downloadsSerializer: KSerializer<List<Download>> = ListSerializer(Download.serializer())

  /** No state at all on disk: a truly fresh install (the only case that gets seed data). */
  fun isFresh(): Boolean = !legacy.exists() && listOf(core, history, bookmarks, downloads).none { it.exists() }

  fun <T> read(file: File, serializer: KSerializer<T>): T? =
    runCatching { if (file.exists()) json.decodeFromString(serializer, file.readText()) else null }
      .onFailure { warn("Could not read ${file.name}", it) }
      .getOrNull()

  fun readCore(): CoreFile? = read(core, CoreFile.serializer())

  fun readHistory(): List<HistoryEntry>? = read(history, historySerializer)

  fun readBookmarks(): BookmarksFile? = read(bookmarks, BookmarksFile.serializer())

  fun readDownloads(): List<Download>? = read(downloads, downloadsSerializer)

  fun readLegacy(): BrowserState? = read(legacy, BrowserState.serializer())

  fun writeCore(s: BrowserState) = write(core, CoreFile.serializer(), CoreFile.of(s))

  fun writeHistory(s: BrowserState) = write(history, historySerializer, s.history)

  fun writeBookmarks(s: BrowserState) = write(bookmarks, BookmarksFile.serializer(), BookmarksFile(s.folders, s.bookmarks))

  fun writeDownloads(s: BrowserState) = write(downloads, downloadsSerializer, s.downloads)

  /** Atomic write: encode to `name.tmp`, then rename over the target. */
  fun <T> write(file: File, serializer: KSerializer<T>, value: T): Boolean =
    runCatching {
        dir.mkdirs()
        val tmp = File(dir, file.name + ".tmp")
        tmp.writeText(json.encodeToString(serializer, value))
        if (!tmp.renameTo(file)) {
          file.delete()
          check(tmp.renameTo(file)) { "rename failed" }
        }
        true
      }
      .onFailure { warn("Failed to write ${file.name}", it) }
      .getOrDefault(false)

  companion object {
    private const val TAG = "StateFiles"

    /** Log without crashing plain JVM unit tests (android.util.Log isn't mocked there). */
    fun warn(message: String, t: Throwable? = null) {
      runCatching { Log.w(TAG, message, t) }
    }
  }
}
