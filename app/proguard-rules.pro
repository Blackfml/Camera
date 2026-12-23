# Preserve CameraX / Camera2 / Extensions config providers & reflection targets
-keep class br.com.camera.app.CameraApplication { *; }
-keep class br.com.camera.app.model.** { *; }
-keep class androidx.camera.** { *; }
-keep interface androidx.camera.** { *; }
-keepclassmembers class * extends androidx.camera.core.impl.Config$Option { *; }

# Preserve AndroidX CameraX Extensions vendor stubs if present
-dontwarn androidx.camera.extensions.impl.**

# Preserve DataStore & Protobuf reflective fields
-keepclassmembers class * extends androidx.datastore.preferences.protobuf.GeneratedMessageLite {
    <fields>;
}

# Keep ExifInterface annotations/constants
-keep class androidx.exifinterface.media.ExifInterface { *; }
