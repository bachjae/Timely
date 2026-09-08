// Top-level build file where you can add configuration options common to all sub-projects/modules.
plugins {
  // Declared here so the Kotlin plugin's version is resolved once, at the root. Declaring the
  // multiplatform plugin only in :shared fails: the Compose plugin has already put the Kotlin
  // Gradle plugin on the classpath by then, with no version Gradle can check against.
  alias(libs.plugins.kotlin.multiplatform) apply false
  alias(libs.plugins.kotlin.serialization) apply false
  alias(libs.plugins.android.kotlin.multiplatform.library) apply false
  alias(libs.plugins.android.application) apply false
  alias(libs.plugins.kotlin.compose) apply false
  alias(libs.plugins.google.devtools.ksp) apply false
  alias(libs.plugins.roborazzi) apply false
  alias(libs.plugins.secrets) apply false
  alias(libs.plugins.google.services) apply false
}
