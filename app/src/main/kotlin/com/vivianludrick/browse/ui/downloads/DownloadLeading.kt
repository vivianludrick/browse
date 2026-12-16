package com.vivianludrick.browse.ui.downloads

import android.content.Context
import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.util.LruCache
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Android
import androidx.compose.material.icons.outlined.AudioFile
import androidx.compose.material.icons.outlined.Code
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.FolderZip
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.automirrored.outlined.InsertDriveFile
import androidx.compose.material.icons.outlined.PictureAsPdf
import androidx.compose.material.icons.outlined.VideoFile
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import coil3.compose.AsyncImage
import com.vivianludrick.browse.data.downloads.FileKind
import com.vivianludrick.browse.data.downloads.kind
import com.vivianludrick.browse.data.model.Download
import com.vivianludrick.browse.data.model.DownloadStatus
import com.vivianludrick.browse.ui.theme.BrowseTheme
import com.vivianludrick.browse.ui.theme.BrowseTokens
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * 52 dp leading slot (DESIGN.md §9.5): a real thumbnail for completed images and videos
 * (with a play glyph on video), otherwise an `iconTile` with a file-type icon.
 */
@Composable
internal fun DownloadLeading(download: Download, modifier: Modifier = Modifier) {
  val kind = download.kind
  val uri = download.localUri?.takeIf { download.status == DownloadStatus.COMPLETED && !download.sample }
  val box = modifier.size(BrowseTokens.Size.downloadLeading).clip(BrowseTokens.Shape.sm).background(BrowseTheme.colors.iconTile)

  when {
    kind == FileKind.IMAGE && uri != null -> {
      var failed by remember(uri) { mutableStateOf(false) }
      Box(box, contentAlignment = Alignment.Center) {
        if (failed) {
          FileIcon(kind)
        } else {
          AsyncImage(
            model = uri,
            contentDescription = null,
            contentScale = ContentScale.Crop,
            onError = { failed = true },
            modifier = Modifier.fillMaxSize(),
          )
        }
      }
    }
    kind == FileKind.VIDEO && uri != null -> {
      val context = LocalContext.current
      val frame by produceState(VideoFrames.cached(uri), uri) {
        if (value == null) value = withContext(Dispatchers.IO) { VideoFrames.load(context, uri) }
      }
      Box(box, contentAlignment = Alignment.Center) {
        val bitmap = frame
        if (bitmap == null) {
          FileIcon(kind)
        } else {
          Image(bitmap, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
          PlayGlyph()
        }
      }
    }
    else -> Box(box, contentAlignment = Alignment.Center) { FileIcon(kind) }
  }
}

@Composable
private fun FileIcon(kind: FileKind) {
  Icon(kind.icon, contentDescription = null, Modifier.size(BrowseTokens.Size.icon), tint = BrowseTheme.colors.textPrimary)
}

@Composable
private fun PlayGlyph() {
  Box(
    Modifier.size(BrowseTokens.Size.icon)
      .clip(BrowseTokens.Shape.circle)
      .background(MaterialTheme.colorScheme.scrim.copy(alpha = BrowseTokens.Elevation.playScrimAlpha)),
    contentAlignment = Alignment.Center,
  ) {
    Icon(Icons.Rounded.PlayArrow, contentDescription = null, Modifier.size(BrowseTokens.Size.iconXs), tint = BrowseTheme.colors.card)
  }
}

private val FileKind.icon: ImageVector
  get() =
    when (this) {
      FileKind.IMAGE -> Icons.Outlined.Image
      FileKind.VIDEO -> Icons.Outlined.VideoFile
      FileKind.AUDIO -> Icons.Outlined.AudioFile
      FileKind.PDF -> Icons.Outlined.PictureAsPdf
      FileKind.DOCUMENT -> Icons.Outlined.Description
      FileKind.CODE -> Icons.Outlined.Code
      FileKind.ARCHIVE -> Icons.Outlined.FolderZip
      FileKind.APK -> Icons.Outlined.Android
      FileKind.OTHER -> Icons.AutoMirrored.Outlined.InsertDriveFile
    }

/** First-frame thumbnails for downloaded videos, kept small and cached per uri. */
private object VideoFrames {
  private const val TARGET_PX = 160
  private val cache = LruCache<String, ImageBitmap>(24)
  private val misses = HashSet<String>()

  fun cached(uri: String): ImageBitmap? = cache.get(uri)

  fun load(context: Context, uri: String): ImageBitmap? {
    cache.get(uri)?.let { return it }
    if (synchronized(misses) { uri in misses }) return null
    val retriever = MediaMetadataRetriever()
    val bitmap =
      runCatching {
          retriever.setDataSource(context, Uri.parse(uri))
          if (Build.VERSION.SDK_INT >= 27) {
            retriever.getScaledFrameAtTime(0, MediaMetadataRetriever.OPTION_CLOSEST_SYNC, TARGET_PX, TARGET_PX)
          } else {
            retriever.getFrameAtTime(0)?.let(::scaleDown)
          }
        }
        .getOrNull()
    runCatching { retriever.release() }
    if (bitmap == null) {
      synchronized(misses) { misses += uri }
      return null
    }
    return bitmap.asImageBitmap().also { cache.put(uri, it) }
  }

  private fun scaleDown(src: Bitmap): Bitmap {
    val scale = TARGET_PX.toFloat() / maxOf(src.width, src.height)
    if (scale >= 1f) return src
    return Bitmap.createScaledBitmap(src, (src.width * scale).toInt().coerceAtLeast(1), (src.height * scale).toInt().coerceAtLeast(1), true)
  }
}
