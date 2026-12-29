# Keep CameraX and Camera2 interop classes intact under R8
-keep class androidx.camera.** { *; }
-dontwarn androidx.camera.**
