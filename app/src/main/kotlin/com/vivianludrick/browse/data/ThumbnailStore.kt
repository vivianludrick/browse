package com.vivianludrick.browse.data

import android.graphics.Bitmap
import java.io.File
import java.util.concurrent.ConcurrentHashMap

/**
 * Page screenshots for tab / group / folder cards. Written by the browser engine when the user
 * leaves a page; read by any card. Bump Tab.thumbnailVersion after [save] so images refresh.
 */
class ThumbnailStore(private val dir: File) {
  fun file(tabId: String): File = File(dir, "$tabId.webp")

  fun exists(tabId: String): Boolean = file(tabId).exists()

  /** Last disk check per tab, tagged with the thumbnailVersion it was made for. */
  private val known = ConcurrentHashMap<String, Pair<Long, File?>>()

  /** Cached result of [existing] for ([tabId], [version]), or null if unknown (no I/O). */
  fun knownExisting(tabId: String, version: Long): Pair<Long, File?>? = known[tabId]?.takeIf { it.first == version }

  /** The thumbnail file if it exists. Touches the disk: call it off Main. */
  fun existing(tabId: String, version: Long): File? {
    knownExisting(tabId, version)?.let { return it.second }
    val f = file(tabId).takeIf { it.exists() }
    known[tabId] = version to f
    return f
  }

  @Suppress("DEPRECATION")
  fun save(tabId: String, bitmap: Bitmap) {
    dir.mkdirs()
    val tmp = File(dir, "$tabId.tmp")
    tmp.outputStream().use { bitmap.compress(Bitmap.CompressFormat.WEBP, 70, it) }
    tmp.renameTo(file(tabId))
    known.remove(tabId)
  }

  fun delete(tabId: String) {
    file(tabId).delete()
    known.remove(tabId)
  }

  /** Remove thumbnails for tabs that no longer exist. */
  fun retainOnly(tabIds: Set<String>) {
    dir.listFiles()?.forEach { f -> if (f.nameWithoutExtension !in tabIds) f.delete() }
    known.keys.retainAll(tabIds)
  }
}
