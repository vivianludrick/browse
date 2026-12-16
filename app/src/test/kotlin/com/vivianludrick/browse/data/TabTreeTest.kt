package com.vivianludrick.browse.data

import com.vivianludrick.browse.data.model.BrowserState
import com.vivianludrick.browse.data.model.Profile
import com.vivianludrick.browse.data.model.Tab
import com.vivianludrick.browse.data.model.TabGroup
import com.vivianludrick.browse.data.model.TabTreeItem.GroupItem
import com.vivianludrick.browse.data.model.TabTreeItem.TabItem
import com.vivianludrick.browse.data.model.groupPath
import com.vivianludrick.browse.data.model.tabLevel
import java.io.File
import java.nio.file.Files
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TabTreeTest {
  private fun tab(id: String, group: String? = null, accessed: Long = 0) = Tab(id, "p", "https://$id.example/", groupId = group, lastAccessed = accessed)

  private fun state(tabs: List<Tab>, groups: List<TabGroup>) =
    BrowserState(profiles = listOf(Profile("p", "P", 0)), activeProfileId = "p", tabs = tabs, groups = groups)

  private val groups =
    listOf(TabGroup("research", "p", "Research"), TabGroup("papers", "p", "Papers", parentId = "research"))

  @Test fun orderIsOpenOrderNotRecency() {
    // b was used most recently but must not jump ahead of a.
    val s = state(listOf(tab("a", accessed = 1), tab("b", accessed = 99), tab("c", accessed = 5)), emptyList())
    assertEquals(listOf("tab:a", "tab:b", "tab:c"), s.tabLevel(null).map { it.key })
  }

  @Test fun groupSitsAtItsFirstTabAndCountsWholeSubtree() {
    val s = state(listOf(tab("a"), tab("r1", "research"), tab("b"), tab("p1", "papers"), tab("r2", "research")), groups)
    val top = s.tabLevel(null)
    assertEquals(listOf("tab:a", "group:research", "tab:b"), top.map { it.key })
    assertEquals(3, (top[1] as GroupItem).tabCount)
  }

  @Test fun openingAFolderShowsItsTabsAndSubfolders() {
    val s = state(listOf(tab("r1", "research"), tab("p1", "papers"), tab("r2", "research")), groups)
    assertEquals(listOf("tab:r1", "group:papers", "tab:r2"), s.tabLevel("research").map { it.key })
    assertEquals(listOf("tab:p1"), s.tabLevel("papers").map { it.key })
    assertEquals(listOf("Research", "Papers"), s.groupPath("papers").map { it.name })
  }

  @Test fun repositoryNestingRules() = runTest {
    val dir = Files.createTempDirectory("tree").toFile()
    val r = BrowserRepository(File(dir, "s.json"), backgroundScope) { 0L }
    val t1 = r.newTab("https://one.example/")
    val t2 = r.newTab("https://two.example/")
    val outer = r.createGroup("Outer", listOf(t1))
    val inner = r.createGroup("Inner", listOf(t2), parentId = outer)
    // Cycle is rejected.
    r.moveGroup(outer, inner)
    assertEquals(null, r.state.value.groups.first { it.id == outer }.parentId)
    // A folder whose only content is a non-empty subfolder survives.
    r.moveTabToGroup(t1, null)
    assertTrue(r.state.value.groups.any { it.id == outer })
    // Closing the outer folder closes everything inside.
    r.closeGroup(outer)
    val s = r.state.value
    assertTrue(s.groups.none { it.id == outer || it.id == inner })
    assertTrue(s.tabs.none { it.id == t2 })
    assertTrue(s.tabs.any { it.id == t1 })
  }
}
