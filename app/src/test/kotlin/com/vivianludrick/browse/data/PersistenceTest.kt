package com.vivianludrick.browse.data

import com.vivianludrick.browse.data.SeedData.PERSONAL
import com.vivianludrick.browse.data.SeedData.WORK
import com.vivianludrick.browse.data.model.BrowserState
import com.vivianludrick.browse.data.model.HistoryEntry
import com.vivianludrick.browse.data.model.Profile
import java.io.File
import java.nio.file.Files
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

/** Split persistence, async load + merge, and legacy migration (docs/ARCHITECTURE.md §3.2). */
class PersistenceTest {
  private val dir = Files.createTempDirectory("persist").toFile()
  private val legacy = File(dir, "browser_state.json")
  private var clock = 1_800_000_000_000L

  private fun f(name: String) = File(dir, name)

  private fun TestScope.flush() {
    advanceTimeBy(BrowserRepository.MAX_PERSIST_DEBOUNCE_MS + 1)
    runCurrent()
  }

  private fun TestScope.repo() = BrowserRepository(legacy, backgroundScope) { clock++ }

  /** A repository whose files are all on disk, then a fresh instance reading them (not yet merged). */
  private fun TestScope.persistedThenReopened(prepare: BrowserRepository.() -> Unit = {}): BrowserRepository {
    repo().apply(prepare)
    flush()
    return repo()
  }

  @Test fun freshInstallSeedsAndWritesEverySlice() = runTest {
    val r = repo()
    assertTrue(r.loaded.value)
    assertTrue(r.state.value.history.isNotEmpty())
    flush()
    listOf("core.json", "history.json", "bookmarks.json", "downloads.json").forEach { assertTrue(it, f(it).exists()) }
    assertFalse(legacy.exists())
  }

  @Test fun tabChangeDoesNotRewriteHistoryOrBookmarks() = runTest {
    val r = repo()
    flush()
    listOf("history.json", "bookmarks.json", "downloads.json").forEach { f(it).delete() }
    r.newTab("https://tab-only.example/")
    flush()
    assertTrue(f("core.json").readText().contains("tab-only.example"))
    assertFalse(f("history.json").exists())
    assertFalse(f("bookmarks.json").exists())
    assertFalse(f("downloads.json").exists())
  }

  @Test fun visitDoesNotRewriteBookmarks() = runTest {
    val r = repo()
    flush()
    f("bookmarks.json").delete()
    f("downloads.json").delete()
    r.onPageVisited(r.state.value.activeTab!!.id, "https://visited.example/", "Visited")
    flush()
    assertTrue(f("history.json").readText().contains("visited.example"))
    assertFalse(f("bookmarks.json").exists())
    assertFalse(f("downloads.json").exists())
  }

  @Test fun titleUpdateTouchesOnlyTheNewestEntry() = runTest {
    val r = repo()
    val tab = r.state.value.activeTab!!.id
    r.onPageVisited(tab, "https://t.example/", "")
    val before = r.state.value.history
    r.onPageVisited(tab, "https://t.example/", "Real title")
    val after = r.state.value.history
    assertEquals(before.size, after.size)
    assertEquals("Real title", after[0].title)
    assertEquals(before[0].id, after[0].id)
    for (i in 1 until after.size) assertSame(before[i], after[i])
  }

  @Test fun historyIsCappedOnNewVisits() = runTest {
    val r = repo()
    r.update { s ->
      s.copy(history = List(BrowserRepository.MAX_HISTORY) { HistoryEntry("h$it", PERSONAL, "https://h$it.example/", "h", 0L) })
    }
    r.onPageVisited(r.state.value.activeTab!!.id, "https://newest.example/", "N")
    val h = r.state.value.history
    assertEquals(BrowserRepository.MAX_HISTORY, h.size)
    assertEquals("https://newest.example/", h.first().url)
  }

  @Test fun reopenLoadsCoreSynchronouslyAndTheRestAsync() = runTest {
    val r = persistedThenReopened { addProfile("Synced") }
    assertTrue(r.state.value.profiles.any { it.name == "Synced" })
    assertFalse(r.loaded.value)
    assertTrue(r.state.value.history.isEmpty())
    runCurrent()
    assertTrue(r.loaded.value)
    assertTrue(r.state.value.history.isNotEmpty())
    assertTrue(r.state.value.bookmarks.isNotEmpty())
    assertTrue(r.state.value.downloads.isNotEmpty())
  }

  @Test fun loadWithoutChangesRewritesNothing() = runTest {
    val r = persistedThenReopened()
    runCurrent()
    listOf("core.json", "history.json", "bookmarks.json", "downloads.json").forEach { f(it).delete() }
    flush()
    assertTrue(r.loaded.value)
    listOf("core.json", "history.json", "bookmarks.json", "downloads.json").forEach { assertFalse(it, f(it).exists()) }
  }

  @Test fun mutationsBeforeTheMergeAreKept() = runTest {
    val r = persistedThenReopened { onPageVisited(state.value.activeTab!!.id, "https://old.example/", "Old") }
    runCurrent()
    val loadedHistory = r.state.value.history.size
    val r2 = repo()
    r2.onPageVisited(r2.state.value.activeTab!!.id, "https://new.example/", "New")
    r2.addBookmark(PERSONAL, "Early", "https://early.example/", null)
    runCurrent()
    val s = r2.state.value
    assertTrue(r2.loaded.value)
    assertEquals("https://new.example/", s.history.first().url)
    assertEquals(loadedHistory + 1, s.history.size)
    assertTrue(s.history.any { it.url == "https://old.example/" })
    assertTrue(s.bookmarks.any { it.url == "https://early.example/" })
    assertTrue(s.bookmarks.size > 1)

    flush()
    val r3 = repo()
    runCurrent()
    assertTrue(r3.state.value.history.any { it.url == "https://new.example/" })
    assertTrue(r3.state.value.history.any { it.url == "https://old.example/" })
    assertTrue(r3.state.value.bookmarks.any { it.url == "https://early.example/" })
  }

  @Test fun deletedProfileDataIsNotMergedBackIn() = runTest {
    val r = persistedThenReopened()
    r.deleteProfile(WORK)
    runCurrent()
    val s = r.state.value
    assertTrue(s.history.isNotEmpty())
    assertTrue(s.history.none { it.profileId == WORK })
    assertTrue(s.bookmarks.none { it.profileId == WORK })
  }

  @Test fun seedAppliesOnlyToAFreshInstall() = runTest {
    repo().clearHistory(PERSONAL)
    flush()
    f("history.json").delete() // core exists: not fresh, so no seeded history comes back
    val r = repo()
    runCurrent()
    assertTrue(r.state.value.history.isEmpty())
  }

  @Test fun legacyStateIsMigratedOnceThenDeleted() = runTest {
    val old =
      SeedData.create(clock).let { s ->
        s.copy(
          profiles = s.profiles + Profile("legacy", "Legacy", 2),
          history = listOf(HistoryEntry("lh", PERSONAL, "https://legacy.example/", "L", clock)) + s.history,
        )
      }
    legacy.writeText(Json.encodeToString(BrowserState.serializer(), old))
    val r = repo()
    assertTrue(r.loaded.value) // everything came from the legacy file, synchronously
    assertTrue(r.state.value.profiles.any { it.name == "Legacy" })
    assertEquals("https://legacy.example/", r.state.value.history.first().url)
    assertFalse(legacy.exists())
    assertTrue(f("core.json").readText().contains("Legacy"))
    assertTrue(f("history.json").readText().contains("legacy.example"))

    val reopened = repo()
    runCurrent()
    assertTrue(reopened.state.value.profiles.any { it.name == "Legacy" })
    assertEquals("https://legacy.example/", reopened.state.value.history.first().url)
  }
}
