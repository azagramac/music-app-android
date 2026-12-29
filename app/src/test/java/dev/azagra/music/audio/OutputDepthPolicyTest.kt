package dev.azagra.music.audio

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class OutputDepthPolicyTest {

    @Test
    fun directUsbWithDspOff_alwaysBypassesBitPerfect() {
        val lossless24 = OutputDepthPolicy.decide(
            sourceBitDepth = 24,
            sourceIsFloat = false,
            route = OutputRoute.DIRECT_USB,
            dspActive = false,
            isLossySource = false,
        )
        assertEquals(OutputDepthMode.BYPASS_BIT_PERFECT, lossless24.mode)
        assertFalse(lossless24.applyDither)
        assertEquals(0.0, lossless24.headroomDb, 1e-9)

        val lossyMp3 = OutputDepthPolicy.decide(
            sourceBitDepth = 16,
            sourceIsFloat = true,
            route = OutputRoute.DIRECT_USB,
            dspActive = false,
            isLossySource = true,
            hasPeakInfo = false,
            lossyHeadroomDb = -1.5,
        )
        assertEquals(OutputDepthMode.BYPASS_BIT_PERFECT, lossyMp3.mode)
        assertFalse(lossyMp3.applyDither)
        assertEquals(0.0, lossyMp3.headroomDb, 1e-9)
    }

    @Test
    fun directUsbWithDspOn_keepsFloatWithoutDitherFor24Bit() {
        val decision = OutputDepthPolicy.decide(
            sourceBitDepth = 24,
            sourceIsFloat = true,
            route = OutputRoute.DIRECT_USB,
            dspActive = true,
            isLossySource = false,
        )
        assertEquals(OutputDepthMode.FLOAT_NO_DITHER, decision.mode)
        assertFalse(decision.applyDither)
        assertEquals(0.0, decision.headroomDb, 1e-9)
    }

    @Test
    fun androidAuto24BitAndFloatWithDspOff_bypassCompletelyWithout16BitTruncation() {
        val pcm24 = OutputDepthPolicy.decide(
            sourceBitDepth = 24,
            sourceIsFloat = false,
            route = OutputRoute.CAR_ANDROID_AUTO,
            dspActive = false,
            isLossySource = false,
            ditherEnabled = true,
        )
        assertEquals(OutputDepthMode.BYPASS_BIT_PERFECT, pcm24.mode)
        assertFalse(pcm24.applyDither)
        assertEquals(0.0, pcm24.headroomDb, 1e-9)

        val pcmFloat = OutputDepthPolicy.decide(
            sourceBitDepth = 24,
            sourceIsFloat = true,
            route = OutputRoute.CAR_ANDROID_AUTO,
            dspActive = true,
            isLossySource = false,
            ditherEnabled = true,
        )
        assertEquals(OutputDepthMode.FLOAT_NO_DITHER, pcmFloat.mode)
        assertFalse(pcmFloat.applyDither)
        assertEquals(0.0, pcmFloat.headroomDb, 1e-9)
    }

    @Test
    fun androidAuto16BitLosslessWithDspOff_bypassesUnnecessaryDither() {
        val decision = OutputDepthPolicy.decide(
            sourceBitDepth = 16,
            sourceIsFloat = false,
            route = OutputRoute.CAR_ANDROID_AUTO,
            dspActive = false,
            isLossySource = false,
            ditherEnabled = true,
        )
        assertEquals(OutputDepthMode.BYPASS_BIT_PERFECT, decision.mode)
        assertFalse(decision.applyDither)
    }

    @Test
    fun integer16BitPipelineWithDspOn_applies16BitTpdfDither() {
        val decision = OutputDepthPolicy.decide(
            sourceBitDepth = 16,
            sourceIsFloat = false,
            route = OutputRoute.CAR_ANDROID_AUTO,
            dspActive = true,
            isLossySource = false,
            ditherEnabled = true,
        )
        assertEquals(OutputDepthMode.PCM_16_TPDF, decision.mode)
        assertTrue(decision.applyDither)
    }

    @Test
    fun bluetoothAacAndSbc_preserveFloatAnd24BitWithoutPremature16BitDither() {
        val dspOff = OutputDepthPolicy.decide(
            sourceBitDepth = 24,
            sourceIsFloat = true,
            route = OutputRoute.BLUETOOTH,
            bluetoothBitsPerSample = 16,
            bluetoothCodecName = "AAC",
            dspActive = false,
            isLossySource = false,
        )
        assertEquals(OutputDepthMode.BYPASS_BIT_PERFECT, dspOff.mode)
        assertFalse(dspOff.applyDither)

        val dspOnFloat = OutputDepthPolicy.decide(
            sourceBitDepth = null,
            sourceIsFloat = true,
            route = OutputRoute.BLUETOOTH,
            bluetoothBitsPerSample = 16,
            bluetoothCodecName = "SBC",
            dspActive = true,
            isLossySource = false,
        )
        assertEquals(OutputDepthMode.FLOAT_NO_DITHER, dspOnFloat.mode)
        assertFalse(dspOnFloat.applyDither)
    }

    @Test
    fun bluetoothLdac24Bit_preservesHighDepthWithout16BitDither() {
        val dspOff = OutputDepthPolicy.decide(
            sourceBitDepth = 24,
            sourceIsFloat = true,
            route = OutputRoute.BLUETOOTH,
            bluetoothBitsPerSample = 24,
            bluetoothCodecName = "LDAC",
            dspActive = false,
            isLossySource = false,
        )
        assertEquals(OutputDepthMode.BYPASS_BIT_PERFECT, dspOff.mode)
        assertFalse(dspOff.applyDither)

        val dspOn = OutputDepthPolicy.decide(
            sourceBitDepth = 24,
            sourceIsFloat = true,
            route = OutputRoute.BLUETOOTH,
            bluetoothBitsPerSample = 24,
            bluetoothCodecName = "LDAC",
            dspActive = true,
            isLossySource = false,
        )
        assertEquals(OutputDepthMode.FLOAT_NO_DITHER, dspOn.mode)
        assertFalse(dspOn.applyDither)
    }

    @Test
    fun lossySourceWithoutPeakInfo_defaultsToZeroHeadroomAndAppliesOptInHeadroomInFloat() {
        val defaultTransparent = OutputDepthPolicy.decide(
            sourceBitDepth = null,
            sourceIsFloat = true,
            route = OutputRoute.BLUETOOTH,
            bluetoothBitsPerSample = 16,
            bluetoothCodecName = "AAC",
            dspActive = false,
            isLossySource = true,
            hasPeakInfo = false,
        )
        assertEquals(OutputDepthMode.BYPASS_BIT_PERFECT, defaultTransparent.mode)
        assertFalse(defaultTransparent.applyDither)
        assertEquals(0.0, defaultTransparent.headroomDb, 1e-9)

        val ldacLossy = OutputDepthPolicy.decide(
            sourceBitDepth = null,
            sourceIsFloat = true,
            route = OutputRoute.BLUETOOTH,
            bluetoothBitsPerSample = 24,
            bluetoothCodecName = "LDAC",
            dspActive = false,
            isLossySource = true,
            hasPeakInfo = false,
            lossyHeadroomDb = -1.5,
        )
        assertEquals(OutputDepthMode.FLOAT_NO_DITHER, ldacLossy.mode)
        assertFalse(ldacLossy.applyDither)
        assertEquals(-1.5, ldacLossy.headroomDb, 1e-9)

        val autoLossy = OutputDepthPolicy.decide(
            sourceBitDepth = null,
            sourceIsFloat = true,
            route = OutputRoute.CAR_ANDROID_AUTO,
            dspActive = false,
            isLossySource = true,
            hasPeakInfo = false,
            lossyHeadroomDb = -2.0,
        )
        assertEquals(OutputDepthMode.FLOAT_NO_DITHER, autoLossy.mode)
        assertFalse(autoLossy.applyDither)
        assertEquals(-2.0, autoLossy.headroomDb, 1e-9)

        val withPeakInfo = OutputDepthPolicy.decide(
            sourceBitDepth = null,
            sourceIsFloat = true,
            route = OutputRoute.BLUETOOTH,
            bluetoothBitsPerSample = 24,
            bluetoothCodecName = "LDAC",
            dspActive = false,
            isLossySource = true,
            hasPeakInfo = true,
            lossyHeadroomDb = -1.5,
        )
        assertEquals(OutputDepthMode.BYPASS_BIT_PERFECT, withPeakInfo.mode)
        assertEquals(0.0, withPeakInfo.headroomDb, 1e-9)

        val headroomDisabled = OutputDepthPolicy.decide(
            sourceBitDepth = null,
            sourceIsFloat = true,
            route = OutputRoute.SPEAKER_OR_WIRED,
            dspActive = false,
            isLossySource = true,
            hasPeakInfo = false,
            lossyHeadroomDb = 0.0,
        )
        assertEquals(OutputDepthMode.BYPASS_BIT_PERFECT, headroomDisabled.mode)
        assertEquals(0.0, headroomDisabled.headroomDb, 1e-9)
    }

    @Test
    fun isLossyFormat_distinguishesLossyAndLossless() {
        assertTrue(OutputDepthPolicy.isLossyFormat("MP3", "mp3"))
        assertTrue(OutputDepthPolicy.isLossyFormat("AAC", "m4a"))
        assertTrue(OutputDepthPolicy.isLossyFormat("OPUS", "opus"))
        assertFalse(OutputDepthPolicy.isLossyFormat("FLAC", "flac"))
        assertFalse(OutputDepthPolicy.isLossyFormat("ALAC", "m4a"))
        assertFalse(OutputDepthPolicy.isLossyFormat("WAV", "wav"))
        assertFalse(OutputDepthPolicy.isLossyFormat("DSD", "dsf"))
    }
}
