package com.vivianludrick.browse.ui.newtab

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.unit.dp
import com.vivianludrick.browse.ui.theme.BrowseTokens
import com.vivianludrick.browse.ui.theme.BrowseTokens.ProfileGradient


/** Linear interpolation between two gradient presets, used for the cross-fade between profiles. */
internal fun lerpGradient(a: ProfileGradient, b: ProfileGradient, t: Float): ProfileGradient {
  val f = t.coerceIn(0f, 1f)
  return ProfileGradient(
    baseTop = lerp(a.baseTop, b.baseTop, f),
    baseBottom = lerp(a.baseBottom, b.baseBottom, f),
    blobA = lerp(a.blobA, b.blobA, f),
    blobB = lerp(a.blobB, b.blobB, f),
    blobC = lerp(a.blobC, b.blobC, f),
  )
}

internal fun gradientFor(index: Int): ProfileGradient =
  BrowseTokens.profileGradients[Math.floorMod(index, BrowseTokens.profileGradients.size)]

/** Draws the §2.2 mesh: linear base + three soft radial blobs (left 35 % down, top-right, right 60 % down). */
internal fun DrawScope.drawMeshGradient(g: ProfileGradient) {
  val w = size.width
  val h = size.height
  if (w <= 0f || h <= 0f) return
  drawRect(Brush.verticalGradient(listOf(g.baseTop, g.baseBottom)))
  val r = maxOf(w, h * 0.6f)
  fun blob(color: Color, center: Offset, radius: Float) =
    drawCircle(
      Brush.radialGradient(listOf(color, color.copy(alpha = 0f)), center = center, radius = radius),
      radius = radius,
      center = center,
    )
  blob(g.blobA, Offset(w * 0.05f, h * 0.35f), r * 0.75f)
  blob(g.blobB, Offset(w * 0.95f, h * 0.02f), r * 0.8f)
  blob(g.blobC, Offset(w * 0.98f, h * 0.6f), r * 0.7f)
}

@Composable
internal fun MeshGradient(gradient: ProfileGradient, modifier: Modifier = Modifier) {
  Canvas(modifier) { drawMeshGradient(gradient) }
}

/** Small round preview of a profile's gradient (Spaces sheet). */
@Composable
internal fun ProfileSwatch(gradient: ProfileGradient, modifier: Modifier = Modifier) {
  MeshGradient(gradient, modifier.size(BrowseTokens.Size.profileSwatch).clip(BrowseTokens.Shape.circle))
}

/** Outline glasses glyph (no Material equivalent in icons-extended 1.7.8). */
internal val GlassesIcon: ImageVector by lazy {
  ImageVector.Builder("Glasses", 24.dp, 24.dp, 24f, 24f)
    .path(fill = null, stroke = SolidColor(Color.Black), strokeLineWidth = 1.8f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
      // left lens
      moveTo(10f, 13.5f)
      arcTo(3.5f, 3.5f, 0f, true, true, 3f, 13.5f)
      arcTo(3.5f, 3.5f, 0f, true, true, 10f, 13.5f)
      // right lens
      moveTo(21f, 13.5f)
      arcTo(3.5f, 3.5f, 0f, true, true, 14f, 13.5f)
      arcTo(3.5f, 3.5f, 0f, true, true, 21f, 13.5f)
      // bridge
      moveTo(10f, 13f)
      quadTo(12f, 11.5f, 14f, 13f)
      // temples
      moveTo(3.2f, 12.5f)
      lineTo(4.5f, 8.5f)
      moveTo(20.8f, 12.5f)
      lineTo(19.5f, 8.5f)
    }
    .build()
}

/** Glasses + hat glyph for the incognito toggle (§9.4). */
internal val IncognitoIcon: ImageVector by lazy {
  ImageVector.Builder("Incognito", 24.dp, 24.dp, 24f, 24f)
    .path(fill = SolidColor(Color.Black)) {
      // hat crown
      moveTo(5.2f, 9f)
      lineTo(7f, 3.9f)
      quadTo(7.3f, 3.1f, 8.1f, 3.3f)
      lineTo(12f, 4.3f)
      lineTo(15.9f, 3.3f)
      quadTo(16.7f, 3.1f, 17f, 3.9f)
      lineTo(18.8f, 9f)
      close()
      // brim
      moveTo(2f, 10f)
      lineTo(22f, 10f)
      lineTo(22f, 11.6f)
      lineTo(2f, 11.6f)
      close()
    }
    .path(fill = null, stroke = SolidColor(Color.Black), strokeLineWidth = 1.8f, strokeLineCap = StrokeCap.Round) {
      moveTo(10.2f, 17f)
      arcTo(3.1f, 3.1f, 0f, true, true, 4f, 17f)
      arcTo(3.1f, 3.1f, 0f, true, true, 10.2f, 17f)
      moveTo(20f, 17f)
      arcTo(3.1f, 3.1f, 0f, true, true, 13.8f, 17f)
      arcTo(3.1f, 3.1f, 0f, true, true, 20f, 17f)
      moveTo(10.2f, 16.6f)
      quadTo(12f, 15.4f, 13.8f, 16.6f)
    }
    .build()
}
