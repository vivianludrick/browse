package com.vivianludrick.browse.data.downloads

import com.vivianludrick.browse.data.model.Download
import com.vivianludrick.browse.data.model.DownloadStatus

/**
 * Live progress of an active download. Volatile: kept in [DownloadsController.progress], never in
 * BrowserState (docs/ARCHITECTURE.md §3.1), so a poll tick neither recomposes other screens nor
 * rewrites downloads.json.
 */
data class DownloadProgress(
  val bytes: Long,
  /** -1 while unknown. */
  val totalBytes: Long,
  /** Smoothed; 0 when not running. */
  val bytesPerSecond: Long = 0L,
) {
  /** 0..1, or null while the total is unknown. */
  val fraction: Float? get() = if (totalBytes > 0) (bytes.toFloat() / totalBytes).coerceIn(0f, 1f) else null
}

/** One DownloadManager row, as read by a poll. */
internal data class SystemDownload(
  val status: DownloadStatus,
  val bytes: Long,
  val total: Long,
  val fileName: String? = null,
  val mediaType: String? = null,
)

internal class PollResult(
  /** Rows whose persisted fields changed, by Download.id. Empty on a progress-only tick. */
  val rowUpdates: Map<String, Download>,
  /** Progress of every row still active after this poll, by Download.id. */
  val progress: Map<String, DownloadProgress>,
)

/**
 * Pure part of a poll: compares [active] rows with what DownloadManager reports ([found], by
 * system id). Rows change only on status transitions, the total becoming known, a renamed file,
 * a discovered MIME type, and completion (local uri). Byte counts and speed go to the progress map.
 *
 * @param speed smoothed bytes/s for (systemId, bytes, status).
 * @param completedUri / completedMime: looked up only for rows that just completed.
 */
internal fun reconcileDownloads(
  active: List<Download>,
  found: Map<Long, SystemDownload>,
  speed: (systemId: Long, bytes: Long, status: DownloadStatus) -> Long,
  completedUri: (systemId: Long) -> String? = { null },
  completedMime: (systemId: Long) -> String? = { null },
): PollResult {
  val updates = HashMap<String, Download>()
  val progress = HashMap<String, DownloadProgress>()
  for (row in active) {
    val sysId = row.systemId
    val sys = sysId?.let(found::get)
    if (sysId == null || sys == null) {
      // Removed from DownloadManager (e.g. via the system Files app) or never started.
      updates[row.id] = row.copy(status = DownloadStatus.FAILED)
      continue
    }
    val bytes = sys.bytes.coerceAtLeast(0L)
    val total = if (sys.total > 0) sys.total else row.totalBytes
    var updated =
      row.copy(
        status = sys.status,
        totalBytes = total,
        fileName = sys.fileName?.takeIf { it.isNotBlank() } ?: row.fileName,
        mimeType = row.mimeType.ifBlank { sys.mediaType.orEmpty() },
      )
    if (sys.status != row.status) updated = updated.copy(downloadedBytes = bytes) // snapshot on transitions
    when (sys.status) {
      DownloadStatus.COMPLETED -> {
        val size = if (total > 0) total else bytes
        updated =
          updated.copy(
            localUri = completedUri(sysId) ?: row.localUri,
            totalBytes = size,
            downloadedBytes = size,
            mimeType = updated.mimeType.ifBlank { completedMime(sysId).orEmpty() },
          )
        speed(sysId, bytes, sys.status)
      }
      in DownloadsController.ACTIVE -> progress[row.id] = DownloadProgress(bytes, total, speed(sysId, bytes, sys.status))
      else -> speed(sysId, bytes, sys.status)
    }
    if (updated != row) updates[row.id] = updated
  }
  return PollResult(updates, progress)
}

/** Smoothed bytes/second per system id, from the delta between polls. Not thread-safe. */
internal class SpeedTracker {
  private class Sample(val bytes: Long, val time: Long, val speed: Long)

  private val samples = HashMap<Long, Sample>()

  fun speed(sysId: Long, bytes: Long, now: Long, status: DownloadStatus): Long {
    if (status != DownloadStatus.RUNNING) {
      samples.remove(sysId)
      return 0L
    }
    val prev = samples[sysId]
    val speed =
      if (prev == null || now <= prev.time) 0L
      else {
        val instant = ((bytes - prev.bytes).coerceAtLeast(0L) * 1000L) / (now - prev.time)
        if (prev.speed == 0L) instant else (prev.speed * 0.6 + instant * 0.4).toLong()
      }
    samples[sysId] = Sample(bytes, now, speed)
    return speed
  }

  fun remove(sysId: Long) {
    samples.remove(sysId)
  }

  fun clear() = samples.clear()
}
