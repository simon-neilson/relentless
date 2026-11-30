# R8 keep rules for release builds.
#
# Flutter's Gradle plugin turns on R8 and resource shrinking for release builds and adds this
# file by itself (after proguard-android-optimize.txt and its own flutter_proguard_rules.pro).
#
# R8 only sees the Java and Kotlin side: MainActivity, the plugins and their libraries. The Dart
# code, including the JSON models in lib/api, is compiled ahead of time and isn't touched, and
# Dart obfuscation (--obfuscate) is off, so the models need no rules here.
#
# Most libraries ship their own rules. The ones below are repeated on purpose, so a release build
# keeps working if a plugin upgrade drops or changes them: nothing tests the minified build but
# running it.

# Needed by reflection on generic types, annotations and inner classes.
-keepattributes Signature,InnerClasses,EnclosingMethod,*Annotation*

# --- Health Connect (the health plugin, androidx.health.connect:connect-client) ---

# Requests and records go to the Health Connect app as protobuf messages, and protobuf-lite reads
# and writes message fields by reflection.
-keepclassmembers class * extends androidx.health.platform.client.proto.GeneratedMessageLite {
    <fields>;
}
# Error codes are looked up by field name.
-keepclassmembers class androidx.health.platform.client.error.ErrorCode { *; }
# These travel in Intents and over Binder, and are unparcelled by class name.
-keepnames class androidx.health.platform.client.permission.Permission
-keepnames class androidx.health.platform.client.exerciseroute.ExerciseRoute
-keepclassmembers class * implements android.os.Parcelable {
    public static final ** CREATOR;
}
# Record classes are matched to Health Connect data types and permissions by class.
-keep class androidx.health.connect.client.records.** { *; }
# The plugin's own code: it maps data-type names from Dart onto record classes.
-keep class cachet.plugins.health.** { *; }

# --- Plugins that Dart calls through JNI, by class name ---

# shared_preferences_android: generated JNI bindings look these classes and methods up by name.
-keep class io.flutter.plugins.sharedpreferences.** { *; }
# The JNI support libraries (also in their own consumer rules).
-keep class com.github.dart_lang.jni.** { *; }
-keep class com.github.dart_lang.jni_flutter.** { *; }
-keep class kotlin.Unit { *; }
-keep class kotlin.Result { *; }
-keep class kotlin.Result$Failure { *; }
-keep class kotlin.coroutines.Continuation { *; }

# --- Secure storage (flutter_secure_storage, on Tink) ---

# Tink's key and key-set formats are protobuf-lite messages too.
-keepclassmembers class * extends com.google.crypto.tink.shaded.protobuf.GeneratedMessageLite {
    <fields>;
}

# --- Sign in with Google (google_sign_in_android, on androidx.credentials) ---

# Credential Manager finds its Play services provider by class name (Android's Credential Manager
# guide asks for this rule).
-if class androidx.credentials.CredentialManager
-keep class androidx.credentials.playservices.** {
  *;
}
