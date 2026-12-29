package dev.azagra.music.tools

import dev.azagra.music.library.MetadataManager
import dev.azagra.music.library.MusicProvider
import dev.azagra.music.playback.PlaybackStateSaver
import dev.azagra.music.playback.PlaybackUiState
import dev.azagra.music.playback.SavedPlaybackState
import android.content.*
import dev.azagra.music.core.PowerPolicy
import dev.azagra.music.core.runSafeUnit
import android.content.IntentFilter
import android.os.Build
import android.util.Log
import android.os.IBinder
import androidx.annotation.OptIn
import androidx.core.content.ContextCompat
import dev.azagra.music.R
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import android.media.AudioDeviceInfo
import android.media.AudioManager
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bluetooth
import androidx.compose.material.icons.filled.Headphones
import androidx.compose.material.icons.filled.Speaker
import androidx.compose.ui.graphics.vector.ImageVector
import android.media.audiofx.Visualizer
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.snapshots.Snapshot
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.*
import java.util.Calendar
import kotlin.math.abs
import dev.azagra.music.playback.QueueManager
import dev.azagra.music.audio.BluetoothCodecInfo
import dev.azagra.music.audio.HiResDspAudioProcessor
import dev.azagra.music.audio.OutputConfiguration
import dev.azagra.music.audio.ParametricEqPresets

data class AudioDeviceOption(
    val id: Int,
    val name: String,
    val typeLabel: String,
)

class PlaybackManager private constructor(private val context: Context) {
    private val settings = SettingsManager.getInstance(context)
    private var musicService: MusicService? = null
    private var isBound = false
    var pendingPlaySong: Song? = null
        internal set
    private var pendingRestoreSong: Song? = null
    private var pendingRestorePosition: Long = 0L
    private var pendingRestorePlay: Boolean = false
    var currentSong by mutableStateOf<Song?>(null)
        private set
    var isPlaying by mutableStateOf(false)
        private set
    var currentLyrics by mutableStateOf<String?>(null)
        private set
    var activePlaylist by mutableStateOf<List<Song>>(emptyList())
        private set
    var activePlaylistId by mutableStateOf<Long?>(null)
        private set
    var queueSections: List<QueuedSection> = emptyList()
    var activeCategory by mutableStateOf<String?>(settings.activeCategory)
        private set
    var activePlaylistName by mutableStateOf<String?>(null)
        internal set
    private var shuffledIndices: List<Int> = emptyList()
    private var currentShufflePosition: Int = -1
    
    var sortOption by mutableStateOf(settings.sortOption)
        private set
    var isSortAscending by mutableStateOf(settings.isSortAscending)
        private set

    var isShuffle by mutableStateOf(settings.isShuffle)
    var isCrossfade by mutableStateOf(settings.isCrossfade)
    var isAutomix by mutableStateOf(settings.isAutomix)
    var repeatMode by mutableIntStateOf(settings.repeatMode) // 0: Off, 1: One, 2: All
    var isQueueFinished by mutableStateOf(false) // true when last song ended naturally
    var isTransitioning by mutableStateOf(false) 
    
    val recentlyPlayed = mutableStateListOf<Song>() 
    
    var isEqEnabled by mutableStateOf(settings.isEqEnabled)
        private set
    var eqBandsCount: Short by mutableStateOf(0)
        private set
    var eqBandsRange: ShortArray? by mutableStateOf(null)
        private set
    var isBassBoostEnabled by mutableStateOf(settings.isBassBoostEnabled)
        private set
    var isSpatialAudioEnabled by mutableStateOf(settings.isSpatialAudioEnabled)
        private set
    var outputConfiguration by mutableStateOf<OutputConfiguration?>(null)
        private set
    var isDirectOutputActive by mutableStateOf(false)
        private set

    var isFloatEqEnabled by mutableStateOf(settings.isFloatEqEnabled)
        private set
    var floatEqPresetId by mutableStateOf(settings.floatEqPresetId)
        private set
    var floatEqGains by mutableStateOf(HiResDspAudioProcessor.parseBandsCsv(settings.floatEqBandsCsv).toList())
        private set
    var isFloatEqAutoPreamp by mutableStateOf(settings.isFloatEqAutoPreamp)
        private set
    var crossfeedMode by mutableIntStateOf(settings.crossfeedMode)
        private set
    var isDitherEnabled by mutableStateOf(settings.isDitherEnabled)
    var lossyHeadroomDb by mutableFloatStateOf(settings.lossyHeadroomDb)
    var replayGainMode by mutableIntStateOf(settings.replayGainMode)
    var replayGainTargetLufs by mutableFloatStateOf(settings.replayGainTargetLufs)
    var replayGainPreventClipping by mutableStateOf(settings.replayGainPreventClipping)
    var replayGainAnalyzeOnlyCharging by mutableStateOf(settings.replayGainAnalyzeOnlyCharging)
        private set
    var isSmartOutputRoutingEnabled by mutableStateOf(settings.isSmartOutputRoutingEnabled)
        private set
    var isAutoCarEqEnabled by mutableStateOf(settings.isAutoCarEqEnabled)
        private set
    var isRemoteRawLosslessEnabled by mutableStateOf(settings.isRemoteRawLosslessEnabled)
        private set
    var preferredAudioDeviceId by mutableIntStateOf(settings.preferredAudioDeviceId)
        private set
    var isCarModeActive by mutableStateOf(false)
        private set
    var bluetoothCodecInfo by mutableStateOf<BluetoothCodecInfo?>(null)
        private set

    val isHiResDspActive: Boolean
        get() = (isFloatEqEnabled && floatEqGains.any { abs(it) > 0.05f }) ||
            (crossfeedMode != HiResDspAudioProcessor.CROSSFEED_OFF && !isCarModeActive) ||
            (isCarModeActive && isAutoCarEqEnabled)

    private var frontQueueInsertCount = 0
    private var bassBoostOffset: Short = 0

    val playbackStateSaver = PlaybackStateSaver(
        context.getSharedPreferences("music_state", Context.MODE_PRIVATE)
    )
    var stateRestored by mutableStateOf(false)
        private set

    fun resetQueueCounts() {
        frontQueueInsertCount = 0
    }

    fun refreshActivePlaylist(newSongs: List<Song>) {
        if (activePlaylistId == null) return
        activePlaylist = newSongs
        if (isShuffle) {
            updateShuffledQueue(keepCurrentFirst = true)
        }
    }

    fun savePlaybackState(wasPlaying: Boolean = isPlaying) {
        val current = currentSong ?: return
        val pos = musicService?.currentPosition()?.toLong() ?: 0L
        val currentId = current.id
        val qIds = activePlaylist.map { it.id }
        val pId = activePlaylistId
        val pName = activePlaylistName
        val pCat = activeCategory
        val sIndices = if (isShuffle) shuffledIndices else emptyList()
        val sPos = if (isShuffle) currentShufflePosition else -1
        val fCount = frontQueueInsertCount
        val qSec = queueSections

        managerScope.launch(Dispatchers.IO) {
            playbackStateSaver.save(
                SavedPlaybackState(
                    currentSongId = currentId,
                    playbackPositionMs = pos,
                    queueIds = qIds,
                    playlistId = pId,
                    playlistName = pName,
                    playlistCategory = pCat,
                    shuffledIndices = sIndices,
                    shufflePosition = sPos,
                    frontQueueInsertCount = fCount,
                    wasPlaying = wasPlaying,
                    queueSections = qSec,
                    savedSong = current
                )
            )
        }
    }

    fun restorePlaybackState(songs: List<Song> = emptyList()) {
        val svc = musicService
        val canHydrateTruncatedQueue = songs.isNotEmpty() && activePlaylist.size <= 1 && currentSong != null
        // If music is already playing or actively loaded in service, NEVER overwrite with old disk state
        // unless we are only hydrating a previously truncated 1-song queue (e.g. remote library just loaded).
        if (!canHydrateTruncatedQueue) {
            if (isPlaying || svc?.isPlaying() == true) {
                stateRestored = true
                return
            }
            if (currentSong != null && svc?.hasPlayer() == true) {
                stateRestored = true
                return
            }
        }

        val saved = playbackStateSaver.restore() ?: run {
            stateRestored = true
            return
        }
        if (saved.currentSongId == -1L && saved.savedSong == null) {
            stateRestored = true
            return
        }
        val songPool = if (songs.isNotEmpty()) {
            songs
        } else {
            val local = MusicProvider(context).getCachedSongs()
            val remote: List<Song> = runCatching {
                dev.azagra.music.providers.ProvidersManager.getInstance(context)
                    .providers
                    .value
                    .flatMap { provider ->
                        dev.azagra.music.providers.RemoteLibraryRepository.getCachedRemoteSongs(context, provider.id)
                    }
            }.getOrDefault(emptyList())
            if (remote.isEmpty()) local else local + remote
        }
        val songPoolById = songPool.associateBy { it.id }
        val restoredSongs = if (songPoolById.isNotEmpty()) {
            saved.queueIds.mapNotNull { id -> songPoolById[id] }
        } else emptyList()

        val restoredCurrent = (if (songPoolById.isNotEmpty()) songPoolById[saved.currentSongId] else null)
            ?: saved.savedSong
            ?: restoredSongs.firstOrNull()

        if (restoredCurrent == null) {
            stateRestored = true
            return
        }

        val finalQueue = if (restoredSongs.isNotEmpty()) {
            restoredSongs
        } else {
            listOf(restoredCurrent)
        }

        if (canHydrateTruncatedQueue) {
            if (restoredSongs.size > 1 && restoredSongs.any { it.id == currentSong?.id }) {
                activePlaylist = finalQueue
                if (isShuffle) {
                    val validIndices = saved.shuffledIndices.filter { it < finalQueue.size }
                    if (validIndices.isNotEmpty()) {
                        shuffledIndices = validIndices
                        currentShufflePosition = saved.shufflePosition.coerceIn(0, validIndices.size - 1)
                    } else {
                        updateShuffledQueue(keepCurrentFirst = true)
                    }
                }
                svc?.syncGaplessNextTrack()
            }
            stateRestored = true
            return
        }

        // Read shuffle preference for this playlist
        val plId = saved.playlistId
        val shuffle = if (plId != null) settings.getPlaylistShuffle(plId) else settings.isShuffle

        if (currentSong == null) {
            currentSong = restoredCurrent
        }
        if (activePlaylist.isEmpty()) {
            activePlaylist = finalQueue
        } else if (songs.isNotEmpty() && activePlaylist.size <= 1 && restoredSongs.isNotEmpty()) {
            activePlaylist = finalQueue
        }
        activePlaylistId = saved.playlistId
        activePlaylistName = saved.playlistName
        queueSections = saved.queueSections
        if (saved.playlistCategory != null) {
            activeCategory = saved.playlistCategory
            settings.activeCategory = saved.playlistCategory
        }

        isShuffle = shuffle

        if (shuffle && saved.shuffledIndices.isNotEmpty()) {
            // Validate and restore shuffled indices
            val validIndices = saved.shuffledIndices.filter { it < finalQueue.size }
            if (validIndices.isNotEmpty()) {
                shuffledIndices = validIndices
                currentShufflePosition = saved.shufflePosition.coerceIn(0, validIndices.size - 1)
            } else {
                updateShuffledQueue(keepCurrentFirst = false)
            }
        } else {
            updateShuffledQueue(keepCurrentFirst = false)
        }

        frontQueueInsertCount = saved.frontQueueInsertCount
        isQueueFinished = false
        if (svc?.isPlaying() == true) {
            isPlaying = true
        } else if (!isPlaying) {
            isPlaying = false
        }
        stateRestored = true

        // If music is already playing in service, do NOT disrupt it
        if (svc?.isPlaying() == true || svc?.hasPlayer() == true) {
            return
        }

        // Restore playback position (always paused — user taps play to resume)
        try {
            if (svc != null) {
                svc.restorePlayback(currentSong ?: restoredCurrent, saved.playbackPositionMs, andPlay = false)
            } else {
                pendingRestoreSong = currentSong ?: restoredCurrent
                pendingRestorePosition = saved.playbackPositionMs
                pendingRestorePlay = false
            }
        } catch (e: Exception) {
            Log.e("PlaybackManager", "Error restoring playback state: ${e.message}", e)
        }
        preloadSurroundingArtwork()
    }

    var playbackSpeed by mutableFloatStateOf(settings.playbackSpeed)
        private set
    var playbackPitch by mutableFloatStateOf(settings.playbackPitch)
        private set
    var isTuning432 by mutableStateOf(settings.isTuning432)
        private set
    var reverbPreset by mutableIntStateOf(if (settings.isSpatialAudioEnabled) settings.reverbPreset else 0)
        private set
    var balance by mutableFloatStateOf(settings.balance)
        private set
    var dynamicsPreset by mutableIntStateOf(settings.dynamicsPreset)
        private set
    var isLoudnessEnabled by mutableStateOf(settings.isLoudnessEnabled)
        private set
    var loudnessGain by mutableIntStateOf(settings.loudnessGain)
        private set
    var eqBandLevels by mutableStateOf(
        settings.eqBandLevels.split(",")
            .mapNotNull { it.toShortOrNull() }
    )
    var activeEqPresetName by mutableStateOf(settings.activeEqPresetName)
        private set

    var dailyListeningTime by mutableLongStateOf(settings.dailyListeningTime)
        private set

    private val managerScope = CoroutineScope(Dispatchers.Main + SupervisorJob())
    private var statsJob: Job? = null
    private var pendingStatsTimeMs: Long = 0
    
    var sleepTimerMinutes by mutableIntStateOf(0) // 0 means off
    var sleepTimerRemainingMs by mutableLongStateOf(0L)
        private set
    var sleepTimerEndOfTrack by mutableStateOf(false)
        private set
    var isSleepTimerFadeOutEnabled by mutableStateOf(settings.isSleepTimerFadeOutEnabled)
        private set
    private var sleepTimerJob: Job? = null

    var isAutoResumeBluetoothEnabled by mutableStateOf(settings.isAutoResumeBluetoothEnabled)
        private set
    var isAutoResumeAndroidAutoEnabled by mutableStateOf(settings.isAutoResumeAndroidAutoEnabled)
        private set
    var autoResumeDelaySeconds by mutableIntStateOf(settings.autoResumeDelaySeconds)
        private set
    var remoteAudioCacheSizeMb by mutableIntStateOf(settings.remoteAudioCacheSizeMb)
        private set
    var isSubsonicSyncEnabled by mutableStateOf(settings.isSubsonicSyncEnabled)
        private set
    var isScrobbleBroadcastEnabled by mutableStateOf(settings.isScrobbleBroadcastEnabled)
        private set
    var listenBrainzToken by mutableStateOf(settings.listenBrainzToken)
        private set
    var lastFmUsername by mutableStateOf(settings.lastFmUsername)
        private set
    var isLastFmConnected by mutableStateOf(settings.lastFmSessionKey.isNotBlank())
        private set
    var isNothingGlyphEnabled by mutableStateOf(settings.isNothingGlyphEnabled)
        private set
    var nothingGlyphMode by mutableIntStateOf(settings.nothingGlyphMode)
        private set

    // Visualizer
    var isFullPlayerVisualizerEnabled by mutableStateOf(settings.isFullPlayerVisualizerEnabled)
    var isMiniPlayerVisualizerEnabled by mutableStateOf(settings.isMiniPlayerVisualizerEnabled)
    
    // Cover Lyrics
    var showCoverLyrics by mutableStateOf(settings.showCoverLyrics)

    init {
        if (!settings.isSpatialAudioEnabled && settings.reverbPreset != 0) {
            settings.reverbPreset = 0
        }
    }

    fun toggleCoverLyrics() {
        val next = !showCoverLyrics
        showCoverLyrics = next
        settings.showCoverLyrics = next
    }

    fun setCoverLyricsShowing(showing: Boolean) {
        showCoverLyrics = showing
        settings.showCoverLyrics = showing
    }
    
    private val _visualizerData = MutableStateFlow(FloatArray(48) { 0.1f })
    val visualizerData = _visualizerData.asStateFlow()
    private var visualizer: Visualizer? = null
    private var lastMagnitudes = FloatArray(48) { 0.1f }
    private val smoothingFactor = 1f // 0.7f for very fast and reactive movement

    private val _favoriteChanged = MutableSharedFlow<Pair<Long, Boolean>>(extraBufferCapacity = 1)
    val favoriteChanged: SharedFlow<Pair<Long, Boolean>> = _favoriteChanged.asSharedFlow()

    private val _refreshNotification = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
    val refreshNotification: SharedFlow<Unit> = _refreshNotification.asSharedFlow()




    // Audio Output Monitoring
    var currentOutputName by mutableStateOf(context.getString(R.string.output_speaker))

    init {
        managerScope.launch {
            PowerPolicy.state.collect {
                if (!canRunVisualizer()) {
                    stopVisualizer()
                } else if (visualizer == null && isPlaying) {
                    startVisualizer()
                }
            }
        }
    }

    private fun buildUiState(): PlaybackUiState {
        val range = eqBandsRange
        return PlaybackUiState(
            currentSong = currentSong,
            isPlaying = isPlaying,
            activePlaylist = activePlaylist,
            activePlaylistId = activePlaylistId,
            activePlaylistName = activePlaylistName,
            activeCategory = activeCategory,
            isShuffle = isShuffle,
            repeatMode = repeatMode,
            isCrossfade = isCrossfade,
            isAutomix = isAutomix,
            isQueueFinished = isQueueFinished,
            isTransitioning = isTransitioning,
            currentLyrics = currentLyrics,
            stateRestored = stateRestored,
            isEqEnabled = isEqEnabled,
            eqBandsCount = eqBandsCount,
            eqMinBandLevel = range?.getOrNull(0) ?: -1500,
            eqMaxBandLevel = range?.getOrNull(1) ?: 1500,
            hasEqBandRange = range != null && range.size >= 2,
            eqBandLevels = eqBandLevels,
            activeEqPresetName = activeEqPresetName,
            isBassBoostEnabled = isBassBoostEnabled,
            isSpatialAudioEnabled = isSpatialAudioEnabled,
            reverbPreset = reverbPreset,
            dynamicsPreset = dynamicsPreset,
            isLoudnessEnabled = isLoudnessEnabled,
            loudnessGain = loudnessGain,
            isFloatEqEnabled = isFloatEqEnabled,
            floatEqPresetId = floatEqPresetId,
            floatEqGains = floatEqGains,
            isFloatEqAutoPreamp = isFloatEqAutoPreamp,
            crossfeedMode = crossfeedMode,
            isDitherEnabled = isDitherEnabled,
            isHiResDspActive = isHiResDspActive,
            outputConfiguration = outputConfiguration,
            isDirectOutputActive = isDirectOutputActive,
            bluetoothCodecInfo = bluetoothCodecInfo,
            isCarModeActive = isCarModeActive,
            preferredAudioDeviceId = preferredAudioDeviceId,
            currentOutputName = currentOutputName,
            playbackSpeed = playbackSpeed,
            playbackPitch = playbackPitch,
            isTuning432 = isTuning432,
            balance = balance,
            sleepTimerMinutes = sleepTimerMinutes,
            sleepTimerRemainingMs = sleepTimerRemainingMs,
            sleepTimerEndOfTrack = sleepTimerEndOfTrack,
        )
    }

    val uiState: StateFlow<PlaybackUiState> by lazy {
        val initialState = Snapshot.withoutReadObservation { buildUiState() }
        snapshotFlow { buildUiState() }
            .stateIn(managerScope, SharingStarted.Eagerly, initialState)
    }
    var currentOutputIcon by mutableStateOf(Icons.Default.Speaker)
    var currentVolumePercent by mutableFloatStateOf(0f)
    val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager

    private val volumeReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent?.action == "android.media.VOLUME_CHANGED_ACTION") {
                updateVolumeState()
            }
        }
    }

    private fun updateVolumeState() {
        val max = audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
        val current = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC)
        currentVolumePercent = if (max > 0) current.toFloat() / max else 0f
    }

    private val audioDeviceCallback = object : android.media.AudioDeviceCallback() {
        override fun onAudioDevicesAdded(addedDevices: Array<out AudioDeviceInfo>?) {
            updateAudioOutput()
        }
        override fun onAudioDevicesRemoved(removedDevices: Array<out AudioDeviceInfo>?) {
            updateAudioOutput()
        }
    }

    private val connection = object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName?, service: IBinder?) {
            val binder = service as MusicService.MusicBinder
            musicService = binder.getService()
            isBound = true

            val svc = musicService
            svc?.applySmartRoutingAndCarMode()
            if (svc != null && (svc.isPlaying() || svc.hasPlayer())) {
                // If service is already active, cancel any pending restore that would pause or overwrite it
                pendingRestoreSong = null
                val svcSong = svc.currentSong()
                if (svcSong != null) {
                    currentSong = svcSong
                }
                isPlaying = svc.isPlaying()
                stateRestored = true
                svc.syncGaplessNextTrack()
                refreshEqState()
            } else {
                pendingRestoreSong?.let { song ->
                    try {
                        musicService?.restorePlayback(song, pendingRestorePosition, pendingRestorePlay)
                    } catch (e: Exception) {
                        Log.e("PlaybackManager", "Error restoring pending playback: ${e.message}", e)
                    }
                    pendingRestoreSong = null
                }
            }

            pendingPlaySong?.let { 
                try {
                    musicService?.playSong(it)
                } catch (e: Exception) {
                    Log.e("PlaybackManager", "Error playing pending song: ${e.message}", e)
                }
                pendingPlaySong = null
            }
        }

        override fun onServiceDisconnected(name: ComponentName?) {
            musicService = null
            isBound = false
        }
    }

    companion object {
        private const val DEFAULT_EQ_BANDS_COUNT: Short = 5
        private val DEFAULT_EQ_BAND_RANGE = shortArrayOf(-1500, 1500)
        private val DEFAULT_EQ_CENTER_FREQS = intArrayOf(60000, 230000, 910000, 3600000, 14000000)
        private val FALLBACK_EQ_PRESETS: List<Pair<String, ShortArray>> = listOf(
            "Normal" to shortArrayOf(300, 0, 0, 0, 300),
            "Classical" to shortArrayOf(500, 300, -200, 400, 400),
            "Dance" to shortArrayOf(600, 0, 200, 400, 100),
            "Flat" to shortArrayOf(0, 0, 0, 0, 0),
            "Folk" to shortArrayOf(300, 0, 0, 200, -100),
            "Heavy Metal" to shortArrayOf(400, 100, 900, 300, 0),
            "Hip Hop" to shortArrayOf(500, 300, 0, 100, 300),
            "Jazz" to shortArrayOf(400, 200, -200, 200, 500),
            "Pop" to shortArrayOf(-100, 200, 500, 100, -200),
            "Rock" to shortArrayOf(500, 300, -100, 300, 500),
        )

        @Volatile
        private var INSTANCE: PlaybackManager? = null

        fun getInstance(context: Context): PlaybackManager {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Snapshot.withoutReadObservation {
                    PlaybackManager(context.applicationContext).also {
                        INSTANCE = it
                        it.bindService()
                        it.initAudioOutputMonitoring()
                    }
                }
            }
        }
    }

    private fun initAudioOutputMonitoring() {
        audioManager.registerAudioDeviceCallback(audioDeviceCallback, null)
        updateAudioOutput()
        updateVolumeState()
        val filter = IntentFilter("android.media.VOLUME_CHANGED_ACTION")
        runCatching {
            ContextCompat.registerReceiver(context, volumeReceiver, filter, ContextCompat.RECEIVER_EXPORTED)
        }
    }

    private fun updateAudioOutput() {
        musicService?.onAudioOutputDeviceChanged()
        val devices = audioManager.getDevices(AudioManager.GET_DEVICES_OUTPUTS)
        // Priority: Bluetooth A2DP/BLE > Wired/USB > Bluetooth SCO > Speaker
        val bestDevice: AudioDeviceInfo? = devices.firstOrNull {
            it.type == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP ||
                it.type == AudioDeviceInfo.TYPE_BLE_HEADSET ||
                it.type == AudioDeviceInfo.TYPE_BLE_SPEAKER
        } ?: devices.firstOrNull {
            it.type == AudioDeviceInfo.TYPE_WIRED_HEADPHONES ||
                it.type == AudioDeviceInfo.TYPE_WIRED_HEADSET ||
                it.type == AudioDeviceInfo.TYPE_USB_HEADSET ||
                it.type == AudioDeviceInfo.TYPE_USB_DEVICE
        } ?: devices.firstOrNull {
            it.type == AudioDeviceInfo.TYPE_BLUETOOTH_SCO
        }

        if (bestDevice != null) {
            val isBt = bestDevice.type == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP ||
                bestDevice.type == AudioDeviceInfo.TYPE_BLE_HEADSET ||
                bestDevice.type == AudioDeviceInfo.TYPE_BLE_SPEAKER ||
                bestDevice.type == AudioDeviceInfo.TYPE_BLUETOOTH_SCO
            currentOutputName = if (isBt) {
                context.getString(R.string.output_bluetooth)
            } else {
                context.getString(R.string.output_headphones)
            }
            currentOutputIcon = if (isBt) {
                Icons.Default.Bluetooth
            } else {
                Icons.Default.Headphones
            }
        } else {
            currentOutputName = context.getString(R.string.output_speaker)
            currentOutputIcon = Icons.Default.Speaker
        }
    }

    private fun bindService() {
        Intent(context, MusicService::class.java).also { intent ->
            context.bindService(intent, connection, Context.BIND_AUTO_CREATE)
        }
    }

    fun play(song: Song, playlist: List<Song> = emptyList(), playlistId: Long? = null, playlistName: String? = null, category: String? = null, fromQueue: Boolean = false, shuffleMode: Boolean? = null, sections: List<QueuedSection> = emptyList()) {
        flushPendingStats()
        currentSong?.let { old ->
            if (old.id != song.id) {
                if (recentlyPlayed.any { it.id == old.id }) {
                    recentlyPlayed.removeAll { it.id == old.id }
                }
                recentlyPlayed.add(0, old)
                if (recentlyPlayed.size > 50) recentlyPlayed.removeAt(recentlyPlayed.size - 1)
            }
        }
        currentSong = song
        isPlaying = true
        try {
            dev.azagra.music.ai.MusicAiEngine.getInstance(context).onSongStarted(song)
        } catch (e: Exception) {
            Log.e("PlaybackManager", "Error reporting AI onSongStarted: ${e.message}", e)
        }
        if (playlist.isNotEmpty() && (playlist != activePlaylist || activePlaylist.isEmpty() || playlistId != activePlaylistId)) {
            queueSections = sections
            activePlaylist = playlist
            activePlaylistId = playlistId
            activePlaylistName = playlistName
            resetQueueCounts()
            
            if (category != null) {
                activeCategory = category
                settings.activeCategory = category
            }

            // Sync shuffle state for this playlist/context
            if (playlistId != null) {
                isShuffle = shuffleMode ?: settings.getPlaylistShuffle(playlistId)
                if (shuffleMode != null && settings.getPlaylistShuffle(playlistId) != shuffleMode) {
                    settings.setPlaylistShuffle(playlistId, shuffleMode)
                }
            } else {
                isShuffle = shuffleMode ?: settings.isShuffle
                if (shuffleMode != null) settings.isShuffle = shuffleMode
            }
            
            if (isShuffle) {
                updateShuffledQueue()
            }
        } else if (!fromQueue && playlist.isNotEmpty() && isShuffle) {
            // Clicked from a playlist that is already active
            updateShuffledQueue()
        }
        
        isQueueFinished = false
        settings.lastPlayedSongId = song.id
        
        startStatsTracking()
        // Ensure currentShufflePosition is updated
        if (isShuffle && (shuffledIndices.size != activePlaylist.size)) {
            updateShuffledQueue()
        } else if (isShuffle && shuffledIndices.isNotEmpty()) {
            val idx = activePlaylist.indexOfFirst { it.id == song.id }
            if (idx != -1) {
                if (fromQueue) {
                    val posInShuffle = shuffledIndices.indexOf(idx)
                    if (posInShuffle != -1 && posInShuffle > currentShufflePosition) {
                        val mutableShuffle = shuffledIndices.toMutableList()
                        mutableShuffle.removeAt(posInShuffle)
                        currentShufflePosition++
                        mutableShuffle.add(currentShufflePosition, idx)
                        shuffledIndices = mutableShuffle
                    } else {
                        currentShufflePosition = posInShuffle
                    }
                } else {
                    currentShufflePosition = shuffledIndices.indexOf(idx)
                }
            }
        }

        // Ensure service is started as a foreground service
        Intent(context, MusicService::class.java).also { intent ->
            intent.data = song.uri
            intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            context.startForegroundService(intent)
        }

        if (musicService != null) {
            try {
                musicService?.playSong(song)
                startVisualizer()
            } catch (e: Exception) {
                Log.e("PlaybackManager", "Error calling playSong on musicService: ${e.message}", e)
            }
        } else {
            pendingPlaySong = song
        }
        
        // Record stat: New Play
        updatePlaybackStats("SONG", "SONG_${song.id}", incrementCount = true)
        val trimmedArtist = song.artist.trim()
        if (trimmedArtist.isNotBlank() && !trimmedArtist.equals("<unknown>", ignoreCase = true)) {
            updatePlaybackStats("ARTIST", "ARTIST_$trimmedArtist", incrementCount = true)
        }
        val genre = song.genre?.trim()
        if (!genre.isNullOrEmpty() && !genre.equals("<unknown>", ignoreCase = true) && !genre.equals("unknown", ignoreCase = true)) {
            updatePlaybackStats("GENRE", "GENRE_$genre", incrementCount = true)
        }

        savePlaybackState(wasPlaying = true)
        preloadSurroundingArtwork()
    }

    fun canRunVisualizer(): Boolean {
        val visualizerEnabled = isFullPlayerVisualizerEnabled || isMiniPlayerVisualizerEnabled
        val hasPerm = androidx.core.content.ContextCompat.checkSelfPermission(
            context,
            android.Manifest.permission.RECORD_AUDIO
        ) == android.content.pm.PackageManager.PERMISSION_GRANTED
        val isMusicPlaying = isPlaying || (musicService?.isPlaying() == true)
        return PowerPolicy.state.value.canRunVisualizer(
            hasRecordAudioPermission = hasPerm,
            visualizerSettingEnabled = visualizerEnabled,
            isPlaying = isMusicPlaying,
        )
    }

    fun startVisualizer() {
        if (!canRunVisualizer()) {
            stopVisualizer()
            return
        }

        val sessionId = musicService?.getAudioSessionId() ?: 0
        if (sessionId == 0) return

        try {
            runSafeUnit("PlaybackManager", "releasePreviousVisualizer") {
                visualizer?.enabled = false
                visualizer?.release()
            }
            visualizer = null

            visualizer = Visualizer(sessionId).apply {
                val range = Visualizer.getCaptureSizeRange()
                captureSize = 512.coerceIn(range[0], range[1])
                // Cap capture rate to <= 20 Hz (20,000 mHz) and capture FFT only (halves HAL work)
                val targetRateMHz = minOf(Visualizer.getMaxCaptureRate(), 20_000)

                setDataCaptureListener(object : Visualizer.OnDataCaptureListener {
                    override fun onWaveFormDataCapture(v: Visualizer?, data: ByteArray?, samplingRate: Int) = Unit
                    override fun onFftDataCapture(v: Visualizer?, data: ByteArray?, samplingRate: Int) {
                        processVisualizerData(data, isFft = true)
                    }
                }, targetRateMHz, false, true)
                enabled = true
            }
        } catch (e: Exception) {
            Log.e("PlaybackManager", "Error starting visualizer", e)
        }
    }

    private fun processVisualizerData(data: ByteArray?, isFft: Boolean) {
        if (data == null || data.isEmpty()) return
        val barCount = 48
        val newMagnitudes = FloatArray(barCount)

        if (isFft) {
            // Check if FFT has non-zero data (many Android HALs return all zeros in offload mode)
            val hasSignal = data.any { it.toInt() != 0 }
            if (!hasSignal) return // Let waveform data capture handle it

            val step = maxOf(1, (data.size / 2) / barCount)
            for (i in 0 until barCount) {
                val idx = (i * step) * 2 + 2
                if (idx + 1 >= data.size) break
                val r = data[idx].toFloat()
                val im = data[idx + 1].toFloat()
                val mag = Math.hypot(r.toDouble(), im.toDouble()).toFloat()
                val normalized = (mag / 32f).coerceIn(0.08f, 1.2f)
                newMagnitudes[i] = lastMagnitudes[i] + smoothingFactor * (normalized - lastMagnitudes[i])
            }
            lastMagnitudes = newMagnitudes
            _visualizerData.value = newMagnitudes
        } else {
            // Raw PCM waveform: 8-bit unsigned (0..255), 128 is center/silence
            val chunkSize = data.size / barCount
            if (chunkSize <= 0) return
            for (i in 0 until barCount) {
                var maxDev = 0f
                val start = i * chunkSize
                val end = minOf(start + chunkSize, data.size)
                for (j in start until end) {
                    val sample = (data[j].toInt() and 0xFF) - 128
                    val abs = Math.abs(sample).toFloat()
                    if (abs > maxDev) maxDev = abs
                }
                val normalized = (maxDev / 48f).coerceIn(0.08f, 1.2f)
                newMagnitudes[i] = lastMagnitudes[i] + smoothingFactor * (normalized - lastMagnitudes[i])
            }
            lastMagnitudes = newMagnitudes
            _visualizerData.value = newMagnitudes
        }
    }

    fun stopVisualizer() {
        runSafeUnit("PlaybackManager", "stopVisualizer") {
            visualizer?.enabled = false
            visualizer?.release()
        }
        visualizer = null
        val resetData = FloatArray(48) { 0.1f }
        lastMagnitudes = resetData
        _visualizerData.value = resetData
    }

    fun toggleFullPlayerVisualizer() {
        isFullPlayerVisualizerEnabled = !isFullPlayerVisualizerEnabled
        settings.isFullPlayerVisualizerEnabled = isFullPlayerVisualizerEnabled
        if (isFullPlayerVisualizerEnabled) startVisualizer() else if (!isMiniPlayerVisualizerEnabled) stopVisualizer()
    }

    fun toggleMiniPlayerVisualizer() {
        isMiniPlayerVisualizerEnabled = !isMiniPlayerVisualizerEnabled
        settings.isMiniPlayerVisualizerEnabled = isMiniPlayerVisualizerEnabled
        if (isMiniPlayerVisualizerEnabled) startVisualizer() else if (!isFullPlayerVisualizerEnabled) stopVisualizer()
    }

    private fun updateShuffledQueue(keepCurrentFirst: Boolean = true) {
        if (activePlaylist.isEmpty()) return

        if (queueSections.isNotEmpty()) {
            val allIndices = mutableListOf<Int>()
            val currentIdx = activePlaylist.indexOfFirst { it.id == currentSong?.id }

            for (section in queueSections) {
                val sectionEnd = minOf(section.startIndex + section.count, activePlaylist.size)
                if (section.startIndex >= activePlaylist.size) continue
                val indices = (section.startIndex until sectionEnd).toMutableList()
                indices.shuffle()
                allIndices.addAll(indices)
            }

            if (keepCurrentFirst && currentIdx != -1) {
                val pos = allIndices.indexOf(currentIdx)
                if (pos > 0) {
                    allIndices.removeAt(pos)
                    allIndices.add(0, currentIdx)
                }
            }
            currentShufflePosition = 0
            shuffledIndices = allIndices
        } else {
            val allIndices = activePlaylist.indices.toMutableList()
            val currentIdx = activePlaylist.indexOfFirst { it.id == currentSong?.id }

            if (keepCurrentFirst && currentIdx != -1) {
                allIndices.remove(currentIdx)
                allIndices.shuffle()
                allIndices.add(0, currentIdx)
            } else {
                allIndices.shuffle()
            }

            currentShufflePosition = 0
            shuffledIndices = allIndices
        }
    }


    private var lastManualSkipTime = 0L

    fun playNextFromService(isNaturalEnd: Boolean = false, startPlayback: Boolean = true) {
        if (!isNaturalEnd) {
            val now = android.os.SystemClock.elapsedRealtime()
            if (now - lastManualSkipTime < 350L) {
                Log.d("PlaybackManager", "playNextFromService debounced (${now - lastManualSkipTime}ms)")
                return
            }
            lastManualSkipTime = now
        }
        if (activePlaylist.isEmpty() && !stateRestored) {
            restorePlaybackState()
        }
        if (activePlaylist.isEmpty()) return
        if (isNaturalEnd && sleepTimerEndOfTrack) {
            sleepTimerEndOfTrack = false
            sleepTimerMinutes = 0
            sleepTimerRemainingMs = 0L
            pause()
            musicService?.syncGaplessNextTrack()
            return
        }
        if (frontQueueInsertCount > 0) {
            frontQueueInsertCount--
        }
        
        if (repeatMode == 1 && isNaturalEnd) { // Repeat One (fallback if looping not active)
            if (startPlayback) {
                currentSong?.let { play(it) }
            }
            return
        }

        val advance = 1

        val nextSong = if (isShuffle) {
            if (shuffledIndices.size != activePlaylist.size) {
                updateShuffledQueue()
            }
            val nextPos = (currentShufflePosition + advance)
            if (nextPos >= shuffledIndices.size) {
                if (repeatMode == 2 || activeCategory == "MIXES") { // Repeat All or AI Mix continuous session
                    currentShufflePosition = 0
                    activePlaylist[shuffledIndices[0]]
                } else if (!isNaturalEnd) {
                    // User explicitly pressed Next at end of queue: wrap around to start
                    currentShufflePosition = 0
                    activePlaylist[shuffledIndices[0]]
                } else {
                    // Natural end of queue: show Play icon and reset progress
                    isPlaying = false
                    isQueueFinished = true
                    savePlaybackState(wasPlaying = false)
                    musicService?.resetPlayerProgress()
                    return
                }
            } else {
                currentShufflePosition = nextPos
                activePlaylist[shuffledIndices[currentShufflePosition]]
            }
        } else {
            val currentIndex = activePlaylist.indexOfFirst { it.id == currentSong?.id }
            val targetIndex = if (currentIndex != -1) currentIndex + advance else -1
            if (targetIndex != -1 && targetIndex < activePlaylist.size) {
                activePlaylist[targetIndex]
            } else if (repeatMode == 2 || activeCategory == "MIXES") { // Repeat All or AI Mix continuous session
                activePlaylist[0]
            } else if (!isNaturalEnd) {
                // User explicitly pressed Next at end of queue: wrap around to start
                activePlaylist[0]
            } else {
                // Natural end of queue: show Play icon and reset progress
                isPlaying = false
                isQueueFinished = true
                savePlaybackState(wasPlaying = false)
                musicService?.resetPlayerProgress()
                return
            }
        }

        if (startPlayback) {
            play(nextSong)
        } else {
            currentSong = nextSong
            preloadSurroundingArtwork()
        }
    }

    fun playPreviousFromService() {
        val now = android.os.SystemClock.elapsedRealtime()
        if (now - lastManualSkipTime < 350L) {
            Log.d("PlaybackManager", "playPreviousFromService debounced (${now - lastManualSkipTime}ms)")
            return
        }
        lastManualSkipTime = now
        if (activePlaylist.isEmpty() && !stateRestored) {
            restorePlaybackState()
        }
        if (activePlaylist.isEmpty()) return
        
        // Spotify-style: if > 3s into song, restart it; otherwise go to previous
        val currentPos = musicService?.currentPosition() ?: 0
        if (currentPos > 3000) {
            musicService?.seekTo(0)
            return
        }
        
        val prevSong = if (isShuffle) {
            if (shuffledIndices.size != activePlaylist.size) {
                updateShuffledQueue()
            }
            currentShufflePosition = if (currentShufflePosition > 0) currentShufflePosition - 1 else shuffledIndices.size - 1
            activePlaylist[shuffledIndices[currentShufflePosition]]
        } else {
            val currentIndex = activePlaylist.indexOfFirst { it.id == currentSong?.id }
            if (currentIndex > 0) {
                activePlaylist[currentIndex - 1]
            } else if (repeatMode == 2 || activeCategory == "MIXES") {
                activePlaylist.last()
            } else {
                musicService?.seekTo(0)
                return
            }
        }
        play(prevSong)
    }

    fun getNextSong(): Song? {
        if (activePlaylist.isEmpty() || currentSong == null) return null
        if (repeatMode == 1) return currentSong

        return if (isShuffle) {
            if (shuffledIndices.size != activePlaylist.size) {
                updateShuffledQueue()
            }
            val nextPos = (currentShufflePosition + 1)
            if (nextPos >= shuffledIndices.size) {
                if (repeatMode == 2 || activeCategory == "MIXES") activePlaylist[shuffledIndices[0]] else null
            } else {
                activePlaylist[shuffledIndices[nextPos]]
            }
        } else {
            val currentIndex = activePlaylist.indexOfFirst { it.id == currentSong?.id }
            if (currentIndex != -1 && currentIndex < activePlaylist.size - 1) {
                activePlaylist[currentIndex + 1]
            } else if (repeatMode == 2 || activeCategory == "MIXES") {
                activePlaylist[0]
            } else {
                null
            }
        }
    }

    fun getPreviousSong(): Song? {
        if (activePlaylist.isEmpty() || currentSong == null) return null
        if (repeatMode == 1) return currentSong

        return if (isShuffle) {
            if (shuffledIndices.size != activePlaylist.size) {
                updateShuffledQueue()
            }
            val prevPos = if (currentShufflePosition > 0) currentShufflePosition - 1 else shuffledIndices.size - 1
            if (prevPos in shuffledIndices.indices) activePlaylist.getOrNull(shuffledIndices[prevPos]) else null
        } else {
            val currentIndex = activePlaylist.indexOfFirst { it.id == currentSong?.id }
            if (currentIndex > 0) {
                activePlaylist[currentIndex - 1]
            } else if (repeatMode == 2 || activeCategory == "MIXES") {
                activePlaylist.lastOrNull()
            } else {
                null
            }
        }
    }

    /** Preloads the next and previous album artwork into Coil memory cache for instantaneous transitions */
    fun preloadSurroundingArtwork() {
        val next = getNextSong()
        val prev = getPreviousSong()
        managerScope.launch(Dispatchers.IO) {
            runSafeUnit("PlaybackManager", "preloadSurroundingArtwork") {
                val imageLoader = coil3.SingletonImageLoader.get(context)
                val displayWidth = context.resources.displayMetrics.widthPixels
                listOfNotNull(next, prev).distinctBy { it.id }.forEach { s ->
                    val model = s.coverUrl ?: s.uri
                    val request = coil3.request.ImageRequest.Builder(context)
                        .data(model)
                        .size(displayWidth)
                        .precision(coil3.size.Precision.INEXACT)
                        .build()
                    imageLoader.enqueue(request)
                }
            }
        }
    }

    /** Called after a metadata edit — updates currentSong and queue without changing isPlaying */
    fun updateSongMetadata(song: Song) {
        if (currentSong?.id == song.id) {
            currentSong = song
        }
        
        // Update the song in the active playlist (queue)
        val newList = activePlaylist.map { 
            if (it.id == song.id) song else it 
        }
        if (newList != activePlaylist) {
            activePlaylist = newList
        }
    }

    fun updateLyrics(lyrics: String?) {
        Log.i("PlaybackManager", "Updating lyrics. Length: ${lyrics?.length ?: 0}")
        currentLyrics = lyrics
    }

    fun clearLyrics() {
        Log.i("PlaybackManager", "Clearing lyrics")
        currentLyrics = null
    }

    /** Called by MusicService after a crossfade completes — updates state without re-triggering playSong */
    fun updateCurrentSongState(song: Song) {
        currentSong?.let { old ->
            if (old.id != song.id) {
                if (recentlyPlayed.any { it.id == old.id }) {
                    recentlyPlayed.removeAll { it.id == old.id }
                }
                recentlyPlayed.add(0, old)
                if (recentlyPlayed.size > 50) recentlyPlayed.removeAt(recentlyPlayed.size - 1)
            }
        }
        currentSong = song
        isPlaying = true
        startVisualizer()
        // Sync shuffle position if needed
        if (isShuffle && shuffledIndices.isNotEmpty()) {
            val idx = activePlaylist.indexOfFirst { it.id == song.id }
            if (idx != -1) {
                currentShufflePosition = shuffledIndices.indexOf(idx)
            }
        }
        
        // Record stat: New Play (Automatic/Crossfade)
        updatePlaybackStats("SONG", "SONG_${song.id}", incrementCount = true)
        val trimmedArtist = song.artist.trim()
        if (trimmedArtist.isNotBlank() && !trimmedArtist.equals("<unknown>", ignoreCase = true)) {
            updatePlaybackStats("ARTIST", "ARTIST_$trimmedArtist", incrementCount = true)
        }
        val genre = song.genre?.trim()
        if (!genre.isNullOrEmpty() && !genre.equals("<unknown>", ignoreCase = true) && !genre.equals("unknown", ignoreCase = true)) {
            updatePlaybackStats("GENRE", "GENRE_$genre", incrementCount = true)
        }
        settings.lastPlayedSongId = song.id
        savePlaybackState(wasPlaying = true)
        preloadSurroundingArtwork()
    }

    /** Called by MusicService when ExoPlayer performs a gapless auto transition to the next track. */
    fun onGaplessTrackTransition(nextSong: Song) {
        updateCurrentSongState(nextSong)
        isQueueFinished = false
        isTransitioning = false
        musicService?.syncGaplessNextTrack()
    }

    fun pause() {
        savePlaybackState(wasPlaying = false)
        flushPendingStats()
        isPlaying = false
        isTransitioning = false
        musicService?.pause()
        stopVisualizer()
        stopStatsTracking()
    }

    fun resume() {
        if (isQueueFinished && activePlaylist.isNotEmpty()) {
            isQueueFinished = false
            val firstSong = if (isShuffle) {
                updateShuffledQueue(keepCurrentFirst = false)
                activePlaylist[shuffledIndices[0]]
            } else {
                activePlaylist[0]
            }
            play(firstSong)
            return
        }
        isPlaying = true
        musicService?.resume()
        startVisualizer()
        startStatsTracking()
    }

    fun stop() {
        flushPendingStats()
        isPlaying = false
        isTransitioning = false
        musicService?.stopSelf()
        stopVisualizer()
        stopStatsTracking()
    }

    fun stopAndClearQueue() {
        stop()
        activePlaylist = emptyList()
        activePlaylistId = null
        activePlaylistName = null
        activeCategory = null
        currentSong = null
        settings.activeCategory = ""
    }

    private var statsLastTickElapsedMs: Long = 0L

    private fun accumulateElapsedStatsInMemory() {
        val last = statsLastTickElapsedMs
        val nowElapsed = android.os.SystemClock.elapsedRealtime()
        if (last <= 0L) {
            statsLastTickElapsedMs = nowElapsed
            return
        }
        val deltaMs = (nowElapsed - last).coerceAtLeast(0L)
        statsLastTickElapsedMs = nowElapsed
        if (deltaMs == 0L) return

        val nowWall = System.currentTimeMillis()
        if (!isSameDay(nowWall, settings.lastStatsResetTimestamp)) {
            pendingStatsTimeMs = 0L
            dailyListeningTime = 0L
            settings.dailyListeningTime = 0L
            settings.lastStatsResetTimestamp = nowWall
        } else {
            pendingStatsTimeMs += deltaMs
            dailyListeningTime += deltaMs
        }
    }

    private fun startStatsTracking() {
        if (statsJob != null) return
        statsLastTickElapsedMs = android.os.SystemClock.elapsedRealtime()
        statsJob = managerScope.launch {
            while (isActive) {
                delay(60_000L)
                accumulateElapsedStatsInMemory()
                settings.dailyListeningTime = dailyListeningTime
            }
        }
    }

    fun flushStatsNow() {
        accumulateElapsedStatsInMemory()
        settings.dailyListeningTime = dailyListeningTime
        flushPendingStats()
    }

    private fun flushPendingStats() {
        accumulateElapsedStatsInMemory()
        settings.dailyListeningTime = dailyListeningTime
        if (pendingStatsTimeMs == 0L) return
        val song = currentSong
        if (song != null) {
            try {
                val aiEngine = dev.azagra.music.ai.MusicAiEngine.getInstance(context)
                if (pendingStatsTimeMs >= (song.duration * 0.75f) || pendingStatsTimeMs >= 60_000L) {
                    aiEngine.onSongCompleted(song)
                } else if (pendingStatsTimeMs < 20_000L) {
                    aiEngine.onSongSkipped(song, pendingStatsTimeMs / 1000L, song.duration / 1000L)
                }
            } catch (e: Exception) {
                Log.e("PlaybackManager", "Error reporting AI stats: ${e.message}", e)
            }
            updatePlaybackStats("SONG", "SONG_${song.id}", timeMs = pendingStatsTimeMs)
            val trimmedArtist = song.artist.trim()
            if (trimmedArtist.isNotBlank() && !trimmedArtist.equals("<unknown>", ignoreCase = true)) {
                updatePlaybackStats("ARTIST", "ARTIST_$trimmedArtist", timeMs = pendingStatsTimeMs)
            }
            val genre = song.genre?.trim()
            if (!genre.isNullOrEmpty() && !genre.equals("<unknown>", ignoreCase = true) && !genre.equals("unknown", ignoreCase = true)) {
                updatePlaybackStats("GENRE", "GENRE_$genre", timeMs = pendingStatsTimeMs)
            }
        }
        val pId = activePlaylistId
        if (pId != null && pId != -1L) {
            updatePlaybackStats("PLAYLIST", "PLAYLIST_$pId", timeMs = pendingStatsTimeMs)
        }
        pendingStatsTimeMs = 0
    }

    private fun stopStatsTracking() {
        statsJob?.cancel()
        statsJob = null
        if (statsLastTickElapsedMs > 0L) {
            accumulateElapsedStatsInMemory()
            settings.dailyListeningTime = dailyListeningTime
            statsLastTickElapsedMs = 0L
        }
    }

    private fun updatePlaybackStats(type: String, id: String, timeMs: Long = 0, incrementCount: Boolean = false) {
        managerScope.launch(Dispatchers.IO) {
            try {
                val db = dev.azagra.music.data.MusicDatabase.getDatabase(context)
                val dao = db.playbackStatsDao()
                val existing = dao.getStatsById(id)
                if (existing != null) {
                    dao.insertStats(existing.copy(
                        playCount = if (incrementCount) existing.playCount + 1 else existing.playCount,
                        totalTimeMs = existing.totalTimeMs + timeMs,
                        lastPlayed = System.currentTimeMillis()
                    ))
                } else {
                    dao.insertStats(dev.azagra.music.data.PlaybackStats(
                        id = id,
                        type = type,
                        playCount = if (incrementCount) 1 else 0,
                        totalTimeMs = timeMs
                    ))
                }
            } catch (e: Exception) {
                e.printStackTrace()
            }
        }
    }

    private fun isSameDay(t1: Long, t2: Long): Boolean {
        if (t2 == 0L) return false
        val cal1 = Calendar.getInstance().apply { timeInMillis = t1 }
        val cal2 = Calendar.getInstance().apply { timeInMillis = t2 }
        return cal1.get(Calendar.YEAR) == cal2.get(Calendar.YEAR) &&
               cal1.get(Calendar.DAY_OF_YEAR) == cal2.get(Calendar.DAY_OF_YEAR)
    }

    fun setSortSettings(option: String, ascending: Boolean) {
        sortOption = option
        isSortAscending = ascending
        settings.sortOption = option
        settings.isSortAscending = ascending
        
        resortActivePlaylist()
    }

    fun resortActivePlaylist() {
        if (activePlaylist.isNotEmpty()) {
            activePlaylist = getSortedList(activePlaylist)
            if (isShuffle) {
                updateShuffledQueue()
            }
        }
    }

    fun getSortedList(list: List<Song>, option: String = sortOption, ascending: Boolean = isSortAscending, caseSensitive: Boolean = false): List<Song> {
        if (option == "CUSTOM") return list

        val comparator = when (option) {
            "ALPHABETICAL" -> if (caseSensitive) compareBy<Song> { it.title } else compareBy<Song> { it.title.lowercase(java.util.Locale.getDefault()) }
            "ARTIST" -> if (caseSensitive) compareBy<Song> { it.artist } else compareBy<Song> { it.artist.lowercase(java.util.Locale.getDefault()) }
            "ALBUM" -> if (caseSensitive) compareBy<Song> { it.album }.thenBy { it.discNumber }.thenBy { it.trackNumber }.thenBy { it.title } else compareBy<Song> { it.album.lowercase(java.util.Locale.getDefault()) }.thenBy { it.discNumber }.thenBy { it.trackNumber }.thenBy { it.title.lowercase(java.util.Locale.getDefault()) }
            "DURATION" -> compareBy<Song> { it.duration }
            "DATE_ADDED" -> compareBy<Song> { it.dateAdded }
            "TRACK_NUMBER" -> if (caseSensitive) compareBy<Song> { it.discNumber }.thenBy { it.trackNumber }.thenBy { it.title } else compareBy<Song> { it.discNumber }.thenBy { it.trackNumber }.thenBy { it.title.lowercase(java.util.Locale.getDefault()) }
            else -> if (caseSensitive) compareBy<Song> { it.title } else compareBy<Song> { it.title.lowercase(java.util.Locale.getDefault()) }
        }
        
        return if (ascending) {
            list.sortedWith(comparator)
        } else {
            list.sortedWith(comparator.reversed())
        }
    }

    fun toggleShuffle() {
        isShuffle = !isShuffle
        resetQueueCounts()

        val pId = activePlaylistId
        if (pId != null) {
            settings.setPlaylistShuffle(pId, isShuffle)
        }
        settings.isShuffle = isShuffle

        if (isShuffle) updateShuffledQueue()

        _refreshNotification.tryEmit(Unit)
        musicService?.syncGaplessNextTrack()
    }

    fun toggleCrossfade() {
        isCrossfade = !isCrossfade
        settings.isCrossfade = isCrossfade
        musicService?.syncGaplessNextTrack()
    }

    fun toggleAutomix() {
        isAutomix = !isAutomix
        settings.isAutomix = isAutomix
        musicService?.syncGaplessNextTrack()
    }

    fun shouldLoopCurrentSong(): Boolean {
        val isLoopMode = repeatMode == 1 || (repeatMode == 2 && activePlaylist.size == 1)
        return isLoopMode && settings.seamlessLooping
    }

    fun updateLoopingState() {
        musicService?.setLooping(shouldLoopCurrentSong())
        musicService?.syncGaplessNextTrack()
    }

    fun onSongLooped(song: Song) {
        updatePlaybackStats("SONG", "SONG_${song.id}", incrementCount = true)
        val trimmedArtist = song.artist.trim()
        if (trimmedArtist.isNotBlank() && !trimmedArtist.equals("<unknown>", ignoreCase = true)) {
            updatePlaybackStats("ARTIST", "ARTIST_$trimmedArtist", incrementCount = true)
        }
        val genre = song.genre?.trim()
        if (!genre.isNullOrEmpty() && !genre.equals("<unknown>", ignoreCase = true) && !genre.equals("unknown", ignoreCase = true)) {
            updatePlaybackStats("GENRE", "GENRE_$genre", incrementCount = true)
        }
    }

    fun toggleRepeatMode() {
        repeatMode = (repeatMode + 1) % 3
        settings.repeatMode = repeatMode
        updateLoopingState()
    }

    fun applyRepeatMode(mode: Int) {
        repeatMode = mode.coerceIn(0, 2)
        settings.repeatMode = repeatMode
        updateLoopingState()
    }

    fun getEqNumberOfBands(): Short =
        musicService?.ensureEqualizerForUi()?.numberOfBands
            ?: if (currentSong != null || isPlaying) DEFAULT_EQ_BANDS_COUNT else 0

    fun getEqBandLevelRange(): ShortArray? =
        musicService?.ensureEqualizerForUi()?.bandLevelRange
            ?: if (currentSong != null || isPlaying) DEFAULT_EQ_BAND_RANGE else null

    fun getEqCenterFreq(band: Short): Int =
        musicService?.ensureEqualizerForUi()?.getCenterFreq(band)
            ?: DEFAULT_EQ_CENTER_FREQS.getOrElse(band.toInt()) { 0 }

    fun getEqBandLevel(band: Short): Short =
        musicService?.ensureEqualizerForUi()?.getBandLevel(band)
            ?: eqBandLevels.getOrElse(band.toInt()) { 0.toShort() }

    fun refreshEqState() {
        val eq = musicService?.ensureEqualizerForUi()
        if (eq != null) {
            eqBandsCount = eq.numberOfBands
            eqBandsRange = eq.bandLevelRange
        } else if (currentSong != null || isPlaying) {
            eqBandsCount = DEFAULT_EQ_BANDS_COUNT
            eqBandsRange = DEFAULT_EQ_BAND_RANGE
        } else {
            eqBandsCount = 0
            eqBandsRange = null
        }
    }

    fun toggleEq() {
        isEqEnabled = !isEqEnabled
        settings.isEqEnabled = isEqEnabled
        musicService?.setEqEnabled(isEqEnabled)
        refreshEqState()
        if (!isEqEnabled) {
            settings.lastEqPresetName = activeEqPresetName
            settings.lastEqBandLevels = eqBandLevels.joinToString(",")
            activeEqPresetName = ""
            settings.activeEqPresetName = ""
        } else {
            val lastName = settings.lastEqPresetName
            val lastLevels = settings.lastEqBandLevels
            if (lastLevels.isNotBlank()) {
                val levelList = lastLevels.split(",").mapNotNull { it.toShortOrNull() }
                if (levelList.size == getEqNumberOfBands().toInt()) {
                    for (i in levelList.indices) {
                        musicService?.setEqBandLevel(i.toShort(), levelList[i])
                    }
                    eqBandLevels = levelList.toList()
                    settings.eqBandLevels = eqBandLevels.joinToString(",")
                }
                activeEqPresetName = lastName
                settings.activeEqPresetName = lastName
            } else {
                applyEqPreset(0)
            }
        }
    }

    fun setEqBandLevel(band: Short, level: Short) {
        val adjusted = if (band <= 1 && bassBoostOffset != 0.toShort()) {
            (level + bassBoostOffset).coerceIn(-1500, 1500).toShort()
        } else {
            level
        }
        musicService?.setEqBandLevel(band, adjusted)
        val numBands = getEqNumberOfBands().toInt()
        val currentBands = eqBandLevels.toMutableList()
        if (currentBands.size != numBands) {
            currentBands.clear()
            for (i in 0 until numBands) {
                currentBands.add(getEqBandLevel(i.toShort()))
            }
        }
        if (band < currentBands.size) {
            currentBands[band.toInt()] = level
        }
        eqBandLevels = currentBands.toList()
        settings.eqBandLevels = eqBandLevels.joinToString(",")
    }

    fun resetEq() {
        if (activeEqPresetName.isEmpty()) {
            val numBands = getEqNumberOfBands()
            for (i in 0 until numBands) {
                setEqBandLevel(i.toShort(), 0)
            }
        } else if (isCustomPreset(activeEqPresetName)) {
            val saved = getSavedCustomPresets().find { it.first == activeEqPresetName }
            if (saved != null) {
                applyCustomPreset(saved.first, saved.second)
            }
        } else {
            val presets = getEqPresets()
            val index = presets.indexOf(activeEqPresetName)
            if (index >= 0) {
                applyEqPreset(index.toShort())
            }
        }
    }

    fun getEqPresets(): List<String> {
        val eq = musicService?.ensureEqualizerForUi()
        if (eq == null) {
            return if (currentSong != null || isPlaying) FALLBACK_EQ_PRESETS.map { it.first } else emptyList()
        }
        val count = eq.numberOfPresets
        val presets = mutableListOf<String>()
        for (i in 0 until count) {
            presets.add(eq.getPresetName(i.toShort()) ?: "Preset $i")
        }
        return presets
    }

    fun applyEqPreset(presetIndex: Short) {
        if (!isEqEnabled) return
        try {
            val eq = musicService?.ensureEqualizerForUi()
            if (eq == null) {
                val fallback = FALLBACK_EQ_PRESETS.getOrNull(presetIndex.toInt()) ?: return
                val levels = fallback.second.toList()
                for (i in levels.indices) {
                    val adjusted = if (i <= 1 && bassBoostOffset != 0.toShort()) {
                        (levels[i] + bassBoostOffset).coerceIn(-1500, 1500).toShort()
                    } else {
                        levels[i]
                    }
                    musicService?.setEqBandLevel(i.toShort(), adjusted)
                }
                eqBandLevels = levels
                settings.eqBandLevels = eqBandLevels.joinToString(",")
                activeEqPresetName = fallback.first
                settings.activeEqPresetName = fallback.first
                return
            }
            musicService?.useEqPreset(presetIndex)
            val numBands = getEqNumberOfBands().toInt()
            val currentBands = mutableListOf<Short>()
            for (i in 0 until numBands) {
                currentBands.add(getEqBandLevel(i.toShort()))
            }
            eqBandLevels = currentBands.toList()
            settings.eqBandLevels = eqBandLevels.joinToString(",")
            // Track active preset name
            val name = musicService?.equalizer?.getPresetName(presetIndex) ?: ""
            activeEqPresetName = name
            settings.activeEqPresetName = name
            if (isBassBoostEnabled) {
                for (i in 0..1) {
                    if (i < eqBandLevels.size) {
                        val adjusted = (eqBandLevels[i] + bassBoostOffset).coerceIn(-1500, 1500).toShort()
                        musicService?.setEqBandLevel(i.toShort(), adjusted)
                    }
                }
            }
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }

    fun getSavedCustomPresets(): List<Pair<String, String>> {
        val result = mutableListOf<Pair<String, String>>()
        runSafeUnit("PlaybackManager", "parseCustomEqPresets") {
            val json = org.json.JSONArray(settings.customEqPresetsJson)
            for (i in 0 until json.length()) {
                val obj = json.getJSONObject(i)
                result.add(obj.getString("name") to obj.getString("levels"))
            }
        }
        return result
    }

    fun saveCustomEqPreset(name: String) {
        val levels = eqBandLevels.joinToString(",")
        val presets = try {
            org.json.JSONArray(settings.customEqPresetsJson)
        } catch (_: Exception) {
            org.json.JSONArray()
        }
        // Replace existing with same name or add new
        var found = false
        for (i in 0 until presets.length()) {
            val obj = presets.getJSONObject(i)
            if (obj.getString("name") == name) {
                obj.put("levels", levels)
                found = true
                break
            }
        }
        if (!found) {
            val entry = org.json.JSONObject()
            entry.put("name", name)
            entry.put("levels", levels)
            presets.put(entry)
        }
        settings.customEqPresetsJson = presets.toString()
        activeEqPresetName = name
        settings.activeEqPresetName = name
    }

    fun deleteCustomEqPreset(name: String) {
        val presets = try {
            org.json.JSONArray(settings.customEqPresetsJson)
        } catch (_: Exception) {
            org.json.JSONArray()
        }
        val updated = org.json.JSONArray()
        for (i in 0 until presets.length()) {
            val obj = presets.getJSONObject(i)
            if (obj.getString("name") != name) {
                updated.put(obj)
            }
        }
        settings.customEqPresetsJson = updated.toString()
        if (activeEqPresetName == name) {
            applyEqPreset(0)
        }
    }

    fun isCustomPreset(name: String?): Boolean {
        if (name.isNullOrBlank()) return false
        if (name == "Custom") return true
        return getSavedCustomPresets().any { it.first == name }
    }

    fun applyCustomPreset(name: String, levels: String) {
        val levelList = levels.split(",").mapNotNull { it.toShortOrNull() }
        if (levelList.size == getEqNumberOfBands().toInt()) {
            for (i in levelList.indices) {
                musicService?.setEqBandLevel(i.toShort(), levelList[i])
            }
            eqBandLevels = levelList.toList()
            settings.eqBandLevels = eqBandLevels.joinToString(",")
            activeEqPresetName = name
            settings.activeEqPresetName = name
            if (isBassBoostEnabled) {
                for (i in 0..1) {
                    if (i < eqBandLevels.size) {
                        val adjusted = (eqBandLevels[i] + bassBoostOffset).coerceIn(-1500, 1500).toShort()
                        musicService?.setEqBandLevel(i.toShort(), adjusted)
                    }
                }
            }
        }
    }

    fun toggleBassBoost() {
        isBassBoostEnabled = !isBassBoostEnabled
        settings.isBassBoostEnabled = isBassBoostEnabled
        if (isBassBoostEnabled) {
            bassBoostOffset = 500.toShort()
            for (i in 0..1) {
                if (i < eqBandLevels.size) {
                    val adjusted = (eqBandLevels[i] + bassBoostOffset).coerceIn(-1500, 1500).toShort()
                    musicService?.setEqBandLevel(i.toShort(), adjusted)
                }
            }
            musicService?.setBassBoostEnabled(true)
            musicService?.setBassBoostStrength(200)
        } else {
            bassBoostOffset = 0
            musicService?.setBassBoostEnabled(false) {
                for (i in 0..1) {
                    if (i < eqBandLevels.size) {
                        musicService?.setEqBandLevel(i.toShort(), eqBandLevels[i])
                    }
                }
            }
        }
    }

    fun toggleSpatialAudio() {
        updateSpatialAudioEnabled(!isSpatialAudioEnabled)
    }

    fun updateSpatialAudioEnabled(enabled: Boolean) {
        if (isSpatialAudioEnabled == enabled) return
        isSpatialAudioEnabled = enabled
        settings.isSpatialAudioEnabled = enabled
        if (!enabled && reverbPreset != 0) {
            reverbPreset = 0
            settings.reverbPreset = 0
        }
        musicService?.setSpatialAudioEnabled(enabled)
    }

    fun updateReverbPreset(preset: Int) {
        if (preset != 0 && !isSpatialAudioEnabled) {
            updateSpatialAudioEnabled(true)
        }
        reverbPreset = preset
        settings.reverbPreset = preset
        musicService?.setReverbPreset(preset)
    }

    fun updateBalance(balance: Float) {
        this.balance = balance
        settings.balance = balance
        musicService?.applyBalance(balance)
    }

    fun update32BitFloatEnabled(enabled: Boolean) {
        settings.is32BitFloatEnabled = enabled
        musicService?.reconfigureAudioEngine()
    }

    fun updateExclusiveDirectOutputEnabled(enabled: Boolean) {
        settings.isExclusiveModeEnabled = enabled
        musicService?.applyDirectOutputSetting(enabled)
        musicService?.reconfigureAudioEngine()
    }

    fun updateOffloadEnabled(enabled: Boolean) {
        settings.isOffloadEnabled = enabled
        musicService?.applyOffloadSetting(enabled)
    }

    fun updateSkipSilenceEnabled(enabled: Boolean) {
        settings.isSkipSilenceEnabled = enabled
        musicService?.applySkipSilenceSetting(enabled)
    }

    fun updateOutputConfiguration(config: OutputConfiguration?) {
        outputConfiguration = config
        isDirectOutputActive = config?.transcoding?.outputMode == OutputConfiguration.Transcoding.OutputMode.DIRECT
    }

    fun updateBluetoothCodecInfo(info: BluetoothCodecInfo?) {
        bluetoothCodecInfo = info
    }

    fun updateCarModeActive(active: Boolean) {
        isCarModeActive = active
    }

    fun toggleFloatEq(enabled: Boolean = !isFloatEqEnabled) {
        isFloatEqEnabled = enabled
        settings.isFloatEqEnabled = enabled
        musicService?.updateHiResDspSettings()
    }

    fun setFloatEqBand(index: Int, gainDb: Float) {
        if (index !in 0 until HiResDspAudioProcessor.BAND_COUNT) return
        val clamped = gainDb.coerceIn(-12f, 12f)
        val updated = floatEqGains.toMutableList()
        while (updated.size < HiResDspAudioProcessor.BAND_COUNT) updated.add(0f)
        updated[index] = clamped
        floatEqGains = updated
        floatEqPresetId = "custom"
        settings.floatEqPresetId = "custom"
        settings.floatEqBandsCsv = updated.joinToString(",") { String.format(java.util.Locale.US, "%.2f", it) }
        musicService?.updateHiResDspSettings()
    }

    fun applyFloatEqPreset(presetId: String) {
        val preset = ParametricEqPresets.findById(presetId)
        floatEqPresetId = preset.id
        floatEqGains = preset.gainsDb
        val shouldEnable = preset.id != "flat"
        isFloatEqEnabled = shouldEnable
        settings.floatEqPresetId = preset.id
        settings.floatEqBandsCsv = preset.gainsDb.joinToString(",") { String.format(java.util.Locale.US, "%.2f", it) }
        settings.isFloatEqEnabled = shouldEnable
        musicService?.updateHiResDspSettings()
    }

    fun resetFloatEq() {
        applyFloatEqPreset("flat")
    }

    fun updateFloatEqAutoPreamp(enabled: Boolean) {
        isFloatEqAutoPreamp = enabled
        settings.isFloatEqAutoPreamp = enabled
        musicService?.updateHiResDspSettings()
    }

    fun updateCrossfeedMode(mode: Int) {
        val clamped = mode.coerceIn(0, 3)
        crossfeedMode = clamped
        settings.crossfeedMode = clamped
        musicService?.updateHiResDspSettings()
    }

    fun updateDitherEnabled(enabled: Boolean) {
        isDitherEnabled = enabled
        settings.isDitherEnabled = enabled
        musicService?.updateHiResDspSettings()
    }

    fun updateLossyHeadroomDb(db: Float) {
        val clamped = db.coerceIn(-6.0f, 0.0f)
        lossyHeadroomDb = clamped
        settings.lossyHeadroomDb = clamped
        musicService?.updateHiResDspSettings()
    }

    fun updateReplayGainMode(mode: Int) {
        val clamped = mode.coerceIn(0, 2)
        replayGainMode = clamped
        settings.replayGainMode = clamped
        musicService?.updateHiResDspSettings()
    }

    fun updateReplayGainTargetLufs(targetLufs: Float) {
        val clamped = targetLufs.coerceIn(-23.0f, -12.0f)
        replayGainTargetLufs = clamped
        settings.replayGainTargetLufs = clamped
        musicService?.updateHiResDspSettings()
    }

    fun updateReplayGainPreventClipping(prevent: Boolean) {
        replayGainPreventClipping = prevent
        settings.replayGainPreventClipping = prevent
        musicService?.updateHiResDspSettings()
    }

    fun updateReplayGainAnalyzeOnlyCharging(onlyCharging: Boolean) {
        replayGainAnalyzeOnlyCharging = onlyCharging
        settings.replayGainAnalyzeOnlyCharging = onlyCharging
    }

    fun updateSmartOutputRoutingEnabled(enabled: Boolean) {
        isSmartOutputRoutingEnabled = enabled
        settings.isSmartOutputRoutingEnabled = enabled
        musicService?.applySmartRoutingAndCarMode()
    }

    fun updateAutoCarEqEnabled(enabled: Boolean) {
        isAutoCarEqEnabled = enabled
        settings.isAutoCarEqEnabled = enabled
        musicService?.applySmartRoutingAndCarMode()
    }

    fun updateRemoteRawLosslessEnabled(enabled: Boolean) {
        isRemoteRawLosslessEnabled = enabled
        settings.isRemoteRawLosslessEnabled = enabled
    }

    fun updatePreferredAudioDeviceId(deviceId: Int) {
        preferredAudioDeviceId = deviceId
        settings.preferredAudioDeviceId = deviceId
        musicService?.updatePreferredAudioDevice(deviceId)
    }

    fun getAvailableAudioOutputDevices(): List<AudioDeviceOption> {
        val devices = runCatching { audioManager.getDevices(AudioManager.GET_DEVICES_OUTPUTS) }
            .getOrNull() ?: return emptyList()
        val hasA2dp = devices.any { it.type == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP }
        return devices
            .filter { dev ->
                dev.type == AudioDeviceInfo.TYPE_BUILTIN_SPEAKER ||
                    dev.type == AudioDeviceInfo.TYPE_WIRED_HEADSET ||
                    dev.type == AudioDeviceInfo.TYPE_WIRED_HEADPHONES ||
                    dev.type == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP ||
                    dev.type == AudioDeviceInfo.TYPE_USB_DEVICE ||
                    dev.type == AudioDeviceInfo.TYPE_USB_HEADSET ||
                    dev.type == AudioDeviceInfo.TYPE_BLE_SPEAKER ||
                    // Avoid exposing duplicate narrowband BLE conversational headset profile when A2DP is active
                    (dev.type == AudioDeviceInfo.TYPE_BLE_HEADSET && !hasA2dp)
            }
            .map { dev ->
                val typeLabel = when (dev.type) {
                    AudioDeviceInfo.TYPE_USB_DEVICE, AudioDeviceInfo.TYPE_USB_HEADSET -> "USB DAC"
                    AudioDeviceInfo.TYPE_BLUETOOTH_A2DP -> "Bluetooth Hi-Res / A2DP"
                    AudioDeviceInfo.TYPE_BLE_HEADSET, AudioDeviceInfo.TYPE_BLE_SPEAKER -> "Bluetooth LE Audio"
                    AudioDeviceInfo.TYPE_WIRED_HEADPHONES, AudioDeviceInfo.TYPE_WIRED_HEADSET -> "Wired Jack / Adapter"
                    AudioDeviceInfo.TYPE_BUILTIN_SPEAKER -> "Phone Speaker"
                    else -> "Audio Output"
                }
                val productName = dev.productName?.toString()?.takeIf { it.isNotBlank() } ?: typeLabel
                AudioDeviceOption(id = dev.id, name = productName, typeLabel = typeLabel)
            }
            .distinctBy { it.id }
    }

    fun updateDynamicsPreset(preset: Int) {
        dynamicsPreset = preset
        settings.dynamicsPreset = preset
        musicService?.setDynamicsPreset(preset)
    }

    fun toggleLoudness() {
        setLoudnessEnabled(!isLoudnessEnabled)
    }

    fun setLoudnessEnabled(enabled: Boolean, gain: Int? = null) {
        isLoudnessEnabled = enabled
        settings.isLoudnessEnabled = enabled
        if (!enabled) {
            musicService?.setLoudnessEnabled(false) {
                musicService?.setLoudnessGain(0)
            }
        } else {
            val targetGain = gain ?: (if (loudnessGain > 0) loudnessGain else 1000)
            loudnessGain = targetGain
            settings.loudnessGain = targetGain
            musicService?.setLoudnessEnabled(true)
            musicService?.setLoudnessGain(targetGain)
        }
    }

    fun updateLoudnessGain(gain: Int) {
        loudnessGain = gain
        settings.loudnessGain = gain
        musicService?.setLoudnessGain(gain)
    }

    fun updateAutoResumeBluetooth(enabled: Boolean) {
        isAutoResumeBluetoothEnabled = enabled
        settings.isAutoResumeBluetoothEnabled = enabled
    }

    fun updateAutoResumeAndroidAuto(enabled: Boolean) {
        isAutoResumeAndroidAutoEnabled = enabled
        settings.isAutoResumeAndroidAutoEnabled = enabled
    }

    fun updateAutoResumeDelaySeconds(seconds: Int) {
        val clamped = seconds.coerceIn(0, 5)
        autoResumeDelaySeconds = clamped
        settings.autoResumeDelaySeconds = clamped
    }

    fun updateRemoteAudioCacheSizeMb(sizeMb: Int) {
        val clean = sizeMb.coerceAtLeast(0)
        remoteAudioCacheSizeMb = clean
        settings.remoteAudioCacheSizeMb = clean
        dev.azagra.music.providers.RemoteAudioCacheManager.reconfigureMaxSize(context, clean)
    }

    fun clearRemoteAudioCache() {
        dev.azagra.music.providers.RemoteAudioCacheManager.clearCache(context)
    }

    fun getRemoteAudioCacheUsedBytes(): Long {
        return dev.azagra.music.providers.RemoteAudioCacheManager.getCacheSizeBytes(context)
    }

    fun updateSubsonicSyncEnabled(enabled: Boolean) {
        isSubsonicSyncEnabled = enabled
        settings.isSubsonicSyncEnabled = enabled
    }

    fun updateScrobbleBroadcastEnabled(enabled: Boolean) {
        isScrobbleBroadcastEnabled = enabled
        settings.isScrobbleBroadcastEnabled = enabled
    }

    fun updateListenBrainzToken(token: String) {
        val trimmed = token.trim()
        listenBrainzToken = trimmed
        settings.listenBrainzToken = trimmed
    }

    fun saveLastFmSession(apiKey: String, apiSecret: String, username: String, sessionKey: String) {
        settings.lastFmApiKey = apiKey.trim()
        settings.lastFmApiSecret = apiSecret.trim()
        settings.lastFmUsername = username.trim()
        settings.lastFmSessionKey = sessionKey.trim()
        lastFmUsername = settings.lastFmUsername
        isLastFmConnected = settings.lastFmSessionKey.isNotBlank()
    }

    fun clearLastFmSession() {
        settings.lastFmSessionKey = ""
        settings.lastFmUsername = ""
        lastFmUsername = ""
        isLastFmConnected = false
    }

    fun refreshCredentialsFromVault() {
        listenBrainzToken = settings.listenBrainzToken
        lastFmUsername = settings.lastFmUsername
        isLastFmConnected = settings.lastFmSessionKey.isNotBlank()
    }

    fun updateNothingGlyphEnabled(enabled: Boolean) {
        isNothingGlyphEnabled = enabled
        settings.isNothingGlyphEnabled = enabled
        musicService?.applyNothingGlyphSettings()
    }

    fun updateNothingGlyphMode(mode: Int) {
        val clean = mode.coerceIn(0, 1)
        nothingGlyphMode = clean
        settings.nothingGlyphMode = clean
        musicService?.applyNothingGlyphSettings()
    }

    fun toggleSleepTimer() {
        sleepTimerMinutes = when (sleepTimerMinutes) {
            0 -> 15
            15 -> 30
            30 -> 60
            else -> 0
        }
        sleepTimerEndOfTrack = false
        startSleepTimer()
    }

    fun setCustomSleepTimer(minutes: Int) {
        sleepTimerMinutes = minutes.coerceAtLeast(0)
        if (sleepTimerMinutes > 0) {
            sleepTimerEndOfTrack = false
        }
        startSleepTimer()
    }

    fun updateSleepTimerEndOfTrack(enabled: Boolean) {
        sleepTimerEndOfTrack = enabled
        if (enabled) {
            sleepTimerJob?.cancel()
            sleepTimerJob = null
            sleepTimerMinutes = 0
            sleepTimerRemainingMs = 0L
            musicService?.setSleepFadeScale(1f)
        }
        musicService?.syncGaplessNextTrack()
    }

    fun updateSleepTimerFadeOutEnabled(enabled: Boolean) {
        isSleepTimerFadeOutEnabled = enabled
        settings.isSleepTimerFadeOutEnabled = enabled
    }

    private fun startSleepTimer() {
        sleepTimerJob?.cancel()
        sleepTimerJob = null
        musicService?.setSleepFadeScale(1f)
        if (sleepTimerMinutes <= 0) {
            sleepTimerRemainingMs = 0L
            return
        }
        val totalMs = sleepTimerMinutes * 60_000L
        sleepTimerRemainingMs = totalMs
        val fadeDurationMs = 10_000L
        sleepTimerJob = managerScope.launch {
            var remaining = totalMs
            while (remaining > 0L) {
                val step = minOf(500L, remaining)
                delay(step)
                remaining -= step
                sleepTimerRemainingMs = remaining
                sleepTimerMinutes = ((remaining + 59_999L) / 60_000L).toInt().coerceAtLeast(1)
                if (isSleepTimerFadeOutEnabled && remaining in 1L..fadeDurationMs) {
                    val scale = (remaining.toFloat() / fadeDurationMs.toFloat()).coerceIn(0.05f, 1f)
                    musicService?.setSleepFadeScale(scale)
                }
            }
            sleepTimerMinutes = 0
            sleepTimerRemainingMs = 0L
            pause()
            musicService?.setSleepFadeScale(1f)
        }
    }

    fun seekTo(progress: Float) {
        musicService?.let {
            val position = (progress * it.duration()).toInt()
            it.seekTo(position)
        }
    }

    fun seekToTimeMs(timeMs: Long) {
        musicService?.let {
            val duration = it.duration()
            if (duration > 0) {
                val position = timeMs.coerceIn(0L, duration.toLong()).toInt()
                it.seekTo(position)
            }
        }
    }

    fun updatePlaybackSpeed(speed: Float) {
        playbackSpeed = speed
        settings.playbackSpeed = speed
        musicService?.setPlaybackParams(speed, playbackPitch)
    }

    fun updatePitch(pitch: Float) {
        playbackPitch = pitch
        settings.playbackPitch = pitch
        musicService?.setPlaybackParams(playbackSpeed, pitch)
    }

    fun toggleTuning432() {
        isTuning432 = !isTuning432
        settings.isTuning432 = isTuning432
        val target = if (isTuning432) 432f / 440f else 1.0f
        updatePitch(target)
    }

    fun currentPosition(): Int = musicService?.currentPosition() ?: 0
    fun duration(): Int = musicService?.duration() ?: 0

    fun getProgress(): Float {
        musicService?.let {
            val duration = it.duration()
            if (duration > 0) {
                return it.currentPosition().toFloat() / duration
            }
        }
        return 0f
    }

    fun toggleFavorite(song: Song? = null, onFavoriteToggled: ((Song) -> Unit)? = null): Song? {
        val targetSong = song ?: currentSong ?: return null
        val newFavoriteStatus = !targetSong.isFavorite
        val updatedSong = targetSong.copy(isFavorite = newFavoriteStatus)
        
        if (song == null || currentSong?.id == targetSong.id) {
            currentSong = updatedSong
        }
        
        // Update the song in the active playlist too
        val newList = activePlaylist.map { 
            if (it.id == targetSong.id) updatedSong else it 
        }
        if (newList != activePlaylist) {
            activePlaylist = newList
        }
        
        // Persist to DB
        try {
            dev.azagra.music.ai.MusicAiEngine.getInstance(context).onSongFavoriteToggled(targetSong, newFavoriteStatus)
        } catch (e: Exception) {
            Log.e("PlaybackManager", "Error reporting AI favorite: ${e.message}", e)
        }
        val metadataManager = MetadataManager(context)
        kotlinx.coroutines.MainScope().launch {
            metadataManager.updateFavoriteStatus(targetSong.id, newFavoriteStatus)
            dev.azagra.music.providers.ScrobbleManager.syncFavoriteToRemoteServer(context, updatedSong, newFavoriteStatus)
            _favoriteChanged.emit(targetSong.id to newFavoriteStatus)
            _refreshNotification.tryEmit(Unit)
            MusicWidgetProvider.requestWidgetUpdate(context)
            onFavoriteToggled?.invoke(updatedSong)
        }
        
        return updatedSong
    }

    fun updatePlayingState(playing: Boolean) {
        isPlaying = playing
    }

    var isInAnyPlaylist by mutableStateOf(false)
        private set

    fun checkPlaylistStatus() {
        val songId = currentSong?.id ?: return
        kotlinx.coroutines.MainScope().launch {
            val count = dev.azagra.music.data.MusicDatabase.getDatabase(context).playlistDao().getPlaylistCountForSong(songId)
            isInAnyPlaylist = count > 0
        }
    }

    fun getCurrentQueue(): List<Song> {
        if (activePlaylist.isEmpty()) return emptyList()
        return if (isShuffle && shuffledIndices.size == activePlaylist.size) {
            shuffledIndices.map { activePlaylist[it] }
        } else {
            activePlaylist
        }
    }

    fun playNext(song: Song) {
        val current = currentSong
        if (current == null || activePlaylist.isEmpty()) {
            play(song)
            return
        }
        val exists = activePlaylist.any { it.id == song.id }
        if (exists) {
            reorderQueueForSong(song, moveToFront = true)
        } else {
            val currentIdx = activePlaylist.indexOfFirst { it.id == current.id }
            val insertAt = if (currentIdx != -1) (currentIdx + 1 + frontQueueInsertCount).coerceAtMost(activePlaylist.size) else activePlaylist.size
            val mutable = activePlaylist.toMutableList()
            mutable.add(insertAt, song)
            activePlaylist = mutable
            frontQueueInsertCount++

            if (isShuffle && shuffledIndices.isNotEmpty()) {
                val newIndex = activePlaylist.indexOfFirst { it.id == song.id }
                val currentPosInShuffle = shuffledIndices.indexOf(currentIdx)
                val insertPosInShuffle = if (currentPosInShuffle != -1) (currentPosInShuffle + 1).coerceAtMost(shuffledIndices.size) else shuffledIndices.size
                val mutableShuffle = shuffledIndices.toMutableList()
                for (i in mutableShuffle.indices) {
                    if (mutableShuffle[i] >= newIndex) {
                        mutableShuffle[i] = mutableShuffle[i] + 1
                    }
                }
                mutableShuffle.add(insertPosInShuffle, newIndex)
                shuffledIndices = mutableShuffle
            }
        }
        musicService?.syncGaplessNextTrack()
    }

    fun reorderQueueForSong(song: Song, moveToFront: Boolean) {
        val current = currentSong ?: return
        if (moveToFront) {
            val oldIdx = activePlaylist.indexOfFirst { it.id == song.id }
            activePlaylist = QueueManager.moveToFront(activePlaylist, current, song, frontQueueInsertCount)
            val newIdx = activePlaylist.indexOfFirst { it.id == song.id }

            if (oldIdx != newIdx) {
                frontQueueInsertCount++

                if (isShuffle && shuffledIndices.isNotEmpty()) {
                    val mutable = shuffledIndices.toMutableList()

                    mutable.remove(oldIdx)
                    for (i in mutable.indices) {
                        val v = mutable[i]
                        if (oldIdx < newIdx && v in (oldIdx + 1)..newIdx) {
                            mutable[i] = v - 1
                        } else if (oldIdx > newIdx && v in newIdx until oldIdx) {
                            mutable[i] = v + 1
                        }
                    }

                    mutable.remove(newIdx)
                    val currentSongIdx = activePlaylist.indexOfFirst { it.id == current.id }
                    val insertPos = (mutable.indexOf(currentSongIdx) + 1).coerceAtMost(mutable.size)
                    mutable.add(insertPos, newIdx)
                    shuffledIndices = mutable
                }
            }
        } else {
            val oldIdx = activePlaylist.indexOfFirst { it.id == song.id }
            activePlaylist = QueueManager.moveToEnd(activePlaylist, current, song)
            val newIdx = activePlaylist.indexOfFirst { it.id == song.id }

            if (oldIdx != newIdx && isShuffle && shuffledIndices.isNotEmpty()) {
                val mutable = shuffledIndices.toMutableList()
                mutable.remove(oldIdx)
                for (i in mutable.indices) {
                    val v = mutable[i]
                    if (oldIdx < newIdx && v in (oldIdx + 1)..newIdx) {
                        mutable[i] = v - 1
                    } else if (oldIdx > newIdx && v in newIdx until oldIdx) {
                        mutable[i] = v + 1
                    }
                }
                mutable.remove(newIdx)
                mutable.add(newIdx)
                shuffledIndices = mutable
            }
        }
        musicService?.syncGaplessNextTrack()
    }

    fun setVolume(percent: Float) {
        val maxVolume = audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
        val volume = (percent * maxVolume).toInt()
        audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, volume, 0)
    }

    fun removeFromQueue(songId: Long) {
        val idx = activePlaylist.indexOfFirst { it.id == songId }
        if (idx == -1) return

        val mutable = activePlaylist.toMutableList()
        mutable.removeAt(idx)
        activePlaylist = mutable

        if (queueSections.isNotEmpty()) {
            queueSections = queueSections.map { section ->
                val sectionEnd = section.startIndex + section.count
                var newStart = section.startIndex
                var newCount = section.count
                if (idx < section.startIndex) newStart--
                if (idx in section.startIndex until sectionEnd) newCount--
                QueuedSection(section.title, newStart, newCount)
            }
        }

        if (isShuffle && shuffledIndices.isNotEmpty()) {
            val shufMutable = shuffledIndices.toMutableList()
            shufMutable.remove(idx)
            for (i in shufMutable.indices) {
                if (shufMutable[i] > idx) shufMutable[i]--
            }
            shuffledIndices = shufMutable
        }
        musicService?.syncGaplessNextTrack()
    }

    fun moveToNextInQueue(songId: Long) {
        val song = activePlaylist.find { it.id == songId } ?: return
        val current = currentSong ?: return
        if (song.id == current.id) return

        val mutable = activePlaylist.toMutableList()
        val oldIdx = mutable.indexOfFirst { it.id == songId }

        val songSection = if (queueSections.isNotEmpty()) {
            queueSections.firstOrNull { oldIdx in it.startIndex until (it.startIndex + it.count) }
        } else null

        mutable.removeAt(oldIdx)
        val currentIdx = mutable.indexOfFirst { it.id == current.id }

        var insertPos = currentIdx + 1
        if (songSection != null) {
            insertPos = insertPos.coerceIn(songSection.startIndex, songSection.startIndex + songSection.count - 1)
        }

        insertPos = insertPos.coerceIn(0, mutable.size)
        mutable.add(insertPos, song)
        activePlaylist = mutable
        val newIdx = insertPos

        // Update queueSections to reflect the new activePlaylist layout
        if (queueSections.isNotEmpty()) {
            val songSectionIdx = queueSections.indexOfFirst { oldIdx in it.startIndex until (it.startIndex + it.count) }
            queueSections = queueSections.mapIndexed { idx, section ->
                val sectionEnd = section.startIndex + section.count
                var newStart = section.startIndex
                var newCount = section.count

                if (oldIdx < section.startIndex) newStart--
                if (oldIdx in section.startIndex until sectionEnd) newCount--

                if (idx == songSectionIdx) {
                    newCount++
                    if (insertPos < newStart) newStart++
                } else {
                    if (insertPos <= newStart) newStart++
                }

                QueuedSection(section.title, newStart, newCount)
            }
        }

        if (isShuffle && shuffledIndices.isNotEmpty()) {
            val shufMutable = shuffledIndices.toMutableList()
            shufMutable.remove(oldIdx)
            for (i in shufMutable.indices) {
                val v = shufMutable[i]
                if (oldIdx < newIdx && v in (oldIdx + 1)..newIdx) {
                    shufMutable[i] = v - 1
                } else if (oldIdx > newIdx && v in newIdx until oldIdx) {
                    shufMutable[i] = v + 1
                }
            }
            val currentSongIdx = activePlaylist.indexOfFirst { it.id == current.id }
            val currentPosInShuffle = shufMutable.indexOf(currentSongIdx)
            var insertPosShuffle = (currentPosInShuffle + 1).coerceAtMost(shufMutable.size)

            if (songSection != null) {
                insertPosShuffle = insertPosShuffle.coerceIn(
                    songSection.startIndex,
                    songSection.startIndex + songSection.count
                )
            }

            insertPosShuffle = insertPosShuffle.coerceAtMost(shufMutable.size)
            shufMutable.add(insertPosShuffle, newIdx)
            shuffledIndices = shufMutable
        }
        musicService?.syncGaplessNextTrack()
    }

    fun reorderQueue(fromIndex: Int, toIndex: Int) {
        if (isShuffle) {
            val mutable = shuffledIndices.toMutableList()
            if (fromIndex in mutable.indices && toIndex in mutable.indices) {
                val moved = mutable.removeAt(fromIndex)
                mutable.add(toIndex, moved)
                shuffledIndices = mutable
                
                val currentIdx = activePlaylist.indexOfFirst { it.id == currentSong?.id }
                if (currentIdx != -1) {
                    currentShufflePosition = shuffledIndices.indexOf(currentIdx)
                }
            }
        } else {
            val mutable = activePlaylist.toMutableList()
            if (fromIndex in mutable.indices && toIndex in mutable.indices) {
                val moved = mutable.removeAt(fromIndex)
                mutable.add(toIndex, moved)
                activePlaylist = mutable
            }
        }
        savePlaybackState()
        musicService?.syncGaplessNextTrack()
    }
}

data class QueuedSection(val title: String, val startIndex: Int, val count: Int)