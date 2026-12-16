package com.vivianludrick.browse.ui.theme

import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

/** Spacing, sizes, shapes, elevation, motion: docs/DESIGN.md §4–§9. Never hard-code these in screens. */
object BrowseTokens {

  object Space {
    val xxs = 2.dp
    val xs = 4.dp
    val sm = 8.dp
    val md = 12.dp // grid gutter, list-card gap, compact card padding
    val lg = 16.dp // standard card padding, header → content
    val xl = 20.dp // screen horizontal margin
    val xxl = 24.dp // between sections
    val xxxl = 32.dp
    val screen = xl
    val gutter = md
  }

  object Shape {
    val xs = RoundedCornerShape(8.dp)
    val sm = RoundedCornerShape(12.dp) // icon tiles, in-card thumbnails
    val md = RoundedCornerShape(16.dp) // pinned tiles, list cards
    val lg = RoundedCornerShape(20.dp) // tab / bookmark / folder cards
    val sheetTop = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
    val pill = RoundedCornerShape(percent = 50)
    val circle = CircleShape
  }

  object Size {
    val topBar = 64.dp
    val searchBar = 52.dp
    val floatingControl = 52.dp // browsing screen back / url pill / tab count
    val bottomBarButton = 56.dp // tabs overview back / + / settings
    val incognitoButton = 44.dp
    val toggleChip = 56.dp
    val roundAction = 52.dp
    val actionPill = 48.dp
    val urlField = 48.dp
    val pinnedTileMinHeight = 72.dp
    val pinnedIcon = 32.dp
    val tabCardMinHeight = 108.dp
    /** Tab cards and folder cards share one fixed height so the 2-column grid stays even. */
    val tabCardHeight = 128.dp
    val bookmarkCardMinHeight = 112.dp
    val downloadRowMinHeight = 76.dp
    val downloadLeading = 52.dp
    val historyRowMinHeight = 60.dp
    val iconTile = 40.dp
    val favicon = 28.dp // inside iconTile
    val faviconSmall = 16.dp // card headers
    val recentRow = 48.dp
    val minTouch = 48.dp
    val icon = 24.dp
    val iconSmall = 20.dp
    val iconXs = 18.dp
    val progressRing = 40.dp
    val timelineNode = 12.dp
    val timelineRail = 2.dp
    val timelineIndent = 28.dp
    val dragHandleWidth = 32.dp
    val dragHandleHeight = 4.dp
    val pageDot = 6.dp // inactive profile indicator dot
    val pageDotActiveWidth = 16.dp // active dot is a 16×6 pill
    val currentTabOutline = 2.dp
    val tabCountGlyph = 22.dp // §9.1 rounded-square glyph
    val tabCountStroke = 1.5.dp
    val tabCountRadius = 6.dp
    val tabCardThumbWidth = 48.dp
    val tabCardThumbHeight = 64.dp
    val progressRingStroke = 3.dp
    val historyCardGap = 10.dp
    val timelineTodayRing = 3.dp
    val timelineDayRing = 1.5.dp
    val profileSwatch = 36.dp // gradient swatch in the Spaces sheet
    val groupStackHeight = 64.dp // stacked thumbnails area on group / folder cards
  }

  object Elevation {
    val card = 2.dp
    val floating = 6.dp
    const val cardAmbientAlpha = 0.04f
    const val cardSpotAlpha = 0.06f
    const val floatingAmbientAlpha = 0.06f
    const val floatingSpotAlpha = 0.10f
    const val scrimAlpha = 0.14f
    const val newTabSheetAlpha = 0.88f
    const val playScrimAlpha = 0.45f // disc behind the play glyph on video thumbnails
  }

  /**
   * Material 3 motion (DESIGN.md §8). Things ARRIVING decelerate (long, emphasizedDecelerate);
   * things LEAVING accelerate and are quicker (exit, emphasizedAccelerate); in-place changes use
   * the standard curve. Use the ready-made specs in BrowseMotion rather than raw tweens.
   */
  object Motion {
    const val short = 150 // colour / state changes
    const val medium = 300 // in-place changes, shared-axis screen moves
    const val long = 400 // enter: sheets, screens, controls appearing
    const val exit = 200 // exit: sheets, controls hiding
    /** Material "emphasized" (standard) curve for in-place motion. */
    val easing = CubicBezierEasing(0.2f, 0f, 0f, 1f)
    val enterEasing = CubicBezierEasing(0.05f, 0.7f, 0.1f, 1f)
    val exitEasing = CubicBezierEasing(0.3f, 0f, 0.8f, 0.15f)
  }

  /** Mesh gradient recipe: linear base + three radial blobs (DESIGN.md §2.2). */
  data class ProfileGradient(
    val baseTop: Color,
    val baseBottom: Color,
    val blobA: Color, // left, ~35% down
    val blobB: Color, // top-right
    val blobC: Color, // right, ~60% down
  )

  val profileGradients =
    listOf(
      // Personal (sampled)
      ProfileGradient(Color(0xFFDDC1E7), Color(0xFFF5CBBA), Color(0xFFF9BCBB), Color(0xFFD1C8F2), Color(0xFFC9E5F7)),
      // Work (proposed)
      ProfileGradient(Color(0xFFC9DCEB), Color(0xFFD6EADF), Color(0xFFBFE3E0), Color(0xFFC8D0F2), Color(0xFFD3ECCB)),
      // Extra presets for user-created profiles
      ProfileGradient(Color(0xFFF6E3C1), Color(0xFFF7D0D8), Color(0xFFFBD7B4), Color(0xFFF2C6E0), Color(0xFFE9E1BF)),
      ProfileGradient(Color(0xFFCFE8D5), Color(0xFFE3F1C9), Color(0xFFB9E2CF), Color(0xFFD9EBB8), Color(0xFFC8E6E9)),
      // Ocean
      ProfileGradient(Color(0xFFBFD7F2), Color(0xFFCDEBF0), Color(0xFFA9C8F0), Color(0xFFC3D3FA), Color(0xFFB4E4E8)),
      // Sunset
      ProfileGradient(Color(0xFFF7D6B9), Color(0xFFF4C3C9), Color(0xFFFBCB9F), Color(0xFFF2B8D2), Color(0xFFF9E0B0)),
      // Lilac
      ProfileGradient(Color(0xFFE2D3F5), Color(0xFFEFD6EC), Color(0xFFD5C4F7), Color(0xFFF0C9E6), Color(0xFFDCD8F8)),
    )

  val incognitoGradient =
    ProfileGradient(Color(0xFF2B2C33), Color(0xFF1C1D22), Color(0xFF3A3F4F), Color(0xFF3B3346), Color(0xFF2E3440))
}
