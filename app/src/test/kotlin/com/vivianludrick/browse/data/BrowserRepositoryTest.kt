package com.vivianludrick.browse.data

import com.vivianludrick.browse.data.SeedData.PERSONAL
import com.vivianludrick.browse.data.SeedData.WORK
import com.vivianludrick.browse.data.model.BrowserState
import com.vivianludrick.browse.data.model.Tab
import com.vivianludrick.browse.data.persistence.CoreFile
import java.io.File
import java.nio.file.Files
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BrowserRepositoryTest {
  private val dir = Files.createTempDirectory("browse").toFile()
  private val file = File(dir, "state.json")
  private var clock = 1_800_000_000_000L

  /** backgroundScope work isn't run by advanceUntilIdle; advance past the save debounce instead. */
  private fun TestScope.flushPersistence() {
    advanceTimeBy(BrowserRepository.MAX_PERSIST_DEBOUNCE_MS + 1)
    runCurrent()
  }

  private fun TestScope.repo() = BrowserRepository(file, backgroundScope) { clock++ }

  @Test fun seedsBothProfilesWithAnActiveTab() = runTest {
    val s = repo().state.value
    assertEquals(listOf("Personal", "Work"), s.profiles.map { it.name })
    assertEquals(PERSONAL, s.activeProfileId)
    assertTrue(s.activeTab != null && s.activeTab!!.profileId == PERSONAL)
  }

  @Test fun profilesKeepSeparateTabsAndActiveTab() = runTest {
    val r = repo()
    val personalActive = r.state.value.activeTab!!.id
    r.switchProfile(WORK)
    val s = r.state.value
    assertTrue(s.visibleTabs.all { it.profileId == WORK })
    assertNotEquals(personalActive, s.activeTab!!.id)
    r.switchProfile(PERSONAL)
    assertEquals(personalActive, r.state.value.activeTab!!.id)
  }

  @Test fun incognitoIsSeparateAndNotRecordedOrPersisted() = runTest {
    val r = repo()
    val historyBefore = r.state.value.history.size
    r.setIncognito(true)
    assertTrue(r.state.value.visibleTabs.isEmpty())
    val id = r.newTab("https://secret.example/")
    r.onPageVisited(id, "https://secret.example/", "Secret")
    r.addRecentSearch("secret query")
    val s = r.state.value
    assertTrue(s.tabs.first { it.id == id }.incognito)
    assertEquals(historyBefore, s.history.size)
    assertFalse(s.recentSearches.values.flatten().contains("secret query"))

    flushPersistence()
    val onDisk = Json { ignoreUnknownKeys = true }.decodeFromString<CoreFile>(File(dir, "core.json").readText())
    assertTrue(onDisk.tabs.none { it.incognito })
    assertFalse(onDisk.activeTabIds.containsKey(BrowserState.INCOGNITO_KEY))
    assertFalse(File(dir, "history.json").readText().contains("secret"))
  }

  @Test fun aTabExistsOnlyOnceSomethingIsOpened() = runTest {
    val r = repo()
    val before = r.state.value.tabs.size
    val folderTab = r.newTab("https://a.example/")
    val folder = r.createGroup("F", listOf(folderTab))
    val id = r.openNewTab("compose lazy grid", groupId = folder)
    val s = r.state.value
    assertEquals(before + 2, s.tabs.size)
    val tab = s.tabs.first { it.id == id }
    assertTrue(tab.url!!.contains("compose+lazy+grid"))
    assertEquals(folder, tab.groupId)
    assertEquals(id, s.activeTab!!.id)
    assertEquals("compose lazy grid", s.recentSearches[PERSONAL]!!.first())
  }

  @Test fun incognitoStartsWithoutATabUntilAPageIsOpened() = runTest {
    val r = repo()
    r.setIncognito(true)
    assertNull(r.state.value.activeTab) // the new-tab home, not an empty tab
    val id = r.openNewTab("example.com")
    val tab = r.state.value.tabs.first { it.id == id }
    assertTrue(tab.incognito)
    assertEquals("https://example.com", tab.url)
  }

  @Test fun switchingProfileShowsThatSpacesTab() = runTest {
    val r = repo()
    r.switchProfile(WORK)
    assertEquals(WORK, r.state.value.activeTab!!.profileId)
  }

  @Test fun emptyTabsFromOldDataAreDroppedOnLoad() = runTest {
    val r = repo()
    r.update { s -> s.copy(tabs = s.tabs + Tab(id = "legacy-blank", profileId = PERSONAL, url = null)) }
    r.flush()
    val reloaded = BrowserRepository(file, backgroundScope) { clock++ }
    assertTrue(reloaded.state.value.tabs.none { it.id == "legacy-blank" })
  }

  @Test fun closingActiveTabFallsBackToMostRecent() = runTest {
    val r = repo()
    val a = r.newTab("https://a.example/")
    val b = r.newTab("https://b.example/")
    assertEquals(b, r.state.value.activeTab!!.id)
    r.closeTab(b)
    assertEquals(a, r.state.value.activeTab!!.id)
  }

  @Test fun closingLastTabInGroupDropsGroup() = runTest {
    val r = repo()
    val t = r.newTab("https://a.example/")
    val g = r.createGroup("G", listOf(t))
    assertTrue(r.state.value.groups.any { it.id == g })
    r.closeTab(t)
    assertTrue(r.state.value.groups.none { it.id == g })
  }

  @Test fun historyDedupesConsecutiveVisits() = runTest {
    val r = repo()
    val t = r.newTab("https://start.example/")
    val before = r.state.value.history.size
    r.onPageVisited(t, "https://x.example/", "")
    r.onPageVisited(t, "https://x.example/", "X title")
    val h = r.state.value.history
    assertEquals(before + 1, h.size)
    assertEquals("X title", h.first().title)
  }

  @Test fun navigateActiveTabRecordsSearchesOnly() = runTest {
    val r = repo()
    r.navigateActiveTab("compose lazy grid")
    r.navigateActiveTab("example.com")
    val recents = r.state.value.recentSearches[PERSONAL].orEmpty()
    assertEquals("compose lazy grid", recents.first())
    assertFalse(recents.contains("example.com"))
    assertEquals("https://example.com", r.state.value.activeTab!!.url)
  }

  @Test fun aiNavigationUsesAiEngineAndRecordsQuery() = runTest {
    val r = repo()
    r.navigateActiveTab("explain qubits", ai = true)
    assertEquals("https://chatgpt.com/?q=explain+qubits", r.state.value.activeTab!!.url)
    assertEquals("explain qubits", r.state.value.recentSearches[PERSONAL]!!.first())
    r.updateSettings { it.copy(aiSearchUrlTemplate = "https://www.perplexity.ai/search?q=%s") }
    r.navigateActiveTab("rust vs kotlin", ai = true)
    assertEquals("https://www.perplexity.ai/search?q=rust+vs+kotlin", r.state.value.activeTab!!.url)
  }

  @Test fun deleteProfileRemovesItsDataButNotTheLastOne() = runTest {
    val r = repo()
    r.deleteProfile(WORK)
    val s = r.state.value
    assertEquals(listOf(PERSONAL), s.profiles.map { it.id })
    assertTrue(s.tabs.none { it.profileId == WORK })
    assertNull(s.pinned[WORK])
    r.deleteProfile(PERSONAL)
    assertEquals(1, r.state.value.profiles.size)
  }

  @Test fun newProfilesGetDistinctGradients() = runTest {
    val r = repo()
    r.deleteProfile(WORK) // frees preset 1
    val a = r.addProfile("A")
    val b = r.addProfile("B")
    val byId = r.state.value.profiles.associateBy { it.id }
    assertEquals(1, byId.getValue(a).gradientIndex)
    assertEquals(2, byId.getValue(b).gradientIndex)
  }

  @Test fun nestedBookmarkFolders() = runTest {
    val r = repo()
    val outer = r.createFolder(PERSONAL, "Outer")
    val inner = r.createFolder(PERSONAL, "Inner", parentId = outer)
    r.addBookmark(PERSONAL, "x", "https://x.example/", inner)
    r.moveFolder(outer, inner) // cycle: ignored
    assertNull(r.state.value.folders.first { it.id == outer }.parentId)
    r.deleteFolder(outer) // recursive
    val s = r.state.value
    assertTrue(s.folders.none { it.id == outer || it.id == inner })
    assertTrue(s.bookmarks.none { it.url == "https://x.example/" })
  }

  @Test fun toggleBookmark() = runTest {
    val r = repo()
    val url = "https://new.example/"
    r.toggleBookmark(PERSONAL, url, "New")
    assertTrue(r.isBookmarked(PERSONAL, url))
    assertFalse(r.isBookmarked(WORK, url))
    r.toggleBookmark(PERSONAL, url, "New")
    assertFalse(r.isBookmarked(PERSONAL, url))
  }

  @Test fun changeBeforeCollectorStartsIsStillPersisted() = runTest {
    val r = repo()
    r.addProfile("Early") // before backgroundScope has run the collector
    flushPersistence()
    assertTrue(File(dir, "core.json").readText().contains("Early"))
  }

  @Test fun stateSurvivesReload() = runTest {
    val r = repo()
    r.addProfile("Side project")
    flushPersistence()
    val reloaded = BrowserRepository(file, backgroundScope) { clock++ }
    assertTrue(reloaded.state.value.profiles.any { it.name == "Side project" })
  }
}
