# Keep Kotlinx Serialization models
-keepattributes *Annotation*, InnerClasses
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
