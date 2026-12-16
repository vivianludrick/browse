package com.vivianludrick.browse.ui.browser

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import com.vivianludrick.browse.engine.EngineSession
import com.vivianludrick.browse.engine.FindResult
import com.vivianludrick.browse.ui.components.floatingSurface
import com.vivianludrick.browse.ui.theme.BrowseTheme
import com.vivianludrick.browse.ui.theme.BrowseTokens

/** Find-in-page bar floating at the top of the page: field, "n/m", previous / next, close. */
@Composable
internal fun FindBar(session: EngineSession, result: FindResult?, onClose: () -> Unit, modifier: Modifier = Modifier) {
  val colors = BrowseTheme.colors
  var query by remember(session) { mutableStateOf("") }
  val focus = remember { FocusRequester() }
  val matches = result?.takeIf { it.query == query }
  val total = matches?.totalMatches ?: 0
  val current = if (matches == null || matches.activeMatch < 0) 0 else matches.activeMatch + 1

  DisposableEffect(session) { onDispose { session.clearFindInPage() } }
  LaunchedEffect(session, query) { if (query.isEmpty()) session.clearFindInPage() else session.findInPage(query) }
  LaunchedEffect(Unit) { focus.requestFocus() }

  Row(
    modifier
      .fillMaxWidth()
      .heightIn(min = BrowseTokens.Size.searchBar)
      .floatingSurface(BrowseTokens.Shape.pill, colors.card)
      .padding(start = BrowseTokens.Space.lg, end = BrowseTokens.Space.xs),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    Icon(Icons.Rounded.Search, null, Modifier.size(BrowseTokens.Size.iconSmall), tint = colors.textSecondary)
    Spacer(Modifier.width(BrowseTokens.Space.md))
    Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
      if (query.isEmpty()) {
        Text("Find in page", style = MaterialTheme.typography.bodyLarge, color = colors.textSecondary, maxLines = 1)
      }
      BasicTextField(
        value = query,
        onValueChange = { query = it },
        singleLine = true,
        textStyle = MaterialTheme.typography.bodyLarge.copy(color = colors.textPrimary),
        cursorBrush = SolidColor(colors.accent),
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
        keyboardActions = KeyboardActions(onSearch = { session.findNext(true) }),
        modifier = Modifier.fillMaxWidth().focusRequester(focus).semantics { contentDescription = "Find in page" },
      )
    }
    if (query.isNotEmpty()) {
      Text(
        "$current/$total",
        style = MaterialTheme.typography.bodyMedium,
        color = colors.textSecondary,
        modifier = Modifier.padding(horizontal = BrowseTokens.Space.xs),
      )
    }
    IconButton(onClick = { session.findNext(false) }, enabled = total > 0) {
      Icon(Icons.Rounded.KeyboardArrowUp, "Previous match", tint = if (total > 0) colors.textPrimary else colors.textTertiary)
    }
    IconButton(onClick = { session.findNext(true) }, enabled = total > 0) {
      Icon(Icons.Rounded.KeyboardArrowDown, "Next match", tint = if (total > 0) colors.textPrimary else colors.textTertiary)
    }
    IconButton(onClick = onClose) {
      Icon(Icons.Rounded.Close, "Close find in page", tint = colors.textPrimary)
    }
  }
}
