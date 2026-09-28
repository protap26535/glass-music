# ==============================================================================
# PROGUARD / R8 PRODUCTION HARDENING RULES FOR GLASS MUSIC
# ==============================================================================

# 1. Strip debug and verbose logging statements from release APK
-assumenosideeffects class android.util.Log {
    public static boolean isLoggable(java.lang.String, int);
    public static int v(...);
    public static int d(...);
    public static int i(...);
}

# 2. Preserve Jetpack Compose runtime & layouts
-keepclassmembers class * extends androidx.compose.runtime.State { *; }
-keep class androidx.compose.** { *; }
-dontwarn androidx.compose.**

# 3. Preserve Kotlinx Serialization & Data Entities
-keepattributes *Annotation*, Signature, InnerClasses, EnclosingMethod
-keepclassmembers class com.example.data.** { *; }
-keep class com.example.data.** { *; }
-keepclassmembers enum * { *; }

# 4. Preserve ExoPlayer & MediaSession
-keep class androidx.media3.** { *; }
-dontwarn androidx.media3.**

# 5. Preserve OkHttp & Network Stack
-dontwarn okhttp3.**
-dontwarn okio.**
-keep class okhttp3.** { *; }

# 6. Preserve Firebase Authentication & App Check
-keep class com.google.firebase.** { *; }
-dontwarn com.google.firebase.**
-keep class com.google.android.gms.** { *; }
-dontwarn com.google.android.gms.**

# 7. Preserve Room Database & SQLite
-keep class * extends androidx.room.RoomDatabase
-dontwarn androidx.room.**

# 8. Obfuscate internal implementation classes
-repackageclasses 'com.example.internal'
-allowaccessmodification
