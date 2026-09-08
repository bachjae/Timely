import com.google.gms.googleservices.GoogleServicesPlugin.MissingGoogleServicesStrategy
import java.util.Properties

plugins {
  alias(libs.plugins.android.application)
  alias(libs.plugins.kotlin.compose)
  alias(libs.plugins.google.devtools.ksp)
  alias(libs.plugins.roborazzi)
  alias(libs.plugins.secrets)
  alias(libs.plugins.google.services)
}

/**
 * Optional local debug keystore. Present on a machine that has one, absent on a fresh clone and
 * on CI; the debug signing config adapts rather than failing the build.
 */
val repoDebugKeystore = rootProject.file("debug.keystore")

/**
 * A value from local.properties, or the environment on CI, or empty.
 *
 * Gradle loads gradle.properties on its own but not local.properties, which is the file the
 * Android world keeps machine-specific settings in and the one .gitignore already covers. Reading
 * it explicitly is the difference between the key reaching the app and silently not: an empty
 * BuildConfig field compiles perfectly and produces a build where the feature is simply off.
 */
fun localSecret(propertyName: String, environmentName: String): String {
  val file = rootProject.file("local.properties")
  if (file.exists()) {
    val properties = Properties()
    file.inputStream().use { properties.load(it) }
    val value = properties.getProperty(propertyName)
    if (!value.isNullOrBlank()) return value
  }
  return System.getenv(environmentName).orEmpty()
}



android {
  namespace = "com.example"
  compileSdk { version = release(36) { minorApiLevel = 1 } }

  defaultConfig {
    applicationId = "com.aistudio.autoplan.kpqz"
    minSdk = 24
    targetSdk = 36
    versionCode = 15
    versionName = "0.11.0-demo"

    testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"

    // Supabase, for the shared-companion transport. Absent on a fresh clone, which is
    // deliberate: the app falls back to the on-device stub rather than failing to build.
    buildConfigField("String", "SUPABASE_URL", "\"${localSecret("supabase.url", "SUPABASE_URL")}\"")
    buildConfigField("String", "SUPABASE_ANON_KEY", "\"${localSecret("supabase.anonKey", "SUPABASE_ANON_KEY")}\"")
  }

  signingConfigs {
    create("release") {
      val keystorePath = System.getenv("KEYSTORE_PATH") ?: "${rootDir}/my-upload-key.jks"
      storeFile = file(keystorePath)
      storePassword = System.getenv("STORE_PASSWORD")
      keyAlias = "upload"
      keyPassword = System.getenv("KEY_PASSWORD")
    }
    // A checked-out-fresh clone has no debug.keystore -- the file is gitignored, since it is a
    // local convenience rather than something the project ships. Declaring the config
    // unconditionally made `validateSigningDebug` fail on any machine that had not built before,
    // CI included, so the release workflow could never produce an APK.
    //
    // When the file is there it is used, which keeps a developer's successive debug builds
    // signed by the same key so they install over each other. When it is not, the debug variant
    // falls back to AGP's own auto-generated debug key below.
    if (repoDebugKeystore.exists()) {
      create("debugConfig") {
        storeFile = repoDebugKeystore
        storePassword = "android"
        keyAlias = "androiddebugkey"
        keyPassword = "android"
      }
    }
  }

  buildTypes {
    release {
      isCrunchPngs = false
      isMinifyEnabled = false
      proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
      signingConfig = signingConfigs.getByName("release")
    }
    debug {
      // "debug" is the signing config AGP always provides, backed by the standard
      // ~/.android/debug.keystore it generates on demand.
      signingConfig = signingConfigs.getByName(
        if (repoDebugKeystore.exists()) "debugConfig" else "debug"
      )
    }
  }
  compileOptions {
    sourceCompatibility = JavaVersion.VERSION_11
    targetCompatibility = JavaVersion.VERSION_11
  }
  buildFeatures {
    compose = true
    buildConfig = true
  }
  testOptions {
    unitTests {
      isIncludeAndroidResources = true
      // Robolectric's native graphics runtime opens the font archive as a zip filesystem and
      // fails with FileSystemAlreadyExistsException if another test class already opened it in
      // the same JVM. Forking per class keeps the screenshot test off that shared state.
      all { it.setForkEvery(1) }
    }
  }
  dependenciesInfo {
    includeInApk = false
    includeInBundle = true
  }
}

// Configure the Secrets Gradle Plugin to use .env and .env.example files
// to match the convention used in Web projects.
secrets {
  propertiesFileName = ".env"
  defaultPropertiesFileName = ".env.example"
  ignoreList.add("FIREBASE_APPCHECK_DEBUG_TOKEN")
}

googleServices { missingGoogleServicesStrategy = MissingGoogleServicesStrategy.WARN }

// Some unused dependencies are commented out below instead of being removed.
// This makes it easy to add them back in the future if needed.
dependencies {
  // The rules both apps obey. See :shared -- everything in there is platform-free by
  // construction, which is what lets the iOS app compute a shared companion's mood the same way
  // rather than approximately the same way.
  implementation(project(":shared"))
  // play-services-basement drags in androidx.fragment 1.1.0, which predates the Activity Result
  // API. registerForActivityResult -- used for the notification and calendar permission prompts --
  // is not safe against that version, and lint fails the build on it. This raises the transitive
  // version without adding Fragment as a direct dependency; the app itself uses no Fragments.
  constraints {
    implementation(libs.androidx.fragment) {
      because("registerForActivityResult requires Fragment 1.3.0+; a transitive dep pins 1.1.0")
    }
  }

  implementation(platform(libs.androidx.compose.bom))
  implementation(platform(libs.firebase.bom))
  // implementation(libs.accompanist.permissions)
  implementation(libs.androidx.activity.compose)
  // implementation(libs.androidx.camera.camera2)
  // implementation(libs.androidx.camera.core)
  // implementation(libs.androidx.camera.lifecycle)
  // implementation(libs.androidx.camera.view)
  implementation(libs.androidx.compose.material.icons.core)
  implementation(libs.androidx.compose.material.icons.extended)
  implementation(libs.androidx.compose.material3)
  implementation(libs.androidx.compose.ui)
  implementation(libs.androidx.compose.ui.graphics)
  implementation(libs.androidx.compose.ui.tooling.preview)
  implementation(libs.androidx.core.ktx)
  // implementation(libs.androidx.datastore.preferences)
  implementation(libs.androidx.lifecycle.runtime.compose)
  implementation(libs.androidx.lifecycle.runtime.ktx)
  implementation(libs.androidx.lifecycle.viewmodel.compose)
  implementation(libs.androidx.navigation.compose)
  implementation(libs.androidx.room.ktx)
  implementation(libs.androidx.room.runtime)
  // Drawing the pairing code as a QR, on the device, with no service involved. Reading six
  // characters aloud is the step where a shared pet dies: one mistyped character, two confused
  // people, nobody tries again.
  implementation(libs.zxing.core)
  // implementation(libs.coil.compose)
  implementation(libs.converter.moshi)
  implementation(libs.firebase.ai)
  // Uncomment to use Firestore:
  // implementation(libs.firebase.firestore)

  // Uncomment ALL FOUR of the following dependencies together to use Firebase Auth and Google
  // Sign-In via Credential Manager:
  // implementation(libs.firebase.auth)
  // implementation(libs.androidx.credentials)
  // implementation(libs.androidx.credentials.play.services)
  // implementation(libs.googleid)
  implementation(libs.firebase.appcheck.recaptcha)
  implementation(libs.kotlinx.coroutines.android)
  implementation(libs.kotlinx.coroutines.core)
  implementation(libs.logging.interceptor)
  implementation(libs.moshi.kotlin)
  implementation(libs.okhttp)
  implementation(libs.androidx.work.runtime.ktx)
  // implementation(libs.play.services.location)
  implementation(libs.retrofit)
  testImplementation(libs.androidx.compose.ui.test.junit4)
  testImplementation(libs.androidx.core)
  testImplementation(libs.androidx.junit)
  testImplementation(libs.junit)
  testImplementation(libs.kotlinx.coroutines.test)
  testImplementation(libs.robolectric)
  testImplementation(libs.roborazzi)
  testImplementation(libs.roborazzi.compose)
  testImplementation(libs.roborazzi.junit.rule)
  androidTestImplementation(platform(libs.androidx.compose.bom))
  androidTestImplementation(libs.androidx.compose.ui.test.junit4)
  androidTestImplementation(libs.androidx.espresso.core)
  androidTestImplementation(libs.androidx.junit)
  androidTestImplementation(libs.androidx.runner)
  debugImplementation(libs.androidx.compose.ui.test.manifest)
  debugImplementation(libs.androidx.compose.ui.tooling)
  "ksp"(libs.androidx.room.compiler)
  "ksp"(libs.moshi.kotlin.codegen)
}
