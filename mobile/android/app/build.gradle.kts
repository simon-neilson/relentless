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

    buildTypes {
        release {
            // Signed with the debug key until release signing is set up (SPEC §11.4).
            signingConfig = signingConfigs.getByName("debug")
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
    coreLibraryDesugaring("com.android.tools:desugar_jdk_libs:2.1.4")
}
