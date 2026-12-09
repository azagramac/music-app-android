package dev.azagra.music.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.content.Context
import android.content.Intent
import android.content.res.ColorStateList
import android.content.res.Configuration
import android.graphics.Bitmap
import android.os.Bundle
import android.util.SizeF
import android.view.View
import android.widget.RemoteViews
import dev.azagra.music.R
import dev.azagra.music.tools.MusicService
import dev.azagra.music.tools.MusicWidgetProvider
import dev.azagra.music.tools.SettingsManager
import dev.azagra.music.tools.Song
import dev.azagra.music.ui.activities.MainActivity

data class WidgetPlaybackSnapshot(
    val song: Song?,
    val isPlaying: Boolean,
    val positionMs: Long,
    val durationMs: Long,
    val outputIconRes: Int,
    val albumArt: Bitmap? = null,
    val wavePhaseRad: Float = 0f,
) {
    val progressFraction: Float
        get() = if (durationMs > 0L) (positionMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f) else 0f
}

/**
 * Builds the Material 3 Expressive adaptive widget using `RemoteViews(Map<SizeF, RemoteViews>)`
 * (API 31+, minSdk is 33) so the launcher switches variants smoothly without waking the app.
 */
object WidgetRenderer {
    private const val REQ_OPEN_APP = 1001
    private const val REQ_PLAY_PAUSE = 1002
    private const val REQ_PREV = 1003
    private const val REQ_NEXT = 1004
    private const val REQ_FAVORITE = 1005
    private const val REQ_OUTPUT = 1006
    private const val REQ_ADD_PLAYLIST = 1007

    /**
     * Resolves the exact [WidgetVariant] for a single widget instance from its launcher size options,
     * using portrait dimensions (`MIN_WIDTH` x `MAX_HEIGHT`) in portrait orientation and
     * landscape dimensions (`MAX_WIDTH` x `MIN_HEIGHT`) in landscape orientation.
     */
    fun resolveVariant(context: Context, options: Bundle?, settings: SettingsManager): WidgetVariant {
        if (options == null) return WidgetVariant.WIDE
        val isLandscape = context.resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
        val minW = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, 0)
        val maxW = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_WIDTH, 0)
        val minH = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, 0)
        val maxH = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT, 0)

        val widthDp = if (isLandscape) (if (maxW > 0) maxW else minW) else (if (minW > 0) minW else maxW)
        val heightDp = if (isLandscape) (if (minH > 0) minH else maxH) else (if (maxH > 0) maxH else minH)

        if (widthDp <= 0 || heightDp <= 0) return WidgetVariant.WIDE
        return WidgetLayoutSelector.select(
            widthDp = widthDp.toFloat(),
            heightDp = heightDp.toFloat(),
            smallShapeIsCircle = settings.widgetSmallShapeCircle,
        )
    }

    /**
     * Builds a single-variant full [RemoteViews] tailored to one widget instance's actual size,
     * avoiding 6x Binder payload bloat from multi-size RemoteViews maps on every update.
     */
    fun buildExpressiveRemoteViewsForInstance(
        context: Context,
        options: Bundle?,
        snapshot: WidgetPlaybackSnapshot,
        settings: SettingsManager,
    ): RemoteViews {
        val variant = resolveVariant(context, options, settings)
        val palette = WidgetColors.resolve(context, settings)
        val useNativeSystemTokens = WidgetColors.canUseNativeSystemTokens(settings)
        return buildVariant(
            context = context,
            variant = variant,
            snapshot = snapshot,
            settings = settings,
            palette = palette,
            useNativeSystemTokens = useNativeSystemTokens,
        )
    }

    /**
     * Builds a lightweight partial [RemoteViews] containing ONLY the wavy progress bar bitmap
     * for [AppWidgetManager.partiallyUpdateAppWidget] during active playback ticks (~15 KB vs full card).
     */
    fun buildProgressOnlyRemoteViews(
        context: Context,
        options: Bundle?,
        snapshot: WidgetPlaybackSnapshot,
        settings: SettingsManager,
    ): RemoteViews {
        val variant = resolveVariant(context, options, settings)
        val palette = WidgetColors.resolve(context, settings)
        val hasSong = snapshot.song != null
        val isPlaying = snapshot.isPlaying && hasSong
        val progressFraction = if (hasSong) snapshot.progressFraction else 0f
        val phase = if (isPlaying) snapshot.wavePhaseRad else 0f
        val views = RemoteViews(context.packageName, layoutResFor(variant))
        views.setImageViewBitmap(
            R.id.widget_progress_image,
            renderProgressBitmap(variant, progressFraction, isPlaying, phase, palette),
        )
        return views
    }

    private fun layoutResFor(variant: WidgetVariant): Int = when (variant) {
        WidgetVariant.WIDE -> R.layout.music_widget_expressive_wide
        WidgetVariant.LARGE -> R.layout.music_widget_expressive_large
        WidgetVariant.SQUARE -> R.layout.music_widget_expressive_square
        WidgetVariant.CIRCLE -> R.layout.music_widget_expressive_circle
        WidgetVariant.TALL -> R.layout.music_widget_expressive_tall
        WidgetVariant.STRIP -> R.layout.music_widget_expressive_strip
    }

    private fun renderProgressBitmap(
        variant: WidgetVariant,
        progressFraction: Float,
        isPlaying: Boolean,
        phase: Float,
        palette: WidgetPalette,
    ): Bitmap = when (variant) {
        WidgetVariant.CIRCLE -> WidgetProgressRenderer.drawArcWavyProgress(
            sizePx = 320,
            progressFraction = progressFraction,
            activeColor = palette.progressActive,
            trackColor = palette.progressTrack,
            isPlaying = isPlaying,
            phaseRad = phase,
        )
        WidgetVariant.STRIP -> WidgetProgressRenderer.drawLinearWavyProgress(
            widthPx = 320,
            heightPx = 18,
            progressFraction = progressFraction,
            activeColor = palette.progressActive,
            trackColor = palette.progressTrack,
            isPlaying = isPlaying,
            wavelengthPx = 28f,
            amplitudePx = 3.5f,
            phaseRad = phase,
        )
        WidgetVariant.SQUARE -> WidgetProgressRenderer.drawLinearWavyProgress(
            widthPx = 200,
            heightPx = 28,
            progressFraction = progressFraction,
            activeColor = palette.progressActive,
            trackColor = palette.progressTrack,
            isPlaying = isPlaying,
            wavelengthPx = 30f,
            amplitudePx = 5.0f,
            phaseRad = phase,
        )
        WidgetVariant.WIDE, WidgetVariant.LARGE, WidgetVariant.TALL -> WidgetProgressRenderer.drawLinearWavyProgress(
            widthPx = 320,
            heightPx = 30,
            progressFraction = progressFraction,
            activeColor = palette.progressActive,
            trackColor = palette.progressTrack,
            isPlaying = isPlaying,
            wavelengthPx = 36f,
            amplitudePx = 5.5f,
            phaseRad = phase,
        )
    }

    fun buildExpressiveRemoteViews(
        context: Context,
        snapshot: WidgetPlaybackSnapshot,
        settings: SettingsManager,
    ): RemoteViews {
        val palette = WidgetColors.resolve(context, settings)
        val useNativeSystemTokens = WidgetColors.canUseNativeSystemTokens(settings)
        val anchors = WidgetLayoutSelector.responsiveAnchors(settings.widgetSmallShapeCircle)

        // Build each unique variant only once to keep RemoteViews bitmap memory minimal
        val builtByVariant = mutableMapOf<WidgetVariant, RemoteViews>()
        for ((_, variant) in anchors) {
            if (variant !in builtByVariant) {
                builtByVariant[variant] = buildVariant(
                    context = context,
                    variant = variant,
                    snapshot = snapshot,
                    settings = settings,
                    palette = palette,
                    useNativeSystemTokens = useNativeSystemTokens,
                )
            }
        }

        val sizeMap = LinkedHashMap<SizeF, RemoteViews>(anchors.size)
        for ((size, variant) in anchors) {
            sizeMap[size] = builtByVariant.getValue(variant)
        }
        return RemoteViews(sizeMap)
    }

    private fun buildVariant(
        context: Context,
        variant: WidgetVariant,
        snapshot: WidgetPlaybackSnapshot,
        settings: SettingsManager,
        palette: WidgetPalette,
        useNativeSystemTokens: Boolean,
    ): RemoteViews {
        val layoutRes = layoutResFor(variant)

        val views = RemoteViews(context.packageName, layoutRes)
        val song = snapshot.song
        val hasSong = song != null
        val isPlaying = snapshot.isPlaying && hasSong

        // 1. Play/Pause icon & optional shape morph on pause
        views.setImageViewResource(
            R.id.widget_play_pause,
            if (isPlaying) R.drawable.ic_widget_pause else R.drawable.ic_widget_play,
        )
        val playBgRes = if (!isPlaying && settings.widgetPlayMorphOnPause) {
            R.drawable.widget_m3_play_squircle
        } else {
            R.drawable.widget_m3_play_circle
        }
        views.setInt(R.id.widget_play_pause, "setBackgroundResource", playBgRes)

        // 2. Equalizer status indicator (all variants except STRIP)
        if (variant != WidgetVariant.STRIP) {
            views.setInt(R.id.widget_eq_icon, "setImageAlpha", if (isPlaying) 255 else 97)
        }

        // 3. Output / Cast button (WIDE, LARGE, SQUARE, TALL)
        if (variant == WidgetVariant.WIDE || variant == WidgetVariant.LARGE || variant == WidgetVariant.SQUARE || variant == WidgetVariant.TALL) {
            views.setViewVisibility(
                R.id.widget_output_btn,
                if (settings.widgetShowOutputBadge) View.VISIBLE else View.GONE,
            )
            views.setImageViewResource(R.id.widget_output_btn, snapshot.outputIconRes)
        }

        // 3b. Album cover in LARGE (4x3 / 4x4) variant
        if (variant == WidgetVariant.LARGE) {
            if (hasSong && snapshot.albumArt != null) {
                views.setImageViewBitmap(R.id.widget_cover, snapshot.albumArt)
            } else {
                views.setImageViewResource(R.id.widget_cover, R.drawable.ic_music_placeholder)
            }
        }

        // 4. Title & Artist text (all except CIRCLE)
        val titleText = song?.title?.takeIf { it.isNotBlank() } ?: context.getString(R.string.app_name)
        val artistText = song?.artist?.takeIf { it.isNotBlank() } ?: context.getString(R.string.widget_tap_to_open)
        when (variant) {
            WidgetVariant.STRIP -> {
                val combined = if (song != null && song.artist.isNotBlank()) {
                    "$titleText · $artistText"
                } else {
                    titleText
                }
                views.setTextViewText(R.id.widget_title, combined)
            }
            WidgetVariant.WIDE, WidgetVariant.LARGE, WidgetVariant.SQUARE, WidgetVariant.TALL -> {
                views.setTextViewText(R.id.widget_title, titleText)
                views.setTextViewText(R.id.widget_artist, artistText)
            }
            WidgetVariant.CIRCLE -> Unit
        }

        // 5. Animated wavy progress bar (linear or arc)
        val progressFraction = if (hasSong) snapshot.progressFraction else 0f
        val phase = if (isPlaying) snapshot.wavePhaseRad else 0f
        val progressBitmap = renderProgressBitmap(variant, progressFraction, isPlaying, phase, palette)
        views.setImageViewBitmap(R.id.widget_progress_image, progressBitmap)

        // 6. Secondary actions: Add to Playlist & Favorite (WIDE, LARGE & TALL)
        if (variant == WidgetVariant.WIDE || variant == WidgetVariant.LARGE || variant == WidgetVariant.TALL) {
            val showPlaylist = settings.widgetShowPlaylistButton && hasSong
            val showFavorite = settings.widgetShowFavoriteButton && hasSong
            views.setViewVisibility(R.id.widget_add_playlist, if (showPlaylist) View.VISIBLE else View.GONE)
            views.setViewVisibility(R.id.widget_favorite, if (showFavorite) View.VISIBLE else View.GONE)
            if (variant == WidgetVariant.TALL) {
                views.setViewVisibility(
                    R.id.widget_secondary_row,
                    if (showPlaylist || showFavorite) View.VISIBLE else View.GONE,
                )
            }
            val isFavorite = song?.isFavorite == true
            views.setImageViewResource(
                R.id.widget_favorite,
                if (isFavorite) R.drawable.ic_favorite else R.drawable.ic_favorite_border,
            )
            views.setColorStateList(
                R.id.widget_favorite,
                "setImageTintList",
                ColorStateList.valueOf(if (isFavorite) palette.favoriteActive else palette.controlIcon),
            )
        }

        // 8. Apply dynamic / custom palette when not using pure native System tokens
        if (!useNativeSystemTokens) {
            applyRuntimePalette(views, variant, palette, song?.isFavorite == true)
        }

        // 9. PendingIntents (unique request codes, FLAG_IMMUTABLE)
        bindPendingIntents(context, views, variant)

        return views
    }

    private fun applyRuntimePalette(
        views: RemoteViews,
        variant: WidgetVariant,
        palette: WidgetPalette,
        isFavorite: Boolean,
    ) {
        val containerTargetId = if (variant == WidgetVariant.CIRCLE) {
            R.id.widget_circle_container
        } else {
            R.id.widget_root
        }
        views.setColorStateList(
            containerTargetId,
            "setBackgroundTintList",
            ColorStateList.valueOf(palette.container),
        )

        views.setColorStateList(
            R.id.widget_play_pause,
            "setBackgroundTintList",
            ColorStateList.valueOf(palette.playContainer),
        )
        views.setColorStateList(
            R.id.widget_play_pause,
            "setImageTintList",
            ColorStateList.valueOf(palette.onPlayContainer),
        )

        val controlTint = ColorStateList.valueOf(palette.controlIcon)
        views.setColorStateList(R.id.widget_prev, "setImageTintList", controlTint)
        views.setColorStateList(R.id.widget_next, "setImageTintList", controlTint)

        if (variant != WidgetVariant.STRIP) {
            views.setColorStateList(
                R.id.widget_eq_icon,
                "setImageTintList",
                ColorStateList.valueOf(palette.equalizerActive),
            )
        }

        if (variant == WidgetVariant.WIDE || variant == WidgetVariant.LARGE || variant == WidgetVariant.SQUARE || variant == WidgetVariant.TALL) {
            views.setColorStateList(
                R.id.widget_output_btn,
                "setBackgroundTintList",
                ColorStateList.valueOf(palette.outputContainer),
            )
            views.setColorStateList(
                R.id.widget_output_btn,
                "setImageTintList",
                ColorStateList.valueOf(palette.onOutputContainer),
            )
            views.setTextColor(R.id.widget_title, palette.onSurface)
            views.setTextColor(R.id.widget_artist, palette.onSurfaceVariant)
        } else if (variant == WidgetVariant.STRIP) {
            views.setTextColor(R.id.widget_title, palette.onSurface)
        }

        if (variant == WidgetVariant.WIDE || variant == WidgetVariant.LARGE || variant == WidgetVariant.TALL) {
            views.setColorStateList(R.id.widget_add_playlist, "setImageTintList", controlTint)
            views.setColorStateList(
                R.id.widget_favorite,
                "setImageTintList",
                ColorStateList.valueOf(if (isFavorite) palette.favoriteActive else palette.controlIcon),
            )
        }
    }

    private fun bindPendingIntents(
        context: Context,
        views: RemoteViews,
        variant: WidgetVariant,
    ) {
        val openAppIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_NEW_TASK
        }
        views.setOnClickPendingIntent(
            R.id.widget_root,
            PendingIntent.getActivity(
                context,
                REQ_OPEN_APP,
                openAppIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            ),
        )

        views.setOnClickPendingIntent(
            R.id.widget_play_pause,
            MusicWidgetProvider.getServicePendingIntent(context, MusicService.ACTION_PLAY_PAUSE, REQ_PLAY_PAUSE),
        )
        views.setOnClickPendingIntent(
            R.id.widget_prev,
            MusicWidgetProvider.getServicePendingIntent(context, MusicService.ACTION_PREVIOUS, REQ_PREV),
        )
        views.setOnClickPendingIntent(
            R.id.widget_next,
            MusicWidgetProvider.getServicePendingIntent(context, MusicService.ACTION_NEXT, REQ_NEXT),
        )

        if (variant == WidgetVariant.WIDE || variant == WidgetVariant.LARGE || variant == WidgetVariant.SQUARE || variant == WidgetVariant.TALL) {
            val outputIntent = Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_NEW_TASK
                putExtra(MainActivity.EXTRA_OPEN_AUDIO_OUTPUT, true)
            }
            views.setOnClickPendingIntent(
                R.id.widget_output_btn,
                PendingIntent.getActivity(
                    context,
                    REQ_OUTPUT,
                    outputIntent,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
                ),
            )
        }

        if (variant == WidgetVariant.WIDE || variant == WidgetVariant.LARGE || variant == WidgetVariant.TALL) {
            val playlistIntent = Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_NEW_TASK
                putExtra(MainActivity.EXTRA_EXPAND_PLAYER, true)
                putExtra(MainActivity.EXTRA_OPEN_ADD_TO_PLAYLIST, true)
            }
            views.setOnClickPendingIntent(
                R.id.widget_add_playlist,
                PendingIntent.getActivity(
                    context,
                    REQ_ADD_PLAYLIST,
                    playlistIntent,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
                ),
            )
            views.setOnClickPendingIntent(
                R.id.widget_favorite,
                MusicWidgetProvider.getServicePendingIntent(context, MusicService.ACTION_FAVORITE, REQ_FAVORITE),
            )
        }
    }
}
