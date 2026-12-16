package com.vivianludrick.browse.ui.history

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.DeleteSweep
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.SearchOff
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.Today
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.vivianludrick.browse.data.collectSlice
import androidx.compose.runtime.produceState
import androidx.compose.runtime.rememberUpdatedState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import com.vivianludrick.browse.appContainer
import com.vivianludrick.browse.data.BrowserRepository
import com.vivianludrick.browse.data.model.HistoryEntry
import com.vivianludrick.browse.ui.components.BrowseSearchBar
import com.vivianludrick.browse.ui.components.BrowseTopBar
import com.vivianludrick.browse.ui.components.EmptyState
import com.vivianludrick.browse.ui.components.MenuAction
import com.vivianludrick.browse.ui.components.OverflowMenu
import com.vivianludrick.browse.ui.components.SiteIcon
import com.vivianludrick.browse.ui.components.browseCard
import com.vivianludrick.browse.ui.theme.BrowseTheme
import com.vivianludrick.browse.ui.theme.BrowseTokens
import com.vivianludrick.browse.util.Format
import com.vivianludrick.browse.util.UrlUtil
import java.time.LocalDate
import java.time.ZoneId
import kotlinx.coroutines.launch

/** Timeline geometry derived from tokens (DESIGN.md §9.6). */
internal object HistoryTokens {
  /** Rail centre: screen margin + half the node (x = 20 dp + 6 dp). */
  val railX: Dp get() = BrowseTokens.Space.screen + BrowseTokens.Size.timelineNode / 2
  /** Cards start [BrowseTokens.Size.timelineIndent] in from the timeline column. */
  val cardStart: Dp get() = BrowseTokens.Space.screen + BrowseTokens.Size.timelineIndent
}

private sealed interface HistoryItem {
  val key: String

  data class Header(val label: String, val isToday: Boolean, val isFirst: Boolean) : HistoryItem {
    override val key = "h:$label"
  }

  /** [title] and [meta] (display host + time) are precomputed off Main, not per recomposition. */
  data class Entry(val entry: HistoryEntry, val title: String, val meta: String, val isLast: Boolean) : HistoryItem {
    override val key = entry.id
  }
}

private enum class ClearRange(val label: String, val confirmText: String) {
  HOUR("Clear last hour", "the last hour"),
  TODAY("Clear today", "today"),
  ALL("Clear all", "all time"),
}

private fun buildItems(entries: List<HistoryEntry>, now: Long): List<HistoryItem> {
  val zone = ZoneId.systemDefault()
  val today = Format.localDate(now, zone)
  val yesterday = today.minusDays(1)
  val out = ArrayList<HistoryItem>(entries.size + 8)
  var lastDay: LocalDate? = null
  entries.forEachIndexed { index, e ->
    val day = Format.localDate(e.visitedAt, zone)
    if (day != lastDay) {
      out += HistoryItem.Header(Format.dayLabel(e.visitedAt, now, zone), isToday = day == today, isFirst = lastDay == null)
      lastDay = day
    }
    val time = if (day == today || day == yesterday) Format.time(e.visitedAt, zone) else Format.shortDate(e.visitedAt, zone)
    out +=
      HistoryItem.Entry(
        e,
        title = e.title.ifBlank { UrlUtil.displayUrl(e.url) },
        meta = UrlUtil.displayHost(e.url) + Format.SEP + time,
        isLast = index == entries.lastIndex,
      )
  }
  return out
}

/** The screen's content, built on Dispatchers.Default. [hasHistory]: the profile has any history. */
private class HistoryModel(val hasHistory: Boolean, val items: List<HistoryItem>)

private fun buildModel(history: List<HistoryEntry>, profileId: String, query: String, now: Long): HistoryModel {
  val all = history.filter { it.profileId == profileId }.sortedByDescending { it.visitedAt }
  val q = query.trim()
  val visible = if (q.isEmpty()) all else all.filter { it.title.contains(q, ignoreCase = true) || it.url.contains(q, ignoreCase = true) }
  return HistoryModel(all.isNotEmpty(), buildItems(visible, now))
}

@Composable
fun HistoryScreen(onBack: () -> Unit, onOpenUrl: (url: String, inNewTab: Boolean) -> Unit, modifier: Modifier = Modifier) {
  val repository = appContainer().repository
  val context = LocalContext.current
  val history by repository.collectSlice(identity = true) { it.history }
  val profileId by repository.collectSlice { it.activeProfileId }
  val profileName by repository.collectSlice { it.activeProfile?.name }
  val snackbar = remember { SnackbarHostState() }
  val scope = rememberCoroutineScope()

  var query by rememberSaveable { mutableStateOf("") }
  var pendingClear by rememberSaveable { mutableStateOf<ClearRange?>(null) }

  // Filtering, grouping and formatting run off Main; the previous result stays up meanwhile.
  val model by
    produceState<HistoryModel?>(null, history, profileId, query) {
      value = withContext(Dispatchers.Default) { buildModel(history, profileId, query, repository.now()) }
    }

  fun showMessage(text: String) {
    scope.launch { snackbar.showSnackbar(text) }
  }

  // One stable instance, so rows can skip recomposition.
  val currentOnOpenUrl by rememberUpdatedState(onOpenUrl)
  val actions = remember(repository, context, scope, snackbar) {
    HistoryActions(
      open = { currentOnOpenUrl(it.url, false) },
      openInNewTab = { currentOnOpenUrl(it.url, true) },
      copyLink = { copyToClipboard(context, it.url); if (Build.VERSION.SDK_INT < 33) showMessage("Link copied") },
      share = { if (!shareUrl(context, it)) showMessage("No app can share this link") },
      delete = { entry ->
        repository.deleteHistory(entry.id)
        scope.launch {
          val result = snackbar.showSnackbar("Removed from history", actionLabel = "Undo", duration = SnackbarDuration.Short)
          if (result == SnackbarResult.ActionPerformed) repository.restoreHistory(entry)
        }
      },
    )
  }

  Box(modifier.fillMaxSize().background(BrowseTheme.colors.canvas)) {
    Column(
      Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal))
    ) {
      BrowseTopBar("History", onBack)
      BrowseSearchBar(
        query = query,
        onQueryChange = { query = it },
        placeholder = "Search history...",
        modifier = Modifier.padding(horizontal = BrowseTokens.Space.screen).padding(top = BrowseTokens.Space.sm),
        trailing = { ClearMenuButton(enabled = model?.hasHistory == true, onSelect = { pendingClear = it }) },
      )
      val m = model
      when {
        m == null -> Unit // first build in progress (a frame or two)
        !m.hasHistory -> EmptyState(Icons.Outlined.History, "No history yet", "Pages you visit will appear here.")
        m.items.isEmpty() ->
          EmptyState(Icons.Outlined.SearchOff, "No results", "Nothing in your history matches “${query.trim()}”.")
        else -> Timeline(m.items, actions)
      }
    }
    SnackbarHost(
      snackbar,
      Modifier.align(Alignment.BottomCenter).windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal)),
    )
  }

  pendingClear?.let { range ->
    val spaceName = profileName ?: "this profile"
    AlertDialog(
      onDismissRequest = { pendingClear = null },
      title = { Text("Clear history?") },
      text = { Text("This removes $spaceName history from ${range.confirmText}. It can't be undone.") },
      confirmButton = {
        TextButton(onClick = {
          repository.clearHistory(profileId, since = range.since(repository.now()))
          pendingClear = null
        }) { Text("Clear", color = MaterialTheme.colorScheme.error) }
      },
      dismissButton = { TextButton(onClick = { pendingClear = null }) { Text("Cancel") } },
      containerColor = BrowseTheme.colors.card,
    )
  }
}

private fun ClearRange.since(now: Long): Long =
  when (this) {
    ClearRange.HOUR -> now - 60 * 60 * 1000L
    ClearRange.TODAY -> {
      val zone = ZoneId.systemDefault()
      Format.localDate(now, zone).atStartOfDay(zone).toInstant().toEpochMilli()
    }
    ClearRange.ALL -> 0L
  }

@androidx.compose.runtime.Stable
private class HistoryActions(
  val open: (HistoryEntry) -> Unit,
  val openInNewTab: (HistoryEntry) -> Unit,
  val copyLink: (HistoryEntry) -> Unit,
  val share: (HistoryEntry) -> Unit,
  val delete: (HistoryEntry) -> Unit,
)

/** Re-inserts an entry removed with Delete (snackbar Undo). */
internal fun BrowserRepository.restoreHistory(entry: HistoryEntry) = update { s ->
  if (s.history.any { it.id == entry.id }) s
  else s.copy(history = (s.history + entry).sortedByDescending { it.visitedAt })
}

private fun copyToClipboard(context: Context, text: String) {
  context.getSystemService(ClipboardManager::class.java)?.setPrimaryClip(ClipData.newPlainText("Link", text))
}

private fun shareUrl(context: Context, entry: HistoryEntry): Boolean {
  val send =
    Intent(Intent.ACTION_SEND)
      .setType("text/plain")
      .putExtra(Intent.EXTRA_TEXT, entry.url)
      .putExtra(Intent.EXTRA_SUBJECT, entry.title)
  return try {
    context.startActivity(Intent.createChooser(send, null).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    true
  } catch (e: ActivityNotFoundException) {
    false
  }
}

@Composable
private fun ClearMenuButton(enabled: Boolean, onSelect: (ClearRange) -> Unit) {
  var open by remember { mutableStateOf(false) }
  val colors = BrowseTheme.colors
  Box {
    IconButton(onClick = { open = true }, enabled = enabled) {
      Icon(Icons.Rounded.Tune, "Clear history options", Modifier.size(BrowseTokens.Size.iconSmall), tint = if (enabled) colors.textPrimary else colors.textTertiary)
    }
    DropdownMenu(expanded = open, onDismissRequest = { open = false }, shape = BrowseTokens.Shape.md) {
      ClearRange.entries.forEach { range ->
        val icon = when (range) {
          ClearRange.HOUR -> Icons.Outlined.Schedule
          ClearRange.TODAY -> Icons.Outlined.Today
          ClearRange.ALL -> Icons.Outlined.DeleteSweep
        }
        DropdownMenuItem(
          text = { Text(range.label, color = colors.textPrimary) },
          leadingIcon = { Icon(icon, null, tint = colors.textPrimary) },
          onClick = { open = false; onSelect(range) },
        )
      }
    }
  }
}

@Composable
private fun Timeline(items: List<HistoryItem>, actions: HistoryActions) {
  val bottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding() + BrowseTokens.Space.xxl
  LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = bottom)) {
    items(items, key = { it.key }, contentType = { it::class }) { item ->
      when (item) {
        is HistoryItem.Header -> DayHeader(item, Modifier.animateItem())
        is HistoryItem.Entry -> HistoryRow(item, actions, Modifier.animateItem())
      }
    }
  }
}

/** Draws the 2 dp `hairline` rail at x = [HistoryTokens.railX] from [fromY] to [toY]. */
private fun DrawScope.rail(color: androidx.compose.ui.graphics.Color, fromY: Float, toY: Float) {
  if (toY <= fromY) return
  val x = HistoryTokens.railX.toPx()
  drawLine(color, Offset(x, fromY), Offset(x, toY), strokeWidth = BrowseTokens.Size.timelineRail.toPx())
}

@Composable
private fun DayHeader(header: HistoryItem.Header, modifier: Modifier = Modifier) {
  val colors = BrowseTheme.colors
  val top = BrowseTokens.Space.xxl
  val bottom = BrowseTokens.Space.md
  Row(
    modifier
      .fillMaxWidth()
      .drawBehind {
        // The first header starts the rail at its node; every other header continues it.
        val centreY = top.toPx() + (size.height - top.toPx() - bottom.toPx()) / 2f
        rail(colors.hairline, if (header.isFirst) centreY else 0f, size.height)
      }
      .padding(start = BrowseTokens.Space.screen, top = top, bottom = bottom, end = BrowseTokens.Space.screen),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    DayNode(header.isToday)
    Spacer(Modifier.width(BrowseTokens.Space.md))
    Text(header.label, style = MaterialTheme.typography.titleMedium, color = colors.textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
  }
}

/** 12 dp ring node: filled `accent` with a white centre for Today, outline ring otherwise. */
@Composable
private fun DayNode(isToday: Boolean) {
  val colors = BrowseTheme.colors
  Box(
    Modifier.size(BrowseTokens.Size.timelineNode).drawBehind {
      val r = size.minDimension / 2f
      if (isToday) {
        drawCircle(colors.accent, r)
        drawCircle(colors.card, r - BrowseTokens.Size.timelineTodayRing.toPx())
      } else {
        val stroke = BrowseTokens.Size.timelineDayRing.toPx()
        drawCircle(colors.canvas, r)
        drawCircle(colors.textTertiary, r - stroke / 2f, style = Stroke(stroke))
      }
    }
  )
}

@Composable
private fun HistoryRow(item: HistoryItem.Entry, actions: HistoryActions, modifier: Modifier = Modifier) {
  val colors = BrowseTheme.colors
  val entry = item.entry
  val gap = BrowseTokens.Size.historyCardGap
  Box(
    modifier
      .fillMaxWidth()
      .drawBehind {
        // The last row ends the rail at its card's bottom edge; others run through the gap.
        rail(colors.hairline, 0f, if (item.isLast) size.height - gap.toPx() else size.height)
      }
      .padding(start = HistoryTokens.cardStart, end = BrowseTokens.Space.screen, bottom = gap)
  ) {
    Row(
      Modifier.fillMaxWidth()
        .heightIn(min = BrowseTokens.Size.historyRowMinHeight)
        .browseCard(BrowseTokens.Shape.md)
        .clickable(role = Role.Button, onClickLabel = "Open", onClick = remember(entry, actions) { { actions.open(entry) } })
        .padding(start = BrowseTokens.Space.md, top = BrowseTokens.Space.sm, bottom = BrowseTokens.Space.sm),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      Box(
        Modifier.size(BrowseTokens.Size.iconTile).background(colors.iconTile, BrowseTokens.Shape.sm),
        contentAlignment = Alignment.Center,
      ) {
        SiteIcon(entry.url, BrowseTokens.Size.favicon, label = entry.title)
      }
      Spacer(Modifier.width(BrowseTokens.Space.md))
      Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(BrowseTokens.Space.xxs)) {
        Text(item.title, style = MaterialTheme.typography.titleSmall, color = colors.textPrimary, maxLines = 2, overflow = TextOverflow.Ellipsis)
        Text(item.meta, style = MaterialTheme.typography.bodySmall, color = colors.textSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
      }
      val menu =
        remember(entry, actions) {
          listOf(
            MenuAction("Open in new tab", Icons.AutoMirrored.Outlined.OpenInNew) { actions.openInNewTab(entry) },
            MenuAction("Copy link", Icons.Outlined.ContentCopy) { actions.copyLink(entry) },
            MenuAction("Share", Icons.Outlined.Share) { actions.share(entry) },
            MenuAction("Delete", Icons.Outlined.DeleteOutline, destructive = true) { actions.delete(entry) },
          )
        }
      OverflowMenu(
        menu,
        contentDescription = "More options for ${entry.title}",
      )
    }
  }
}
