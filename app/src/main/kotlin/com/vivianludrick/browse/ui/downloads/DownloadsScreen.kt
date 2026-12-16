package com.vivianludrick.browse.ui.downloads

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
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
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.outlined.PlaylistRemove
import androidx.compose.material.icons.outlined.Replay
import androidx.compose.material.icons.outlined.SearchOff
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.InputChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.vivianludrick.browse.appContainer
import com.vivianludrick.browse.data.BrowserRepository
import com.vivianludrick.browse.data.collectSlice
import com.vivianludrick.browse.data.downloads.DownloadFilter
import com.vivianludrick.browse.data.downloads.DownloadProgress
import com.vivianludrick.browse.data.downloads.DownloadsController
import com.vivianludrick.browse.data.model.Download
import com.vivianludrick.browse.data.model.DownloadStatus
import com.vivianludrick.browse.ui.components.BrowseSearchBar
import com.vivianludrick.browse.ui.components.BrowseTopBar
import com.vivianludrick.browse.ui.components.EmptyState
import com.vivianludrick.browse.ui.components.MenuAction
import com.vivianludrick.browse.ui.components.OverflowMenu
import com.vivianludrick.browse.ui.components.SectionHeader
import com.vivianludrick.browse.ui.components.browseCard
import com.vivianludrick.browse.ui.theme.BrowseTheme
import com.vivianludrick.browse.ui.theme.BrowseTokens
import com.vivianludrick.browse.util.Format
import com.vivianludrick.browse.util.UrlUtil
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch


private sealed interface DownloadItem {
  val key: String

  data class Header(val label: String) : DownloadItem {
    override val key = "h:$label"
  }

  data class Row(val download: Download) : DownloadItem {
    override val key = download.id
  }
}

private val Download.isActive: Boolean get() = status in DownloadsController.ACTIVE

/** "Active" first, then one section per day (Format.dayLabel), newest first. */
private fun buildItems(downloads: List<Download>, now: Long): List<DownloadItem> {
  val out = ArrayList<DownloadItem>()
  val (active, done) = downloads.partition { it.isActive }
  if (active.isNotEmpty()) {
    out += DownloadItem.Header("Active")
    active.forEach { out += DownloadItem.Row(it) }
  }
  done.groupBy { Format.dayLabel(it.startedAt, now) }.forEach { (label, rows) ->
    out += DownloadItem.Header(label)
    rows.forEach { out += DownloadItem.Row(it) }
  }
  return out
}

@Composable
fun DownloadsScreen(onBack: () -> Unit, modifier: Modifier = Modifier) {
  val container = appContainer()
  val repository = container.repository
  val controller = container.downloads
  val context = LocalContext.current
  // Narrow reads: only the downloads list and the active profile (docs/ARCHITECTURE.md §3.1).
  val downloads by repository.collectSlice(identity = true) { it.downloads }
  val profileId by repository.collectSlice { it.activeProfileId }
  val snackbar = remember { SnackbarHostState() }
  val scope = rememberCoroutineScope()

  var query by rememberSaveable { mutableStateOf("") }
  var filter by rememberSaveable { mutableStateOf(DownloadFilter.ALL) }

  val all = remember(downloads, profileId) {
    downloads.filter { it.profileId == profileId }.sortedByDescending { it.startedAt }
  }
  val visible = remember(all, query, filter) {
    val q = query.trim()
    all.filter { filter.matches(it) && (q.isEmpty() || it.fileName.contains(q, ignoreCase = true)) }
  }
  val items = remember(visible) { buildItems(visible, repository.now()) }

  fun showMessage(text: String) {
    scope.launch { snackbar.showSnackbar(text) }
  }

  fun onOpen(download: Download) {
    when {
      download.status == DownloadStatus.COMPLETED ->
        if (!controller.open(download)) showMessage(unavailableMessage(download))
      download.status == DownloadStatus.FAILED || download.status == DownloadStatus.CANCELLED ->
        scope.launch {
          val verb = if (download.status == DownloadStatus.FAILED) "failed" else "was cancelled"
          val result = snackbar.showSnackbar("This download $verb", actionLabel = "Retry", duration = SnackbarDuration.Short)
          if (result == SnackbarResult.ActionPerformed) controller.retry(download)
        }
      else -> Unit
    }
  }

  val actions = DownloadActions(
    open = ::onOpen,
    share = { if (!controller.share(it)) showMessage(unavailableMessage(it)) },
    copyLink = { copyToClipboard(context, it.sourceUrl); if (Build.VERSION.SDK_INT < 33) showMessage("Link copied") },
    deleteFile = { controller.delete(it, deleteFile = true); showMessage("File deleted") },
    removeFromList = { d -> controller.delete(d, deleteFile = false); undoableRemoval(scope, snackbar, repository, d) },
    cancel = controller::cancel,
    retry = { controller.retry(it) },
  )

  Box(modifier.fillMaxSize().background(BrowseTheme.colors.canvas)) {
    Column(
      Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal))
    ) {
      BrowseTopBar("Downloads", onBack)
      BrowseSearchBar(
        query = query,
        onQueryChange = { query = it },
        placeholder = "Search downloads...",
        modifier = Modifier.padding(horizontal = BrowseTokens.Space.screen).padding(top = BrowseTokens.Space.sm),
        trailing = { FilterButton(filter, onSelect = { filter = it }) },
      )
      if (filter != DownloadFilter.ALL) {
        InputChip(
          selected = true,
          onClick = { filter = DownloadFilter.ALL },
          label = { Text(filter.label, style = MaterialTheme.typography.bodyMedium) },
          trailingIcon = { Icon(Icons.Rounded.Close, "Clear filter", Modifier.size(BrowseTokens.Size.iconXs)) },
          shape = BrowseTokens.Shape.pill,
          modifier = Modifier.padding(start = BrowseTokens.Space.screen, top = BrowseTokens.Space.sm),
        )
      }
      when {
        all.isEmpty() ->
          EmptyState(Icons.Outlined.Download, "No downloads yet", "Files you download will appear here.")
        visible.isEmpty() ->
          EmptyState(
            Icons.Outlined.SearchOff,
            "No matching downloads",
            if (query.isNotBlank()) "Nothing matches “${query.trim()}”." else "No ${filter.label.lowercase()} downloaded yet.",
          )
        else -> DownloadsList(items, actions, controller)
      }
    }
    SnackbarHost(
      snackbar,
      Modifier.align(Alignment.BottomCenter).windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal)),
    )
  }
}

private class DownloadActions(
  val open: (Download) -> Unit,
  val share: (Download) -> Unit,
  val copyLink: (Download) -> Unit,
  val deleteFile: (Download) -> Unit,
  val removeFromList: (Download) -> Unit,
  val cancel: (Download) -> Unit,
  val retry: (Download) -> Unit,
)

private fun unavailableMessage(download: Download): String =
  if (download.sample) "This is a sample file, so there's nothing to open" else "File not found"

private fun copyToClipboard(context: Context, text: String) {
  context.getSystemService(ClipboardManager::class.java)?.setPrimaryClip(ClipData.newPlainText("Link", text))
}

private fun undoableRemoval(scope: CoroutineScope, snackbar: SnackbarHostState, repository: BrowserRepository, download: Download) {
  scope.launch {
    val result = snackbar.showSnackbar("Removed from list", actionLabel = "Undo", duration = SnackbarDuration.Short)
    if (result == SnackbarResult.ActionPerformed) repository.restoreDownload(download)
  }
}

/** Re-inserts a row removed with "Remove from list" (the file was not touched). */
internal fun BrowserRepository.restoreDownload(download: Download) = update { s ->
  if (s.downloads.any { it.id == download.id }) s
  else s.copy(downloads = (s.downloads + download).sortedByDescending { it.startedAt })
}

@Composable
private fun FilterButton(filter: DownloadFilter, onSelect: (DownloadFilter) -> Unit) {
  var open by remember { mutableStateOf(false) }
  val colors = BrowseTheme.colors
  val active = filter != DownloadFilter.ALL
  Box {
    IconButton(
      onClick = { open = true },
      colors =
        if (active) IconButtonDefaults.iconButtonColors(containerColor = colors.field, contentColor = colors.accent)
        else IconButtonDefaults.iconButtonColors(contentColor = colors.textPrimary),
    ) {
      Icon(
        Icons.Rounded.Tune,
        if (active) "Filter downloads, showing ${filter.label}" else "Filter downloads",
        Modifier.size(BrowseTokens.Size.iconSmall),
      )
    }
    DropdownMenu(expanded = open, onDismissRequest = { open = false }, shape = BrowseTokens.Shape.md) {
      DownloadFilter.entries.forEach { option ->
        val selected = option == filter
        DropdownMenuItem(
          text = { Text(option.label, color = colors.textPrimary) },
          trailingIcon = if (selected) ({ Icon(Icons.Rounded.Check, "Selected", tint = colors.accent) }) else null,
          onClick = { open = false; onSelect(option) },
        )
      }
    }
  }
}

@Composable
private fun DownloadsList(items: List<DownloadItem>, actions: DownloadActions, controller: DownloadsController) {
  val bottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding() + BrowseTokens.Space.xxl
  LazyColumn(
    modifier = Modifier.fillMaxSize(),
    contentPadding = PaddingValues(start = BrowseTokens.Space.screen, end = BrowseTokens.Space.screen, bottom = bottom),
  ) {
    items(items, key = { it.key }, contentType = { it::class }) { item ->
      when (item) {
        is DownloadItem.Header ->
          SectionHeader(
            item.label,
            Modifier.animateItem().padding(top = BrowseTokens.Space.xxl, bottom = BrowseTokens.Space.md),
          )
        is DownloadItem.Row ->
          DownloadRow(item.download, actions, controller, Modifier.animateItem().padding(bottom = BrowseTokens.Space.md))
      }
    }
  }
}

@Composable
private fun DownloadRow(download: Download, actions: DownloadActions, controller: DownloadsController, modifier: Modifier = Modifier) {
  val colors = BrowseTheme.colors
  val active = download.isActive
  // Only active rows subscribe, each to its own entry: a poll tick recomposes just those rows.
  val progress =
    if (active) {
      val flow = remember(controller, download.id) { controller.progress.map { it[download.id] }.distinctUntilChanged() }
      flow.collectAsStateWithLifecycle(controller.progress.value[download.id]).value
    } else null
  Row(
    modifier
      .fillMaxWidth()
      .heightIn(min = BrowseTokens.Size.downloadRowMinHeight)
      .browseCard(BrowseTokens.Shape.md)
      .clickable(enabled = !active, role = Role.Button, onClickLabel = "Open") { actions.open(download) }
      .padding(start = BrowseTokens.Space.md, top = BrowseTokens.Space.md, bottom = BrowseTokens.Space.md),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    DownloadLeading(download)
    Spacer(Modifier.width(BrowseTokens.Space.md))
    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(BrowseTokens.Space.xxs)) {
      Text(
        download.fileName,
        style = MaterialTheme.typography.titleMedium,
        color = colors.textPrimary,
        maxLines = 1,
        overflow = TextOverflow.MiddleEllipsis,
      )
      Text(
        metaLine(download, progress),
        style = MaterialTheme.typography.bodyMedium,
        color = colors.textSecondary,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
      )
    }
    if (active) {
      Spacer(Modifier.width(BrowseTokens.Space.sm))
      ProgressRing(download, progress)
    }
    OverflowMenu(menuFor(download, actions), contentDescription = "More options for ${download.fileName}")
  }
}

/** [p]: live progress for active rows (falls back to the row's last snapshot). */
private fun metaLine(d: Download, p: DownloadProgress?): String {
  val bytes = p?.bytes ?: d.downloadedBytes
  val total = p?.totalBytes?.takeIf { it > 0 } ?: d.totalBytes
  val speed = p?.bytesPerSecond ?: 0L
  val host = UrlUtil.displayHost(d.sourceUrl).takeIf { it.isNotBlank() && UrlUtil.isWebUrl(d.sourceUrl) }
  val sep = Format.SEP
  return when (d.status) {
    DownloadStatus.PENDING -> listOfNotNull(sizeOrNull(total), "Waiting…").joinToString(sep)
    DownloadStatus.RUNNING -> {
      val progress = if (total > 0) "${Format.bytes(bytes)} / ${Format.bytes(total)}" else Format.bytes(bytes)
      if (speed > 0) progress + sep + Format.speed(speed) else progress
    }
    DownloadStatus.PAUSED -> {
      val progress = if (total > 0) "${Format.bytes(bytes)} / ${Format.bytes(total)}" else Format.bytes(bytes)
      progress + sep + "Paused"
    }
    DownloadStatus.COMPLETED -> listOfNotNull(sizeOrNull(d.totalBytes), host, "Completed").joinToString(sep)
    DownloadStatus.FAILED -> listOfNotNull(host, "Failed").joinToString(sep)
    DownloadStatus.CANCELLED -> listOfNotNull(host, "Cancelled").joinToString(sep)
  }
}

private fun sizeOrNull(bytes: Long): String? = if (bytes > 0) Format.bytes(bytes) else null

private fun menuFor(d: Download, a: DownloadActions): List<MenuAction> = buildList {
  when (d.status) {
    DownloadStatus.PENDING, DownloadStatus.RUNNING, DownloadStatus.PAUSED -> {
      add(MenuAction("Cancel", Icons.Rounded.Close, destructive = true) { a.cancel(d) })
      add(MenuAction("Copy link", Icons.Outlined.ContentCopy) { a.copyLink(d) })
    }
    DownloadStatus.COMPLETED -> {
      add(MenuAction("Open", Icons.AutoMirrored.Outlined.OpenInNew) { a.open(d) })
      add(MenuAction("Share", Icons.Outlined.Share) { a.share(d) })
      add(MenuAction("Copy link", Icons.Outlined.ContentCopy) { a.copyLink(d) })
      if (!d.sample) add(MenuAction("Delete file", Icons.Outlined.DeleteOutline, destructive = true) { a.deleteFile(d) })
      add(MenuAction("Remove from list", Icons.Outlined.PlaylistRemove) { a.removeFromList(d) })
    }
    DownloadStatus.FAILED, DownloadStatus.CANCELLED -> {
      add(MenuAction("Retry", Icons.Outlined.Replay) { a.retry(d) })
      add(MenuAction("Copy link", Icons.Outlined.ContentCopy) { a.copyLink(d) })
      add(MenuAction("Remove from list", Icons.Outlined.PlaylistRemove) { a.removeFromList(d) })
    }
  }
}

/** 40 dp ring, 3 dp `accent` stroke on `hairline`, percentage inside (DESIGN.md §9.5). */
@Composable
private fun ProgressRing(download: Download, progress: DownloadProgress?) {
  val colors = BrowseTheme.colors
  val total = progress?.totalBytes?.takeIf { it > 0 } ?: download.totalBytes
  val bytes = progress?.bytes ?: download.downloadedBytes
  val known = total > 0
  val fraction = if (known) (bytes.toFloat() / total).coerceIn(0f, 1f) else 0f
  Box(Modifier.size(BrowseTokens.Size.progressRing), contentAlignment = Alignment.Center) {
    if (known) {
      CircularProgressIndicator(
        progress = { fraction },
        modifier = Modifier.size(BrowseTokens.Size.progressRing),
        color = colors.accent,
        strokeWidth = BrowseTokens.Size.progressRingStroke,
        trackColor = colors.hairline,
        strokeCap = StrokeCap.Round,
        gapSize = 0.dp,
      )
      Text("${(fraction * 100).toInt()}%", style = MaterialTheme.typography.labelSmall, color = colors.accent, maxLines = 1)
    } else {
      CircularProgressIndicator(
        modifier = Modifier.size(BrowseTokens.Size.progressRing),
        color = colors.accent,
        strokeWidth = BrowseTokens.Size.progressRingStroke,
        trackColor = colors.hairline,
        strokeCap = StrokeCap.Round,
      )
    }
  }
}
