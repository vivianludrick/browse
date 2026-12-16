package com.vivianludrick.browse.data

import android.graphics.Bitmap
import com.vivianludrick.browse.util.UrlUtil
import java.io.File
import java.util.concurrent.ConcurrentHashMap

/**
 * Favicons captured from WebChromeClient.onReceivedIcon, keyed by display host. SiteIcon reads
 * these first and only falls back to the network (the site's own /apple-touch-icon.png) or a
 * letter tile, so browsing domains are never sent to a third-party favicon service.
 */
class FaviconStore(private val dir: File) {
  /** Where SiteIcon loads a host's icon from, in fallback order. */
  enum class Source { CACHED, TOUCH_ICON, FAVICON_ICO, NONE }

  /**
   * Process-wide resolved source per host key: the disk check runs once per host, and network
   * failures are remembered so the 404 chain isn't retried for every row and scroll.
   */
  private val sources = ConcurrentHashMap<String, Source>()

  /** File-name-safe host key ("wikipedia.org"). */
  fun key(url: String): String = UrlUtil.displayHost(url).replace(UNSAFE, "_")

  fun file(url: String): File = File(dir, key(url) + ".png")

  /** The already-resolved source for [key], or null if [resolve] hasn't run yet (no I/O). */
  fun knownSource(key: String): Source? = sources[key]

  /** Resolves (and caches) the source for [url]. Touches the disk: call it off Main. */
  fun resolve(url: String, key: String = key(url)): Source =
    sources[key] ?: run {
      val f = File(dir, "$key.png")
      val resolved =
        when {
          f.exists() -> Source.CACHED
          UrlUtil.isWebUrl(url) -> Source.TOUCH_ICON
          else -> Source.NONE
        }
      sources.putIfAbsent(key, resolved) ?: resolved
    }

  /** [failed] couldn't be loaded for [key]: move every future lookup to the next fallback. */
  fun markFailed(key: String, failed: Source): Source {
    val next = Source.entries.getOrElse(failed.ordinal + 1) { Source.NONE }
    return sources.merge(key, next) { old, new -> if (old.ordinal >= new.ordinal) old else new } ?: next
  }

  fun save(url: String, bitmap: Bitmap) {
    if (!UrlUtil.isWebUrl(url)) return
    val k = key(url)
    val target = File(dir, "$k.png")
    // Keep the largest icon we've seen for a host.
    if (target.exists() && target.length() > 0 && bitmap.width < 64) return
    dir.mkdirs()
    val tmp = File(dir, target.name + ".tmp")
    tmp.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    if (tmp.renameTo(target)) sources[k] = Source.CACHED
  }

  private companion object {
    val UNSAFE = Regex("[^a-z0-9.-]")
  }
}
