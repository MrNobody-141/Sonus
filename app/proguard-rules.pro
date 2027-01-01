# Project Sonus — release shrinking rules.
# Keep the JNI entry points (called by name from native code) and Room...
-keepclasseswithmembernames class * {
    native <methods>;
}
-keep class com.sonus.core.engine.neutts.NeuttsNative { *; }
-keep class com.sonus.core.data.VoiceDatabase { *; }
-keep class * extends androidx.room.RoomDatabase { *; }
-dontwarn org.json.**
# ...but nothing Compose/Room-specific beyond Room's own consumer rules.
