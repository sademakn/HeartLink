# R8 / ProGuard keep rules for HearthLink

# Preserve Kotlin metadata & Moshi reflection / generated adapters
-keepattributes *Annotation*,Signature,InnerClasses,EnclosingMethod
-keep class kotlin.Metadata { *; }
-keepclassmembers class * {
    @com.squareup.moshi.Json <fields>;
}
-keep @com.squareup.moshi.JsonClass class * { *; }
-keep class * extends com.squareup.moshi.JsonAdapter { *; }
-keep class com.example.core.model.** { *; }
-keep class com.example.network.discovery.UdpBeaconPayload { *; }
-keep class com.example.network.discovery.UdpBeaconPayloadJsonAdapter { *; }
-keep class com.example.network.signaling.** { *; }
-keep class com.example.network.tv.** { *; }

# WebRTC native JNI bindings (io.getstream:stream-webrtc-android)
-keep class org.webrtc.** { *; }
-dontwarn org.webrtc.**

# MediaPipe Tasks Audio & Protobuf JNI bindings
-keep class com.google.mediapipe.** { *; }
-keep class com.google.protobuf.** { *; }
-dontwarn com.google.mediapipe.**
-dontwarn com.google.auto.value.**

# Ktor CIO Server, Client, and WebSockets
-keep class io.ktor.** { *; }
-dontwarn io.ktor.**
-dontwarn org.slf4j.**
-dontwarn com.typesafe.config.**

# Room Database
-keep class * extends androidx.room.RoomDatabase { *; }
-keep @androidx.room.Entity class * { *; }
-keep @androidx.room.Dao class * { *; }

# Keep Android service / activity classes referenced by Manifest/Intents
-keep class com.example.HearthLinkApp { *; }
-keep class com.example.MainActivity { *; }
-keep class com.example.service.** { *; }

# Strip verbose debug logs in release builds
-assumenosideeffects class android.util.Log {
    public static boolean isLoggable(java.lang.String, int);
    public static int v(...);
    public static int d(...);
}
