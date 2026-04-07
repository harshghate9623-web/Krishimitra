# ===== General Rules =====
-keep class com.krishimitra.** { *; }
-keep interface com.krishimitra.** { *; }

# Keep all Fragment subclasses (for fragment instantiation)
-keep public class * extends androidx.fragment.app.Fragment { *; }

# Keep BuildConfig (for API keys and build info)
-keep class com.krishimitra.BuildConfig { *; }

# ===== Firebase Rules =====
-keep class com.google.firebase.** { *; }
-keep class com.google.android.gms.** { *; }

# Firebase Crashlytics - preserve stack traces
-keepattributes SourceFile,LineNumberTable
-keep public class * extends java.lang.Exception { *; }

# ===== Network Libraries =====
-keep class retrofit2.** { *; }
-keep class okhttp3.** { *; }
-keepattributes Signature
-keepattributes *Annotation*

# Retrofit interfaces
-keep interface retrofit2.** { *; }
-keep class * extends com.google.gson.** { *; }

# ===== Room Database =====
-keep class * extends androidx.room.RoomDatabase
-keep @androidx.room.Entity class * { *; }
-keep @androidx.room.Dao interface * { *; }
-keepclassmembers class * extends androidx.room.RoomDatabase {
    public static ** getInstance(...);
}

# ===== TensorFlow Lite =====
-keep class org.tensorflow.** { *; }

# ===== Gson =====
-keep class com.google.gson.** { *; }
-keep class com.google.gson.stream.** { *; }

# ===== Glide =====
-keep public class * implements com.bumptech.glide.module.GlideModule
-keep class * extends com.bumptech.glide.module.AppGlideModule { *; }
-keep public enum com.bumptech.glide.load.ImageHeaderParser$** {
    **[] $VALUES;
    public *;
}

# ===== Remove Logging in Release (not debug) =====
-assumenosideeffects class android.util.Log {
    public static *** d(...);
    public static *** v(...);
    public static *** i(...);
}

# ===== Keep Native Methods =====
-keepclasseswithmembernames class * {
    native <methods>;
}

# ===== Optimization =====
-optimizationpasses 5
-verbose

# ===== Keep CrashHandler =====
-keep class com.krishimitra.utils.CrashHandler { *; }
-keep class com.krishimitra.KrishiMitraApplication { *; }

# ===== Rename source file =====
-renamesourcefileattribute SourceFile