package com.vivianludrick.browse.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.clickable
import androidx.compose.ui.unit.Dp
import com.vivianludrick.browse.ui.theme.BrowseTheme
import com.vivianludrick.browse.ui.theme.BrowseTokens

/** White card on canvas with the whisper shadow (DESIGN.md §6). Apply before clickable/padding. */
@Composable
fun Modifier.browseCard(
  shape: Shape = BrowseTokens.Shape.md,
  color: Color = BrowseTheme.colors.card,
): Modifier =
  this.shadow(
      BrowseTokens.Elevation.card,
      shape,
      ambientColor = Color.Black.copy(alpha = BrowseTokens.Elevation.cardAmbientAlpha),
      spotColor = Color.Black.copy(alpha = BrowseTokens.Elevation.cardSpotAlpha),
    )
    .clip(shape)
    .background(color)

/** Floating control over web content (DESIGN.md §6 elevationFloating). */
@Composable
fun Modifier.floatingSurface(
  shape: Shape = BrowseTokens.Shape.circle,
  color: Color = BrowseTheme.colors.card,
): Modifier =
  this.shadow(
      BrowseTokens.Elevation.floating,
      shape,
      ambientColor = Color.Black.copy(alpha = BrowseTokens.Elevation.floatingAmbientAlpha),
      spotColor = Color.Black.copy(alpha = BrowseTokens.Elevation.floatingSpotAlpha),
    )
    .clip(shape)
    .background(color)

/** Circular icon button: floating bottom controls, round menu actions, incognito toggle. */
@Composable
fun CircleButton(
  icon: ImageVector,
  contentDescription: String,
  onClick: () -> Unit,
  modifier: Modifier = Modifier,
  size: Dp = BrowseTokens.Size.bottomBarButton,
  containerColor: Color = BrowseTheme.colors.card,
  contentColor: Color = BrowseTheme.colors.textPrimary,
  floating: Boolean = true,
  iconSize: Dp = BrowseTokens.Size.icon,
) {
  val base = if (floating) modifier.floatingSurface(BrowseTokens.Shape.circle, containerColor)
  else modifier.clip(BrowseTokens.Shape.circle).background(containerColor)
  Box(
    base.size(size).clickable(role = Role.Button, onClickLabel = contentDescription, onClick = onClick),
    contentAlignment = Alignment.Center,
  ) {
    Icon(icon, contentDescription, Modifier.size(iconSize), tint = contentColor)
  }
}
