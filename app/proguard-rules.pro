# Keep line numbers for crash diagnostics
-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile

# Preserve Kotlin reflection, serialization metadata, and generic signatures
-keepattributes Signature,*Annotation*,EnclosingMethod,InnerClasses

# Keep OneClick data models serialized to/from Firestore & Moshi
-keep class com.oneclick.adminsync.data.model.** { *; }
-keep class com.oneclick.adminsync.update.AppUpdateInfo { *; }
-keep class com.oneclick.adminsync.pdf.ParsedCustomerRow { *; }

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
