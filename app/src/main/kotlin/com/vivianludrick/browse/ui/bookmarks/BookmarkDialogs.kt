package com.vivianludrick.browse.ui.bookmarks

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.rounded.ArrowDropDown
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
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
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import com.vivianludrick.browse.data.model.Bookmark
import com.vivianludrick.browse.data.model.BookmarkFolder
import com.vivianludrick.browse.ui.theme.BrowseTheme
import com.vivianludrick.browse.ui.theme.BrowseTokens
import com.vivianludrick.browse.util.Format
import com.vivianludrick.browse.util.UrlUtil

/** Which dialog the Bookmarks screen is showing. */
internal sealed interface BookmarksDialog {
  /** New folder inside [parentId] (null = top level). */
  data class NewFolder(val parentId: String?) : BookmarksDialog
  data class RenameFolder(val folder: BookmarkFolder) : BookmarksDialog
  data class MoveFolder(val folder: BookmarkFolder) : BookmarksDialog
  data class DeleteFolder(val folder: BookmarkFolder, val count: Int, val subfolders: Int) : BookmarksDialog
  data class Edit(val bookmark: Bookmark) : BookmarksDialog
  data class Move(val bookmark: Bookmark) : BookmarksDialog
}

/** Single text field dialog: New folder / Rename folder. */
@Composable
internal fun FolderNameDialog(
  title: String,
  initial: String,
  confirmLabel: String,
  onDismiss: () -> Unit,
  onConfirm: (String) -> Unit,
) {
  var value by remember { mutableStateOf(TextFieldValue(initial, TextRange(0, initial.length))) }
  val focus = remember { FocusRequester() }
  val valid = value.text.isNotBlank()
  LaunchedEffect(Unit) { focus.requestFocus() }
  AlertDialog(
    onDismissRequest = onDismiss,
    title = { Text(title) },
    text = {
      OutlinedTextField(
        value = value,
        onValueChange = { value = it },
        label = { Text("Folder name") },
        singleLine = true,
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
        keyboardActions = KeyboardActions(onDone = { if (valid) onConfirm(value.text.trim()) }),
        modifier = Modifier.fillMaxWidth().focusRequester(focus),
      )
    },
    confirmButton = { TextButton(onClick = { onConfirm(value.text.trim()) }, enabled = valid) { Text(confirmLabel) } },
    dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
  )
}

@Composable
internal fun DeleteFolderDialog(folder: BookmarkFolder, count: Int, subfolders: Int, onDismiss: () -> Unit, onConfirm: () -> Unit) {
  val contents =
    listOfNotNull(
      Format.count(subfolders, "folder").takeIf { subfolders > 0 },
      Format.count(count, "bookmark").takeIf { count > 0 },
    ).joinToString(" and ")
  AlertDialog(
    onDismissRequest = onDismiss,
    title = { Text("Delete “${folder.name}”?") },
    text = {
      Text(
        if (contents.isEmpty()) "This empty folder will be deleted."
        else "The folder and the $contents inside it will be deleted. This can’t be undone."
      )
    },
    confirmButton = {
      TextButton(onClick = onConfirm) { Text("Delete", color = MaterialTheme.colorScheme.error) }
    },
    dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
  )
}

/** Edit title, URL and folder. [onSave] gets a normalised URL. */
@Composable
internal fun EditBookmarkDialog(
  bookmark: Bookmark,
  folders: List<BookmarkFolderOption>,
  searchUrlTemplate: String,
  onDismiss: () -> Unit,
  onSave: (title: String, url: String, folderId: String?) -> Unit,
) {
  var title by rememberSaveable { mutableStateOf(bookmark.title) }
  var url by rememberSaveable { mutableStateOf(bookmark.url) }
  var folderId by rememberSaveable { mutableStateOf(bookmark.folderId) }
  val urlValid = UrlUtil.looksLikeUrl(url)
  fun save() {
    if (!urlValid) return
    val normalised = UrlUtil.toUrl(url, searchUrlTemplate)
    onSave(title.trim().ifEmpty { UrlUtil.displayHost(normalised) }, normalised, folderId)
  }
  AlertDialog(
    onDismissRequest = onDismiss,
    title = { Text("Edit bookmark") },
    text = {
      Column(verticalArrangement = Arrangement.spacedBy(BrowseTokens.Space.md)) {
        OutlinedTextField(
          value = title,
          onValueChange = { title = it },
          label = { Text("Name") },
          singleLine = true,
          keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
          modifier = Modifier.fillMaxWidth(),
        )
        OutlinedTextField(
          value = url,
          onValueChange = { url = it },
          label = { Text("URL") },
          singleLine = true,
          isError = !urlValid,
          supportingText = if (!urlValid) ({ Text("Enter a valid web address") }) else null,
          keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Done),
          keyboardActions = KeyboardActions(onDone = { save() }),
          modifier = Modifier.fillMaxWidth(),
        )
        FolderPicker(selectedId = folderId, folders = folders, onSelect = { folderId = it })
      }
    },
    confirmButton = { TextButton(onClick = ::save, enabled = urlValid) { Text("Save") } },
    dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
  )
}

/** Read-only field that opens a dropdown of [options] ("Top level" first, folders by path). */
@Composable
private fun FolderPicker(selectedId: String?, folders: List<BookmarkFolderOption>, onSelect: (String?) -> Unit) {
  var expanded by remember { mutableStateOf(false) }
  val selectedName = folders.firstOrNull { it.folderId == selectedId }?.label ?: TOP_LEVEL_LABEL
  Box {
    OutlinedTextField(
      value = selectedName,
      onValueChange = {},
      readOnly = true,
      singleLine = true,
      label = { Text("Folder") },
      leadingIcon = { Icon(Icons.Outlined.Folder, null, tint = BrowseTheme.colors.textSecondary) },
      trailingIcon = { Icon(Icons.Rounded.ArrowDropDown, null) },
      modifier = Modifier.fillMaxWidth(),
    )
    // Read-only fields swallow taps; this overlay opens the menu instead.
    Box(
      Modifier.matchParentSize()
        .clickable(role = Role.DropdownList, onClickLabel = "Choose folder, $selectedName selected") { expanded = true }
    )
    DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }, shape = BrowseTokens.Shape.md) {
      folders.forEach { option ->
        DropdownMenuItem(
          text = { Text(option.label, maxLines = 1, overflow = TextOverflow.StartEllipsis) },
          onClick = { expanded = false; onSelect(option.folderId) },
        )
      }
    }
  }
}

/** Radio list of destinations ("Top level" first, folders by path); [current] is preselected. */
@Composable
internal fun MoveToFolderDialog(
  title: String,
  current: String?,
  options: List<BookmarkFolderOption>,
  onDismiss: () -> Unit,
  onMove: (folderId: String?) -> Unit,
) {
  var selected by rememberSaveable { mutableStateOf(current) }
  AlertDialog(
    onDismissRequest = onDismiss,
    title = { Text(title, maxLines = 2, overflow = TextOverflow.Ellipsis) },
    text = {
      Column(Modifier.selectableGroup().verticalScroll(rememberScrollState())) {
        options.forEach { option ->
          val id = option.folderId
          Row(
            Modifier.fillMaxWidth()
              .heightIn(min = BrowseTokens.Size.minTouch)
              .selectable(selected = selected == id, role = Role.RadioButton, onClick = { selected = id }),
            verticalAlignment = Alignment.CenterVertically,
          ) {
            RadioButton(selected = selected == id, onClick = null)
            Spacer(Modifier.width(BrowseTokens.Space.lg))
            // Long paths keep their end (the folder itself) visible.
            Text(
              option.label,
              style = MaterialTheme.typography.bodyLarge,
              maxLines = 1,
              overflow = TextOverflow.StartEllipsis,
            )
          }
        }
      }
    },
    confirmButton = {
      TextButton(onClick = { onMove(selected) }, enabled = selected != current) { Text("Move") }
    },
    dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
  )
}
