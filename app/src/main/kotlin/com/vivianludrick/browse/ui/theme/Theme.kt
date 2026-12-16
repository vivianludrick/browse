package com.vivianludrick.browse.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

/** Colours with no clean M3 slot (docs/DESIGN.md §2). Read via `BrowseTheme.colors`. */
@Immutable
data class BrowseColors(
  val canvas: Color,
  val card: Color,
  val field: Color,
  val fieldSubtle: Color,
  val iconTile: Color,
  val accent: Color,
  val accentContainer: Color,
  val sliderActive: Color,
  val sliderTrack: Color,
  val mint: Color,
  val onMint: Color,
  val mintIcon: Color,
  val link: Color,
  val textPrimary: Color,
  val textSecondary: Color,
  val textTertiary: Color,
  val hairline: Color,
)

private val LightBrowseColors =
  BrowseColors(
    canvas = CanvasLight, card = CardLight, field = FieldLight, fieldSubtle = FieldSubtleLight,
    iconTile = IconTileLight, accent = AccentLight, accentContainer = AccentContainerLight,
    sliderActive = SliderActiveLight, sliderTrack = SliderTrackLight, mint = MintLight,
    onMint = OnMintLight, mintIcon = MintIconLight, link = LinkLight,
    textPrimary = TextPrimaryLight, textSecondary = TextSecondaryLight,
    textTertiary = TextTertiaryLight, hairline = HairlineLight,
  )

private val DarkBrowseColors =
  BrowseColors(
    canvas = CanvasDark, card = CardDark, field = FieldDark, fieldSubtle = FieldSubtleDark,
    iconTile = IconTileDark, accent = AccentDark, accentContainer = AccentContainerDark,
    sliderActive = SliderActiveDark, sliderTrack = SliderTrackDark, mint = MintDark,
    onMint = OnMintDark, mintIcon = MintIconDark, link = LinkDark,
    textPrimary = TextPrimaryDark, textSecondary = TextSecondaryDark,
    textTertiary = TextTertiaryDark, hairline = HairlineDark,
  )

private val LightScheme =
  lightColorScheme(
    primary = AccentLight,
    onPrimary = Color.White,
    primaryContainer = AccentContainerLight,
    onPrimaryContainer = OnAccentContainerLight,
    secondary = SliderActiveLight,
    onSecondary = Color.White,
    secondaryContainer = SliderTrackLight,
    onSecondaryContainer = TextPrimaryLight,
    tertiary = MintIconLight,
    onTertiary = Color.White,
    tertiaryContainer = MintLight,
    onTertiaryContainer = OnMintLight,
    background = CanvasLight,
    onBackground = TextPrimaryLight,
    surface = CanvasLight,
    onSurface = TextPrimaryLight,
    surfaceVariant = FieldLight,
    onSurfaceVariant = TextSecondaryLight,
    surfaceContainerLowest = CardLight,
    surfaceContainerLow = CardLight,
    surfaceContainer = FieldSubtleLight,
    surfaceContainerHigh = FieldLight,
    surfaceContainerHighest = FieldLight,
    outline = TextTertiaryLight,
    outlineVariant = HairlineLight,
    error = ErrorLight,
    scrim = Color.Black,
  )

private val DarkScheme =
  darkColorScheme(
    primary = AccentDark,
    onPrimary = Color(0xFF0E1F2B),
    primaryContainer = AccentContainerDark,
    onPrimaryContainer = OnAccentContainerDark,
    secondary = SliderActiveDark,
    onSecondary = Color(0xFF10181D),
    secondaryContainer = SliderTrackDark,
    onSecondaryContainer = TextPrimaryDark,
    tertiary = MintIconDark,
    onTertiary = Color(0xFF0B2A1F),
    tertiaryContainer = MintDark,
    onTertiaryContainer = OnMintDark,
    background = CanvasDark,
    onBackground = TextPrimaryDark,
    surface = CanvasDark,
    onSurface = TextPrimaryDark,
    surfaceVariant = FieldDark,
    onSurfaceVariant = TextSecondaryDark,
    surfaceContainerLowest = CardDark,
    surfaceContainerLow = CardDark,
    surfaceContainer = FieldSubtleDark,
    surfaceContainerHigh = FieldDark,
    surfaceContainerHighest = FieldDark,
    outline = TextTertiaryDark,
    outlineVariant = HairlineDark,
    error = ErrorDark,
    scrim = Color.Black,
  )

private val LocalBrowseColors = staticCompositionLocalOf { LightBrowseColors }

object BrowseTheme {
  val colors: BrowseColors
    @Composable @ReadOnlyComposable get() = LocalBrowseColors.current
}

/** Dynamic colour is intentionally off: the slate/mint palette is the brand (DESIGN.md §2.3). */
@Composable
fun BrowseTheme(darkTheme: Boolean = isSystemInDarkTheme(), content: @Composable () -> Unit) {
  CompositionLocalProvider(LocalBrowseColors provides if (darkTheme) DarkBrowseColors else LightBrowseColors) {
    MaterialTheme(
      colorScheme = if (darkTheme) DarkScheme else LightScheme,
      typography = Typography,
      content = content,
    )
  }
}
