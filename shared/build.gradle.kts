import org.jetbrains.kotlin.gradle.ExperimentalKotlinGradlePluginApi
import org.jetbrains.kotlin.gradle.dsl.JvmTarget

/**
 * The rules both apps obey.
 *
 * Everything in `commonMain` is the app's actual thinking -- how a streak survives a bad day, when
 * a wager settles, where a block lands when you are running late, whether a shared companion is
 * happy. None of it touches a platform, which is why it can be the single copy: two apps that
 * compute a shared pet's mood from two separate implementations will disagree eventually, and the
 * first time they do, the feature is over.
 *
 * What deliberately stays out: notifications, calendar access, audio, location, widgets. Each is a
 * different API on each platform, and abstracting over them buys nothing but a layer to debug.
 */
plugins {
    alias(libs.plugins.kotlin.multiplatform)
    alias(libs.plugins.android.kotlin.multiplatform.library)
    alias(libs.plugins.kotlin.serialization)
}

kotlin {
    androidLibrary {
        namespace = "com.example.shared"
        compileSdk = 36
        minSdk = 24

        @OptIn(ExperimentalKotlinGradlePluginApi::class)
        compilerOptions { jvmTarget.set(JvmTarget.JVM_11) }
    }

    // Here so the shared rules can be compiled and tested on any machine, including the Linux CI
    // that builds the Android release. The iOS targets below only assemble on macOS.
    jvm()

    iosX64()
    iosArm64()
    iosSimulatorArm64()

    // One framework per iOS target, which is what the Xcode project links against.
    listOf(iosX64(), iosArm64(), iosSimulatorArm64()).forEach { target ->
        target.binaries.framework {
            baseName = "TimelyShared"
            isStatic = true
        }
    }

    sourceSets {
        commonMain.dependencies {
            implementation(libs.kotlinx.coroutines.core)
            implementation(libs.kotlinx.datetime)
            implementation(libs.kotlinx.serialization.json)
            implementation(libs.ktor.client.core)
            implementation(libs.ktor.client.content.negotiation)
            implementation(libs.ktor.serialization.kotlinx.json)
            // Room 2.7 ships a Kotlin Multiplatform artifact, which is what lets the entities and
            // DAOs be shared rather than mirrored. A mirrored schema is two schemas, and two
            // schemas drift.
            implementation(libs.androidx.room.runtime)
            implementation(libs.androidx.sqlite.bundled)
        }
        androidMain.dependencies {
            implementation(libs.ktor.client.okhttp)
        }
        iosMain.dependencies {
            implementation(libs.ktor.client.darwin)
        }
        commonTest.dependencies {
            implementation(kotlin("test"))
        }
    }
}
