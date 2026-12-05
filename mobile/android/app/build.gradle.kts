plugins {
    id("com.android.application")
    // The Flutter Gradle Plugin must be applied after the Android and Kotlin Gradle plugins.
    id("dev.flutter.flutter-gradle-plugin")
}

android {
    namespace = "app.relentless"
    // The health plugin's Health Connect client needs API 37.
    compileSdk = 37
    ndkVersion = flutter.ndkVersion

    compileOptions {
        // The notifications plugin uses java.time, which Android 9 to 7.1 lack in part.
        isCoreLibraryDesugaringEnabled = true
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    defaultConfig {
        // SPEC D17.
        applicationId = "app.relentless"
        // Android 9: the oldest Android that runs Health Connect (SPEC §4.14).
        minSdk = 28
        targetSdk = flutter.targetSdkVersion
        // Uses the version code from pubspec.yaml. When using split APKs, 1000 * ABI_VERSION
        // is added automatically by Flutter. (https://developer.android.com/studio/build/configure-apk-splits#configure-APK-versions)
        // You can force using the value of versionCode by specifying the `-P force-version-code-ignoring-abi=true`
        // flag during build.
        versionCode = flutter.versionCode
        versionName = flutter.versionName
    }

    // The release key (SPEC §11.4). Android only updates an app in place when the new build is
    // signed with the same key, so every published APK must use it. The Android APK workflow
    // writes the keystore from GitHub secrets and sets these variables; without them (a build
    // on a pull request, or on a Mac), release builds are signed with the debug key.
    val releaseKeystore = System.getenv("RELENTLESS_KEYSTORE_PATH")
    signingConfigs {
        if (releaseKeystore != null) {
            create("release") {
                storeFile = file(releaseKeystore)
                storePassword = System.getenv("RELENTLESS_KEYSTORE_PASSWORD")
                keyAlias = System.getenv("RELENTLESS_KEY_ALIAS") ?: "relentless"
                // A PKCS12 keystore has one password for the store and the key.
                keyPassword = System.getenv("RELENTLESS_KEYSTORE_PASSWORD")
            }
        }
    }

    buildTypes {
        release {
            signingConfig = signingConfigs.getByName(if (releaseKeystore != null) "release" else "debug")
            // R8 and resource shrinking are on: Flutter's Gradle plugin enables both for release
            // builds and adds proguard-rules.pro, which has the keep rules. `-Pshrink=false`
            // turns them off (tool/build_phone_apk.sh --no-minify).
        }
    }
}

kotlin {
    compilerOptions {
        jvmTarget = org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17
    }
}

flutter {
    source = "../.."
}

dependencies {
    coreLibraryDesugaring("com.android.tools:desugar_jdk_libs:2.1.5")
    // The Data Layer, to talk to the watch app (WatchLink.kt, SPEC §8.9).
    implementation("com.google.android.gms:play-services-wearable:20.0.1")
}
