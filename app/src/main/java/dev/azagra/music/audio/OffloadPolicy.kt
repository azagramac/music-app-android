package dev.azagra.music.audio

import kotlin.math.pow

/**
 * Decision produced by [OffloadPolicy.decide].
 *
 * @param useOffload True when Media3 hardware audio offload should be enabled.
 * @param volumeMultiplier Linear volume factor applied via `player.volume` when [useOffload] is
 *   true and ReplayGain requests attenuation (`<= 0 dB`). Always `1.0f` when offload is off.
 */
data class OffloadDecision(
    val useOffload: Boolean,
    val volumeMultiplier: Float = 1.0f,
)

/**
 * Pure, framework-free truth-table policy governing smart hardware audio offload.
 *
 * Offload is ONLY eligible when:
 * 1. User explicitly enabled the "Smart Battery Saver (Offload)" setting (default OFF).
 * 2. Screen is OFF (`!isScreenInteractive`).
 * 3. Route is NOT direct/USB bit-perfect (`DIRECT_USB`) and NOT Android Auto (`CAR_ANDROID_AUTO`).
 * 4. Source is local (`isLocalSource`).
 * 5. Crossfade / Automix are inactive.
 * 6. Audio Visualizer is inactive.
 * 7. Legacy Android AudioEffects are inactive.
 * 8. Internal 64-bit DSP is neutral: EQ off/flat, BS2B crossfeed off, balance centered,
 *    no 16-bit TPDF dither / lossy headroom required, and ReplayGain is NOT boosting (`<= 0.01 dB`).
 * 9. Target audio format is supported by hardware offload.
 *
 * When ReplayGain requests attenuation (`< 0 dB`) and all other rules pass, offload remains
 * eligible and the attenuation is applied via [OffloadDecision.volumeMultiplier] on `player.volume`.
 */
object OffloadPolicy {
    fun decide(
        smartBatteryOffloadEnabled: Boolean,
        isScreenInteractive: Boolean,
        outputRoute: OutputRoute,
        isLocalSource: Boolean,
        isCrossfadeOrAutomixActive: Boolean,
        isVisualizerActive: Boolean,
        hasLegacyAudioEffects: Boolean,
        isEqOrCrossfeedActive: Boolean,
        isBalanceOffCenter: Boolean,
        needsDitherOrLossyHeadroom: Boolean,
        replayGainDb: Double = 0.0,
        isFormatSupportedByOffload: Boolean = true,
    ): OffloadDecision {
        if (!smartBatteryOffloadEnabled) return OffloadDecision(useOffload = false)
        if (isScreenInteractive) return OffloadDecision(useOffload = false)
        if (outputRoute == OutputRoute.DIRECT_USB || outputRoute == OutputRoute.CAR_ANDROID_AUTO) {
            return OffloadDecision(useOffload = false)
        }
        if (!isLocalSource) return OffloadDecision(useOffload = false)
        if (isCrossfadeOrAutomixActive) return OffloadDecision(useOffload = false)
        if (isVisualizerActive) return OffloadDecision(useOffload = false)
        if (hasLegacyAudioEffects) return OffloadDecision(useOffload = false)
        if (isEqOrCrossfeedActive) return OffloadDecision(useOffload = false)
        if (isBalanceOffCenter) return OffloadDecision(useOffload = false)
        if (needsDitherOrLossyHeadroom) return OffloadDecision(useOffload = false)
        if (replayGainDb > 0.01) return OffloadDecision(useOffload = false)
        if (!isFormatSupportedByOffload) return OffloadDecision(useOffload = false)

        val attenuationMultiplier = if (replayGainDb < -0.01) {
            10.0.pow(replayGainDb.coerceIn(-18.0, 0.0) / 20.0).toFloat().coerceIn(0.05f, 1.0f)
        } else {
            1.0f
        }
        return OffloadDecision(
            useOffload = true,
            volumeMultiplier = attenuationMultiplier,
        )
    }
}
