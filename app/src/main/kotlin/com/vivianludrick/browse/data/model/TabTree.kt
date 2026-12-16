package com.vivianludrick.browse.data.model

/** One cell in a level of the tabs view: a tab, or a group (folder) shown as a single card. */
sealed interface TabTreeItem {
  val key: String

  data class TabItem(val tab: Tab) : TabTreeItem {
    override val key get() = "tab:${tab.id}"
  }

  /** [tabCount] counts tabs in the whole subtree; [previewTabs] are the first few of them, in order. */
  data class GroupItem(val group: TabGroup, val tabCount: Int, val previewTabs: List<Tab>) : TabTreeItem {
    override val key get() = "group:${group.id}"
  }
}

/** [groupId] plus every group nested inside it. */
fun BrowserState.groupSubtree(groupId: String): Set<String> {
  val children = groups.groupBy { it.parentId }
  val out = LinkedHashSet<String>()
  val stack = ArrayDeque(listOf(groupId))
  while (stack.isNotEmpty()) {
    val id = stack.removeLast()
    if (out.add(id)) children[id]?.forEach { stack.addLast(it.id) }
  }
  return out
}

/** Path from the top level down to [groupId] (inclusive), for breadcrumbs. Empty if unknown. */
fun BrowserState.groupPath(groupId: String?): List<TabGroup> {
  val byId = groups.associateBy { it.id }
  val path = ArrayList<TabGroup>()
  var g = groupId?.let(byId::get)
  while (g != null && path.none { it.id == g!!.id }) {
    path.add(0, g)
    g = g.parentId?.let(byId::get)
  }
  return path
}

/**
 * Items of one level of the visible space's tabs view, in STABLE order: tabs keep the order
 * they were opened in (selecting a tab never moves it). A group sits where its first tab is.
 * [groupId] null = top level.
 */
fun BrowserState.tabLevel(groupId: String?, previewCount: Int = 3): List<TabTreeItem> {
  val byId = groups.associateBy { it.id }
  /** The group directly under [groupId] that contains [tab], or null if [tab] isn't below [groupId]. */
  fun childGroupFor(tab: Tab): TabGroup? {
    var g = tab.groupId?.let(byId::get)
    val seen = HashSet<String>()
    while (g != null && seen.add(g.id)) {
      if (g.parentId == groupId) return g
      g = g.parentId?.let(byId::get)
    }
    return null
  }
  val tabs = visibleTabs
  val subtreeTabs = HashMap<String, MutableList<Tab>>()
  val order = ArrayList<Any>() // Tab or TabGroup, first-appearance order
  for (tab in tabs) {
    if (tab.groupId == groupId) { order += tab; continue }
    val child = childGroupFor(tab) ?: continue
    val list = subtreeTabs.getOrPut(child.id) { order += child; mutableListOf() }
    list += tab
  }
  return order.map {
    when (it) {
      is Tab -> TabTreeItem.TabItem(it)
      is TabGroup -> subtreeTabs.getValue(it.id).let { t -> TabTreeItem.GroupItem(it, t.size, t.take(previewCount)) }
      else -> error("unreachable")
    }
  }
}
