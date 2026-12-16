package com.vivianludrick.browse.ui.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.outlined.BookmarkBorder
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.History
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import com.vivianludrick.browse.data.collectSlice
import com.vivianludrick.browse.Features
import com.vivianludrick.browse.appContainer
import com.vivianludrick.browse.data.model.BrowserSettings
import com.vivianludrick.browse.ui.components.BrowseTopBar
import com.vivianludrick.browse.ui.components.EmptyState
import com.vivianludrick.browse.ui.components.SectionHeader
import com.vivianludrick.browse.ui.components.browseCard
import com.vivianludrick.browse.ui.theme.BrowseTheme
import com.vivianludrick.browse.ui.theme.BrowseTokens
import com.vivianludrick.browse.util.UrlUtil

/**
 * Mostly a placeholder: the settings design (screen 4 in the concept) is still to be discussed.
 * The AI search engine is real because the ✨ button in the search drawer uses it.
 */
@Composable
fun SettingsScreen(
  onBack: () -> Unit,
  onOpenBookmarks: () -> Unit,
  onOpenHistory: () -> Unit,
  onOpenDownloads: () -> Unit,
  modifier: Modifier = Modifier,
) {
  Column(modifier.fillMaxSize().background(BrowseTheme.colors.canvas).safeDrawingPadding().imePadding()) {
    BrowseTopBar("Settings", onBack)
    Column(
      Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = BrowseTokens.Space.screen),
      verticalArrangement = Arrangement.spacedBy(BrowseTokens.Space.md),
    ) {
      SectionHeader("Library", Modifier.padding(top = BrowseTokens.Space.sm))
      Column(Modifier.fillMaxWidth().browseCard(BrowseTokens.Shape.md)) {
        LibraryRow(Icons.Outlined.BookmarkBorder, "Bookmarks", "Favorites and saved pages", onOpenBookmarks)
        HorizontalDivider(Modifier.padding(start = BrowseTokens.Size.iconTile + BrowseTokens.Space.lg * 2), color = BrowseTheme.colors.hairline)
        LibraryRow(Icons.Outlined.History, "History", "Pages you visited in this space", onOpenHistory)
        HorizontalDivider(Modifier.padding(start = BrowseTokens.Size.iconTile + BrowseTokens.Space.lg * 2), color = BrowseTheme.colors.hairline)
        LibraryRow(Icons.Outlined.Download, "Downloads", "Files you downloaded", onOpenDownloads)
      }
      if (Features.AI_ASSISTANT) {
        SectionHeader("Search", Modifier.padding(top = BrowseTokens.Space.md))
        AiSearchEngineCard()
      }
      EmptyState(Icons.Outlined.Settings, "More settings are on the way", "Spaces, privacy, default browser and more will live here.")
    }
  }
}

@Composable
private fun LibraryRow(icon: ImageVector, title: String, subtitle: String, onClick: () -> Unit) {
  val colors = BrowseTheme.colors
  Row(
    Modifier.fillMaxWidth()
      .heightIn(min = BrowseTokens.Size.historyRowMinHeight)
      .clickable(role = Role.Button, onClick = onClick)
      .padding(horizontal = BrowseTokens.Space.lg, vertical = BrowseTokens.Space.sm),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    Box(
      Modifier.size(BrowseTokens.Size.iconTile).clip(BrowseTokens.Shape.sm).background(colors.iconTile),
      contentAlignment = Alignment.Center,
    ) {
      Icon(icon, null, Modifier.size(BrowseTokens.Size.iconSmall), tint = colors.textPrimary)
    }
    Spacer(Modifier.width(BrowseTokens.Space.lg))
    Column(Modifier.weight(1f)) {
      Text(title, style = MaterialTheme.typography.titleSmall, color = colors.textPrimary)
      Text(subtitle, style = MaterialTheme.typography.bodySmall, color = colors.textSecondary)
    }
    Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, tint = colors.textTertiary)
  }
}

private val aiPresets = listOf("ChatGPT" to BrowserSettings.DEFAULT_AI_SEARCH, "Perplexity" to "https://www.perplexity.ai/search?q=%s")

@Composable
private fun AiSearchEngineCard() {
  val repository = appContainer().repository
  val saved by repository.collectSlice { it.settings.aiSearchUrlTemplate }
  var draft by rememberSaveable(saved) { mutableStateOf(saved) }
  val valid = UrlUtil.isValidSearchTemplate(draft)
  val dirty = draft.trim() != saved
  val colors = BrowseTheme.colors

  fun save(template: String) = repository.updateSettings { it.copy(aiSearchUrlTemplate = template.trim()) }

  Column(
    Modifier.fillMaxWidth().browseCard(BrowseTokens.Shape.md).padding(BrowseTokens.Space.lg),
    verticalArrangement = Arrangement.spacedBy(BrowseTokens.Space.sm),
  ) {
    Text("AI search engine", style = MaterialTheme.typography.titleSmall, color = colors.textPrimary)
    Text(
      "Used by the ✨ button in the search bar. %s is replaced with your query.",
      style = MaterialTheme.typography.bodySmall,
      color = colors.textSecondary,
    )
    @OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(BrowseTokens.Space.sm)) {
      aiPresets.forEach { (name, template) ->
        FilterChip(selected = saved == template, onClick = { draft = template; save(template) }, label = { Text(name) })
      }
    }
    OutlinedTextField(
      value = draft,
      onValueChange = { draft = it },
      singleLine = true,
      label = { Text("URL with %s") },
      isError = !valid,
      supportingText = { if (!valid) Text("Must be an http(s) URL containing %s") },
      keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Done),
      modifier = Modifier.fillMaxWidth(),
    )
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End, verticalAlignment = Alignment.CenterVertically) {
      if (saved != BrowserSettings.DEFAULT_AI_SEARCH) {
        TextButton(onClick = { draft = BrowserSettings.DEFAULT_AI_SEARCH; save(BrowserSettings.DEFAULT_AI_SEARCH) }) { Text("Reset to ChatGPT") }
      }
      TextButton(onClick = { save(draft) }, enabled = valid && dirty) { Text("Save") }
    }
  }
}
