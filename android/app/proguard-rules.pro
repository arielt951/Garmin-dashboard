# Keep Kotlinx Serialization models
-keepattributes *Annotation*, InnerClasses, Signature
-dontnote kotlinx.serialization.AnnotationsKt
-keepclassmembers class kotlinx.serialization.json.** {
    *** Companion;
}
-keepclasseswithmembers class kotlinx.serialization.json.** {
    kotlinx.serialization.KSerializer serializer(...);
}
-keep,includedescriptorclasses class com.garmin.pixeldashboard.data.**$$serializer { *; }
-keepclassmembers class com.garmin.pixeldashboard.data.** {
    *** Companion;
}
-keepclasseswithmembers class com.garmin.pixeldashboard.data.** {
    kotlinx.serialization.KSerializer serializer(...);
}

# Keep Glance widgets, callbacks, and WorkManager workers
-keep class com.garmin.pixeldashboard.widget.** { *; }
-keep class com.garmin.pixeldashboard.worker.** { *; }

# Keep WebView JavascriptInterface methods
-keepattributes JavascriptInterface
-keepclassmembers class * {
    @android.webkit.JavascriptInterface <methods>;
}

# OkHttp
-dontwarn okhttp3.**
-dontwarn okio.**
-dontwarn javax.annotation.**
-dontwarn org.conscrypt.**
-dontwarn org.bouncycastle.**
-dontwarn org.openjsse.**
