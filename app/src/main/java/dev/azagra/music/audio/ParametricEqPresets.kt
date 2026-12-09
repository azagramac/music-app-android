package dev.azagra.music.audio

data class ParametricEqPreset(
    val id: String,
    val name: String,
    val gainsDb: List<Float>,
)

object ParametricEqPresets {
    val FREQUENCIES_HZ = intArrayOf(31, 62, 125, 250, 500, 1000, 2000, 4000, 8000, 16000)

    val FREQUENCY_LABELS = listOf("31", "62", "125", "250", "500", "1k", "2k", "4k", "8k", "16k")

    val PRESETS = listOf(
        ParametricEqPreset(
            id = "flat",
            name = "Flat",
            gainsDb = listOf(0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f),
        ),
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
            id = "nothing_ear",
            name = "Nothing Ear",
            gainsDb = listOf(-2.5f, -3.5f, -2.0f, -1.0f, 1.0f, 2.0f, 1.5f, -1.5f, -2.5f, -1.0f),
        ),
        ParametricEqPreset(
            id = "hires_clarity",
            name = "Hi-Res Clarity",
            gainsDb = listOf(0.5f, 0.5f, 0f, -0.5f, 0.5f, 1.0f, 2.0f, 2.5f, 3.0f, 2.5f),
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
        ParametricEqPreset(
            id = "car_android_auto",
            name = "Car / Android Auto",
            gainsDb = listOf(3.0f, 4.5f, 0.0f, -0.5f, 1.0f, 2.0f, 1.5f, -1.5f, -2.5f, -1.0f),
        ),
    )

    fun findById(id: String): ParametricEqPreset =
        PRESETS.firstOrNull { it.id == id } ?: PRESETS.first()
}
