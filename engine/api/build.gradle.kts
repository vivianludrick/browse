// The engine contract. Pure interfaces and data types: no WebView, no GeckoView, no Compose.
// The app's UI layer may only depend on this module.
plugins {
  alias(libs.plugins.android.library)
}

android {
  namespace = "com.vivianludrick.browse.engine"
  compileSdk = 37
  defaultConfig { minSdk = 24 }
  compileOptions {
    sourceCompatibility = JavaVersion.VERSION_17
    targetCompatibility = JavaVersion.VERSION_17
  }
}

kotlin { jvmToolchain(17) }

dependencies {
  api(libs.kotlinx.coroutines.android)
}
