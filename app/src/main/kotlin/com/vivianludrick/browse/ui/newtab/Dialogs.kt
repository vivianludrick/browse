package com.vivianludrick.browse.ui.newtab

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import com.vivianludrick.browse.ui.theme.BrowseTheme
import com.vivianludrick.browse.ui.theme.BrowseTokens
import com.vivianludrick.browse.util.UrlUtil

/** Single-field name dialog (add / rename space, new / rename group). */
@Composable
internal fun NameDialog(
  title: String,
  label: String,
  confirmLabel: String,
  onConfirm: (String) -> Unit,
  onDismiss: () -> Unit,
  initial: String = "",
) {
  var value by remember { mutableStateOf(TextFieldValue(initial, TextRange(0, initial.length))) }
  val focus = remember { FocusRequester() }
  LaunchedEffect(Unit) { focus.requestFocus() }
  val valid = value.text.isNotBlank()
  val submit = { if (valid) { onConfirm(value.text.trim()); onDismiss() } }
  AlertDialog(
    onDismissRequest = onDismiss,
    containerColor = BrowseTheme.colors.card,
    title = { Text(title, style = MaterialTheme.typography.titleLarge) },
    text = {
      OutlinedTextField(
        value = value,
        onValueChange = { value = it },
        label = { Text(label) },
        singleLine = true,
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
        keyboardActions = KeyboardActions(onDone = { submit() }),
        modifier = Modifier.fillMaxWidth().focusRequester(focus),
      )
    },
    confirmButton = { TextButton(onClick = submit, enabled = valid) { Text(confirmLabel) } },
    dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
  )
}

/** Name + URL dialog for adding a pinned site. Name is optional (derived from the host). */
@Composable
internal fun AddPinDialog(onConfirm: (title: String, url: String) -> Unit, onDismiss: () -> Unit) {
  var name by rememberSaveable { mutableStateOf("") }
  var url by rememberSaveable { mutableStateOf("") }
  val focus = remember { FocusRequester() }
  LaunchedEffect(Unit) { focus.requestFocus() }
  val valid = UrlUtil.looksLikeUrl(url)
  val submit = {
    if (valid) {
      val full = UrlUtil.toUrl(url, "")
      onConfirm(name.trim().ifEmpty { UrlUtil.siteName(full) }, full)
      onDismiss()
    }
  }
  AlertDialog(
    onDismissRequest = onDismiss,
    containerColor = BrowseTheme.colors.card,
    title = { Text("Pin a site", style = MaterialTheme.typography.titleLarge) },
    text = {
      Column(verticalArrangement = Arrangement.spacedBy(BrowseTokens.Space.md)) {
        OutlinedTextField(
          value = name,
          onValueChange = { name = it },
          label = { Text("Name (optional)") },
          singleLine = true,
          keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
          modifier = Modifier.fillMaxWidth().focusRequester(focus),
        )
        OutlinedTextField(
          value = url,
          onValueChange = { url = it },
          label = { Text("Address") },
          placeholder = { Text("example.com") },
          singleLine = true,
          isError = url.isNotBlank() && !valid,
          keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Done),
          keyboardActions = KeyboardActions(onDone = { submit() }),
          modifier = Modifier.fillMaxWidth(),
        )
      }
    },
    confirmButton = { TextButton(onClick = submit, enabled = valid) { Text("Pin") } },
    dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
  )
}

/** Destructive confirmation. */
@Composable
internal fun ConfirmDialog(
  title: String,
  message: String,
  confirmLabel: String,
  onConfirm: () -> Unit,
  onDismiss: () -> Unit,
) {
  AlertDialog(
    onDismissRequest = onDismiss,
    containerColor = BrowseTheme.colors.card,
    title = { Text(title, style = MaterialTheme.typography.titleLarge) },
    text = { Text(message, style = MaterialTheme.typography.bodyMedium, color = BrowseTheme.colors.textSecondary) },
    confirmButton = {
      TextButton(onClick = { onConfirm(); onDismiss() }) { Text(confirmLabel, color = MaterialTheme.colorScheme.error) }
    },
    dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
  )
}
