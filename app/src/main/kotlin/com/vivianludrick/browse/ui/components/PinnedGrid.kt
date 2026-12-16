package com.vivianludrick.browse.ui.components

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.vivianludrick.browse.data.model.Site
import com.vivianludrick.browse.ui.theme.BrowseTheme
import com.vivianludrick.browse.ui.theme.BrowseTokens

/**
 * 4-column grid of pinned/favourite tiles (DESIGN.md §9.3). Not lazy: embed inside a LazyColumn
 * item. In [editMode] each tile shows a remove badge and an "Add" tile is appended.
 */
@Composable
fun PinnedGrid(
  sites: List<Site>,
  onClick: (Site) -> Unit,
  modifier: Modifier = Modifier,
  onLongClick: ((Site) -> Unit)? = null,
  editMode: Boolean = false,
  onRemove: (Site) -> Unit = {},
  onAdd: (() -> Unit)? = null,
  columns: Int = 4,
) {
  val cells: List<Site?> = if (editMode && onAdd != null) sites + null else sites
  Column(modifier, verticalArrangement = Arrangement.spacedBy(BrowseTokens.Space.gutter)) {
    cells.chunked(columns).forEach { row ->
      Row(horizontalArrangement = Arrangement.spacedBy(BrowseTokens.Space.gutter)) {
        row.forEach { site ->
          val cellModifier = Modifier.weight(1f)
          if (site == null) AddTile(onAdd ?: {}, cellModifier)
          else PinnedTile(site, { onClick(site) }, cellModifier, onLongClick?.let { { it(site) } }, editMode, { onRemove(site) })
        }
        repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
      }
    }
  }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun PinnedTile(
  site: Site,
  onClick: () -> Unit,
  modifier: Modifier = Modifier,
  onLongClick: (() -> Unit)? = null,
  editMode: Boolean = false,
  onRemove: () -> Unit = {},
) {
  Box(modifier) {
    Column(
      Modifier.fillMaxWidth()
        .aspectRatio(1.1f)
        .heightIn(min = BrowseTokens.Size.pinnedTileMinHeight)
        .browseCard(BrowseTokens.Shape.md)
        .combinedClickable(onClick = onClick, onLongClick = onLongClick, onClickLabel = site.title)
        .padding(horizontal = BrowseTokens.Space.xs),
      horizontalAlignment = Alignment.CenterHorizontally,
      verticalArrangement = Arrangement.Center,
    ) {
      SiteIcon(site.url, BrowseTokens.Size.pinnedIcon, label = site.title)
      Spacer(Modifier.size(BrowseTokens.Space.xs))
      Text(
        site.title,
        style = MaterialTheme.typography.labelMedium,
        color = BrowseTheme.colors.textPrimary,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
      )
    }
    if (editMode) {
      Box(
        Modifier.align(Alignment.TopEnd)
          .offset(6.dp, (-6).dp)
          .size(22.dp)
          .clip(BrowseTokens.Shape.circle)
          .background(BrowseTheme.colors.textSecondary)
          .combinedClickable(onClick = onRemove, onClickLabel = "Remove ${site.title}"),
        contentAlignment = Alignment.Center,
      ) {
        Icon(Icons.Rounded.Close, "Remove ${site.title}", Modifier.size(14.dp), tint = BrowseTheme.colors.card)
      }
    }
  }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun AddTile(onClick: () -> Unit, modifier: Modifier) {
  Column(
    modifier.aspectRatio(1.1f)
      .clip(BrowseTokens.Shape.md)
      .background(BrowseTheme.colors.field)
      .combinedClickable(onClick = onClick, onClickLabel = "Add pinned site"),
    horizontalAlignment = Alignment.CenterHorizontally,
    verticalArrangement = Arrangement.Center,
  ) {
    Icon(Icons.Rounded.Add, null, tint = BrowseTheme.colors.textSecondary)
    Text("Add", style = MaterialTheme.typography.labelMedium, color = BrowseTheme.colors.textSecondary)
  }
}
