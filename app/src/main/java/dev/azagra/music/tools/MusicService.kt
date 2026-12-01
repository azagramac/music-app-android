@file:OptIn(androidx.media3.common.util.UnstableApi::class)
package dev.azagra.music.tools

import android.app.*
import android.app.UiModeManager
import android.content.*
import android.content.res.Configuration
import android.media.AudioDeviceCallback
import android.os.Binder
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.net.Uri
import android.content.ContentUris
import android.os.Bundle
import android.os.Environment
import android.os.PowerManager
import dev.azagra.music.data.MusicDatabase
import dev.azagra.music.audio.BalanceAudioProcessor
import dev.azagra.music.audio.BluetoothAudioInspector
import dev.azagra.music.audio.DirectOutputAudioSink
import dev.azagra.music.audio.HiResDspAudioProcessor
import dev.azagra.music.audio.MusicRenderersFactory
import dev.azagra.music.audio.ParametricEqPresets
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import coil.ImageLoader
import coil.imageLoader
import coil.request.ImageRequest
import coil.request.SuccessResult
import dev.azagra.music.R
import dev.azagra.music.audio.BalanceEffect
import dev.azagra.music.audio.DynamicsEffect
import dev.azagra.music.audio.LoudnessEffect
import dev.azagra.music.audio.ReverbEffect
import dev.azagra.music.ui.activities.MainActivity
import kotlinx.coroutines.*
import android.media.audiofx.Equalizer
import android.media.audiofx.BassBoost
import android.media.audiofx.Virtualizer
import android.media.AudioManager
import android.media.AudioFocusRequest
import android.media.AudioAttributes
import android.media.MediaMetadataRetriever
import java.io.File
import java.util.regex.Pattern
import android.util.Log
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.pm.ServiceInfo
import android.graphics.Bitmap
import android.widget.RemoteViews
import android.media.AudioDeviceInfo
import android.media.audiofx.AudioEffect
import android.view.KeyEvent
import android.view.View
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes as Media3AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.HeartRating
import androidx.media3.common.PlaybackException
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Rating
import androidx.media3.common.TrackSelectionParameters
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.DecoderReuseEvaluation
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.analytics.AnalyticsListener
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.trackselection.DefaultTrackSelector
import androidx.media3.session.*
import dev.azagra.music.audio.OutputConfigurationUtils
import dev.azagra.music.audio.OutputConfigurationUtils.toModel
import dev.azagra.music.hardware.NothingGlyphController
import dev.azagra.music.providers.ProvidersManager
import dev.azagra.music.providers.RemoteAudioCacheManager
import dev.azagra.music.providers.RemoteLibraryRepository
import dev.azagra.music.providers.ScrobbleManager
import kotlinx.coroutines.flow.first
import androidx.media3.session.MediaLibraryService.MediaLibrarySession
import androidx.media3.session.MediaLibraryService.LibraryParams
import com.google.common.collect.ImmutableList
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import com.google.common.util.concurrent.SettableFuture

@OptIn(UnstableApi::class, ExperimentalCoroutinesApi::class)
@Suppress("DEPRECATION")
class MusicService : MediaLibraryService() {
    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaLibrarySession? {
        ensureMediaSession()
        return mediaSession
    }

    private var musicPlayerAdapter: MusicAudioPlayerAdapter? = null
    private var activeSong: Song? = null
    private var exoPlayer: ExoPlayer? = null
    private var secondaryPlayer: ExoPlayer? = null
    private var primaryRenderersFactory: MusicRenderersFactory? = null
    private var secondaryRenderersFactory: MusicRenderersFactory? = null
    private var primaryTrackSelector: DefaultTrackSelector? = null
    private var secondaryTrackSelector: DefaultTrackSelector? = null
    private val primaryBalanceProcessor = BalanceAudioProcessor()
    private val secondaryBalanceProcessor = BalanceAudioProcessor()
    private val primaryHiResDspProcessor = HiResDspAudioProcessor()
    private val secondaryHiResDspProcessor = HiResDspAudioProcessor()
    private var bluetoothAudioInspector: BluetoothAudioInspector? = null
    private var nothingGlyphController: NothingGlyphController? = null
    private var audioDeviceCallback: AudioDeviceCallback? = null
    private val connectedCarControllers = java.util.concurrent.ConcurrentHashMap.newKeySet<String>()
    private var carModeReceiver: BroadcastReceiver? = null
    @Volatile private var lastCarModeActive: Boolean = false
    @Volatile private var lastAppliedPreferredDeviceId: Int = -1
    @Volatile private var lastAppliedDirectOutputEnabled: Boolean? = null
    @Volatile private var lastAppliedOffloadEnabled: Boolean? = null
    private var autoResumeJob: Job? = null

    @Volatile private var currentInputFormat: Format? = null
    @Volatile private var currentAudioTrackConfig: AudioSink.AudioTrackConfig? = null
    @Volatile private var currentAudioDeviceInfo: AudioDeviceInfo? = null
    @Volatile private var currentDirectOutputActive: Boolean = false
    @Volatile private var lastEngineFloatEnabled: Boolean = false
    @Volatile private var lastEngineDirectEnabled: Boolean = false
    @Volatile private var triedPathFallbackForActiveSong: Boolean = false
    @Volatile private var pendingStartPlayOnReady: Boolean = true
    @Volatile private var sleepFadeScale: Float = 1.0f
    private var lastStartedScrobbleSongId: Long? = null
    private var lastSubmittedScrobbleSongId: Long? = null
    private var currentTrackStartedAtSec: Long = 0L
    private var currentTrackAccumulatedPlayMs: Long = 0L
    private var externalEqSessionId: Int = C.AUDIO_SESSION_ID_UNSET
    private val autoSearchCache = LinkedHashMap<String, List<MediaItem>>()
    private var isCrossfading = false
    private var crossfadeJob: Job? = null
    @Volatile private var isPlayerPrepared = false
    @Volatile private var isSecondaryPrepared = false
    private var mediaSession: MediaLibrarySession? = null
    private val binder = MusicBinder()
    private val serviceScope = CoroutineScope(Dispatchers.Main + Job())

    internal var equalizer: Equalizer? = null
    internal var bassBoost: BassBoost? = null
    internal var virtualizer: Virtualizer? = null

    internal var loudnessEffect: LoudnessEffect? = null
    internal var reverbEffect: ReverbEffect? = null
    internal var dynamicsEffect: DynamicsEffect? = null

    private var secondaryEqualizer: Equalizer? = null
    private var secondaryBassBoost: BassBoost? = null
    private var secondaryVirtualizer: Virtualizer? = null

    private lateinit var settingsManager: SettingsManager
    private lateinit var audioManager: AudioManager
    private var audioFocusRequest: AudioFocusRequest? = null
    private var hasAudioFocus = false
    private var resumeOnFocusGain = false
    internal var wasPlayingBeforeLoss = false
    private var isDucked = false
    private var wakeLock: PowerManager.WakeLock? = null

    private val playbackAudioAttributes: AudioAttributes by lazy {
        AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_MEDIA)
            .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
            .build()
    }

    private fun buildMedia3AudioAttributes(
        spatialEnabled: Boolean = ::settingsManager.isInitialized && settingsManager.isSpatialAudioEnabled,
    ): Media3AudioAttributes {
        val spatialBehavior = if (spatialEnabled) {
            C.SPATIALIZATION_BEHAVIOR_AUTO
        } else {
            C.SPATIALIZATION_BEHAVIOR_NEVER
        }
        return Media3AudioAttributes.Builder()
            .setUsage(C.USAGE_MEDIA)
            .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
            .setSpatializationBehavior(spatialBehavior)
            .build()
    }

    private fun acquireWakeLock(timeoutMs: Long = 0L) {
        try {
            if (wakeLock == null) {
                val powerManager = getSystemService(Context.POWER_SERVICE) as? PowerManager
                wakeLock = powerManager?.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "Music:MusicPlaybackWakeLock")?.apply {
                    setReferenceCounted(false)
                }
            }
            wakeLock?.let { wl ->
                if (!wl.isHeld) {
                    if (timeoutMs > 0) {
                        wl.acquire(timeoutMs)
                    } else {
                        wl.acquire()
                    }
                }
            }
        } catch (e: Exception) {
            Log.w("MusicService", "Error acquiring wake lock: ${e.message}")
        }
    }

    private fun releaseWakeLock() {
        try {
            wakeLock?.let { wl ->
                if (wl.isHeld) {
                    wl.release()
                }
            }
        } catch (e: Exception) {
            Log.w("MusicService", "Error releasing wake lock: ${e.message}")
        }
    }

    private fun buildOffloadPreferences(
        directOutputEnabled: Boolean,
        offloadEnabled: Boolean,
    ): TrackSelectionParameters.AudioOffloadPreferences {
        val mode = if (offloadEnabled && !directOutputEnabled) {
            TrackSelectionParameters.AudioOffloadPreferences.AUDIO_OFFLOAD_MODE_ENABLED
        } else {
            TrackSelectionParameters.AudioOffloadPreferences.AUDIO_OFFLOAD_MODE_DISABLED
        }
        return TrackSelectionParameters.AudioOffloadPreferences.Builder()
            .setAudioOffloadMode(mode)
            .setIsGaplessSupportRequired(false)
            .setIsSpeedChangeSupportRequired(false)
            .build()
    }

    private fun resolveFallbackOutputDeviceInfo(): AudioDeviceInfo? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.M) return null
        val devices = runCatching { audioManager.getDevices(AudioManager.GET_DEVICES_OUTPUTS) }
            .getOrNull() ?: return null
        return devices.firstOrNull {
            it.type == AudioDeviceInfo.TYPE_USB_DEVICE ||
                it.type == AudioDeviceInfo.TYPE_USB_HEADSET ||
                it.type == AudioDeviceInfo.TYPE_WIRED_HEADPHONES ||
                it.type == AudioDeviceInfo.TYPE_WIRED_HEADSET
        } ?: devices.firstOrNull {
            it.type == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP ||
                it.type == AudioDeviceInfo.TYPE_BLUETOOTH_SCO
        } ?: devices.firstOrNull()
    }

    private fun publishOutputConfiguration() {
        val format = currentInputFormat
        val trackConfig = currentAudioTrackConfig
        val deviceInfo = currentAudioDeviceInfo ?: resolveFallbackOutputDeviceInfo()
        val config = if (format != null && trackConfig != null && deviceInfo != null) {
            val source = format.toModel()
            val transcoding = OutputConfigurationUtils.buildOutputTranscoding(
                audioTrackConfig = trackConfig,
                format = format,
                directOutputActive = currentDirectOutputActive,
            )
            val device = deviceInfo.toModel()
            OutputConfigurationUtils.classifyNullable(source, transcoding, device)
        } else null
        PlaybackManager.getInstance(applicationContext).updateOutputConfiguration(config)
    }

    private fun attachPrimaryAnalyticsListener(player: ExoPlayer) {
        player.addAnalyticsListener(object : AnalyticsListener {
            override fun onAudioInputFormatChanged(
                eventTime: AnalyticsListener.EventTime,
                format: Format,
                decoderReuseEvaluation: DecoderReuseEvaluation?,
            ) {
                if (exoPlayer !== player) return
                currentInputFormat = format
                publishOutputConfiguration()
            }
        })
    }

    private fun openExternalAudioEffectSession(sessionId: Int) {
        if (sessionId == 0 || sessionId == C.AUDIO_SESSION_ID_UNSET) return
        if (externalEqSessionId == sessionId) return
        closeExternalAudioEffectSession()
        externalEqSessionId = sessionId
        runCatching {
            val intent = Intent(AudioEffect.ACTION_OPEN_AUDIO_EFFECT_CONTROL_SESSION).apply {
                putExtra(AudioEffect.EXTRA_AUDIO_SESSION, sessionId)
                putExtra(AudioEffect.EXTRA_PACKAGE_NAME, packageName)
                putExtra(AudioEffect.EXTRA_CONTENT_TYPE, AudioEffect.CONTENT_TYPE_MUSIC)
            }
            sendBroadcast(intent)
        }
    }

    private fun closeExternalAudioEffectSession() {
        val sessionId = externalEqSessionId
        if (sessionId == 0 || sessionId == C.AUDIO_SESSION_ID_UNSET) return
        externalEqSessionId = C.AUDIO_SESSION_ID_UNSET
        runCatching {
            val intent = Intent(AudioEffect.ACTION_CLOSE_AUDIO_EFFECT_CONTROL_SESSION).apply {
                putExtra(AudioEffect.EXTRA_AUDIO_SESSION, sessionId)
                putExtra(AudioEffect.EXTRA_PACKAGE_NAME, packageName)
            }
            sendBroadcast(intent)
        }
    }

    private fun findAudioDeviceById(deviceId: Int): AudioDeviceInfo? {
        if (deviceId < 0 || Build.VERSION.SDK_INT < Build.VERSION_CODES.M) return null
        val devices = runCatching { audioManager.getDevices(AudioManager.GET_DEVICES_OUTPUTS) }
            .getOrNull() ?: return null
        return devices.firstOrNull { it.id == deviceId }
    }

    private fun isSystemUiModeCar(): Boolean = runCatching {
        val uiMode = getSystemService(Context.UI_MODE_SERVICE) as? UiModeManager
        uiMode?.currentModeType == Configuration.UI_MODE_TYPE_CAR
    }.getOrDefault(false)

    private fun isCarUiMode(): Boolean = isSystemUiModeCar() || connectedCarControllers.isNotEmpty()

    fun isAndroidAutoConnected(): Boolean = isCarUiMode()

    private fun syncHiResProcessorsFromSettings(isCar: Boolean = isCarUiMode()): Boolean {
        val userGains = HiResDspAudioProcessor.parseBandsCsv(settingsManager.floatEqBandsCsv)
        val useAutoCarEq = isCar && settingsManager.isAutoCarEqEnabled && !settingsManager.isFloatEqEnabled
        val effectiveEqEnabled = settingsManager.isFloatEqEnabled || useAutoCarEq
        val effectiveGains = if (useAutoCarEq) {
            ParametricEqPresets.findById("car_android_auto").gainsDb.toFloatArray()
        } else {
            userGains
        }
        val autoPreamp = settingsManager.isFloatEqAutoPreamp
        val crossfeedMode = settingsManager.crossfeedMode
        val dither = settingsManager.isDitherEnabled

        val bypassChangedPrimary = primaryHiResDspProcessor.configureSettings(
            eqEnabled = effectiveEqEnabled,
            gainsDb = effectiveGains,
            autoPreamp = autoPreamp,
            crossfeedMode = crossfeedMode,
            carModeBypassCrossfeed = isCar,
            ditherEnabled = dither,
        )
        val bypassChangedSecondary = secondaryHiResDspProcessor.configureSettings(
            eqEnabled = effectiveEqEnabled,
            gainsDb = effectiveGains,
            autoPreamp = autoPreamp,
            crossfeedMode = crossfeedMode,
            carModeBypassCrossfeed = isCar,
            ditherEnabled = dither,
        )
        return bypassChangedPrimary || bypassChangedSecondary
    }

    fun updateHiResDspSettings() {
        val bypassChanged = syncHiResProcessorsFromSettings()
        if (bypassChanged && isPlayerPrepared) {
            reconfigureAudioEngine()
        }
    }

    fun updatePreferredAudioDevice(deviceId: Int) {
        val device = findAudioDeviceById(deviceId)
        lastAppliedPreferredDeviceId = deviceId
        primaryRenderersFactory?.setPreferredOutputDevice(device)
        secondaryRenderersFactory?.setPreferredOutputDevice(device)
        applySmartRoutingAndCarMode()
    }

    fun applySmartRoutingAndCarMode() {
        val isCar = isCarUiMode()
        val carModeChanged = isCar != lastCarModeActive
        lastCarModeActive = isCar
        PlaybackManager.getInstance(applicationContext).updateCarModeActive(isCar)
        applyNothingGlyphSettings()
        bluetoothAudioInspector?.refresh()

        if (settingsManager.isSmartOutputRoutingEnabled) {
            val preferredId = settingsManager.preferredAudioDeviceId
            if (preferredId != lastAppliedPreferredDeviceId) {
                lastAppliedPreferredDeviceId = preferredId
                val preferredDevice = findAudioDeviceById(preferredId)
                primaryRenderersFactory?.setPreferredOutputDevice(preferredDevice)
                secondaryRenderersFactory?.setPreferredOutputDevice(preferredDevice)
            }
            val directEnabled = settingsManager.isExclusiveModeEnabled
            val offloadEnabled = settingsManager.isOffloadEnabled
            if (lastAppliedDirectOutputEnabled != directEnabled || lastAppliedOffloadEnabled != offloadEnabled) {
                applyDirectOutputSetting(directEnabled)
            }
        }
        val bypassChanged = syncHiResProcessorsFromSettings(isCar)
        if (bypassChanged && isPlayerPrepared) {
            reconfigureAudioEngine()
        }
        if (carModeChanged) {
            musicPlayerAdapter?.notifyStateChanged()
        }
        syncGaplessNextTrack()
    }

    fun syncGaplessNextTrack() {
        val player = exoPlayer ?: return
        if (isCrossfading) return
        val pm = PlaybackManager.getInstance(applicationContext)
        val disablePreQueue = pm.isCrossfade || pm.isAutomix || pm.shouldLoopCurrentSong() || pm.sleepTimerEndOfTrack
        val curIdx = player.currentMediaItemIndex.coerceAtLeast(0)
        if (disablePreQueue) {
            if (player.mediaItemCount > curIdx + 1) {
                runCatching { player.removeMediaItems(curIdx + 1, player.mediaItemCount) }
            }
            return
        }
        val nextSong = pm.getNextSong()
        if (nextSong == null) {
            if (player.mediaItemCount > curIdx + 1) {
                runCatching { player.removeMediaItems(curIdx + 1, player.mediaItemCount) }
            }
            return
        }
        RemoteAudioCacheManager.prefetchSong(applicationContext, nextSong)
        val nextId = nextSong.id.toString()
        val existingNext = if (player.mediaItemCount > curIdx + 1) player.getMediaItemAt(curIdx + 1) else null
        if (existingNext?.mediaId == nextId && player.mediaItemCount == curIdx + 2) {
            return
        }
        if (player.mediaItemCount > curIdx + 1) {
            runCatching { player.removeMediaItems(curIdx + 1, player.mediaItemCount) }
        }
        player.addMediaItem(buildMediaItemForSong(nextSong))
    }

    private fun attachPrimaryPlayerListener(player: ExoPlayer) {
        player.addListener(object : Player.Listener {
            override fun onPlaybackStateChanged(playbackState: Int) {
                if (exoPlayer !== player) return
                when (playbackState) {
                    Player.STATE_READY -> {
                        if (!isPlayerPrepared) {
                            isPlayerPrepared = true
                            val pm = PlaybackManager.getInstance(applicationContext)
                            val sessionId = player.audioSessionId.takeIf { it != C.AUDIO_SESSION_ID_UNSET && it != 0 } ?: 0
                            if (sessionId != 0) {
                                setupAudioFx(sessionId, false)
                                openExternalAudioEffectSession(sessionId)
                            }
                            isDucked = false
                            applyBalance(pm.balance)
                            val speed = pm.playbackSpeed
                            val pitch = pm.playbackPitch
                            if (speed != 1.0f || pitch != 1.0f) {
                                try {
                                    player.playbackParameters = PlaybackParameters(speed, pitch)
                                } catch (_: Throwable) {}
                            }
                            val startPlay = pendingStartPlayOnReady
                            if (startPlay) {
                                acquireWakeLock()
                                player.play()
                                pm.startVisualizer()
                                startWidgetUpdateTimer()
                            } else {
                                player.pause()
                                stopWidgetUpdateTimer()
                            }
                            pm.updatePlayingState(startPlay)
                            updatePlaybackState()
                            syncGaplessNextTrack()

                            val song = activeSong ?: pm.currentSong
                            if (song != null) {
                                serviceScope.launch {
                                    val art = fetchAlbumArt(song)
                                    updateMetadata(song, art)
                                    showNotification(song, startPlay, art)
                                    updateWidget()
                                    pm.clearLyrics()
                                    extractLyrics(song)
                                }
                            }
                        }
                    }
                    Player.STATE_ENDED -> {
                        if (!isCrossfading) {
                            PlaybackManager.getInstance(applicationContext).playNextFromService(true)
                        }
                    }
                }
            }

            override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
                if (exoPlayer !== player) return
                if (reason != Player.MEDIA_ITEM_TRANSITION_REASON_AUTO || mediaItem == null) return
                val pm = PlaybackManager.getInstance(applicationContext)
                val nextId = mediaItem.mediaId.toLongOrNull() ?: return
                val nextSong = pm.getNextSong()?.takeIf { it.id == nextId }
                    ?: pm.activePlaylist.firstOrNull { it.id == nextId }
                    ?: return
                activeSong = nextSong
                triedPathFallbackForActiveSong = false
                val curIdx = player.currentMediaItemIndex
                if (curIdx > 0) {
                    runCatching { player.removeMediaItems(0, curIdx) }
                }
                pm.onGaplessTrackTransition(nextSong)
                serviceScope.launch {
                    val art = fetchAlbumArt(nextSong)
                    updateMetadata(nextSong, art)
                    showNotification(nextSong, true, art)
                    updateWidget()
                    pm.clearLyrics()
                    extractLyrics(nextSong)
                }
            }

            override fun onAudioSessionIdChanged(audioSessionId: Int) {
                if (exoPlayer !== player) return
                if (isPlayerPrepared && audioSessionId != C.AUDIO_SESSION_ID_UNSET && audioSessionId != 0) {
                    setupAudioFx(audioSessionId, false)
                    openExternalAudioEffectSession(audioSessionId)
                    if (pendingStartPlayOnReady) {
                        PlaybackManager.getInstance(applicationContext).startVisualizer()
                    }
                }
            }

            override fun onPlayerError(error: PlaybackException) {
                if (exoPlayer !== player) return
                Log.e("MusicService", "ExoPlayer error: ${error.errorCodeName}", error)
                val song = activeSong
                if (song != null && !triedPathFallbackForActiveSong && song.path.isNotBlank() && File(song.path).let { it.exists() && it.canRead() }) {
                    triedPathFallbackForActiveSong = true
                    isPlayerPrepared = false
                    player.setMediaItem(buildMediaItemForSong(song, usePathFallback = true))
                    player.prepare()
                    return
                }
                isPlayerPrepared = false
                PlaybackManager.getInstance(applicationContext).playNextFromService(true)
            }
        })
    }

    private fun createExoPlayer(isSecondary: Boolean): ExoPlayer {
        val floatEnabled = settingsManager.is32BitFloatEnabled
        val directEnabled = settingsManager.isExclusiveModeEnabled
        val offloadEnabled = settingsManager.isOffloadEnabled
        val skipSilence = settingsManager.isSkipSilenceEnabled
        syncHiResProcessorsFromSettings()
        val balanceProc = if (isSecondary) secondaryBalanceProcessor else primaryBalanceProcessor
        val dspProc = if (isSecondary) secondaryHiResDspProcessor else primaryHiResDspProcessor
        balanceProc.setBalance(PlaybackManager.getInstance(applicationContext).balance)
        val preferredDevice = findAudioDeviceById(settingsManager.preferredAudioDeviceId)

        val factory = MusicRenderersFactory(
            context = applicationContext,
            enableAudioFloatOutput = floatEnabled,
            enableDirectOutput = directEnabled,
            hiResDspProcessor = dspProc,
            balanceProcessor = balanceProc,
            initialPreferredDevice = preferredDevice,
            onAudioDeviceInfoChanged = { deviceInfo ->
                if (!isSecondary) {
                    currentAudioDeviceInfo = deviceInfo
                    bluetoothAudioInspector?.refresh()
                    publishOutputConfiguration()
                }
            },
            onAudioTrackConfigChanged = { trackConfig ->
                if (!isSecondary) {
                    currentAudioTrackConfig = trackConfig
                    publishOutputConfiguration()
                }
            },
            onDirectOutputActiveChanged = { isActive ->
                if (!isSecondary) {
                    currentDirectOutputActive = isActive
                    publishOutputConfiguration()
                }
            },
        )
        val trackSelector = DefaultTrackSelector(applicationContext).apply {
            setParameters(
                buildUponParameters()
                    .setAllowInvalidateSelectionsOnRendererCapabilitiesChange(true)
                    .setAudioOffloadPreferences(buildOffloadPreferences(directEnabled, offloadEnabled))
            )
        }
        if (isSecondary) {
            secondaryRenderersFactory = factory
            secondaryTrackSelector = trackSelector
        } else {
            primaryRenderersFactory = factory
            primaryTrackSelector = trackSelector
            lastEngineFloatEnabled = floatEnabled
            lastEngineDirectEnabled = directEnabled
            lastAppliedPreferredDeviceId = settingsManager.preferredAudioDeviceId
            lastAppliedDirectOutputEnabled = directEnabled
            lastAppliedOffloadEnabled = offloadEnabled
        }

        val mediaSourceFactory = RemoteAudioCacheManager.buildMediaSourceFactory(applicationContext)
        return ExoPlayer.Builder(applicationContext)
            .setAudioAttributes(buildMedia3AudioAttributes(), false)
            .setMediaSourceFactory(mediaSourceFactory)
            .setRenderersFactory(factory)
            .setTrackSelector(trackSelector)
            .setWakeMode(C.WAKE_MODE_LOCAL)
            .build().apply {
                skipSilenceEnabled = skipSilence
                if (!isSecondary) {
                    attachPrimaryAnalyticsListener(this)
                    attachPrimaryPlayerListener(this)
                }
            }
    }

    private fun buildMediaItemForSong(song: Song, usePathFallback: Boolean = false): MediaItem {
        val targetUri = if (usePathFallback && song.path.isNotBlank()) {
            val file = File(song.path)
            if (file.exists() && file.canRead()) Uri.fromFile(file) else song.uri
        } else {
            song.uri
        }
        val builder = MediaItem.Builder()
            .setMediaId(song.id.toString())
            .setUri(targetUri)
        if (song.cueStartMs != null) {
            val clipping = MediaItem.ClippingConfiguration.Builder()
                .setStartPositionMs(song.cueStartMs.coerceAtLeast(0L))
                .apply {
                    if (song.cueEndMs != null && song.cueEndMs > song.cueStartMs) {
                        setEndPositionMs(song.cueEndMs)
                    }
                }
                .build()
            builder.setClippingConfiguration(clipping)
        }
        return builder.build()
    }

    private fun currentTargetVolume(): Float = (if (isDucked) 0.2f else 1.0f) * sleepFadeScale

    fun setSleepFadeScale(scale: Float) {
        val clean = scale.coerceIn(0.05f, 1.0f)
        sleepFadeScale = clean
        if (!isCrossfading) {
            exoPlayer?.volume = currentTargetVolume()
        }
    }

    fun applyNothingGlyphSettings() {
        val enabled = settingsManager.isNothingGlyphEnabled
        val suppressForAndroidAuto = isAndroidAutoConnected()
        nothingGlyphController?.setSuppressed(suppressForAndroidAuto)
        nothingGlyphController?.setEnabled(enabled)
        if (!enabled || suppressForAndroidAuto) {
            nothingGlyphController?.onPlaybackPaused()
        }
    }

    private fun scheduleAutoResumeIfEligible(reason: String) {
        if (isPlaying()) return
        val pm = PlaybackManager.getInstance(applicationContext)
        val hasTarget = activeSong != null || pm.currentSong != null || pm.pendingPlaySong != null
        if (!hasTarget && !pm.stateRestored) {
            pm.restorePlaybackState()
        }
        val canResume = activeSong != null || pm.currentSong != null || pm.activePlaylist.isNotEmpty()
        if (!canResume) return

        autoResumeJob?.cancel()
        val delayMs = settingsManager.autoResumeDelaySeconds * 1000L
        autoResumeJob = serviceScope.launch {
            if (delayMs > 0L) delay(delayMs)
            if (!isPlaying()) {
                Log.i("MusicService", "Auto-resuming playback ($reason)")
                val mgr = PlaybackManager.getInstance(applicationContext)
                if (activeSong != null || exoPlayer != null) {
                    mgr.resume()
                } else {
                    mgr.currentSong?.let { mgr.play(it) }
                }
            }
        }
    }

    private var effectTransitionJob: Job? = null
    private var widgetUpdateJob: Job? = null
    private var spatialRampJob: Job? = null
    private var currentSpatialStrength: Short = 0
    private var lastSongForBlur: Song? = null
    private var lastBlurredBitmap: Bitmap? = null
    private var lastSongForRounded: Song? = null
    private var cachedRoundedArt: Bitmap? = null
    private var currentNotificationArt: Bitmap? = null
    private var currentNotificationArtSongId: Long? = null
    private var becomingNoisyReceiver: BroadcastReceiver? = null

    internal fun getCurrentTargetVolumes(): Pair<Float, Float> {
        val balance = PlaybackManager.getInstance(applicationContext).balance
        val (left, right) = BalanceEffect.volumesForBalance(balance)
        val duckFactor = (if (isDucked) 0.2f else 1.0f) * sleepFadeScale
        return (left * duckFactor) to (right * duckFactor)
    }

    private val audioFocusListener = AudioManager.OnAudioFocusChangeListener { focusChange ->
        when (focusChange) {
            AudioManager.AUDIOFOCUS_LOSS -> {
                // Permanent focus loss (another app claimed audio): pause
                hasAudioFocus = false
                resumeOnFocusGain = false
                wasPlayingBeforeLoss = false
                pause()
            }
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT -> {
                // Transient loss (incoming call, video in another app, etc): pause audio, maintain foreground state
                if (hasAudioFocus) {
                    wasPlayingBeforeLoss = isPlaying()
                }
                hasAudioFocus = false
                if (wasPlayingBeforeLoss) {
                    pauseForTransientFocusLoss()
                } else {
                    pause()
                }
            }
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK -> {
                // Notification/brief sound: lower volume
                isDucked = true
                val vol = currentTargetVolume()
                exoPlayer?.volume = vol
                secondaryPlayer?.volume = vol
            }
            AudioManager.AUDIOFOCUS_GAIN -> {
                // Regained focus: restore volume and resume if we were playing or waiting for delayed focus
                hasAudioFocus = true
                isDucked = false
                val vol = currentTargetVolume()
                exoPlayer?.volume = vol
                secondaryPlayer?.volume = vol
                val shouldResume = resumeOnFocusGain || wasPlayingBeforeLoss
                resumeOnFocusGain = false
                wasPlayingBeforeLoss = false
                if (shouldResume) {
                    resumeInternal()
                }
            }
        }
    }

    private fun pauseForTransientFocusLoss() {
        pauseTimeoutJob?.cancel()
        crossfadeJob?.cancel()
        crossfadeJob = null
        try {
            if (isPlayerPrepared) exoPlayer?.pause()
            if (isSecondaryPrepared) secondaryPlayer?.pause()
        } catch (e: Exception) {
            Log.e("MusicService", "Error pausing player on transient focus loss", e)
        }
        releaseWakeLock()
        PlaybackManager.getInstance(applicationContext).updatePlayingState(false)
        PlaybackManager.getInstance(applicationContext).stopVisualizer()
        updatePlaybackState()
        stopWidgetUpdateTimer()
        updateWidget()
        serviceScope.launch {
            val song = currentSong() ?: return@launch
            val art = fetchAlbumArt(song)
            showNotification(song, false, art, keepForeground = true)
        }
    }

    companion object {
        const val ACTION_PLAY = "dev.azagra.music.ACTION_PLAY"
        const val ACTION_PAUSE = "dev.azagra.music.ACTION_PAUSE"
        const val ACTION_PLAY_PAUSE = "dev.azagra.music.ACTION_PLAY_PAUSE"
        const val ACTION_PREVIOUS = "dev.azagra.music.ACTION_PREVIOUS"
        const val ACTION_NEXT = "dev.azagra.music.ACTION_NEXT"
        const val ACTION_SHUFFLE = "dev.azagra.music.ACTION_SHUFFLE"
        const val ACTION_FAVORITE = "dev.azagra.music.ACTION_FAVORITE"
        const val ACTION_DISMISS = "dev.azagra.music.ACTION_DISMISS"
        const val ACTION_UPDATE_WIDGET = "dev.azagra.music.ACTION_UPDATE_WIDGET"
        const val PAUSE_TIMEOUT_MS = 5 * 60 * 1000L

        internal val ANDROID_AUTO_ROOT_TAB_IDS = listOf("recents", "all_songs", "library", "playlists")
        internal val REQUIRED_ANDROID_AUTO_LIBRARY_COMMAND_CODES = intArrayOf(
            SessionCommand.COMMAND_CODE_LIBRARY_GET_LIBRARY_ROOT,
            SessionCommand.COMMAND_CODE_LIBRARY_GET_CHILDREN,
            SessionCommand.COMMAND_CODE_LIBRARY_GET_ITEM,
            SessionCommand.COMMAND_CODE_LIBRARY_SUBSCRIBE,
            SessionCommand.COMMAND_CODE_LIBRARY_UNSUBSCRIBE,
            SessionCommand.COMMAND_CODE_LIBRARY_SEARCH,
            SessionCommand.COMMAND_CODE_LIBRARY_GET_SEARCH_RESULT,
        )

        internal fun normalizeVoiceQuery(rawQuery: String): String {
            val sanitized = CharsetUtils.normalizeForSearch(rawQuery.trim())
            val prefixes = listOf("reproduce ", "pon ", "escuchar ", "poner ", "play ", "listen to ")
            for (prefix in prefixes) {
                if (sanitized.startsWith(prefix)) {
                    return sanitized.removePrefix(prefix).trim()
                }
            }
            return sanitized
        }

        internal fun extractSongIdFromMediaId(mediaId: String): Long? {
            return when {
                mediaId.startsWith("song_allsongs_") -> mediaId.substringAfter("song_allsongs_").toLongOrNull()
                mediaId.startsWith("song_favs_") -> mediaId.substringAfter("song_favs_").toLongOrNull()
                mediaId.startsWith("song_recents_") -> mediaId.substringAfter("song_recents_").toLongOrNull()
                mediaId.startsWith("song_mostplayed_") -> mediaId.substringAfter("song_mostplayed_").toLongOrNull()
                mediaId.startsWith("song_search_") -> mediaId.substringAfter("song_search_").toLongOrNull()
                mediaId.startsWith("song_album_") -> mediaId.substringAfterLast("_").toLongOrNull()
                mediaId.startsWith("song_artist_") -> mediaId.substringAfterLast("_").toLongOrNull()
                mediaId.startsWith("song_genre_") -> mediaId.substringAfterLast("_").toLongOrNull()
                mediaId.startsWith("song_folder_") -> mediaId.substringAfterLast("_").toLongOrNull()
                mediaId.startsWith("song_remote_") -> mediaId.substringAfterLast("_").toLongOrNull()
                mediaId.startsWith("song_playlist_") -> mediaId.substringAfterLast("_").toLongOrNull()
                mediaId.startsWith("song_") -> mediaId.removePrefix("song_").toLongOrNull()
                else -> mediaId.toLongOrNull()
            }
        }

        internal fun isAndroidAutoPackage(packageName: String): Boolean {
            val pkg = packageName.lowercase()
            return pkg.contains("projection.gearhead") ||
                pkg.contains("android.auto") ||
                pkg == "com.google.android.gms.car" ||
                pkg.startsWith("com.google.android.apps.auto") ||
                pkg.contains(".car.") ||
                pkg.endsWith(".car")
        }

        internal fun isAllowedController(
            ownPackage: String,
            callerPackage: String,
            isTrusted: Boolean,
            isSystemOrAutoController: Boolean,
        ): Boolean {
            if (isTrusted || isSystemOrAutoController) return true
            val normalized = callerPackage.trim()
            if (normalized.isEmpty()) return false
            if (normalized == ownPackage) return true
            if (isAndroidAutoPackage(normalized)) return true
            return normalized in TRUSTED_MEDIA_PACKAGES
        }

        private val TRUSTED_MEDIA_PACKAGES = setOf(
            "com.android.systemui",
            "com.android.bluetooth",
            "com.google.android.googlequicksearchbox",
            "com.google.android.wearable.app",
        )

        internal fun resolveAndroidAutoActive(
            uiModeCar: Boolean,
            hasLiveCarControllers: Boolean,
            clearedByExitOrHeadset: Boolean,
        ): Boolean = uiModeCar || (!clearedByExitOrHeadset && hasLiveCarControllers)

        private fun formatSampleRateKhz(sampleRate: Int): String? {
            if (sampleRate <= 0) return null
            return when (sampleRate) {
                44100 -> "44.1"
                48000 -> "48"
                88200 -> "88.2"
                96000 -> "96"
                176400 -> "176.4"
                192000 -> "192"
                352800 -> "352.8"
                384000 -> "384"
                705600 -> "705.6"
                768000 -> "768"
                else -> {
                    val khz = sampleRate / 1000.0
                    val rounded = kotlin.math.round(khz * 10.0) / 10.0
                    if (rounded % 1.0 == 0.0) rounded.toInt().toString() else rounded.toString()
                }
            }
        }

        internal fun formatAndroidAutoQualityBadge(
            isHiRes: Boolean,
            isHiFi: Boolean,
            format: String,
            bitDepth: Int?,
            sampleRate: Int?,
            detailed: Boolean,
        ): String? {
            if (!isHiRes && !isHiFi) return null
            val tier = if (isHiRes) "HI-RES" else "HI-FI"
            val cleanFormat = format.trim().uppercase()
            if (!detailed) {
                return if (cleanFormat.isNotEmpty()) "$tier $cleanFormat" else tier
            }
            if (cleanFormat == "DSD") {
                val dsdLabel = when (sampleRate) {
                    2822400 -> "DSD64"
                    5644800 -> "DSD128"
                    11289600 -> "DSD256"
                    else -> "DSD"
                }
                return "$tier $dsdLabel"
            }
            val khz = sampleRate?.let { formatSampleRateKhz(it) }
            val hasBits = (bitDepth ?: 0) > 0
            return when {
                hasBits && khz != null -> {
                    if (cleanFormat.isNotEmpty()) "$tier $cleanFormat $bitDepth/$khz" else "$tier $bitDepth/$khz"
                }
                khz != null -> {
                    if (cleanFormat.isNotEmpty()) "$tier $cleanFormat ${khz}kHz" else "$tier ${khz}kHz"
                }
                cleanFormat.isNotEmpty() -> "$tier $cleanFormat"
                else -> tier
            }
        }

        internal fun formatAndroidAutoAlbumWithBadge(album: String, badge: String?): String {
            if (badge.isNullOrBlank()) return album
            if (album.isBlank()) return badge
            return "$album • $badge"
        }

        internal fun formatAndroidAutoSubtitleWithBadge(artist: String, badge: String?): String {
            if (badge.isNullOrBlank()) return artist
            if (artist.isBlank()) return badge
            return "$artist • $badge"
        }

        internal fun buildAndroidAutoSessionCommands(): SessionCommands {
            return MediaSession.ConnectionResult.DEFAULT_SESSION_AND_LIBRARY_COMMANDS.buildUpon()
                .add(SessionCommand(ACTION_SHUFFLE, Bundle.EMPTY))
                .add(SessionCommand(ACTION_FAVORITE, Bundle.EMPTY))
                .build()
        }

        internal fun buildAndroidAutoPlayerCommands(): Player.Commands {
            return MediaSession.ConnectionResult.DEFAULT_PLAYER_COMMANDS.buildUpon()
                .addAll(
                    Player.COMMAND_PLAY_PAUSE,
                    Player.COMMAND_PREPARE,
                    Player.COMMAND_STOP,
                    Player.COMMAND_SEEK_TO_DEFAULT_POSITION,
                    Player.COMMAND_SEEK_IN_CURRENT_MEDIA_ITEM,
                    Player.COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM,
                    Player.COMMAND_SEEK_TO_NEXT_MEDIA_ITEM,
                    Player.COMMAND_SEEK_TO_PREVIOUS,
                    Player.COMMAND_SEEK_TO_NEXT,
                    Player.COMMAND_SEEK_BACK,
                    Player.COMMAND_SEEK_FORWARD,
                    Player.COMMAND_GET_CURRENT_MEDIA_ITEM,
                    Player.COMMAND_GET_TIMELINE,
                    Player.COMMAND_GET_METADATA,
                    Player.COMMAND_SET_MEDIA_ITEM,
                    Player.COMMAND_CHANGE_MEDIA_ITEMS,
                    Player.COMMAND_SET_SHUFFLE_MODE,
                    Player.COMMAND_SET_REPEAT_MODE,
                )
                .build()
        }
    }

    fun onAudioOutputDeviceChanged() {
        // Audio output changed (e.g. Bluetooth connected/disconnected).
        // Invalidate cached audio focus so next resume re-requests focus from system.
        hasAudioFocus = false
    }

    inner class MusicBinder : Binder() {
        fun getService(): MusicService = this@MusicService
    }

    private var pauseTimeoutJob: Job? = null
    private var isNotificationDismissed = false

    override fun onCreate() {
        super.onCreate()
        audioManager = getSystemService(AUDIO_SERVICE) as AudioManager
        
        val channelId = "music_playback_channel"
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O) {
            val channel = android.app.NotificationChannel(
                channelId, "Music Playback", android.app.NotificationManager.IMPORTANCE_LOW
            )
            getSystemService(android.app.NotificationManager::class.java).createNotificationChannel(channel)
        }


        becomingNoisyReceiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context?, intent: Intent?) {
                if (intent?.action == AudioManager.ACTION_AUDIO_BECOMING_NOISY && isPlaying()) {
                    PlaybackManager.getInstance(applicationContext).pause()
                }
            }
        }
        runCatching {
            ContextCompat.registerReceiver(
                this,
                becomingNoisyReceiver,
                IntentFilter(AudioManager.ACTION_AUDIO_BECOMING_NOISY),
                ContextCompat.RECEIVER_NOT_EXPORTED,
            )
        }

        setShowNotificationForIdlePlayer(SHOW_NOTIFICATION_FOR_IDLE_PLAYER_NEVER)
        settingsManager = SettingsManager.getInstance(this)
        ensureMediaSession()

        nothingGlyphController = NothingGlyphController(applicationContext).apply {
            setSuppressed(isAndroidAutoConnected())
            setEnabled(settingsManager.isNothingGlyphEnabled)
        }
        carModeReceiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context?, intent: Intent?) {
                val action = intent?.action
                if (action == UiModeManager.ACTION_EXIT_CAR_MODE ||
                    action == "android.app.action.EXIT_CAR_MODE_PRIORITIZED"
                ) {
                    connectedCarControllers.clear()
                }
                Handler(Looper.getMainLooper()).post { applySmartRoutingAndCarMode() }
            }
        }
        runCatching {
            val carFilter = IntentFilter().apply {
                addAction(UiModeManager.ACTION_ENTER_CAR_MODE)
                addAction(UiModeManager.ACTION_EXIT_CAR_MODE)
                addAction("android.app.action.ENTER_CAR_MODE_PRIORITIZED")
                addAction("android.app.action.EXIT_CAR_MODE_PRIORITIZED")
            }
            ContextCompat.registerReceiver(
                this,
                carModeReceiver,
                carFilter,
                ContextCompat.RECEIVER_EXPORTED,
            )
        }
        bluetoothAudioInspector = BluetoothAudioInspector(this).also { inspector ->
            serviceScope.launch {
                inspector.codecInfo.collect { codec ->
                    PlaybackManager.getInstance(this@MusicService).updateBluetoothCodecInfo(codec)
                }
            }
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            val callback = object : AudioDeviceCallback() {
                override fun onAudioDevicesAdded(addedDevices: Array<out AudioDeviceInfo>?) {
                    val isHeadsetAdded = addedDevices?.any {
                        it.type == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP ||
                            it.type == AudioDeviceInfo.TYPE_WIRED_HEADPHONES ||
                            it.type == AudioDeviceInfo.TYPE_WIRED_HEADSET ||
                            it.type == AudioDeviceInfo.TYPE_USB_HEADSET ||
                            (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && it.type == AudioDeviceInfo.TYPE_BLE_HEADSET)
                    } == true
                    if (isHeadsetAdded && !isSystemUiModeCar()) {
                        connectedCarControllers.clear()
                    }
                    applySmartRoutingAndCarMode()
                    if (settingsManager.isAutoResumeBluetoothEnabled) {
                        val isBtAdded = addedDevices?.any {
                            it.type == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP ||
                                (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && it.type == AudioDeviceInfo.TYPE_BLE_HEADSET)
                        } == true
                        if (isBtAdded) {
                            scheduleAutoResumeIfEligible("Bluetooth audio connected")
                        }
                    }
                }

                override fun onAudioDevicesRemoved(removedDevices: Array<out AudioDeviceInfo>?) {
                    val prefId = settingsManager.preferredAudioDeviceId
                    if (prefId >= 0 && removedDevices?.any { it.id == prefId } == true) {
                        PlaybackManager.getInstance(this@MusicService).updatePreferredAudioDeviceId(-1)
                    }
                    applySmartRoutingAndCarMode()
                }
            }
            audioDeviceCallback = callback
            audioManager.registerAudioDeviceCallback(callback, Handler(Looper.getMainLooper()))
        }
        applySmartRoutingAndCarMode()

        serviceScope.launch {
            PlaybackManager.getInstance(this@MusicService).refreshNotification.collect {
                val pm = PlaybackManager.getInstance(this@MusicService)
                val song = pm.currentSong
                if (song != null) {
                    showNotification(song, isPlaying())
                }
                updatePlaybackState()
            }
        }
    }

    private fun requestAudioFocus(force: Boolean = false): Boolean {
        if (hasAudioFocus && !force) return true

        val result = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val request = audioFocusRequest ?: AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
                .setAudioAttributes(playbackAudioAttributes)
                .setOnAudioFocusChangeListener(audioFocusListener)
                .setAcceptsDelayedFocusGain(true)
                .setWillPauseWhenDucked(false)
                .build().also { audioFocusRequest = it }
            audioManager.requestAudioFocus(request)
        } else {
            @Suppress("DEPRECATION")
            audioManager.requestAudioFocus(
                audioFocusListener,
                AudioManager.STREAM_MUSIC,
                AudioManager.AUDIOFOCUS_GAIN
            )
        }

        return when (result) {
            AudioManager.AUDIOFOCUS_REQUEST_GRANTED -> {
                hasAudioFocus = true
                resumeOnFocusGain = false
                true
            }
            AudioManager.AUDIOFOCUS_REQUEST_DELAYED -> {
                hasAudioFocus = false
                resumeOnFocusGain = true
                false
            }
            else -> {
                hasAudioFocus = false
                resumeOnFocusGain = false
                false
            }
        }
    }

    private fun abandonAudioFocus() {
        hasAudioFocus = false
        resumeOnFocusGain = false
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            audioFocusRequest?.let { audioManager.abandonAudioFocusRequest(it) }
        } else {
            @Suppress("DEPRECATION")
            audioManager.abandonAudioFocus(audioFocusListener)
        }
    }

    private fun setupAudioFx(sessionId: Int, isSecondary: Boolean = false) {
        if (sessionId == 0 || sessionId == C.AUDIO_SESSION_ID_UNSET) return
        try {
            if (isSecondary) {
                secondaryEqualizer?.release()
                secondaryBassBoost?.release()
                secondaryVirtualizer?.release()
                loudnessEffect?.release(true)
                reverbEffect?.release(true)
                dynamicsEffect?.release(true)
                secondaryEqualizer = null
                secondaryBassBoost = null
                secondaryVirtualizer = null
            } else {
                try {
                    equalizer?.release()
                    bassBoost?.release()
                    virtualizer?.release()
                    loudnessEffect?.release(false)
                    reverbEffect?.release(false)
                    dynamicsEffect?.release(false)
                } catch (t: Throwable) {
                    t.printStackTrace()
                }
                equalizer = null
                bassBoost = null
                virtualizer = null
            }
        } catch (t: Throwable) {
            t.printStackTrace()
        }

        // Only attach Android AudioEffects when explicitly enabled by the user so that
        // Exclusive Direct Output (Bit-Perfect DAC) remains uncompromised by default.
        if (settingsManager.isEqEnabled) {
            initEqualizer(sessionId, isSecondary, enabled = true)
        }

        if (settingsManager.isBassBoostEnabled) {
            initBassBoost(sessionId, isSecondary, enabled = true)
        }

        if (settingsManager.isSpatialAudioEnabled) {
            initVirtualizer(sessionId, isSecondary, enabled = true)
        }

        if (settingsManager.isLoudnessEnabled) {
            try {
                if (isSecondary) {
                    loudnessEffect?.setup(sessionId, true, true, settingsManager.loudnessGain)
                } else {
                    loudnessEffect = LoudnessEffect().apply {
                        setup(sessionId, false, true, settingsManager.loudnessGain)
                    }
                }
            } catch (t: Throwable) { t.printStackTrace() }
        }

        val effectiveReverbPreset = if (settingsManager.isSpatialAudioEnabled) settingsManager.reverbPreset else 0
        if (!settingsManager.isSpatialAudioEnabled && settingsManager.reverbPreset != 0) {
            settingsManager.reverbPreset = 0
        }
        if (effectiveReverbPreset != 0) {
            try {
                if (isSecondary) {
                    reverbEffect?.setup(sessionId, true, effectiveReverbPreset)
                } else {
                    reverbEffect = ReverbEffect().apply {
                        setup(sessionId, false, effectiveReverbPreset)
                    }
                }
            } catch (t: Throwable) { t.printStackTrace() }
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P && settingsManager.dynamicsPreset != 0) {
            try {
                if (isSecondary) {
                    dynamicsEffect?.setup(sessionId, true, settingsManager.dynamicsPreset)
                } else {
                    dynamicsEffect = DynamicsEffect().apply {
                        setup(sessionId, false, settingsManager.dynamicsPreset)
                    }
                }
            } catch (t: Throwable) {
                t.printStackTrace()
            }
        }
    }

    private fun initEqualizer(sessionId: Int, isSecondary: Boolean, enabled: Boolean): Equalizer? {
        if (sessionId == 0 || sessionId == C.AUDIO_SESSION_ID_UNSET) return null
        return try {
            val eq = Equalizer(0, sessionId).apply {
                val storedBands = settingsManager.eqBandLevels.split(",").filter { it.isNotEmpty() }
                if (storedBands.size == numberOfBands.toInt()) {
                    for (i in 0 until numberOfBands) {
                        try {
                            setBandLevel(i.toShort(), storedBands[i].toShort())
                        } catch (e: Throwable) { e.printStackTrace() }
                    }
                }
                this.enabled = enabled
            }
            if (isSecondary) secondaryEqualizer = eq else equalizer = eq
            eq
        } catch (t: Throwable) {
            t.printStackTrace()
            null
        }
    }

    private fun initBassBoost(sessionId: Int, isSecondary: Boolean, enabled: Boolean): BassBoost? {
        if (sessionId == 0 || sessionId == C.AUDIO_SESSION_ID_UNSET) return null
        return try {
            val bb = BassBoost(0, sessionId).apply {
                if (strengthSupported) setStrength(settingsManager.bassBoostLevel.toShort())
                this.enabled = enabled
            }
            if (isSecondary) secondaryBassBoost = bb else bassBoost = bb
            bb
        } catch (t: Throwable) {
            t.printStackTrace()
            null
        }
    }

    private fun initVirtualizer(sessionId: Int, isSecondary: Boolean, enabled: Boolean): Virtualizer? {
        if (sessionId == 0 || sessionId == C.AUDIO_SESSION_ID_UNSET) return null
        return try {
            val virt = Virtualizer(0, sessionId).apply {
                this.enabled = enabled
                if (strengthSupported) {
                    val strength = if (enabled) 800.toShort() else 0.toShort()
                    setStrength(strength)
                    currentSpatialStrength = strength
                }
            }
            if (isSecondary) secondaryVirtualizer = virt else virtualizer = virt
            virt
        } catch (t: Throwable) {
            t.printStackTrace()
            null
        }
    }

    fun ensureEqualizerForUi(): Equalizer? {
        equalizer?.let { return it }
        val sessionId = getAudioSessionId()
        if (sessionId == 0) return null
        return initEqualizer(sessionId, false, settingsManager.isEqEnabled)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        super.onStartCommand(intent, flags, startId)
        val action = intent?.action
        val pm = PlaybackManager.getInstance(this)

        when (action) {
            ACTION_PLAY -> resume()
            ACTION_PAUSE -> pause()
            ACTION_PLAY_PAUSE -> {
                if (isPlaying()) pause() else resume()
            }
            ACTION_PREVIOUS -> pm.playPreviousFromService()
            ACTION_NEXT -> pm.playNextFromService()
            ACTION_SHUFFLE -> {
                pm.toggleShuffle()
                currentSong()?.let { showNotification(it, isPlaying()) }
                updatePlaybackState()
            }
            ACTION_FAVORITE -> {
                pm.toggleFavorite(onFavoriteToggled = { updatedSong ->
                    val provider = MusicProvider(this)
                    provider.updateSongInCache(updatedSong)
                    showNotification(updatedSong, isPlaying())
                })
            }
            ACTION_DISMISS -> {
                isNotificationDismissed = true
                pauseTimeoutJob?.cancel()
                try {
                    exoPlayer?.pause()
                    secondaryPlayer?.pause()
                } catch (_: Exception) {}
                val pm = PlaybackManager.getInstance(applicationContext)
                pm.updatePlayingState(false)
                pm.savePlaybackState(wasPlaying = false)
                stopWidgetUpdateTimer()
                stopForeground(STOP_FOREGROUND_REMOVE)
                try {
                    val notificationManager = getSystemService(NotificationManager::class.java)
                    notificationManager?.cancel(1)
                } catch (_: Exception) {}
                updatePlaybackState()
                stopSelf()
            }
            ACTION_UPDATE_WIDGET -> {
                val pm = PlaybackManager.getInstance(this)
                if (pm.currentSong == null && !pm.stateRestored) {
                    pm.restorePlaybackState()
                }
                lastSongForRounded = null
                lastSongForBlur = null
                cachedRoundedArt = null
                lastBlurredBitmap = null
                updateWidget()
            }
            else -> {
                val currentOrPending = currentSong() ?: pm.currentSong ?: pm.pendingPlaySong
                if (currentOrPending != null) {
                    isNotificationDismissed = false
                    showNotification(currentOrPending, isPlaying(), keepForeground = true)
                }
            }
        }
        return START_STICKY
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        val shouldStopOnClose = settingsManager.stopOnTaskRemoved
        val playing = isPlaying()
        Log.i("MusicService", "onTaskRemoved triggered: shouldStopOnClose=$shouldStopOnClose, isPlaying=$playing")
        if (shouldStopOnClose || !playing) {
            isNotificationDismissed = true
            pauseTimeoutJob?.cancel()
            try {
                exoPlayer?.pause()
                secondaryPlayer?.pause()
            } catch (_: Exception) {}
            val pm = PlaybackManager.getInstance(applicationContext)
            pm.updatePlayingState(false)
            pm.savePlaybackState(wasPlaying = false)
            stopWidgetUpdateTimer()
            stopForeground(STOP_FOREGROUND_REMOVE)
            try {
                val notificationManager = getSystemService(NotificationManager::class.java)
                notificationManager?.cancel(1)
            } catch (_: Exception) {}
            updatePlaybackState()
            stopSelf()
            return
        }

        // When stopOnTaskRemoved is false (default) and playback is ongoing:
        // Keep the foreground service and playback running seamlessly in the background.
        // We MUST NOT call super.onTaskRemoved(rootIntent) because MediaSessionService.onTaskRemoved
        // evaluates isPlaybackOngoing() == false (since Music manages its own custom foreground notification
        // rather than Media3's internal MediaNotificationManager) and erroneously invokes stopSelf().
        Log.i("MusicService", "onTaskRemoved: keeping playback and notification active in background")
    }

    override fun onBind(intent: Intent?): IBinder? {
        val action = intent?.action
        return if (action == "androidx.media3.session.MediaSessionService" ||
            action == "androidx.media3.session.MediaLibraryService" ||
            action == "android.media.browse.MediaBrowserService") {
            super.onBind(intent)
        } else {
            binder
        }
    }

    override fun onUpdateNotification(session: MediaSession, startInForegroundRequired: Boolean) {
        if (!isPlaying() && !wasPlayingBeforeLoss && isNotificationDismissed) {
            return
        }
        val pm = PlaybackManager.getInstance(this)
        val song = pm.currentSong
        if (song != null) {
            showNotification(song, isPlaying(), keepForeground = wasPlayingBeforeLoss)
        }
    }

    private fun <T> Deferred<T>.asListenableFuture(): ListenableFuture<T> {
        val settable = SettableFuture.create<T>()
        serviceScope.launch {
            try {
                settable.set(await())
            } catch (e: Throwable) {
                settable.setException(e)
            }
        }
        return settable
    }

    private fun createBrowsableItem(
        mediaId: String,
        title: String,
        mediaType: Int = MediaMetadata.MEDIA_TYPE_FOLDER_MIXED,
        subtitle: String? = null,
        artworkUri: Uri? = null,
    ): MediaItem {
        return MediaItem.Builder()
            .setMediaId(mediaId)
            .setMediaMetadata(
                MediaMetadata.Builder()
                    .setTitle(title)
                    .apply {
                        if (!subtitle.isNullOrBlank()) setSubtitle(subtitle)
                        if (artworkUri != null) setArtworkUri(artworkUri)
                    }
                    .setMediaType(mediaType)
                    .setIsBrowsable(true)
                    .setIsPlayable(false)
                    .build()
            )
            .build()
    }

    private fun androidAutoArtworkUri(song: Song?): Uri? {
        if (song == null) return null
        ArtworkContentProvider.registerSong(song)
        return ArtworkContentProvider.uriForSong(song.id)
    }

    private fun createPlayableItem(
        song: Song,
        mediaId: String = "song_${song.id}",
        includeQualityBadge: Boolean = isAndroidAutoConnected(),
    ): MediaItem {
        val artworkUri = androidAutoArtworkUri(song)
        val badge = if (includeQualityBadge) {
            formatAndroidAutoQualityBadge(
                isHiRes = song.isHiRes,
                isHiFi = song.isHiFi,
                format = song.format,
                bitDepth = song.bitDepth,
                sampleRate = song.sampleRate,
                detailed = false,
            )
        } else {
            null
        }
        val subtitle = formatAndroidAutoSubtitleWithBadge(song.artist, badge)
        return MediaItem.Builder()
            .setMediaId(mediaId)
            .setUri(song.uri)
            .setMediaMetadata(
                MediaMetadata.Builder()
                    .setTitle(song.title)
                    .setArtist(song.artist)
                    .setSubtitle(subtitle)
                    .setAlbumTitle(song.album)
                    .apply {
                        if (!song.genre.isNullOrBlank()) setGenre(song.genre)
                        if (song.trackNumber > 0) setTrackNumber(song.trackNumber)
                        if (song.discNumber > 0) setDiscNumber(song.discNumber)
                        if (artworkUri != null) setArtworkUri(artworkUri)
                        setUserRating(HeartRating(song.isFavorite))
                    }
                    .setMediaType(MediaMetadata.MEDIA_TYPE_MUSIC)
                    .setIsBrowsable(false)
                    .setIsPlayable(true)
                    .build()
            )
            .build()
    }

    private suspend fun loadAndroidAutoSongs(): List<Song> = withContext(Dispatchers.IO) {
        val providersManager = ProvidersManager.getInstance(applicationContext)
        val activeRemote = providersManager.getActiveRemoteProvider()
        if (activeRemote != null) {
            val cachedRemote = RemoteLibraryRepository.getCachedRemoteSongs(applicationContext, activeRemote.id)
            if (cachedRemote.isNotEmpty()) {
                ArtworkContentProvider.registerSongs(cachedRemote)
                return@withContext cachedRemote
            }
            val syncedRemote = withTimeoutOrNull(4000L) {
                RemoteLibraryRepository.syncRemoteSongs(applicationContext, activeRemote).getOrDefault(emptyList())
            } ?: emptyList()
            ArtworkContentProvider.registerSongs(syncedRemote)
            return@withContext syncedRemote
        }
        val provider = MusicProvider(applicationContext)
        val hiddenFolders = settingsManager.hiddenFolders
        val volumeFilter = providersManager.getActiveLocalVolume()
        var songs = provider.getCachedSongs()
        if (songs.isEmpty()) {
            songs = provider.syncSongs()
        }
        val filtered = songs.filter {
            !hiddenFolders.contains(it.folderName) &&
                (volumeFilter == null || it.storageVolume == volumeFilter)
        }
        ArtworkContentProvider.registerSongs(filtered)
        filtered
    }

    private fun <T> paginate(list: List<T>, page: Int, pageSize: Int): List<T> {
        if (pageSize <= 0 || pageSize == Int.MAX_VALUE) return list
        val safePage = page.coerceAtLeast(0)
        val fromIndex = safePage * pageSize
        if (fromIndex >= list.size) return emptyList()
        val toIndex = (fromIndex + pageSize).coerceAtMost(list.size)
        return list.subList(fromIndex, toIndex)
    }

    private fun handlePlayMediaId(mediaId: String) {
        serviceScope.launch(Dispatchers.IO) {
            val playbackManager = PlaybackManager.getInstance(applicationContext)
            val db = MusicDatabase.getDatabase(applicationContext)
            val allSongs = loadAndroidAutoSongs()

            var targetSong: Song? = null
            var queue: List<Song> = emptyList()
            var playlistId: Long? = -100L
            var playlistName: String? = null
            var category: String = "ALL"
            var shuffleMode: Boolean? = null

            when {
                mediaId.startsWith("song_favs_") -> {
                    val songId = mediaId.substringAfter("song_favs_").toLongOrNull() ?: return@launch
                    val favSongs = allSongs.filter { it.isFavorite }
                    targetSong = favSongs.find { it.id == songId } ?: return@launch
                    queue = favSongs
                    playlistId = -200L
                    category = "FAVORITES"
                }
                mediaId.startsWith("song_recents_") -> {
                    val songId = mediaId.substringAfter("song_recents_").toLongOrNull() ?: return@launch
                    val recents = (playbackManager.recentlyPlayed + allSongs.sortedByDescending { it.dateAdded }).distinctBy { it.id }.take(50)
                    targetSong = recents.find { it.id == songId } ?: allSongs.find { it.id == songId } ?: return@launch
                    queue = recents
                    playlistId = -300L
                    category = "RECENTS"
                }
                mediaId.startsWith("song_mostplayed_") -> {
                    val songId = mediaId.substringAfter("song_mostplayed_").toLongOrNull() ?: return@launch
                    val topIds = db.playbackStatsDao().getTopByCountFlow("SONG", 50).first()
                        .mapNotNull { it.id.removePrefix("SONG_").toLongOrNull() }
                    val topSongs = topIds.mapNotNull { id -> allSongs.find { it.id == id } }
                    targetSong = topSongs.find { it.id == songId } ?: allSongs.find { it.id == songId } ?: return@launch
                    queue = topSongs.ifEmpty { allSongs }
                    playlistId = -301L
                    category = "MOST_PLAYED"
                }
                mediaId.startsWith("song_folder_") -> {
                    val body = mediaId.removePrefix("song_folder_")
                    val encodedFolder = body.substringBeforeLast("_")
                    val songId = body.substringAfterLast("_").toLongOrNull() ?: return@launch
                    val folderName = Uri.decode(encodedFolder)
                    val folderSongs = allSongs
                        .filter { it.folderName.equals(folderName, ignoreCase = true) }
                        .sortedWith(compareBy<Song>({ it.discNumber }, { it.trackNumber }, { it.title.lowercase() }))
                    targetSong = folderSongs.find { it.id == songId } ?: return@launch
                    queue = folderSongs
                    playlistId = folderName.hashCode().toLong()
                    playlistName = folderName
                    category = "FOLDERS"
                }
                mediaId.startsWith("song_remote_") -> {
                    val body = mediaId.removePrefix("song_remote_")
                    val encodedProviderId = body.substringBeforeLast("_")
                    val songId = body.substringAfterLast("_").toLongOrNull() ?: return@launch
                    val providerId = Uri.decode(encodedProviderId)
                    val provider = ProvidersManager.getInstance(applicationContext).providers.value.firstOrNull { it.id == providerId }
                    val remoteSongs = if (provider != null) {
                        RemoteLibraryRepository.getCachedRemoteSongs(applicationContext, provider.id).ifEmpty {
                            withTimeoutOrNull(4000L) {
                                RemoteLibraryRepository.syncRemoteSongs(applicationContext, provider).getOrDefault(emptyList())
                            } ?: emptyList()
                        }
                    } else emptyList()
                    targetSong = remoteSongs.find { it.id == songId } ?: return@launch
                    queue = remoteSongs
                    playlistId = providerId.hashCode().toLong()
                    playlistName = provider?.name
                    category = "REMOTE"
                }
                mediaId.startsWith("song_album_") -> {
                    val body = mediaId.removePrefix("song_album_")
                    val encodedAlbum = body.substringBeforeLast("_")
                    val songId = body.substringAfterLast("_").toLongOrNull() ?: return@launch
                    val albumName = Uri.decode(encodedAlbum)
                    val albumSongs = allSongs
                        .filter { it.album.equals(albumName, ignoreCase = true) }
                        .sortedWith(compareBy<Song>({ it.discNumber }, { it.trackNumber }, { it.title.lowercase() }))
                    targetSong = albumSongs.find { it.id == songId } ?: return@launch
                    queue = albumSongs
                    playlistId = targetSong.albumId
                    playlistName = albumName
                    category = "ALBUMS"
                }
                mediaId.startsWith("song_artist_") -> {
                    val body = mediaId.removePrefix("song_artist_")
                    val encodedArtist = body.substringBeforeLast("_")
                    val songId = body.substringAfterLast("_").toLongOrNull() ?: return@launch
                    val artistName = Uri.decode(encodedArtist)
                    val artistSongs = allSongs
                        .filter { it.artist.equals(artistName, ignoreCase = true) || (it.albumArtist?.equals(artistName, ignoreCase = true) == true) }
                        .sortedWith(compareBy<Song>({ it.album.lowercase() }, { it.discNumber }, { it.trackNumber }, { it.title.lowercase() }))
                    targetSong = artistSongs.find { it.id == songId } ?: return@launch
                    queue = artistSongs
                    playlistId = artistName.hashCode().toLong()
                    playlistName = artistName
                    category = "ARTISTS"
                }
                mediaId.startsWith("song_genre_") -> {
                    val body = mediaId.removePrefix("song_genre_")
                    val encodedGenre = body.substringBeforeLast("_")
                    val songId = body.substringAfterLast("_").toLongOrNull() ?: return@launch
                    val genreName = Uri.decode(encodedGenre)
                    val genreSongs = allSongs
                        .filter { it.genre?.equals(genreName, ignoreCase = true) == true }
                        .sortedBy { it.title.lowercase() }
                    targetSong = genreSongs.find { it.id == songId } ?: return@launch
                    queue = genreSongs
                    playlistId = genreName.hashCode().toLong()
                    playlistName = genreName
                    category = "GENRES"
                }
                mediaId.startsWith("song_playlist_") -> {
                    val parts = mediaId.removePrefix("song_playlist_").split("_")
                    if (parts.size < 2) return@launch
                    val pId = parts[0].toLongOrNull() ?: return@launch
                    val songId = parts[1].toLongOrNull() ?: return@launch
                    val songIds = db.playlistDao().getSongIdsForPlaylist(pId)
                    val playlistSongs = songIds.mapNotNull { id -> allSongs.find { it.id == id } }
                    targetSong = playlistSongs.find { it.id == songId } ?: return@launch
                    queue = playlistSongs
                    playlistId = pId
                    category = "PLAYLISTS"
                }
                else -> {
                    val songId = extractSongIdFromMediaId(mediaId) ?: return@launch
                    targetSong = allSongs.find { it.id == songId } ?: return@launch
                    queue = allSongs
                    playlistId = -100L
                    category = "ALL"
                    shuffleMode = playbackManager.isShuffle
                }
            }

            val songToPlay = targetSong
            withContext(Dispatchers.Main) {
                playbackManager.play(
                    song = songToPlay,
                    playlist = queue,
                    playlistId = playlistId,
                    playlistName = playlistName,
                    category = category,
                    shuffleMode = shuffleMode,
                )
            }
        }
    }

    private fun handleVoiceSearchPlayback(query: String) {
        serviceScope.launch(Dispatchers.IO) {
            val playbackManager = PlaybackManager.getInstance(applicationContext)
            val allSongs = loadAndroidAutoSongs()
            if (allSongs.isEmpty()) return@launch
            val q = normalizeVoiceQuery(query)
            if (q.isEmpty()) {
                val song = allSongs.random()
                withContext(Dispatchers.Main) {
                    playbackManager.play(song, allSongs, -100L, category = "ALL")
                }
                return@launch
            }
            val db = MusicDatabase.getDatabase(applicationContext)
            val matchedPlaylist = db.playlistDao().getAllPlaylists()
                .firstOrNull { CharsetUtils.normalizeForSearch(it.name).contains(q) }
            if (matchedPlaylist != null) {
                val plSongs = db.playlistDao().getSongIdsForPlaylist(matchedPlaylist.id)
                    .mapNotNull { id -> allSongs.find { it.id == id } }
                if (plSongs.isNotEmpty()) {
                    withContext(Dispatchers.Main) {
                        playbackManager.play(plSongs.first(), plSongs, matchedPlaylist.id, playlistName = matchedPlaylist.name, category = "PLAYLISTS")
                    }
                    return@launch
                }
            }

            val directSongMatches = allSongs.filter { CharsetUtils.normalizeForSearch(it.title).contains(q) }
            val albumMatches = allSongs.filter { CharsetUtils.normalizeForSearch(it.album).contains(q) }
            val artistMatches = allSongs.filter {
                CharsetUtils.normalizeForSearch(it.artist).contains(q) ||
                    (it.albumArtist?.let { aa -> CharsetUtils.normalizeForSearch(aa).contains(q) } == true)
            }
            val genreMatches = allSongs.filter { it.genre?.let { g -> CharsetUtils.normalizeForSearch(g).contains(q) } == true }
            val folderMatches = allSongs.filter { CharsetUtils.normalizeForSearch(it.folderName).contains(q) }

            withContext(Dispatchers.Main) {
                when {
                    directSongMatches.isNotEmpty() -> {
                        val target = directSongMatches.first()
                        playbackManager.play(target, directSongMatches + allSongs.filterNot { it in directSongMatches }, -100L, category = "ALL")
                    }
                    albumMatches.isNotEmpty() -> {
                        val sorted = albumMatches.sortedWith(compareBy<Song>({ it.discNumber }, { it.trackNumber }))
                        playbackManager.play(sorted.first(), sorted, sorted.first().albumId, playlistName = sorted.first().album, category = "ALBUMS")
                    }
                    artistMatches.isNotEmpty() -> {
                        playbackManager.play(artistMatches.first(), artistMatches, artistMatches.first().artist.hashCode().toLong(), playlistName = artistMatches.first().artist, category = "ARTISTS")
                    }
                    genreMatches.isNotEmpty() -> {
                        playbackManager.play(genreMatches.first(), genreMatches, (genreMatches.first().genre ?: q).hashCode().toLong(), playlistName = genreMatches.first().genre, category = "GENRES")
                    }
                    folderMatches.isNotEmpty() -> {
                        playbackManager.play(folderMatches.first(), folderMatches, folderMatches.first().folderName.hashCode().toLong(), playlistName = folderMatches.first().folderName, category = "FOLDERS")
                    }
                    else -> {
                        val song = allSongs.first()
                        playbackManager.play(song, allSongs, -100L, category = "ALL")
                    }
                }
            }
        }
    }

    private val librarySessionCallback = object : MediaLibrarySession.Callback {
        private fun buildLibraryRootParams(requestParams: LibraryParams?): LibraryParams {
            val extras = Bundle(requestParams?.extras ?: Bundle.EMPTY).apply {
                putBoolean("android.media.browse.SEARCH_SUPPORTED", true)
                putBoolean("android.media.browse.CONTENT_STYLE_SUPPORTED", true)
                putInt("android.media.browse.CONTENT_STYLE_BROWSABLE_HINT", 1)
                putInt("android.media.browse.CONTENT_STYLE_PLAYABLE_HINT", 1)
            }
            return LibraryParams.Builder()
                .setExtras(extras)
                .setRecent(requestParams?.isRecent == true)
                .setOffline(requestParams?.isOffline == true)
                .setSuggested(requestParams?.isSuggested == true)
                .build()
        }

        private fun createStaticBrowseItemOrNull(mediaId: String): MediaItem? = when (mediaId) {
            "root" -> createBrowsableItem("root", getString(R.string.app_name), MediaMetadata.MEDIA_TYPE_FOLDER_MIXED)
            "recent_root" -> createBrowsableItem("recent_root", getString(R.string.auto_recents), MediaMetadata.MEDIA_TYPE_FOLDER_MIXED)
            "recents" -> createBrowsableItem("recents", getString(R.string.auto_recents), MediaMetadata.MEDIA_TYPE_FOLDER_MIXED)
            "all_songs" -> createBrowsableItem("all_songs", getString(R.string.tab_songs), MediaMetadata.MEDIA_TYPE_FOLDER_MIXED)
            "library" -> createBrowsableItem("library", getString(R.string.auto_library), MediaMetadata.MEDIA_TYPE_FOLDER_MIXED)
            "albums" -> createBrowsableItem("albums", getString(R.string.tab_albums_real), MediaMetadata.MEDIA_TYPE_FOLDER_ALBUMS)
            "artists" -> createBrowsableItem("artists", getString(R.string.tab_artists), MediaMetadata.MEDIA_TYPE_FOLDER_ARTISTS)
            "genres" -> createBrowsableItem("genres", getString(R.string.tab_genres), MediaMetadata.MEDIA_TYPE_FOLDER_GENRES)
            "folders" -> createBrowsableItem("folders", getString(R.string.auto_folders), MediaMetadata.MEDIA_TYPE_FOLDER_MIXED)
            "most_played" -> createBrowsableItem("most_played", getString(R.string.auto_most_played), MediaMetadata.MEDIA_TYPE_FOLDER_MIXED)
            "favorites" -> createBrowsableItem("favorites", getString(R.string.tab_favorites), MediaMetadata.MEDIA_TYPE_FOLDER_MIXED)
            "playlists" -> createBrowsableItem("playlists", getString(R.string.playlists), MediaMetadata.MEDIA_TYPE_FOLDER_PLAYLISTS)
            "remote_servers" -> createBrowsableItem("remote_servers", getString(R.string.auto_remote_servers), MediaMetadata.MEDIA_TYPE_FOLDER_MIXED)
            else -> null
        }

        override fun onGetLibraryRoot(
            session: MediaLibrarySession,
            browser: MediaSession.ControllerInfo,
            params: LibraryParams?
        ): ListenableFuture<LibraryResult<MediaItem>> {
            val isRecent = params?.isRecent == true
            val rootItem = if (isRecent) {
                createBrowsableItem(
                    mediaId = "recent_root",
                    title = getString(R.string.auto_recents),
                    mediaType = MediaMetadata.MEDIA_TYPE_FOLDER_MIXED,
                )
            } else {
                createBrowsableItem(
                    mediaId = "root",
                    title = getString(R.string.app_name),
                    mediaType = MediaMetadata.MEDIA_TYPE_FOLDER_MIXED,
                )
            }
            return Futures.immediateFuture(LibraryResult.ofItem(rootItem, buildLibraryRootParams(params)))
        }

        override fun onGetItem(
            session: MediaLibrarySession,
            browser: MediaSession.ControllerInfo,
            mediaId: String
        ): ListenableFuture<LibraryResult<MediaItem>> {
            createStaticBrowseItemOrNull(mediaId)?.let { staticItem ->
                return Futures.immediateFuture(LibraryResult.ofItem(staticItem, null))
            }
            val isAaBrowser = isAndroidAutoConnected() || isAndroidAutoPackage(browser.packageName)
            return serviceScope.async(Dispatchers.IO) {
                val allSongs = loadAndroidAutoSongs()
                val db = MusicDatabase.getDatabase(applicationContext)
                val item = when {
                    mediaId.startsWith("folder_") -> {
                        val name = Uri.decode(mediaId.removePrefix("folder_"))
                        val firstSong = allSongs.firstOrNull { it.folderName.equals(name, ignoreCase = true) }
                        createBrowsableItem(
                            mediaId = mediaId,
                            title = name,
                            mediaType = MediaMetadata.MEDIA_TYPE_FOLDER_MIXED,
                            artworkUri = androidAutoArtworkUri(firstSong),
                        )
                    }
                    mediaId.startsWith("remote_") -> {
                        val providerId = Uri.decode(mediaId.removePrefix("remote_"))
                        val provider = ProvidersManager.getInstance(applicationContext).providers.value.firstOrNull { it.id == providerId }
                        val firstRemote = if (provider != null) {
                            RemoteLibraryRepository.getCachedRemoteSongs(applicationContext, provider.id).firstOrNull()
                        } else null
                        createBrowsableItem(
                            mediaId = mediaId,
                            title = provider?.name ?: providerId,
                            mediaType = MediaMetadata.MEDIA_TYPE_FOLDER_MIXED,
                            artworkUri = androidAutoArtworkUri(firstRemote),
                        )
                    }
                    mediaId.startsWith("album_") -> {
                        val name = Uri.decode(mediaId.removePrefix("album_"))
                        val firstSong = allSongs.firstOrNull { it.album.equals(name, ignoreCase = true) }
                        createBrowsableItem(
                            mediaId = mediaId,
                            title = name,
                            mediaType = MediaMetadata.MEDIA_TYPE_ALBUM,
                            subtitle = firstSong?.artist,
                            artworkUri = androidAutoArtworkUri(firstSong),
                        )
                    }
                    mediaId.startsWith("artist_") -> {
                        val name = Uri.decode(mediaId.removePrefix("artist_"))
                        val firstSong = allSongs.firstOrNull { it.artist.equals(name, ignoreCase = true) }
                        createBrowsableItem(
                            mediaId = mediaId,
                            title = name,
                            mediaType = MediaMetadata.MEDIA_TYPE_ARTIST,
                            artworkUri = androidAutoArtworkUri(firstSong),
                        )
                    }
                    mediaId.startsWith("genre_") -> {
                        val name = Uri.decode(mediaId.removePrefix("genre_"))
                        val firstSong = allSongs.firstOrNull { it.genre?.equals(name, ignoreCase = true) == true }
                        createBrowsableItem(
                            mediaId = mediaId,
                            title = name,
                            mediaType = MediaMetadata.MEDIA_TYPE_GENRE,
                            artworkUri = androidAutoArtworkUri(firstSong),
                        )
                    }
                    mediaId.startsWith("playlist_") -> {
                        val id = mediaId.removePrefix("playlist_").toLongOrNull()
                        val pl = id?.let { db.playlistDao().getAllPlaylists().find { p -> p.id == it } }
                        pl?.let {
                            val firstPlSongId = db.playlistDao().getSongIdsForPlaylist(it.id).firstOrNull()
                            val firstPlSong = firstPlSongId?.let { sId -> allSongs.find { s -> s.id == sId } }
                            createBrowsableItem(
                                mediaId = mediaId,
                                title = it.name,
                                mediaType = MediaMetadata.MEDIA_TYPE_PLAYLIST,
                                artworkUri = androidAutoArtworkUri(firstPlSong),
                            )
                        }
                    }
                    else -> {
                        val songId = extractSongIdFromMediaId(mediaId)
                        songId?.let { id -> allSongs.find { it.id == id } }?.let { createPlayableItem(it, mediaId, isAaBrowser) }
                    }
                }
                if (item != null) {
                    LibraryResult.ofItem(item, null)
                } else {
                    LibraryResult.ofError(SessionError.ERROR_BAD_VALUE)
                }
            }.asListenableFuture()
        }

        override fun onGetChildren(
            session: MediaLibrarySession,
            browser: MediaSession.ControllerInfo,
            parentId: String,
            page: Int,
            pageSize: Int,
            params: LibraryParams?
        ): ListenableFuture<LibraryResult<ImmutableList<MediaItem>>> {
            if (parentId == "root") {
                val rootTabs = listOf(
                    createBrowsableItem("recents", getString(R.string.auto_recents), MediaMetadata.MEDIA_TYPE_FOLDER_MIXED),
                    createBrowsableItem("all_songs", getString(R.string.tab_songs), MediaMetadata.MEDIA_TYPE_FOLDER_MIXED),
                    createBrowsableItem("library", getString(R.string.auto_library), MediaMetadata.MEDIA_TYPE_FOLDER_MIXED),
                    createBrowsableItem("playlists", getString(R.string.playlists), MediaMetadata.MEDIA_TYPE_FOLDER_PLAYLISTS),
                )
                return Futures.immediateFuture(LibraryResult.ofItemList(ImmutableList.copyOf(paginate(rootTabs, page, pageSize)), params))
            }
            if (parentId == "library") {
                val libraryFolders = buildList {
                    add(createBrowsableItem("albums", getString(R.string.tab_albums_real), MediaMetadata.MEDIA_TYPE_FOLDER_ALBUMS))
                    add(createBrowsableItem("artists", getString(R.string.tab_artists), MediaMetadata.MEDIA_TYPE_FOLDER_ARTISTS))
                    add(createBrowsableItem("genres", getString(R.string.tab_genres), MediaMetadata.MEDIA_TYPE_FOLDER_GENRES))
                    add(createBrowsableItem("folders", getString(R.string.auto_folders), MediaMetadata.MEDIA_TYPE_FOLDER_MIXED))
                    add(createBrowsableItem("most_played", getString(R.string.auto_most_played), MediaMetadata.MEDIA_TYPE_FOLDER_MIXED))
                    if (ProvidersManager.getInstance(applicationContext).providers.value.isNotEmpty()) {
                        add(createBrowsableItem("remote_servers", getString(R.string.auto_remote_servers), MediaMetadata.MEDIA_TYPE_FOLDER_MIXED))
                    }
                }
                return Futures.immediateFuture(LibraryResult.ofItemList(ImmutableList.copyOf(paginate(libraryFolders, page, pageSize)), params))
            }

            val isAaBrowser = isAndroidAutoConnected() || isAndroidAutoPackage(browser.packageName)
            return serviceScope.async(Dispatchers.IO) {
                val mediaItems = mutableListOf<MediaItem>()
                val db = MusicDatabase.getDatabase(applicationContext)

                try {
                    val allSongs = loadAndroidAutoSongs()
                    when {
                        parentId == "recent_root" -> {
                            val pm = PlaybackManager.getInstance(applicationContext)
                            val saved = pm.playbackStateSaver.restore()?.savedSong
                            val recentCandidates = (listOfNotNull(pm.currentSong, saved) + pm.recentlyPlayed + allSongs.sortedByDescending { it.dateAdded })
                                .distinctBy { it.id }
                                .take(10)
                            for (song in recentCandidates) {
                                mediaItems.add(createPlayableItem(song, "song_recents_${song.id}", isAaBrowser))
                            }
                        }
                        parentId == "recents" -> {
                            val pm = PlaybackManager.getInstance(applicationContext)
                            val recents = (pm.recentlyPlayed + allSongs.sortedByDescending { it.dateAdded })
                                .distinctBy { it.id }
                                .take(50)
                            for (song in recents) {
                                mediaItems.add(createPlayableItem(song, "song_recents_${song.id}", isAaBrowser))
                            }
                        }
                        parentId == "most_played" -> {
                            val topIds = db.playbackStatsDao().getTopByCountFlow("SONG", 50).first()
                                .mapNotNull { it.id.removePrefix("SONG_").toLongOrNull() }
                            val topSongs = topIds.mapNotNull { id -> allSongs.find { it.id == id } }
                            for (song in topSongs) {
                                mediaItems.add(createPlayableItem(song, "song_mostplayed_${song.id}", isAaBrowser))
                            }
                        }
                        parentId == "folders" -> {
                            val groupedFolders = allSongs
                                .filter { it.folderName.isNotBlank() }
                                .groupBy { it.folderName.trim() }
                                .entries
                                .sortedBy { it.key.lowercase() }
                            for ((folderName, folderSongs) in groupedFolders) {
                                val first = folderSongs.firstOrNull()
                                mediaItems.add(
                                    createBrowsableItem(
                                        mediaId = "folder_${Uri.encode(folderName)}",
                                        title = folderName,
                                        mediaType = MediaMetadata.MEDIA_TYPE_FOLDER_MIXED,
                                        subtitle = getString(R.string.songs_count_format, folderSongs.size),
                                        artworkUri = androidAutoArtworkUri(first),
                                    )
                                )
                            }
                        }
                        parentId.startsWith("folder_") -> {
                            val folderName = Uri.decode(parentId.removePrefix("folder_"))
                            val enc = Uri.encode(folderName)
                            val folderSongs = allSongs
                                .filter { it.folderName.trim().equals(folderName, ignoreCase = true) }
                                .sortedWith(compareBy<Song>({ it.discNumber }, { it.trackNumber }, { it.title.lowercase() }))
                            for (song in folderSongs) {
                                mediaItems.add(createPlayableItem(song, "song_folder_${enc}_${song.id}", isAaBrowser))
                            }
                        }
                        parentId == "remote_servers" -> {
                            val providers = ProvidersManager.getInstance(applicationContext).providers.value
                            for (provider in providers) {
                                val cachedRemote = RemoteLibraryRepository.getCachedRemoteSongs(applicationContext, provider.id)
                                ArtworkContentProvider.registerSongs(cachedRemote)
                                mediaItems.add(
                                    createBrowsableItem(
                                        mediaId = "remote_${Uri.encode(provider.id)}",
                                        title = provider.name,
                                        mediaType = MediaMetadata.MEDIA_TYPE_FOLDER_MIXED,
                                        subtitle = provider.type.name,
                                        artworkUri = androidAutoArtworkUri(cachedRemote.firstOrNull()),
                                    )
                                )
                            }
                        }
                        parentId.startsWith("remote_") -> {
                            val providerId = Uri.decode(parentId.removePrefix("remote_"))
                            val enc = Uri.encode(providerId)
                            val provider = ProvidersManager.getInstance(applicationContext).providers.value.firstOrNull { it.id == providerId }
                            if (provider != null) {
                                val remoteSongs = RemoteLibraryRepository.getCachedRemoteSongs(applicationContext, provider.id)
                                    .ifEmpty {
                                        RemoteLibraryRepository.syncRemoteSongs(applicationContext, provider).getOrDefault(emptyList())
                                    }
                                    .sortedWith(compareBy<Song>({ it.album.lowercase() }, { it.discNumber }, { it.trackNumber }, { it.title.lowercase() }))
                                ArtworkContentProvider.registerSongs(remoteSongs)
                                for (song in remoteSongs) {
                                    mediaItems.add(createPlayableItem(song, "song_remote_${enc}_${song.id}", isAaBrowser))
                                }
                            }
                        }
                        parentId == "all_songs" -> {
                            for (song in allSongs) {
                                mediaItems.add(createPlayableItem(song, "song_allsongs_${song.id}", isAaBrowser))
                            }
                        }
                        parentId == "albums" -> {
                            val groupedAlbums = allSongs
                                .filter { it.album.isNotBlank() }
                                .groupBy { it.album.trim() }
                                .entries
                                .sortedBy { it.key.lowercase() }
                            for ((albumName, albumSongs) in groupedAlbums) {
                                val first = albumSongs.firstOrNull()
                                mediaItems.add(
                                    createBrowsableItem(
                                        mediaId = "album_${Uri.encode(albumName)}",
                                        title = albumName,
                                        mediaType = MediaMetadata.MEDIA_TYPE_ALBUM,
                                        subtitle = first?.artist,
                                        artworkUri = androidAutoArtworkUri(first),
                                    )
                                )
                            }
                        }
                        parentId.startsWith("album_") -> {
                            val albumName = Uri.decode(parentId.removePrefix("album_"))
                            val enc = Uri.encode(albumName)
                            val albumSongs = allSongs
                                .filter { it.album.trim().equals(albumName, ignoreCase = true) }
                                .sortedWith(compareBy<Song>({ it.discNumber }, { it.trackNumber }, { it.title.lowercase() }))
                            for (song in albumSongs) {
                                mediaItems.add(createPlayableItem(song, "song_album_${enc}_${song.id}", isAaBrowser))
                            }
                        }
                        parentId == "artists" -> {
                            val groupedArtists = allSongs
                                .filter { it.artist.isNotBlank() }
                                .groupBy { it.artist.trim() }
                                .entries
                                .sortedBy { it.key.lowercase() }
                            for ((artistName, artistSongs) in groupedArtists) {
                                val first = artistSongs.firstOrNull()
                                mediaItems.add(
                                    createBrowsableItem(
                                        mediaId = "artist_${Uri.encode(artistName)}",
                                        title = artistName,
                                        mediaType = MediaMetadata.MEDIA_TYPE_ARTIST,
                                        subtitle = getString(R.string.songs_count_format, artistSongs.size),
                                        artworkUri = androidAutoArtworkUri(first),
                                    )
                                )
                            }
                        }
                        parentId.startsWith("artist_") -> {
                            val artistName = Uri.decode(parentId.removePrefix("artist_"))
                            val enc = Uri.encode(artistName)
                            val artistSongs = allSongs
                                .filter { it.artist.trim().equals(artistName, ignoreCase = true) }
                                .sortedWith(compareBy<Song>({ it.album.lowercase() }, { it.discNumber }, { it.trackNumber }, { it.title.lowercase() }))
                            for (song in artistSongs) {
                                mediaItems.add(createPlayableItem(song, "song_artist_${enc}_${song.id}", isAaBrowser))
                            }
                        }
                        parentId == "genres" -> {
                            val groupedGenres = allSongs
                                .mapNotNull { s -> s.genre?.trim()?.takeIf { it.isNotBlank() && !it.equals("<unknown>", ignoreCase = true) }?.let { it to s } }
                                .groupBy({ it.first }, { it.second })
                                .entries
                                .sortedBy { it.key.lowercase() }
                            for ((genreName, genreSongs) in groupedGenres) {
                                val first = genreSongs.firstOrNull()
                                mediaItems.add(
                                    createBrowsableItem(
                                        mediaId = "genre_${Uri.encode(genreName)}",
                                        title = genreName,
                                        mediaType = MediaMetadata.MEDIA_TYPE_GENRE,
                                        subtitle = getString(R.string.songs_count_format, genreSongs.size),
                                        artworkUri = androidAutoArtworkUri(first),
                                    )
                                )
                            }
                        }
                        parentId.startsWith("genre_") -> {
                            val genreName = Uri.decode(parentId.removePrefix("genre_"))
                            val enc = Uri.encode(genreName)
                            val genreSongs = allSongs
                                .filter { it.genre?.trim()?.equals(genreName, ignoreCase = true) == true }
                                .sortedBy { it.title.lowercase() }
                            for (song in genreSongs) {
                                mediaItems.add(createPlayableItem(song, "song_genre_${enc}_${song.id}", isAaBrowser))
                            }
                        }
                        parentId == "favorites" -> {
                            val songs = allSongs.filter { it.isFavorite }
                            for (song in songs) {
                                mediaItems.add(createPlayableItem(song, "song_favs_${song.id}", isAaBrowser))
                            }
                        }
                        parentId == "playlists" -> {
                            val favSong = allSongs.firstOrNull { it.isFavorite }
                            mediaItems.add(
                                createBrowsableItem(
                                    mediaId = "favorites",
                                    title = getString(R.string.tab_favorites),
                                    mediaType = MediaMetadata.MEDIA_TYPE_FOLDER_MIXED,
                                    artworkUri = androidAutoArtworkUri(favSong),
                                )
                            )
                            val playlists = db.playlistDao().getAllPlaylists()
                            for (playlist in playlists) {
                                val firstPlSongId = db.playlistDao().getSongIdsForPlaylist(playlist.id).firstOrNull()
                                val firstPlSong = firstPlSongId?.let { id -> allSongs.find { it.id == id } }
                                mediaItems.add(
                                    createBrowsableItem(
                                        mediaId = "playlist_${playlist.id}",
                                        title = playlist.name,
                                        mediaType = MediaMetadata.MEDIA_TYPE_PLAYLIST,
                                        artworkUri = androidAutoArtworkUri(firstPlSong),
                                    )
                                )
                            }
                        }
                        parentId.startsWith("playlist_") -> {
                            val playlistId = parentId.removePrefix("playlist_").toLongOrNull()
                            if (playlistId != null) {
                                val songIds = db.playlistDao().getSongIdsForPlaylist(playlistId)
                                val playlistSongs = songIds.mapNotNull { id -> allSongs.find { it.id == id } }
                                for (song in playlistSongs) {
                                    mediaItems.add(createPlayableItem(song, "song_playlist_${playlistId}_${song.id}", isAaBrowser))
                                }
                            }
                        }
                    }
                } catch (e: Throwable) {
                    e.printStackTrace()
                }
                val paged = paginate(mediaItems, page, pageSize)
                LibraryResult.ofItemList(ImmutableList.copyOf(paged), params)
            }.asListenableFuture()
        }

        override fun onSearch(
            session: MediaLibrarySession,
            browser: MediaSession.ControllerInfo,
            query: String,
            params: LibraryParams?
        ): ListenableFuture<LibraryResult<Void>> {
            val isAaBrowser = isAndroidAutoConnected() || isAndroidAutoPackage(browser.packageName)
            val cacheKey = "$isAaBrowser:$query"
            return serviceScope.async(Dispatchers.IO) {
                val results = buildSearchResults(query, isAaBrowser)
                synchronized(autoSearchCache) {
                    if (autoSearchCache.size > 16) {
                        autoSearchCache.remove(autoSearchCache.keys.first())
                    }
                    autoSearchCache[cacheKey] = results
                }
                session.notifySearchResultChanged(browser, query, results.size, params)
                LibraryResult.ofVoid(params)
            }.asListenableFuture()
        }

        override fun onGetSearchResult(
            session: MediaLibrarySession,
            browser: MediaSession.ControllerInfo,
            query: String,
            page: Int,
            pageSize: Int,
            params: LibraryParams?
        ): ListenableFuture<LibraryResult<ImmutableList<MediaItem>>> {
            val isAaBrowser = isAndroidAutoConnected() || isAndroidAutoPackage(browser.packageName)
            val cacheKey = "$isAaBrowser:$query"
            return serviceScope.async(Dispatchers.IO) {
                val cached = synchronized(autoSearchCache) { autoSearchCache[cacheKey] }
                val allResults = cached ?: buildSearchResults(query, isAaBrowser)
                val paged = paginate(allResults, page, pageSize)
                LibraryResult.ofItemList(ImmutableList.copyOf(paged), params)
            }.asListenableFuture()
        }

        private suspend fun buildSearchResults(query: String, includeQualityBadge: Boolean): List<MediaItem> {
            val allSongs = loadAndroidAutoSongs()
            val q = normalizeVoiceQuery(query)
            if (q.isEmpty()) return emptyList()
            val out = mutableListOf<MediaItem>()

            allSongs.filter {
                CharsetUtils.normalizeForSearch(it.title).contains(q) ||
                    CharsetUtils.normalizeForSearch(it.artist).contains(q) ||
                    (it.albumArtist?.let { aa -> CharsetUtils.normalizeForSearch(aa).contains(q) } == true) ||
                    CharsetUtils.normalizeForSearch(it.album).contains(q) ||
                    (it.genre?.let { g -> CharsetUtils.normalizeForSearch(g).contains(q) } == true) ||
                    CharsetUtils.normalizeForSearch(it.folderName).contains(q)
            }.take(50).forEach { song ->
                out.add(createPlayableItem(song, "song_search_${song.id}", includeQualityBadge))
            }

            allSongs.map { it.album.trim() }
                .distinctBy { it.lowercase() }
                .filter { it.isNotBlank() && CharsetUtils.normalizeForSearch(it).contains(q) }
                .take(15)
                .forEach { albumName ->
                    val first = allSongs.firstOrNull { it.album.trim().equals(albumName, ignoreCase = true) }
                    out.add(
                        createBrowsableItem(
                            mediaId = "album_${Uri.encode(albumName)}",
                            title = albumName,
                            mediaType = MediaMetadata.MEDIA_TYPE_ALBUM,
                            subtitle = first?.artist,
                            artworkUri = androidAutoArtworkUri(first),
                        )
                    )
                }

            allSongs.map { it.artist.trim() }
                .distinctBy { it.lowercase() }
                .filter { it.isNotBlank() && CharsetUtils.normalizeForSearch(it).contains(q) }
                .take(15)
                .forEach { artistName ->
                    val first = allSongs.firstOrNull { it.artist.trim().equals(artistName, ignoreCase = true) }
                    out.add(
                        createBrowsableItem(
                            mediaId = "artist_${Uri.encode(artistName)}",
                            title = artistName,
                            mediaType = MediaMetadata.MEDIA_TYPE_ARTIST,
                            artworkUri = androidAutoArtworkUri(first),
                        )
                    )
                }
            return out
        }

        override fun onSetMediaItems(
            session: MediaSession,
            controller: MediaSession.ControllerInfo,
            mediaItems: MutableList<MediaItem>,
            startIndex: Int,
            startPositionMs: Long
        ): ListenableFuture<MediaSession.MediaItemsWithStartPosition> {
            val targetItem = mediaItems.getOrNull(startIndex) ?: mediaItems.firstOrNull()
            val searchQuery = targetItem?.requestMetadata?.searchQuery
            if (!searchQuery.isNullOrBlank()) {
                handleVoiceSearchPlayback(searchQuery)
            } else if (targetItem != null && targetItem.mediaId.isNotBlank()) {
                handlePlayMediaId(targetItem.mediaId)
            }
            return Futures.immediateFuture(
                MediaSession.MediaItemsWithStartPosition(mediaItems, startIndex, startPositionMs)
            )
        }

        override fun onAddMediaItems(
            session: MediaSession,
            controller: MediaSession.ControllerInfo,
            mediaItems: MutableList<MediaItem>
        ): ListenableFuture<MutableList<MediaItem>> {
            val targetItem = mediaItems.firstOrNull()
            val searchQuery = targetItem?.requestMetadata?.searchQuery
            if (!searchQuery.isNullOrBlank()) {
                handleVoiceSearchPlayback(searchQuery)
            } else if (targetItem != null && targetItem.mediaId.isNotBlank()) {
                handlePlayMediaId(targetItem.mediaId)
            }
            return Futures.immediateFuture(mediaItems)
        }

        override fun onPlaybackResumption(
            mediaSession: MediaSession,
            controller: MediaSession.ControllerInfo,
            isForPlayback: Boolean,
        ): ListenableFuture<MediaSession.MediaItemsWithStartPosition> {
            return serviceScope.async(Dispatchers.IO) {
                val pm = PlaybackManager.getInstance(applicationContext)
                val allSongs = loadAndroidAutoSongs()
                if (!pm.stateRestored && pm.currentSong == null) {
                    withContext(Dispatchers.Main) {
                        pm.restorePlaybackState(allSongs)
                    }
                }
                val saved = pm.playbackStateSaver.restore()
                val queue = if (pm.activePlaylist.isNotEmpty()) {
                    pm.activePlaylist
                } else {
                    val savedIds = saved?.queueIds.orEmpty()
                    val resolved = savedIds.mapNotNull { id -> allSongs.find { it.id == id } }
                    if (resolved.isNotEmpty()) resolved else listOfNotNull(pm.currentSong ?: saved?.savedSong ?: allSongs.firstOrNull())
                }
                val targetSong = pm.currentSong ?: saved?.savedSong ?: queue.firstOrNull()
                val startIdx = if (targetSong != null) queue.indexOfFirst { it.id == targetSong.id }.coerceAtLeast(0) else 0
                val startPos = saved?.playbackPositionMs?.coerceAtLeast(0L) ?: 0L
                val isAaController = isAndroidAutoConnected() || isAndroidAutoPackage(controller.packageName)
                val items = queue.map { createPlayableItem(it, includeQualityBadge = isAaController) }
                if (isForPlayback && targetSong != null) {
                    withContext(Dispatchers.Main) {
                        pm.play(targetSong, queue, saved?.playlistId, playlistName = saved?.playlistName, category = saved?.playlistCategory)
                    }
                }
                MediaSession.MediaItemsWithStartPosition(items, startIdx, startPos)
            }.asListenableFuture()
        }

        override fun onSetRating(
            session: MediaSession,
            controller: MediaSession.ControllerInfo,
            rating: Rating,
        ): ListenableFuture<SessionResult> {
            return handleRatingChange(mediaId = null, rating = rating)
        }

        override fun onSetRating(
            session: MediaSession,
            controller: MediaSession.ControllerInfo,
            mediaId: String,
            rating: Rating,
        ): ListenableFuture<SessionResult> {
            return handleRatingChange(mediaId = mediaId, rating = rating)
        }

        private fun handleRatingChange(mediaId: String?, rating: Rating): ListenableFuture<SessionResult> {
            val heart = (rating as? HeartRating)?.isHeart ?: return Futures.immediateFuture(
                SessionResult(SessionError.ERROR_NOT_SUPPORTED)
            )
            return serviceScope.async {
                val pm = PlaybackManager.getInstance(applicationContext)
                val targetId = mediaId?.let { extractSongIdFromMediaId(it) }
                val allSongs = loadAndroidAutoSongs()
                val targetSong = if (targetId != null) {
                    allSongs.find { it.id == targetId } ?: pm.currentSong
                } else {
                    pm.currentSong
                }
                if (targetSong != null && targetSong.isFavorite != heart) {
                    withContext(Dispatchers.Main) {
                        pm.toggleFavorite(targetSong) { updated ->
                            MusicProvider(applicationContext).updateSongInCache(updated)
                            showNotification(updated, isPlaying())
                            updatePlaybackState()
                        }
                    }
                }
                SessionResult(SessionResult.RESULT_SUCCESS)
            }.asListenableFuture()
        }

        override fun onCustomCommand(
            session: MediaSession,
            controller: MediaSession.ControllerInfo,
            customCommand: SessionCommand,
            args: Bundle
        ): ListenableFuture<SessionResult> {
            val pm = PlaybackManager.getInstance(applicationContext)
            when (customCommand.customAction) {
                ACTION_SHUFFLE -> {
                    pm.toggleShuffle()
                    currentSong()?.let { showNotification(it, isPlaying()) }
                    updatePlaybackState()
                }
                ACTION_FAVORITE -> {
                    pm.toggleFavorite(onFavoriteToggled = { updatedSong ->
                        val provider = MusicProvider(applicationContext)
                        provider.updateSongInCache(updatedSong)
                        showNotification(updatedSong, isPlaying())
                        updatePlaybackState()
                    })
                }
            }
            return Futures.immediateFuture(SessionResult(SessionResult.RESULT_SUCCESS))
        }

        override fun onMediaButtonEvent(
            session: MediaSession,
            controllerInfo: MediaSession.ControllerInfo,
            intent: Intent
        ): Boolean {
            val keyEvent = androidx.core.content.IntentCompat.getParcelableExtra(
                intent,
                Intent.EXTRA_KEY_EVENT,
                KeyEvent::class.java
            )
            if (keyEvent != null && handleMediaKeyEvent(keyEvent)) {
                return true
            }
            return super.onMediaButtonEvent(session, controllerInfo, intent)
        }

        override fun onConnect(
            session: MediaSession,
            controller: MediaSession.ControllerInfo
        ): MediaSession.ConnectionResult {
            val isSystemOrAuto = session.isMediaNotificationController(controller) ||
                session.isAutoCompanionController(controller) ||
                session.isAutomotiveController(controller) ||
                isAndroidAutoPackage(controller.packageName)
            if (!isAllowedController(
                    ownPackage = packageName,
                    callerPackage = controller.packageName,
                    isTrusted = controller.isTrusted,
                    isSystemOrAutoController = isSystemOrAuto,
                )
            ) {
                Log.w("MusicService", "Rejected unauthorized MediaSession controller: ${controller.packageName} (uid=${controller.uid})")
                return MediaSession.ConnectionResult.reject()
            }
            if (isAndroidAutoPackage(controller.packageName)) {
                val controllerKey = "${controller.packageName}:${controller.uid}:${controller.hashCode()}"
                if (connectedCarControllers.add(controllerKey)) {
                    Handler(Looper.getMainLooper()).post {
                        applySmartRoutingAndCarMode()
                        if (settingsManager.isAutoResumeAndroidAutoEnabled) {
                            scheduleAutoResumeIfEligible("Android Auto connected")
                        }
                    }
                }
            }
            val sessionCommands = buildAndroidAutoSessionCommands()
            val customLayout = buildCustomLayout()
            val playerCommands = buildAndroidAutoPlayerCommands()
            return MediaSession.ConnectionResult.AcceptedResultBuilder(session, controller)
                .setAvailableSessionCommands(sessionCommands)
                .setAvailablePlayerCommands(playerCommands)
                .setCustomLayout(customLayout)
                .setMediaButtonPreferences(customLayout)
                .build()
        }

        override fun onDisconnected(
            session: MediaSession,
            controller: MediaSession.ControllerInfo
        ) {
            if (isAndroidAutoPackage(controller.packageName)) {
                val controllerKey = "${controller.packageName}:${controller.uid}:${controller.hashCode()}"
                if (connectedCarControllers.remove(controllerKey)) {
                    Handler(Looper.getMainLooper()).post { applySmartRoutingAndCarMode() }
                }
            }
            super.onDisconnected(session, controller)
        }
    }

    fun handleMediaKeyEvent(keyEvent: KeyEvent): Boolean {
        val pm = PlaybackManager.getInstance(applicationContext)
        val keyCode = keyEvent.keyCode
        val action = keyEvent.action
        val isDown = action == KeyEvent.ACTION_DOWN

        return when (keyCode) {
            KeyEvent.KEYCODE_MEDIA_PLAY -> {
                if (isDown && keyEvent.repeatCount == 0) resume()
                true
            }
            KeyEvent.KEYCODE_MEDIA_PAUSE -> {
                if (isDown && keyEvent.repeatCount == 0) pause()
                true
            }
            KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE,
            KeyEvent.KEYCODE_HEADSETHOOK -> {
                if (isDown && keyEvent.repeatCount == 0) {
                    if (isPlaying()) pause() else resume()
                }
                true
            }
            KeyEvent.KEYCODE_MEDIA_NEXT -> {
                if (isDown && keyEvent.repeatCount == 0) pm.playNextFromService()
                true
            }
            KeyEvent.KEYCODE_MEDIA_PREVIOUS -> {
                if (isDown && keyEvent.repeatCount == 0) pm.playPreviousFromService()
                true
            }
            KeyEvent.KEYCODE_MEDIA_STOP -> {
                if (isDown && keyEvent.repeatCount == 0) pause()
                true
            }
            KeyEvent.KEYCODE_MEDIA_FAST_FORWARD -> {
                if (isDown && keyEvent.repeatCount == 0) {
                    seekTo((currentPosition() + 10000).coerceAtMost(duration()))
                }
                true
            }
            KeyEvent.KEYCODE_MEDIA_REWIND -> {
                if (isDown && keyEvent.repeatCount == 0) {
                    seekTo((currentPosition() - 10000).coerceAtLeast(0))
                }
                true
            }
            else -> false
        }
    }

    private fun buildCustomLayout(): ImmutableList<CommandButton> {
        val pm = PlaybackManager.getInstance(this)
        val isShuffle = pm.isShuffle
        val shuffleIcon = if (isShuffle) CommandButton.ICON_SHUFFLE_ON else CommandButton.ICON_SHUFFLE_OFF
        val shuffleRes = if (isShuffle) R.drawable.ic_shuffle_on else R.drawable.ic_shuffle

        val isFav = pm.currentSong?.isFavorite == true
        val favIcon = if (isFav) CommandButton.ICON_HEART_FILLED else CommandButton.ICON_HEART_UNFILLED
        val favRes = if (isFav) R.drawable.ic_favorite else R.drawable.ic_favorite_border

        return ImmutableList.of(
            CommandButton.Builder(shuffleIcon)
                .setSessionCommand(SessionCommand(ACTION_SHUFFLE, Bundle.EMPTY))
                .setDisplayName("Shuffle")
                .setIconResId(shuffleRes)
                .setCustomIconResId(shuffleRes)
                .setSlots(CommandButton.SLOT_BACK_SECONDARY, CommandButton.SLOT_OVERFLOW)
                .setEnabled(true)
                .build(),
            CommandButton.Builder(favIcon)
                .setSessionCommand(SessionCommand(ACTION_FAVORITE, Bundle.EMPTY))
                .setDisplayName("Favorite")
                .setIconResId(favRes)
                .setCustomIconResId(favRes)
                .setSlots(CommandButton.SLOT_FORWARD_SECONDARY, CommandButton.SLOT_OVERFLOW)
                .setEnabled(true)
                .build()
        )
    }

    private fun ensureMediaSession() {
        if (musicPlayerAdapter == null) {
            musicPlayerAdapter = MusicAudioPlayerAdapter(this)
        }
        val currentSession = mediaSession
        if (currentSession == null) {
            val sessionIntent = Intent(this, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_NEW_TASK
            }
            val sessionPendingIntent = PendingIntent.getActivity(
                this, 0, sessionIntent, PendingIntent.FLAG_IMMUTABLE
            )
            val initialLayout = buildCustomLayout()
            val newSession = MediaLibrarySession.Builder(this, musicPlayerAdapter!!, librarySessionCallback)
                .setSessionActivity(sessionPendingIntent)
                .setCustomLayout(initialLayout)
                .setMediaButtonPreferences(initialLayout)
                .build()
            mediaSession = newSession
            try {
                addSession(newSession)
            } catch (e: Exception) {
                Log.w("MusicService", "addSession failed: ${e.message}")
            }

            val notificationHints = Bundle().apply {
                putBoolean("androidx.media3.session.MediaNotificationManager", true)
            }
            MediaController.Builder(this, newSession.token)
                .setConnectionHints(notificationHints)
                .buildAsync()
        }
    }

    private fun releasePrimaryPlayer() {
        isPlayerPrepared = false
        closeExternalAudioEffectSession()
        currentInputFormat = null
        currentAudioTrackConfig = null
        currentAudioDeviceInfo = null
        currentDirectOutputActive = false
        PlaybackManager.getInstance(applicationContext).updateOutputConfiguration(null)
        try {
            exoPlayer?.stop()
            exoPlayer?.release()
        } catch (_: Exception) {}
        exoPlayer = null
        primaryRenderersFactory = null
        primaryTrackSelector = null
    }

    private fun releaseSecondaryPlayer() {
        isSecondaryPrepared = false
        try {
            secondaryPlayer?.stop()
            secondaryPlayer?.release()
        } catch (_: Exception) {}
        secondaryPlayer = null
        secondaryRenderersFactory = null
        secondaryTrackSelector = null
    }

    fun applyDirectOutputSetting(enabled: Boolean) {
        val offloadEnabled = settingsManager.isOffloadEnabled
        lastAppliedDirectOutputEnabled = enabled
        lastAppliedOffloadEnabled = offloadEnabled
        primaryRenderersFactory?.setDirectOutputEnabled(enabled)
        secondaryRenderersFactory?.setDirectOutputEnabled(enabled)
        val offloadPrefs = buildOffloadPreferences(enabled, offloadEnabled)
        primaryTrackSelector?.let { selector ->
            selector.setParameters(
                selector.buildUponParameters().setAudioOffloadPreferences(offloadPrefs)
            )
        }
        secondaryTrackSelector?.let { selector ->
            selector.setParameters(
                selector.buildUponParameters().setAudioOffloadPreferences(offloadPrefs)
            )
        }
    }

    fun applyOffloadSetting(enabled: Boolean) {
        val directEnabled = settingsManager.isExclusiveModeEnabled
        lastAppliedDirectOutputEnabled = directEnabled
        lastAppliedOffloadEnabled = enabled
        val offloadPrefs = buildOffloadPreferences(directEnabled, enabled)
        primaryTrackSelector?.let { selector ->
            selector.setParameters(
                selector.buildUponParameters().setAudioOffloadPreferences(offloadPrefs)
            )
        }
        secondaryTrackSelector?.let { selector ->
            selector.setParameters(
                selector.buildUponParameters().setAudioOffloadPreferences(offloadPrefs)
            )
        }
    }

    fun applySkipSilenceSetting(enabled: Boolean) {
        exoPlayer?.skipSilenceEnabled = enabled
        secondaryPlayer?.skipSilenceEnabled = enabled
    }

    fun reconfigureAudioEngine() {
        val song = activeSong ?: PlaybackManager.getInstance(applicationContext).currentSong ?: return
        val wasPlaying = isPlaying()
        val posMs = currentPosition().toLong().coerceAtLeast(0L)
        restorePlayback(song, posMs, andPlay = wasPlaying)
    }

    fun playSong(song: Song) {
        activeSong = song
        crossfadeJob?.cancel()
        crossfadeJob = null
        isNotificationDismissed = false
        isCrossfading = false
        PlaybackManager.getInstance(applicationContext).isTransitioning = false
        monitorJob?.cancel()
        requestAudioFocus()
        acquireWakeLock()
        updateWidget()

        // Promote service to foreground immediately with the active song
        showNotification(song, true)

        releaseSecondaryPlayer()
        triedPathFallbackForActiveSong = false
        pendingStartPlayOnReady = true
        isPlayerPrepared = false

        val existing = exoPlayer
        val engineFlagsMatch = existing != null &&
            lastEngineFloatEnabled == settingsManager.is32BitFloatEnabled &&
            lastEngineDirectEnabled == settingsManager.isExclusiveModeEnabled

        val player = if (engineFlagsMatch && existing != null) {
            existing.apply {
                skipSilenceEnabled = settingsManager.isSkipSilenceEnabled
            }
        } else {
            releasePrimaryPlayer()
            createExoPlayer(isSecondary = false).also { exoPlayer = it }
        }

        try {
            val pm = PlaybackManager.getInstance(applicationContext)
            player.repeatMode = if (pm.shouldLoopCurrentSong()) Player.REPEAT_MODE_ONE else Player.REPEAT_MODE_OFF
            player.volume = currentTargetVolume()
            player.playWhenReady = true
            player.setMediaItem(buildMediaItemForSong(song))
            player.prepare()
            syncGaplessNextTrack()

            // Start monitor regardless of metadata
            startCrossfadeMonitor()
        } catch (e: Exception) {
            Log.e("MusicService", "Error configuring ExoPlayer in playSong", e)
            releasePrimaryPlayer()
            releaseWakeLock()
            PlaybackManager.getInstance(applicationContext).updatePlayingState(false)
        }
    }

    fun crossfadeToSong(song: Song) {
        if (!isCrossfading) {
            val mp = exoPlayer
            val fadeMs = if (settingsManager.isCrossfadeCustomDuration)
                settingsManager.crossfadeDurationSeconds * 1000L else 12000L
            val dur = mp?.duration?.takeIf { it != C.TIME_UNSET && it > 0 } ?: 0L
            val pos = mp?.currentPosition?.coerceAtLeast(0L) ?: 0L
            val remaining = if (dur > 0L) dur - pos else fadeMs
            performCrossfade(song, if (remaining in 1..fadeMs) remaining else fadeMs)
        }
    }

    private var monitorJob: Job? = null
    private fun startCrossfadeMonitor() {
        monitorJob?.cancel()
        monitorJob = serviceScope.launch {
            var lastPos = 0L
            while (isActive) {
                val playbackManager = PlaybackManager.getInstance(applicationContext)
                val mp = exoPlayer
                if (mp != null && isPlayerPrepared && mp.isPlaying) {
                    val currentPos = mp.currentPosition.coerceAtLeast(0L)
                    val duration = mp.duration.takeIf { it != C.TIME_UNSET && it > 0L } ?: 0L
                    val isLooping = mp.repeatMode == Player.REPEAT_MODE_ONE

                    // Detect seamless loop wrap-around (position resetting from end to start)
                    if (isLooping && duration > 1000L && lastPos > (duration * 0.8f) && currentPos < (duration * 0.2f)) {
                        Log.d("MusicService", "Seamless loop wrap-around detected: $lastPos -> $currentPos ms")
                        updatePlaybackState()
                        playbackManager.currentSong?.let { song ->
                            playbackManager.onSongLooped(song)
                        }
                    }
                    lastPos = currentPos

                    // Scrobble & Nothing Glyph Interface telemetry (throttled cleanly on 200ms loop)
                    val curTrack = activeSong ?: playbackManager.currentSong
                    if (curTrack != null) {
                        if (lastStartedScrobbleSongId != curTrack.id) {
                            lastStartedScrobbleSongId = curTrack.id
                            lastSubmittedScrobbleSongId = null
                            currentTrackStartedAtSec = System.currentTimeMillis() / 1000L
                            currentTrackAccumulatedPlayMs = 0L
                            ScrobbleManager.onTrackStarted(applicationContext, curTrack)
                        } else {
                            currentTrackAccumulatedPlayMs += 200L
                        }
                        val effectiveDurMs = duration.takeIf { it > 0L } ?: curTrack.duration
                        if (lastSubmittedScrobbleSongId != curTrack.id &&
                            ScrobbleManager.shouldScrobble(currentTrackAccumulatedPlayMs, effectiveDurMs)
                        ) {
                            lastSubmittedScrobbleSongId = curTrack.id
                            ScrobbleManager.onTrackScrobbled(applicationContext, curTrack, currentTrackStartedAtSec)
                        }
                        val inAndroidAuto = lastCarModeActive
                        if (settingsManager.isNothingGlyphEnabled && !inAndroidAuto && effectiveDurMs > 0L) {
                            val progress = (currentPos.toFloat() / effectiveDurMs.toFloat()).coerceIn(0f, 1f)
                            nothingGlyphController?.updatePlayback(true, progress, settingsManager.nothingGlyphMode)
                        } else if (inAndroidAuto) {
                            nothingGlyphController?.onPlaybackPaused()
                        }
                    }

                    // If track is looping, skip crossfade so seamless loop is not interrupted
                    if (isLooping || playbackManager.shouldLoopCurrentSong()) {
                        delay(200)
                        continue
                    }

                    if ((playbackManager.isCrossfade || playbackManager.isAutomix) && !isCrossfading) {
                        val remaining = duration - currentPos
                        val maxTriggerMs = if (settingsManager.isCrossfadeCustomDuration)
                            settingsManager.crossfadeDurationSeconds * 1000L else 12000L

                        // Only fire if we have enough time left and are nearing the end
                        if (duration > maxTriggerMs && remaining in 1..maxTriggerMs && currentPos > (duration / 2)) {
                            val nextSong = playbackManager.getNextSong()
                            if (nextSong != null) {
                                Log.d("MusicService", "Crossfade triggered with duration: $remaining ms")
                                performCrossfade(nextSong, remaining)
                            }
                        }
                    }
                } else {
                    lastPos = 0L
                }
                delay(200)
            }
        }
    }

    private fun performCrossfade(nextSong: Song, fadeDurationMs: Long) {
        isCrossfading = true
        val playbackManager = PlaybackManager.getInstance(applicationContext)
        playbackManager.isTransitioning = true

        crossfadeJob?.cancel()
        releaseSecondaryPlayer()

        val sec = createExoPlayer(isSecondary = true)
        secondaryPlayer = sec
        acquireWakeLock()

        playbackManager.clearLyrics()
        serviceScope.launch {
            extractLyrics(nextSong)
        }

        crossfadeJob = serviceScope.launch {
            try {
                val readyDeferred = CompletableDeferred<Boolean>()
                var triedFallback = false

                sec.addListener(object : Player.Listener {
                    override fun onPlaybackStateChanged(playbackState: Int) {
                        if (secondaryPlayer !== sec) return
                        if (playbackState == Player.STATE_READY && !readyDeferred.isCompleted) {
                            readyDeferred.complete(true)
                        } else if (playbackState == Player.STATE_ENDED && !isCrossfading) {
                            PlaybackManager.getInstance(applicationContext).playNextFromService(true)
                        }
                    }

                    override fun onPlayerError(error: PlaybackException) {
                        if (secondaryPlayer !== sec) return
                        Log.e("MusicService", "Failed to prepare secondary player", error)
                        if (!triedFallback && nextSong.path.isNotBlank() && File(nextSong.path).let { it.exists() && it.canRead() }) {
                            triedFallback = true
                            sec.setMediaItem(buildMediaItemForSong(nextSong, usePathFallback = true))
                            sec.prepare()
                            return
                        }
                        if (!readyDeferred.isCompleted) {
                            readyDeferred.complete(false)
                        }
                    }
                })

                sec.volume = 0f
                sec.setMediaItem(buildMediaItemForSong(nextSong))
                sec.prepare()

                val prepared = withTimeoutOrNull(8000L) { readyDeferred.await() } == true

                if (!prepared || !isCrossfading || !isActive) {
                    val shouldFallback = isCrossfading && !prepared
                    isCrossfading = false
                    playbackManager.isTransitioning = false
                    releaseSecondaryPlayer()
                    if (shouldFallback) {
                        playSong(nextSong)
                    }
                    return@launch
                }

                isSecondaryPrepared = true

                try {
                    val speed = playbackManager.playbackSpeed
                    val pitch = playbackManager.playbackPitch
                    if (speed != 1.0f || pitch != 1.0f) {
                        sec.playbackParameters = PlaybackParameters(speed, pitch)
                    }
                } catch (_: Throwable) {}

                sec.play()

                // Recalculate exact remaining time on current player after preparation completed
                val currentMp = exoPlayer
                val currentDur = currentMp?.duration?.takeIf { it != C.TIME_UNSET && it > 0L } ?: 0L
                val currentPos = currentMp?.currentPosition?.coerceAtLeast(0L) ?: 0L
                val actualFadeMs = if (currentMp != null && isPlayerPrepared && currentMp.isPlaying && currentDur > currentPos) {
                    (currentDur - currentPos).coerceIn(1000L, fadeDurationMs)
                } else {
                    fadeDurationMs
                }

                val targetInterval = 30L
                val steps = (actualFadeMs / targetInterval).toInt().coerceIn(15, 150)
                val interval = actualFadeMs / steps
                val targetVol = currentTargetVolume()

                for (i in 1..steps) {
                    if (!isCrossfading || !isActive) break

                    while (!PlaybackManager.getInstance(applicationContext).isPlaying && isCrossfading && isActive) {
                        delay(100)
                    }
                    if (!isCrossfading || !isActive) break

                    val progress = i.toFloat() / steps

                    // Smooth equal-power volume curves: fading out (1 - progress)^2, fading in progress^2
                    val volCurrent = (((1f - progress) * (1f - progress)) * targetVol).coerceIn(0f, 1f)
                    val volNext = ((progress * progress) * targetVol).coerceIn(0f, 1f)

                    if (isPlayerPrepared) exoPlayer?.volume = volCurrent
                    if (isSecondaryPrepared) secondaryPlayer?.volume = volNext
                    delay(interval)
                }

                if (!isCrossfading || !isActive) {
                    releaseSecondaryPlayer()
                    return@launch
                }

                val oldPlayer = exoPlayer
                exoPlayer = secondaryPlayer
                primaryRenderersFactory = secondaryRenderersFactory
                primaryTrackSelector = secondaryTrackSelector
                secondaryPlayer = null
                secondaryRenderersFactory = null
                secondaryTrackSelector = null
                isPlayerPrepared = isSecondaryPrepared
                isSecondaryPrepared = false

                // Sync balance from secondary to primary processor
                primaryBalanceProcessor.setBalance(playbackManager.balance)

                val newSessionId = exoPlayer?.audioSessionId?.takeIf { it != C.AUDIO_SESSION_ID_UNSET && it != 0 } ?: 0
                if (newSessionId != 0) {
                    setupAudioFx(newSessionId, false)
                    openExternalAudioEffectSession(newSessionId)
                    PlaybackManager.getInstance(applicationContext).startVisualizer()
                }
                exoPlayer?.let { promoted ->
                    attachPrimaryAnalyticsListener(promoted)
                    attachPrimaryPlayerListener(promoted)
                }

                exoPlayer?.volume = currentTargetVolume()
                applyBalance(playbackManager.balance)
                exoPlayer?.repeatMode = if (playbackManager.shouldLoopCurrentSong()) Player.REPEAT_MODE_ONE else Player.REPEAT_MODE_OFF

                try {
                    oldPlayer?.stop()
                    oldPlayer?.release()
                } catch (_: Exception) {}

                isCrossfading = false
                playbackManager.isTransitioning = false
                activeSong = nextSong
                triedPathFallbackForActiveSong = false
                PlaybackManager.getInstance(applicationContext).updateCurrentSongState(nextSong)
                syncGaplessNextTrack()

                val art = fetchAlbumArt(nextSong)
                updateMetadata(nextSong, art)
                updatePlaybackState()
                showNotification(nextSong, true, art)
            } catch (e: Throwable) {
                if (e is CancellationException) throw e
                Log.e("MusicService", "Crossfade failed: ${nextSong.title}", e)
                releaseSecondaryPlayer()
                if (isCrossfading) {
                    isCrossfading = false
                    playbackManager.isTransitioning = false
                    playSong(nextSong)
                }
            } finally {
                isCrossfading = false
                playbackManager.isTransitioning = false
                startCrossfadeMonitor()
            }
        }
    }

    private suspend fun fetchAlbumArt(song: Song): android.graphics.Bitmap? {
        val loader = this.imageLoader
        val artUri = if (song.coverUrl != null) {
            Uri.parse(song.coverUrl)
        } else if (song.albumArtUri != null) {
            song.albumArtUri
        } else if (song.albumId > 0) {
            ContentUris.withAppendedId(Uri.parse("content://media/external/audio/albumart"), song.albumId)
        } else {
            song.uri
        }
        val request = ImageRequest.Builder(this)
            .data(artUri)
            .size(1024, 1024)
            .allowHardware(false)
            .build()

        val result = loader.execute(request)
        var bitmap = (result as? SuccessResult)?.drawable?.let {
            val bmp = android.graphics.Bitmap.createBitmap(
                it.intrinsicWidth.coerceAtLeast(1),
                it.intrinsicHeight.coerceAtLeast(1),
                android.graphics.Bitmap.Config.ARGB_8888
            )
            val canvas = android.graphics.Canvas(bmp)
            it.setBounds(0, 0, canvas.width, canvas.height)
            it.draw(canvas)
            bmp
        }

        val scheme = song.uri.scheme?.lowercase()
        if (bitmap == null && scheme != "http" && scheme != "https" && scheme != "rtsp") {
            try {
                val retriever = MediaMetadataRetriever()
                if (song.uri.scheme == "file" && song.path.isNotBlank() && java.io.File(song.path).exists()) {
                    retriever.setDataSource(song.path)
                } else {
                    retriever.setDataSource(this, song.uri)
                }
                val pic = retriever.embeddedPicture
                retriever.release()
                if (pic != null) {
                    val boundsOpts = android.graphics.BitmapFactory.Options().apply {
                        inJustDecodeBounds = true
                    }
                    android.graphics.BitmapFactory.decodeByteArray(pic, 0, pic.size, boundsOpts)
                    var inSample = 1
                    while (boundsOpts.outWidth / (inSample * 2) >= 1024 && boundsOpts.outHeight / (inSample * 2) >= 1024) {
                        inSample *= 2
                    }
                    val decodeOpts = android.graphics.BitmapFactory.Options().apply {
                        inSampleSize = inSample
                    }
                    bitmap = android.graphics.BitmapFactory.decodeByteArray(pic, 0, pic.size, decodeOpts)
                }
            } catch (_: Exception) {}
        }

        return bitmap
    }

    fun pause() {
        autoResumeJob?.cancel()
        autoResumeJob = null
        nothingGlyphController?.onPlaybackPaused()
        pauseTimeoutJob?.cancel()
        // Persist playback state immediately when paused (do NOT wait for timeout)
        PlaybackManager.getInstance(applicationContext).savePlaybackState(wasPlaying = false)

        pauseTimeoutJob = serviceScope.launch {
            delay(PAUSE_TIMEOUT_MS)
            isNotificationDismissed = true
            abandonAudioFocus()
            releaseWakeLock()
            stopForeground(STOP_FOREGROUND_REMOVE)
            try {
                val notificationManager = getSystemService(NotificationManager::class.java)
                notificationManager?.cancel(1)
            } catch (_: Exception) {}
            stopSelf()
        }

        crossfadeJob?.cancel()
        crossfadeJob = null
        try {
            if (isPlayerPrepared) exoPlayer?.pause()
            if (isSecondaryPrepared) secondaryPlayer?.pause()
        } catch (e: Exception) {
            Log.e("MusicService", "Error pausing player", e)
        }
        releaseWakeLock()
        PlaybackManager.getInstance(applicationContext).updatePlayingState(false)
        PlaybackManager.getInstance(applicationContext).stopVisualizer()
        updatePlaybackState()
        stopWidgetUpdateTimer()
        updateWidget()
        serviceScope.launch {
            val song = currentSong() ?: return@launch
            val art = fetchAlbumArt(song)
            showNotification(song, false, art)
        }
    }

    fun resume() {
        if (!requestAudioFocus(force = true)) {
            if (resumeOnFocusGain) {
                Log.d("MusicService", "Audio focus delayed; playback will resume when granted")
            } else {
                Log.w("MusicService", "Audio focus request failed, cannot resume")
            }
            PlaybackManager.getInstance(applicationContext).updatePlayingState(false)
            return
        }
        resumeInternal()
    }

    private fun resumeInternal() {
        val pm = PlaybackManager.getInstance(applicationContext)
        if (pm.isQueueFinished) {
            pm.resume()
            return
        }
        isNotificationDismissed = false
        pauseTimeoutJob?.cancel()
        acquireWakeLock()

        if (exoPlayer == null) {
            if (pm.currentSong == null) {
                pm.restorePlaybackState()
            }
            val song = pm.currentSong ?: pm.playbackStateSaver.restore()?.savedSong
            if (song != null) {
                val savedPos = pm.playbackStateSaver.restore()?.playbackPositionMs ?: 0L
                restorePlayback(song, savedPos, andPlay = true)
                return
            } else {
                pm.updatePlayingState(false)
                updateWidget()
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf()
                return
            }
        }

        try {
            isDucked = false
            val vol = currentTargetVolume()
            exoPlayer?.volume = vol
            secondaryPlayer?.volume = vol

            exoPlayer?.play()
            secondaryPlayer?.play()
        } catch (e: Exception) {
            Log.e("MusicService", "Failed to start player on resume", e)
            pm.updatePlayingState(false)
            return
        }
        pm.updatePlayingState(true)
        pm.startVisualizer()
        updatePlaybackState()
        startWidgetUpdateTimer()
        updateWidget()
        serviceScope.launch {
            val song = currentSong() ?: return@launch
            val art = fetchAlbumArt(song)
            showNotification(song, true, art)
        }
    }

    fun hasPlayer(): Boolean = exoPlayer != null
    fun isPlaying(): Boolean = try {
        (isPlayerPrepared && exoPlayer?.isPlaying == true) || (isSecondaryPrepared && secondaryPlayer?.isPlaying == true)
    } catch (_: Throwable) { false }

    fun currentPosition(): Int = try {
        if (isPlayerPrepared) exoPlayer?.currentPosition?.coerceAtLeast(0L)?.toInt() ?: 0 else 0
    } catch (_: Throwable) { 0 }

    fun duration(): Int = try {
        if (isPlayerPrepared) {
            exoPlayer?.duration?.takeIf { it != C.TIME_UNSET && it > 0L }?.toInt() ?: 0
        } else 0
    } catch (_: Throwable) { 0 }

    fun getAudioSessionId(): Int = try {
        if (isPlayerPrepared) {
            exoPlayer?.audioSessionId?.takeIf { it != C.AUDIO_SESSION_ID_UNSET } ?: 0
        } else 0
    } catch (_: Throwable) { 0 }

    fun setLooping(looping: Boolean) {
        try {
            exoPlayer?.repeatMode = if (looping) Player.REPEAT_MODE_ONE else Player.REPEAT_MODE_OFF
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }

    fun setPlaybackParams(speed: Float, pitch: Float) {
        try {
            val params = PlaybackParameters(speed, pitch)
            exoPlayer?.playbackParameters = params
            secondaryPlayer?.playbackParameters = params
        } catch (e: Throwable) {
            e.printStackTrace()
        }
    }

    fun seekTo(pos: Int) {
        if (!isPlayerPrepared) return
        exoPlayer?.seekTo(pos.toLong().coerceAtLeast(0L))
        updatePlaybackState()
        updateWidget()
    }

    /** Seeks to position 0 without resuming playback. Called when queue ends naturally. */
    fun resetPlayerProgress() {
        isCrossfading = false
        PlaybackManager.getInstance(applicationContext).isTransitioning = false
        monitorJob?.cancel()

        try {
            exoPlayer?.seekTo(0L)
        } catch (_: Exception) {}
        try {
            exoPlayer?.pause()
        } catch (_: Exception) {}
        try {
            secondaryPlayer?.pause()
        } catch (_: Exception) {}

        PlaybackManager.getInstance(applicationContext).updatePlayingState(false)
        updatePlaybackState()
        stopWidgetUpdateTimer()
        updateWidget()

        isNotificationDismissed = false
        pauseTimeoutJob?.cancel()
        pauseTimeoutJob = serviceScope.launch {
            delay(PAUSE_TIMEOUT_MS)
            isNotificationDismissed = true
            stopForeground(STOP_FOREGROUND_REMOVE)
            try {
                val notificationManager = getSystemService(NotificationManager::class.java)
                notificationManager?.cancel(1)
            } catch (_: Exception) {}
            stopSelf()
        }

        serviceScope.launch {
            val song = currentSong() ?: return@launch
            val art = fetchAlbumArt(song)
            showNotification(song, false, art)
        }
    }

    fun restorePlayback(song: Song, positionMs: Long, andPlay: Boolean) {
        activeSong = song
        crossfadeJob?.cancel()
        crossfadeJob = null
        isCrossfading = false
        PlaybackManager.getInstance(applicationContext).isTransitioning = false
        monitorJob?.cancel()
        if (andPlay) {
            requestAudioFocus()
            acquireWakeLock()
            // Promote service to foreground immediately with the active song
            showNotification(song, true)
        }

        releasePrimaryPlayer()
        releaseSecondaryPlayer()
        triedPathFallbackForActiveSong = false
        pendingStartPlayOnReady = andPlay
        isPlayerPrepared = false

        val player = createExoPlayer(isSecondary = false)
        exoPlayer = player

        try {
            val pm = PlaybackManager.getInstance(applicationContext)
            player.repeatMode = if (pm.shouldLoopCurrentSong()) Player.REPEAT_MODE_ONE else Player.REPEAT_MODE_OFF
            player.volume = currentTargetVolume()
            player.playWhenReady = andPlay
            player.setMediaItem(buildMediaItemForSong(song), positionMs.coerceAtLeast(0L))
            player.prepare()
            syncGaplessNextTrack()
            startCrossfadeMonitor()
        } catch (e: Exception) {
            Log.e("MusicService", "Error configuring ExoPlayer in restorePlayback", e)
            releasePrimaryPlayer()
            if (andPlay) releaseWakeLock()
            PlaybackManager.getInstance(applicationContext).updatePlayingState(false)
        }
    }

    private fun extractLyrics(song: Song) {
        Log.d("MusicService", "Extracting lyrics for: ${song.title}")
        serviceScope.launch(Dispatchers.IO) {
            val playbackManager = PlaybackManager.getInstance(applicationContext)

            withContext(Dispatchers.Main) {
                playbackManager.updateLyrics(null)
            }

            // 0. Check custom lyrics saved by user
            val customLyrics = LyricsStorageManager.getInstance(applicationContext).getCustomLyrics(song)
            if (!customLyrics.isNullOrBlank()) {
                Log.d("MusicService", "Found custom user lyrics for: ${song.title}")
                withContext(Dispatchers.Main) {
                    playbackManager.updateLyrics(customLyrics)
                }
                return@launch
            }

            // 1. Try to find a .lrc file in the same directory, subdirectories or Music/Lyrics
            if (song.path.isBlank()) {
                return@launch
            }
            val songFile = File(song.path)
            val parentDir = songFile.parentFile
            val baseName = songFile.nameWithoutExtension
            val possibleLrcFiles = mutableListOf<File>()

            if (parentDir != null && parentDir.exists()) {
                possibleLrcFiles.add(File(parentDir, "$baseName.lrc"))
                possibleLrcFiles.add(File(parentDir, "$baseName.LRC"))
                val subLyrics1 = File(parentDir, "Lyrics")
                val subLyrics2 = File(parentDir, "lyrics")
                if (subLyrics1.isDirectory) {
                    possibleLrcFiles.add(File(subLyrics1, "$baseName.lrc"))
                    possibleLrcFiles.add(File(subLyrics1, "$baseName.LRC"))
                }
                if (subLyrics2.isDirectory) {
                    possibleLrcFiles.add(File(subLyrics2, "$baseName.lrc"))
                    possibleLrcFiles.add(File(subLyrics2, "$baseName.LRC"))
                }
            }

            try {
                val musicDir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MUSIC)
                val globalLyrics = File(musicDir, "Lyrics")
                if (globalLyrics.isDirectory) {
                    possibleLrcFiles.add(File(globalLyrics, "$baseName.lrc"))
                    possibleLrcFiles.add(File(globalLyrics, "$baseName.LRC"))
                }
            } catch (_: Exception) {}

            val lrcFile = possibleLrcFiles.firstOrNull { it.exists() && it.isFile }

            if (lrcFile != null) {
                try {
                    Log.d("MusicService", "Found .lrc file: ${lrcFile.absolutePath}")
                    val lrcContent = CharsetUtils.readText(lrcFile)
                    if (lrcContent.isNotBlank()) {
                        withContext(Dispatchers.Main) {
                            playbackManager.updateLyrics(lrcContent)
                        }
                        return@launch
                    }
                } catch (e: Throwable) {
                    e.printStackTrace()
                }
            }

            // 2. Try to extract embedded lyrics via Jaudiotagger (Best for FLAC/Vorbis/ID3)
            try {
                val f = File(song.path)
                val audioFile = org.jaudiotagger.audio.AudioFileIO.read(f)
                val tag = audioFile.tag
                if (tag != null) {
                    var embedded = tag.getFirst(org.jaudiotagger.tag.FieldKey.LYRICS)
                    if (embedded.isNullOrBlank()) {
                        embedded = tag.getFirst("USLT")
                    }
                    if (embedded.isNullOrBlank()) {
                        embedded = tag.getFirst("SYLT")
                    }

                    if (!embedded.isNullOrBlank()) {
                        Log.i("MusicService", "Jaudiotagger extraction success. Length: ${embedded.length}")
                        val sanitized = CharsetUtils.sanitizeText(embedded)
                        withContext(Dispatchers.Main) {
                            playbackManager.updateLyrics(sanitized)
                        }
                        return@launch
                    }
                }
            } catch (e: Throwable) {
                Log.e("MusicService", "Jaudiotagger failed: ${e.message}")
            }

            // 3. Fallback to MediaMetadataRetriever (Native)
            val retriever = MediaMetadataRetriever()
            try {
                retriever.setDataSource(applicationContext, song.uri)
                var embeddedLyrics = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    retriever.extractMetadata(13 /* MediaMetadataRetriever.METADATA_KEY_LYRIC */)
                } else null

                // FLAC/Vorbis Fallback: If still null, try reading the file header for "LYRICS=" or "UNSYNCEDLYRICS="
                Log.i("MusicService", "Extracted lyrics length from retriever: ${embeddedLyrics?.length ?: 0}")

                if (embeddedLyrics.isNullOrBlank()) {
                    Log.i("MusicService", "No lyrics in retriever, trying manual scan on ${song.path}")
                    embeddedLyrics = tryExtractManual(song.path)
                }

                Log.i("MusicService", "Final extracted lyrics length: ${embeddedLyrics?.length ?: 0}")
                if (embeddedLyrics != null) {
                    Log.i("MusicService", "Final lyrics snippet: ${embeddedLyrics.take(50)}...")
                }

                withContext(Dispatchers.Main) {
                    playbackManager.updateLyrics(embeddedLyrics)
                }
            } catch (e: Throwable) {
                e.printStackTrace()
            } finally {
                retriever.release()
            }
        }
    }

    private fun tryExtractManual(path: String): String? {
        try {
            val file = File(path)
            if (!file.exists()) return null

            // Read first 1MB. FLAC/MP3 metadata blocks are usually within this range.
            val bufferSize = 1024 * 1024
            val buffer = ByteArray(bufferSize.coerceAtMost(file.length().toInt()))
            file.inputStream().use { it.read(buffer) }

            val tags = listOf("UNSYNCEDLYRICS=", "LYRICS=", "USLT=", "unsyncedlyrics=", "lyrics=")
            for (tag in tags) {
                val tagBytes = tag.toByteArray(Charsets.UTF_8)
                val index = findBytes(buffer, tagBytes)
                if (index != -1) {
                    // Vorbis Comment Check: The 4 bytes before the tag name often store the length (Little Endian)
                    // Format: [Length (4 bytes)] [NAME=VALUE]
                    // Since 'index' points to 'NAME', the length field is at index-4
                    if (index >= 4) {
                        val len = (buffer[index - 4].toInt() and 0xFF) or
                                 ((buffer[index - 3].toInt() and 0xFF) shl 8) or
                                 ((buffer[index - 2].toInt() and 0xFF) shl 16) or
                                 ((buffer[index - 1].toInt() and 0xFF) shl 24)

                        // If length is plausible (e.g. 100 bytes to 128KB), use it
                        if (len in tagBytes.size..131072) {
                            val totalLength = len - tagBytes.size
                            if (index + tagBytes.size + totalLength <= buffer.size) {
                                val rawBytes = buffer.copyOfRange(index + tagBytes.size, index + tagBytes.size + totalLength)
                                val result = CharsetUtils.decodeBytes(rawBytes).trim()
                                Log.i("MusicService", "SUCCESS: Extracted via Vorbis length: ${result.length} chars")
                                return result
                            }
                        }
                    }

                    // Fallback to previous regex if Vorbis check fails
                    val start = index + tagBytes.size
                    val length = (65536).coerceAtMost(buffer.size - start)
                    val rawBytes = buffer.copyOfRange(start, start + length)
                    val raw = CharsetUtils.decodeBytes(rawBytes)
                    val nextTagPattern = Pattern.compile("[\\x00-\\x08\\x0B\\x0C\\x0E-\\x1F]|\\r?\\n[A-Z0-9_]{3,}=")
                    val matcher = nextTagPattern.matcher(raw)
                    val end = if (matcher.find()) matcher.start() else raw.length

                    val result = raw.substring(0, end).trim()
                    if (result.length > 5) return result
                }
            }
        } catch (e: Exception) {
            e.printStackTrace()
        }
        return null
    }

    private fun findBytes(haystack: ByteArray, needle: ByteArray): Int {
        if (needle.isEmpty()) return -1
        for (i in 0..haystack.size - needle.size) {
            var found = true
            for (j in needle.indices) {
                if (haystack[i + j] != needle[j]) {
                    found = false
                    break
                }
            }
            if (found) return i
        }
        return -1
    }

    private fun bitmapToSafeByteArray(bitmap: Bitmap?): ByteArray? {
        if (bitmap == null) return null
        return try {
            val maxDim = 1024
            val scaled = if (bitmap.width > maxDim || bitmap.height > maxDim) {
                val ratio = bitmap.width.toFloat() / bitmap.height.toFloat()
                val targetW = if (ratio >= 1f) maxDim else (maxDim * ratio).toInt().coerceAtLeast(1)
                val targetH = if (ratio >= 1f) (maxDim / ratio).toInt().coerceAtLeast(1) else maxDim
                Bitmap.createScaledBitmap(bitmap, targetW, targetH, true)
            } else {
                bitmap
            }

            // Adaptive compression: start at 88% quality, reduce quality if necessary to guarantee
            // staying within safe Binder parcel limits (< 256 KB)
            var quality = 88
            var bytes: ByteArray
            while (true) {
                val stream = java.io.ByteArrayOutputStream()
                scaled.compress(Bitmap.CompressFormat.JPEG, quality, stream)
                bytes = stream.toByteArray()
                if (bytes.size <= 256 * 1024 || quality <= 50) {
                    break
                }
                quality -= 8
            }

            if (bytes.size > 256 * 1024) {
                val fallbackDim = 720
                val fallbackBmp = Bitmap.createScaledBitmap(scaled, fallbackDim, fallbackDim, true)
                val stream = java.io.ByteArrayOutputStream()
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
        } catch (_: Exception) {
            null
        }
    }

    private fun updateMetadata(song: Song, art: android.graphics.Bitmap? = null) {
        ensureMediaSession()
        art?.let {
            musicPlayerAdapter?.currentArtworkData = bitmapToSafeByteArray(it)
        }
        musicPlayerAdapter?.notifyStateChanged()
        val customLayout = buildCustomLayout()
        mediaSession?.setCustomLayout(customLayout)
        mediaSession?.setMediaButtonPreferences(customLayout)
        broadcastMediaMetadata(song, isPlaying())
    }

    private fun updatePlaybackState() {
        ensureMediaSession()
        musicPlayerAdapter?.notifyStateChanged()
        val customLayout = buildCustomLayout()
        mediaSession?.setCustomLayout(customLayout)
        mediaSession?.setMediaButtonPreferences(customLayout)
        currentSong()?.let { broadcastMediaMetadata(it, isPlaying()) }
    }

    private fun broadcastMediaMetadata(song: Song?, isPlaying: Boolean) {
        if (song == null) return
        try {
            val dur = if (song.duration > 0) song.duration else duration().toLong().coerceAtLeast(0L)
            val pos = currentPosition().toLong().coerceAtLeast(0L)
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
                putExtra("package", packageName)
                putExtra("scrobbling_source", packageName)
            }
            sendBroadcast(metaIntent)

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
                putExtra("package", packageName)
                putExtra("scrobbling_source", packageName)
            }
            sendBroadcast(stateIntent)
        } catch (_: Exception) {}
    }

    fun currentSong(): Song? {
        return activeSong ?: PlaybackManager.getInstance(this).currentSong
    }

    private fun showNotification(song: Song, isPlaying: Boolean, art: android.graphics.Bitmap? = null, keepForeground: Boolean = false) {
        if (!isPlaying && !keepForeground && isNotificationDismissed) {
            return
        }
        ArtworkContentProvider.registerSong(song)

        if (art != null) {
            val maxNotificationDim = 1024
            val scaled = if (art.width > maxNotificationDim || art.height > maxNotificationDim) {
                val ratio = art.width.toFloat() / art.height.toFloat()
                val targetW = if (ratio >= 1f) maxNotificationDim else (maxNotificationDim * ratio).toInt().coerceAtLeast(1)
                val targetH = if (ratio >= 1f) (maxNotificationDim / ratio).toInt().coerceAtLeast(1) else maxNotificationDim
                try {
                    Bitmap.createScaledBitmap(art, targetW, targetH, true)
                } catch (_: Exception) {
                    art
                }
            } else {
                art
            }
            currentNotificationArt = scaled
            currentNotificationArtSongId = song.id
        }

        val effectiveArt = if (currentNotificationArtSongId == song.id) currentNotificationArt else art

        val newArtBytes = if (effectiveArt != null) bitmapToSafeByteArray(effectiveArt) else null
        if (musicPlayerAdapter?.currentArtworkData?.contentEquals(newArtBytes) != true) {
            musicPlayerAdapter?.currentArtworkData = newArtBytes
            musicPlayerAdapter?.notifyStateChanged()
        }

        val channelId = "music_playback_channel"
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                channelId, "Music Playback", NotificationManager.IMPORTANCE_LOW
            )
            getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
        }

        val intent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_NEW_TASK
        }
        val pendingIntent = PendingIntent.getActivity(
            this, 0, intent, PendingIntent.FLAG_IMMUTABLE
        )

        val playPauseAction = if (isPlaying) {
            NotificationCompat.Action(
                android.R.drawable.ic_media_pause, "Pause",
                getServicePendingIntent(ACTION_PAUSE)
            )
        } else {
            NotificationCompat.Action(
                android.R.drawable.ic_media_play, "Play",
                getServicePendingIntent(ACTION_PLAY)
            )
        }

        val pm = PlaybackManager.getInstance(this)
        val isShuffleOn = pm.isShuffle
        val isFav = song.isFavorite

        val shuffleAction = NotificationCompat.Action(
            if (isShuffleOn) R.drawable.ic_shuffle_on else R.drawable.ic_shuffle,
            "Shuffle",
            getServicePendingIntent(ACTION_SHUFFLE)
        )

        val favoriteAction = NotificationCompat.Action(
            if (isFav) R.drawable.ic_favorite else R.drawable.ic_favorite_border,
            "Favorite",
            getServicePendingIntent(ACTION_FAVORITE)
        )

        val builder = NotificationCompat.Builder(this, channelId)
            .setSmallIcon(R.drawable.ic_notification)
            .setLargeIcon(effectiveArt)
            .setContentTitle(song.title)
            .setContentText(song.artist)
            .setOngoing(isPlaying || keepForeground)
            .setContentIntent(pendingIntent)
            .setDeleteIntent(getServicePendingIntent(ACTION_DISMISS))
            .setSilent(true)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .addAction(android.R.drawable.ic_media_previous, "Previous", getServicePendingIntent(ACTION_PREVIOUS))
            .addAction(playPauseAction)
            .addAction(android.R.drawable.ic_media_next, "Next", getServicePendingIntent(ACTION_NEXT))
            .addAction(shuffleAction)
            .addAction(favoriteAction)

        ensureMediaSession()
        mediaSession?.let { session ->
            builder.setStyle(
                MediaStyleNotificationHelper.MediaStyle(session)
                    .setShowActionsInCompactView(0, 1, 2)
            )
        }

        val notification = builder.build()

        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                startForeground(1, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK)
            } else {
                startForeground(1, notification)
            }
        } catch (e: Exception) {
            Log.w("MusicService", "startForeground failed: ${e.message}")
            val notificationManager = getSystemService(NotificationManager::class.java)
            notificationManager.notify(1, notification)
        }
    }

    private fun getServicePendingIntent(action: String): PendingIntent {
        val intent = Intent(this, MusicService::class.java).apply {
            this.action = action
        }
        val useForegroundService = action != ACTION_DISMISS && Build.VERSION.SDK_INT >= Build.VERSION_CODES.O
        return if (useForegroundService) {
            PendingIntent.getForegroundService(
                this,
                action.hashCode(),
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
        } else {
            PendingIntent.getService(
                this,
                action.hashCode(),
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
        }
    }

    override fun onDestroy() {
        activeSong = null
        becomingNoisyReceiver?.let { runCatching { unregisterReceiver(it) } }
        carModeReceiver?.let { runCatching { unregisterReceiver(it) } }
        carModeReceiver = null
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            audioDeviceCallback?.let { runCatching { audioManager.unregisterAudioDeviceCallback(it) } }
        }
        audioDeviceCallback = null
        autoResumeJob?.cancel()
        autoResumeJob = null
        bluetoothAudioInspector?.release()
        bluetoothAudioInspector = null
        nothingGlyphController?.release()
        nothingGlyphController = null
        effectTransitionJob?.cancel()
        spatialRampJob?.cancel()
        pauseTimeoutJob?.cancel()
        try {
            PlaybackManager.getInstance(applicationContext).savePlaybackState(wasPlaying = false)
            exoPlayer?.volume = 0f
            secondaryPlayer?.volume = 0f
            exoPlayer?.stop()
            secondaryPlayer?.stop()
        } catch (_: Exception) {}
        try {
            equalizer?.release()
            bassBoost?.release()
            virtualizer?.release()
            loudnessEffect?.releaseAll()
            reverbEffect?.releaseAll()
            dynamicsEffect?.releaseAll()
            secondaryEqualizer?.release()
            secondaryBassBoost?.release()
            secondaryVirtualizer?.release()
        } catch (t: Throwable) {
            t.printStackTrace()
        }
        releasePrimaryPlayer()
        releaseSecondaryPlayer()
        mediaSession?.let {
            try {
                removeSession(it)
            } catch (_: Exception) {}
            it.release()
        }
        mediaSession = null
        musicPlayerAdapter?.release()
        musicPlayerAdapter = null
        serviceScope.cancel()
        abandonAudioFocus()
        releaseWakeLock()
        wakeLock = null
        try {
            val notificationManager = getSystemService(NotificationManager::class.java)
            notificationManager?.cancel(1)
        } catch (_: Exception) {}
        super.onDestroy()
    }

    /**
     * Safely executes an effect modification (such as disabling an effect)
     * with a micro-fade (ramp-down -> action -> buffer settle -> ramp-up).
     * This eliminates DC offset bursts, filter transient pops, and residual buffer clicks
     * that occur when detaching or disabling DSP effects in direct hardware / AAudio exclusive mode.
     */
    internal fun executeEffectTransition(isDisabling: Boolean, action: () -> Unit) {
        if (!isPlaying() || isCrossfading) {
            // If not actively playing audio to the DAC or already in a crossfade volume ramp,
            // execute immediately without interfering with volume.
            action()
            return
        }

        if (!isDisabling) {
            // Enabling an effect is smooth as internal filter states start from zero
            action()
            return
        }

        effectTransitionJob?.cancel()
        effectTransitionJob = serviceScope.launch {
            val baseVol = currentTargetVolume()
            try {
                // Micro fade-out: smoothly attenuate to 0 over ~18ms (3 steps x 6ms)
                val steps = 3
                val stepDelay = 6L
                for (step in (steps - 1) downTo 0) {
                    val scale = step.toFloat() / steps
                    exoPlayer?.volume = baseVol * scale
                    secondaryPlayer?.volume = baseVol * scale
                    delay(stepDelay)
                }
                exoPlayer?.volume = 0f
                secondaryPlayer?.volume = 0f

                // Perform the DSP teardown / disable while DAC output is completely muted
                action()

                // Settle window (15ms) to allow hardware DMA / AAudio ringbuffers to clear
                delay(15L)

                // Micro fade-in: smoothly ramp back up to target volume over ~18ms
                for (step in 1..steps) {
                    val scale = step.toFloat() / steps
                    val curVol = currentTargetVolume()
                    exoPlayer?.volume = curVol * scale
                    secondaryPlayer?.volume = curVol * scale
                    delay(stepDelay)
                }
            } finally {
                if (!isCrossfading) {
                    val curVol = currentTargetVolume()
                    exoPlayer?.volume = curVol
                    secondaryPlayer?.volume = curVol
                }
            }
        }
    }

    fun setEqEnabled(enabled: Boolean) {
        if (!enabled) {
            executeEffectTransition(true) {
                equalizer?.enabled = false
                secondaryEqualizer?.enabled = false
            }
        } else {
            effectTransitionJob?.cancel()
            val sessionId = getAudioSessionId()
            if (equalizer == null && sessionId != 0) {
                initEqualizer(sessionId, false, true)
            } else {
                equalizer?.enabled = true
            }
            secondaryEqualizer?.enabled = true
        }
    }

    fun setEqBandLevel(band: Short, level: Short) {
        try {
            ensureEqualizerForUi()?.setBandLevel(band, level)
            secondaryEqualizer?.setBandLevel(band, level)
        } catch (e: Exception) { e.printStackTrace() }
    }

    fun useEqPreset(presetIndex: Short) {
        try {
            ensureEqualizerForUi()?.usePreset(presetIndex)
            secondaryEqualizer?.usePreset(presetIndex)
        } catch (e: Exception) { e.printStackTrace() }
    }

    fun setBassBoostEnabled(enabled: Boolean, onBeforeDisable: (() -> Unit)? = null) {
        if (!enabled) {
            executeEffectTransition(true) {
                onBeforeDisable?.invoke()
                bassBoost?.enabled = false
                secondaryBassBoost?.enabled = false
            }
        } else {
            effectTransitionJob?.cancel()
            val sessionId = getAudioSessionId()
            if (bassBoost == null && sessionId != 0) {
                initBassBoost(sessionId, false, true)
            } else {
                bassBoost?.enabled = true
                if (bassBoost?.strengthSupported == true) {
                    bassBoost?.setStrength(settingsManager.bassBoostLevel.toShort())
                }
            }
            secondaryBassBoost?.enabled = true
            if (secondaryBassBoost?.strengthSupported == true) {
                secondaryBassBoost?.setStrength(settingsManager.bassBoostLevel.toShort())
            }
        }
    }

    fun setBassBoostStrength(strength: Short) {
        if (bassBoost?.strengthSupported == true) {
            bassBoost?.setStrength(strength)
        }
        if (secondaryBassBoost?.strengthSupported == true) {
            secondaryBassBoost?.setStrength(strength)
        }
    }

    fun setReverbPreset(preset: Int) {
        if (preset != 0 && !settingsManager.isSpatialAudioEnabled) {
            setSpatialAudioEnabled(true)
        }
        if (preset == 0) {
            executeEffectTransition(true) {
                reverbEffect?.setPreset(0)
            }
        } else {
            effectTransitionJob?.cancel()
            val sessionId = getAudioSessionId()
            if (reverbEffect == null && sessionId != 0) {
                reverbEffect = ReverbEffect().apply {
                    setup(sessionId, false, preset)
                }
            } else {
                reverbEffect?.setPreset(preset)
            }
        }
    }

    fun setDynamicsPreset(preset: Int) {
        if (preset == 0) {
            executeEffectTransition(true) {
                dynamicsEffect?.setPreset(0)
            }
        } else {
            effectTransitionJob?.cancel()
            val sessionId = getAudioSessionId()
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                if (dynamicsEffect == null && sessionId != 0) {
                    dynamicsEffect = DynamicsEffect().apply {
                        setup(sessionId, false, preset)
                    }
                } else {
                    dynamicsEffect?.setPreset(preset)
                }
            }
        }
    }

    fun applyBalance(balance: Float) {
        val bypassChanged = primaryBalanceProcessor.setBalance(balance)
        secondaryBalanceProcessor.setBalance(balance)
        val vol = currentTargetVolume()
        exoPlayer?.volume = vol
        secondaryPlayer?.volume = vol
        if (bypassChanged && isPlayerPrepared) {
            reconfigureAudioEngine()
        }
    }

    fun setLoudnessEnabled(enabled: Boolean, onBeforeDisable: (() -> Unit)? = null) {
        if (!enabled) {
            executeEffectTransition(true) {
                onBeforeDisable?.invoke()
                loudnessEffect?.setEnabled(false)
            }
        } else {
            effectTransitionJob?.cancel()
            val sessionId = getAudioSessionId()
            if (loudnessEffect == null && sessionId != 0) {
                loudnessEffect = LoudnessEffect().apply {
                    setup(sessionId, false, true, settingsManager.loudnessGain)
                }
            } else {
                loudnessEffect?.setEnabled(true)
            }
        }
    }

    fun setLoudnessGain(gain: Int) {
        loudnessEffect?.setTargetGain(gain)
    }

    fun setSpatialAudioEnabled(enabled: Boolean) {
        val attrs = buildMedia3AudioAttributes(spatialEnabled = enabled)
        runCatching {
            exoPlayer?.setAudioAttributes(attrs, false)
            secondaryPlayer?.setAudioAttributes(attrs, false)
        }
        spatialRampJob?.cancel()
        spatialRampJob = serviceScope.launch {
            if (!enabled) {
                // When disabling spatial audio, Reverb must also be turned off immediately
                // inside executeEffectTransition to avoid DSP feedback loop / loud pops on Android 11 / MIUI 12.5 HALs.
                settingsManager.reverbPreset = 0
                executeEffectTransition(true) {
                    reverbEffect?.setPreset(0)
                    if (virtualizer?.strengthSupported == true) {
                        virtualizer?.setStrength(0.toShort())
                    }
                    if (secondaryVirtualizer?.strengthSupported == true) {
                        secondaryVirtualizer?.setStrength(0.toShort())
                    }
                    virtualizer?.enabled = false
                    secondaryVirtualizer?.enabled = false
                }
                currentSpatialStrength = 0.toShort()
            } else {
                val sessionId = getAudioSessionId()
                if (virtualizer == null && sessionId != 0) {
                    initVirtualizer(sessionId, false, true)
                }
                val target = 800.toShort()
                val start = currentSpatialStrength
                val steps = 15

                virtualizer?.enabled = true
                secondaryVirtualizer?.enabled = true

                for (i in 0..steps) {
                    val progress = i.toFloat() / steps
                    val eased = 1f - (1f - progress) * (1f - progress)
                    val value = (start + (target - start) * eased)
                        .toInt().coerceIn(0, 1000).toShort()
                    if (virtualizer?.strengthSupported == true) {
                        virtualizer?.setStrength(value)
                    }
                    if (secondaryVirtualizer?.strengthSupported == true) {
                        secondaryVirtualizer?.setStrength(value)
                    }
                    delay(10)
                }

                currentSpatialStrength = target
            }
        }
    }

    private fun startWidgetUpdateTimer() {
        widgetUpdateJob?.cancel()
        val powerManager = getSystemService(POWER_SERVICE) as android.os.PowerManager
        widgetUpdateJob = serviceScope.launch {
            while (isActive) {
                if (isPlaying() && powerManager.isInteractive) {
                    updateWidget()
                }
                delay(1000)
            }
        }
    }

    private fun stopWidgetUpdateTimer() {
        widgetUpdateJob?.cancel()
    }

    private fun updateWidget() {
        val pm = PlaybackManager.getInstance(applicationContext)
        if (pm.currentSong == null && !pm.stateRestored) {
            pm.restorePlaybackState()
        }
        val song = currentSong()
        val isPlaying = isPlaying()

        serviceScope.launch {
            val appWidgetManager = AppWidgetManager.getInstance(applicationContext)
            val componentName = ComponentName(applicationContext, MusicWidgetProvider::class.java)
            val appWidgetIds = appWidgetManager.getAppWidgetIds(componentName)

            if (appWidgetIds.isEmpty()) return@launch

            // Fetch and process art only if song changed or cache is missing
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
                            applicationContext,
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
                val layoutResId = MusicWidgetProvider.getWidgetLayoutResId(applicationContext, options)
                val views = RemoteViews(packageName, layoutResId)
                MusicWidgetProvider.applyWidgetStyling(applicationContext, views, settingsManager)
                MusicWidgetProvider.applyWidgetResponsiveLayout(applicationContext, views, options)

                if (song != null) {
                    views.setTextViewText(R.id.widget_title, song.title)
                    views.setTextViewText(R.id.widget_artist, song.artist)

                    views.setImageViewResource(R.id.widget_play_pause,
                        if (isPlaying) R.drawable.ic_widget_pause else R.drawable.ic_widget_play)

                    // Audio Output
                    views.setImageViewResource(R.id.widget_output_icon, getOutputIconRes())
                    views.setTextViewText(R.id.widget_output_text, getOutputName())

                    if (cachedRoundedArt != null) {
                        views.setImageViewBitmap(R.id.widget_cover, cachedRoundedArt)
                    } else {
                        views.setImageViewResource(R.id.widget_cover, R.drawable.ic_music_placeholder)
                    }

                    if (settingsManager.widgetUseSolidBackground) {
                        val isNight = (resources.configuration.uiMode and android.content.res.Configuration.UI_MODE_NIGHT_MASK) == android.content.res.Configuration.UI_MODE_NIGHT_YES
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
                    views.setTextViewText(R.id.widget_title, getString(R.string.no_song_playing))
                    views.setTextViewText(R.id.widget_artist, "")

                    views.setImageViewResource(R.id.widget_cover, R.drawable.ic_music_placeholder)
                    if (settingsManager.widgetUseSolidBackground) {
                        val isNight = (resources.configuration.uiMode and android.content.res.Configuration.UI_MODE_NIGHT_MASK) == android.content.res.Configuration.UI_MODE_NIGHT_YES
                        val solidColor = if (isNight) 0xFF000000.toInt() else 0xFFFFFFFF.toInt()
                        views.setImageViewBitmap(R.id.widget_blur_bg, MusicWidgetProvider.getSolidColorBitmap(solidColor))
                        views.setViewVisibility(R.id.widget_blur_bg, View.VISIBLE)
                    } else {
                        views.setViewVisibility(R.id.widget_blur_bg, View.GONE)
                    }
                }

                // Button Intents
                views.setOnClickPendingIntent(R.id.widget_play_pause, getWidgetServicePendingIntent(if (isPlaying) ACTION_PAUSE else ACTION_PLAY))
                views.setOnClickPendingIntent(R.id.widget_prev, getWidgetServicePendingIntent(ACTION_PREVIOUS))
                views.setOnClickPendingIntent(R.id.widget_next, getWidgetServicePendingIntent(ACTION_NEXT))

                // Open App
                val intent = Intent(applicationContext, MainActivity::class.java).apply {
                    flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_NEW_TASK
                }
                val pendingIntent = PendingIntent.getActivity(applicationContext, 0, intent, PendingIntent.FLAG_IMMUTABLE)
                views.setOnClickPendingIntent(R.id.widget_root, pendingIntent)

                appWidgetManager.updateAppWidget(appWidgetId, views)
            }
        }
    }

    private fun getWidgetServicePendingIntent(action: String): PendingIntent {
        return MusicWidgetProvider.getServicePendingIntent(this, action)
    }

    private fun getOutputIconRes(): Int {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            val devices = audioManager.getDevices(AudioManager.GET_DEVICES_OUTPUTS)
            for (device in devices) {
                when (device.type) {
                    AudioDeviceInfo.TYPE_BLUETOOTH_A2DP, AudioDeviceInfo.TYPE_BLUETOOTH_SCO -> return R.drawable.ic_bluetooth
                    AudioDeviceInfo.TYPE_WIRED_HEADPHONES, AudioDeviceInfo.TYPE_WIRED_HEADSET, AudioDeviceInfo.TYPE_USB_HEADSET -> return R.drawable.ic_headphones
                }
            }
        }
        return R.drawable.ic_speaker
    }

    private fun getOutputName(): String {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            val devices = audioManager.getDevices(AudioManager.GET_DEVICES_OUTPUTS)
            for (device in devices) {
                when (device.type) {
                    AudioDeviceInfo.TYPE_BLUETOOTH_A2DP, AudioDeviceInfo.TYPE_BLUETOOTH_SCO -> return getString(R.string.output_bluetooth)
                    AudioDeviceInfo.TYPE_WIRED_HEADPHONES, AudioDeviceInfo.TYPE_WIRED_HEADSET, AudioDeviceInfo.TYPE_USB_HEADSET -> return getString(R.string.output_headphones)
                }
            }
        }
        return getString(R.string.output_speaker)
    }
}