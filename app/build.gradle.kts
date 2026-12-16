plugins {
  alias(libs.plugins.android.application)
  alias(libs.plugins.compose.compiler)
  alias(libs.plugins.kotlin.serialization)
  alias(libs.plugins.baselineprofile)
}

android {
  namespace = "com.vivianludrick.browse"
  compileSdk = 37
  defaultConfig {
    applicationId = "com.vivianludrick.browse"
    minSdk = 24
    targetSdk = 37
    versionCode = 1
    versionName = "1.0"
  }

  buildTypes {
    release {
      isMinifyEnabled = true
      isShrinkResources = true
      proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
    }
    // Release performance on a dev device: same R8/minify as release, not debuggable, signed with
    // the local debug key so it installs over the debug build. Judge animation smoothness here,
    // never in debug (Compose runs much slower there). `mise run run-profile`.
    // Clean install next to the real app (sample data only), for README screenshots / demos:
    // ./gradlew :app:installDemo. Never touches the user's own browsing data.
    create("demo") {
      initWith(getByName("debug"))
      applicationIdSuffix = ".demo"
      matchingFallbacks += listOf("debug")
    }
    create("profile") {
      initWith(getByName("release"))
      signingConfig = signingConfigs.getByName("debug")
      matchingFallbacks += listOf("release")
    }
  }
  compileOptions {
    sourceCompatibility = JavaVersion.VERSION_17
    targetCompatibility = JavaVersion.VERSION_17
    isCoreLibraryDesugaringEnabled = true
  }
  buildFeatures {
    compose = true
    aidl = false
    buildConfig = false
    shaders = false
  }

  packaging {
    resources {
      excludes += "/META-INF/{AL2.0,LGPL2.1}"
    }
  }
}

kotlin {
  jvmToolchain(17)
}

// Generated profiles go to src/main/generated so every optimized build (profile + release) ships them.
baselineProfile { mergeIntoMain = true }

composeCompiler {
  // Immutable models are declared stable so unchanged rows/cards skip recomposition.
  stabilityConfigurationFiles.add(rootProject.layout.projectDirectory.file("compose_stability.conf"))
  // Stability/skippability reports on demand: `mise run compose-reports`.
  if (providers.gradleProperty("composeReports").isPresent) {
    reportsDestination = layout.buildDirectory.dir("compose_compiler")
    metricsDestination = layout.buildDirectory.dir("compose_compiler")
  }
}

dependencies {
  val composeBom = platform(libs.androidx.compose.bom)
  implementation(composeBom)
  androidTestImplementation(composeBom)

  // Core Android dependencies
  implementation(libs.androidx.core.ktx)
  implementation(libs.androidx.lifecycle.runtime.ktx)
  implementation(libs.androidx.activity.compose)

  // Arch Components
  implementation(libs.androidx.lifecycle.runtime.compose)
  implementation(libs.androidx.lifecycle.viewmodel.compose)

  // Compose
  implementation(libs.androidx.compose.ui)
  implementation(libs.androidx.compose.ui.tooling.preview)
  implementation(libs.androidx.compose.material3)
  // Composable names in system traces (only active while a trace is recording).
  implementation(libs.androidx.compose.runtime.tracing)
  // Tooling
  debugImplementation(libs.androidx.compose.ui.tooling)
  // Instrumented tests
  androidTestImplementation(libs.androidx.compose.ui.test.junit4)
  debugImplementation(libs.androidx.compose.ui.test.manifest)

  // Local tests: jUnit, coroutines, Android runner
  testImplementation(libs.junit)
  testImplementation(libs.kotlinx.coroutines.test)

  // Instrumented tests: jUnit rules and runners
  androidTestImplementation(libs.androidx.test.core)
  androidTestImplementation(libs.androidx.test.ext.junit)
  androidTestImplementation(libs.androidx.test.runner)
  androidTestImplementation(libs.androidx.test.espresso.core)

  // Navigation
  implementation(libs.androidx.navigation3.ui)
  implementation(libs.androidx.navigation3.runtime)
  implementation(libs.androidx.lifecycle.viewmodel.navigation3)

  coreLibraryDesugaring(libs.desugar.jdk.libs)

  // Baseline profile: precompiled hot paths (startup, tabs, search) for smooth first runs.
  implementation(libs.androidx.profileinstaller)
  baselineProfile(project(":baselineprofile"))

  // Browser engine: UI code may only import com.vivianludrick.browse.engine (the contract).
  // The concrete engine is chosen in data/AppContainer.kt.
  implementation(project(":engine:api"))
  implementation(project(":engine:webview"))

  // Browser
  implementation(libs.androidx.compose.material.icons.extended)
  implementation(libs.coil.compose)
  implementation(libs.coil.network.okhttp)
  implementation(libs.kotlinx.serialization.json)
}
