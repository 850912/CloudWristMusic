# ShizukuNotificationAccess intentionally calls a hidden Shizuku API through
# reflection. Keep its member names so the release build can still locate it.
-keepclassmembers class rikka.shizuku.Shizuku {
    *;
}

# Keep enum names and valueOf/values for persisted preferences and JSON caches
# (LyricsSource, UiCustomization enums, BackdropMode, RemoteSource).
-keepclassmembers enum com.cloudwrist.music.** {
    public static **[] values();
    public static ** valueOf(java.lang.String);
}

# These Android entry points are also declared in the manifest. Keeping their
# names makes release diagnostics and notification-listener rebinds auditable.
-keepnames class com.cloudwrist.music.MainActivity
-keepnames class com.cloudwrist.music.playback.MusicService
-keepnames class com.cloudwrist.music.remote.CloudSessionListenerService
-keepnames class com.cloudwrist.music.widget.CloudMusicWidgetProvider
-keepnames class com.cloudwrist.music.widget.CloudMusicTileService
-keepnames class com.cloudwrist.music.widget.CloudMusicQsTileService
-keepnames class com.cloudwrist.music.widget.CloudMusicComplicationService

# R8 full-mode release optimizations:
# - Aggressive class/member merging, access modification, and repackaging
# - Strip verbose/debug/info logs and Kotlin null-check parameter strings to shrink DEX size
-allowaccessmodification
-repackageclasses 'o'
-mergeinterfacesaggressively
-overloadaggressively
-renamesourcefileattribute SourceFile

-assumenosideeffects class android.util.Log {
    public static int v(...);
    public static int d(...);
    public static int i(...);
}

-assumenosideeffects class kotlin.jvm.internal.Intrinsics {
    public static void checkNotNull(java.lang.Object);
    public static void checkNotNull(java.lang.Object, java.lang.String);
    public static void checkExpressionValueIsNotNull(java.lang.Object, java.lang.String);
    public static void checkNotNullExpressionValue(java.lang.Object, java.lang.String);
    public static void checkParameterIsNotNull(java.lang.Object, java.lang.String);
    public static void checkNotNullParameter(java.lang.Object, java.lang.String);
}

# Keep Jellyfin Media3 FFmpeg decoder classes (loaded via reflection by DefaultRenderersFactory & JNI)
-keep class androidx.media3.decoder.ffmpeg.** { *; }
