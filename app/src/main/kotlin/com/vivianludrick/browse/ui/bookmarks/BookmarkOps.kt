package com.vivianludrick.browse.ui.bookmarks

import com.vivianludrick.browse.data.BrowserRepository
import com.vivianludrick.browse.data.model.Bookmark
import com.vivianludrick.browse.data.model.BookmarkFolder
import com.vivianludrick.browse.data.model.BrowserState
import com.vivianludrick.browse.data.model.bookmarkFolderPath
import com.vivianludrick.browse.data.model.bookmarkFolderSubtree
import com.vivianludrick.browse.data.model.Site

/** Sort order for the Bookmarks screen (tune menu). */
internal enum class BookmarkSort(val label: String) {
  Recent("Recently added"),
  Alphabetical("A–Z"),
}

internal fun List<Bookmark>.sortedBookmarksBy(sort: BookmarkSort): List<Bookmark> =
  when (sort) {
    // Stable: equal timestamps keep repository order (newest are prepended there).
    BookmarkSort.Recent -> sortedByDescending { it.createdAt }
    BookmarkSort.Alphabetical -> sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.title })
  }

internal fun List<BookmarkFolder>.sortedFoldersBy(sort: BookmarkSort): List<BookmarkFolder> =
  when (sort) {
    BookmarkSort.Recent -> sortedByDescending { it.createdAt }
    BookmarkSort.Alphabetical -> sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.name })
  }

/** A "Move to…" destination: [folderId] null = top level; [label] is the full path. */
internal data class BookmarkFolderOption(val folderId: String?, val label: String)

internal const val TOP_LEVEL_LABEL = "Top level"

/** Every folder of [profileId], depth-first (A–Z at each level), labelled with its path. */
internal fun BrowserState.bookmarkFolderOptions(profileId: String): List<BookmarkFolderOption> {
  val children = foldersOf(profileId).groupBy { it.parentId }
  val out = ArrayList<BookmarkFolderOption>()
  val seen = HashSet<String>()
  fun walk(parentId: String?, prefix: String) {
    children[parentId].orEmpty().sortedFoldersBy(BookmarkSort.Alphabetical).forEach { f ->
      if (!seen.add(f.id)) return@forEach
      val label = if (prefix.isEmpty()) f.name else "$prefix › ${f.name}"
      out += BookmarkFolderOption(f.id, label)
      walk(f.id, label)
    }
  }
  walk(null, "")
  return out
}

/** "Top level" plus every folder (for moving a bookmark or editing its folder). */
internal fun BrowserState.bookmarkDestinations(profileId: String): List<BookmarkFolderOption> =
  listOf(BookmarkFolderOption(null, TOP_LEVEL_LABEL)) + bookmarkFolderOptions(profileId)

/** Destinations for moving [folder]: top level or any folder outside its own subtree. */
internal fun BrowserState.folderDestinations(folder: BookmarkFolder): List<BookmarkFolderOption> {
  val subtree = bookmarkFolderSubtree(folder.id)
  return bookmarkDestinations(folder.profileId).filter { it.folderId == null || it.folderId !in subtree }
}

/** Path label of [folderId] ("Work › Docs"), or "Top level". */
internal fun BrowserState.bookmarkFolderLabel(folderId: String?): String =
  bookmarkFolderPath(folderId).joinToString(" › ") { it.name }.ifEmpty { TOP_LEVEL_LABEL }

internal fun Bookmark.matches(query: String): Boolean =
  title.contains(query, ignoreCase = true) || url.contains(query, ignoreCase = true)

internal fun BrowserRepository.moveBookmark(bookmarkId: String, folderId: String?) =
  updateBookmark(bookmarkId) { it.copy(folderId = folderId) }

/** Undo for a delete: puts [bookmark] back at [index]. Drops its folder if that was deleted meanwhile. */
internal fun BrowserRepository.restoreBookmark(bookmark: Bookmark, index: Int) = update { s ->
  if (s.bookmarks.any { it.id == bookmark.id }) return@update s
  val restored = if (bookmark.folderId != null && s.folders.none { it.id == bookmark.folderId }) bookmark.copy(folderId = null) else bookmark
  val list = s.bookmarks.toMutableList().apply { add(index.coerceIn(0, size), restored) }
  s.copy(bookmarks = list)
}

/** Undo for "Remove from favorites". */
internal fun BrowserRepository.restorePinned(profileId: String, site: Site, index: Int) = update { s ->
  val current = s.pinnedOf(profileId)
  if (current.any { it.id == site.id }) return@update s
  val list = current.toMutableList().apply { add(index.coerceIn(0, size), site) }
  s.copy(pinned = s.pinned + (profileId to list))
}
