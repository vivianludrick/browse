package com.vivianludrick.browse.ui.tabs

import com.vivianludrick.browse.data.BrowserRepository
import com.vivianludrick.browse.data.model.BrowserState
import com.vivianludrick.browse.data.model.Tab
import com.vivianludrick.browse.data.model.TabGroup
import com.vivianludrick.browse.data.model.TabTreeItem
import com.vivianludrick.browse.data.model.groupPath
import com.vivianludrick.browse.data.model.groupSubtree
import com.vivianludrick.browse.data.model.tabLevel

/**
 * What a close removed, so Undo can put it back without clobbering later changes. [tabOrder] is
 * the tab order before the close, so restored tabs return to their original positions.
 */
internal data class ClosedSnapshot(
  val tabs: List<Tab>,
  val groups: List<TabGroup>,
  val activeTabIds: Map<String, String>,
  val tabOrder: List<String>,
)

/** Runs [close] and records every tab and group it removed. */
private inline fun BrowserRepository.closeForUndo(close: () -> Unit): ClosedSnapshot {
  val before = state.value
  close()
  val after = state.value
  val tabsLeft = after.tabs.mapTo(HashSet()) { it.id }
  val groupsLeft = after.groups.mapTo(HashSet()) { it.id }
  return ClosedSnapshot(
    tabs = before.tabs.filter { it.id !in tabsLeft },
    groups = before.groups.filter { it.id !in groupsLeft },
    activeTabIds = before.activeTabIds,
    tabOrder = before.tabs.map { it.id },
  )
}

/** Closes [tabIds] (dropping folders that become empty) and returns a snapshot for [restore]. */
internal fun BrowserRepository.closeTabsForUndo(tabIds: Set<String>): ClosedSnapshot = closeForUndo { closeTabs(tabIds) }

/** Closes a folder, its subfolders and all their tabs, and returns a snapshot for [restore]. */
internal fun BrowserRepository.closeGroupForUndo(groupId: String): ClosedSnapshot = closeForUndo { closeGroup(groupId) }

/** Undo for the close functions above: re-inserts tabs at their old positions, plus their folders and active-tab slots. */
internal fun BrowserRepository.restore(snapshot: ClosedSnapshot) = update { s ->
  val groupIds = s.groups.mapTo(HashSet()) { it.id }
  val restoredIds = snapshot.tabs.mapTo(HashSet()) { it.id }
  val originalIndex = snapshot.tabOrder.withIndex().associate { (i, id) -> id to i }
  val tabs = s.tabs.toMutableList()
  for (tab in snapshot.tabs.sortedBy { originalIndex[it.id] ?: Int.MAX_VALUE }) {
    if (tabs.any { it.id == tab.id }) continue
    // Insert right after the nearest tab that preceded it before the close and is still open.
    val idx = originalIndex[tab.id] ?: snapshot.tabOrder.size
    var insertAt = 0
    for (j in idx - 1 downTo 0) {
      val pos = tabs.indexOfFirst { it.id == snapshot.tabOrder[j] }
      if (pos >= 0) { insertAt = pos + 1; break }
    }
    tabs.add(insertAt, tab)
  }
  val active = s.activeTabIds.toMutableMap()
  snapshot.activeTabIds.forEach { (key, id) -> if (id in restoredIds) active[key] = id }
  s.copy(tabs = tabs, groups = s.groups + snapshot.groups.filter { it.id !in groupIds }, activeTabIds = active)
}

/** A destination in the "Move to…" picker. [groupId] null = top level. */
internal data class FolderOption(val groupId: String?, val label: String)

/** Every folder of the visible space, depth-first in on-screen order, labelled with its full path. */
internal fun BrowserState.folderTree(): List<TabGroup> {
  val out = ArrayList<TabGroup>()
  fun walk(level: String?) {
    for (item in tabLevel(level, previewCount = 0)) {
      if (item is TabTreeItem.GroupItem && out.none { it.id == item.group.id }) {
        out += item.group
        walk(item.group.id)
      }
    }
  }
  walk(null)
  return out
}

internal fun BrowserState.pathLabel(groupId: String): String = groupPath(groupId).joinToString(" / ") { it.name }

/** Destinations for moving a tab currently in [currentGroupId]: everywhere except where it already is. */
internal fun BrowserState.tabDestinations(currentGroupId: String?): List<FolderOption> = buildList {
  if (currentGroupId != null) add(FolderOption(null, "Top level"))
  folderTree().filter { it.id != currentGroupId }.forEach { add(FolderOption(it.id, pathLabel(it.id))) }
}

/** Destinations for moving [group]: top level or any folder outside its own subtree, except its current parent. */
internal fun BrowserState.groupDestinations(group: TabGroup): List<FolderOption> = buildList {
  val subtree = groupSubtree(group.id)
  if (group.parentId != null) add(FolderOption(null, "Top level"))
  folderTree().filter { it.id !in subtree && it.id != group.parentId }.forEach { add(FolderOption(it.id, pathLabel(it.id))) }
}
