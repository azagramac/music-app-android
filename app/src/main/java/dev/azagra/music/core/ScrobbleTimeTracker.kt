package dev.azagra.music.core

import android.os.SystemClock

/**
 * Pure monotonic-clock scrobble elapsed-time accumulator.
 * Replaces 200 ms polling ticks by accumulating exact playback duration on play, pause,
 * seek, and track change events, and computing the exact one-shot delay until scrobble threshold.
 */
class ScrobbleTimeTracker(
    private val clockMs: () -> Long = { SystemClock.elapsedRealtime() },
) {
    private var activeSongId: Long? = null
    private var activeDurationMs: Long = 0L
    private var accumulatedPlayMs: Long = 0L
    private var playingSinceMs: Long? = null
    private var scrobbledSongId: Long? = null

    var trackStartedAtEpochSec: Long = 0L
        private set

    fun onTrackStarted(songId: Long, durationMs: Long, isPlaying: Boolean, epochSec: Long = System.currentTimeMillis() / 1000L) {
        activeSongId = songId
        activeDurationMs = durationMs.coerceAtLeast(0L)
        accumulatedPlayMs = 0L
        scrobbledSongId = null
        trackStartedAtEpochSec = epochSec
        playingSinceMs = if (isPlaying) clockMs() else null
    }

    fun updateDuration(durationMs: Long) {
        if (durationMs > 0L) {
            activeDurationMs = durationMs
        }
    }

    fun onPlaybackStateChanged(isPlaying: Boolean) {
        val now = clockMs()
        if (isPlaying) {
            if (playingSinceMs == null) {
                playingSinceMs = now
            }
        } else {
            val start = playingSinceMs
            if (start != null) {
                accumulatedPlayMs += (now - start).coerceAtLeast(0L)
                playingSinceMs = null
            }
        }
    }

    fun onSeek(isPlaying: Boolean) {
        val now = clockMs()
        val start = playingSinceMs
        if (start != null) {
            accumulatedPlayMs += (now - start).coerceAtLeast(0L)
            playingSinceMs = if (isPlaying) now else null
        }
    }

    fun currentAccumulatedPlayMs(): Long {
        val start = playingSinceMs ?: return accumulatedPlayMs
        return accumulatedPlayMs + (clockMs() - start).coerceAtLeast(0L)
    }

    fun isScrobbledFor(songId: Long): Boolean = scrobbledSongId == songId

    fun markScrobbled(songId: Long) {
        scrobbledSongId = songId
    }

    /**
     * Returns the exact remaining milliseconds until scrobble threshold (`min(duration/2, 240_000 ms)`),
     * `0L` if threshold is already reached, or `null` if ineligible (`duration < 30s`) or already scrobbled.
     */
    fun remainingUntilScrobbleMs(): Long? {
        val songId = activeSongId ?: return null
        if (scrobbledSongId == songId) return null
        if (activeDurationMs < MIN_SCROBBLE_DURATION_MS) return null
        val thresholdMs = minOf(activeDurationMs / 2L, MAX_SCROBBLE_THRESHOLD_MS)
        val elapsed = currentAccumulatedPlayMs()
        return (thresholdMs - elapsed).coerceAtLeast(0L)
    }

    fun reset() {
        activeSongId = null
        activeDurationMs = 0L
        accumulatedPlayMs = 0L
        playingSinceMs = null
        scrobbledSongId = null
    }

    companion object {
        const val MIN_SCROBBLE_DURATION_MS = 30_000L
        const val MAX_SCROBBLE_THRESHOLD_MS = 240_000L
    }
}
