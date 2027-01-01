# Preserve kotlinx.serialization serializers and models
-keepattributes *Annotation*, InnerClasses, Signature
-dontnote kotlinx.serialization.AnnotationsKt
-keepclassmembers class kotlinx.serialization.json.** {
    *** Companion;
}
-keepclasseswithmembers class kotlinx.serialization.json.** {
    kotlinx.serialization.KSerializer serializer(...);
}
-keep,includedescriptorclasses class com.dockhand.mobile.data.models.**$$serializer { *; }
-keep,includedescriptorclasses class com.dockhand.mobile.data.network.**$$serializer { *; }
-keepclassmembers class com.dockhand.mobile.data.models.** {
    *** Companion;
}
-keepclassmembers class com.dockhand.mobile.data.network.** {
    *** Companion;
}
-keepclasseswithmembers class com.dockhand.mobile.data.models.** {
    kotlinx.serialization.KSerializer serializer(...);
}
-keepclasseswithmembers class com.dockhand.mobile.data.network.** {
    kotlinx.serialization.KSerializer serializer(...);
}

# Preserve SnakeYAML reflection usage for docker-compose YAML validation
-keep class org.yaml.snakeyaml.** { *; }
-dontwarn org.yaml.snakeyaml.**

# OkHttp / Tink / Security Crypto
-dontwarn org.codehaus.mojo.animal_sniffer.IgnoreJRERequirement
-dontwarn javax.annotation.**
-dontwarn com.google.errorprone.annotations.**

# Preserve AndroidSVG for rendering selfh.st SVG icons
-keep class com.caverock.androidsvg.** { *; }
-dontwarn com.caverock.androidsvg.**
