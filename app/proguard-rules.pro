# kotlinx.serialization
-keepattributes *Annotation*, InnerClasses, Signature, Exceptions, RuntimeVisibleAnnotations, EnclosingMethod
-dontnote kotlinx.serialization.**
-keepclassmembers class kotlinx.serialization.json.** { *** Companion; }
-keepclasseswithmembers class kotlinx.serialization.json.** { kotlinx.serialization.KSerializer serializer(...); }
-keep,includedescriptorclasses class id.koyami.app.**$$serializer { *; }
-keepclassmembers class id.koyami.app.** { *** Companion; }
-keepclasseswithmembers class id.koyami.app.** { kotlinx.serialization.KSerializer serializer(...); }
# Retrofit: interface API dibaca lewat refleksi
-keep interface id.koyami.app.Api { *; }
-keepattributes Signature
-keep class kotlin.coroutines.Continuation
-dontwarn okhttp3.**
-dontwarn okio.**
-dontwarn javax.annotation.**
-dontwarn org.codehaus.mojo.animal_sniffer.IgnoreJRERequirement
-keep class id.koyami.app.KoyamiMessaging { *; }

# Log debug/verbose dibuang dari APK rilis (lebih ringan di jalur panas)
-assumenosideeffects class android.util.Log {
    public static int v(...);
    public static int d(...);
}
