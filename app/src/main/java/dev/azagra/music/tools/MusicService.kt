@file:OptIn(androidx.media3.common.util.UnstableApi::class)
package dev.azagra.music.tools
import androidx.core.graphics.createBitmap
import androidx.core.net.toUri

import dev.azagra.music.library.CharsetUtils
import dev.azagra.music.library.LibraryCache
import dev.azagra.music.library.LyricsStorageManager
import dev.azagra.music.playback.MusicAudioPlayerAdapter
import dev.azagra.music.library.MusicProvider
import dev.azagra.music.library.normalizeForSearch
import dev.azagra.music.core.PowerPolicy
import dev.azagra.music.core.ScrobbleTimeTracker
import dev.azagra.music.core.runSafeUnit
import dev.azagra.music.playback.AndroidAutoBrowseDelegate
import dev.azagra.music.playback.AudioRoutingController
import dev.azagra.music.playback.PlaybackNotificationController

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
import dev.azagra.music.data.MusicDatabase
import dev.azagra.music.audio.AdaptiveLoadControlFactory
import dev.azagra.music.audio.AudioAnalysisManager
import dev.azagra.music.audio.BalanceAudioProcessor
import dev.azagra.music.audio.BluetoothAudioInspector
import dev.azagra.music.audio.DirectOutputAudioSink
import dev.azagra.music.audio.HiResDspAudioProcessor
import dev.azagra.music.audio.MusicRenderersFactory
import dev.azagra.music.audio.OffloadDecision
import dev.azagra.music.audio.OffloadPolicy
import dev.azagra.music.audio.OutputDepthPolicy
import dev.azagra.music.audio.OutputRoute
import dev.azagra.music.audio.ParametricEqPresets
import dev.azagra.music.audio.ReplayGainCalculator
import dev.azagra.music.audio.ReplayGainMode
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import coil3.imageLoader
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import coil3.request.allowHardware
import coil3.toBitmap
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
    private var analysisTrackListener: ((String, dev.azagra.music.data.AudioAnalysis) -> Unit)? = null
    private var bluetoothAudioInspector: BluetoothAudioInspector? = null
    private var nothingGlyphController: NothingGlyphController? = null
    private var audioDeviceCallback: AudioDeviceCallback? = null
    private val connectedCarControllers = java.util.concurrent.ConcurrentHashMap.newKeySet<String>()
    private var carModeReceiver: BroadcastReceiver? = null
    private var configChangedReceiver: BroadcastReceiver? = null
    @Volatile private var lastCarModeActive: Boolean = false
    @Volatile private var lastAppliedPreferredDeviceId: Int = Int.MIN_VALUE
    @Volatile private var lastAppliedDirectOutputEnabled: Boolean? = null
    @Volatile private var lastAppliedOffloadEnabled: Boolean? = null
    @Volatile private var lastAppliedCustomLayoutKey: Pair<Boolean, Boolean>? = null
    @Volatile private var lastPublishedAaBadgeKey: Pair<Long, String?>? = null
    private var autoResumeJob: Job? = null

    @Volatile private var currentInputFormat: Format? = null
    @Volatile private var currentAudioTrackConfig: AudioSink.AudioTrackConfig? = null
    @Volatile private var currentAudioDeviceInfo: AudioDeviceInfo? = null
    @Volatile private var currentDirectOutputActive: Boolean = false
    @Volatile private var lastEngineFloatEnabled: Boolean = false
    @Volatile private var lastEngineDirectEnabled: Boolean = false
    @Volatile private var triedPathFallbackForActiveSong: Boolean = false
    @Volatile private var triedSinkResetForActiveSong: Boolean = false
    @Volatile private var consecutivePlaybackErrors: Int = 0
    @Volatile private var pendingStartPlayOnReady: Boolean = true
    @Volatile private var sleepFadeScale: Float = 1.0f
    private var lastStartedScrobbleSongId: Long? = null
    private var lastSubmittedScrobbleSongId: Long? = null
    private var currentTrackStartedAtSec: Long = 0L
    private var currentTrackAccumulatedPlayMs: Long = 0L
    private var isCrossfading = false
    private var crossfadeJob: Job? = null
    @Volatile private var isPlayerPrepared = false
    @Volatile private var isSecondaryPrepared = false
    @Volatile private var primaryAudioSessionId: Int = C.AUDIO_SESSION_ID_UNSET
    @Volatile private var failedEqualizerSessionId: Int = C.AUDIO_SESSION_ID_UNSET
    @Volatile private var useSoftwareGraphicEqFallback: Boolean = false
    private val softwareGraphicEqBandsMb = ShortArray(5)
    private var mediaSession: MediaLibrarySession? = null
    private val binder = MusicBinder()
    private val serviceExceptionHandler = CoroutineExceptionHandler { _, throwable ->
        Log.e("MusicService", "Uncaught coroutine error in serviceScope", throwable)
    }
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate + serviceExceptionHandler)

    private val audioRoutingController: AudioRoutingController by lazy {
        AudioRoutingController(
            context = applicationContext,
            getAudioManager = { audioManager },
            connectedCarControllers = connectedCarControllers,
        )
    }

    internal var equalizer: Equalizer? = null
    internal var bassBoost: BassBoost? = null
    internal var virtualizer: Virtualizer? = null

    internal var loudnessEffect: LoudnessEffect? = null
    internal var reverbEffect: ReverbEffect? = null
    internal var dynamicsEffect: DynamicsEffect? = null

    private var secondaryEqualizer: Equalizer? = null
    private var secondaryBassBoost: BassBoost? = null
    private var secondaryVirtualizer: Virtualizer? = null

    private var effectTransitionJob: Job? = null
    private var spatialRampJob: Job? = null
    private var currentSpatialStrength: Short = 0

    private lateinit var settingsManager: SettingsManager
    private lateinit var audioManager: AudioManager
    private var audioFocusRequest: AudioFocusRequest? = null
    private var hasAudioFocus = false
    private var resumeOnFocusGain = false
    internal var wasPlayingBeforeLoss = false
    private var isDucked = false

    private val playbackAudioAttributes: AudioAttributes by lazy {
        AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_MEDIA)
            .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
            .build()
    }

    private fun buildMedia3AudioAttributes(
        spatialEnabled: Boolean = ::settingsManager.isInitialized && settingsManager.isSpatialAudioEnabled,
    ): Media3AudioAttributes = audioRoutingController.buildMedia3AudioAttributes(spatialEnabled)

    private fun buildOffloadPreferences(
        directOutputEnabled: Boolean,
        offloadEnabled: Boolean,
    ): TrackSelectionParameters.AudioOffloadPreferences =
        audioRoutingController.buildOffloadPreferences(directOutputEnabled, offloadEnabled)

    private fun publishOutputConfiguration() {
        val intentional16Bit = primaryHiResDspProcessor.currentDecision().mode == dev.azagra.music.audio.OutputDepthMode.PCM_16_TPDF
        audioRoutingController.publishOutputConfiguration(
            format = currentInputFormat,
            trackConfig = currentAudioTrackConfig,
            deviceInfo = currentAudioDeviceInfo,
            directOutputActive = currentDirectOutputActive,
            sourceBitDepthHint = activeSong?.bitDepth,
            pcmFloatModeEnabled = ::settingsManager.isInitialized && effectiveFloatOutputEnabled(),
            intentional16BitQuantization = intentional16Bit,
        )
        if (isAndroidAutoConnected()) {
            val song = activeSong
            if (song != null && ::settingsManager.isInitialized) {
                val pm = PlaybackManager.getInstance(applicationContext)
                val badge = resolveAndroidAutoQualityBadge(
                    song = song,
                    settings = settingsManager,
                    outputConfig = pm.outputConfiguration,
                    detailed = true,
                )
                val badgeKey = song.id to badge
                if (badgeKey != lastPublishedAaBadgeKey) {
                    lastPublishedAaBadgeKey = badgeKey
                    musicPlayerAdapter?.notifyStateChanged()
                }
            }
        } else {
            lastPublishedAaBadgeKey = null
        }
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

    private fun openExternalAudioEffectSession(sessionId: Int) =
        audioRoutingController.openExternalAudioEffectSession(sessionId)

    private fun closeExternalAudioEffectSession() =
        audioRoutingController.closeExternalAudioEffectSession()

    private fun findAudioDeviceById(deviceId: Int): AudioDeviceInfo? =
        audioRoutingController.findAudioDeviceById(deviceId)

    private fun isCarUiMode(): Boolean = audioRoutingController.isCarUiMode()

    fun isAndroidAutoConnected(): Boolean = audioRoutingController.isCarUiMode()

    private fun loadSoftwareGraphicEqBandsFromSettings() {
        val stored = settingsManager.eqBandLevels.split(",").mapNotNull { it.toShortOrNull() }
        for (i in 0 until 5) {
            softwareGraphicEqBandsMb[i] = stored.getOrElse(i) { 0.toShort() }
        }
    }

    private fun resolveWakeModeForSong(song: Song?): Int {
        val scheme = song?.uri?.scheme?.lowercase()
        return if (scheme == "http" || scheme == "https" || scheme == "rtsp") {
            C.WAKE_MODE_NETWORK
        } else {
            C.WAKE_MODE_LOCAL
        }
    }

    private fun resolveCurrentOutputRoute(isCar: Boolean = isCarUiMode()): OutputRoute {
        val route = when {
            isCar -> OutputRoute.CAR_ANDROID_AUTO
            else -> {
                val deviceType = currentAudioDeviceInfo?.type
                val isUsbDevice = deviceType == AudioDeviceInfo.TYPE_USB_DEVICE ||
                    deviceType == AudioDeviceInfo.TYPE_USB_HEADSET ||
                    deviceType == AudioDeviceInfo.TYPE_USB_ACCESSORY
                if (currentDirectOutputActive || (effectiveDirectOutputEnabled() && isUsbDevice)) {
                    OutputRoute.DIRECT_USB
                } else {
                    val isBtDevice = deviceType == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP ||
                        deviceType == AudioDeviceInfo.TYPE_BLE_HEADSET ||
                        deviceType == AudioDeviceInfo.TYPE_BLE_SPEAKER ||
                        (deviceType == null && bluetoothAudioInspector?.codecInfo?.value != null)
                    if (isBtDevice) OutputRoute.BLUETOOTH else OutputRoute.SPEAKER_OR_WIRED
                }
            }
        }
        PowerPolicy.setOutputRoute(route)
        return route
    }

    private fun updateProcessorTrackContext(
        processor: HiResDspAudioProcessor,
        song: Song?,
        hasPeakInfo: Boolean = false,
    ): Boolean {
        if (song == null) return false
        val ext = song.path.substringAfterLast('.', "").ifBlank { null }
        return processor.updateTrackContext(
            sourceBitDepth = song.bitDepth,
            isLossySource = OutputDepthPolicy.isLossyFormat(song.format, ext),
            hasPeakInfo = hasPeakInfo,
        )
    }

    private fun applyReplayGainForSong(
        processor: HiResDspAudioProcessor,
        song: Song?,
        allowRamp: Boolean,
        enqueueIfMissing: Boolean = true,
    ) {
        val mode = ReplayGainMode.fromId(settingsManager.replayGainMode)
        if (song == null || mode == ReplayGainMode.OFF) {
            val changed = processor.updateReplayGainDb(0.0, rampMs = if (allowRamp) 15.0 else 5.0)
            if (changed && processor === primaryHiResDspProcessor && isPlayerPrepared && !isCrossfading) {
                reconfigureAudioEngine()
            }
            return
        }
        serviceScope.launch {
            val manager = AudioAnalysisManager.getInstance(applicationContext)
            val analysis = manager.getValidAnalysis(song)
            if (analysis?.loudnessLufs == null) {
                val changed = processor.updateReplayGainDb(0.0, rampMs = if (allowRamp) 15.0 else 5.0)
                if (changed && processor === primaryHiResDspProcessor && isPlayerPrepared && !isCrossfading) {
                    reconfigureAudioEngine()
                }
                if (enqueueIfMissing) {
                    val pm = PlaybackManager.getInstance(applicationContext)
                    val upcoming = pm.getNextSong()?.let(::listOf).orEmpty()
                    manager.enqueuePriority(song, upcoming)
                }
                return@launch
            }
            val (albumLufs, albumPeak) = if (mode == ReplayGainMode.ALBUM) {
                manager.getAlbumLoudness(song)
            } else {
                analysis.albumLoudnessLufs to analysis.albumTruePeakDbtp
            }
            val gainDb = ReplayGainCalculator.computeGainDb(
                mode = mode,
                targetLufs = settingsManager.replayGainTargetLufs.toDouble(),
                preventClipping = settingsManager.replayGainPreventClipping,
                trackLoudnessLufs = analysis.loudnessLufs,
                trackTruePeakDbtp = analysis.truePeakDbtp,
                albumLoudnessLufs = albumLufs,
                albumTruePeakDbtp = albumPeak,
            )
            // Ensure this song is still active on the target processor before applying
            if (processor === primaryHiResDspProcessor && activeSong?.id != song.id) return@launch
            val trackChanged = updateProcessorTrackContext(
                processor = processor,
                song = song,
                hasPeakInfo = analysis.truePeakDbtp != null,
            )
            val gainChanged = processor.updateReplayGainDb(gainDb, rampMs = if (allowRamp) 15.0 else 5.0)
            if ((trackChanged || gainChanged) && processor === primaryHiResDspProcessor && isPlayerPrepared && !isCrossfading) {
                reconfigureAudioEngine()
            }
        }
    }

    private var routeReconfigureJob: Job? = null

    private fun syncOutputRouteContextAndReconfigureIfNeeded(isCar: Boolean = isCarUiMode()) {
        val route = resolveCurrentOutputRoute(isCar)
        val btCodec = bluetoothAudioInspector?.codecInfo?.value
        val changedPrimary = primaryHiResDspProcessor.updateRouteContext(
            route = route,
            bluetoothBitsPerSample = btCodec?.bitsPerSample,
            bluetoothCodecName = btCodec?.codecName,
        )
        secondaryHiResDspProcessor.updateRouteContext(
            route = route,
            bluetoothBitsPerSample = btCodec?.bitsPerSample,
            bluetoothCodecName = btCodec?.codecName,
        )
        if (changedPrimary && isPlayerPrepared && !isCrossfading) {
            // Debounce (~800 ms) so rapid AudioDeviceInfo + BluetoothCodecInfo arrivals
            // coalesce into a single engine reconfigure instead of tearing down ExoPlayer twice.
            routeReconfigureJob?.cancel()
            routeReconfigureJob = serviceScope.launch {
                delay(800L)
                if (isPlayerPrepared && !isCrossfading) {
                    reconfigureAudioEngine()
                }
            }
        }
    }

    private fun syncHiResProcessorsFromSettings(isCar: Boolean = isCarUiMode()): Boolean {
        val userGains = HiResDspAudioProcessor.parseBandsCsv(settingsManager.floatEqBandsCsv)
        // Hands-free car safety: ONLY when Android Auto is active, lock the engine into
        // 64-bit 10-band DSP with the Android Auto EQ curve (bypassing 5-band system EQ),
        // and restore the user's saved headphone/speaker EQ automatically on disconnect.
        val useAutoCarEq = isCar
        var effectiveEqEnabled = settingsManager.isFloatEqEnabled || useAutoCarEq
        val effectiveGains = if (useAutoCarEq) {
            ParametricEqPresets.findById(ParametricEqPresets.ID_ANDROID_AUTO).gainsDb.toFloatArray()
        } else {
            userGains.copyOf()
        }
        if (useSoftwareGraphicEqFallback && !useAutoCarEq && (settingsManager.isEqEnabled || settingsManager.isBassBoostEnabled)) {
            if (settingsManager.isEqEnabled) {
                effectiveEqEnabled = true
                for (i in 0 until 5) {
                    val gainDb = (softwareGraphicEqBandsMb[i] / 100f).coerceIn(-15f, 15f)
                    effectiveGains[i * 2] = (effectiveGains[i * 2] + gainDb).coerceIn(-15f, 15f)
                    effectiveGains[i * 2 + 1] = (effectiveGains[i * 2 + 1] + gainDb).coerceIn(-15f, 15f)
                }
            }
            if (settingsManager.isBassBoostEnabled && bassBoost == null) {
                effectiveEqEnabled = true
                effectiveGains[0] = (effectiveGains[0] + 4.0f).coerceIn(-15f, 15f)
                effectiveGains[1] = (effectiveGains[1] + 3.5f).coerceIn(-15f, 15f)
                effectiveGains[2] = (effectiveGains[2] + 2.0f).coerceIn(-15f, 15f)
            }
        }
        val autoPreamp = settingsManager.isFloatEqAutoPreamp
        val crossfeedMode = settingsManager.crossfeedMode
        val dither = settingsManager.isDitherEnabled
        val lossyHeadroomDb = settingsManager.lossyHeadroomDb.toDouble()
        val route = resolveCurrentOutputRoute(isCar)
        val btCodec = bluetoothAudioInspector?.codecInfo?.value

        primaryHiResDspProcessor.updateRouteContext(
            route = route,
            bluetoothBitsPerSample = btCodec?.bitsPerSample,
            bluetoothCodecName = btCodec?.codecName,
        )
        secondaryHiResDspProcessor.updateRouteContext(
            route = route,
            bluetoothBitsPerSample = btCodec?.bitsPerSample,
            bluetoothCodecName = btCodec?.codecName,
        )
        updateProcessorTrackContext(primaryHiResDspProcessor, activeSong)

        val bypassChangedPrimary = primaryHiResDspProcessor.configureSettings(
            eqEnabled = effectiveEqEnabled,
            gainsDb = effectiveGains,
            autoPreamp = autoPreamp,
            crossfeedMode = crossfeedMode,
            carModeBypassCrossfeed = isCar,
            ditherEnabled = dither,
            lossyHeadroomDb = lossyHeadroomDb,
        )
        val bypassChangedSecondary = secondaryHiResDspProcessor.configureSettings(
            eqEnabled = effectiveEqEnabled,
            gainsDb = effectiveGains,
            autoPreamp = autoPreamp,
            crossfeedMode = crossfeedMode,
            carModeBypassCrossfeed = isCar,
            ditherEnabled = dither,
            lossyHeadroomDb = lossyHeadroomDb,
        )
        return bypassChangedPrimary || bypassChangedSecondary
    }

    fun updateHiResDspSettings() {
        val bypassChanged = syncHiResProcessorsFromSettings()
        if (bypassChanged && isPlayerPrepared) {
            reconfigureAudioEngine()
        }
        applyReplayGainForSong(primaryHiResDspProcessor, activeSong, allowRamp = true)
        syncSmartOffloadPolicy()
    }

    private fun resolveEffectivePreferredOutputDevice(isCar: Boolean = isCarUiMode()): AudioDeviceInfo? {
        // Never override Android Auto's dynamic car projection mix (REMOTE_SUBMIX / BUS)
        // with a local phone/Bluetooth preferred device ID.
        if (isCar) return null
        return findAudioDeviceById(settingsManager.preferredAudioDeviceId)
    }

    fun updatePreferredAudioDevice(deviceId: Int) {
        val isCar = isCarUiMode()
        val effectiveId = if (isCar) -1 else deviceId
        val device = if (isCar) null else findAudioDeviceById(deviceId)
        lastAppliedPreferredDeviceId = effectiveId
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

        if (settingsManager.isSmartOutputRoutingEnabled || isCar) {
            val effectivePreferredId = if (isCar) -1 else settingsManager.preferredAudioDeviceId
            if (effectivePreferredId != lastAppliedPreferredDeviceId) {
                lastAppliedPreferredDeviceId = effectivePreferredId
                val preferredDevice = if (isCar) null else findAudioDeviceById(effectivePreferredId)
                primaryRenderersFactory?.setPreferredOutputDevice(preferredDevice)
                secondaryRenderersFactory?.setPreferredOutputDevice(preferredDevice)
            }
            if (settingsManager.isSmartOutputRoutingEnabled) {
                val directEnabled = settingsManager.isExclusiveModeEnabled
                val offloadEnabled = settingsManager.isOffloadEnabled
                if (lastAppliedDirectOutputEnabled != directEnabled || lastAppliedOffloadEnabled != offloadEnabled) {
                    applyDirectOutputSetting(directEnabled)
                }
            }
        }
        val bypassChanged = syncHiResProcessorsFromSettings(isCar)
        if (carModeChanged) {
            if (isCar) {
                // Suspend legacy 5-band system EQ while Android Auto is active so ONLY
                // the 64-bit 10-band DSP + Android Auto EQ runs (no double-EQ).
                runCatching { equalizer?.enabled = false }
                runCatching { secondaryEqualizer?.enabled = false }
            } else if (settingsManager.isEqEnabled) {
                // Restore user's 5-band system EQ automatically upon leaving Android Auto.
                val sessionId = getAudioSessionId()
                if (equalizer == null && sessionId != 0 && !useSoftwareGraphicEqFallback) {
                    initEqualizer(sessionId, false, enabled = true)
                } else {
                    runCatching { equalizer?.enabled = true }
                }
                runCatching { secondaryEqualizer?.enabled = true }
            }
        }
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
                        if (isPlayerPrepared) {
                            musicPlayerAdapter?.notifyStateChanged()
                        } else {
                            isPlayerPrepared = true
                            consecutivePlaybackErrors = 0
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
                                runSafeUnit("MusicService", "applyPlaybackParameters") {
                                    player.playbackParameters = PlaybackParameters(speed, pitch)
                                }
                            }
                            val startPlay = pendingStartPlayOnReady
                            pm.updatePlayingState(startPlay)
                            if (startPlay) {
                                player.play()
                                pm.startVisualizer()
                                startWidgetUpdateTimer()
                            } else {
                                player.pause()
                                stopWidgetUpdateTimer()
                            }
                            updatePlaybackState()
                            syncGaplessNextTrack()
                            if (startPlay) {
                                startCrossfadeMonitor()
                            }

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
                    Player.STATE_IDLE, Player.STATE_BUFFERING -> Unit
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
                triedSinkResetForActiveSong = false
                publishOutputConfiguration()
                player.setWakeMode(resolveWakeModeForSong(nextSong))
                updateProcessorTrackContext(primaryHiResDspProcessor, nextSong)
                applyReplayGainForSong(primaryHiResDspProcessor, nextSong, allowRamp = true)
                startCrossfadeMonitor()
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

            override fun onPositionDiscontinuity(
                oldPosition: Player.PositionInfo,
                newPosition: Player.PositionInfo,
                reason: Int,
            ) {
                if (exoPlayer !== player) return
                when (reason) {
                    Player.DISCONTINUITY_REASON_AUTO_TRANSITION -> {
                        if (player.repeatMode == Player.REPEAT_MODE_ONE) {
                            updatePlaybackState()
                            PlaybackManager.getInstance(applicationContext).currentSong?.let { song ->
                                PlaybackManager.getInstance(applicationContext).onSongLooped(song)
                            }
                            startCrossfadeMonitor()
                        }
                    }
                    Player.DISCONTINUITY_REASON_SEEK,
                    Player.DISCONTINUITY_REASON_SEEK_ADJUSTMENT -> {
                        scrobbleTracker.onSeek(player.isPlaying)
                        updatePlaybackState()
                        startCrossfadeMonitor()
                    }
                    else -> Unit
                }
            }

            override fun onIsPlayingChanged(isPlaying: Boolean) {
                if (exoPlayer !== player) return
                scrobbleTracker.onPlaybackStateChanged(isPlaying)
                musicPlayerAdapter?.notifyStateChanged()
                if (isPlaying) {
                    startCrossfadeMonitor()
                    startWidgetUpdateTimer()
                    updateWidget()
                } else {
                    monitorJob?.cancel()
                    scrobbleJob?.cancel()
                    nothingGlyphController?.onPlaybackPaused()
                    stopWidgetUpdateTimer()
                    updateWidget()
                }
            }

            override fun onAudioSessionIdChanged(audioSessionId: Int) {
                if (exoPlayer !== player) return
                if (audioSessionId != C.AUDIO_SESSION_ID_UNSET && audioSessionId > 0) {
                    primaryAudioSessionId = audioSessionId
                }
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
                val song = activeSong
                Log.e(
                    "MusicService",
                    "ExoPlayer error: ${error.errorCodeName} (${error.message}) " +
                        "song='${song?.title}' format='${song?.format}' uri='${song?.uri}' cause=${error.cause?.javaClass?.simpleName}: ${error.cause?.message}",
                    error,
                )
                val isAudioSinkError = error.errorCode == PlaybackException.ERROR_CODE_AUDIO_TRACK_INIT_FAILED ||
                    error.errorCode == PlaybackException.ERROR_CODE_AUDIO_TRACK_WRITE_FAILED
                if (isAudioSinkError && song != null && !triedSinkResetForActiveSong) {
                    triedSinkResetForActiveSong = true
                    isPlayerPrepared = false
                    primaryRenderersFactory?.clearDirectOutputMixerAttributes()
                    restorePlayback(song, currentPosition().toLong().coerceAtLeast(0L), andPlay = pendingStartPlayOnReady)
                    return
                }
                if (song != null && !triedPathFallbackForActiveSong && song.path.isNotBlank() && File(song.path).let { it.exists() && it.canRead() }) {
                    triedPathFallbackForActiveSong = true
                    isPlayerPrepared = false
                    player.setMediaItem(buildMediaItemForSong(song, usePathFallback = true))
                    player.prepare()
                    return
                }
                isPlayerPrepared = false
                consecutivePlaybackErrors++
                if (consecutivePlaybackErrors >= MAX_CONSECUTIVE_PLAYBACK_ERRORS) {
                    Log.w("MusicService", "Stopping auto-skip after $consecutivePlaybackErrors consecutive playback errors")
                    consecutivePlaybackErrors = 0
                    PlaybackManager.getInstance(applicationContext).updatePlayingState(false)
                    updatePlaybackState()
                    return
                }
                PlaybackManager.getInstance(applicationContext).playNextFromService(true)
            }
        })
    }

    private fun requiresAndroidAudioEffects(): Boolean =
        settingsManager.isEqEnabled ||
            settingsManager.isBassBoostEnabled ||
            settingsManager.isSpatialAudioEnabled ||
            settingsManager.isLoudnessEnabled ||
            settingsManager.reverbPreset != 0 ||
            settingsManager.dynamicsPreset != 0

    private fun effectiveFloatOutputEnabled(): Boolean =
        settingsManager.is32BitFloatEnabled && !requiresAndroidAudioEffects()

    private fun effectiveDirectOutputEnabled(): Boolean =
        settingsManager.isExclusiveModeEnabled && !requiresAndroidAudioEffects()

    @Volatile private var lastOffloadDecision: OffloadDecision = OffloadDecision(useOffload = false)

    private fun computeOffloadDecision(song: Song? = activeSong): OffloadDecision {
        val pm = PlaybackManager.getInstance(applicationContext)
        val policy = PowerPolicy.state.value
        val route = resolveCurrentOutputRoute()
        val isLocal = resolveWakeModeForSong(song) == C.WAKE_MODE_LOCAL
        val dspDecision = primaryHiResDspProcessor.currentDecision()
        val needsDitherOrHeadroom = dspDecision.applyDither || kotlin.math.abs(dspDecision.headroomDb) > 0.01
        return OffloadPolicy.decide(
            smartBatteryOffloadEnabled = settingsManager.isOffloadEnabled,
            isScreenInteractive = policy.isScreenInteractive,
            outputRoute = route,
            isLocalSource = isLocal,
            isCrossfadeOrAutomixActive = pm.isCrossfade || pm.isAutomix,
            isVisualizerActive = pm.canRunVisualizer(),
            hasLegacyAudioEffects = requiresAndroidAudioEffects(),
            isEqOrCrossfeedActive = primaryHiResDspProcessor.isEqOrCrossfeedActive(),
            isBalanceOffCenter = kotlin.math.abs(pm.balance - 0.5f) >= 0.005f,
            needsDitherOrLossyHeadroom = needsDitherOrHeadroom,
            replayGainDb = primaryHiResDspProcessor.currentReplayGainDb(),
            isFormatSupportedByOffload = true,
        )
    }

    private fun effectiveOffloadEnabled(): Boolean = computeOffloadDecision().useOffload

    private fun syncSmartOffloadPolicy() {
        val decision = computeOffloadDecision()
        if (decision == lastOffloadDecision) return
        lastOffloadDecision = decision
        val directEnabled = effectiveDirectOutputEnabled()
        val offloadPrefs = buildOffloadPreferences(directEnabled, decision.useOffload)
        primaryTrackSelector?.let { selector ->
            selector.setParameters(
                selector.buildUponParameters().setAudioOffloadPreferences(offloadPrefs)
            )
        }
        if (isPlayerPrepared && !isCrossfading) {
            exoPlayer?.volume = (currentTargetVolume() * decision.volumeMultiplier).coerceIn(0f, 1f)
        }
        Log.d("MusicService", "OffloadPolicy -> useOffload=${decision.useOffload}, volMult=${decision.volumeMultiplier}")
    }

    private fun syncAudioEngineForEffectsIfNeeded(): Boolean {
        if (exoPlayer == null) return false
        val needsReconfigure =
            lastEngineFloatEnabled != effectiveFloatOutputEnabled() ||
                lastEngineDirectEnabled != effectiveDirectOutputEnabled()
        if (needsReconfigure) {
            Log.i(
                "MusicService",
                "Reconfiguring audio engine for Android AudioEffects (float=${effectiveFloatOutputEnabled()}, direct=${effectiveDirectOutputEnabled()})"
            )
            reconfigureAudioEngine()
        }
        return needsReconfigure
    }

    private fun createExoPlayer(isSecondary: Boolean): ExoPlayer {
        val floatEnabled = effectiveFloatOutputEnabled()
        val directEnabled = effectiveDirectOutputEnabled()
        val offloadEnabled = effectiveOffloadEnabled()
        val skipSilence = settingsManager.isSkipSilenceEnabled
        val isCar = isCarUiMode()
        syncHiResProcessorsFromSettings(isCar)
        val balanceProc = if (isSecondary) secondaryBalanceProcessor else primaryBalanceProcessor
        val dspProc = if (isSecondary) secondaryHiResDspProcessor else primaryHiResDspProcessor
        balanceProc.setBalance(PlaybackManager.getInstance(applicationContext).balance)
        val preferredDevice = resolveEffectivePreferredOutputDevice(isCar)

        val factory = MusicRenderersFactory(
            context = applicationContext,
            enableAudioFloatOutput = floatEnabled,
            enableDirectOutput = directEnabled,
            hiResDspProcessor = dspProc,
            balanceProcessor = balanceProc,
            initialPreferredDevice = preferredDevice,
            onAudioDeviceInfoChanged = { deviceInfo ->
                if (!isSecondary) {
                    val prevType = currentAudioDeviceInfo?.type
                    currentAudioDeviceInfo = deviceInfo
                    bluetoothAudioInspector?.refresh()
                    publishOutputConfiguration()
                    if (prevType != deviceInfo?.type) {
                        syncOutputRouteContextAndReconfigureIfNeeded()
                    }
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
                    val prevActive = currentDirectOutputActive
                    currentDirectOutputActive = isActive
                    publishOutputConfiguration()
                    if (prevActive != isActive) {
                        syncOutputRouteContextAndReconfigureIfNeeded()
                    }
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
            lastAppliedPreferredDeviceId = if (isCar) -1 else settingsManager.preferredAudioDeviceId
            lastAppliedDirectOutputEnabled = directEnabled
            lastAppliedOffloadEnabled = offloadEnabled
        }

        val generatedSessionId = runCatching {
            audioManager.generateAudioSessionId().takeIf { it != AudioManager.ERROR && it > 0 }
                ?: C.AUDIO_SESSION_ID_UNSET
        }.getOrDefault(C.AUDIO_SESSION_ID_UNSET)

        val mediaSourceFactory = RemoteAudioCacheManager.buildMediaSourceFactory(applicationContext)
        val isLocalSource = resolveWakeModeForSong(activeSong) == C.WAKE_MODE_LOCAL
        val loadControl = AdaptiveLoadControlFactory.build(
            context = applicationContext,
            isLocalSource = isLocalSource,
            isCarMode = isCarUiMode(),
        )
        return ExoPlayer.Builder(applicationContext)
            .setAudioAttributes(buildMedia3AudioAttributes(), false)
            .setLoadControl(loadControl)
            .setMediaSourceFactory(mediaSourceFactory)
            .setRenderersFactory(factory)
            .setTrackSelector(trackSelector)
            .setWakeMode(resolveWakeModeForSong(activeSong))
            .build().apply {
                if (generatedSessionId != C.AUDIO_SESSION_ID_UNSET) {
                    setAudioSessionId(generatedSessionId)
                    if (!isSecondary) {
                        primaryAudioSessionId = generatedSessionId
                    }
                }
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
        val scheme = targetUri.scheme?.lowercase()
        if (scheme == "http" || scheme == "https") {
            builder.setCustomCacheKey(RemoteAudioCacheManager.cacheKeyForSong(song))
        }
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

    private val notificationController: PlaybackNotificationController by lazy {
        PlaybackNotificationController(
            context = applicationContext,
            serviceScope = serviceScope,
            getSettings = { settingsManager },
            getPlayerAdapter = { musicPlayerAdapter },
            ensureMediaSession = { ensureMediaSession() },
            getMediaSession = { mediaSession },
            getCurrentSong = { currentSong() },
            isPlaying = { isPlaying() },
            getDurationMs = { duration() },
            getCurrentPositionMs = { currentPosition() },
            isNotificationDismissed = { isNotificationDismissed },
            fetchAlbumArt = { song -> fetchAlbumArt(song) },
            getOutputIconRes = { getOutputIconRes() },
            getOutputName = { getOutputName() },
            onStartForeground = { id, notification, type -> startForeground(id, notification, type) },
        )
    }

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
        private const val MAX_CONSECUTIVE_PLAYBACK_ERRORS = 5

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

        internal fun resolveAndroidAutoQualityBadge(
            song: Song,
            settings: SettingsManager? = null,
            outputConfig: dev.azagra.music.audio.OutputConfiguration? = null,
            detailed: Boolean,
        ): String? = resolveAndroidAutoQualityBadgeFromSpecs(
            cachedIsHiRes = song.isHiRes,
            cachedIsHiFi = song.isHiFi,
            format = song.format,
            path = song.path,
            sampleRate = song.sampleRate,
            bitDepth = song.bitDepth,
            bitrate = song.bitrate,
            criterion = settings?.let { dev.azagra.music.audio.HiResCriterion.fromId(it.hiResCriterion) }
                ?: dev.azagra.music.audio.HiResCriterion.STRICT,
            outputConfig = outputConfig,
            detailed = detailed,
        )

        internal fun resolveAndroidAutoQualityBadgeFromSpecs(
            cachedIsHiRes: Boolean,
            cachedIsHiFi: Boolean,
            format: String,
            path: String,
            sampleRate: Int?,
            bitDepth: Int?,
            bitrate: Int?,
            criterion: dev.azagra.music.audio.HiResCriterion = dev.azagra.music.audio.HiResCriterion.STRICT,
            outputConfig: dev.azagra.music.audio.OutputConfiguration? = null,
            detailed: Boolean,
        ): String? {
            val rawFormat = format.trim().ifEmpty {
                path.substringAfterLast('.', "")
            }
            val cleanFormat = rawFormat.trim().uppercase()
            val ext = path.substringAfterLast('.', "").ifBlank { null }
            val effectiveSampleRate = outputConfig?.source?.sampleRateHz ?: sampleRate
            val effectiveBitDepth = outputConfig?.source?.bitDepth ?: bitDepth
            val effectiveBitrate = outputConfig?.source?.averageBitrateBps ?: bitrate
            val tier = dev.azagra.music.audio.AudioQualityTier.classify(
                format = cleanFormat,
                sampleRate = effectiveSampleRate,
                bitDepth = effectiveBitDepth,
                bitrate = effectiveBitrate,
                isLossless = null,
                extension = ext,
                criterion = criterion,
            )
            val isHiRes = cachedIsHiRes || tier == dev.azagra.music.audio.AudioQualityTier.HI_RES
            val isHiFi = cachedIsHiFi || tier.isLosslessTier
            return formatAndroidAutoQualityBadge(
                isHiRes = isHiRes,
                isHiFi = isHiFi,
                format = cleanFormat,
                bitDepth = effectiveBitDepth,
                sampleRate = effectiveSampleRate,
                detailed = detailed,
            )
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
                    Player.COMMAND_SET_SPEED_AND_PITCH,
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
        val channel = android.app.NotificationChannel(
            channelId, "Music Playback", android.app.NotificationManager.IMPORTANCE_LOW
        )
        getSystemService(android.app.NotificationManager::class.java).createNotificationChannel(channel)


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
        configChangedReceiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context?, intent: Intent?) {
                if (intent?.action == Intent.ACTION_CONFIGURATION_CHANGED) {
                    updateWidget()
                }
            }
        }
        runCatching {
            ContextCompat.registerReceiver(
                this,
                configChangedReceiver,
                IntentFilter(Intent.ACTION_CONFIGURATION_CHANGED),
                ContextCompat.RECEIVER_EXPORTED,
            )
        }
        bluetoothAudioInspector = BluetoothAudioInspector(this).also { inspector ->
            serviceScope.launch {
                inspector.codecInfo.collect { codec ->
                    PlaybackManager.getInstance(this@MusicService).updateBluetoothCodecInfo(codec)
                    syncOutputRouteContextAndReconfigureIfNeeded()
                }
            }
        }
        val rgListener: (String, dev.azagra.music.data.AudioAnalysis) -> Unit = { trackKey, _ ->
            val current = activeSong
            if (current != null && AudioAnalysisManager.trackKeyFor(current) == trackKey) {
                applyReplayGainForSong(primaryHiResDspProcessor, current, allowRamp = true, enqueueIfMissing = false)
            }
        }
        analysisTrackListener = rgListener
        AudioAnalysisManager.getInstance(applicationContext).addOnTrackAnalyzedListener(rgListener)
        val callback = object : AudioDeviceCallback() {
            override fun onAudioDevicesAdded(addedDevices: Array<out AudioDeviceInfo>?) {
                val isWiredOrUsbAdded = addedDevices?.any {
                    it.type == AudioDeviceInfo.TYPE_WIRED_HEADPHONES ||
                        it.type == AudioDeviceInfo.TYPE_WIRED_HEADSET ||
                        it.type == AudioDeviceInfo.TYPE_USB_HEADSET ||
                        it.type == AudioDeviceInfo.TYPE_USB_DEVICE
                } == true
                // Never clear connectedCarControllers on A2DP/BLE additions while Android Auto
                // is connected (wireless AA connects BT simultaneously). Only clear on wired/USB
                // when no car UI mode or active car session is present.
                if (isWiredOrUsbAdded && !audioRoutingController.isSystemUiModeCar() && connectedCarControllers.isEmpty()) {
                    Log.d("MusicService", "Wired/USB audio added without active car session")
                }
                // When Smart Output Routing is enabled and a new external output sink (Bluetooth A2DP/BLE,
                // USB DAC, or Wired Headphones) connects, clear any previously pinned local device ID
                // (e.g. built-in speaker selected in AudioOutputSelectorSheet) so Android routes naturally.
                val prefId = settingsManager.preferredAudioDeviceId
                val hasExternalSinkAdded = addedDevices?.any {
                    it.type == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP ||
                        it.type == AudioDeviceInfo.TYPE_BLE_HEADSET ||
                        it.type == AudioDeviceInfo.TYPE_BLE_SPEAKER ||
                        it.type == AudioDeviceInfo.TYPE_USB_DEVICE ||
                        it.type == AudioDeviceInfo.TYPE_USB_HEADSET ||
                        it.type == AudioDeviceInfo.TYPE_WIRED_HEADPHONES ||
                        it.type == AudioDeviceInfo.TYPE_WIRED_HEADSET
                } == true
                if (settingsManager.isSmartOutputRoutingEnabled && prefId >= 0 && hasExternalSinkAdded && addedDevices.none { it.id == prefId }) {
                    PlaybackManager.getInstance(this@MusicService).updatePreferredAudioDeviceId(-1)
                }
                applySmartRoutingAndCarMode()
                updateWidget()
                if (settingsManager.isAutoResumeBluetoothEnabled) {
                    val isBtAdded = addedDevices?.any {
                        it.type == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP ||
                            it.type == AudioDeviceInfo.TYPE_BLE_HEADSET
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
                updateWidget()
            }
        }
        audioDeviceCallback = callback
        audioManager.registerAudioDeviceCallback(callback, Handler(Looper.getMainLooper()))
        applySmartRoutingAndCarMode()

        serviceScope.launch {
            PowerPolicy.state.collect {
                syncSmartOffloadPolicy()
            }
        }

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

        val request = audioFocusRequest ?: AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
            .setAudioAttributes(playbackAudioAttributes)
            .setOnAudioFocusChangeListener(audioFocusListener)
            .setAcceptsDelayedFocusGain(true)
            .setWillPauseWhenDucked(false)
            .build().also { audioFocusRequest = it }
        val result = audioManager.requestAudioFocus(request)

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
        audioFocusRequest?.let { audioManager.abandonAudioFocusRequest(it) }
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

        // Only attach Android AudioEffects when explicitly enabled by the user (and not
        // overridden by Android Auto's mandatory 64-bit 10-band DSP mode).
        if (settingsManager.isEqEnabled && !isCarUiMode()) {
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

        if (settingsManager.dynamicsPreset != 0) {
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

        if (!isSecondary) {
            PlaybackManager.getInstance(applicationContext).refreshEqState()
        }
    }

    private fun initEqualizer(sessionId: Int, isSecondary: Boolean, enabled: Boolean): Equalizer? {
        if (sessionId == 0 || sessionId == C.AUDIO_SESSION_ID_UNSET) return null
        if (!isSecondary && useSoftwareGraphicEqFallback) return null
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
            if (isSecondary) {
                secondaryEqualizer = eq
            } else {
                equalizer = eq
                failedEqualizerSessionId = C.AUDIO_SESSION_ID_UNSET
                useSoftwareGraphicEqFallback = false
            }
            eq
        } catch (t: Throwable) {
            Log.w("MusicService", "Equalizer unavailable on sessionId=$sessionId (${t.message}); using 64-bit DSP fallback")
            if (!isSecondary) {
                failedEqualizerSessionId = sessionId
                useSoftwareGraphicEqFallback = true
                loadSoftwareGraphicEqBandsFromSettings()
                updateHiResDspSettings()
            }
            null
        }
    }

    private fun initBassBoost(sessionId: Int, isSecondary: Boolean, enabled: Boolean): BassBoost? {
        if (sessionId == 0 || sessionId == C.AUDIO_SESSION_ID_UNSET) return null
        if (!isSecondary && useSoftwareGraphicEqFallback) return null
        return try {
            val bb = BassBoost(0, sessionId).apply {
                if (strengthSupported) setStrength(settingsManager.bassBoostLevel.toShort())
                this.enabled = enabled
            }
            if (isSecondary) secondaryBassBoost = bb else bassBoost = bb
            bb
        } catch (t: Throwable) {
            Log.w("MusicService", "Failed to initialize BassBoost for sessionId=$sessionId; using 64-bit DSP fallback (${t.message})")
            if (!isSecondary) {
                useSoftwareGraphicEqFallback = true
                updateHiResDspSettings()
            }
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
            Log.w("MusicService", "Virtualizer unavailable on sessionId=$sessionId (${t.message})")
            null
        }
    }

    fun ensureEqualizerForUi(): Equalizer? {
        equalizer?.let { return it }
        if (useSoftwareGraphicEqFallback) return null
        if (!settingsManager.isEqEnabled && lastEngineFloatEnabled) return null
        val sessionId = getAudioSessionId()
        if (sessionId == 0 || failedEqualizerSessionId == sessionId) return null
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
                    if (activeSong?.id == updatedSong.id) {
                        activeSong = updatedSong
                    }
                    val provider = MusicProvider(this)
                    provider.updateSongInCache(updatedSong)
                    showNotification(updatedSong, isPlaying())
                    updateWidget()
                })
            }
            ACTION_DISMISS -> {
                isNotificationDismissed = true
                pauseTimeoutJob?.cancel()
                runSafeUnit("MusicService", "pausePlayersOnDismiss") {
                    exoPlayer?.pause()
                    secondaryPlayer?.pause()
                }
                val pm = PlaybackManager.getInstance(applicationContext)
                pm.updatePlayingState(false)
                pm.savePlaybackState(wasPlaying = false)
                stopWidgetUpdateTimer()
                stopForeground(STOP_FOREGROUND_REMOVE)
                runSafeUnit("MusicService", "cancelNotification") {
                    val notificationManager = getSystemService(NotificationManager::class.java)
                    notificationManager?.cancel(1)
                }
                updatePlaybackState()
                stopSelf()
            }
            ACTION_UPDATE_WIDGET -> {
                val pm = PlaybackManager.getInstance(this)
                if (pm.currentSong == null && !pm.stateRestored) {
                    pm.restorePlaybackState()
                }
                notificationController.invalidateWidgetArtCache()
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
            runSafeUnit("MusicService", "pausePlayersOnStop") {
                exoPlayer?.pause()
                secondaryPlayer?.pause()
            }
            val pm = PlaybackManager.getInstance(applicationContext)
            pm.updatePlayingState(false)
            pm.savePlaybackState(wasPlaying = false)
            stopWidgetUpdateTimer()
            stopForeground(STOP_FOREGROUND_REMOVE)
            runSafeUnit("MusicService", "cancelNotification") {
                val notificationManager = getSystemService(NotificationManager::class.java)
                notificationManager?.cancel(1)
            }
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

    private val androidAutoBrowseDelegate: AndroidAutoBrowseDelegate by lazy {
        AndroidAutoBrowseDelegate(
            context = applicationContext,
            serviceScope = serviceScope,
            connectedCarControllers = connectedCarControllers,
            isAndroidAutoConnected = { isAndroidAutoConnected() },
            getCurrentSong = { currentSong() },
            isPlaying = { isPlaying() },
            onApplySmartRoutingAndCarMode = { applySmartRoutingAndCarMode() },
            onScheduleAutoResumeIfEligible = { reason -> scheduleAutoResumeIfEligible(reason) },
            onShowNotification = { song, playing -> showNotification(song, playing) },
            onUpdatePlaybackState = { updatePlaybackState() },
            onBuildCustomLayout = { buildCustomLayout() },
            onHandleMediaKeyEvent = { keyEvent -> handleMediaKeyEvent(keyEvent) },
        )
    }

    private val librarySessionCallback: MediaLibrarySession.Callback
        get() = androidAutoBrowseDelegate.sessionCallback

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
            val adapter = musicPlayerAdapter ?: return
            val pm = PlaybackManager.getInstance(this)
            val initialKey = pm.isShuffle to (pm.currentSong?.isFavorite == true)
            val initialLayout = buildCustomLayout()
            lastAppliedCustomLayoutKey = initialKey
            val newSession = MediaLibrarySession.Builder(this, adapter, librarySessionCallback)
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
        primaryAudioSessionId = C.AUDIO_SESSION_ID_UNSET
        failedEqualizerSessionId = C.AUDIO_SESSION_ID_UNSET
        closeExternalAudioEffectSession()
        currentInputFormat = null
        currentAudioTrackConfig = null
        currentAudioDeviceInfo = null
        currentDirectOutputActive = false
        PlaybackManager.getInstance(applicationContext).updateOutputConfiguration(null)
        runSafeUnit("MusicService", "releasePrimaryPlayer") {
            exoPlayer?.stop()
            exoPlayer?.release()
        }
        exoPlayer = null
        primaryRenderersFactory = null
        primaryTrackSelector = null
    }

    private fun releaseSecondaryPlayer() {
        isSecondaryPrepared = false
        runSafeUnit("MusicService", "releaseSecondaryPlayer") {
            secondaryPlayer?.stop()
            secondaryPlayer?.release()
        }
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
        val directEnabled = effectiveDirectOutputEnabled()
        lastAppliedDirectOutputEnabled = directEnabled
        lastAppliedOffloadEnabled = enabled
        val decision = computeOffloadDecision()
        lastOffloadDecision = decision
        val offloadPrefs = buildOffloadPreferences(directEnabled, decision.useOffload)
        primaryTrackSelector?.let { selector ->
            selector.setParameters(
                selector.buildUponParameters().setAudioOffloadPreferences(offloadPrefs)
            )
        }
        // Secondary player is only used for crossfade, where offload is never eligible
        val disabledOffload = buildOffloadPreferences(directEnabled, false)
        secondaryTrackSelector?.let { selector ->
            selector.setParameters(
                selector.buildUponParameters().setAudioOffloadPreferences(disabledOffload)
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

    private var lastRemotePlaySongElapsedMs: Long = 0L
    private var remotePrepareDebounceJob: Job? = null

    fun playSong(song: Song) {
        activeSong = song
        remotePrepareDebounceJob?.cancel()
        remotePrepareDebounceJob = null
        crossfadeJob?.cancel()
        crossfadeJob = null
        isNotificationDismissed = false
        isCrossfading = false
        PlaybackManager.getInstance(applicationContext).isTransitioning = false
        monitorJob?.cancel()
        requestAudioFocus()
        updateWidget()

        // Promote service to foreground immediately with the active song
        showNotification(song, true)

        releaseSecondaryPlayer()
        triedPathFallbackForActiveSong = false
        triedSinkResetForActiveSong = false
        pendingStartPlayOnReady = true
        isPlayerPrepared = false

        val existing = exoPlayer
        val engineFlagsMatch =
            lastEngineFloatEnabled == effectiveFloatOutputEnabled() &&
            lastEngineDirectEnabled == effectiveDirectOutputEnabled()

        val player = if (existing != null && engineFlagsMatch) {
            existing.apply {
                skipSilenceEnabled = settingsManager.isSkipSilenceEnabled
            }
        } else {
            releasePrimaryPlayer()
            createExoPlayer(isSecondary = false).also { exoPlayer = it }
        }

        try {
            val pm = PlaybackManager.getInstance(applicationContext)
            syncHiResProcessorsFromSettings()
            applyReplayGainForSong(primaryHiResDspProcessor, song, allowRamp = false)
            player.setWakeMode(resolveWakeModeForSong(song))
            player.repeatMode = if (pm.shouldLoopCurrentSong()) Player.REPEAT_MODE_ONE else Player.REPEAT_MODE_OFF
            player.volume = currentTargetVolume()
            player.playWhenReady = true
            val scheme = song.uri.scheme?.lowercase()
            val isRemote = scheme == "http" || scheme == "https"
            val nowElapsed = android.os.SystemClock.elapsedRealtime()
            val isRapidRemoteSkip = isRemote && (nowElapsed - lastRemotePlaySongElapsedMs) < 350L
            if (isRemote) {
                lastRemotePlaySongElapsedMs = nowElapsed
            }

            if (isRapidRemoteSkip) {
                // Coalesce rapid remote skips (350 ms) so skipping 10 tracks opens 1 HTTP stream;
                // normal playback and all local tracks prepare immediately with 0 ms delay.
                player.stop()
                remotePrepareDebounceJob = serviceScope.launch {
                    delay(350L)
                    if (activeSong?.id != song.id) return@launch
                    player.setMediaItem(buildMediaItemForSong(song))
                    player.prepare()
                    syncGaplessNextTrack()
                    startCrossfadeMonitor()
                }
            } else {
                player.setMediaItem(buildMediaItemForSong(song))
                player.prepare()
                syncGaplessNextTrack()
                startCrossfadeMonitor()
            }
        } catch (e: Exception) {
            Log.e("MusicService", "Error configuring ExoPlayer in playSong", e)
            releasePrimaryPlayer()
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

    private val scrobbleTracker = ScrobbleTimeTracker()
    private var monitorJob: Job? = null
    private var scrobbleJob: Job? = null
    private var lastGlyphTrackId: Long? = null

    /**
     * Event-driven scheduler replacing the legacy 200 ms polling loop:
     * - Schedules a single one-shot crossfade/automix timer at (duration - fadeMs) only when active (<= 50 ms accuracy).
     * - Uses monotonic [ScrobbleTimeTracker] + single one-shot timer for scrobble submission.
     * - Triggers a one-shot Nothing Glyph cue on track change (Flip-to-Glyph, >= 20% battery, no Battery Saver, no Android Auto).
     * - Loop detection is handled directly by [Player.Listener.onPositionDiscontinuity].
     */
    private fun startCrossfadeMonitor() {
        monitorJob?.cancel()
        scrobbleJob?.cancel()

        val playbackManager = PlaybackManager.getInstance(applicationContext)
        val mp = exoPlayer ?: return
        val curTrack = activeSong ?: playbackManager.currentSong
        val isPlayingNow = mp.isPlaying
        val duration = mp.duration.takeIf { it != C.TIME_UNSET && it > 0L } ?: (curTrack?.duration ?: 0L)

        // 1. Scrobble tracking via monotonic clock (zero polling)
        if (curTrack != null) {
            if (lastStartedScrobbleSongId != curTrack.id) {
                lastStartedScrobbleSongId = curTrack.id
                lastSubmittedScrobbleSongId = null
                scrobbleTracker.onTrackStarted(curTrack.id, duration, isPlayingNow)
                currentTrackStartedAtSec = scrobbleTracker.trackStartedAtEpochSec
                ScrobbleManager.onTrackStarted(applicationContext, curTrack)
            } else {
                scrobbleTracker.updateDuration(duration)
                scrobbleTracker.onPlaybackStateChanged(isPlayingNow)
            }

            if (isPlayingNow) {
                val remainingScrobbleMs = scrobbleTracker.remainingUntilScrobbleMs()
                if (remainingScrobbleMs != null) {
                    val trackId = curTrack.id
                    scrobbleJob = serviceScope.launch {
                        if (remainingScrobbleMs > 0L) delay(remainingScrobbleMs)
                        val active = activeSong ?: PlaybackManager.getInstance(applicationContext).currentSong
                        if (active != null && active.id == trackId && !scrobbleTracker.isScrobbledFor(trackId)) {
                            val elapsed = scrobbleTracker.currentAccumulatedPlayMs()
                            val effDur = (exoPlayer?.duration?.takeIf { it != C.TIME_UNSET && it > 0L } ?: active.duration)
                            if (ScrobbleManager.shouldScrobble(elapsed, effDur)) {
                                scrobbleTracker.markScrobbled(trackId)
                                lastSubmittedScrobbleSongId = trackId
                                ScrobbleManager.onTrackScrobbled(applicationContext, active, scrobbleTracker.trackStartedAtEpochSec)
                            }
                        }
                    }
                }
            }
        }

        if (!isPlayingNow || !isPlayerPrepared) return

        // 2. Nothing Glyph one-shot track-change cue (Flip-to-Glyph, >= 20% battery, no Battery Saver, no Android Auto)
        if (dev.azagra.music.BuildConfig.HAS_NOTHING_GLYPH && curTrack != null) {
            if (lastCarModeActive || !settingsManager.isNothingGlyphEnabled) {
                nothingGlyphController?.onPlaybackPaused()
            } else if (lastGlyphTrackId != curTrack.id) {
                lastGlyphTrackId = curTrack.id
                nothingGlyphController?.onTrackChanged(
                    isPlaying = true,
                    mode = settingsManager.nothingGlyphMode,
                )
            }
        }

        // 3. One-shot scheduled crossfade / automix trigger (only when enabled & not looping)
        val isLooping = mp.repeatMode == Player.REPEAT_MODE_ONE || playbackManager.shouldLoopCurrentSong()
        if (isLooping || isCrossfading || (!playbackManager.isCrossfade && !playbackManager.isAutomix)) {
            return
        }

        val currentPos = mp.currentPosition.coerceAtLeast(0L)
        val maxTriggerMs = if (settingsManager.isCrossfadeCustomDuration) {
            settingsManager.crossfadeDurationSeconds * 1000L
        } else {
            12_000L
        }
        if (duration <= maxTriggerMs) return

        val triggerPosMs = (duration - maxTriggerMs).coerceAtLeast(duration / 2L)
        val speed = mp.playbackParameters.speed.coerceAtLeast(0.25f)
        val delayMs = ((triggerPosMs - currentPos) / speed).toLong().coerceAtLeast(0L)

        monitorJob = serviceScope.launch {
            if (delayMs > 0L) delay(delayMs)
            val player = exoPlayer ?: return@launch
            if (!isPlayerPrepared || !player.isPlaying || isCrossfading) return@launch
            val pm = PlaybackManager.getInstance(applicationContext)
            if (player.repeatMode == Player.REPEAT_MODE_ONE || pm.shouldLoopCurrentSong()) return@launch
            if (!pm.isCrossfade && !pm.isAutomix) return@launch

            val posNow = player.currentPosition.coerceAtLeast(0L)
            val durNow = player.duration.takeIf { it != C.TIME_UNSET && it > 0L } ?: duration
            val remaining = (durNow - posNow).coerceIn(1L, maxTriggerMs)
            val nextSong = pm.getNextSong() ?: return@launch
            Log.d("MusicService", "Event-driven crossfade triggered with duration: $remaining ms")
            performCrossfade(nextSong, remaining)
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

                updateProcessorTrackContext(secondaryHiResDspProcessor, nextSong)
                applyReplayGainForSong(secondaryHiResDspProcessor, nextSong, allowRamp = false)
                sec.setWakeMode(resolveWakeModeForSong(nextSong))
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

                runSafeUnit("MusicService", "applySecondaryPlaybackParameters") {
                    val speed = playbackManager.playbackSpeed
                    val pitch = playbackManager.playbackPitch
                    if (speed != 1.0f || pitch != 1.0f) {
                        sec.playbackParameters = PlaybackParameters(speed, pitch)
                    }
                }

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

                val newSessionId = exoPlayer?.audioSessionId?.takeIf { it != C.AUDIO_SESSION_ID_UNSET && it > 0 }
                    ?: primaryRenderersFactory?.getActiveAudioSessionId()?.takeIf { it > 0 }
                    ?: 0
                if (newSessionId != 0) {
                    primaryAudioSessionId = newSessionId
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

                runSafeUnit("MusicService", "releaseSwappedPlayer") {
                    oldPlayer?.stop()
                    oldPlayer?.release()
                }

                isCrossfading = false
                playbackManager.isTransitioning = false
                activeSong = nextSong
                triedPathFallbackForActiveSong = false
                triedSinkResetForActiveSong = false
                exoPlayer?.setWakeMode(resolveWakeModeForSong(nextSong))
                updateProcessorTrackContext(primaryHiResDspProcessor, nextSong)
                applyReplayGainForSong(primaryHiResDspProcessor, nextSong, allowRamp = true)
                startCrossfadeMonitor()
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
            song.coverUrl.toUri()
        } else if (song.albumArtUri != null) {
            song.albumArtUri
        } else if (song.albumId > 0) {
            ContentUris.withAppendedId(("content://media/external/audio/albumart").toUri(), song.albumId)
        } else {
            song.uri
        }
        val request = ImageRequest.Builder(this)
            .data(artUri)
            .size(1024, 1024)
            .allowHardware(false)
            .build()

        val result = loader.execute(request)
        var bitmap = (result as? SuccessResult)?.image?.toBitmap()

        val scheme = song.uri.scheme?.lowercase()
        if (bitmap == null && scheme != "http" && scheme != "https" && scheme != "rtsp") {
            runSafeUnit("MusicService", "loadEmbeddedAlbumArt") {
                val retriever = MediaMetadataRetriever()
                try {
                    if (song.uri.scheme == "file" && song.path.isNotBlank() && java.io.File(song.path).exists()) {
                        retriever.setDataSource(song.path)
                    } else {
                        retriever.setDataSource(this, song.uri)
                    }
                    val pic = retriever.embeddedPicture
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
                } finally {
                    retriever.release()
                }
            }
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
            stopForeground(STOP_FOREGROUND_REMOVE)
            runSafeUnit("MusicService", "cancelNotification") {
                val notificationManager = getSystemService(NotificationManager::class.java)
                notificationManager?.cancel(1)
            }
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

    fun playWhenReadyState(): Boolean = try {
        when {
            isPlayerPrepared -> exoPlayer?.playWhenReady == true || exoPlayer?.isPlaying == true
            isSecondaryPrepared -> secondaryPlayer?.playWhenReady == true || secondaryPlayer?.isPlaying == true
            exoPlayer != null -> pendingStartPlayOnReady
            else -> false
        }
    } catch (_: Throwable) { false }

    fun sessionPlaybackState(hasSong: Boolean): Int = try {
        val player = exoPlayer
        when {
            !hasSong -> Player.STATE_IDLE
            player != null && isPlayerPrepared && player.playbackState == Player.STATE_ENDED -> Player.STATE_ENDED
            else -> Player.STATE_READY
        }
    } catch (_: Throwable) { if (hasSong) Player.STATE_READY else Player.STATE_IDLE }

    fun effectivePlaybackParameters(): PlaybackParameters = try {
        exoPlayer?.playbackParameters ?: run {
            val pm = PlaybackManager.getInstance(applicationContext)
            PlaybackParameters(pm.playbackSpeed, pm.playbackPitch)
        }
    } catch (_: Throwable) { PlaybackParameters.DEFAULT }

    fun currentPosition(): Int = try {
        if (isPlayerPrepared) exoPlayer?.currentPosition?.coerceAtLeast(0L)?.toInt() ?: 0 else 0
    } catch (_: Throwable) { 0 }

    fun duration(): Int = try {
        if (isPlayerPrepared) {
            exoPlayer?.duration?.takeIf { it != C.TIME_UNSET && it > 0L }?.toInt() ?: 0
        } else 0
    } catch (_: Throwable) { 0 }

    fun getAudioSessionId(): Int = try {
        val playerSession = exoPlayer?.audioSessionId?.takeIf { it != C.AUDIO_SESSION_ID_UNSET && it > 0 } ?: 0
        if (playerSession != 0) return playerSession
        val sinkSession = primaryRenderersFactory?.getActiveAudioSessionId()?.takeIf { it > 0 } ?: 0
        if (sinkSession != 0) return sinkSession
        if (exoPlayer != null) {
            primaryAudioSessionId.takeIf { it != C.AUDIO_SESSION_ID_UNSET && it > 0 } ?: 0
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
            updatePlaybackState()
        } catch (e: Throwable) {
            e.printStackTrace()
        }
    }

    fun seekTo(pos: Int) {
        val safePos = pos.toLong().coerceAtLeast(0L)
        if (!isPlayerPrepared) {
            val pm = PlaybackManager.getInstance(applicationContext)
            val song = activeSong ?: pm.currentSong
            if (song != null && exoPlayer == null) {
                restorePlayback(song, safePos, andPlay = pm.isPlaying)
                updatePlaybackState()
                updateWidget()
            }
            return
        }
        val durationMs = duration().toLong()
        val clampedPos = if (durationMs > 0L) safePos.coerceAtMost(durationMs) else safePos
        exoPlayer?.seekTo(clampedPos)
        scrobbleTracker.onSeek(playWhenReadyState())
        startCrossfadeMonitor()
        updatePlaybackState()
        updateWidget()
    }

    /** Seeks to position 0 without resuming playback. Called when queue ends naturally. */
    fun resetPlayerProgress() {
        isCrossfading = false
        PlaybackManager.getInstance(applicationContext).isTransitioning = false
        monitorJob?.cancel()

        runSafeUnit("MusicService", "resetPlayerPosition") {
            exoPlayer?.seekTo(0L)
        }
        runSafeUnit("MusicService", "pausePrimaryPlayer") {
            exoPlayer?.pause()
        }
        runSafeUnit("MusicService", "pauseSecondaryPlayer") {
            secondaryPlayer?.pause()
        }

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
            runSafeUnit("MusicService", "cancelNotification") {
                val notificationManager = getSystemService(NotificationManager::class.java)
                notificationManager?.cancel(1)
            }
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
            player.setWakeMode(resolveWakeModeForSong(song))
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

            runSafeUnit("MusicService", "scanGlobalLyricsDir") {
                val musicDir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MUSIC)
                val globalLyrics = File(musicDir, "Lyrics")
                if (globalLyrics.isDirectory) {
                    possibleLrcFiles.add(File(globalLyrics, "$baseName.lrc"))
                    possibleLrcFiles.add(File(globalLyrics, "$baseName.LRC"))
                }
            }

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
                var embeddedLyrics = retriever.extractMetadata(13 /* MediaMetadataRetriever.METADATA_KEY_LYRIC */)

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

    private fun bitmapToSafeByteArray(bitmap: Bitmap?): ByteArray? =
        notificationController.bitmapToSafeByteArray(bitmap)

    private fun syncCustomLayoutIfNeeded(force: Boolean = false) {
        val session = mediaSession ?: return
        val pm = PlaybackManager.getInstance(this)
        val currentKey = pm.isShuffle to (pm.currentSong?.isFavorite == true)
        if (!force && currentKey == lastAppliedCustomLayoutKey) return
        lastAppliedCustomLayoutKey = currentKey
        val customLayout = buildCustomLayout()
        session.setCustomLayout(customLayout)
        session.setMediaButtonPreferences(customLayout)
    }

    private fun updateMetadata(song: Song, art: android.graphics.Bitmap? = null) {
        ensureMediaSession()
        art?.let {
            musicPlayerAdapter?.currentArtworkData = bitmapToSafeByteArray(it)
        }
        musicPlayerAdapter?.notifyStateChanged()
        syncCustomLayoutIfNeeded()
        broadcastMediaMetadata(song, isPlaying())
    }

    private fun updatePlaybackState() {
        ensureMediaSession()
        musicPlayerAdapter?.notifyStateChanged()
        syncCustomLayoutIfNeeded()
        currentSong()?.let { broadcastMediaMetadata(it, isPlaying()) }
    }

    private fun broadcastMediaMetadata(song: Song?, isPlaying: Boolean) =
        notificationController.broadcastMediaMetadata(song, isPlaying)

    fun currentSong(): Song? {
        val pmSong = PlaybackManager.getInstance(this).currentSong
        val active = activeSong
        return if (active != null && pmSong != null && active.id == pmSong.id) {
            pmSong
        } else {
            active ?: pmSong
        }
    }

    private fun showNotification(song: Song, isPlaying: Boolean, art: android.graphics.Bitmap? = null, keepForeground: Boolean = false) =
        notificationController.showNotification(song, isPlaying, art, keepForeground)

    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        if (level >= android.content.ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN) {
            notificationController.invalidateWidgetArtCache()
            dev.azagra.music.widget.WidgetProgressRenderer.clearCache()
            ArtworkContentProvider.clearNegativeCache()
        }
        if (level >= android.content.ComponentCallbacks2.TRIM_MEMORY_RUNNING_CRITICAL) {
            androidAutoBrowseDelegate.clearDerivedCache()
        }
    }

    override fun onDestroy() {
        routeReconfigureJob?.cancel()
        remotePrepareDebounceJob?.cancel()
        LibraryCache.flushAllPendingWrites()
        activeSong = null
        becomingNoisyReceiver?.let { runCatching { unregisterReceiver(it) } }
        carModeReceiver?.let { runCatching { unregisterReceiver(it) } }
        carModeReceiver = null
        configChangedReceiver?.let { runCatching { unregisterReceiver(it) } }
        configChangedReceiver = null
        audioDeviceCallback?.let { runCatching { audioManager.unregisterAudioDeviceCallback(it) } }
        audioDeviceCallback = null
        autoResumeJob?.cancel()
        autoResumeJob = null
        bluetoothAudioInspector?.release()
        bluetoothAudioInspector = null
        analysisTrackListener?.let {
            AudioAnalysisManager.getInstance(applicationContext).removeOnTrackAnalyzedListener(it)
        }
        analysisTrackListener = null
        nothingGlyphController?.release()
        nothingGlyphController = null
        pauseTimeoutJob?.cancel()
        monitorJob?.cancel()
        scrobbleJob?.cancel()
        lastGlyphTrackId = null
        runSafeUnit("MusicService", "stopPlayersOnDestroy") {
            val pm = PlaybackManager.getInstance(applicationContext)
            pm.flushStatsNow()
            pm.savePlaybackState(wasPlaying = false)
            exoPlayer?.volume = 0f
            secondaryPlayer?.volume = 0f
            exoPlayer?.stop()
            secondaryPlayer?.stop()
        }
        effectTransitionJob?.cancel()
        spatialRampJob?.cancel()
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
            runSafeUnit("MusicService", "removeMediaSession") {
                removeSession(it)
            }
            it.release()
        }
        mediaSession = null
        lastAppliedCustomLayoutKey = null
        lastPublishedAaBadgeKey = null
        musicPlayerAdapter?.release()
        musicPlayerAdapter = null
        serviceScope.cancel()
        abandonAudioFocus()
        runSafeUnit("MusicService", "cancelNotificationOnDestroy") {
            val notificationManager = getSystemService(NotificationManager::class.java)
            notificationManager?.cancel(1)
        }
        super.onDestroy()
    }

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
                if (useSoftwareGraphicEqFallback) {
                    updateHiResDspSettings()
                }
                syncAudioEngineForEffectsIfNeeded()
            }
        } else {
            effectTransitionJob?.cancel()
            loadSoftwareGraphicEqBandsFromSettings()
            if (useSoftwareGraphicEqFallback) {
                updateHiResDspSettings()
                return
            }
            if (syncAudioEngineForEffectsIfNeeded()) return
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
        if (band in 0..4) {
            softwareGraphicEqBandsMb[band.toInt()] = level
        }
        try {
            val eq = ensureEqualizerForUi()
            if (eq != null) {
                eq.setBandLevel(band, level)
                secondaryEqualizer?.setBandLevel(band, level)
            } else if (useSoftwareGraphicEqFallback) {
                updateHiResDspSettings()
            }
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
                if (useSoftwareGraphicEqFallback) {
                    updateHiResDspSettings()
                }
                syncAudioEngineForEffectsIfNeeded()
            }
        } else {
            effectTransitionJob?.cancel()
            if (useSoftwareGraphicEqFallback) {
                updateHiResDspSettings()
                return
            }
            if (syncAudioEngineForEffectsIfNeeded()) return
            val sessionId = getAudioSessionId()
            if (bassBoost == null && sessionId != 0) {
                val created = initBassBoost(sessionId, false, true)
                if (created == null) {
                    useSoftwareGraphicEqFallback = true
                    updateHiResDspSettings()
                    return
                }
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
                syncAudioEngineForEffectsIfNeeded()
            }
        } else {
            effectTransitionJob?.cancel()
            if (syncAudioEngineForEffectsIfNeeded()) return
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
                syncAudioEngineForEffectsIfNeeded()
            }
        } else {
            effectTransitionJob?.cancel()
            if (syncAudioEngineForEffectsIfNeeded()) return
            val sessionId = getAudioSessionId()
            if (dynamicsEffect == null && sessionId != 0) {
                dynamicsEffect = DynamicsEffect().apply {
                    setup(sessionId, false, preset)
                }
            } else {
                dynamicsEffect?.setPreset(preset)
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
                syncAudioEngineForEffectsIfNeeded()
            }
        } else {
            effectTransitionJob?.cancel()
            if (syncAudioEngineForEffectsIfNeeded()) return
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
                    syncAudioEngineForEffectsIfNeeded()
                }
                currentSpatialStrength = 0.toShort()
            } else {
                if (syncAudioEngineForEffectsIfNeeded()) return@launch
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

    private fun startWidgetUpdateTimer() = notificationController.startWidgetUpdateTimer()

    private fun stopWidgetUpdateTimer() = notificationController.stopWidgetUpdateTimer()

    private fun updateWidget() = notificationController.updateWidget()

    private fun getOutputIconRes(): Int = audioRoutingController.getOutputIconRes()

    private fun getOutputName(): String = audioRoutingController.getOutputName()
}
