package com.vivianludrick.browse.data.downloads

import com.vivianludrick.browse.data.model.Download
import com.vivianludrick.browse.data.model.DownloadStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Poll ticks update the volatile progress map; persisted rows change only on transitions. */
class DownloadReconcileTest {
  private val row =
    Download("d1", "p", "a.bin", "https://x.example/a.bin", "application/octet-stream", totalBytes = 1000, status = DownloadStatus.RUNNING, systemId = 7)

  private fun poll(sys: SystemDownload, r: Download = row) =
    reconcileDownloads(listOf(r), mapOf(7L to sys), speed = { _, _, _ -> 42L }, completedUri = { "content://done/$it" })

  @Test fun progressTickDoesNotTouchRows() {
    val result = poll(SystemDownload(DownloadStatus.RUNNING, bytes = 400, total = 1000))
    assertTrue(result.rowUpdates.isEmpty())
    assertEquals(DownloadProgress(400, 1000, 42), result.progress["d1"])
    assertEquals(0.4f, result.progress.getValue("d1").fraction!!, 0.001f)
  }

  @Test fun totalBecomingKnownUpdatesTheRow() {
    val result = poll(SystemDownload(DownloadStatus.RUNNING, bytes = 10, total = 5000), row.copy(totalBytes = -1))
    assertEquals(5000L, result.rowUpdates.getValue("d1").totalBytes)
    assertEquals(0L, result.rowUpdates.getValue("d1").downloadedBytes)
  }

  @Test fun completionUpdatesRowAndDropsProgress() {
    val result = poll(SystemDownload(DownloadStatus.COMPLETED, bytes = 1000, total = 1000))
    val done = result.rowUpdates.getValue("d1")
    assertEquals(DownloadStatus.COMPLETED, done.status)
    assertEquals("content://done/7", done.localUri)
    assertEquals(1000L, done.downloadedBytes)
    assertTrue(result.progress.isEmpty())
  }

  @Test fun pauseSnapshotsBytesAndKeepsProgress() {
    val result = poll(SystemDownload(DownloadStatus.PAUSED, bytes = 300, total = 1000))
    assertEquals(DownloadStatus.PAUSED, result.rowUpdates.getValue("d1").status)
    assertEquals(300L, result.rowUpdates.getValue("d1").downloadedBytes)
    assertEquals(300L, result.progress.getValue("d1").bytes)
  }

  @Test fun missingSystemRowFails() {
    val result = reconcileDownloads(listOf(row), emptyMap(), speed = { _, _, _ -> 0L })
    assertEquals(DownloadStatus.FAILED, result.rowUpdates.getValue("d1").status)
  }

  @Test fun speedTrackerSmoothsAndResets() {
    val t = SpeedTracker()
    assertEquals(0L, t.speed(1, 0, 1000, DownloadStatus.RUNNING))
    assertEquals(1000L, t.speed(1, 1000, 2000, DownloadStatus.RUNNING))
    assertEquals(0L, t.speed(1, 1000, 3000, DownloadStatus.PAUSED))
  }
}
