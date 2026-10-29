# kotlinx.serialization: keep generated serializers of the API models
-keepattributes *Annotation*, InnerClasses, Signature
-keepclassmembers @kotlinx.serialization.Serializable class ** {
    *** Companion;
    kotlinx.serialization.KSerializer serializer(...);
}
-keep,includedescriptorclasses class tn.taxistes.**$$serializer { *; }
# Retrofit interfaces are used through reflection
-keep,allowobfuscation interface tn.taxistes.api.apis.** { *; }
-keep,allowobfuscation,allowshrinking class kotlin.coroutines.Continuation
