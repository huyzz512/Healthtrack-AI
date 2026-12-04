# kotlinx.serialization generated serializers and Retrofit's reflected API metadata.
-keepattributes RuntimeVisibleAnnotations,RuntimeVisibleParameterAnnotations,AnnotationDefault,Signature
-keep,includedescriptorclasses class com.healthtrackai.app.**$$serializer { *; }
-keepclassmembers class com.healthtrackai.app.** {
    *** Companion;
}
-keepclassmembers @kotlinx.serialization.Serializable class * {
    *** Companion;
}
-keepclassmembers class * {
    @retrofit2.http.* <methods>;
}
-keepclassmembers class * extends androidx.room.RoomDatabase { *; }
-keep @dagger.hilt.android.AndroidEntryPoint class * { *; }
-keep class dagger.hilt.internal.aggregatedroot.codegen.** { *; }
