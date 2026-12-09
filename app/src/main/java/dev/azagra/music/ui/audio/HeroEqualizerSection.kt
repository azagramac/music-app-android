package dev.azagra.music.ui.audio

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.BluetoothAudio
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.DirectionsCar
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Headphones
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuAnchorType
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.azagra.music.R
import dev.azagra.music.audio.BluetoothCodecInfo
import dev.azagra.music.audio.HiResDspAudioProcessor
import dev.azagra.music.audio.ParametricEqPresets

enum class EqEngineMode {
    DSP_64BIT,
    SYSTEM_5BAND,
}

/**
 * Unified Material 3 Expressive Hero Equalizer card inspired by Flow Equalizer.
 *
 * - Default mode is the flagship 64-bit Double 10-band DSP ([EqEngineMode.DSP_64BIT]).
 * - Automatically highlights in audiophile Hi-Res Gold when the `Hi-Res` profile is active.
 * - Reflects automatic hands-free `Android Auto` switching live without user intervention.
 * - Preserves optional legacy 5-band Android Equalizer mode ([EqEngineMode.SYSTEM_5BAND]).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HeroEqualizerCard(
    engineMode: EqEngineMode,
    isDarkTheme: Boolean,
    hasBlur: Boolean,
    hasSong: Boolean,
    dynamicAccent: Color,
    textColor: Color,
    textSecondaryColor: Color,
    // 64-bit DSP state
    floatEqEnabled: Boolean,
    floatPresetId: String,
    floatGains: List<Float>,
    autoPreamp: Boolean,
    crossfeedMode: Int,
    isCarModeActive: Boolean,
    isAutoCarEqEnabled: Boolean,
    onToggleFloatEq: (Boolean) -> Unit,
    onSelectFloatPreset: (String) -> Unit,
    onFloatBandChange: (Int, Float) -> Unit,
    onToggleAutoPreamp: (Boolean) -> Unit,
    onSelectCrossfeed: (Int) -> Unit,
    // Legacy 5-band system EQ state
    systemEqEnabled: Boolean,
    systemActivePreset: String,
    systemBandGainsDb: List<Float>,
    systemBandLabels: List<String>,
    systemMinDb: Float,
    systemMaxDb: Float,
    systemPresets: List<String>,
    systemCustomPresets: List<Pair<String, List<Short>>>,
    onToggleSystemEq: (Boolean) -> Unit,
    onSystemBandChange: (Int, Float) -> Unit,
    onSelectSystemBuiltInPreset: (Int) -> Unit,
    onSelectSystemCustomPreset: (String, List<Short>) -> Unit,
    modifier: Modifier = Modifier,
) {
    val haptics = LocalHapticFeedback.current
    val autoCarOverrideActive = engineMode == EqEngineMode.DSP_64BIT && isCarModeActive && isAutoCarEqEnabled
    val effectivePresetId = if (autoCarOverrideActive) ParametricEqPresets.ID_ANDROID_AUTO else floatPresetId
    val matchedFloatPreset = ParametricEqPresets.PRESETS.firstOrNull { it.id == effectivePresetId }
    val isHiResSelected = engineMode == EqEngineMode.DSP_64BIT && matchedFloatPreset?.isHiResHighlight == true

    val hiResGold = EqThemeTokens.hiResAccent(isDarkTheme)
    val cardAccent = if (isHiResSelected) hiResGold else dynamicAccent

    val cardBg = if (hasBlur && hasSong) {
        if (isDarkTheme) Color.White.copy(alpha = 0.08f) else Color.Black.copy(alpha = 0.16f)
    } else {
        MaterialTheme.colorScheme.surfaceContainerLow
    }
    val headerBg = if (hasBlur && hasSong) {
        if (isDarkTheme) Color.White.copy(alpha = 0.10f) else Color.Black.copy(alpha = 0.18f)
    } else {
        MaterialTheme.colorScheme.surfaceContainerHigh
    }
    val cardBorder = if (isHiResSelected) {
        BorderStroke(1.dp, hiResGold.copy(alpha = 0.50f))
    } else if (hasBlur && hasSong) {
        BorderStroke(1.dp, Color.White.copy(alpha = 0.14f))
    } else {
        BorderStroke(0.75.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.28f))
    }

    val eqChecked = when (engineMode) {
        EqEngineMode.DSP_64BIT -> floatEqEnabled || autoCarOverrideActive
        EqEngineMode.SYSTEM_5BAND -> systemEqEnabled
    }

    var presetMenuExpanded by remember { mutableStateOf(false) }
    var crossfeedExpanded by remember { mutableStateOf(false) }

    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(28.dp),
        color = cardBg,
        border = cardBorder,
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            // Top rounded header bar (Equalizer + Engine badge + M3 Switch)
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp, bottomStart = 18.dp, bottomEnd = 18.dp),
                color = headerBg,
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 18.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.weight(1f),
                    ) {
                        Text(
                            text = stringResource(R.string.section_equalizer),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = textColor,
                            maxLines = 1,
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = cardAccent.copy(alpha = 0.16f),
                        ) {
                            Text(
                                text = when {
                                    autoCarOverrideActive -> stringResource(R.string.eq_badge_auto_car)
                                    engineMode == EqEngineMode.DSP_64BIT -> stringResource(R.string.eq_badge_64bit)
                                    else -> stringResource(R.string.eq_badge_5band)
                                },
                                color = cardAccent,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                            )
                        }
                    }

                    Switch(
                        checked = eqChecked,
                        onCheckedChange = { enabled ->
                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            when (engineMode) {
                                EqEngineMode.DSP_64BIT -> onToggleFloatEq(enabled)
                                EqEngineMode.SYSTEM_5BAND -> onToggleSystemEq(enabled)
                            }
                        },
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = if (isHiResSelected) Color.Black else MaterialTheme.colorScheme.onPrimary,
                            checkedTrackColor = cardAccent,
                        ),
                    )
                }
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 14.dp),
            ) {
                // Interactive Spline Curve + Vertical Band Sliders
                if (engineMode == EqEngineMode.DSP_64BIT) {
                    val displayedGains = if (autoCarOverrideActive) {
                        ParametricEqPresets.findById(ParametricEqPresets.ID_ANDROID_AUTO).gainsDb
                    } else {
                        floatGains
                    }
                    EqSplineCurveSlider(
                        gainsDb = displayedGains,
                        frequencyLabels = ParametricEqPresets.FREQUENCY_LABELS,
                        onBandChange = { bandIdx, newGain ->
                            if (!autoCarOverrideActive) {
                                onFloatBandChange(bandIdx, newGain)
                            }
                        },
                        minDb = -12f,
                        maxDb = 12f,
                        enabled = floatEqEnabled && !autoCarOverrideActive,
                        accentColor = cardAccent,
                        labelColor = textSecondaryColor,
                        graphHeight = 205.dp,
                    )
                } else {
                    if (systemBandGainsDb.isNotEmpty()) {
                        EqSplineCurveSlider(
                            gainsDb = systemBandGainsDb,
                            frequencyLabels = systemBandLabels,
                            onBandChange = onSystemBandChange,
                            minDb = systemMinDb,
                            maxDb = systemMaxDb,
                            enabled = systemEqEnabled,
                            accentColor = cardAccent,
                            labelColor = textSecondaryColor,
                            graphHeight = 205.dp,
                        )
                    } else {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(160.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = stringResource(R.string.eq_empty_hint),
                                color = textSecondaryColor,
                                style = MaterialTheme.typography.bodyMedium,
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(14.dp))

                // Presets Outlined Dropdown (Flow Equalizer style)
                val currentPresetDisplayName = when (engineMode) {
                    EqEngineMode.DSP_64BIT -> matchedFloatPreset?.name ?: stringResource(R.string.eq_preset_custom)
                    EqEngineMode.SYSTEM_5BAND -> systemActivePreset
                }

                ExposedDropdownMenuBox(
                    expanded = presetMenuExpanded,
                    onExpandedChange = {
                        if (!autoCarOverrideActive && (engineMode == EqEngineMode.DSP_64BIT || systemEqEnabled)) {
                            presetMenuExpanded = it
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    OutlinedTextField(
                        value = currentPresetDisplayName,
                        onValueChange = {},
                        readOnly = true,
                        singleLine = true,
                        enabled = !autoCarOverrideActive && (engineMode == EqEngineMode.DSP_64BIT || systemEqEnabled),
                        label = { Text(stringResource(R.string.hires_dsp_presets)) },
                        leadingIcon = if (isHiResSelected) {
                            {
                                Box(
                                    modifier = Modifier
                                        .size(10.dp)
                                        .clip(CircleShape)
                                        .background(hiResGold),
                                )
                            }
                        } else null,
                        trailingIcon = {
                            ExposedDropdownMenuDefaults.TrailingIcon(expanded = presetMenuExpanded)
                        },
                        shape = RoundedCornerShape(16.dp),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = cardAccent,
                            unfocusedBorderColor = if (isHiResSelected) hiResGold.copy(alpha = 0.6f) else textSecondaryColor.copy(alpha = 0.35f),
                            focusedLabelColor = cardAccent,
                            unfocusedLabelColor = textSecondaryColor,
                            focusedTextColor = if (isHiResSelected) hiResGold else textColor,
                            unfocusedTextColor = if (isHiResSelected) hiResGold else textColor,
                            disabledTextColor = textColor.copy(alpha = 0.7f),
                            disabledBorderColor = textSecondaryColor.copy(alpha = 0.25f),
                        ),
                        modifier = Modifier
                            .menuAnchor(ExposedDropdownMenuAnchorType.PrimaryNotEditable)
                            .fillMaxWidth(),
                    )

                    ExposedDropdownMenu(
                        expanded = presetMenuExpanded,
                        onDismissRequest = { presetMenuExpanded = false },
                    ) {
                        if (engineMode == EqEngineMode.DSP_64BIT) {
                            ParametricEqPresets.PRESETS.forEach { preset ->
                                val isPresetHiRes = preset.isHiResHighlight
                                val isSelected = preset.id == effectivePresetId
                                DropdownMenuItem(
                                    text = {
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            if (isPresetHiRes) {
                                                Box(
                                                    modifier = Modifier
                                                        .size(9.dp)
                                                        .clip(CircleShape)
                                                        .background(hiResGold),
                                                )
                                                Spacer(modifier = Modifier.width(8.dp))
                                            }
                                            Text(
                                                text = preset.name,
                                                color = if (isPresetHiRes) hiResGold else MaterialTheme.colorScheme.onSurface,
                                                fontWeight = if (isSelected || isPresetHiRes) FontWeight.Bold else FontWeight.Normal,
                                            )
                                        }
                                    },
                                    trailingIcon = if (isSelected) {
                                        {
                                            Icon(
                                                imageVector = Icons.Default.Check,
                                                contentDescription = null,
                                                tint = if (isPresetHiRes) hiResGold else dynamicAccent,
                                                modifier = Modifier.size(18.dp),
                                            )
                                        }
                                    } else null,
                                    onClick = {
                                        presetMenuExpanded = false
                                        onSelectFloatPreset(preset.id)
                                    },
                                )
                            }
                        } else {
                            systemPresets.forEachIndexed { idx, name ->
                                DropdownMenuItem(
                                    text = { Text(name) },
                                    trailingIcon = if (name == systemActivePreset) {
                                        { Icon(Icons.Default.Check, contentDescription = null, tint = dynamicAccent, modifier = Modifier.size(18.dp)) }
                                    } else null,
                                    onClick = {
                                        presetMenuExpanded = false
                                        onSelectSystemBuiltInPreset(idx)
                                    },
                                )
                            }
                            systemCustomPresets.forEach { (name, levels) ->
                                DropdownMenuItem(
                                    text = { Text(name, fontWeight = FontWeight.Medium) },
                                    trailingIcon = if (name == systemActivePreset) {
                                        { Icon(Icons.Default.Check, contentDescription = null, tint = dynamicAccent, modifier = Modifier.size(18.dp)) }
                                    } else null,
                                    onClick = {
                                        presetMenuExpanded = false
                                        onSelectSystemCustomPreset(name, levels)
                                    },
                                )
                            }
                        }
                    }
                }

                // Inline DSP Controls Row (Auto-Preamp & BS2B Crossfeed) — only in 64-bit DSP mode
                if (engineMode == EqEngineMode.DSP_64BIT) {
                    Spacer(modifier = Modifier.height(10.dp))
                    val crossfeedLabels = listOf(
                        stringResource(R.string.crossfeed_off),
                        stringResource(R.string.crossfeed_gentle),
                        stringResource(R.string.crossfeed_standard),
                        stringResource(R.string.crossfeed_cmoy),
                    )
                    val crossfeedModes = listOf(
                        HiResDspAudioProcessor.CROSSFEED_OFF,
                        HiResDspAudioProcessor.CROSSFEED_GENTLE,
                        HiResDspAudioProcessor.CROSSFEED_STANDARD,
                        HiResDspAudioProcessor.CROSSFEED_CMOY,
                    )
                    val crossfeedIndex = crossfeedModes.indexOf(crossfeedMode).coerceAtLeast(0)
                    val crossfeedActive = crossfeedMode != HiResDspAudioProcessor.CROSSFEED_OFF && !isCarModeActive

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        FilterChip(
                            selected = autoPreamp,
                            onClick = { onToggleAutoPreamp(!autoPreamp) },
                            label = {
                                Text(
                                    text = stringResource(R.string.hires_dsp_auto_preamp),
                                    fontSize = 12.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            },
                            leadingIcon = if (autoPreamp) {
                                {
                                    Icon(
                                        imageVector = Icons.Default.Check,
                                        contentDescription = null,
                                        modifier = Modifier.size(15.dp),
                                    )
                                }
                            } else null,
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = cardAccent.copy(alpha = 0.20f),
                                selectedLabelColor = cardAccent,
                                selectedLeadingIconColor = cardAccent,
                            ),
                            modifier = Modifier.weight(1f),
                        )

                        FilterChip(
                            selected = crossfeedActive || crossfeedExpanded,
                            onClick = { crossfeedExpanded = !crossfeedExpanded },
                            label = {
                                val statusText = if (isCarModeActive) {
                                    stringResource(R.string.eq_crossfeed_car_short)
                                } else {
                                    "${stringResource(R.string.eq_crossfeed_short)}: ${crossfeedLabels[crossfeedIndex]}"
                                }
                                Text(
                                    text = statusText,
                                    fontSize = 12.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            },
                            leadingIcon = {
                                Icon(
                                    imageVector = Icons.Default.Tune,
                                    contentDescription = null,
                                    modifier = Modifier.size(15.dp),
                                )
                            },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = cardAccent.copy(alpha = 0.20f),
                                selectedLabelColor = cardAccent,
                                selectedLeadingIconColor = cardAccent,
                            ),
                            modifier = Modifier.weight(1f),
                        )
                    }

                    AnimatedVisibility(
                        visible = crossfeedExpanded,
                        enter = expandVertically() + fadeIn(),
                        exit = shrinkVertically() + fadeOut(),
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 8.dp),
                        ) {
                            if (isCarModeActive) {
                                Text(
                                    text = stringResource(R.string.crossfeed_car_bypass),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = cardAccent,
                                    modifier = Modifier.padding(bottom = 6.dp),
                                )
                            }
                            DiscreteStepSlider(
                                selectedIndex = crossfeedIndex,
                                stepLabels = crossfeedLabels,
                                onSelectIndex = { idx -> onSelectCrossfeed(crossfeedModes[idx]) },
                                enabled = !isCarModeActive,
                                accentColor = cardAccent,
                                labelColor = textSecondaryColor,
                            )
                        }
                    }
                }
            }
        }
    }
}

/**
 * Live output route & automatic EQ profile status pill (inspired by Flow Equalizer's bottom pill).
 */
@Composable
fun ActiveAudioRouteBanner(
    isCarModeActive: Boolean,
    isAutoCarEqEnabled: Boolean,
    bluetoothCodecInfo: BluetoothCodecInfo?,
    floatEqEnabled: Boolean,
    floatPresetId: String,
    isHiResDspActive: Boolean,
    isDarkTheme: Boolean,
    hasBlur: Boolean,
    hasSong: Boolean,
    dynamicAccent: Color,
    modifier: Modifier = Modifier,
) {
    val autoCarActive = isCarModeActive && isAutoCarEqEnabled
    val activePreset = ParametricEqPresets.PRESETS.firstOrNull {
        it.id == if (autoCarActive) ParametricEqPresets.ID_ANDROID_AUTO else floatPresetId
    }
    val isHiRes = activePreset?.isHiResHighlight == true && (floatEqEnabled || autoCarActive)
    val accent = if (isHiRes) EqThemeTokens.hiResAccent(isDarkTheme) else dynamicAccent

    val icon = when {
        isCarModeActive -> Icons.Default.DirectionsCar
        bluetoothCodecInfo != null -> Icons.Default.BluetoothAudio
        isHiRes -> Icons.Default.AutoAwesome
        isHiResDspActive -> Icons.Default.GraphicEq
        else -> Icons.Default.Headphones
    }

    val bannerText = when {
        autoCarActive -> stringResource(R.string.eq_route_banner_car_auto)
        bluetoothCodecInfo != null -> {
            val ratePart = bluetoothCodecInfo.sampleRateHz?.let { "${it / 1000}k" }
            val bitsPart = bluetoothCodecInfo.bitsPerSample?.let { "${it}b" }
            val codecDetail = listOfNotNull(bluetoothCodecInfo.codecName, listOfNotNull(ratePart, bitsPart).joinToString("/").takeIf { it.isNotBlank() }).joinToString(" ")
            val profilePart = if (floatEqEnabled) (activePreset?.name ?: stringResource(R.string.eq_preset_custom)) else stringResource(R.string.hires_dsp_bypassed)
            "$codecDetail · $profilePart"
        }
        floatEqEnabled -> {
            val profilePart = activePreset?.name ?: stringResource(R.string.eq_preset_custom)
            "${stringResource(R.string.hires_dsp_active)} · $profilePart"
        }
        else -> stringResource(R.string.eq_route_banner_bitperfect)
    }

    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        color = if (hasBlur && hasSong) {
            if (isDarkTheme) Color.White.copy(alpha = 0.10f) else Color.Black.copy(alpha = 0.22f)
        } else {
            accent.copy(alpha = 0.12f)
        },
        border = BorderStroke(0.75.dp, accent.copy(alpha = 0.35f)),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = accent,
                modifier = Modifier.size(18.dp),
            )
            Spacer(modifier = Modifier.width(10.dp))
            Text(
                text = bannerText,
                color = if (hasBlur && hasSong) Color.White else MaterialTheme.colorScheme.onSurface,
                fontSize = 12.5.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}
