package dev.azagra.music.ui.audio

import dev.azagra.music.audio.ParametricEqPresets
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class EqMathUtilsTest {

    @Test
    fun quantizeGainDb_enforcesTenthDbPrecisionAndZeroSnap() {
        assertEquals(0f, EqMathUtils.quantizeGainDb(0.18f, -12f, 12f), 1e-5f)
        assertEquals(0f, EqMathUtils.quantizeGainDb(-0.20f, -12f, 12f), 1e-5f)
        assertEquals(3.1f, EqMathUtils.quantizeGainDb(3.14f, -12f, 12f), 1e-5f)
        assertEquals(-4.5f, EqMathUtils.quantizeGainDb(-4.46f, -12f, 12f), 1e-5f)
        assertEquals(12f, EqMathUtils.quantizeGainDb(18.5f, -12f, 12f), 1e-5f)
        assertEquals(-12f, EqMathUtils.quantizeGainDb(-19.2f, -12f, 12f), 1e-5f)
    }

    @Test
    fun formatGainDb_avoidsNegativeZeroAndFormatsSign() {
        assertEquals("0.0", EqMathUtils.formatGainDb(0f))
        assertEquals("0.0", EqMathUtils.formatGainDb(-0.0f))
        assertEquals("0.0", EqMathUtils.formatGainDb(-0.02f))
        assertEquals("+3.0", EqMathUtils.formatGainDb(3.0f))
        assertEquals("-0.5", EqMathUtils.formatGainDb(-0.5f))
    }

    @Test
    fun coordinateTransforms_roundTripAccurately() {
        val top = 20f
        val bottom = 220f
        val y = EqMathUtils.gainDbToY(6f, top, bottom, -12f, 12f)
        val back = EqMathUtils.yToGainDb(y, top, bottom, -12f, 12f)
        assertEquals(6f, back, 1e-4f)

        assertEquals(0, EqMathUtils.xToBandIndex(0f, 10f, 310f, 10))
        assertEquals(9, EqMathUtils.xToBandIndex(320f, 10f, 310f, 10))
        assertEquals(4, EqMathUtils.xToBandIndex(143f, 10f, 310f, 10))
    }

    @Test
    fun quantizeDialFraction_handlesUnipolarAndBipolarCenterSnap() {
        assertEquals(0.5f, EqMathUtils.quantizeDialFraction(0.515f, steps = 100, bipolarCenterSnap = true), 1e-5f)
        assertEquals(0.5f, EqMathUtils.quantizeDialFraction(0.485f, steps = 100, bipolarCenterSnap = true), 1e-5f)
        assertEquals(0.70f, EqMathUtils.quantizeDialFraction(0.704f, steps = 100, bipolarCenterSnap = false), 1e-5f)
        assertEquals(0f, EqMathUtils.quantizeDialFraction(-0.2f), 1e-5f)
        assertEquals(1f, EqMathUtils.quantizeDialFraction(1.4f), 1e-5f)
    }

    @Test
    fun parametricEqPresets_exposesExactFourCuratedProfilesWithPreservedCurves() {
        assertEquals(4, ParametricEqPresets.PRESETS.size)
        assertEquals(
            listOf("Flat", "Ear BT", "Hi-Res", "Android Auto"),
            ParametricEqPresets.PRESETS.map { it.name },
        )

        val earBt = ParametricEqPresets.findById(ParametricEqPresets.ID_EAR_BT)
        assertEquals(listOf(-2.5f, -3.5f, -2.0f, -1.0f, 1.0f, 2.0f, 1.5f, -1.5f, -2.5f, -1.0f), earBt.gainsDb)
        assertFalse(earBt.isHiResHighlight)

        val hiRes = ParametricEqPresets.findById(ParametricEqPresets.ID_HI_RES)
        assertEquals(listOf(0.5f, 0.5f, 0f, -0.5f, 0.5f, 1.0f, 2.0f, 2.5f, 3.0f, 2.5f), hiRes.gainsDb)
        assertTrue(hiRes.isHiResHighlight)

        val car = ParametricEqPresets.findById(ParametricEqPresets.ID_ANDROID_AUTO)
        assertEquals(listOf(3.0f, 4.5f, 0.0f, -0.5f, 1.0f, 2.0f, 1.5f, -1.5f, -2.5f, -1.0f), car.gainsDb)

        // Legacy IDs remain resolvable for backwards compatibility with saved settings & DSP tests
        val legacy = ParametricEqPresets.findById("harman_over_ear")
        assertEquals("harman_over_ear", legacy.id)
    }
}
