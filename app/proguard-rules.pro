# TagLib's JNI bridge looks these classes and members up by name.
-keep class dev.benyamin.lethe.data.tags.TagLibBridge { *; }
-keep class dev.benyamin.lethe.data.tags.NativeTags { *; }
-keepclasseswithmembernames class * { native <methods>; }

# Room and Hilt read annotations at compile time; keep them for any generated
# code and for libraries that still inspect them at runtime.
-keepattributes *Annotation*, InnerClasses, Signature

# kotlinx.serialization resolves serializers through generated companions.
-keepclassmembers class kotlinx.serialization.json.** {
    *** Companion;
}
-keepclasseswithmembers class kotlinx.serialization.json.** {
    kotlinx.serialization.KSerializer serializer(...);
}
