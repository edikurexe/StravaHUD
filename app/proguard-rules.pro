# Keep Media3 Transformer, Effect, ExoPlayer, Common & DataSource intact under R8
-keep class androidx.media3.** { *; }
-keep interface androidx.media3.** { *; }
-keep class com.google.common.** { *; }
-keep class com.stravahud.app.video.** { *; }

-dontwarn androidx.media3.**
-dontwarn com.google.common.**
-dontwarn org.checkerframework.**
-dontwarn com.google.errorprone.**
-dontwarn javax.annotation.**
