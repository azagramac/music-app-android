# ==============================================================================
# MUSIC - PROGUARD / R8 RULES
# ==============================================================================

# Keep line numbers for crash reporting
-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile

# Keep generic attributes
-keepattributes *Annotation*, Signature, InnerClasses, EnclosingMethod

# ==============================================================================
# ROOM DATABASE
# ==============================================================================
-keep class dev.azagra.music.data.** { *; }
-keepclassmembers class * extends androidx.room.RoomDatabase {
    <init>();
}

# ==============================================================================
# GSON & DATA CLASSES (Cache & Backup)
# ==============================================================================
-keep class dev.azagra.music.tools.Song { *; }
-keep class dev.azagra.music.library.PlaylistExportData { *; }
-keep class dev.azagra.music.library.PlaylistData { *; }
-keep class dev.azagra.music.library.SongMetadata { *; }
-keep class dev.azagra.music.library.LyricBackupItem { *; }
-keep class dev.azagra.music.playback.SavedPlaybackState { *; }

-keepclassmembers class * {
    @com.google.gson.annotations.SerializedName <fields>;
}

# ==============================================================================
# TOOLS, PLAYBACK & LIBRARY (PlaybackManager, MusicService, SettingsManager, audio pipeline)
# ==============================================================================
-keep class dev.azagra.music.tools.** { *; }
-keep class dev.azagra.music.playback.** { *; }
-keep class dev.azagra.music.library.** { *; }

# ==============================================================================
# AUDIO EFFECTS & MEDIA3 DIRECT OUTPUT (reflection in DynamicsEffect & DirectOutputAudioSink)
# ==============================================================================
-keep class dev.azagra.music.audio.** { *; }
-keep class androidx.media3.exoplayer.audio.DefaultAudioSink { *; }
-keep class androidx.media3.exoplayer.audio.AudioTrackAudioOutput { *; }

# ==============================================================================
# UI ACTIVITIES (EqualizerActivity, etc. — Compose state)
# ==============================================================================
-keep class dev.azagra.music.ui.** { *; }

# ==============================================================================
# JAUDIOTAGGER (Metadata extraction)
# ==============================================================================
-keep class org.jaudiotagger.** { *; }
-dontwarn org.jaudiotagger.**

# ==============================================================================
# KOTLIN COROUTINES
# ==============================================================================
-keepnames class kotlinx.coroutines.internal.MainDispatcherFactory {}
-keepnames class kotlinx.coroutines.CoroutineExceptionHandler {}
-keepclassmembernames class kotlinx.** {
    volatile <fields>;
}

# ==============================================================================
# OKIO / OKHTTP (transitive deps via Coil)
# ==============================================================================
-dontwarn okio.**
-dontwarn okhttp3.**

# ==============================================================================
# REMOTE PROVIDERS & NEXTLIB FFMPEG DECODERS
# ==============================================================================
-keep class dev.azagra.music.providers.** { *; }
-keep class dev.azagra.music.hardware.** { *; }
-keep class io.github.anilbeesetti.nextlib.** { *; }
-dontwarn io.github.anilbeesetti.nextlib.**
-keep class com.nothing.ketchum.** { *; }
-dontwarn com.nothing.ketchum.**

# ==============================================================================
# AI ENGINE & MODELS (Telemetry & Serialization)
# ==============================================================================
-keep class dev.azagra.music.ai.** { *; }
-keepclassmembers class dev.azagra.music.ai.** { *; }
