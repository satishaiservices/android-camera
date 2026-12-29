# ChhayaCam Release R8 / ProGuard Rules

# CameraX & Camera2 Interop (keep reflection/service-loader entry points intact)
-keep class androidx.camera.** { *; }
-keep interface androidx.camera.** { *; }
-keep class androidx.camera.camera2.interop.** { *; }
-keep class androidx.camera.core.SurfaceProcessor { *; }
-keep class androidx.camera.core.CameraEffect { *; }
-keep class in.satishyadav.chhayacam.camera.ColorGradingSurfaceProcessor { *; }
-keep class in.satishyadav.chhayacam.camera.ColorGradingCameraEffect { *; }
-dontwarn androidx.camera.**

# AndroidX ExifInterface
-keep class androidx.exifinterface.media.ExifInterface { *; }

# ZXing Core offline QR decoder
-keep class com.google.zxing.** { *; }
-dontwarn com.google.zxing.**

# Preserve line numbers for clean crash diagnostics
-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile
