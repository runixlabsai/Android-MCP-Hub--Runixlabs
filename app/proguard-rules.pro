# Preserve line numbers for readable crash reports without exposing internal paths unnecessarily
-keepattributes SourceFile,LineNumberTable
-keepattributes Signature,InnerClasses,EnclosingMethod,RuntimeVisibleAnnotations,RuntimeVisibleParameterAnnotations

# Room entities, DAOs, and database implementation
-keep class * extends androidx.room.RoomDatabase
-keep @androidx.room.Entity class com.example.data.local.** { *; }
-keep interface com.example.data.local.** { *; }

# Keep public data models used across JSON serialization and Room
-keep class com.example.data.model.** { *; }
-keep class com.example.ai.** { *; }
-keep class com.example.protocol.** { *; }
-keep class com.example.security.** { *; }

# OkHttp / Okio
-dontwarn okhttp3.**
-dontwarn okio.**
-dontwarn org.conscrypt.**
-dontwarn org.bouncycastle.**
-dontwarn org.openjsse.**

# ZXing QR generator
-keep class com.google.zxing.** { *; }

# Firebase AI Logic & App Check
-keep class com.google.firebase.ai.** { *; }
-keep class com.google.firebase.appcheck.** { *; }
-dontwarn com.google.firebase.**

# Strip verbose and debug logs in release builds
-assumenosideeffects class android.util.Log {
    public static int v(...);
    public static int d(...);
}
