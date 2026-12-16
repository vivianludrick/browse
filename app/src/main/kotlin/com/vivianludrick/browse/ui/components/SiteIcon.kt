package com.vivianludrick.browse.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.graphics.luminance
import com.vivianludrick.browse.ui.theme.BrowseTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import coil3.compose.AsyncImage
import com.vivianludrick.browse.appContainer
import com.vivianludrick.browse.data.FaviconStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import com.vivianludrick.browse.util.UrlUtil

/**
 * Favicon for [url] at [size]. Order: favicon captured while browsing → the site's own
 * /apple-touch-icon.png → /favicon.ico → letter tile. Never uses third-party favicon services.
 */
@Composable
fun SiteIcon(url: String, size: Dp, modifier: Modifier = Modifier, label: String? = null) {
  val store = appContainer().favicons
  val host = remember(url) { UrlUtil.host(url) }
  val key = remember(url) { store.key(url) }
  // Resolved once per host for the whole process (disk check off Main, failures remembered).
  var source by remember(url) { mutableStateOf(store.knownSource(key)) }
  if (source == null) {
    LaunchedEffect(url) { source = withContext(Dispatchers.IO) { store.resolve(url, key) } }
    Box(modifier.size(size))
    return
  }
  val stage = source!!
  val model: Any? =
    when (stage) {
      FaviconStore.Source.CACHED -> remember(key) { store.file(url) }
      FaviconStore.Source.TOUCH_ICON -> if (UrlUtil.isWebUrl(url)) "https://$host/apple-touch-icon.png" else null
      FaviconStore.Source.FAVICON_ICO -> if (UrlUtil.isWebUrl(url)) "https://$host/favicon.ico" else null
      FaviconStore.Source.NONE -> null
    }
  val shape = RoundedCornerShape(size * 0.22f)
  if (model == null) {
    LetterTile(label ?: UrlUtil.displayHost(url), size, modifier)
  } else {
    // Dark mode: many favicons are black logos (GitHub, Reddit…) that vanish on dark tiles, so
    // they sit on a light rounded backing, like Chrome's dark new-tab page.
    val dark = BrowseTheme.colors.card.luminance() < DARK_SURFACE_LUMINANCE
    AsyncImage(
      model = model,
      contentDescription = null,
      contentScale = ContentScale.Fit,
      onError = { source = store.markFailed(key, stage) },
      modifier =
        modifier.size(size).clip(shape).then(
          if (dark) Modifier.background(Color.White.copy(alpha = FAVICON_BACKING_ALPHA)).padding(size * FAVICON_BACKING_INSET) else Modifier
        ),
    )
  }
}

private const val DARK_SURFACE_LUMINANCE = 0.2f
private const val FAVICON_BACKING_ALPHA = 0.92f
private const val FAVICON_BACKING_INSET = 0.12f

private val letterTints =
  listOf(0xFF7FA7C9, 0xFF8DBFA8, 0xFFC9A27F, 0xFFB48FC9, 0xFFC98F9B, 0xFF7FB7C2, 0xFFA3A86B, 0xFF8F9BC9).map(::Color)

@Composable
fun LetterTile(text: String, size: Dp, modifier: Modifier = Modifier) {
  val letter = text.trim().firstOrNull { it.isLetterOrDigit() }?.uppercaseChar() ?: '•'
  val tint = letterTints[(text.hashCode() and Int.MAX_VALUE) % letterTints.size]
  val fontSize = with(LocalDensity.current) { (size * 0.5f).toSp() }
  Box(
    modifier.size(size).clip(RoundedCornerShape(size * 0.22f)).background(tint),
    contentAlignment = Alignment.Center,
  ) {
    Text(letter.toString(), color = Color.White, fontSize = fontSize, fontWeight = FontWeight.Medium)
  }
}
