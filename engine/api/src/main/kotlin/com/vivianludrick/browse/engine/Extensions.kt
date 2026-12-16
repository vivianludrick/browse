package com.vivianludrick.browse.engine

import android.graphics.Bitmap
import android.net.Uri
import kotlinx.coroutines.flow.StateFlow

/**
 * Web-extension management ([EngineCapability.EXTENSIONS]). Modeled on the WebExtensions API,
 * which GeckoView implements; System WebView has no extension support and exposes null.
 */
interface ExtensionManager {
  val installed: StateFlow<List<Extension>>

  suspend fun install(source: ExtensionSource): Result<Extension>

  suspend fun uninstall(extensionId: String): Result<Unit>

  suspend fun setEnabled(extensionId: String, enabled: Boolean): Result<Extension>

  /** Allow or deny an extension in private browsing. */
  suspend fun setAllowedInPrivate(extensionId: String, allowed: Boolean): Result<Extension>

  /** Toolbar/menu actions contributed by extensions (browser_action / page_action) for [session]. */
  fun actionsFor(session: EngineSession): StateFlow<List<ExtensionAction>>

  /** Open the extension's options page in [session], if it has one. */
  fun openOptions(extensionId: String, session: EngineSession)
}

sealed interface ExtensionSource {
  /** A remote package, e.g. an addons.mozilla.org .xpi URL. */
  data class Url(val url: String) : ExtensionSource

  /** A package picked by the user. */
  data class File(val uri: Uri) : ExtensionSource

  /** Shipped inside the app (e.g. assets/extensions/<dir>/manifest.json). */
  data class BuiltIn(val id: String, val assetPath: String) : ExtensionSource
}

data class Extension(
  val id: String,
  val name: String,
  val version: String,
  val description: String? = null,
  val enabled: Boolean,
  val allowedInPrivate: Boolean = false,
  val permissions: List<String> = emptyList(),
  val hasOptionsPage: Boolean = false,
  val iconUrl: String? = null,
)

data class ExtensionAction(
  val extensionId: String,
  val title: String,
  val icon: Bitmap?,
  val badgeText: String?,
  val enabled: Boolean,
  val onClick: () -> Unit,
)
