package com.vivianludrick.browse.data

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
import com.vivianludrick.browse.data.model.bookmarkFolderSubtree
import com.vivianludrick.browse.data.model.groupSubtree
import com.vivianludrick.browse.data.persistence.CoreFile
import com.vivianludrick.browse.data.persistence.StateFiles
import com.vivianludrick.browse.util.UrlUtil
import java.io.File
import java.util.UUID
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * Single source of truth for all browser data. State is one immutable [BrowserState] held in a
 * StateFlow. Incognito tabs are never written to disk.
 *
 * Persistence (docs/ARCHITECTURE.md §3.2) is split by slice, each file with its own debounced
 * writer that only runs when its slice changed (by reference: immutable copies keep untouched
 * lists identical):
 * - `core.json`: profiles, active tabs, tabs, groups, pins, recent searches, settings. Small; read
 *   synchronously in the constructor.
 * - `history.json`, `bookmarks.json`, `downloads.json`: read on [scope] and merged in under any
 *   changes made meanwhile; [loaded] turns true once they are in.
 *
 * The legacy single-file state ([file], `browser_state.json`) is migrated once: read, split, then
 * deleted. Seed data applies only to a truly fresh install (no files at all).
 *
 * [scope] should run on Dispatchers.IO: loading and persistence happen on it.
 *
 * Feature code that needs an operation not listed here should use [update] from its own package
 * (e.g. an extension function) rather than editing this file.
 *
 * @param file the legacy single-file state (only read for migration).
 * @param dir where the split files live (defaults to [file]'s directory).
 */
class BrowserRepository(
  private val file: File,
  private val scope: CoroutineScope,
  dir: File = file.absoluteFile.parentFile ?: File("."),
  private val clock: () -> Long = System::currentTimeMillis,
) {
  private val files = StateFiles(dir, file)
  private val boot: Boot = boot()
  private val _state = MutableStateFlow(boot.state)
  val state: StateFlow<BrowserState> = _state.asStateFlow()

  private val _loaded = MutableStateFlow(!boot.pendingLoad)

  /**
   * True once history, bookmarks and downloads are loaded and merged into [state] (immediately
   * on a fresh install or a legacy migration). Before that those lists hold only what was added
   * since startup.
   */
  val loaded: StateFlow<Boolean> = _loaded.asStateFlow()

  private val coreWriter =
    SliceWriter(PERSIST_DEBOUNCE_MS, files::writeCore) {
      listOf(it.profiles, it.activeProfileId, it.activeTabIds, it.tabs, it.groups, it.pinned, it.recentSearches, it.settings)
    }
  private val historyWriter = SliceWriter(HISTORY_DEBOUNCE_MS, files::writeHistory) { listOf(it.history) }
  private val bookmarksWriter = SliceWriter(PERSIST_DEBOUNCE_MS, files::writeBookmarks) { listOf(it.folders, it.bookmarks) }
  private val downloadsWriter = SliceWriter(DOWNLOADS_DEBOUNCE_MS, files::writeDownloads) { listOf(it.downloads) }

  init {
    if (boot.coreOnDisk) coreWriter.markWritten(boot.state)
    coreWriter.start()
    if (boot.pendingLoad) {
      scope.launch { loadRest() }
    } else {
      if (boot.restOnDisk) listOf(historyWriter, bookmarksWriter, downloadsWriter).forEach { it.markWritten(boot.state) }
      startRestWriters()
    }
  }

  /** Suspends until [loaded]. */
  suspend fun awaitLoaded() {
    loaded.first { it }
  }

  /**
   * Writes every changed slice now, skipping the debounce (e.g. when the app goes to the
   * background). Blocking: call it off the main thread.
   */
  fun flush() {
    val s = _state.value
    coreWriter.writeIfChanged(s)
    if (_loaded.value) {
      historyWriter.writeIfChanged(s)
      bookmarksWriter.writeIfChanged(s)
      downloadsWriter.writeIfChanged(s)
    }
  }

  fun update(transform: (BrowserState) -> BrowserState) = _state.update(transform)

  fun now(): Long = clock()

  // ------------------------------------------------------------------ profiles

  /** Shows [profileId]'s space (its active tab, or its new-tab home if it has no tabs). */
  fun switchProfile(profileId: String) = update { s ->
    if (s.profiles.none { it.id == profileId }) return@update s
    s.copy(activeProfileId = profileId, incognito = false).ensureActiveTab()
  }

  fun setIncognito(enabled: Boolean) = update { it.copy(incognito = enabled).ensureActiveTab() }

  fun addProfile(name: String): String {
    val id = newId()
    update { s ->
      // Lowest gradient preset no other space uses, so each space keeps a distinct colour.
      val used = s.profiles.mapTo(HashSet()) { it.gradientIndex }
      val profile = Profile(id, name.trim().ifEmpty { "Profile" }, generateSequence(0) { it + 1 }.first { it !in used })
      s.copy(profiles = s.profiles + profile)
    }
    return id
  }

  fun renameProfile(profileId: String, name: String) = update { s ->
    s.copy(profiles = s.profiles.map { if (it.id == profileId) it.copy(name = name.trim().ifEmpty { it.name }) else it })
  }

  /** Deletes a profile and everything in it. The last remaining profile cannot be deleted. */
  fun deleteProfile(profileId: String) = update { s ->
    if (s.profiles.size <= 1) return@update s
    val remaining = s.profiles.filter { it.id != profileId }
    s.copy(
        profiles = remaining,
        activeProfileId = if (s.activeProfileId == profileId) remaining.first().id else s.activeProfileId,
        tabs = s.tabs.filter { it.incognito || it.profileId != profileId },
        groups = s.groups.filter { it.profileId != profileId },
        pinned = s.pinned - profileId,
        recentSearches = s.recentSearches - profileId,
        history = s.history.filter { it.profileId != profileId },
        folders = s.folders.filter { it.profileId != profileId },
        bookmarks = s.bookmarks.filter { it.profileId != profileId },
        downloads = s.downloads.filter { it.profileId != profileId },
        activeTabIds = s.activeTabIds - profileId,
      )
      .ensureActiveTab()
  }

  // ---------------------------------------------------------------------- tabs

  /** Opens a new tab in the visible space (blank = new-tab page) and makes it active. */
  /**
   * Opens a tab on [url] in the visible space and makes it active. There are no empty tabs: a
   * tab exists only once there is a page to show (the new-tab screen is a screen, not a tab).
   */
  fun newTab(url: String, groupId: String? = null): String {
    val id = newId()
    update { s ->
      val tab = Tab(
        id = id,
        profileId = s.activeProfileId,
        url = url,
        title = UrlUtil.displayHost(url),
        groupId = groupId,
        incognito = s.incognito,
        lastAccessed = clock(),
      )
      s.copy(tabs = s.tabs + tab, activeTabIds = s.activeTabIds + (s.spaceKey to id))
    }
    return id
  }

  fun selectTab(tabId: String) = update { s ->
    val tab = s.tabs.firstOrNull { it.id == tabId } ?: return@update s
    val key = if (tab.incognito) BrowserState.INCOGNITO_KEY else tab.profileId
    s.copy(
      incognito = tab.incognito,
      activeProfileId = if (tab.incognito) s.activeProfileId else tab.profileId,
      activeTabIds = s.activeTabIds + (key to tabId),
      tabs = s.tabs.map { if (it.id == tabId) it.copy(lastAccessed = clock()) else it },
    )
  }

  fun closeTab(tabId: String) = update { s ->
    s.copy(tabs = s.tabs.filter { it.id != tabId }).dropEmptyGroups().ensureActiveTab()
  }

  fun closeTabs(tabIds: Set<String>) = update { s ->
    s.copy(tabs = s.tabs.filter { it.id !in tabIds }).dropEmptyGroups().ensureActiveTab()
  }

  /**
   * Load [input] (URL or search query) in the active tab; creates a tab if there is none.
   * [ai] sends [input] to the AI search engine (BrowserSettings.aiSearchUrlTemplate) as a query.
   */
  fun navigateActiveTab(input: String, ai: Boolean = false) {
    val url = resolveInput(input, ai)
    val active = state.value.activeTab
    if (active == null) newTab(url) else updateTab(active.id) { it.copy(url = url, lastAccessed = clock()) }
  }

  /**
   * The new-tab screen's submit: turns [input] (URL or search) into a page and only now creates
   * the tab, inside [groupId] if given. Returns the new tab's id.
   */
  fun openNewTab(input: String, groupId: String? = null, ai: Boolean = false): String =
    newTab(resolveInput(input, ai), groupId?.takeIf { g -> state.value.groups.any { it.id == g } })

  /** URL for omnibox [input]; searches (and AI questions) are remembered as recent searches. */
  private fun resolveInput(input: String, ai: Boolean): String {
    val settings = state.value.settings
    if (input.isNotBlank() && (ai || !UrlUtil.looksLikeUrl(input))) addRecentSearch(input)
    return if (ai) UrlUtil.searchUrl(input, settings.aiSearchUrlTemplate) else UrlUtil.toUrl(input, settings.searchUrlTemplate)
  }

  /** Used by History / Bookmarks / pinned tiles. */
  fun openUrl(url: String, inNewTab: Boolean) {
    if (inNewTab || state.value.activeTab == null) newTab(url) else navigateActiveTab(url)
  }

  fun updateTab(tabId: String, transform: (Tab) -> Tab) = update { s ->
    s.copy(tabs = s.tabs.map { if (it.id == tabId) transform(it) else it })
  }

  /**
   * Called by the web engine when a page commits/finishes. Records history unless incognito.
   * A repeated visit to the same URL (reload / title update) refreshes only that profile's newest
   * entry; history is newest-first, so finding it rarely scans more than a few entries.
   */
  fun onPageVisited(tabId: String, url: String, title: String) = update { s ->
    val tabIndex = s.tabs.indexOfFirst { it.id == tabId }
    if (tabIndex < 0) return@update s
    val tab = s.tabs[tabIndex]
    val tabTitle = title.ifBlank { UrlUtil.displayHost(url) }
    val tabs =
      if (tab.url == url && tab.title == tabTitle) s.tabs
      else s.tabs.toMutableList().also { it[tabIndex] = tab.copy(url = url, title = tabTitle) }
    if (tab.incognito || !UrlUtil.isWebUrl(url)) return@update if (tabs === s.tabs) s else s.copy(tabs = tabs)
    val lastIndex = s.history.indexOfFirst { it.profileId == tab.profileId }
    val last = if (lastIndex >= 0) s.history[lastIndex] else null
    val history =
      if (last != null && last.url == url) {
        // Same page again: refresh the newest entry instead of duplicating.
        s.history.toMutableList().also { it[lastIndex] = last.copy(title = title.ifBlank { last.title }, visitedAt = clock()) }
      } else {
        val entry = HistoryEntry(newId(), tab.profileId, url, tabTitle, clock())
        ArrayList<HistoryEntry>(minOf(s.history.size + 1, MAX_HISTORY)).apply {
          add(entry)
          addAll(if (s.history.size >= MAX_HISTORY) s.history.subList(0, MAX_HISTORY - 1) else s.history)
        }
      }
    s.copy(tabs = tabs, history = history)
  }

  // -------------------------------------------------------------------- groups

  /** New group (folder) containing [tabIds], nested inside [parentId] (null = top level). */
  fun createGroup(name: String, tabIds: List<String>, parentId: String? = null): String {
    val id = newId()
    update { s ->
      s.copy(
          groups = s.groups + TabGroup(id, s.activeProfileId, name.trim().ifEmpty { "Group" }, clock(), parentId),
          tabs = s.tabs.map { if (it.id in tabIds) it.copy(groupId = id) else it },
        )
        .dropEmptyGroups()
    }
    return id
  }

  fun moveTabToGroup(tabId: String, groupId: String?) = update { s ->
    s.copy(tabs = s.tabs.map { if (it.id == tabId) it.copy(groupId = groupId) else it }).dropEmptyGroups()
  }

  /** Moves a group under [newParentId] (null = top level). Ignored if it would create a cycle. */
  fun moveGroup(groupId: String, newParentId: String?) = update { s ->
    if (newParentId != null && newParentId in s.groupSubtree(groupId)) return@update s
    s.copy(groups = s.groups.map { if (it.id == groupId) it.copy(parentId = newParentId) else it })
  }

  fun renameGroup(groupId: String, name: String) = update { s ->
    s.copy(groups = s.groups.map { if (it.id == groupId) it.copy(name = name.trim().ifEmpty { it.name }) else it })
  }

  /** Closes the group, every nested group, and all their tabs. */
  fun closeGroup(groupId: String) = update { s ->
    val subtree = s.groupSubtree(groupId)
    s.copy(tabs = s.tabs.filter { it.groupId !in subtree }, groups = s.groups.filter { it.id !in subtree }).ensureActiveTab()
  }

  // -------------------------------------------------------------------- pinned

  fun pin(profileId: String, title: String, url: String) = update { s ->
    val list = s.pinnedOf(profileId)
    if (list.any { UrlUtil.sameSite(it.url, url) }) s
    else s.copy(pinned = s.pinned + (profileId to list + Site(newId(), title, url)))
  }

  fun unpin(profileId: String, siteId: String) = update { s ->
    s.copy(pinned = s.pinned + (profileId to s.pinnedOf(profileId).filter { it.id != siteId }))
  }

  fun reorderPinned(profileId: String, from: Int, to: Int) = update { s ->
    val list = s.pinnedOf(profileId).toMutableList()
    if (from !in list.indices || to !in list.indices) return@update s
    list.add(to, list.removeAt(from))
    s.copy(pinned = s.pinned + (profileId to list))
  }

  // ----------------------------------------------------------- recent searches

  fun addRecentSearch(query: String) = update { s ->
    if (s.incognito) return@update s
    val q = query.trim()
    if (q.isEmpty()) return@update s
    val list = listOf(q) + s.recentSearches[s.activeProfileId].orEmpty().filter { !it.equals(q, ignoreCase = true) }
    s.copy(recentSearches = s.recentSearches + (s.activeProfileId to list.take(MAX_RECENT_SEARCHES)))
  }

  fun removeRecentSearch(query: String) = update { s ->
    s.copy(recentSearches = s.recentSearches + (s.activeProfileId to s.recentSearches[s.activeProfileId].orEmpty() - query))
  }

  // ------------------------------------------------------------------- history

  fun deleteHistory(entryId: String) = updateLoaded { s -> s.copy(history = s.history.filter { it.id != entryId }) }

  fun clearHistory(profileId: String, since: Long = 0L) = updateLoaded { s ->
    s.copy(history = s.history.filter { it.profileId != profileId || it.visitedAt < since })
  }

  // ----------------------------------------------------------------- bookmarks

  fun isBookmarked(profileId: String, url: String): Boolean =
    state.value.bookmarks.any { it.profileId == profileId && it.url == url }

  fun toggleBookmark(profileId: String, url: String, title: String) = updateLoaded { s ->
    val existing = s.bookmarks.filter { it.profileId == profileId && it.url == url }
    if (existing.isNotEmpty()) s.copy(bookmarks = s.bookmarks - existing.toSet())
    else s.copy(bookmarks = listOf(Bookmark(newId(), profileId, title.ifBlank { UrlUtil.displayHost(url) }, url, null, clock())) + s.bookmarks)
  }

  fun addBookmark(profileId: String, title: String, url: String, folderId: String?) = update { s ->
    s.copy(bookmarks = listOf(Bookmark(newId(), profileId, title, url, folderId, clock())) + s.bookmarks)
  }

  fun updateBookmark(bookmarkId: String, transform: (Bookmark) -> Bookmark) = updateLoaded { s ->
    s.copy(bookmarks = s.bookmarks.map { if (it.id == bookmarkId) transform(it) else it })
  }

  fun deleteBookmark(bookmarkId: String) = updateLoaded { s -> s.copy(bookmarks = s.bookmarks.filter { it.id != bookmarkId }) }

  fun createFolder(profileId: String, name: String, parentId: String? = null): String {
    val id = newId()
    update { s -> s.copy(folders = s.folders + BookmarkFolder(id, profileId, name.trim().ifEmpty { "Folder" }, clock(), parentId)) }
    return id
  }

  /** Moves a bookmark folder under [newParentId] (null = top level). Ignored if it would create a cycle. */
  fun moveFolder(folderId: String, newParentId: String?) = updateLoaded { s ->
    if (newParentId != null && newParentId in s.bookmarkFolderSubtree(folderId)) return@updateLoaded s
    s.copy(folders = s.folders.map { if (it.id == folderId) it.copy(parentId = newParentId) else it })
  }

  fun renameFolder(folderId: String, name: String) = updateLoaded { s ->
    s.copy(folders = s.folders.map { if (it.id == folderId) it.copy(name = name.trim().ifEmpty { it.name }) else it })
  }

  /** Deletes the folder, every folder nested in it, and all their bookmarks. */
  fun deleteFolder(folderId: String) = updateLoaded { s ->
    val subtree = s.bookmarkFolderSubtree(folderId)
    s.copy(folders = s.folders.filter { it.id !in subtree }, bookmarks = s.bookmarks.filter { it.folderId !in subtree })
  }

  /**
   * For edits of rows that may still be loading (history, bookmarks): applied now if the slices
   * have loaded, otherwise right after the merge. Applying early would be undone by the merge
   * (a deleted entry coming back, a toggled bookmark duplicated). Loading takes ~100 ms.
   */
  private fun updateLoaded(transform: (BrowserState) -> BrowserState) {
    if (loaded.value) update(transform)
    else scope.launch { awaitLoaded(); update(transform) }
  }

  // ------------------------------------------------------------------ settings

  fun updateSettings(transform: (BrowserSettings) -> BrowserSettings) = update { it.copy(settings = transform(it.settings)) }

  // ------------------------------------------------------------------ internal

  private fun BrowserState.ensureActiveTab(): BrowserState {
    val key = spaceKey
    val current = activeTabIds[key]
    val visible = visibleTabs
    if (current != null && visible.any { it.id == current }) return this
    val fallback = visible.maxByOrNull { it.lastAccessed }
    return copy(activeTabIds = if (fallback == null) activeTabIds - key else activeTabIds + (key to fallback.id))
  }

  /** Drops groups with no tabs anywhere in their subtree (a folder of empty folders is empty too). */
  private fun BrowserState.dropEmptyGroups(): BrowserState {
    val parentOf = groups.associate { it.id to it.parentId }
    val used = HashSet<String>()
    for (tab in tabs) {
      var g = tab.groupId
      while (g != null && used.add(g)) g = parentOf[g]
    }
    return copy(groups = groups.filter { it.id in used })
  }

  // --------------------------------------------------------------- persistence

  /**
   * Startup state. [pendingLoad]: history/bookmarks/downloads still have to be read from disk.
   * [coreOnDisk] / [restOnDisk]: the files already hold [state]'s slices (no write needed).
   */
  private class Boot(val state: BrowserState, val pendingLoad: Boolean, val coreOnDisk: Boolean, val restOnDisk: Boolean)

  private fun boot(): Boot {
    files.readCore()?.let { core ->
      return Boot(core.applyTo(BrowserState()).normalized(), pendingLoad = true, coreOnDisk = true, restOnDisk = false)
    }
    if (files.legacy.exists()) {
      val legacy = files.readLegacy()
      if (legacy != null) {
        val s = legacy.normalized()
        val ok = files.writeCore(s) and files.writeHistory(s) and files.writeBookmarks(s) and files.writeDownloads(s)
        if (ok) files.legacy.delete()
        return Boot(s, pendingLoad = false, coreOnDisk = ok, restOnDisk = ok)
      }
    }
    val seed = SeedData.create(clock()).normalized()
    if (files.isFresh() || listOf(files.history, files.bookmarks, files.downloads).none { it.exists() }) {
      return Boot(seed, pendingLoad = false, coreOnDisk = false, restOnDisk = false)
    }
    // core.json is unreadable but other slices exist: keep their data, seed only the core part.
    val core = CoreFile.of(seed).applyTo(BrowserState()).normalized()
    return Boot(core, pendingLoad = true, coreOnDisk = false, restOnDisk = false)
  }

  /** On load: no incognito, and no empty tabs (older versions kept blank "new tab" tabs). */
  private fun BrowserState.normalized() =
    copy(incognito = false, tabs = tabs.filter { it.url != null }).dropEmptyGroups().ensureActiveTab()

  /** Reads the non-core slices and merges them *under* whatever was added since startup. */
  private fun loadRest() {
    val history = files.readHistory()
    val bookmarks = files.readBookmarks()
    val downloads = files.readDownloads()
    val initial = boot.state
    update { s ->
      val profiles = s.profiles.mapTo(HashSet()) { it.id }
      s.copy(
        history = mergeSlice(s.history, initial.history, history, profiles, newerFirst = true, HistoryEntry::id, HistoryEntry::profileId)
          .let { if (it.size > MAX_HISTORY) it.take(MAX_HISTORY) else it },
        folders = mergeSlice(s.folders, initial.folders, bookmarks?.folders, profiles, newerFirst = false, BookmarkFolder::id, BookmarkFolder::profileId),
        bookmarks = mergeSlice(s.bookmarks, initial.bookmarks, bookmarks?.bookmarks, profiles, newerFirst = true, Bookmark::id, Bookmark::profileId),
        downloads = mergeSlice(s.downloads, initial.downloads, downloads, profiles, newerFirst = true, Download::id, Download::profileId),
      )
    }
    // What is on disk now; a slice whose merged list is still the loaded list isn't rewritten.
    historyWriter.markWritten(listOf(history ?: initial.history))
    bookmarksWriter.markWritten(listOf(bookmarks?.folders ?: initial.folders, bookmarks?.bookmarks ?: initial.bookmarks))
    downloadsWriter.markWritten(listOf(downloads ?: initial.downloads))
    _loaded.value = true
    startRestWriters()
  }

  /**
   * [current] holds what was added since startup on top of [initial]; [loaded] is the file.
   * Loaded rows of deleted profiles, or whose id is already present, are dropped.
   * [newerFirst]: additions go before the loaded rows (history, bookmarks, downloads).
   */
  private fun <T> mergeSlice(
    current: List<T>,
    initial: List<T>,
    loaded: List<T>?,
    profiles: Set<String>,
    newerFirst: Boolean,
    id: (T) -> String,
    profileId: (T) -> String,
  ): List<T> {
    if (loaded.isNullOrEmpty()) return current
    val kept = if (loaded.all { profileId(it) in profiles }) loaded else loaded.filter { profileId(it) in profiles }
    if (current === initial || current.isEmpty()) return kept
    val ids = current.mapTo(HashSet(), id)
    val rest = kept.filter { id(it) !in ids }
    return if (newerFirst) current + rest else rest + current
  }

  private fun startRestWriters() {
    historyWriter.start()
    bookmarksWriter.start()
    downloadsWriter.start()
  }

  /**
   * Debounced writer for one file. [refs] are the state fields the file holds; it writes only
   * when one of them is a different reference from what was last written.
   */
  private inner class SliceWriter(
    private val debounceMs: Long,
    private val write: (BrowserState) -> Boolean,
    private val refs: (BrowserState) -> List<Any?>,
  ) {
    /** Empty = never written: any state is a change. */
    @Volatile private var written: List<Any?> = emptyList()

    fun markWritten(s: BrowserState) = markWritten(refs(s))

    fun markWritten(r: List<Any?>) {
      written = r
    }

    private fun changed(s: BrowserState): Boolean {
      val now = refs(s)
      val last = written
      return now.size != last.size || now.indices.any { now[it] !== last[it] }
    }

    @Synchronized
    fun writeIfChanged(s: BrowserState) {
      if (!changed(s)) return
      if (write(s)) written = refs(s)
    }

    @OptIn(FlowPreview::class)
    fun start() {
      _state.filter(::changed).debounce(debounceMs).onEach(::writeIfChanged).launchIn(scope)
    }
  }

  companion object {
    const val MAX_HISTORY = 5_000
    /** Debounce for core.json and bookmarks.json. */
    const val PERSIST_DEBOUNCE_MS = 400L
    const val HISTORY_DEBOUNCE_MS = 750L
    const val DOWNLOADS_DEBOUNCE_MS = 750L
    /** The longest slice debounce: after this much idle time every slice is on disk. */
    const val MAX_PERSIST_DEBOUNCE_MS = 750L
    const val MAX_RECENT_SEARCHES = 8

    fun newId(): String = UUID.randomUUID().toString()
  }
}
