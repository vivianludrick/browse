package com.vivianludrick.browse.data.downloads

import android.app.DownloadManager
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.webkit.MimeTypeMap
import android.webkit.URLUtil
import android.widget.Toast
import com.vivianludrick.browse.data.BrowserRepository
import com.vivianludrick.browse.data.model.Download
import com.vivianludrick.browse.data.model.DownloadStatus
import com.vivianludrick.browse.engine.DownloadRequest
import com.vivianludrick.browse.util.UrlUtil
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * Bridges android.app.DownloadManager and BrowserRepository.downloads.
 *
 * The browser engine calls [enqueue]; the Downloads screen calls the rest. While any row is
 * PENDING / RUNNING / PAUSED a polling coroutine reads DownloadManager every [POLL_INTERVAL_MS]:
 * byte counts and speed go to [progress] (volatile, in memory), and the repository's rows change
 * only on status transitions, the total becoming known, and completion (docs/ARCHITECTURE.md
 * §3.1). Polling also starts once the repository has loaded, so downloads that were in flight
 * when the process died keep updating after a restart.
 */
class DownloadsController(
  private val context: Context,
  private val repository: BrowserRepository,
  private val scope: CoroutineScope,
  /** Cookie header for [url] in a browsing space's storage (from the engine), used on retry. */
  private val cookieHeader: (url: String, profileId: String) -> String? = { _, _ -> null },
) {
  private val downloadManager: DownloadManager? = context.getSystemService(DownloadManager::class.java)
  private val mainHandler = Handler(Looper.getMainLooper())

  private val lock = Any()
  private var pollJob: Job? = null

  /** Guarded by [lock]. */
  private val speeds = SpeedTracker()

  private val _progress = MutableStateFlow<Map<String, DownloadProgress>>(emptyMap())

  /**
   * Live progress of active downloads by Download.id, updated every poll. Read one entry per row
   * (`progress.map { it[id] }.distinctUntilChanged()`) so a tick recomposes only active rows.
   */
  val progress: StateFlow<Map<String, DownloadProgress>> = _progress.asStateFlow()

  init {
    // Rows in flight when the process died are known only once downloads.json is merged in.
    scope.launch {
      repository.awaitLoaded()
      ensurePolling()
    }
  }

  // ------------------------------------------------------------------ public API

  /**
   * Called from the engine's SessionDelegate.onDownloadRequested. Adds a Download row in
   * [profileId] and starts the system download with the session's cookies / UA / referrer.
   */
  fun enqueue(request: DownloadRequest, profileId: String) {
    val url = request.url
    val contentLength = request.contentLength
    val fileName = URLUtil.guessFileName(url, request.contentDisposition, request.mimeType)
    val mime = resolveMime(fileName, request.mimeType)
    val row =
      Download(
        id = BrowserRepository.newId(),
        profileId = profileId,
        fileName = fileName,
        sourceUrl = url,
        mimeType = mime,
        totalBytes = if (contentLength > 0) contentLength else -1L,
        status = DownloadStatus.PENDING,
        startedAt = repository.now(),
      )
    val systemId = startSystemDownload(url, request.userAgent, request.cookies, request.referrer, fileName, mime)
    if (systemId == null) {
      repository.update { it.copy(downloads = listOf(row.copy(status = DownloadStatus.FAILED)) + it.downloads) }
      toast("Couldn't download $fileName")
      return
    }
    repository.update { it.copy(downloads = listOf(row.copy(status = DownloadStatus.RUNNING, systemId = systemId)) + it.downloads) }
    toast("Downloading $fileName")
    ensurePolling()
  }

  /** Restarts a failed or cancelled download in place (same row, new system download). */
  fun retry(download: Download): Boolean {
    download.systemId?.let { id -> runCatching { downloadManager?.remove(id) } }
    val ua = System.getProperty("http.agent")
    val cookies = runCatching { cookieHeader(download.sourceUrl, download.profileId) }.getOrNull()
    val systemId = startSystemDownload(download.sourceUrl, ua, cookies, null, download.fileName, download.mimeType)
    updateRow(download.id) {
      it.copy(
        status = if (systemId == null) DownloadStatus.FAILED else DownloadStatus.RUNNING,
        systemId = systemId,
        downloadedBytes = 0L,
        localUri = null,
        startedAt = repository.now(),
      )
    }
    if (systemId == null) {
      toast("Couldn't download ${download.fileName}")
      return false
    }
    ensurePolling()
    return true
  }

  /** Opens a completed download with an ACTION_VIEW chooser. Returns false if it can't be opened. */
  fun open(download: Download): Boolean {
    val uri = readableUri(download) ?: return false
    val view =
      Intent(Intent.ACTION_VIEW)
        .setDataAndType(uri, download.mimeType.ifBlank { "*/*" })
        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    return startChooser(view, null)
  }

  fun share(download: Download): Boolean {
    val uri = readableUri(download) ?: return false
    val send =
      Intent(Intent.ACTION_SEND)
        .setType(download.mimeType.ifBlank { "*/*" })
        .putExtra(Intent.EXTRA_STREAM, uri)
        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    return startChooser(send, download.fileName)
  }

  fun cancel(download: Download) {
    download.systemId?.let { id -> runCatching { downloadManager?.remove(id) } }
    synchronized(lock) { download.systemId?.let(speeds::remove) }
    clearProgress(download.id)
    updateRow(download.id) { it.copy(status = DownloadStatus.CANCELLED) }
  }

  /** Removes the row; deletes the file too when [deleteFile] (DownloadManager.remove deletes it). */
  fun delete(download: Download, deleteFile: Boolean) {
    if (deleteFile) download.systemId?.let { id -> runCatching { downloadManager?.remove(id) } }
    clearProgress(download.id)
    repository.update { s -> s.copy(downloads = s.downloads.filter { it.id != download.id }) }
  }

  /** True when [download] is backed by a real file that can be opened or shared. */
  fun hasFile(download: Download): Boolean = readableUri(download) != null

  // ------------------------------------------------------------------- internal

  private fun startSystemDownload(url: String, userAgent: String?, cookies: String?, referrer: String?, fileName: String, mime: String): Long? {
    val dm = downloadManager ?: return null
    return try {
      // DownloadManager only accepts http(s); blob: and data: URLs throw IllegalArgumentException.
      val request = DownloadManager.Request(Uri.parse(url))
      if (!cookies.isNullOrBlank()) request.addRequestHeader("Cookie", cookies)
      if (!referrer.isNullOrBlank() && UrlUtil.isWebUrl(referrer)) request.addRequestHeader("Referer", referrer)
      if (!userAgent.isNullOrBlank()) request.addRequestHeader("User-Agent", userAgent)
      request.setTitle(fileName)
      request.setDescription(UrlUtil.displayHost(url))
      if (mime.isNotBlank()) request.setMimeType(mime)
      request.setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
      request.setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, fileName)
      dm.enqueue(request)
    } catch (e: Exception) {
      Log.w(TAG, "Download failed to start: ${url.take(64)}", e)
      null
    }
  }

  private fun resolveMime(fileName: String, mimeType: String?): String {
    val given = mimeType?.substringBefore(';')?.trim().orEmpty()
    if (given.isNotEmpty() && given != "application/octet-stream") return given
    val ext = fileName.substringAfterLast('.', "").lowercase()
    return MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext) ?: given
  }

  /** content:// uri for a completed, non-sample download whose file still exists. */
  private fun readableUri(download: Download): Uri? {
    if (download.sample || download.status != DownloadStatus.COMPLETED) return null
    val uri =
      download.systemId?.let { id -> runCatching { downloadManager?.getUriForDownloadedFile(id) }.getOrNull() }
        ?: download.localUri?.let(Uri::parse)
        ?: return null
    val exists = runCatching { context.contentResolver.openFileDescriptor(uri, "r")?.use { true } ?: false }.getOrDefault(false)
    return uri.takeIf { exists }
  }

  private fun startChooser(target: Intent, title: String?): Boolean =
    try {
      val chooser = Intent.createChooser(target, title).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION)
      context.startActivity(chooser)
      true
    } catch (e: ActivityNotFoundException) {
      false
    } catch (e: SecurityException) {
      Log.w(TAG, "Could not start chooser", e)
      false
    }

  private fun updateRow(id: String, transform: (Download) -> Download) =
    repository.update { s -> s.copy(downloads = s.downloads.map { if (it.id == id) transform(it) else it }) }

  private fun clearProgress(id: String) = _progress.update { if (id in it) it - id else it }

  private fun toast(text: String) = mainHandler.post { Toast.makeText(context, text, Toast.LENGTH_SHORT).show() }

  private fun activeRows(): List<Download> = repository.state.value.downloads.filter { it.status in ACTIVE }

  private fun ensurePolling() {
    synchronized(lock) {
      if (pollJob != null) return
      if (activeRows().isEmpty()) return
      pollJob = scope.launch { pollLoop() }
    }
  }

  private suspend fun pollLoop() {
    while (scope.isActive) {
      synchronized(lock) {
        // Checked under the lock so an enqueue racing with loop exit always restarts polling.
        if (activeRows().isEmpty()) {
          pollJob = null
          speeds.clear()
          _progress.value = emptyMap()
          return
        }
      }
      runCatching { pollOnce() }.onFailure { Log.w(TAG, "Download poll failed", it) }
      delay(POLL_INTERVAL_MS)
    }
  }

  private fun pollOnce() {
    val dm = downloadManager
    val active = activeRows()
    val ids = active.mapNotNull { it.systemId }
    val found = HashMap<Long, SystemDownload>()
    if (dm != null && ids.isNotEmpty()) {
      dm.query(DownloadManager.Query().setFilterById(*ids.toLongArray()))?.use { c ->
        val iId = c.getColumnIndexOrThrow(DownloadManager.COLUMN_ID)
        val iStatus = c.getColumnIndexOrThrow(DownloadManager.COLUMN_STATUS)
        val iBytes = c.getColumnIndexOrThrow(DownloadManager.COLUMN_BYTES_DOWNLOADED_SO_FAR)
        val iTotal = c.getColumnIndexOrThrow(DownloadManager.COLUMN_TOTAL_SIZE_BYTES)
        val iLocal = c.getColumnIndex(DownloadManager.COLUMN_LOCAL_URI)
        val iMedia = c.getColumnIndex(DownloadManager.COLUMN_MEDIA_TYPE)
        while (c.moveToNext()) {
          val local = if (iLocal >= 0) c.getString(iLocal) else null
          found[c.getLong(iId)] =
            SystemDownload(
              status =
                when (c.getInt(iStatus)) {
                  DownloadManager.STATUS_PENDING -> DownloadStatus.PENDING
                  DownloadManager.STATUS_RUNNING -> DownloadStatus.RUNNING
                  DownloadManager.STATUS_PAUSED -> DownloadStatus.PAUSED
                  DownloadManager.STATUS_SUCCESSFUL -> DownloadStatus.COMPLETED
                  else -> DownloadStatus.FAILED
                },
              bytes = c.getLong(iBytes),
              total = c.getLong(iTotal),
              fileName = local?.let { Uri.parse(it).lastPathSegment },
              mediaType = if (iMedia >= 0) c.getString(iMedia) else null,
            )
        }
      }
    }

    val now = System.currentTimeMillis()
    val result =
      reconcileDownloads(
        active,
        found,
        speed = { sysId, bytes, status -> synchronized(lock) { speeds.speed(sysId, bytes, now, status) } },
        completedUri = { sysId -> runCatching { dm?.getUriForDownloadedFile(sysId) }.getOrNull()?.toString() },
        completedMime = { sysId -> runCatching { dm?.getMimeTypeForDownloadedFile(sysId) }.getOrNull() },
      )
    _progress.value = result.progress
    if (result.rowUpdates.isNotEmpty()) {
      repository.update { s -> s.copy(downloads = s.downloads.map { result.rowUpdates[it.id] ?: it }) }
    }
  }

  companion object {
    private const val TAG = "DownloadsController"
    const val POLL_INTERVAL_MS = 500L
    val ACTIVE = setOf(DownloadStatus.PENDING, DownloadStatus.RUNNING, DownloadStatus.PAUSED)
  }
}
