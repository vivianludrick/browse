package com.vivianludrick.browse.engine.webview

import android.util.Log
import android.webkit.CookieManager
import android.webkit.GeolocationPermissions
import android.webkit.WebStorage
import androidx.webkit.Profile
import androidx.webkit.ProfileStore
import com.vivianludrick.browse.engine.BrowsingDataType
import com.vivianludrick.browse.engine.EngineStorage
import com.vivianludrick.browse.engine.StorageProfile
import kotlin.coroutines.resume
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext

/**
 * Storage containers backed by androidx.webkit profiles (`ProfileStore` / `Profile`). Without
 * MULTI_PROFILE every profile maps to the process-wide CookieManager / WebStorage, and
 * [delete] of a Named/Private container is a no-op (deleting would wipe the shared jar).
 */
internal class WebViewStorage(private val engine: SystemWebViewEngine) : EngineStorage {

  /** Must be called on the main thread. */
  private fun webkitProfile(profile: StorageProfile): Profile? {
    if (!engine.multiProfile) return null
    val name = engine.profileName(profile) ?: Profile.DEFAULT_PROFILE_NAME
    return runCatching { ProfileStore.getInstance().getOrCreateProfile(name) }.getOrNull()
  }

  private fun cookieManager(profile: StorageProfile): CookieManager =
    webkitProfile(profile)?.cookieManager ?: CookieManager.getInstance()

  override fun cookieHeader(url: String, profile: StorageProfile): String? =
    runCatching { cookieManager(profile).getCookie(url) }.getOrNull()

  override suspend fun clearData(profile: StorageProfile, types: Set<BrowsingDataType>) =
    withContext(Dispatchers.Main) {
      val p = webkitProfile(profile)
      if (BrowsingDataType.COOKIES in types) {
        val cm = p?.cookieManager ?: CookieManager.getInstance()
        suspendCancellableCoroutine { cont -> cm.removeAllCookies { cont.resume(Unit) } }
        cm.flush()
      }
      if (BrowsingDataType.SITE_STORAGE in types) (p?.webStorage ?: WebStorage.getInstance()).deleteAllData()
      if (BrowsingDataType.PERMISSIONS in types) (p?.geolocationPermissions ?: GeolocationPermissions.getInstance()).clearAll()
      // CACHE: WebView only exposes clearCache() on a live WebView instance (and it is not
      // per-profile); deleting the profile is the way to drop a container's cache.
    }

  override suspend fun delete(profile: StorageProfile) {
    if (profile is StorageProfile.Default) {
      clearData(profile, BrowsingDataType.entries.toSet())
      return
    }
    val name = engine.profileName(profile) ?: return
    withContext(Dispatchers.Main) {
      // WebView.destroy() releases a profile asynchronously; retry while it is reported in use.
      repeat(DELETE_ATTEMPTS) { attempt ->
        try {
          ProfileStore.getInstance().deleteProfile(name)
          return@withContext
        } catch (e: IllegalStateException) {
          delay(DELETE_RETRY_MS * (attempt + 1))
        } catch (e: RuntimeException) {
          Log.w(TAG, "Could not delete WebView profile $name", e)
          return@withContext
        }
      }
      Log.w(TAG, "WebView profile $name still in use; not deleted")
    }
  }

  private companion object {
    const val TAG = "WebViewStorage"
    const val DELETE_ATTEMPTS = 6
    const val DELETE_RETRY_MS = 250L
  }
}
