package dev.azagra.music.audio

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.pow

class OffloadPolicyTest {

    private fun eligibleDecision(
        smartBatteryOffloadEnabled: Boolean = true,
        isScreenInteractive: Boolean = false,
        outputRoute: OutputRoute = OutputRoute.BLUETOOTH,
        isLocalSource: Boolean = true,
        isCrossfadeOrAutomixActive: Boolean = false,
        isVisualizerActive: Boolean = false,
        hasLegacyAudioEffects: Boolean = false,
        isEqOrCrossfeedActive: Boolean = false,
        isBalanceOffCenter: Boolean = false,
        needsDitherOrLossyHeadroom: Boolean = false,
        replayGainDb: Double = 0.0,
        isFormatSupportedByOffload: Boolean = true,
    ): OffloadDecision = OffloadPolicy.decide(
        smartBatteryOffloadEnabled = smartBatteryOffloadEnabled,
        isScreenInteractive = isScreenInteractive,
        outputRoute = outputRoute,
        isLocalSource = isLocalSource,
        isCrossfadeOrAutomixActive = isCrossfadeOrAutomixActive,
        isVisualizerActive = isVisualizerActive,
        hasLegacyAudioEffects = hasLegacyAudioEffects,
        isEqOrCrossfeedActive = isEqOrCrossfeedActive,
        isBalanceOffCenter = isBalanceOffCenter,
        needsDitherOrLossyHeadroom = needsDitherOrLossyHeadroom,
        replayGainDb = replayGainDb,
        isFormatSupportedByOffload = isFormatSupportedByOffload,
    )

    @Test
    fun eligibleWhenAllConditionsPassWithScreenOffLocalAndNeutralDsp() {
        val d = eligibleDecision()
        assertTrue(d.useOffload)
        assertEquals(1.0f, d.volumeMultiplier, 1e-6f)
    }

    @Test
    fun negativeReplayGainAttenuationStillAllowsOffloadViaPlayerVolume() {
        val d = eligibleDecision(replayGainDb = -6.0)
        assertTrue(d.useOffload)
        assertEquals(10.0.pow(-6.0 / 20.0).toFloat(), d.volumeMultiplier, 1e-4f)
    }

    @Test
    fun truthTable_everySingleBlockingConditionDisablesOffload() {
        assertFalse("Disabled by setting", eligibleDecision(smartBatteryOffloadEnabled = false).useOffload)
        assertFalse("Screen ON", eligibleDecision(isScreenInteractive = true).useOffload)
        assertFalse("Direct USB bit-perfect", eligibleDecision(outputRoute = OutputRoute.DIRECT_USB).useOffload)
        assertFalse("Android Auto / Car", eligibleDecision(outputRoute = OutputRoute.CAR_ANDROID_AUTO).useOffload)
        assertFalse("Remote stream", eligibleDecision(isLocalSource = false).useOffload)
        assertFalse("Crossfade/Automix", eligibleDecision(isCrossfadeOrAutomixActive = true).useOffload)
        assertFalse("Visualizer active", eligibleDecision(isVisualizerActive = true).useOffload)
        assertFalse("Legacy AudioEffect", eligibleDecision(hasLegacyAudioEffects = true).useOffload)
        assertFalse("Internal EQ/Crossfeed", eligibleDecision(isEqOrCrossfeedActive = true).useOffload)
        assertFalse("Off-center balance", eligibleDecision(isBalanceOffCenter = true).useOffload)
        assertFalse("16-bit TPDF or lossy headroom", eligibleDecision(needsDitherOrLossyHeadroom = true).useOffload)
        assertFalse("Positive ReplayGain boost", eligibleDecision(replayGainDb = +2.5).useOffload)
        assertFalse("Unsupported format", eligibleDecision(isFormatSupportedByOffload = false).useOffload)
    }
}
