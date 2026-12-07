# ProGuard / R8 rules for Goony app

# Keep attributes required for reflection, annotations, and Kotlin metadata
-keepattributes Signature, InnerClasses, EnclosingMethod
-keepattributes RuntimeVisibleAnnotations, RuntimeVisibleParameterAnnotations
-keepattributes *Annotation*

# Keep WebView @JavascriptInterface bridges (HeadlessWebViewTrailerSniffer, etc.)
-keepclassmembers class * {
    @android.webkit.JavascriptInterface <methods>;
}

# Keep app data entities, DAOs, network models, and backup/settings structures
-keep class com.example.data.** { *; }
-keep class com.example.network.** { *; }
-keep class com.example.downloads.** { *; }
-keep class com.example.notifications.** { *; }

# Keep Room entities, DAOs, and database classes
-keep class androidx.room.** { *; }
-keep class * extends androidx.room.RoomDatabase
-dontwarn androidx.room.**

# Keep Media3 / ExoPlayer classes instantiated via reflection
-keep class androidx.media3.** { *; }
-dontwarn androidx.media3.**

# Keep OkHttp / Okio / Jsoup / Coil
-dontwarn okhttp3.**
-dontwarn okio.**
-dontwarn org.jsoup.**
-dontwarn coil.**
-dontwarn javax.annotation.**
-dontwarn org.codehaus.mojo.animal_sniffer.**

# Keep Coroutines & WorkManager
-keep class * extends androidx.work.Worker
-keep class * extends androidx.work.CoroutineWorker
-keep class * extends androidx.work.ListenableWorker
-dontwarn kotlinx.coroutines.**
