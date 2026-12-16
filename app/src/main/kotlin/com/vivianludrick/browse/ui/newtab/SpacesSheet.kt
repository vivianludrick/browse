package com.vivianludrick.browse.ui.newtab

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import com.vivianludrick.browse.data.BrowserRepository
import com.vivianludrick.browse.data.collectSlice
import androidx.compose.runtime.Immutable
import com.vivianludrick.browse.data.model.Profile
import com.vivianludrick.browse.ui.components.DragHandle
import com.vivianludrick.browse.ui.theme.BrowseTheme
import com.vivianludrick.browse.ui.theme.BrowseTokens
import com.vivianludrick.browse.util.Format

/**
 * Spaces sheet: list of profiles (gradient swatch, name, tab count, check on the active one) plus
 * the incognito space. Supports add, rename and delete (delete confirms, and is disabled when only
 * one profile remains).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SpacesSheet(repository: BrowserRepository, onDismiss: () -> Unit) {
  val state by repository.collectSlice { s ->
    SpacesSheetSlice(
      profiles = s.profiles,
      tabCounts = s.tabs.filter { !it.incognito }.groupingBy { it.profileId }.eachCount(),
      incognitoTabs = s.tabs.count { it.incognito },
      incognito = s.incognito,
      activeProfileId = s.activeProfileId,
    )
  }
  val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
  var adding by remember { mutableStateOf(false) }
  var renaming by remember { mutableStateOf<Profile?>(null) }
  var deleting by remember { mutableStateOf<Profile?>(null) }
  val colors = BrowseTheme.colors

  ModalBottomSheet(
    onDismissRequest = onDismiss,
    sheetState = sheetState,
    shape = BrowseTokens.Shape.sheetTop,
    containerColor = colors.card,
    scrimColor = Color.Black.copy(alpha = BrowseTokens.Elevation.scrimAlpha),
    dragHandle = { DragHandle() },
  ) {
    Column(
      Modifier.fillMaxWidth()
        .verticalScroll(rememberScrollState())
        .padding(start = BrowseTokens.Space.xl, end = BrowseTokens.Space.xl, bottom = BrowseTokens.Space.xxl)
    ) {
      Text("Spaces", style = MaterialTheme.typography.titleLarge, color = colors.textPrimary)
      Spacer(Modifier.size(BrowseTokens.Space.md))
      state.profiles.forEach { profile ->
        SpaceRow(
          name = profile.name,
          meta = Format.count(state.tabsOf(profile.id), "tab"),
          swatch = { ProfileSwatch(gradientFor(profile.gradientIndex)) },
          selected = !state.incognito && profile.id == state.activeProfileId,
          onClick = { repository.switchProfile(profile.id); onDismiss() },
          menu = {
            SpaceMenu(
              name = profile.name,
              canDelete = state.profiles.size > 1,
              onRename = { renaming = profile },
              onDelete = { deleting = profile },
            )
          },
        )
      }
      SpaceRow(
        name = "Incognito",
        meta = Format.count(state.incognitoTabs, "tab") + Format.SEP + "Not saved",
        swatch = { ProfileSwatch(BrowseTokens.incognitoGradient) },
        selected = state.incognito,
        onClick = { repository.setIncognito(true); onDismiss() },
      )
      SpaceRow(
        name = "Add space",
        meta = null,
        swatch = {
          Box(
            Modifier.size(BrowseTokens.Size.profileSwatch).clip(BrowseTokens.Shape.circle).background(colors.field),
            contentAlignment = Alignment.Center,
          ) {
            Icon(Icons.Rounded.Add, null, Modifier.size(BrowseTokens.Size.iconSmall), tint = colors.textPrimary)
          }
        },
        selected = false,
        onClick = { adding = true },
      )
    }
  }

  if (adding) {
    NameDialog(
      title = "New space",
      label = "Name",
      confirmLabel = "Create",
      onConfirm = { name -> repository.switchProfile(repository.addProfile(name)) },
      onDismiss = { adding = false },
    )
  }
  renaming?.let { profile ->
    NameDialog(
      title = "Rename space",
      label = "Name",
      confirmLabel = "Rename",
      initial = profile.name,
      onConfirm = { repository.renameProfile(profile.id, it) },
      onDismiss = { renaming = null },
    )
  }
  deleting?.let { profile ->
    val tabCount = state.tabsOf(profile.id)
    ConfirmDialog(
      title = "Delete “${profile.name}”?",
      message =
        "This permanently removes the space with its ${Format.count(tabCount, "tab")}, pinned sites, " +
          "history, bookmarks and download list.",
      confirmLabel = "Delete",
      onConfirm = { repository.deleteProfile(profile.id) },
      onDismiss = { deleting = null },
    )
  }
}

/** What the sheet renders: changes only when profiles, tab counts or the active space change. */
@Immutable
private data class SpacesSheetSlice(
  val profiles: List<Profile>,
  val tabCounts: Map<String, Int>,
  val incognitoTabs: Int,
  val incognito: Boolean,
  val activeProfileId: String,
) {
  fun tabsOf(profileId: String): Int = tabCounts[profileId] ?: 0
}

@Composable
private fun SpaceRow(
  name: String,
  meta: String?,
  swatch: @Composable () -> Unit,
  selected: Boolean,
  onClick: () -> Unit,
  menu: (@Composable () -> Unit)? = null,
) {
  val colors = BrowseTheme.colors
  Row(
    Modifier.fillMaxWidth()
      .heightIn(min = BrowseTokens.Size.historyRowMinHeight)
      .clip(BrowseTokens.Shape.md)
      .clickable(role = Role.Button, onClick = onClick)
      .padding(vertical = BrowseTokens.Space.sm),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    swatch()
    Spacer(Modifier.width(BrowseTokens.Space.lg))
    Column(Modifier.weight(1f)) {
      Text(name, style = MaterialTheme.typography.titleMedium, color = colors.textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
      if (meta != null) {
        Text(meta, style = MaterialTheme.typography.bodySmall, color = colors.textSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
      }
    }
    if (selected) {
      Icon(Icons.Rounded.Check, "Current space", Modifier.size(BrowseTokens.Size.icon), tint = colors.accent)
    }
    if (menu != null) menu() else Spacer(Modifier.width(BrowseTokens.Size.minTouch))
  }
}

@Composable
private fun SpaceMenu(name: String, canDelete: Boolean, onRename: () -> Unit, onDelete: () -> Unit) {
  var open by remember { mutableStateOf(false) }
  val colors = BrowseTheme.colors
  Box {
    IconButton(onClick = { open = true }) {
      Icon(Icons.Rounded.MoreVert, "Options for $name", tint = colors.textSecondary)
    }
    DropdownMenu(expanded = open, onDismissRequest = { open = false }, shape = BrowseTokens.Shape.md) {
      DropdownMenuItem(
        text = { Text("Rename") },
        leadingIcon = { Icon(Icons.Rounded.Edit, null) },
        onClick = { open = false; onRename() },
      )
      DropdownMenuItem(
        text = { Text(if (canDelete) "Delete" else "Delete (last space)") },
        leadingIcon = { Icon(Icons.Rounded.DeleteOutline, null) },
        enabled = canDelete,
        colors =
          androidx.compose.material3.MenuDefaults.itemColors(
            textColor = MaterialTheme.colorScheme.error,
            leadingIconColor = MaterialTheme.colorScheme.error,
          ),
        onClick = { open = false; onDelete() },
      )
    }
  }
}
