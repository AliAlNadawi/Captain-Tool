# [CAPTAIN TOOLS - ELITE PROTECTION & MODDING SHIELD 4.0]

# 1. PRESERVE REFLECTION, ANNOTATIONS & SERVICE LOADERS (Critical for Jadx & Dexlib2)
-keepattributes Signature,InnerClasses,EnclosingMethod,Annotation*,RuntimeVisibleAnnotations,RuntimeVisibleParameterAnnotations,RuntimeVisibleTypeAnnotations
-keepattributes *Annotation*,EnclosingMethod,Signature

# 2. KEEP SERVICE LOADERS & MODDING LIBRARIES (Fixes Jadx & Modding Plugins initialization)
-keep class * implements java.util.ServiceLoader { *; }
-keep class com.android.apksig.** { *; }
-keep class org.bouncycastle.** { *; }
-keep class com.reandroid.** { *; }
-keep class org.jf.** { *; }
-keep class com.android.tools.smali.** { *; }
-keep class jadx.** { *; }
-keep class com.apk.** { *; }
-keep class * extends com.apk.axml.utils.Chunk { *; }
-dontwarn com.apk.**

# Keep META-INF/services entries
-keepnames class * extends java.util.ServiceLoader

# 3. ABSOLUTE ISOLATION FOR CRITICAL MODDING ENGINES & CAMOUFLAGED SESSION BRIDGES
-keep class io.captain.tools.core.editor.** { *; }
-keep class io.captain.tools.core.axml.** { *; }
-keep class io.captain.tools.core.signature.** { *; }
-keep class io.captain.tools.core.dex.** { *; }
-keep class io.captain.tools.core.dex.dde.** { *; }
-keep class io.captain.tools.core.dex.bridge.** { *; }
-keep class io.captain.tools.core.system.session.** { *; }
-keep class io.captain.tools.core.merger.** { *; }

# 4. JNI / NATIVE METHODS PROTECTION (Ensures C++ bridge linkage via zcore.cpp)
-keepclasseswithmembernames class * {
    native <methods>;
}

-keepclassmembers class * {
    @androidx.annotation.Keep <methods>;
    @android.webkit.JavascriptInterface <methods>;
}

# 5. KEEP ALL PROJECT CODE, MODELS & UI COMPONENTS
-keep class io.captain.tools.** { *; }
-keep public class * extends android.app.Activity
-keep public class * extends android.app.Application
-keep public class * extends android.app.Service
-keep public class * extends android.content.BroadcastReceiver
-keep public class * extends android.content.ContentProvider

# 6. ROOM DATABASE & MODELS PROTECTION
-keepclassmembers class * extends androidx.room.RoomDatabase { *; }
-keep class io.captain.tools.data.local.db.** { *; }
-keep class io.captain.tools.model.** { *; }

# 7. DISABLE AGGRESSIVE OPTIMIZATION FOR BINARY / MODDING ENGINES
-dontoptimize
-dontusemixedcaseclassnames

# 8. THIRD PARTY & FIREBASE WARNINGS IGNORE
-dontwarn com.google.firebase.**
-dontwarn com.google.android.gms.ads.**
-dontwarn io.netty.**
-dontwarn okio.**
-dontwarn com.google.protobuf.**
-dontwarn jadx.**
-dontwarn org.jf.**
-dontwarn com.reandroid.**
-dontwarn com.android.apksig.**
-dontwarn com.gemalto.jp2.**

# 9. OBFUSCATION SETTINGS
-allowaccessmodification
-overloadaggressively

# 10. SECURITY MESH HARDENING
-keep class io.captain.tools.core.security.** { *; }
-keep class io.captain.tools.core.NativeEngine { *; }
-keepclassmembers class io.captain.tools.core.NativeEngine {
    native <methods>;
}

# 11. SHIZUKU PRIVILEGED SERVICE PROTECTION
-keep class rikka.shizuku.** { *; }
-keep class io.captain.tools.core.system.shizuku.** { *; }

# 12. SVGAPLAYER & WIRE PROTOBUF REFLECTION PROTECTION
-keep class com.opensource.svgaplayer.** { *; }
-keep class com.squareup.wire.** { *; }
-keepclassmembers class * extends com.squareup.wire.Message { *; }
-keepclassmembers enum * extends com.squareup.wire.WireEnum {
    public static **[] values();
    public static ** valueOf(java.lang.String);
    public static ** fromValue(int);
}
-keepclassmembers class * {
    public static ** fromValue(int);
}
-dontwarn com.opensource.svgaplayer.**
-dontwarn com.squareup.wire.**

# [END OF SHIELD 4.0]
