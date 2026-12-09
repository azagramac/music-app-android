package dev.azagra.music.audio

import android.app.ActivityManager
import android.content.Context
import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.DefaultLoadControl
import dev.azagra.music.core.PowerPolicy
import dev.azagra.music.core.PowerPolicyState

/**
 * Pure RAM-bounded buffer profile for Media3 [DefaultLoadControl].
 * Disk caching (up to 2 GB) is handled separately by `RemoteAudioCacheManager` (`SimpleCache`).
 */
data class LoadControlProfile(
    val minBufferMs: Int,
    val maxBufferMs: Int,
    val bufferForPlaybackMs: Int,
    val bufferForPlaybackAfterRebufferMs: Int,
    val targetBufferBytes: Int,
)

object AdaptiveLoadControlFactory {
    private const val MB = 1024 * 1024

    /**
     * Pure profile selection bounded by bytes (`prioritizeTimeOverSizeThresholds = false`),
     * adapting to local vs remote source, device RAM tier, car mode, screen state, and metered network.
     */
    fun selectBufferProfile(
        isLocalSource: Boolean,
        isLowRamDevice: Boolean,
        memoryClassMb: Int,
        isCarMode: Boolean,
        isScreenInteractive: Boolean,
        isMeteredNetwork: Boolean,
    ): LoadControlProfile {
        if (isLocalSource) {
            val targetBytes = if (isLowRamDevice || memoryClassMb < 192) 8 * MB else 16 * MB
            val maxMs = if (isScreenInteractive) 90_000 else 120_000
            return LoadControlProfile(
                minBufferMs = 45_000,
                maxBufferMs = maxMs,
                bufferForPlaybackMs = 1_500,
                bufferForPlaybackAfterRebufferMs = 3_000,
                targetBufferBytes = targetBytes,
            )
        }

        // Remote stream: cap aggressively on metered/low-RAM, burst higher on Wi-Fi / Android Auto
        val targetBytes = when {
            isLowRamDevice || memoryClassMb < 192 || isMeteredNetwork -> 24 * MB
            isCarMode && memoryClassMb >= 384 -> 64 * MB
            else -> 48 * MB
        }
        val minMs = if (isCarMode) 90_000 else 60_000
        val maxMs = when {
            isCarMode -> 300_000
            !isScreenInteractive -> 240_000
            else -> 180_000
        }
        return LoadControlProfile(
            minBufferMs = minMs,
            maxBufferMs = maxMs,
            bufferForPlaybackMs = 2_000,
            bufferForPlaybackAfterRebufferMs = 4_000,
            targetBufferBytes = targetBytes,
        )
    }

    @OptIn(UnstableApi::class)
    fun build(
        context: Context,
        isLocalSource: Boolean,
        isCarMode: Boolean,
        policy: PowerPolicyState = PowerPolicy.state.value,
    ): DefaultLoadControl {
        val am = context.getSystemService(ActivityManager::class.java)
        val isLowRam = am?.isLowRamDevice ?: false
        val memClass = am?.memoryClass ?: 256
        val profile = selectBufferProfile(
            isLocalSource = isLocalSource,
            isLowRamDevice = isLowRam,
            memoryClassMb = memClass,
            isCarMode = isCarMode,
            isScreenInteractive = policy.isScreenInteractive,
            isMeteredNetwork = policy.isMeteredNetwork || policy.isDataSaverActive,
        )
        return DefaultLoadControl.Builder()
            .setBufferDurationsMs(
                profile.minBufferMs,
                profile.maxBufferMs,
                profile.bufferForPlaybackMs,
                profile.bufferForPlaybackAfterRebufferMs,
            )
            .setTargetBufferBytes(profile.targetBufferBytes)
            .setPrioritizeTimeOverSizeThresholds(false)
            .build()
    }
}
