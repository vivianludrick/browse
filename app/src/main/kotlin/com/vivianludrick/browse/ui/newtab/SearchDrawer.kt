package com.vivianludrick.browse.ui.newtab

import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import com.vivianludrick.browse.Features
import com.vivianludrick.browse.appContainer
import com.vivianludrick.browse.data.BrowserRepository
import com.vivianludrick.browse.data.model.Site
import com.vivianludrick.browse.data.collectSlice
import androidx.compose.runtime.key
import androidx.compose.runtime.produceState
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.withContext
import com.vivianludrick.browse.ui.components.BrowseSearchBar
import com.vivianludrick.browse.ui.components.CapsLabel
import com.vivianludrick.browse.ui.components.DragHandle
import com.vivianludrick.browse.ui.components.PinnedGrid
import com.vivianludrick.browse.ui.components.SiteIcon
import com.vivianludrick.browse.ui.theme.BrowseMotion
import com.vivianludrick.browse.ui.theme.BrowseTheme
import com.vivianludrick.browse.ui.theme.BrowseTokens
import com.vivianludrick.browse.util.UrlUtil

/**
 * The search drawer (DESIGN.md §9.3): search field, pinned tabs and recent searches. It is the one
 * place where you open something new or change the current address. It's used both on the new-tab
 * page (behind it: the profile gradient) and over a web page (behind it: the page).
 *
 * @param initialText pre-filled text, e.g. the current URL. Pinned tabs and recent searches stay
 *   visible until the user edits it; on first focus it is fully selected, so typing replaces it.
 * @param onNavigate load a URL or search query (pinned tile, recent search, suggestion, submit).
 * @param onAsk send the field's text to the AI search engine (✨ mode, or the "Ask AI" row).
 * @param footer drawn under the content while not searching; gets the pin-edit state.
 * @param contained draw its own sheet surface and drag handle (new-tab page). False when hosted
 *   inside a ModalBottomSheet, which provides surface, handle, drag and dismiss.
 */
@Composable
fun SearchDrawer(
  initialText: String,
  onNavigate: (String) -> Unit,
  onAsk: (String) -> Unit,
  onIncognito: () -> Unit,
  modifier: Modifier = Modifier,
  onSearchingChange: (Boolean) -> Unit = {},
  autoFocus: Boolean = false,
  /** With [autoFocus]: focus again whenever this changes (e.g. a different blank tab). */
  focusKey: Any? = null,
  contained: Boolean = true,
  /** Opacity of the contained surface: translucent over the gradient, opaque over a web page. */
  surfaceAlpha: Float = BrowseTokens.Elevation.newTabSheetAlpha,
  footer: @Composable (editPins: Boolean, setEditPins: (Boolean) -> Unit) -> Unit = { _, _ -> },
) {
  val repository = appContainer().repository
  val incognito by repository.collectSlice { it.incognito }
  val profileId by repository.collectSlice { it.activeProfileId }
  val colors = BrowseTheme.colors
  val focusManager = LocalFocusManager.current
  val focusRequester = remember { FocusRequester() }

  var value by
    rememberSaveable(initialText, stateSaver = TextFieldValue.Saver) {
      mutableStateOf(TextFieldValue(initialText, TextRange(initialText.length)))
    }
  var focused by remember { mutableStateOf(false) }
  var editPins by rememberSaveable { mutableStateOf(false) }
  var showAddPin by rememberSaveable { mutableStateOf(false) }
  if (incognito && editPins) editPins = false

  val edited = value.text != initialText
  val searching = focused || edited
  val showSuggestions = edited && value.text.isNotBlank()
  LaunchedEffect(searching) { onSearchingChange(searching) }
  LaunchedEffect(autoFocus, focusKey) { if (autoFocus) runCatching { focusRequester.requestFocus() } }

  fun reset() {
    value = TextFieldValue(initialText, TextRange(initialText.length))
    focusManager.clearFocus()
  }

  fun ask(query: String) {
    onAsk(query.trim())
    reset()
  }

  fun go(input: String) {
    if (input.isBlank()) return
    onNavigate(input.trim())
    reset()
  }

  BackHandler(enabled = editPins || searching) {
    if (editPins) editPins = false else reset()
  }

  val surface =
    if (contained) Modifier.clip(BrowseTokens.Shape.sheetTop).background(colors.card.copy(alpha = surfaceAlpha))
    else Modifier
  Column(
    modifier
      .fillMaxWidth()
      .then(surface)
      .windowInsetsPadding(WindowInsets.navigationBars.union(WindowInsets.ime).only(WindowInsetsSides.Bottom)),
    horizontalAlignment = Alignment.CenterHorizontally,
  ) {
    if (contained) DragHandle()
    Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = BrowseTokens.Space.xl)) {
      Spacer(Modifier.height(BrowseTokens.Space.sm))
      // One trailing action at a time (DESIGN.md §9.3): empty → 👓 incognito; typing → ✨ ask AI
      // (✕ clear while Features.AI_ASSISTANT is off);
      // showing the current page's URL (untouched) → nothing. Leading: the site's icon for the
      // current page, otherwise search.
      val showingUrl = !edited && !focused && value.text.isNotEmpty() && UrlUtil.isWebUrl(value.text)
      BrowseSearchBar(
        value = value,
        onValueChange = { value = it },
        placeholder = "Search or type a URL",
        onSearch = ::go,
        keyboardType = KeyboardType.Uri,
        showClear = false,
        leading = {
          Crossfade(showingUrl, animationSpec = BrowseMotion.standard(BrowseTokens.Motion.short), label = "searchLeading") { url ->
            if (url) SiteIcon(value.text, BrowseTokens.Size.iconSmall)
            else Icon(Icons.Rounded.Search, null, Modifier.size(BrowseTokens.Size.iconSmall), tint = colors.textSecondary)
          }
        },
        modifier =
          Modifier.focusRequester(focusRequester).onFocusChanged {
            // First focus on a pre-filled URL selects it all, so typing replaces it.
            if (it.hasFocus && !focused && !edited && value.text.isNotEmpty()) {
              value = value.copy(selection = TextRange(0, value.text.length))
            }
            focused = it.hasFocus
          },
        trailing = {
          val mode = when {
            value.text.isEmpty() -> 1 // 👓
            focused || edited -> 2 // ✨
            else -> 0
          }
          Crossfade(mode, animationSpec = BrowseMotion.standard(BrowseTokens.Motion.short), label = "searchTrailing") { m ->
            when (m) {
              1 ->
                IconButton(onClick = { onIncognito(); reset() }) {
                  Icon(
                    GlassesIcon,
                    if (incognito) "Leave incognito" else "New incognito tab",
                    Modifier.size(BrowseTokens.Size.iconSmall),
                    tint = if (incognito) colors.accent else colors.textSecondary,
                  )
                }
              2 ->
                if (Features.AI_ASSISTANT) {
                  IconButton(onClick = { ask(value.text) }) {
                    Icon(Icons.Rounded.AutoAwesome, "Ask AI", Modifier.size(BrowseTokens.Size.iconSmall), tint = colors.accent)
                  }
                } else {
                  IconButton(onClick = { value = TextFieldValue(""); focusRequester.requestFocus() }) {
                    Icon(Icons.Rounded.Close, "Clear", Modifier.size(BrowseTokens.Size.iconSmall), tint = colors.textSecondary)
                  }
                }
              else -> Spacer(Modifier.size(BrowseTokens.Size.minTouch))
            }
          }
        },
      )
      when {
        showSuggestions -> Suggestions(repository, profileId, value.text, ::go)
        incognito -> IncognitoNotice(onLeave = { repository.setIncognito(false) })
        else -> {
          val sites by repository.collectSlice(identity = true) { it.pinnedOf(it.activeProfileId) }
          val recent by repository.collectSlice(identity = true) { it.recentSearches[it.activeProfileId].orEmpty() }
          PinnedSection(sites, profileId, repository, editPins, { editPins = it }, { showAddPin = true }, ::go)
          RecentSearches(recent, ::go, repository::removeRecentSearch)
        }
      }
      Spacer(Modifier.height(BrowseTokens.Space.xxl))
    }
    AnimatedVisibility(!searching, enter = BrowseMotion.quickEnter, exit = BrowseMotion.quickExit) { footer(editPins) { editPins = it } }
  }

  if (showAddPin) {
    AddPinDialog(
      onConfirm = { title, url -> repository.pin(repository.state.value.activeProfileId, title, url) },
      onDismiss = { showAddPin = false },
    )
  }
}

@Composable
private fun ColumnScope.PinnedSection(
  sites: List<Site>,
  profileId: String,
  repository: BrowserRepository,
  editPins: Boolean,
  onEditPinsChange: (Boolean) -> Unit,
  onAddPin: () -> Unit,
  onGo: (String) -> Unit,
) {
  val haptics = LocalHapticFeedback.current
  CapsLabel("Pinned tabs", Modifier.padding(top = BrowseTokens.Space.xxl, bottom = BrowseTokens.Space.md))
  PinnedGrid(
    sites = sites,
    onClick = { site -> if (editPins) onEditPinsChange(false) else onGo(site.url) },
    onLongClick = {
      haptics.performHapticFeedback(HapticFeedbackType.LongPress)
      onEditPinsChange(true)
    },
    editMode = editPins || sites.isEmpty(),
    onRemove = { site -> repository.unpin(profileId, site.id) },
    onAdd = onAddPin,
  )
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun RecentSearches(searches: List<String>, onGo: (String) -> Unit, onRemove: (String) -> Unit) {
  if (searches.isEmpty()) return
  val colors = BrowseTheme.colors
  val haptics = LocalHapticFeedback.current
  val context = LocalContext.current
  CapsLabel("Recent searches", Modifier.padding(top = BrowseTokens.Space.xxl, bottom = BrowseTokens.Space.md))
  searches.forEachIndexed { i, q ->
    Row(
      Modifier.fillMaxWidth()
        .heightIn(min = BrowseTokens.Size.recentRow)
        .combinedClickable(
          onClickLabel = "Search",
          onLongClickLabel = "Remove from recent searches",
          onLongClick = {
            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
            onRemove(q)
            Toast.makeText(context, "Removed “$q”", Toast.LENGTH_SHORT).show()
          },
          onClick = { onGo(q) },
        ),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      Icon(Icons.Rounded.History, null, Modifier.size(BrowseTokens.Size.iconSmall), tint = colors.textSecondary)
      Spacer(Modifier.width(BrowseTokens.Space.lg))
      Text(q, style = MaterialTheme.typography.bodyLarge, color = colors.textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
    if (i != searches.lastIndex) {
      HorizontalDivider(Modifier.padding(start = BrowseTokens.Size.iconSmall + BrowseTokens.Space.lg), color = colors.hairline)
    }
  }
}

private data class Suggestion(val title: String, val url: String)

/** A suggestion source entry with its lowercased search keys, built once per list change. */
private class SearchKey(val suggestion: Suggestion, val title: String, val displayUrl: String, val displayUrlKey: String)

private fun searchKeys(items: List<Pair<String, String>>): List<SearchKey> =
  items.map { (title, url) ->
    val display = UrlUtil.displayUrl(url)
    SearchKey(Suggestion(title, url), title.lowercase(), display, display.lowercase())
  }

/** Lowercased keys for [source], rebuilt off Main only when [source] (by identity) or [profileId] changes. */
@Composable
private fun <T : Any> rememberSearchKeys(source: T, profileId: String, entries: (T, String) -> List<Pair<String, String>>): List<SearchKey> =
  produceState(emptyList(), source, profileId) {
    value = withContext(Dispatchers.Default) { searchKeys(entries(source, profileId)) }
  }.value

/** Pinned, then bookmarks, then history (already newest first); first 6 distinct pages. */
private fun suggestionsFor(sources: List<List<SearchKey>>, query: String): List<Suggestion> {
  val needle = query.trim().lowercase()
  if (needle.isEmpty()) return emptyList()
  val seen = HashSet<String>()
  val out = ArrayList<Suggestion>(6)
  for (list in sources) {
    for (k in list) {
      if ((k.title.contains(needle) || k.displayUrlKey.contains(needle)) && seen.add(k.displayUrl)) {
        out += k.suggestion
        if (out.size == 6) return out
      }
    }
  }
  return out
}

@OptIn(FlowPreview::class, ExperimentalCoroutinesApi::class)
@Composable
private fun Suggestions(repository: BrowserRepository, profileId: String, query: String, onGo: (String) -> Unit) {
  val colors = BrowseTheme.colors
  val pinned by repository.collectSlice(identity = true) { it.pinned }
  val bookmarks by repository.collectSlice(identity = true) { it.bookmarks }
  val history by repository.collectSlice(identity = true) { it.history }
  val pinKeys = rememberSearchKeys(pinned, profileId) { p, pid -> p[pid].orEmpty().map { it.title to it.url } }
  val bookmarkKeys = rememberSearchKeys(bookmarks, profileId) { b, pid -> b.filter { it.profileId == pid }.map { it.title to it.url } }
  val historyKeys = rememberSearchKeys(history, profileId) { h, pid -> h.filter { it.profileId == pid }.map { it.title to it.url } }
  // Matching runs off Main, debounced, so typing never waits for a scan of the whole history.
  val currentQuery by rememberUpdatedState(query)
  var items by remember { mutableStateOf(emptyList<Suggestion>()) }
  LaunchedEffect(pinKeys, bookmarkKeys, historyKeys) {
    val sources = listOf(pinKeys, bookmarkKeys, historyKeys)
    snapshotFlow { currentQuery }
      .debounce(SUGGESTION_DEBOUNCE_MS)
      .mapLatest { q -> withContext(Dispatchers.Default) { suggestionsFor(sources, q) } }
      .collect { items = it }
  }
  val q = query.trim()
  Spacer(Modifier.height(BrowseTokens.Space.md))
  SuggestionRow(
    leading = { Icon(Icons.Rounded.Search, null, Modifier.size(BrowseTokens.Size.iconSmall), tint = colors.textSecondary) },
    title = if (UrlUtil.looksLikeUrl(query)) "Go to “$q”" else "Search for “$q”",
    meta = null,
    onClick = { onGo(query) },
  )
  items.forEach { s ->
    key(s.url) {
      SuggestionRow(
        leading = { SiteIcon(s.url, BrowseTokens.Size.iconSmall, label = s.title) },
        title = s.title,
        meta = UrlUtil.displayUrl(s.url),
        onClick = { onGo(s.url) },
      )
    }
  }
}

private const val SUGGESTION_DEBOUNCE_MS = 100L

/** Footer action: open an incognito tab / leave incognito (moved out of the search field). */
@Composable
fun IncognitoFooterButton(incognito: Boolean, onClick: () -> Unit) {
  val colors = BrowseTheme.colors
  IconButton(onClick = onClick) {
    Icon(
      GlassesIcon,
      if (incognito) "Leave incognito" else "New incognito tab",
      Modifier.size(BrowseTokens.Size.iconSmall),
      tint = if (incognito) colors.accent else colors.textSecondary,
    )
  }
}

/** Footer action: toggle editing of the pinned tiles. */
@Composable
fun EditPinsFooterButton(editPins: Boolean, onToggle: (Boolean) -> Unit) {
  val colors = BrowseTheme.colors
  IconButton(onClick = { onToggle(!editPins) }) {
    Icon(
      if (editPins) Icons.Rounded.Check else Icons.Rounded.Edit,
      if (editPins) "Done editing pinned tabs" else "Edit pinned tabs",
      Modifier.size(BrowseTokens.Size.iconSmall),
      tint = if (editPins) colors.accent else colors.textSecondary,
    )
  }
}

@Composable
private fun SuggestionRow(leading: @Composable () -> Unit, title: String, meta: String?, onClick: () -> Unit) {
  val colors = BrowseTheme.colors
  Row(
    Modifier.fillMaxWidth()
      .heightIn(min = BrowseTokens.Size.recentRow)
      .clip(BrowseTokens.Shape.sm)
      .clickable(role = Role.Button, onClick = onClick)
      .padding(vertical = BrowseTokens.Space.xs),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    leading()
    Spacer(Modifier.width(BrowseTokens.Space.lg))
    Column(Modifier.weight(1f)) {
      Text(title, style = MaterialTheme.typography.bodyLarge, color = colors.textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
      if (meta != null) {
        Text(meta, style = MaterialTheme.typography.bodySmall, color = colors.textSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
      }
    }
  }
}

@Composable
private fun IncognitoNotice(onLeave: () -> Unit) {
  val colors = BrowseTheme.colors
  Column(Modifier.fillMaxWidth().padding(top = BrowseTokens.Space.xxl), verticalArrangement = Arrangement.spacedBy(BrowseTokens.Space.sm)) {
    Icon(IncognitoIcon, null, Modifier.size(BrowseTokens.Size.icon), tint = colors.textSecondary)
    Text("You’re browsing in incognito", style = MaterialTheme.typography.titleMedium, color = colors.textPrimary)
    Text(
      "Pages you view in incognito tabs won’t be saved to your history or recent searches, and " +
        "incognito tabs are gone once you close the app. Your tabs in other spaces aren’t affected.",
      style = MaterialTheme.typography.bodyMedium,
      color = colors.textSecondary,
    )
    TextButton(onClick = onLeave) { Text("Leave incognito") }
  }
}
