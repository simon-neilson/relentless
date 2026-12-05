plugins {
    id("com.android.application") version "9.5.3"
    id("org.jetbrains.kotlin.plugin.compose") version "2.4.21"
    id("org.jetbrains.kotlin.plugin.serialization") version "2.4.21"
    // Screenshots of the screens, rendered on the JVM with Robolectric (SPEC §8.9).
    id("io.github.takahirom.roborazzi") version "1.81.0"
}

android {
    namespace = "app.relentless.wear"
    // The Compose libraries need Android 17's API 37.1 or later to compile against.
    compileSdk {
        version = release(37) { minorApiLevel = 2 }
    }

    defaultConfig {
        // The phone's application id: the Data Layer only joins apps with the same id and the
        // same signing key (SPEC §8.9).
        applicationId = "app.relentless"
        // Wear OS 3.
        minSdk = 30
        targetSdk = 36
        // The Android APK workflow sets the build number it gives the phone's APK.
        versionCode = (findProperty("versionCode") as String?)?.toInt() ?: 1
        versionName = (findProperty("versionName") as String?) ?: "dev"
    }

    // The phone's release key, from the same variables as the phone's build
    // (mobile/android/app/build.gradle.kts). Without them, release builds use the debug key.
    val releaseKeystore = System.getenv("RELENTLESS_KEYSTORE_PATH")
    signingConfigs {
        if (releaseKeystore != null) {
            create("release") {
                storeFile = file(releaseKeystore)
                storePassword = System.getenv("RELENTLESS_KEYSTORE_PASSWORD")
                keyAlias = System.getenv("RELENTLESS_KEY_ALIAS") ?: "relentless"
                keyPassword = System.getenv("RELENTLESS_KEYSTORE_PASSWORD")
            }
        }
    }

    buildTypes {
        release {
            signingConfig = signingConfigs.getByName(if (releaseKeystore != null) "release" else "debug")
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        compose = true
    }

    testOptions {
        unitTests.isIncludeAndroidResources = true
        unitTests.all {
            // The cases shared with the phone's Dart tests (SPEC §8.9).
            it.systemProperty("setFlowCases", file("../../test/fixtures/set_flow").absolutePath)
            // Robolectric's native graphics reads direct buffers.
            it.jvmArgs("--add-opens=java.base/java.nio=ALL-UNNAMED")
        }
    }
}

kotlin {
    compilerOptions {
        jvmTarget = org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17
    }
}

dependencies {
    implementation(platform("androidx.compose:compose-bom:2026.12.00"))
    implementation("androidx.activity:activity-compose:1.13.0")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.11.1")
    implementation("androidx.wear.compose:compose-material3:1.7.2")
    implementation("androidx.wear.compose:compose-foundation:1.7.2")
    implementation("com.google.android.gms:play-services-wearable:20.0.1")
    implementation("androidx.health:health-services-client:1.1.0")
    implementation("androidx.core:core-ktx:1.19.0")
    // Play services brings Fragment 1.1, which asks for permissions the old way; the activity's
    // permission request needs 1.3 or later.
    implementation("androidx.fragment:fragment:1.8.9")
    // The tile (FR-WATCH-10).
    implementation("androidx.wear.tiles:tiles:1.6.1")
    implementation("androidx.concurrent:concurrent-futures:1.2.0")
    implementation("androidx.wear:wear-ongoing:1.1.0")
    implementation("androidx.wear.protolayout:protolayout:1.4.1")
    implementation("androidx.wear.protolayout:protolayout-expression:1.4.1")
    implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.13.0")

    testImplementation("junit:junit:4.13.2")
    testImplementation("org.robolectric:robolectric:4.18.1")
    testImplementation("io.github.takahirom.roborazzi:roborazzi:1.81.0")
    testImplementation("io.github.takahirom.roborazzi:roborazzi-compose:1.81.0")
    testImplementation("androidx.compose.ui:ui-test-junit4")
    debugImplementation("androidx.compose.ui:ui-test-manifest")
}
