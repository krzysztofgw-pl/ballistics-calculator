plugins {
    id("com.android.application")
    kotlin("plugin.compose")
    kotlin("plugin.serialization")
}

// Cloud sync is compiled in always but only configured when the Firebase
// project file is present; without it the app works offline-only.
if (file("google-services.json").exists()) apply(plugin = "com.google.gms.google-services")

// CI passes the release key through secrets; local builds fall back to the debug key.
val releaseKeystore = System.getenv("SIGNING_KEYSTORE_PATH")?.let { file(it) }?.takeIf { it.exists() }
val releasePassword = System.getenv("SIGNING_PASSWORD")

android {
    namespace = "pl.ballistics.app"
    // Compose BOM 2026.11 (Compose 1.13, Material3 1.5, core 1.19) must compile against
    // API 37.1+.
    compileSdk {
        version = release(37) { minorApiLevel = 2 }
    }

    defaultConfig {
        applicationId = "com.kgwlabs.ballistics"
        minSdk = 26
        targetSdk = 37
        // CI numbers each build, so a newer APK always installs over an older one. The build
        // number shown everywhere (version name, release tag, Google Play) is the versionCode:
        // the workflow run number + 100, as the first Play upload was 253.
        val build = System.getenv("BUILD_NUMBER")?.toIntOrNull()?.plus(100)
        versionCode = build ?: 2
        versionName = "1.4.0" + (build?.let { "-build.$it" } ?: "")
    }

    // github: APKs on the repository's releases, with the in-app updater.
    // play: the Google Play bundle; Play forbids self-updates, so no updater and no install permission.
    flavorDimensions += "store"
    productFlavors {
        create("github") {
            dimension = "store"
            buildConfigField("boolean", "SELF_UPDATE", "true")
            // Sideloaded users get the APK page to pass on; the Play listing is not public yet.
            buildConfigField("String", "SHARE_URL", "\"https://github.com/krzysztofgw-pl/ballistics-calculator/releases/latest\"")
            // Voluntary tip link; left out of the Play build so the listing never looks like it sells anything.
            buildConfigField("String", "TIP_URL", "\"https://ko-fi.com/kgwlabs\"")
        }
        create("play") {
            dimension = "store"
            buildConfigField("boolean", "SELF_UPDATE", "false")
            buildConfigField("String", "SHARE_URL", "\"https://play.google.com/store/apps/details?id=com.kgwlabs.ballistics\"")
            buildConfigField("String", "TIP_URL", "\"\"")
        }
    }

    signingConfigs {
        if (releaseKeystore != null && releasePassword != null) {
            create("release") {
                storeFile = releaseKeystore
                storePassword = releasePassword
                keyAlias = "kgwlabs-ballistics"
                keyPassword = releasePassword
            }
        }
    }

    buildTypes {
        release {
            // R8 shrinks and obfuscates the code; Play flags release bundles that skip it.
            // AGP 9 shrinks resources together with the code (optimized resource shrinking).
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            // A stable key lets new APKs install over old ones and keeps Google sign-in working.
            signingConfig = signingConfigs.findByName("release") ?: signingConfigs.getByName("debug")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    testOptions {
        unitTests.isIncludeAndroidResources = true
        // Robolectric fetches its Android jar itself; Google's Maven Central mirror is not rate-limited.
        unitTests.all {
            it.systemProperty("robolectric.dependency.repo.url", "https://maven-central.storage-download.googleapis.com/maven2")
        }
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }
}

dependencies {
    implementation(project(":core"))

    val composeBom = platform("androidx.compose:compose-bom:2026.12.00")
    implementation(composeBom)
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-core")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-tooling-preview")
    debugImplementation("androidx.compose.ui:ui-tooling")

    implementation("androidx.core:core-ktx:1.20.0")
    // Google Play In-App Review: only the store build asks Play for a rating.
    "playImplementation"("com.google.android.play:review:2.0.2")
    implementation("androidx.camera:camera-camera2:1.7.0")
    implementation("androidx.camera:camera-lifecycle:1.7.0")
    implementation("androidx.camera:camera-view:1.7.0")
    // CameraX hands back Guava's ListenableFuture; the class must be on the compile classpath.
    implementation("com.google.guava:guava:33.8.0-android")
    implementation("androidx.activity:activity-compose:1.13.0")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.11.1")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.11.1")
    implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.13.0")
    // Station pressure from a Garmin watch (see garmin/).
    implementation("com.garmin.connectiq:ciq-companion-app-sdk:2.4.0@aar")
    // Map for picking the target: open source, no key or account.
    // The OpenGL ES build, not the default "android-sdk": that one is the Vulkan renderer and its
    // manifest requires android.hardware.vulkan.version 1.0.3, which made Google Play drop about
    // 4,100 phones, tablets, TVs and Chromebooks (build 565). OpenGL ES runs everywhere and is ~2 MB smaller.
    implementation("org.maplibre.gl:android-sdk-opengl:13.8.1")

    implementation(platform("com.google.firebase:firebase-bom:35.3.0"))
    implementation("com.google.firebase:firebase-auth")
    implementation("com.google.firebase:firebase-firestore")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-play-services:1.11.0")
    implementation("androidx.credentials:credentials:1.6.0")
    implementation("androidx.credentials:credentials-play-services-auth:1.6.0")
    implementation("com.google.android.libraries.identity.googleid:googleid:1.2.1")

    // With built-in Kotlin the JUnit flavour of kotlin-test is no longer picked automatically.
    testImplementation(kotlin("test-junit"))
    // Compose UI tests on the JVM (Robolectric), e.g. how a number field behaves on focus.
    testImplementation(composeBom)
    testImplementation("androidx.compose.ui:ui-test-junit4")
    testImplementation("org.robolectric:robolectric:4.18.1")
    debugImplementation("androidx.compose.ui:ui-test-manifest")
}
