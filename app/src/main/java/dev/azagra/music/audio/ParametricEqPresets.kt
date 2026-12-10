package dev.azagra.music.audio

data class ParametricEqPreset(
    val id: String,
    val name: String,
    val gainsDb: List<Float>,
    val isHiResHighlight: Boolean = false,
)

object ParametricEqPresets {
    const val ID_FLAT = "flat"
    const val ID_EAR_BT = "nothing_ear"
    const val ID_HI_RES = "hires_clarity"
    const val ID_ANDROID_AUTO = "car_android_auto"

    val FREQUENCIES_HZ = intArrayOf(31, 62, 125, 250, 500, 1000, 2000, 4000, 8000, 16000)

    val FREQUENCY_LABELS = listOf("31", "62", "125", "250", "500", "1k", "2k", "4k", "8k", "16k")

    /**
     * Curated 4-profile audiophile preset set shown in the Equalizer UI.
     * Existing preset IDs and exact dB frequency curves are preserved unchanged for full compatibility
     * (including automatic hands-free Android Auto switching via [ID_ANDROID_AUTO]).
     */
    val PRESETS = listOf(
        ParametricEqPreset(
            id = ID_FLAT,
            name = "Flat",
            gainsDb = listOf(0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f),
        ),
        ParametricEqPreset(
            id = ID_EAR_BT,
            name = "Ear BT",
            gainsDb = listOf(-2.5f, -3.5f, -2.0f, -1.0f, 1.0f, 2.0f, 1.5f, -1.5f, -2.5f, -1.0f),
        ),
        ParametricEqPreset(
            id = ID_HI_RES,
            name = "Hi-Res",
            gainsDb = listOf(0.5f, 0.5f, 0f, -0.5f, 0.5f, 1.0f, 2.0f, 2.5f, 3.0f, 2.5f),
            isHiResHighlight = true,
        ),
        ParametricEqPreset(
            id = ID_ANDROID_AUTO,
            name = "Android Auto",
            gainsDb = listOf(3.0f, 4.5f, 0.0f, -0.5f, 1.0f, 2.0f, 1.5f, -1.5f, -2.5f, -1.0f),
        ),
    )

    /**
     * Retained strictly for backwards compatibility with saved preferences and existing DSP tests.
     */
    private val LEGACY_PRESETS = listOf(
        ParametricEqPreset(
            id = "harman_over_ear",
            name = "Harman Over-Ear",
            gainsDb = listOf(4.0f, 3.5f, 1.5f, -0.5f, -0.5f, 0.5f, 2.5f, 3.0f, 1.5f, 0.5f),
        ),
        ParametricEqPreset(
            id = "harman_iem",
            name = "Harman IEM",
            gainsDb = listOf(3.5f, 3.0f, 1.0f, -1.0f, -0.5f, 1.0f, 3.0f, 2.5f, 1.0f, 0.5f),
        ),
        ParametricEqPreset(
            id = "warm_audiophile",
            name = "Warm Audiophile",
            gainsDb = listOf(2.5f, 2.5f, 2.0f, 1.0f, 0.5f, 0f, -0.5f, -1.0f, -0.5f, 0.5f),
        ),
        ParametricEqPreset(
            id = "deep_bass",
            name = "Deep Bass",
            gainsDb = listOf(5.5f, 5.0f, 3.5f, 1.5f, 0f, 0f, 0.5f, 1.0f, 1.0f, 0.5f),
        ),
        ParametricEqPreset(
            id = "vocal_focus",
            name = "Vocal Focus",
            gainsDb = listOf(-1.5f, -1.0f, 0f, 1.0f, 2.5f, 3.5f, 3.0f, 1.5f, 0.5f, 0f),
        ),
    )

    fun findById(id: String): ParametricEqPreset =
        PRESETS.firstOrNull { it.id == id }
            ?: LEGACY_PRESETS.firstOrNull { it.id == id }
            ?: PRESETS.first()
}
