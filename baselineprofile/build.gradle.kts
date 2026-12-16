// Generates app/src/release/generated/baselineProfiles on a connected device:
//   mise run baseline-profile
plugins {
  alias(libs.plugins.android.test)
  alias(libs.plugins.baselineprofile)
}

android {
  namespace = "com.vivianludrick.browse.baselineprofile"
  compileSdk = 37
  defaultConfig {
    minSdk = 28
    targetSdk = 37
    testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
  }
  compileOptions {
    sourceCompatibility = JavaVersion.VERSION_17
    targetCompatibility = JavaVersion.VERSION_17
  }
  targetProjectPath = ":app"
}

kotlin { jvmToolchain(17) }

// Generate on the physical device (no emulator / managed device).
baselineProfile { useConnectedDevices = true }

dependencies {
  implementation(libs.androidx.test.ext.junit)
  implementation(libs.androidx.test.uiautomator)
  implementation(libs.androidx.benchmark.macro.junit4)
}
