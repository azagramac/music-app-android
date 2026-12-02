@file:OptIn(androidx.media3.common.util.UnstableApi::class)
package dev.azagra.music.playback

import android.media.audiofx.BassBoost
import android.media.audiofx.Equalizer
import android.media.audiofx.Virtualizer
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes as Media3AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import dev.azagra.music.audio.DynamicsEffect
import dev.azagra.music.audio.LoudnessEffect
import dev.azagra.music.audio.ReverbEffect
import dev.azagra.music.core.runSafeOrNull
import dev.azagra.music.core.runSafeUnit
import dev.azagra.music.tools.SettingsManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Controller extracted from [dev.azagra.music.tools.MusicService] managing Android session
 * AudioEffects (Equalizer, BassBoost, Virtualizer, LoudnessEnhancer, PresetReverb, DynamicsProcessing)
 * and pop-free micro-fade effect transitions across primary and secondary ExoPlayer sessions.
 */
@OptIn(UnstableApi::class)
@Suppress("DEPRECATION")
internal class AudioEffectsController(
    private val serviceScope: CoroutineScope,
    private val getSettings: () -> SettingsManager,
    private val getPrimaryPlayer: () -> ExoPlayer?,
    private val getSecondaryPlayer: () -> ExoPlayer?,
    private val isPlaying: () -> Boolean,
    private val isCrossfading: () -> Boolean,
    private val currentTargetVolume: () -> Float,
    private val getAudioSessionId: () -> Int,
    private val buildMedia3AudioAttributes: (spatialEnabled: Boolean) -> Media3AudioAttributes,
) {
    var equalizer: Equalizer? = null
        private set
    var bassBoost: BassBoost? = null
        private set
    var virtualizer: Virtualizer? = null
        private set
    var loudnessEffect: LoudnessEffect? = null
        private set
    var reverbEffect: ReverbEffect? = null
        private set
    var dynamicsEffect: DynamicsEffect? = null
        private set

    private var secondaryEqualizer: Equalizer? = null
    private var secondaryBassBoost: BassBoost? = null
    private var secondaryVirtualizer: Virtualizer? = null

    private var effectTransitionJob: Job? = null
    private var spatialRampJob: Job? = null
    private var currentSpatialStrength: Short = 0

    fun setupAudioFx(sessionId: Int, isSecondary: Boolean = false) {
        if (sessionId == 0 || sessionId == C.AUDIO_SESSION_ID_UNSET) return
        val settingsManager = getSettings()
        runSafeUnit("AudioEffectsController", "releaseExistingEffects(secondary=$isSecondary)") {
            if (isSecondary) {
                secondaryEqualizer?.release()
                secondaryBassBoost?.release()
                secondaryVirtualizer?.release()
                loudnessEffect?.release(true)
                reverbEffect?.release(true)
                dynamicsEffect?.release(true)
                secondaryEqualizer = null
                secondaryBassBoost = null
                secondaryVirtualizer = null
            } else {
                equalizer?.release()
                bassBoost?.release()
                virtualizer?.release()
                loudnessEffect?.release(false)
                reverbEffect?.release(false)
                dynamicsEffect?.release(false)
                equalizer = null
                bassBoost = null
                virtualizer = null
            }
        }

        // Only attach Android AudioEffects when explicitly enabled by the user so that
        // Exclusive Direct Output (Bit-Perfect DAC) remains uncompromised by default.
        if (settingsManager.isEqEnabled) {
            initEqualizer(sessionId, isSecondary, enabled = true)
        }
        if (settingsManager.isBassBoostEnabled) {
            initBassBoost(sessionId, isSecondary, enabled = true)
        }
        if (settingsManager.isSpatialAudioEnabled) {
            initVirtualizer(sessionId, isSecondary, enabled = true)
        }
        if (settingsManager.isLoudnessEnabled) {
            runSafeUnit("AudioEffectsController", "setupLoudness") {
                if (isSecondary) {
                    loudnessEffect?.setup(sessionId, true, true, settingsManager.loudnessGain)
                } else {
                    loudnessEffect = LoudnessEffect().apply {
                        setup(sessionId, false, true, settingsManager.loudnessGain)
                    }
                }
            }
        }

        val effectiveReverbPreset = if (settingsManager.isSpatialAudioEnabled) settingsManager.reverbPreset else 0
        if (!settingsManager.isSpatialAudioEnabled && settingsManager.reverbPreset != 0) {
            settingsManager.reverbPreset = 0
        }
        if (effectiveReverbPreset != 0) {
            runSafeUnit("AudioEffectsController", "setupReverb") {
                if (isSecondary) {
                    reverbEffect?.setup(sessionId, true, effectiveReverbPreset)
                } else {
                    reverbEffect = ReverbEffect().apply {
                        setup(sessionId, false, effectiveReverbPreset)
                    }
                }
            }
        }

        if (settingsManager.dynamicsPreset != 0) {
            runSafeUnit("AudioEffectsController", "setupDynamics") {
                if (isSecondary) {
                    dynamicsEffect?.setup(sessionId, true, settingsManager.dynamicsPreset)
                } else {
                    dynamicsEffect = DynamicsEffect().apply {
                        setup(sessionId, false, settingsManager.dynamicsPreset)
                    }
                }
            }
        }
    }

    private fun initEqualizer(
        sessionId: Int,
        isSecondary: Boolean,
        enabled: Boolean,
        allowGlobalSession: Boolean = false,
    ): Equalizer? {
        if ((!allowGlobalSession && sessionId == 0) || sessionId == C.AUDIO_SESSION_ID_UNSET) return null
        val settingsManager = getSettings()
        return runSafeOrNull("AudioEffectsController", "initEqualizer(session=$sessionId)") {
            val eq = Equalizer(0, sessionId).apply {
                val storedBands = settingsManager.eqBandLevels.split(",").filter { it.isNotEmpty() }
                if (storedBands.size == numberOfBands.toInt()) {
                    for (i in 0 until numberOfBands) {
                        runSafeUnit("AudioEffectsController", "setBandLevel($i)") {
                            setBandLevel(i.toShort(), storedBands[i].toShort())
                        }
                    }
                }
                this.enabled = enabled
            }
            if (isSecondary) secondaryEqualizer = eq else equalizer = eq
            eq
        }
    }

    private fun initBassBoost(sessionId: Int, isSecondary: Boolean, enabled: Boolean): BassBoost? {
        if (sessionId == 0 || sessionId == C.AUDIO_SESSION_ID_UNSET) return null
        val settingsManager = getSettings()
        return runSafeOrNull("AudioEffectsController", "initBassBoost") {
            val bb = BassBoost(0, sessionId).apply {
                if (strengthSupported) setStrength(settingsManager.bassBoostLevel.toShort())
                this.enabled = enabled
            }
            if (isSecondary) secondaryBassBoost = bb else bassBoost = bb
            bb
        }
    }

    private fun initVirtualizer(sessionId: Int, isSecondary: Boolean, enabled: Boolean): Virtualizer? {
        if (sessionId == 0 || sessionId == C.AUDIO_SESSION_ID_UNSET) return null
        return runSafeOrNull("AudioEffectsController", "initVirtualizer") {
            val virt = Virtualizer(0, sessionId).apply {
                this.enabled = enabled
                if (strengthSupported) {
                    val strength = if (enabled) 800.toShort() else 0.toShort()
                    setStrength(strength)
                    currentSpatialStrength = strength
                }
            }
            if (isSecondary) secondaryVirtualizer = virt else virtualizer = virt
            virt
        }
    }

    fun ensureEqualizerForUi(): Equalizer? {
        equalizer?.let { return it }
        val enabled = getSettings().isEqEnabled
        val sessionId = getAudioSessionId()
        if (sessionId != 0) {
            initEqualizer(sessionId, false, enabled)?.let { return it }
        }
        // Fallback for devices/HALs (e.g. 32-bit float / direct sessions) where attaching
        // Equalizer to the track session fails or sessionId is not yet published.
        return initEqualizer(0, false, enabled, allowGlobalSession = true)
    }

    fun executeEffectTransition(isDisabling: Boolean, action: () -> Unit) {
        if (!isPlaying() || isCrossfading() || !isDisabling) {
            action()
            return
        }

        effectTransitionJob?.cancel()
        effectTransitionJob = serviceScope.launch {
            val baseVol = currentTargetVolume()
            try {
                val steps = 3
                val stepDelay = 6L
                for (step in (steps - 1) downTo 0) {
                    val scale = step.toFloat() / steps
                    getPrimaryPlayer()?.volume = baseVol * scale
                    getSecondaryPlayer()?.volume = baseVol * scale
                    delay(stepDelay)
                }
                getPrimaryPlayer()?.volume = 0f
                getSecondaryPlayer()?.volume = 0f

                action()

                delay(15L)

                for (step in 1..steps) {
                    val scale = step.toFloat() / steps
                    val curVol = currentTargetVolume()
                    getPrimaryPlayer()?.volume = curVol * scale
                    getSecondaryPlayer()?.volume = curVol * scale
                    delay(stepDelay)
                }
            } finally {
                if (!isCrossfading()) {
                    val curVol = currentTargetVolume()
                    getPrimaryPlayer()?.volume = curVol
                    getSecondaryPlayer()?.volume = curVol
                }
            }
        }
    }

    fun setEqEnabled(enabled: Boolean) {
        if (!enabled) {
            executeEffectTransition(true) {
                equalizer?.enabled = false
                secondaryEqualizer?.enabled = false
            }
        } else {
            effectTransitionJob?.cancel()
            val eq = ensureEqualizerForUi()
            eq?.enabled = true
            secondaryEqualizer?.enabled = true
        }
    }

    fun setEqBandLevel(band: Short, level: Short) {
        runSafeUnit("AudioEffectsController", "setEqBandLevel") {
            ensureEqualizerForUi()?.setBandLevel(band, level)
            secondaryEqualizer?.setBandLevel(band, level)
        }
    }

    fun useEqPreset(presetIndex: Short) {
        runSafeUnit("AudioEffectsController", "useEqPreset") {
            ensureEqualizerForUi()?.usePreset(presetIndex)
            secondaryEqualizer?.usePreset(presetIndex)
        }
    }

    fun setBassBoostEnabled(enabled: Boolean, onBeforeDisable: (() -> Unit)? = null) {
        val settingsManager = getSettings()
        if (!enabled) {
            executeEffectTransition(true) {
                onBeforeDisable?.invoke()
                bassBoost?.enabled = false
                secondaryBassBoost?.enabled = false
            }
        } else {
            effectTransitionJob?.cancel()
            val sessionId = getAudioSessionId()
            if (bassBoost == null && sessionId != 0) {
                initBassBoost(sessionId, false, true)
            } else {
                bassBoost?.enabled = true
                if (bassBoost?.strengthSupported == true) {
                    bassBoost?.setStrength(settingsManager.bassBoostLevel.toShort())
                }
            }
            secondaryBassBoost?.enabled = true
            if (secondaryBassBoost?.strengthSupported == true) {
                secondaryBassBoost?.setStrength(settingsManager.bassBoostLevel.toShort())
            }
        }
    }

    fun setBassBoostStrength(strength: Short) {
        if (bassBoost?.strengthSupported == true) {
            bassBoost?.setStrength(strength)
        }
        if (secondaryBassBoost?.strengthSupported == true) {
            secondaryBassBoost?.setStrength(strength)
        }
    }

    fun setReverbPreset(preset: Int) {
        val settingsManager = getSettings()
        if (preset != 0 && !settingsManager.isSpatialAudioEnabled) {
            setSpatialAudioEnabled(true)
        }
        if (preset == 0) {
            executeEffectTransition(true) {
                reverbEffect?.setPreset(0)
            }
        } else {
            effectTransitionJob?.cancel()
            val sessionId = getAudioSessionId()
            if (reverbEffect == null && sessionId != 0) {
                reverbEffect = ReverbEffect().apply {
                    setup(sessionId, false, preset)
                }
            } else {
                reverbEffect?.setPreset(preset)
            }
        }
    }

    fun setDynamicsPreset(preset: Int) {
        if (preset == 0) {
            executeEffectTransition(true) {
                dynamicsEffect?.setPreset(0)
            }
        } else {
            effectTransitionJob?.cancel()
            val sessionId = getAudioSessionId()
            if (dynamicsEffect == null && sessionId != 0) {
                dynamicsEffect = DynamicsEffect().apply {
                    setup(sessionId, false, preset)
                }
            } else {
                dynamicsEffect?.setPreset(preset)
            }
        }
    }

    fun setLoudnessEnabled(enabled: Boolean, onBeforeDisable: (() -> Unit)? = null) {
        val settingsManager = getSettings()
        if (!enabled) {
            executeEffectTransition(true) {
                onBeforeDisable?.invoke()
                loudnessEffect?.setEnabled(false)
            }
        } else {
            effectTransitionJob?.cancel()
            val sessionId = getAudioSessionId()
            if (loudnessEffect == null && sessionId != 0) {
                loudnessEffect = LoudnessEffect().apply {
                    setup(sessionId, false, true, settingsManager.loudnessGain)
                }
            } else {
                loudnessEffect?.setEnabled(true)
            }
        }
    }

    fun setLoudnessGain(gain: Int) {
        loudnessEffect?.setTargetGain(gain)
    }

    fun setSpatialAudioEnabled(enabled: Boolean) {
        val attrs = buildMedia3AudioAttributes(enabled)
        runSafeUnit("AudioEffectsController", "setAudioAttributesSpatial($enabled)") {
            getPrimaryPlayer()?.setAudioAttributes(attrs, false)
            getSecondaryPlayer()?.setAudioAttributes(attrs, false)
        }
        spatialRampJob?.cancel()
        spatialRampJob = serviceScope.launch {
            if (!enabled) {
                getSettings().reverbPreset = 0
                executeEffectTransition(true) {
                    reverbEffect?.setPreset(0)
                    if (virtualizer?.strengthSupported == true) {
                        virtualizer?.setStrength(0.toShort())
                    }
                    if (secondaryVirtualizer?.strengthSupported == true) {
                        secondaryVirtualizer?.setStrength(0.toShort())
                    }
                    virtualizer?.enabled = false
                    secondaryVirtualizer?.enabled = false
                }
                currentSpatialStrength = 0.toShort()
            } else {
                val sessionId = getAudioSessionId()
                if (virtualizer == null && sessionId != 0) {
                    initVirtualizer(sessionId, false, true)
                }
                val target = 800.toShort()
                val start = currentSpatialStrength
                val steps = 15

                virtualizer?.enabled = true
                secondaryVirtualizer?.enabled = true

                for (i in 0..steps) {
                    val progress = i.toFloat() / steps
                    val eased = 1f - (1f - progress) * (1f - progress)
                    val value = (start + (target - start) * eased)
                        .toInt().coerceIn(0, 1000).toShort()
                    if (virtualizer?.strengthSupported == true) {
                        virtualizer?.setStrength(value)
                    }
                    if (secondaryVirtualizer?.strengthSupported == true) {
                        secondaryVirtualizer?.setStrength(value)
                    }
                    delay(10)
                }

                currentSpatialStrength = target
            }
        }
    }

    fun releaseAll() {
        effectTransitionJob?.cancel()
        spatialRampJob?.cancel()
        runSafeUnit("AudioEffectsController", "releaseAll") {
            equalizer?.release()
            bassBoost?.release()
            virtualizer?.release()
            loudnessEffect?.releaseAll()
            reverbEffect?.releaseAll()
            dynamicsEffect?.releaseAll()
            secondaryEqualizer?.release()
            secondaryBassBoost?.release()
            secondaryVirtualizer?.release()
        }
        equalizer = null
        bassBoost = null
        virtualizer = null
        loudnessEffect = null
        reverbEffect = null
        dynamicsEffect = null
        secondaryEqualizer = null
        secondaryBassBoost = null
        secondaryVirtualizer = null
    }
}
