# GeoHunt / Manhunt GPS - R8 / ProGuard Rules for Release Builds

# Preserve readable stack traces for crash diagnostics
-keepattributes SourceFile,LineNumberTable,Signature,InnerClasses,EnclosingMethod,RuntimeVisibleAnnotations,RuntimeVisibleParameterAnnotations
-renamesourcefileattribute SourceFile

# Keep BuildConfig fields (SUPABASE_URL, SUPABASE_ANON_KEY, APP_VERSION_CODE, RELEASE_TIMESTAMP_SEC)
-keep class com.example.BuildConfig { *; }

# Keep Room Database, DAOs, and Entities
-keep class * extends androidx.room.RoomDatabase
-keep @androidx.room.Entity class *
-keep class com.example.data.local.** { *; }
-dontwarn androidx.room.paging.**

# Keep Remote & Domain Models
-keep class com.example.data.remote.** { *; }
-keep class com.example.domain.** { *; }

# OkHttp / Okio
-dontwarn okhttp3.**
-dontwarn okio.**
-dontwarn javax.annotation.**
-dontwarn org.conscrypt.**
-dontwarn org.bouncycastle.**
-dontwarn org.openjsse.**
-keepnames class okhttp3.internal.publicsuffix.PublicSuffixDatabase

# Kotlin Coroutines
-keepnames class kotlinx.coroutines.internal.MainDispatcherFactory {}
-keepnames class kotlinx.coroutines.CoroutineExceptionHandler {}
-keepclassmembers class kotlinx.coroutines.** {
    volatile <fields>;
}

# CameraX
-keep class androidx.camera.** { *; }
-keep interface androidx.camera.** { *; }

# ZXing QR Code
-keep class com.google.zxing.** { *; }
-dontwarn com.google.zxing.**

# Google Play Services Location
-keep class com.google.android.gms.location.** { *; }
-dontwarn com.google.android.gms.**
