package com.vivianludrick.browse.data.model

/** [folderId] plus every folder nested inside it. */
fun BrowserState.bookmarkFolderSubtree(folderId: String): Set<String> {
  val children = folders.groupBy { it.parentId }
  val out = LinkedHashSet<String>()
  val stack = ArrayDeque(listOf(folderId))
  while (stack.isNotEmpty()) {
    val id = stack.removeLast()
    if (out.add(id)) children[id]?.forEach { stack.addLast(it.id) }
  }
  return out
}

/** Path from the top level down to [folderId] (inclusive), for the folder bar's breadcrumbs. */
fun BrowserState.bookmarkFolderPath(folderId: String?): List<BookmarkFolder> {
  val byId = folders.associateBy { it.id }
  val path = ArrayList<BookmarkFolder>()
  var f = folderId?.let(byId::get)
  while (f != null && path.none { it.id == f!!.id }) {
    path.add(0, f)
    f = f.parentId?.let(byId::get)
  }
  return path
}

/** Bookmarks anywhere inside [folderId] (for counts and previews). */
fun BrowserState.bookmarksInSubtree(folderId: String): List<Bookmark> {
  val subtree = bookmarkFolderSubtree(folderId)
  return bookmarks.filter { it.folderId in subtree }
}
