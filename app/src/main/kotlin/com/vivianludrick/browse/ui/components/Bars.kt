package com.vivianludrick.browse.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import com.vivianludrick.browse.ui.theme.BrowseTheme
import com.vivianludrick.browse.ui.theme.BrowseTokens

/** 64 dp top bar: back arrow + title (Downloads / History / Bookmarks). DESIGN.md §4. */
@Composable
fun BrowseTopBar(
  title: String,
  onBack: () -> Unit,
  modifier: Modifier = Modifier,
  actions: @Composable RowScope.() -> Unit = {},
) {
  Row(
    modifier.fillMaxWidth().height(BrowseTokens.Size.topBar).padding(horizontal = BrowseTokens.Space.xs),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    IconButton(onClick = onBack) {
      Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back", tint = BrowseTheme.colors.textPrimary)
    }
    Spacer(Modifier.width(BrowseTokens.Space.xs))
    Text(
      title,
      style = MaterialTheme.typography.titleLarge,
      color = BrowseTheme.colors.textPrimary,
      maxLines = 1,
      overflow = TextOverflow.Ellipsis,
      modifier = Modifier.weight(1f),
    )
    actions()
  }
}

/**
 * Pill search field (DESIGN.md §9.5). [onFieldColor] = true uses the `field` fill (Bookmarks),
 * otherwise a white card with shadow. [trailing] hosts e.g. the filter (tune) button.
 */
@Composable
fun BrowseSearchBar(
  query: String,
  onQueryChange: (String) -> Unit,
  placeholder: String,
  modifier: Modifier = Modifier,
  onSearch: (String) -> Unit = {},
  onFieldColor: Boolean = false,
  trailing: @Composable RowScope.() -> Unit = {},
) {
  // Keep selection/cursor locally; only the text is hoisted.
  var value by remember { mutableStateOf(TextFieldValue(query, TextRange(query.length))) }
  if (value.text != query) value = TextFieldValue(query, TextRange(query.length))
  BrowseSearchBar(
    value = value,
    onValueChange = {
      value = it
      if (it.text != query) onQueryChange(it.text)
    },
    placeholder = placeholder,
    modifier = modifier,
    onSearch = onSearch,
    onFieldColor = onFieldColor,
    trailing = trailing,
  )
}

/** Variant with selection control, e.g. to pre-select a URL so typing replaces it. */
@Composable
fun BrowseSearchBar(
  value: TextFieldValue,
  onValueChange: (TextFieldValue) -> Unit,
  placeholder: String,
  modifier: Modifier = Modifier,
  onSearch: (String) -> Unit = {},
  onFieldColor: Boolean = false,
  keyboardType: KeyboardType = KeyboardType.Text,
  /** Replaces the default search glyph (e.g. a favicon, or ✨ in Ask-AI mode). */
  leading: (@Composable () -> Unit)? = null,
  /** Built-in ✕ while there is text. Turn off when the caller manages its own trailing action. */
  showClear: Boolean = true,
  trailing: @Composable RowScope.() -> Unit = {},
) {
  val colors = BrowseTheme.colors
  val container =
    if (onFieldColor) Modifier.background(colors.field, BrowseTokens.Shape.pill)
    else Modifier.browseCard(BrowseTokens.Shape.pill)
  Row(
    modifier.fillMaxWidth().height(BrowseTokens.Size.searchBar).then(container).padding(start = BrowseTokens.Space.lg, end = BrowseTokens.Space.xs),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    Box(Modifier.size(BrowseTokens.Size.iconSmall), contentAlignment = Alignment.Center) {
      if (leading != null) leading()
      else Icon(Icons.Rounded.Search, null, Modifier.size(BrowseTokens.Size.iconSmall), tint = colors.textSecondary)
    }
    Spacer(Modifier.width(BrowseTokens.Space.md))
    Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
      if (value.text.isEmpty()) {
        Text(placeholder, style = MaterialTheme.typography.bodyLarge, color = colors.textSecondary, maxLines = 1)
      }
      BasicTextField(
        value = value,
        onValueChange = onValueChange,
        singleLine = true,
        textStyle = MaterialTheme.typography.bodyLarge.copy(color = colors.textPrimary),
        cursorBrush = SolidColor(colors.accent),
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search, keyboardType = keyboardType),
        keyboardActions = KeyboardActions(onSearch = { onSearch(value.text) }),
        modifier = Modifier.fillMaxWidth(),
      )
    }
    if (showClear && value.text.isNotEmpty()) {
      IconButton(onClick = { onValueChange(TextFieldValue("")) }) {
        Icon(Icons.Rounded.Close, "Clear search", Modifier.size(BrowseTokens.Size.iconSmall), tint = colors.textSecondary)
      }
    }
    trailing()
  }
}

/** "Today", "Favorites"… DESIGN.md §9.5. */
@Composable
fun SectionHeader(text: String, modifier: Modifier = Modifier, color: Color = BrowseTheme.colors.textPrimary) {
  Text(text, style = MaterialTheme.typography.titleMedium, color = color, modifier = modifier)
}

/** "PINNED TABS", "RECENT SEARCHES". */
@Composable
fun CapsLabel(text: String, modifier: Modifier = Modifier) {
  Text(text.uppercase(), style = MaterialTheme.typography.labelSmall, color = BrowseTheme.colors.textTertiary, modifier = modifier)
}
