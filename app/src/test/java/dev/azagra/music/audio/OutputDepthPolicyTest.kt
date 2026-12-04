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
    fun androidAuto24BitSource_applies16BitTpdfDitherEvenWithDspOff() {
        val decision = OutputDepthPolicy.decide(
            sourceBitDepth = 24,
            sourceIsFloat = false,
            route = OutputRoute.CAR_ANDROID_AUTO,
            dspActive = false,
            isLossySource = false,
            ditherEnabled = true,
        )
        assertEquals(OutputDepthMode.PCM_16_TPDF, decision.mode)
        assertTrue(decision.applyDither)
        assertEquals(0.0, decision.headroomDb, 1e-9)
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
    fun androidAuto16BitWithDspOn_applies16BitTpdfDither() {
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
    fun bluetooth16BitCodec_applies16BitTpdfFrom24BitOrFloat() {
        val byBits = OutputDepthPolicy.decide(
            sourceBitDepth = 24,
            sourceIsFloat = false,
            route = OutputRoute.BLUETOOTH,
            bluetoothBitsPerSample = 16,
            bluetoothCodecName = "AAC",
            dspActive = false,
            isLossySource = false,
        )
        assertEquals(OutputDepthMode.PCM_16_TPDF, byBits.mode)
        assertTrue(byBits.applyDither)

        val byCodecNameOnly = OutputDepthPolicy.decide(
            sourceBitDepth = null,
            sourceIsFloat = true,
            route = OutputRoute.BLUETOOTH,
            bluetoothBitsPerSample = null,
            bluetoothCodecName = "SBC",
            dspActive = false,
            isLossySource = false,
        )
        assertEquals(OutputDepthMode.PCM_16_TPDF, byCodecNameOnly.mode)
        assertTrue(byCodecNameOnly.applyDither)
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
    fun lossySourceWithoutPeakInfo_appliesConfigurableHeadroom() {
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
        assertEquals(OutputDepthMode.PCM_16_TPDF, autoLossy.mode)
        assertTrue(autoLossy.applyDither)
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
