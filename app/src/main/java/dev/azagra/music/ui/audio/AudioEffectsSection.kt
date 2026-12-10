package dev.azagra.music.ui.audio

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.SurroundSound
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderColors
import androidx.compose.material3.SuggestionChip
import androidx.compose.material3.SuggestionChipDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.rememberSliderState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import dev.azagra.music.R
import dev.azagra.music.tools.PlaybackManager
import dev.azagra.music.ui.utils.bounceClick
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Modular Material 3 Expressive audio effects layout for EqualizerActivity:
 * - 2x2 grid of [RotaryEffectDialCard]s (Bass Boost, Virtualizer, Volume Boost, Audio Balance)
 * - Compact [CollapsibleEffectCard]s (Reverb, Dynamics / Limiter, Pitch & 432 Hz Tuning)
 *
 * Preserves 100% of existing [PlaybackManager] calls and safety dialogs without altering audio math.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AudioEffectsSection(
    playbackManager: PlaybackManager,
    isDarkTheme: Boolean,
    hasBlur: Boolean,
    hasSong: Boolean,
    dynamicAccent: Color,
    textColor: Color,
    textSecondaryColor: Color,
    sliderColors: SliderColors,
    onOpenVolumeBoostDialog: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val cardContainer = if (hasBlur && hasSong) {
        if (isDarkTheme) Color.White.copy(alpha = 0.08f) else Color.Black.copy(alpha = 0.16f)
    } else {
        MaterialTheme.colorScheme.surfaceContainerLow
    }
    val cardBorder = if (hasBlur && hasSong) {
        Color.White.copy(alpha = 0.14f)
    } else {
        MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.28f)
    }

    // Balance state (bipolar 0f..1f centered at 0.5f)
    var balanceValue by remember { mutableFloatStateOf(playbackManager.balance) }
    var balanceToggleOn by remember { mutableStateOf(abs(playbackManager.balance - 0.5f) > 0.01f) }
    LaunchedEffect(playbackManager.balance) {
        balanceValue = playbackManager.balance
        if (abs(playbackManager.balance - 0.5f) > 0.01f) {
            balanceToggleOn = true
        }
    }

    // Volume Boost safety accent escalation
    val isBoostOn = playbackManager.isLoudnessEnabled
    val currentGain = playbackManager.loudnessGain
    val boostAccent = when {
        !isBoostOn -> dynamicAccent
        currentGain <= 1000 -> Color(0xFF4CAF50)
        currentGain <= 2000 -> Color(0xFFFFA000)
        else -> Color(0xFFE53935)
    }

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        // Row 1: Bass Boost & Virtualizer / Spatial Audio
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            val bassOn = playbackManager.isBassBoostEnabled
            RotaryEffectDialCard(
                title = stringResource(R.string.bass_label),
                valueLabel = if (bassOn) "100%" else "0%",
                fraction = if (bassOn) 1f else 0f,
                checked = bassOn,
                onCheckedChange = {
                    if (!playbackManager.isEqEnabled && it) {
                        playbackManager.toggleEq()
                    }
                    playbackManager.toggleBassBoost()
                },
                onFractionChange = { newFrac ->
                    val shouldEnable = newFrac >= 0.5f
                    if (shouldEnable != playbackManager.isBassBoostEnabled) {
                        playbackManager.toggleBassBoost()
                    }
                },
                steps = 2,
                containerColor = cardContainer,
                borderColor = cardBorder,
                accentColor = dynamicAccent,
                onSurfaceColor = textColor,
                onSurfaceVariantColor = textSecondaryColor,
                modifier = Modifier.weight(1f),
            )

            val spatialOn = playbackManager.isSpatialAudioEnabled
            RotaryEffectDialCard(
                title = stringResource(R.string.spatial_audio_label),
                valueLabel = if (spatialOn) "100%" else "0%",
                fraction = if (spatialOn) 1f else 0f,
                checked = spatialOn,
                onCheckedChange = { playbackManager.toggleSpatialAudio() },
                onFractionChange = { newFrac ->
                    val shouldEnable = newFrac >= 0.5f
                    if (shouldEnable != playbackManager.isSpatialAudioEnabled) {
                        playbackManager.toggleSpatialAudio()
                    }
                },
                steps = 2,
                containerColor = cardContainer,
                borderColor = cardBorder,
                accentColor = dynamicAccent,
                onSurfaceColor = textColor,
                onSurfaceVariantColor = textSecondaryColor,
                modifier = Modifier.weight(1f),
            )
        }

        // Row 2: Volume Boost (Loudness) & Bipolar Audio Balance
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            RotaryEffectDialCard(
                title = stringResource(R.string.volume_boost_title),
                valueLabel = if (isBoostOn) "+${currentGain / 100} dB" else "0 dB",
                fraction = if (isBoostOn) (currentGain.toFloat() / 3000f).coerceIn(0f, 1f) else 0f,
                checked = isBoostOn,
                onCheckedChange = { enable ->
                    if (enable) {
                        onOpenVolumeBoostDialog()
                    } else {
                        playbackManager.setLoudnessEnabled(false, currentGain)
                    }
                },
                onFractionChange = { newFrac ->
                    val newGainMb = ((newFrac * 30f).roundToInt() * 100).coerceIn(0, 3000)
                    playbackManager.setLoudnessEnabled(newGainMb > 0, newGainMb)
                },
                steps = 30,
                containerColor = cardContainer,
                borderColor = cardBorder,
                accentColor = boostAccent,
                onSurfaceColor = textColor,
                onSurfaceVariantColor = textSecondaryColor,
                modifier = Modifier.weight(1f),
            )

            val balanceLabel = when {
                balanceValue < 0.48f -> "L ${((0.5f - balanceValue) * 200f).roundToInt()}%"
                balanceValue > 0.52f -> "R ${((balanceValue - 0.5f) * 200f).roundToInt()}%"
                else -> "C"
            }
            RotaryEffectDialCard(
                title = stringResource(R.string.balance_label),
                valueLabel = balanceLabel,
                fraction = balanceValue.coerceIn(0f, 1f),
                checked = balanceToggleOn,
                bipolar = true,
                onCheckedChange = { enabled ->
                    balanceToggleOn = enabled
                    if (!enabled) {
                        balanceValue = 0.5f
                        playbackManager.updateBalance(0.5f)
                    }
                },
                onFractionChange = { newFrac ->
                    balanceValue = newFrac
                    playbackManager.updateBalance(newFrac)
                },
                steps = 100,
                containerColor = cardContainer,
                borderColor = cardBorder,
                accentColor = dynamicAccent,
                onSurfaceColor = textColor,
                onSurfaceVariantColor = textSecondaryColor,
                modifier = Modifier.weight(1f),
            )
        }

        // Collapsible Card 1: Reverb (Discrete dot-step slider)
        val reverbNames = listOf("None", "Small Room", "Medium Room", "Large Room", "Medium Hall", "Large Hall", "Plate")
        val isSpatialOn = playbackManager.isSpatialAudioEnabled
        var currentReverb by remember { mutableIntStateOf(if (isSpatialOn) playbackManager.reverbPreset else 0) }
        LaunchedEffect(playbackManager.reverbPreset, isSpatialOn) {
            currentReverb = if (isSpatialOn) playbackManager.reverbPreset else 0
        }
        val reverbEnabled = currentReverb > 0 && isSpatialOn

        CollapsibleEffectCard(
            title = stringResource(R.string.reverb_label),
            subtitle = reverbNames.getOrElse(currentReverb) { "None" },
            icon = Icons.Default.SurroundSound,
            checked = reverbEnabled,
            expanded = reverbEnabled,
            onCheckedChange = { enable ->
                if (enable) {
                    if (!playbackManager.isSpatialAudioEnabled) {
                        playbackManager.updateSpatialAudioEnabled(true)
                    }
                    val target = if (currentReverb > 0) currentReverb else 2 // Default to Medium Room
                    currentReverb = target
                    playbackManager.updateReverbPreset(target)
                } else {
                    currentReverb = 0
                    playbackManager.updateReverbPreset(0)
                }
            },
            containerColor = cardContainer,
            borderColor = cardBorder,
            accentColor = dynamicAccent,
            onSurfaceColor = textColor,
            onSurfaceVariantColor = textSecondaryColor,
        ) {
            DiscreteStepSlider(
                selectedIndex = currentReverb.coerceIn(0, reverbNames.lastIndex),
                stepLabels = reverbNames,
                onSelectIndex = { idx ->
                    if (idx > 0 && !playbackManager.isSpatialAudioEnabled) {
                        playbackManager.updateSpatialAudioEnabled(true)
                    }
                    currentReverb = idx
                    playbackManager.updateReverbPreset(idx)
                },
                accentColor = dynamicAccent,
                labelColor = textSecondaryColor,
            )
        }

        // Collapsible Card 2: Dynamics Processing / Limiter
        val dynamicsNames = listOf("None", "Light", "Medium", "Strong", "Night")
        var currentDynamics by remember { mutableIntStateOf(playbackManager.dynamicsPreset) }
        LaunchedEffect(playbackManager.dynamicsPreset) {
            currentDynamics = playbackManager.dynamicsPreset
        }
        val dynamicsEnabled = currentDynamics > 0

        CollapsibleEffectCard(
            title = stringResource(R.string.dynamics_label),
            subtitle = dynamicsNames.getOrElse(currentDynamics) { "None" },
            icon = Icons.Default.Bolt,
            checked = dynamicsEnabled,
            expanded = dynamicsEnabled,
            onCheckedChange = { enable ->
                val target = if (enable) (if (currentDynamics > 0) currentDynamics else 1) else 0
                currentDynamics = target
                playbackManager.updateDynamicsPreset(target)
            },
            containerColor = cardContainer,
            borderColor = cardBorder,
            accentColor = dynamicAccent,
            onSurfaceColor = textColor,
            onSurfaceVariantColor = textSecondaryColor,
        ) {
            DiscreteStepSlider(
                selectedIndex = currentDynamics.coerceIn(0, dynamicsNames.lastIndex),
                stepLabels = dynamicsNames,
                onSelectIndex = { idx ->
                    currentDynamics = idx
                    playbackManager.updateDynamicsPreset(idx)
                },
                accentColor = dynamicAccent,
                labelColor = textSecondaryColor,
            )
        }

        // Collapsible Card 3: Pitch & 432 Hz Tuning
        var pitchValue by remember { mutableFloatStateOf(playbackManager.playbackPitch) }
        var pitchExpanded by remember { mutableStateOf(abs(playbackManager.playbackPitch - 1.0f) > 0.005f || playbackManager.isTuning432) }
        LaunchedEffect(playbackManager.playbackPitch, playbackManager.isTuning432) {
            pitchValue = playbackManager.playbackPitch
            if (abs(playbackManager.playbackPitch - 1.0f) > 0.005f || playbackManager.isTuning432) {
                pitchExpanded = true
            }
        }
        val pitchActive = abs(pitchValue - 1.0f) > 0.005f || playbackManager.isTuning432

        CollapsibleEffectCard(
            title = stringResource(R.string.pitch_label),
            subtitle = if (playbackManager.isTuning432) "432 Hz" else String.format(Locale.US, "%.2fx", pitchValue),
            icon = Icons.Default.GraphicEq,
            checked = pitchActive || pitchExpanded,
            expanded = pitchExpanded,
            onCheckedChange = { enable ->
                pitchExpanded = enable
                if (!enable) {
                    if (playbackManager.isTuning432) {
                        playbackManager.toggleTuning432()
                    }
                    pitchValue = 1.0f
                    playbackManager.updatePitch(1.0f)
                }
            },
            containerColor = cardContainer,
            borderColor = cardBorder,
            accentColor = dynamicAccent,
            onSurfaceColor = textColor,
            onSurfaceVariantColor = textSecondaryColor,
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                SuggestionChip(
                    onClick = { playbackManager.toggleTuning432() },
                    label = { Text("432Hz") },
                    shape = RoundedCornerShape(12.dp),
                    border = if (playbackManager.isTuning432) null else BorderStroke(1.dp, cardBorder),
                    colors = if (playbackManager.isTuning432) {
                        SuggestionChipDefaults.suggestionChipColors(
                            containerColor = dynamicAccent,
                            labelColor = Color.White,
                        )
                    } else {
                        SuggestionChipDefaults.suggestionChipColors(
                            containerColor = Color.Transparent,
                            labelColor = textColor,
                        )
                    },
                    modifier = Modifier.bounceClick(),
                )

                if (abs(pitchValue - 1.0f) > 0.005f) {
                    IconButton(
                        onClick = {
                            pitchValue = 1.0f
                            playbackManager.updatePitch(1.0f)
                        },
                        modifier = Modifier.size(34.dp).bounceClick(),
                    ) {
                        Icon(
                            imageVector = Icons.Default.Refresh,
                            contentDescription = stringResource(R.string.pitch_reset),
                            tint = dynamicAccent,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }
            }
            Spacer(modifier = Modifier.height(4.dp))
            val pitchSliderState = rememberSliderState(
                value = pitchValue.coerceIn(0.5f, 2.0f),
                trackRange = 0.5f..2.0f,
            )
            LaunchedEffect(pitchValue) {
                val clamped = pitchValue.coerceIn(0.5f, 2.0f)
                if (abs(pitchSliderState.value - clamped) > 0.001f) {
                    pitchSliderState.value = clamped
                }
            }
            Slider(
                state = pitchSliderState,
                onValueChange = {
                    pitchValue = it
                    playbackManager.updatePitch(it)
                },
                colors = sliderColors,
            )
        }
    }
}
