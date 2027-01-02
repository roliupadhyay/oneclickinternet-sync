# Keep line numbers for crash diagnostics
-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile

# Preserve Kotlin reflection, serialization metadata, and generic signatures
-keepattributes Signature,*Annotation*,EnclosingMethod,InnerClasses

# Keep all OneClick classes, Kotlin metadata & Firestore/Moshi models so R8 never strips fields or constructors
-keep class kotlin.Metadata { *; }
-keep class com.oneclick.** { *; }
-keepclassmembers class com.oneclick.** { *; }

# Keep Firebase Firestore, Messaging, Storage, and App Check classes
-keep class com.google.firebase.** { *; }
-dontwarn com.google.firebase.**
-keep class com.google.android.gms.** { *; }
-dontwarn com.google.android.gms.**

# OkHttp & Retrofit / Moshi
-dontwarn okhttp3.**
-dontwarn okio.**
-keep class retrofit2.** { *; }
-keep class com.squareup.moshi.** { *; }
-keepattributes *Annotation*

# Preserve WebView JS interface if any
-keepclassmembers class * {
    @android.webkit.JavascriptInterface <methods>;
}

# Google ML Kit Barcode Scanning & CameraX
-keep class com.google.mlkit.** { *; }
-dontwarn com.google.mlkit.**
-keep class androidx.camera.** { *; }
-dontwarn androidx.camera.**

# OSMDroid offline map engine
-keep class org.osmdroid.** { *; }
-dontwarn org.osmdroid.**
