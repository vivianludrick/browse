package com.vivianludrick.browse

import android.app.Application
import android.content.pm.ApplicationInfo
import android.os.StrictMode
import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.ui.platform.LocalContext
import com.vivianludrick.browse.data.AppContainer

class BrowseApplication : Application() {
  val container: AppContainer by lazy { AppContainer(this) }

  override fun onCreate() {
    super.onCreate()
    // Debuggable builds log any disk/network access on the main thread (docs/ARCHITECTURE.md §3.6).
    if (applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE != 0) {
      StrictMode.setThreadPolicy(StrictMode.ThreadPolicy.Builder().detectDiskReads().detectDiskWrites().detectNetwork().penaltyLog().build())
      StrictMode.setVmPolicy(StrictMode.VmPolicy.Builder().detectLeakedClosableObjects().detectActivityLeaks().penaltyLog().build())
    }
  }
}

val Context.appContainer: AppContainer get() = (applicationContext as BrowseApplication).container

/** Access the app-wide container from composables. */
@Composable
@ReadOnlyComposable
fun appContainer(): AppContainer = LocalContext.current.appContainer
