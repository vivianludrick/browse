package com.vivianludrick.browse.data

import java.io.File
import java.nio.file.Files
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test

class StateSlicesTest {
  @Test fun sliceEmitsOnlyWhenItChanges() = runTest {
    val r = BrowserRepository(File(Files.createTempDirectory("slices").toFile(), "s.json"), backgroundScope) { 0L }
    val counts = mutableListOf<Int>()
    backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { r.select { it.visibleTabs.size }.toList(counts) }
    val before = counts.size
    val tab = r.state.value.activeTab!!.id
    r.updateTab(tab) { it.copy(snippet = "changed") } // unrelated change: no emission
    r.updateTab(tab) { it.copy(thumbnailVersion = 42) } // unrelated change: no emission
    assertEquals(before, counts.size)
    r.newTab("https://new.example/") // the slice changes
    assertEquals(before + 1, counts.size)
  }

  @Test fun identitySliceIgnoresOtherMutations() = runTest {
    val r = BrowserRepository(File(Files.createTempDirectory("slices").toFile(), "s.json"), backgroundScope) { 0L }
    val emissions = mutableListOf<Any>()
    backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { r.select(identity = true) { it.history }.toList(emissions) }
    val before = emissions.size
    r.newTab("https://new.example/") // history list reference unchanged
    assertEquals(before, emissions.size)
  }
}
