package dev.azagra.music.audio

import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.os.Process
import android.util.Log
import dev.azagra.music.core.PowerPolicy
import dev.azagra.music.data.AudioAnalysis
import dev.azagra.music.data.MusicDatabase
import dev.azagra.music.tools.PlaybackManager
import dev.azagra.music.tools.SettingsManager
import dev.azagra.music.tools.Song
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.io.File
import java.util.concurrent.CopyOnWriteArrayList

/**
 * Live background loudness analysis progress exposed to Settings UI.
 */
data class AudioAnalysisProgress(
    val isRunning: Boolean = false,
    val analyzedCount: Int = 0,
    val totalCount: Int = 0,
    val currentTrackTitle: String? = null,
    val pausedForBattery: Boolean = false,
)

/**
 * Coordinates background loudness (ITU-R BS.1770-4 / EBU R128) & ReplayGain tag scanning
 * with Room caching, file-size/mtime invalidation, priority queueing (active track -> queue ->
 * library), and optional charging-only throttling.
 *
 * Uses a single limited-parallelism IO coroutine so playback audio threads are never starved.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class AudioAnalysisManager private constructor(context: Context) {
    private val appContext = context.applicationContext
    private val db = MusicDatabase.getDatabase(appContext)
    private val dao = db.audioAnalysisDao()
    private val settings = SettingsManager.getInstance(appContext)

    private val workerDispatcher = Dispatchers.IO.limitedParallelism(1)
    private val scope = CoroutineScope(SupervisorJob() + workerDispatcher)

    private val queueMutex = Mutex()
    private val priorityQueue = ArrayDeque<Song>()
    private val libraryQueue = ArrayDeque<Song>()
    private val queuedKeys = HashSet<String>()

    private var workerJob: Job? = null
    @Volatile private var forceAllowOnBattery: Boolean = false

    private val _progress = MutableStateFlow(AudioAnalysisProgress())
    val progress: StateFlow<AudioAnalysisProgress> = _progress.asStateFlow()

    private val listeners = CopyOnWriteArrayList<(trackKey: String, analysis: AudioAnalysis) -> Unit>()

    fun addOnTrackAnalyzedListener(listener: (trackKey: String, analysis: AudioAnalysis) -> Unit) {
        listeners.add(listener)
    }

    fun removeOnTrackAnalyzedListener(listener: (trackKey: String, analysis: AudioAnalysis) -> Unit) {
        listeners.remove(listener)
    }

    /**
     * Returns all stored [AudioAnalysis] rows (used by the Quality Report screen).
     */
    suspend fun getAllAnalyses(): List<AudioAnalysis> = dao.getAll()

    /**
     * Runs real-quality analysis ([AudioQualityAnalyzer]) on [song] on demand, merging with any
     * existing loudness data in Room and returning the updated [AudioAnalysis].
     */
    suspend fun analyzeQualityForSong(song: Song): AudioAnalysis? {
        val key = trackKeyFor(song) ?: return null
        if (!isLocalAnalyzable(song)) return null
        val existing = getValidAnalysis(song)
        if (existing?.qualityVerdict != null) return existing

        val (size, mtime) = fileSignatureFor(song)
        val ext = song.path.substringAfterLast('.', "").ifBlank { null }
        val isLossless = !OutputDepthPolicy.isLossyFormat(song.format, ext)
        val quality = AudioQualityAnalyzer.analyzeTrack(
            context = appContext,
            filePath = song.path.ifBlank { null },
            contentUri = song.uri,
            durationMs = song.duration,
            declaredBitDepth = song.bitDepth,
            isLosslessContainer = isLossless,
        )
        val merged = (existing ?: AudioAnalysis(
            trackKey = key,
            fileSizeBytes = size,
            lastModifiedMs = mtime,
            albumKey = albumKeyFor(song),
        )).copy(
            fileSizeBytes = size,
            lastModifiedMs = mtime,
            qualityVerdict = quality.verdict.name,
            effectiveBitDepth = quality.effectiveBitDepth,
            spectralCutoffHz = quality.spectralCutoffHz,
            analyzedAtMs = System.currentTimeMillis(),
        )
        dao.upsert(merged)
        return merged
    }

    /**
     * Looks up a valid cached [AudioAnalysis] for [song], automatically invalidating if file size
     * or last-modified timestamp changed.
     */
    suspend fun getValidAnalysis(song: Song): AudioAnalysis? {
        val key = trackKeyFor(song) ?: return null
        val (size, mtime) = fileSignatureFor(song)
        val cached = dao.getByTrackKey(key) ?: return null
        if (size > 0L && (cached.fileSizeBytes != size || cached.lastModifiedMs != mtime)) {
            dao.deleteByTrackKey(key)
            return null
        }
        return cached
    }

    /**
     * Resolves album-level loudness & max true peak across all analyzed tracks sharing [song]'s album.
     */
    suspend fun getAlbumLoudness(song: Song): Pair<Double?, Double?> {
        val albumKey = albumKeyFor(song) ?: return null to null
        val entries = dao.getByAlbumKey(albumKey)
        if (entries.isEmpty()) return null to null

        // Prefer explicit album tag if present on any track in the album
        val taggedAlbumLufs = entries.firstNotNullOfOrNull { it.albumLoudnessLufs }
        val taggedAlbumPeak = entries.firstNotNullOfOrNull { it.albumTruePeakDbtp }
        if (taggedAlbumLufs != null) {
            return taggedAlbumLufs to (taggedAlbumPeak ?: entries.mapNotNull { it.truePeakDbtp }.maxOrNull())
        }

        val aggregatedLufs = LoudnessAnalyzer.aggregateAlbumLoudnessLufs(
            entries.mapNotNull { it.loudnessLufs }
        )
        val maxPeak = entries.mapNotNull { it.truePeakDbtp }.maxOrNull()
        return aggregatedLufs to maxPeak
    }

    /**
     * Enqueues [song] (and optional upcoming [queueSongs]) at highest priority so unanalyzed
     * active tracks get analyzed right away.
     */
    fun enqueuePriority(song: Song, queueSongs: List<Song> = emptyList()) {
        scope.launch {
            queueMutex.withLock {
                // Insert upcoming queue songs in order, then active song at the very front
                for (q in queueSongs.take(10)) {
                    val k = trackKeyFor(q) ?: continue
                    if (isLocalAnalyzable(q) && queuedKeys.add(k)) {
                        priorityQueue.addLast(q)
                    }
                }
                val activeKey = trackKeyFor(song)
                if (activeKey != null && isLocalAnalyzable(song)) {
                    if (queuedKeys.add(activeKey)) {
                        priorityQueue.addFirst(song)
                    } else {
                        priorityQueue.removeAll { trackKeyFor(it) == activeKey }
                        priorityQueue.addFirst(song)
                    }
                }
            }
            ensureWorkerRunning()
        }
    }

    /**
     * Starts or resumes a background scan over [songs].
     * @param ignoreChargingConstraint Set `true` when explicitly triggered by the user in Settings.
     */
    fun startLibraryScan(songs: List<Song>, ignoreChargingConstraint: Boolean = false) {
        forceAllowOnBattery = ignoreChargingConstraint
        scope.launch {
            val localSongs = songs.filter(::isLocalAnalyzable)
            queueMutex.withLock {
                for (s in localSongs) {
                    val k = trackKeyFor(s) ?: continue
                    if (queuedKeys.add(k)) {
                        libraryQueue.addLast(s)
                    }
                }
            }
            val alreadyDone = dao.getAnalyzedLoudnessCount()
            _progress.value = _progress.value.copy(
                isRunning = true,
                analyzedCount = alreadyDone,
                totalCount = maxOf(alreadyDone, localSongs.size),
                pausedForBattery = false,
            )
            ensureWorkerRunning()
        }
    }

    /**
     * Cancels the active background scan and clears pending library queue items.
     */
    fun cancelScan() {
        forceAllowOnBattery = false
        workerJob?.cancel()
        workerJob = null
        scope.launch {
            queueMutex.withLock {
                priorityQueue.clear()
                libraryQueue.clear()
                queuedKeys.clear()
            }
            val analyzed = runCatching { dao.getAnalyzedLoudnessCount() }.getOrDefault(_progress.value.analyzedCount)
            _progress.value = _progress.value.copy(
                isRunning = false,
                analyzedCount = analyzed,
                currentTrackTitle = null,
                pausedForBattery = false,
            )
        }
    }

    private fun ensureWorkerRunning() {
        if (workerJob?.isActive == true) return
        workerJob = scope.launch {
            runCatching { Process.setThreadPriority(Process.THREAD_PRIORITY_BACKGROUND) }
            try {
                while (isActive) {
                    val (song, isPriority) = queueMutex.withLock {
                        when {
                            priorityQueue.isNotEmpty() -> priorityQueue.removeFirst() to true
                            libraryQueue.isNotEmpty() -> libraryQueue.removeFirst() to false
                            else -> null to false
                        }
                    }
                    if (song == null) break

                    // Enforce PowerPolicy (blocks during car playback, thermal >= MODERATE,
                    // power saver, battery < 20% unplugged, or charging-only; manual override still works)
                    val policyState = PowerPolicy.state.value
                    val isPlayingNow = PlaybackManager.getInstance(appContext).isPlaying
                    val allowed = policyState.canRunBackgroundAnalysis(
                        onlyChargingSetting = !isPriority && settings.replayGainAnalyzeOnlyCharging,
                        isPlaying = isPlayingNow,
                        manualOverride = forceAllowOnBattery,
                    )
                    if (!allowed) {
                        queueMutex.withLock {
                            if (isPriority) priorityQueue.addFirst(song) else libraryQueue.addFirst(song)
                        }
                        _progress.value = _progress.value.copy(
                            isRunning = false,
                            currentTrackTitle = null,
                            pausedForBattery = true,
                        )
                        break
                    }

                    val key = trackKeyFor(song)
                    if (key != null) {
                        queueMutex.withLock { queuedKeys.remove(key) }
                    }

                    val existing = getValidAnalysis(song)
                    if (existing?.loudnessLufs != null && existing.qualityVerdict != null) {
                        updateProgressAfterItem(song.title)
                        continue
                    }

                    _progress.value = _progress.value.copy(
                        isRunning = true,
                        currentTrackTitle = song.title,
                        pausedForBattery = false,
                    )

                    val base = if (existing?.loudnessLufs != null) {
                        existing
                    } else {
                        analyzeTrackLoudness(song, isCancelled = { !isActive })
                    }
                    if (base != null) {
                        val finalEntry = if (base.qualityVerdict == null && !isCancelledCheck(!isActive)) {
                            val ext = song.path.substringAfterLast('.', "").ifBlank { null }
                            val isLossless = !OutputDepthPolicy.isLossyFormat(song.format, ext)
                            val q = AudioQualityAnalyzer.analyzeTrack(
                                context = appContext,
                                filePath = song.path.ifBlank { null },
                                contentUri = song.uri,
                                durationMs = song.duration,
                                declaredBitDepth = song.bitDepth,
                                isLosslessContainer = isLossless,
                                isCancelled = { !isActive },
                            )
                            base.copy(
                                qualityVerdict = q.verdict.name,
                                effectiveBitDepth = q.effectiveBitDepth,
                                spectralCutoffHz = q.spectralCutoffHz,
                            )
                        } else {
                            base
                        }
                        dao.upsert(finalEntry)
                        listeners.forEach { listener ->
                            runCatching { listener(finalEntry.trackKey, finalEntry) }
                        }
                    }
                    updateProgressAfterItem(song.title)
                    // Gentle yield between tracks so background scanning stays unobtrusive
                    if (!isPriority) delay(40L)
                }
            } catch (_: CancellationException) {
                // Expected on cancelScan()
            } finally {
                val analyzed = runCatching { dao.getAnalyzedLoudnessCount() }.getOrDefault(_progress.value.analyzedCount)
                _progress.value = _progress.value.copy(
                    isRunning = false,
                    analyzedCount = analyzed,
                    currentTrackTitle = null,
                )
            }
        }
    }

    private fun isCancelledCheck(cancelled: Boolean): Boolean = cancelled

    private suspend fun updateProgressAfterItem(title: String) {
        val analyzed = runCatching { dao.getAnalyzedLoudnessCount() }.getOrDefault(_progress.value.analyzedCount)
        val remaining = queueMutex.withLock { priorityQueue.size + libraryQueue.size }
        _progress.value = _progress.value.copy(
            analyzedCount = analyzed,
            totalCount = maxOf(_progress.value.totalCount, analyzed + remaining),
            currentTrackTitle = title,
        )
    }

    private fun analyzeTrackLoudness(song: Song, isCancelled: () -> Boolean): AudioAnalysis? {
        val key = trackKeyFor(song) ?: return null
        val (size, mtime) = fileSignatureFor(song)
        val albumKey = albumKeyFor(song)
        val file = song.path.takeIf { it.isNotBlank() }?.let(::File)?.takeIf { it.exists() && it.canRead() }

        // 1. Try existing ReplayGain / Opus R128 tags first (instant, zero decoding)
        if (file != null) {
            val tags = ReplayGainTagReader.readFromFile(file)
            if (tags?.trackLoudnessLufs != null) {
                return AudioAnalysis(
                    trackKey = key,
                    fileSizeBytes = size,
                    lastModifiedMs = mtime,
                    albumKey = albumKey,
                    loudnessLufs = tags.trackLoudnessLufs,
                    truePeakDbtp = tags.trackTruePeakDbtp,
                    albumLoudnessLufs = tags.albumLoudnessLufs,
                    albumTruePeakDbtp = tags.albumTruePeakDbtp,
                    loudnessSource = tags.source,
                )
            }
        }

        // 2. Measure integrated loudness + 4x true peak via shared AudioPcmDecoder
        var analyzer: LoudnessAnalyzer? = null
        val info = AudioPcmDecoder.decodeToFloatChunks(
            context = appContext,
            filePath = song.path.ifBlank { null },
            contentUri = song.uri,
            startUs = 0L,
            maxDurationUs = 0L,
            isCancelled = isCancelled,
            onChunk = { samples, frameCount, sr, ch, _, _ ->
                val current = analyzer
                val active = if (current == null || current.sampleRateHz != sr || current.channelCount != ch) {
                    LoudnessAnalyzer(sr, ch).also { analyzer = it }
                } else {
                    current
                }
                active.processInterleavedFloat(samples, frameCount)
            },
        )
        if (info == null || isCancelled()) return null
        val measurement = analyzer?.finish() ?: return null
        return AudioAnalysis(
            trackKey = key,
            fileSizeBytes = size,
            lastModifiedMs = mtime,
            albumKey = albumKey,
            loudnessLufs = measurement.integratedLoudnessLufs,
            truePeakDbtp = measurement.truePeakDbtp,
            loudnessSource = "MEASURED",
        )
    }

    private fun isDeviceCharging(): Boolean {
        val intent = appContext.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
            ?: return false
        val status = intent.getIntExtra(BatteryManager.EXTRA_STATUS, -1)
        return status == BatteryManager.BATTERY_STATUS_CHARGING ||
            status == BatteryManager.BATTERY_STATUS_FULL
    }

    private fun isLocalAnalyzable(song: Song): Boolean {
        val scheme = song.uri.scheme?.lowercase()
        if (scheme == "http" || scheme == "https" || scheme == "rtsp") return false
        return song.path.isNotBlank() || song.uri.toString().isNotBlank()
    }

    private fun fileSignatureFor(song: Song): Pair<Long, Long> {
        val file = song.path.takeIf { it.isNotBlank() }?.let(::File)
        return if (file != null && file.exists()) {
            file.length() to file.lastModified()
        } else {
            0L to 0L
        }
    }

    companion object {
        private const val TAG = "AudioAnalysisManager"

        @Volatile
        private var INSTANCE: AudioAnalysisManager? = null

        fun getInstance(context: Context): AudioAnalysisManager {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: AudioAnalysisManager(context.applicationContext).also { INSTANCE = it }
            }
        }

        fun trackKeyFor(song: Song): String? {
            if (song.path.isNotBlank()) return song.path
            val uriStr = song.uri.toString()
            return uriStr.takeIf { it.isNotBlank() }
        }

        fun albumKeyFor(song: Song): String? {
            if (song.albumId > 0L) return "ALBUM_${song.albumId}"
            val album = song.album.trim()
            if (album.isBlank()) return null
            return "ALBUM_${song.artist.trim().lowercase()}_${album.lowercase()}"
        }
    }
}
