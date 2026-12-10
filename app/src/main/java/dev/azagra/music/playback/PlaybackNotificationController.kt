@file:OptIn(androidx.media3.common.util.UnstableApi::class)
package dev.azagra.music.playback
import androidx.core.graphics.scale

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.content.res.Configuration
import android.graphics.Bitmap
import android.os.PowerManager
import android.util.Log
import android.view.View
import android.widget.RemoteViews
import androidx.annotation.OptIn
import androidx.core.app.NotificationCompat
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.MediaLibraryService.MediaLibrarySession
import androidx.media3.session.MediaStyleNotificationHelper
import dev.azagra.music.R
import dev.azagra.music.core.PowerPolicy
import dev.azagra.music.core.PowerPolicyState
import dev.azagra.music.core.runSafeOrNull
import dev.azagra.music.core.runSafeUnit
import dev.azagra.music.tools.ArtworkContentProvider
import dev.azagra.music.tools.MusicService
import dev.azagra.music.tools.MusicWidgetProvider
import dev.azagra.music.tools.PlaybackManager
import dev.azagra.music.tools.SettingsManager
import dev.azagra.music.tools.Song
import dev.azagra.music.ui.activities.MainActivity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream

/**
 * Controller extracted from [MusicService] owning playback notifications, Binder-safe
 * artwork compression, scrobbler metadata broadcasts, and Home Screen widget updates.
 */
@OptIn(UnstableApi::class)
internal class PlaybackNotificationController(
    context: Context,
    private val serviceScope: CoroutineScope,
    private val getSettings: () -> SettingsManager,
    private val getPlayerAdapter: () -> MusicAudioPlayerAdapter?,
    private val ensureMediaSession: () -> Unit,
    private val getMediaSession: () -> MediaLibrarySession?,
    private val getCurrentSong: () -> Song?,
    private val isPlaying: () -> Boolean,
    private val getDurationMs: () -> Int,
    private val getCurrentPositionMs: () -> Int,
    private val isNotificationDismissed: () -> Boolean,
    private val fetchAlbumArt: suspend (Song) -> Bitmap?,
    private val getOutputIconRes: () -> Int,
    private val getOutputName: () -> String,
    private val onStartForeground: (id: Int, notification: Notification, foregroundServiceType: Int) -> Unit,
) {
    private val appContext: Context = context.applicationContext

    private var widgetUpdateJob: Job? = null
    private var pendingNotificationJob: Job? = null
    private var notificationChannelCreated: Boolean = false
    private var hasPostedForegroundNotification: Boolean = false
    private var lastPostedNotificationKey: String? = null
    private var lastNotificationPostedElapsedMs: Long = 0L
    private var lastSongForBlur: Song? = null
    private var lastBlurredBitmap: Bitmap? = null
    private var lastSongForRounded: Song? = null
    private var cachedRoundedArt: Bitmap? = null
    private var currentNotificationArt: Bitmap? = null
    private var currentNotificationArtSongId: Long? = null

    fun bitmapToSafeByteArray(bitmap: Bitmap?): ByteArray? {
        if (bitmap == null) return null
        return runSafeOrNull("PlaybackNotificationController", "bitmapToSafeByteArray") {
            val maxDim = 1024
            val scaled = if (bitmap.width > maxDim || bitmap.height > maxDim) {
                val ratio = bitmap.width.toFloat() / bitmap.height.toFloat()
                val targetW = if (ratio >= 1f) maxDim else (maxDim * ratio).toInt().coerceAtLeast(1)
                val targetH = if (ratio >= 1f) (maxDim / ratio).toInt().coerceAtLeast(1) else maxDim
                bitmap.scale(targetW, targetH)
            } else {
                bitmap
            }

            var quality = 88
            var bytes: ByteArray
            while (true) {
                val stream = ByteArrayOutputStream()
                scaled.compress(Bitmap.CompressFormat.JPEG, quality, stream)
                bytes = stream.toByteArray()
                if (bytes.size <= 256 * 1024 || quality <= 50) {
                    break
                }
                quality -= 8
            }

            if (bytes.size > 256 * 1024) {
                val fallbackDim = 720
                val fallbackBmp = scaled.scale(fallbackDim, fallbackDim)
                val stream = ByteArrayOutputStream()
                fallbackBmp.compress(Bitmap.CompressFormat.JPEG, 80, stream)
                bytes = stream.toByteArray()
                if (fallbackBmp != scaled) {
                    fallbackBmp.recycle()
                }
            }

            if (scaled != bitmap) {
                scaled.recycle()
            }
            bytes
        }
    }

    fun broadcastMediaMetadata(song: Song?, isPlaying: Boolean) {
        if (song == null) return
        runSafeUnit("PlaybackNotificationController", "broadcastMediaMetadata") {
            val dur = if (song.duration > 0) song.duration else getDurationMs().toLong().coerceAtLeast(0L)
            val pos = getCurrentPositionMs().toLong().coerceAtLeast(0L)
            val pkg = appContext.packageName
            val metaIntent = Intent("com.android.music.metachanged").apply {
                putExtra("id", song.id)
                putExtra("artist", song.artist)
                putExtra("album", song.album)
                putExtra("track", song.title)
                putExtra("song", song.title)
                putExtra("playing", isPlaying)
                putExtra("isPlaying", isPlaying)
                putExtra("duration", dur)
                putExtra("position", pos)
                putExtra("package", pkg)
                putExtra("scrobbling_source", pkg)
            }
            appContext.sendBroadcast(metaIntent)

            val stateIntent = Intent("com.android.music.playstatechanged").apply {
                putExtra("id", song.id)
                putExtra("artist", song.artist)
                putExtra("album", song.album)
                putExtra("track", song.title)
                putExtra("song", song.title)
                putExtra("playing", isPlaying)
                putExtra("isPlaying", isPlaying)
                putExtra("duration", dur)
                putExtra("position", pos)
                putExtra("package", pkg)
                putExtra("scrobbling_source", pkg)
            }
            appContext.sendBroadcast(stateIntent)
        }
    }

    fun showNotification(
        song: Song,
        isPlaying: Boolean,
        art: Bitmap? = null,
        keepForeground: Boolean = false,
    ) {
        if (!isPlaying && !keepForeground && isNotificationDismissed()) {
            return
        }
        ArtworkContentProvider.registerSong(song)

        if (art != null) {
            val maxNotificationDim = 1024
            val scaled = if (art.width > maxNotificationDim || art.height > maxNotificationDim) {
                val ratio = art.width.toFloat() / art.height.toFloat()
                val targetW = if (ratio >= 1f) maxNotificationDim else (maxNotificationDim * ratio).toInt().coerceAtLeast(1)
                val targetH = if (ratio >= 1f) (maxNotificationDim / ratio).toInt().coerceAtLeast(1) else maxNotificationDim
                runSafeOrNull("PlaybackNotificationController", "scaleNotificationArt") {
                    art.scale(targetW, targetH)
                } ?: art
            } else {
                art
            }
            currentNotificationArt = scaled
            currentNotificationArtSongId = song.id
        }

        val effectiveArt = if (currentNotificationArtSongId == song.id) currentNotificationArt else art

        val newArtBytes = if (effectiveArt != null) bitmapToSafeByteArray(effectiveArt) else null
        val adapter = getPlayerAdapter()
        if (adapter?.currentArtworkData?.contentEquals(newArtBytes) != true) {
            adapter?.currentArtworkData = newArtBytes
            adapter?.notifyStateChanged()
        }

        val pm = PlaybackManager.getInstance(appContext)
        val notificationKey = "${song.id}|$isPlaying|$keepForeground|${effectiveArt != null}|${pm.isShuffle}|${song.isFavorite}"
        val nowElapsed = android.os.SystemClock.elapsedRealtime()
        val elapsedSinceLastPost = nowElapsed - lastNotificationPostedElapsedMs

        if (hasPostedForegroundNotification && notificationKey == lastPostedNotificationKey && elapsedSinceLastPost < 1500L) {
            return
        }

        if (hasPostedForegroundNotification && elapsedSinceLastPost < MIN_NOTIFICATION_POST_INTERVAL_MS) {
            pendingNotificationJob?.cancel()
            val delayMs = (MIN_NOTIFICATION_POST_INTERVAL_MS - elapsedSinceLastPost).coerceAtLeast(16L)
            pendingNotificationJob = serviceScope.launch {
                delay(delayMs)
                postNotificationNow(song, isPlaying, effectiveArt, keepForeground, pm, notificationKey)
            }
            return
        }

        pendingNotificationJob?.cancel()
        pendingNotificationJob = null
        postNotificationNow(song, isPlaying, effectiveArt, keepForeground, pm, notificationKey)
    }

    private fun postNotificationNow(
        song: Song,
        isPlaying: Boolean,
        effectiveArt: Bitmap?,
        keepForeground: Boolean,
        pm: PlaybackManager,
        notificationKey: String,
    ) {
        val channelId = "music_playback_channel"
        if (!notificationChannelCreated) {
            val channel = NotificationChannel(
                channelId, "Music Playback", NotificationManager.IMPORTANCE_LOW
            )
            appContext.getSystemService(NotificationManager::class.java)?.createNotificationChannel(channel)
            notificationChannelCreated = true
        }

        val intent = Intent(appContext, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_NEW_TASK
        }
        val pendingIntent = PendingIntent.getActivity(
            appContext, 0, intent, PendingIntent.FLAG_IMMUTABLE
        )

        val playPauseAction = if (isPlaying) {
            NotificationCompat.Action(
                android.R.drawable.ic_media_pause, "Pause",
                getServicePendingIntent(MusicService.ACTION_PAUSE)
            )
        } else {
            NotificationCompat.Action(
                android.R.drawable.ic_media_play, "Play",
                getServicePendingIntent(MusicService.ACTION_PLAY)
            )
        }

        val shuffleAction = NotificationCompat.Action(
            if (pm.isShuffle) R.drawable.ic_shuffle_on else R.drawable.ic_shuffle,
            "Shuffle",
            getServicePendingIntent(MusicService.ACTION_SHUFFLE)
        )

        val favoriteAction = NotificationCompat.Action(
            if (song.isFavorite) R.drawable.ic_favorite else R.drawable.ic_favorite_border,
            "Favorite",
            getServicePendingIntent(MusicService.ACTION_FAVORITE)
        )

        val builder = NotificationCompat.Builder(appContext, channelId)
            .setSmallIcon(R.drawable.ic_notification)
            .setLargeIcon(effectiveArt)
            .setContentTitle(song.title)
            .setContentText(song.artist)
            .setOngoing(isPlaying || keepForeground)
            .setContentIntent(pendingIntent)
            .setDeleteIntent(getServicePendingIntent(MusicService.ACTION_DISMISS))
            .setSilent(true)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .addAction(android.R.drawable.ic_media_previous, "Previous", getServicePendingIntent(MusicService.ACTION_PREVIOUS))
            .addAction(playPauseAction)
            .addAction(android.R.drawable.ic_media_next, "Next", getServicePendingIntent(MusicService.ACTION_NEXT))
            .addAction(shuffleAction)
            .addAction(favoriteAction)

        ensureMediaSession()
        getMediaSession()?.let { session ->
            builder.setStyle(
                MediaStyleNotificationHelper.MediaStyle(session)
                    .setShowActionsInCompactView(0, 1, 2)
            )
        }

        val notification = builder.build()
        lastPostedNotificationKey = notificationKey
        lastNotificationPostedElapsedMs = android.os.SystemClock.elapsedRealtime()
        hasPostedForegroundNotification = true

        try {
            onStartForeground(1, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK)
        } catch (e: Exception) {
            Log.w("PlaybackNotification", "startForeground failed: ${e.message}")
            appContext.getSystemService(NotificationManager::class.java)?.notify(1, notification)
        }
    }

    private fun getServicePendingIntent(action: String): PendingIntent {
        val intent = Intent(appContext, MusicService::class.java).apply {
            this.action = action
        }
        val useForegroundService = action != MusicService.ACTION_DISMISS
        return if (useForegroundService) {
            PendingIntent.getForegroundService(
                appContext,
                action.hashCode(),
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
        } else {
            PendingIntent.getService(
                appContext,
                action.hashCode(),
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
        }
    }

    fun startWidgetUpdateTimer() {
        PowerPolicy.refreshDisplayState(appContext)
        widgetUpdateJob?.cancel()
        widgetUpdateJob = serviceScope.launch {
            PowerPolicy.state.collectLatest { policy ->
                val baseInterval = policy.widgetUpdateIntervalMs(getSettings().widgetPowerSaveInterval)
                if (baseInterval <= 0L) {
                    return@collectLatest
                }
                val tickMs = if (baseInterval == PowerPolicyState.WIDGET_INTERVAL_NORMAL_MS) {
                    WIDGET_PROGRESS_SMOOTH_TICK_MS
                } else {
                    baseInterval
                }
                // Sync full widget once when entering an active (unlocked, screen-on) window
                // so track changes that occurred while screen-off are reflected immediately.
                if (isPlaying()) {
                    updateWidget()
                }
                delay(tickMs)
                while (isActive) {
                    val currentBase = PowerPolicy.state.value.widgetUpdateIntervalMs(getSettings().widgetPowerSaveInterval)
                    if (currentBase <= 0L) break
                    if (isPlaying()) {
                        updateWidgetProgressOnly()
                    }
                    delay(tickMs)
                }
            }
        }
    }

    /**
     * Lightweight progress-only partial update for Expressive widget instances (~38 KB linear /
     * ~196 KB circle bitmap via [AppWidgetManager.partiallyUpdateAppWidget]) so the Material 3
     * wavy progress bar animates smoothly without re-sending album artwork or full layouts over Binder.
     */
    private fun updateWidgetProgressOnly() {
        val song = getCurrentSong() ?: return
        val playing = isPlaying()
        val settingsManager = getSettings()
        val posMs = getCurrentPositionMs().toLong().coerceAtLeast(0L)
        val durMs = getDurationMs().toLong().takeIf { it > 0L } ?: song.duration

        val appWidgetManager = AppWidgetManager.getInstance(appContext)
        val expressiveIds = appWidgetManager.getAppWidgetIds(
            ComponentName(appContext, MusicWidgetProvider::class.java)
        )
        if (expressiveIds.isEmpty()) return

        val phaseRad = dev.azagra.music.widget.WidgetProgressRenderer.computeWavePhaseRad(
            elapsedRealtimeMs = android.os.SystemClock.elapsedRealtime(),
            isPlaying = playing,
        )
        val snapshot = dev.azagra.music.widget.WidgetPlaybackSnapshot(
            song = song,
            isPlaying = playing,
            positionMs = posMs,
            durationMs = durMs,
            outputIconRes = getOutputIconRes(),
            albumArt = null,
            wavePhaseRad = phaseRad,
        )
        for (appWidgetId in expressiveIds) {
            val options = appWidgetManager.getAppWidgetOptions(appWidgetId)
            val partialViews = dev.azagra.music.widget.WidgetRenderer.buildProgressOnlyRemoteViews(
                context = appContext,
                options = options,
                snapshot = snapshot,
                settings = settingsManager,
            )
            appWidgetManager.partiallyUpdateAppWidget(appWidgetId, partialViews)
        }
    }

    fun stopWidgetUpdateTimer() {
        widgetUpdateJob?.cancel()
    }

    fun invalidateWidgetArtCache() {
        lastSongForRounded = null
        lastSongForBlur = null
        cachedRoundedArt = null
        lastBlurredBitmap = null
    }

    fun updateWidget() {
        PowerPolicy.refreshDisplayState(appContext)
        val pm = PlaybackManager.getInstance(appContext)
        if (pm.currentSong == null && !pm.stateRestored) {
            pm.restorePlaybackState()
        }
        val song = getCurrentSong()
        val playing = isPlaying()
        val settingsManager = getSettings()

        serviceScope.launch {
            val appWidgetManager = AppWidgetManager.getInstance(appContext)
            val expressiveIds = appWidgetManager.getAppWidgetIds(
                ComponentName(appContext, MusicWidgetProvider::class.java)
            )
            val classicIds = appWidgetManager.getAppWidgetIds(
                ComponentName(appContext, dev.azagra.music.widget.ClassicMusicWidgetProvider::class.java)
            )

            if (expressiveIds.isEmpty() && classicIds.isEmpty()) return@launch

            if (expressiveIds.isNotEmpty()) {
                if (song != null && (lastSongForRounded != song || cachedRoundedArt == null)) {
                    val art = fetchAlbumArt(song)
                    if (art != null) {
                        lastSongForRounded = song
                        withContext(Dispatchers.IO) {
                            cachedRoundedArt = MusicWidgetProvider.getRoundedCornerBitmap(art, 28)
                        }
                    } else {
                        lastSongForRounded = null
                        cachedRoundedArt = null
                    }
                } else if (song == null) {
                    lastSongForRounded = null
                    cachedRoundedArt = null
                }

                // Read live position/duration AFTER async artwork fetch so progress is never stale
                val livePlaying = isPlaying()
                val livePosMs = getCurrentPositionMs().toLong().coerceAtLeast(0L)
                val liveDurMs = getDurationMs().toLong().takeIf { it > 0L } ?: (song?.duration ?: 0L)
                val phaseRad = dev.azagra.music.widget.WidgetProgressRenderer.computeWavePhaseRad(
                    elapsedRealtimeMs = android.os.SystemClock.elapsedRealtime(),
                    isPlaying = livePlaying,
                )

                val snapshot = dev.azagra.music.widget.WidgetPlaybackSnapshot(
                    song = song,
                    isPlaying = livePlaying,
                    positionMs = livePosMs,
                    durationMs = liveDurMs,
                    outputIconRes = getOutputIconRes(),
                    albumArt = cachedRoundedArt,
                    wavePhaseRad = phaseRad,
                )
                for (appWidgetId in expressiveIds) {
                    val options = appWidgetManager.getAppWidgetOptions(appWidgetId)
                    val expressiveViews = dev.azagra.music.widget.WidgetRenderer.buildExpressiveRemoteViewsForInstance(
                        context = appContext,
                        options = options,
                        snapshot = snapshot,
                        settings = settingsManager,
                    )
                    appWidgetManager.updateAppWidget(appWidgetId, expressiveViews)
                }
            }

            if (classicIds.isEmpty()) return@launch

            val appWidgetIds = classicIds

            if (song != null && (lastSongForRounded != song || cachedRoundedArt == null)) {
                val art = fetchAlbumArt(song)
                if (art != null) {
                    lastSongForRounded = song
                    lastSongForBlur = song
                    withContext(Dispatchers.IO) {
                        cachedRoundedArt = when {
                            settingsManager.widgetCircularCover && settingsManager.widgetVinylCover ->
                                MusicWidgetProvider.getVinylRecordBitmap(art)
                            settingsManager.widgetCircularCover ->
                                MusicWidgetProvider.getCircularBitmap(art)
                            else ->
                                MusicWidgetProvider.getSquareScaledBitmap(art)
                        }
                        val blurRadius = (settingsManager.widgetBackgroundBlur * 0.5f).toInt().coerceIn(3, 50)
                        lastBlurredBitmap = MusicWidgetProvider.getBlurredBitmap(
                            appContext,
                            art,
                            blurRadius,
                            28,
                            settingsManager.widgetBackgroundDarkness
                        )
                    }
                } else {
                    lastSongForRounded = null
                    lastSongForBlur = null
                    cachedRoundedArt = null
                    lastBlurredBitmap = null
                }
            } else if (song == null) {
                lastSongForRounded = null
                lastSongForBlur = null
                cachedRoundedArt = null
                lastBlurredBitmap = null
            }

            for (appWidgetId in appWidgetIds) {
                val options = appWidgetManager.getAppWidgetOptions(appWidgetId)
                val layoutResId = MusicWidgetProvider.getWidgetLayoutResId(appContext, options)
                val views = RemoteViews(appContext.packageName, layoutResId)
                MusicWidgetProvider.applyWidgetStyling(appContext, views, settingsManager)
                MusicWidgetProvider.applyWidgetResponsiveLayout(appContext, views, options)

                if (song != null) {
                    views.setTextViewText(R.id.widget_title, song.title)
                    views.setTextViewText(R.id.widget_artist, song.artist)

                    views.setImageViewResource(
                        R.id.widget_play_pause,
                        if (playing) R.drawable.ic_widget_pause else R.drawable.ic_widget_play
                    )

                    views.setImageViewResource(R.id.widget_output_icon, getOutputIconRes())
                    views.setTextViewText(R.id.widget_output_text, getOutputName())

                    if (cachedRoundedArt != null) {
                        views.setImageViewBitmap(R.id.widget_cover, cachedRoundedArt)
                    } else {
                        views.setImageViewResource(R.id.widget_cover, R.drawable.ic_music_placeholder)
                    }

                    if (settingsManager.widgetUseSolidBackground) {
                        val isNight = (appContext.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES
                        val solidColor = if (isNight) 0xFF000000.toInt() else 0xFFFFFFFF.toInt()
                        views.setImageViewBitmap(R.id.widget_blur_bg, MusicWidgetProvider.getSolidColorBitmap(solidColor))
                        views.setViewVisibility(R.id.widget_blur_bg, View.VISIBLE)
                    } else if (lastBlurredBitmap != null) {
                        views.setImageViewBitmap(R.id.widget_blur_bg, lastBlurredBitmap)
                        views.setViewVisibility(R.id.widget_blur_bg, View.VISIBLE)
                    } else {
                        views.setViewVisibility(R.id.widget_blur_bg, View.GONE)
                    }
                } else {
                    views.setTextViewText(R.id.widget_title, appContext.getString(R.string.no_song_playing))
                    views.setTextViewText(R.id.widget_artist, "")

                    views.setImageViewResource(R.id.widget_cover, R.drawable.ic_music_placeholder)
                    if (settingsManager.widgetUseSolidBackground) {
                        val isNight = (appContext.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES
                        val solidColor = if (isNight) 0xFF000000.toInt() else 0xFFFFFFFF.toInt()
                        views.setImageViewBitmap(R.id.widget_blur_bg, MusicWidgetProvider.getSolidColorBitmap(solidColor))
                        views.setViewVisibility(R.id.widget_blur_bg, View.VISIBLE)
                    } else {
                        views.setViewVisibility(R.id.widget_blur_bg, View.GONE)
                    }
                }

                views.setOnClickPendingIntent(
                    R.id.widget_play_pause,
                    MusicWidgetProvider.getServicePendingIntent(
                        appContext,
                        if (playing) MusicService.ACTION_PAUSE else MusicService.ACTION_PLAY
                    )
                )
                views.setOnClickPendingIntent(
                    R.id.widget_prev,
                    MusicWidgetProvider.getServicePendingIntent(appContext, MusicService.ACTION_PREVIOUS)
                )
                views.setOnClickPendingIntent(
                    R.id.widget_next,
                    MusicWidgetProvider.getServicePendingIntent(appContext, MusicService.ACTION_NEXT)
                )

                val intent = Intent(appContext, MainActivity::class.java).apply {
                    flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_NEW_TASK
                }
                val pendingIntent = PendingIntent.getActivity(appContext, 0, intent, PendingIntent.FLAG_IMMUTABLE)
                views.setOnClickPendingIntent(R.id.widget_root, pendingIntent)

                appWidgetManager.updateAppWidget(appWidgetId, views)
            }
        }
    }

    companion object {
        private const val WIDGET_PROGRESS_SMOOTH_TICK_MS = 350L
        private const val MIN_NOTIFICATION_POST_INTERVAL_MS = 260L
    }
}
