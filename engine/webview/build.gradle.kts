// Android System WebView implementation of :engine:api.
plugins {
  alias(libs.plugins.android.library)
}

android {
  namespace = "com.vivianludrick.browse.engine.webview"
  compileSdk = 37
  defaultConfig { minSdk = 24 }
  compileOptions {
    sourceCompatibility = JavaVersion.VERSION_17
    targetCompatibility = JavaVersion.VERSION_17
  }
}

kotlin { jvmToolchain(17) }

dependencies {
  api(project(":engine:api"))
  implementation(libs.androidx.core.ktx)
  implementation(libs.androidx.webkit)
}
