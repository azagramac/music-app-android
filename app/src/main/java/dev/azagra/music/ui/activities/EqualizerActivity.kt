package dev.azagra.music.ui.activities

import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Dangerous
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PowerSettingsNew
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.SurroundSound
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import dev.azagra.music.R
import dev.azagra.music.audio.HiResDspAudioProcessor
import dev.azagra.music.audio.ParametricEqPresets
import dev.azagra.music.tools.PlaybackManager
import dev.azagra.music.tools.SettingsManager
import dev.azagra.music.tools.Song
import dev.azagra.music.ui.audio.ActiveAudioRouteBanner
import dev.azagra.music.ui.audio.AudioEffectsSection
import dev.azagra.music.ui.audio.EqEngineMode
import dev.azagra.music.ui.audio.HeroEqualizerCard
import dev.azagra.music.ui.components.AppBlurBackdrop
import dev.azagra.music.ui.components.BouncySwitch
import dev.azagra.music.ui.components.rememberBlurSheetColors
import dev.azagra.music.ui.theme.MusicTheme
import dev.azagra.music.ui.theme.getControlsPrimaryColor
import dev.azagra.music.ui.utils.bounceClick
import kotlinx.coroutines.delay
import kotlin.math.roundToInt

class EqualizerActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val settingsManager = SettingsManager.getInstance(this)
        enableEdgeToEdge()
        setContent {
            val themeMode = settingsManager.themeMode
            val systemInDarkTheme = isSystemInDarkTheme()
            val targetDarkTheme = when (themeMode) {
                1 -> false
                2 -> true
                else -> systemInDarkTheme
            }
            val useCustomColors = settingsManager.useCustomColors
            val customColorPalette = settingsManager.customColorPalette

            MusicTheme(
                darkTheme = targetDarkTheme,
                useCustomColors = useCustomColors,
                customColorPalette = customColorPalette
            ) {
                EqualizerScreen(onBack = { finish() })
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Suppress("DEPRECATION")
@Composable
fun EqualizerScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val playbackManager = remember { PlaybackManager.getInstance(context) }
    val settingsManager = SettingsManager.getInstance(context)
    val currentSong = playbackManager.currentSong
    val isDarkTheme = when (settingsManager.themeMode) {
        1 -> false
        2 -> true
        else -> isSystemInDarkTheme()
    }
    val hasBlurBackground = settingsManager.isBlurEnabled && ((isDarkTheme && settingsManager.isBlurDarkMode) || (!isDarkTheme && settingsManager.isBlurLightMode))
    val useCustomControlsColor = settingsManager.useCustomControlsColor
    val controlsColorPalette = settingsManager.controlsColorPalette
    val activePrimary = getControlsPrimaryColor(useCustomControlsColor, controlsColorPalette)

    val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()

    var showSaveDialog by remember { mutableStateOf(false) }
    var showVolumeBoostDialog by remember { mutableStateOf(false) }
    var saveDialogName by remember { mutableStateOf("") }
    var showOverflowMenu by remember { mutableStateOf(false) }
    var eqEngineMode by remember {
        mutableStateOf(
            if (!playbackManager.isFloatEqEnabled && playbackManager.isEqEnabled) {
                EqEngineMode.SYSTEM_5BAND
            } else {
                EqEngineMode.DSP_64BIT
            }
        )
    }
    val effectiveEngineMode = if (playbackManager.isCarModeActive) EqEngineMode.DSP_64BIT else eqEngineMode
    val isEnabled = playbackManager.isEqEnabled
    val activePreset = playbackManager.activeEqPresetName
    val isCustom = playbackManager.isCustomPreset(activePreset)

    val textColor = if (hasBlurBackground && currentSong != null) Color.White else MaterialTheme.colorScheme.onSurface
    val textSecondaryColor = if (hasBlurBackground && currentSong != null) Color.White.copy(alpha = 0.7f) else MaterialTheme.colorScheme.onSurfaceVariant
    val iconTintPrimary = if (hasBlurBackground && currentSong != null) (if (useCustomControlsColor) activePrimary else Color.White) else (if (useCustomControlsColor) activePrimary else MaterialTheme.colorScheme.primary)

    val sliderColors = SliderDefaults.colors(
        thumbColor = if (hasBlurBackground && currentSong != null && !useCustomControlsColor) Color.White else activePrimary,
        activeTrackColor = if (hasBlurBackground && currentSong != null && !useCustomControlsColor) Color.White else activePrimary,
        inactiveTrackColor = if (hasBlurBackground && currentSong != null) Color.White.copy(alpha = 0.25f) else MaterialTheme.colorScheme.surfaceVariant
    )

    if (showSaveDialog) {
        AlertDialog(
            onDismissRequest = { showSaveDialog = false },
            containerColor = if (hasBlurBackground) (if (isDarkTheme) Color(0xFF1E1E1E).copy(alpha = 0.95f) else Color(0xFFF5F5F5).copy(alpha = 0.95f)) else MaterialTheme.colorScheme.surfaceContainerHigh,
            title = {
                Text(
                    stringResource(R.string.eq_title),
                    color = textColor,
                    fontWeight = FontWeight.Bold
                )
            },
            text = {
                OutlinedTextField(
                    value = saveDialogName,
                    onValueChange = { saveDialogName = it },
                    label = { Text(stringResource(R.string.preset_name)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(16.dp)
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        if (saveDialogName.isNotBlank()) {
                            playbackManager.saveCustomEqPreset(saveDialogName.trim())
                            showSaveDialog = false
                        }
                    },
                    modifier = Modifier.bounceClick()
                ) {
                    Text(stringResource(R.string.save), color = iconTintPrimary, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { showSaveDialog = false },
                    modifier = Modifier.bounceClick()
                ) {
                    Text(stringResource(R.string.cancel), color = textSecondaryColor)
                }
            },
            shape = RoundedCornerShape(28.dp)
        )
    }

    if (showVolumeBoostDialog) {
        VolumeBoostDialog(
            initialEnabled = playbackManager.isLoudnessEnabled,
            initialGain = playbackManager.loudnessGain,
            currentSong = currentSong,
            onDismiss = { showVolumeBoostDialog = false },
            onConfirm = { enabled, gain ->
                playbackManager.setLoudnessEnabled(enabled, gain)
                showVolumeBoostDialog = false
            }
        )
    }

    AppBlurBackdrop(
        hasBlurBackground = hasBlurBackground,
        isDarkTheme = isDarkTheme,
        currentSong = currentSong
    ) {
        Scaffold(
            modifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
            containerColor = if (hasBlurBackground && currentSong != null) Color.Transparent else MaterialTheme.colorScheme.surface,
            topBar = {
                LargeTopAppBar(
                    title = {
                        Text(
                            stringResource(R.string.section_equalizer),
                            fontWeight = FontWeight.Bold,
                            style = MaterialTheme.typography.headlineLarge,
                            color = if (hasBlurBackground && currentSong != null) Color.White else (if (useCustomControlsColor) activePrimary else MaterialTheme.colorScheme.primary)
                        )
                    },
                    navigationIcon = {
                        IconButton(
                            onClick = onBack,
                            modifier = Modifier.bounceClick()
                        ) {
                            Surface(
                                shape = CircleShape,
                                color = if (hasBlurBackground && currentSong != null) Color.White.copy(alpha = 0.15f) else MaterialTheme.colorScheme.primary.copy(alpha = 0.1f),
                                modifier = Modifier.size(40.dp)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        Icons.AutoMirrored.Filled.ArrowBack,
                                        contentDescription = stringResource(R.string.cd_back),
                                        tint = if (hasBlurBackground && currentSong != null) Color.White else (if (useCustomControlsColor) activePrimary else MaterialTheme.colorScheme.primary),
                                        modifier = Modifier.size(24.dp)
                                    )
                                }
                            }
                        }
                    },
                    actions = {
                        Box {
                            IconButton(
                                onClick = { showOverflowMenu = true },
                                modifier = Modifier.bounceClick()
                            ) {
                                Surface(
                                    shape = CircleShape,
                                    color = if (hasBlurBackground && currentSong != null) Color.White.copy(alpha = 0.15f) else MaterialTheme.colorScheme.primary.copy(alpha = 0.1f),
                                    modifier = Modifier.size(40.dp)
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Icon(
                                            Icons.Default.MoreVert,
                                            contentDescription = stringResource(R.string.eq_menu_more),
                                            tint = if (hasBlurBackground && currentSong != null) Color.White else (if (useCustomControlsColor) activePrimary else MaterialTheme.colorScheme.primary),
                                            modifier = Modifier.size(22.dp)
                                        )
                                    }
                                }
                            }
                            DropdownMenu(
                                expanded = showOverflowMenu,
                                onDismissRequest = { showOverflowMenu = false }
                            ) {
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.eq_mode_64bit)) },
                                    trailingIcon = if (effectiveEngineMode == EqEngineMode.DSP_64BIT) {
                                        { Icon(Icons.Default.Check, contentDescription = null, tint = iconTintPrimary) }
                                    } else null,
                                    onClick = {
                                        eqEngineMode = EqEngineMode.DSP_64BIT
                                        showOverflowMenu = false
                                    }
                                )
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.eq_mode_5band)) },
                                    enabled = !playbackManager.isCarModeActive,
                                    trailingIcon = if (effectiveEngineMode == EqEngineMode.SYSTEM_5BAND) {
                                        { Icon(Icons.Default.Check, contentDescription = null, tint = iconTintPrimary) }
                                    } else null,
                                    onClick = {
                                        eqEngineMode = EqEngineMode.SYSTEM_5BAND
                                        showOverflowMenu = false
                                    }
                                )
                                HorizontalDivider()
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.restore_defaults)) },
                                    leadingIcon = { Icon(Icons.Default.Refresh, contentDescription = null) },
                                    onClick = {
                                        showOverflowMenu = false
                                        if (effectiveEngineMode == EqEngineMode.DSP_64BIT) {
                                            playbackManager.resetFloatEq()
                                        } else {
                                            playbackManager.resetEq()
                                        }
                                    }
                                )
                                if (effectiveEngineMode == EqEngineMode.SYSTEM_5BAND && isEnabled) {
                                    DropdownMenuItem(
                                        text = { Text(stringResource(R.string.cd_save_preset)) },
                                        leadingIcon = { Icon(Icons.Default.Add, contentDescription = null) },
                                        onClick = {
                                            showOverflowMenu = false
                                            val saved = playbackManager.getSavedCustomPresets()
                                            var counter = 1
                                            val existingNames = saved.map { it.first }.toSet()
                                            while (existingNames.contains("Custom $counter")) counter++
                                            saveDialogName = "Custom $counter"
                                            showSaveDialog = true
                                        }
                                    )
                                    if (isCustom) {
                                        DropdownMenuItem(
                                            text = { Text(stringResource(R.string.cd_delete_preset), color = MaterialTheme.colorScheme.error) },
                                            leadingIcon = { Icon(Icons.Default.Delete, contentDescription = null, tint = MaterialTheme.colorScheme.error) },
                                            onClick = {
                                                showOverflowMenu = false
                                                playbackManager.deleteCustomEqPreset(activePreset)
                                            }
                                        )
                                    }
                                }
                            }
                        }
                    },
                    scrollBehavior = scrollBehavior,
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = if (hasBlurBackground && currentSong != null) Color.Transparent else MaterialTheme.colorScheme.surface,
                        scrolledContainerColor = if (hasBlurBackground && currentSong != null) Color.Transparent else MaterialTheme.colorScheme.surface,
                        titleContentColor = if (hasBlurBackground && currentSong != null) Color.White else MaterialTheme.colorScheme.onSurface
                    )
                )
            }
        ) { innerPadding ->
            Column(
                modifier = Modifier
                    .padding(innerPadding)
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp, vertical = 8.dp)
            ) {
                // Live Output Route & Automatic Profile Banner
                ActiveAudioRouteBanner(
                    isCarModeActive = playbackManager.isCarModeActive,
                    isAutoCarEqEnabled = playbackManager.isAutoCarEqEnabled,
                    bluetoothCodecInfo = playbackManager.bluetoothCodecInfo,
                    floatEqEnabled = playbackManager.isFloatEqEnabled,
                    floatPresetId = playbackManager.floatEqPresetId,
                    isHiResDspActive = playbackManager.isHiResDspActive,
                    isDarkTheme = isDarkTheme,
                    hasBlur = hasBlurBackground,
                    hasSong = currentSong != null,
                    dynamicAccent = activePrimary,
                )

                Spacer(modifier = Modifier.height(14.dp))

                // Unified Hero Equalizer Card (64-bit 10-band DSP by default; optional System 5-band via menu)
                val numBands = playbackManager.eqBandsCount
                val bandRange = playbackManager.eqBandsRange
                val friendlyNames = listOf(
                    stringResource(R.string.band_sub_bass),
                    stringResource(R.string.band_bass),
                    stringResource(R.string.band_mid),
                    stringResource(R.string.band_presence),
                    stringResource(R.string.band_brilliance),
                )
                LaunchedEffect(playbackManager.currentSong, playbackManager.isPlaying, playbackManager.isEqEnabled, effectiveEngineMode) {
                    if (effectiveEngineMode == EqEngineMode.SYSTEM_5BAND) {
                        playbackManager.refreshEqState()
                        if (playbackManager.currentSong != null || playbackManager.isPlaying) {
                            var attempts = 0
                            while ((playbackManager.eqBandsCount <= 0 || playbackManager.eqBandsRange == null) && attempts < 50) {
                                delay(200)
                                playbackManager.refreshEqState()
                                if (playbackManager.eqBandsCount > 0 && playbackManager.eqBandsRange != null) break
                                attempts++
                            }
                        }
                    }
                }

                val systemMinDb = (bandRange?.getOrNull(0)?.toFloat() ?: -1500f) / 100f
                val systemMaxDb = (bandRange?.getOrNull(1)?.toFloat() ?: 1500f) / 100f
                val systemBandGainsDb = if (numBands > 0 && bandRange != null) {
                    List(numBands.toInt()) { idx ->
                        (playbackManager.eqBandLevels.getOrElse(idx) { 0.toShort() }.toFloat()) / 100f
                    }
                } else emptyList()
                val systemBandLabels = if (numBands > 0 && bandRange != null) {
                    List(numBands.toInt()) { idx ->
                        val freq = playbackManager.getEqCenterFreq(idx.toShort())
                        val freqLabel = if (freq >= 1000000) "${freq / 1000000}k" else "${freq / 1000}"
                        friendlyNames.getOrElse(idx) { freqLabel }
                    }
                } else emptyList()

                HeroEqualizerCard(
                    engineMode = effectiveEngineMode,
                    isDarkTheme = isDarkTheme,
                    hasBlur = hasBlurBackground,
                    hasSong = currentSong != null,
                    dynamicAccent = activePrimary,
                    textColor = textColor,
                    textSecondaryColor = textSecondaryColor,
                    floatEqEnabled = playbackManager.isFloatEqEnabled,
                    floatPresetId = playbackManager.floatEqPresetId,
                    floatGains = playbackManager.floatEqGains,
                    autoPreamp = playbackManager.isFloatEqAutoPreamp,
                    crossfeedMode = playbackManager.crossfeedMode,
                    isCarModeActive = playbackManager.isCarModeActive,
                    isAutoCarEqEnabled = playbackManager.isAutoCarEqEnabled,
                    onToggleFloatEq = { playbackManager.toggleFloatEq(it) },
                    onSelectFloatPreset = { playbackManager.applyFloatEqPreset(it) },
                    onFloatBandChange = { bandIdx, db -> playbackManager.setFloatEqBand(bandIdx, db) },
                    onToggleAutoPreamp = { playbackManager.updateFloatEqAutoPreamp(it) },
                    onSelectCrossfeed = { playbackManager.updateCrossfeedMode(it) },
                    systemEqEnabled = isEnabled,
                    systemActivePreset = activePreset,
                    systemBandGainsDb = systemBandGainsDb,
                    systemBandLabels = systemBandLabels,
                    systemMinDb = systemMinDb,
                    systemMaxDb = systemMaxDb,
                    systemPresets = playbackManager.getEqPresets(),
                    systemCustomPresets = playbackManager.getSavedCustomPresets(),
                    onToggleSystemEq = { enabled ->
                        if (enabled != playbackManager.isEqEnabled) {
                            playbackManager.toggleEq()
                        }
                    },
                    onSystemBandChange = { bandIdx, db ->
                        val milliBel = (db * 100f).roundToInt().coerceIn(
                            bandRange?.getOrNull(0)?.toInt() ?: -1500,
                            bandRange?.getOrNull(1)?.toInt() ?: 1500,
                        ).toShort()
                        playbackManager.setEqBandLevel(bandIdx.toShort(), milliBel)
                    },
                    onSelectSystemBuiltInPreset = { idx -> playbackManager.applyEqPreset(idx.toShort()) },
                    onSelectSystemCustomPreset = { name, levels -> playbackManager.applyCustomPreset(name, levels) },
                )

                Spacer(modifier = Modifier.height(20.dp))

                // Section 2: 2x2 Rotary Effect Dials + Collapsible Reverb / Dynamics / Tuning Cards
                AudioEffectsSection(
                    playbackManager = playbackManager,
                    isDarkTheme = isDarkTheme,
                    hasBlur = hasBlurBackground,
                    hasSong = currentSong != null,
                    dynamicAccent = activePrimary,
                    textColor = textColor,
                    textSecondaryColor = textSecondaryColor,
                    sliderColors = sliderColors,
                    onOpenVolumeBoostDialog = { showVolumeBoostDialog = true },
                )

                Spacer(modifier = Modifier.height(32.dp))
            }
        }
    }
}

@Composable
fun VolumeBoostDialog(
    initialEnabled: Boolean,
    initialGain: Int,
    currentSong: Song? = null,
    onDismiss: () -> Unit,
    onConfirm: (Boolean, Int) -> Unit
) {
    val context = LocalContext.current
    val playbackManager = remember { PlaybackManager.getInstance(context) }
    val blurColors = rememberBlurSheetColors(currentSong)

    var boostEnabled by remember { mutableStateOf(initialEnabled) }
    var boostGain by remember {
        mutableIntStateOf(if (initialGain > 0) initialGain else 1000)
    }

    val warningLevel = when {
        boostGain <= 1000 -> 1 // Safe: 0..10 dB (1000 mB)
        boostGain <= 2000 -> 2 // High: 11..20 dB (2000 mB)
        else -> 3              // Extreme: 21..30 dB (3000 mB)
    }

    val warningColor = when (warningLevel) {
        1 -> Color(0xFF4CAF50)
        2 -> Color(0xFFFFA000)
        else -> Color(0xFFE53935)
    }

    val warningIcon = when (warningLevel) {
        1 -> Icons.Default.CheckCircle
        2 -> Icons.Default.WarningAmber
        else -> Icons.Default.Dangerous
    }

    val gainDb = boostGain / 100

    val warningTitle = when (warningLevel) {
        1 -> stringResource(R.string.volume_boost_level_safe_title, gainDb.toString())
        2 -> stringResource(R.string.volume_boost_level_med_title, gainDb.toString())
        else -> stringResource(R.string.volume_boost_level_high_title, gainDb.toString())
    }

    val warningDesc = when (warningLevel) {
        1 -> stringResource(R.string.volume_boost_level_safe_desc)
        2 -> stringResource(R.string.volume_boost_level_med_desc)
        else -> stringResource(R.string.volume_boost_level_high_desc)
    }

    Dialog(
        onDismissRequest = {
            playbackManager.setLoudnessEnabled(initialEnabled, initialGain)
            onDismiss()
        },
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        AppBlurBackdrop(
            hasBlurBackground = blurColors.hasBlur,
            isDarkTheme = blurColors.isDark,
            currentSong = currentSong,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp)
                .widthIn(max = 400.dp),
            shape = RoundedCornerShape(28.dp),
            isSheet = true
        ) {
            Surface(
                color = Color.Transparent,
                shape = RoundedCornerShape(28.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(24.dp)
                        .verticalScroll(rememberScrollState()),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    // Header Icon
                    Surface(
                        shape = CircleShape,
                        color = if (boostEnabled) warningColor.copy(alpha = 0.18f) else if (blurColors.hasBlur) blurColors.primaryTint.copy(alpha = 0.2f) else MaterialTheme.colorScheme.primaryContainer,
                        modifier = Modifier.size(52.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = if (boostEnabled) warningIcon else Icons.AutoMirrored.Filled.VolumeUp,
                                contentDescription = null,
                                tint = if (boostEnabled) warningColor else blurColors.primaryTint,
                                modifier = Modifier.size(26.dp)
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(16.dp))

                    Text(
                        text = stringResource(R.string.volume_boost_title),
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Bold,
                        color = blurColors.textColor,
                        textAlign = TextAlign.Center
                    )

                    Spacer(modifier = Modifier.height(6.dp))

                    Text(
                        text = stringResource(R.string.volume_boost_desc),
                        style = MaterialTheme.typography.bodySmall,
                        color = blurColors.textSecondaryColor,
                        textAlign = TextAlign.Center
                    )

                    Spacer(modifier = Modifier.height(20.dp))

                    // Switch Row
                    Surface(
                        shape = RoundedCornerShape(20.dp),
                        color = blurColors.itemContainerColor,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(
                                modifier = Modifier.weight(1f),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = if (boostEnabled) Icons.Default.Bolt else Icons.Default.PowerSettingsNew,
                                    contentDescription = null,
                                    tint = if (boostEnabled) warningColor else blurColors.textSecondaryColor,
                                    modifier = Modifier.size(22.dp)
                                )
                                Spacer(modifier = Modifier.width(12.dp))
                                Text(
                                    text = stringResource(R.string.volume_boost_enable_switch),
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    color = blurColors.textColor
                                )
                            }
                            BouncySwitch(
                                checked = boostEnabled,
                                onCheckedChange = { checked ->
                                    boostEnabled = checked
                                    playbackManager.setLoudnessEnabled(checked, boostGain)
                                },
                                thumbContent = {
                                    Icon(
                                        imageVector = if (boostEnabled) Icons.Default.Check else Icons.Default.Close,
                                        contentDescription = null,
                                        modifier = Modifier.size(SwitchDefaults.IconSize)
                                    )
                                }
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(16.dp))

                    // Warning & Gain Control
                    if (!boostEnabled) {
                        // Off state: Warning of consequences
                        Surface(
                            shape = RoundedCornerShape(20.dp),
                            color = MaterialTheme.colorScheme.errorContainer.copy(alpha = if (blurColors.hasBlur) 0.22f else 0.4f),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(16.dp),
                                verticalAlignment = Alignment.Top
                            ) {
                                Icon(
                                    imageVector = Icons.Default.WarningAmber,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.error,
                                    modifier = Modifier.size(22.dp)
                                )
                                Spacer(modifier = Modifier.width(12.dp))
                                Text(
                                    text = stringResource(R.string.volume_boost_warning_off),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = if (blurColors.hasBlur && blurColors.isDark) Color.White.copy(alpha = 0.9f) else MaterialTheme.colorScheme.onErrorContainer
                                )
                            }
                        }
                    } else {
                        // On state: Dynamic warning level card
                        Surface(
                            shape = RoundedCornerShape(20.dp),
                            color = warningColor.copy(alpha = if (blurColors.hasBlur) 0.16f else 0.12f),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(16.dp)
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(
                                        imageVector = warningIcon,
                                        contentDescription = null,
                                        tint = warningColor,
                                        modifier = Modifier.size(20.dp)
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(
                                        text = warningTitle,
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.Bold,
                                        color = warningColor
                                    )
                                }
                                Spacer(modifier = Modifier.height(6.dp))
                                Text(
                                    text = warningDesc,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = blurColors.textColor.copy(alpha = 0.85f)
                                )
                            }
                        }

                        Spacer(modifier = Modifier.height(16.dp))

                        // Expressive Gain Badge
                        Surface(
                            shape = RoundedCornerShape(20.dp),
                            color = warningColor.copy(alpha = 0.2f)
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.Center
                            ) {
                                Text(
                                    text = "+$gainDb dB",
                                    style = MaterialTheme.typography.headlineMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = warningColor
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = "(${((boostGain.toFloat() / 3000f) * 100).toInt()}% extra)",
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    color = blurColors.textSecondaryColor
                                )
                            }
                        }

                        Spacer(modifier = Modifier.height(16.dp))

                        // Quick preset chips: +5, +10, +15, +20, +25, +30 dB
                        val boostPresets = listOf(500, 1000, 1500, 2000, 2500, 3000)
                        LazyRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            items(boostPresets) { presetGain ->
                                val isSelected = boostGain == presetGain
                                val chipDb = presetGain / 100
                                val chipColor = when {
                                    presetGain <= 1000 -> Color(0xFF4CAF50)
                                    presetGain <= 2000 -> Color(0xFFFFA000)
                                    else -> Color(0xFFE53935)
                                }
                                FilterChip(
                                    selected = isSelected,
                                    onClick = {
                                        boostGain = presetGain
                                        playbackManager.setLoudnessEnabled(true, presetGain)
                                    },
                                    label = {
                                        Text(
                                            text = "+${chipDb}dB",
                                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal
                                        )
                                    },
                                    shape = RoundedCornerShape(12.dp),
                                    border = null,
                                    colors = FilterChipDefaults.filterChipColors(
                                        selectedContainerColor = chipColor.copy(alpha = 0.35f),
                                        selectedLabelColor = if (blurColors.hasBlur) blurColors.textColor else MaterialTheme.colorScheme.onSurface,
                                        containerColor = blurColors.itemContainerColor,
                                        labelColor = blurColors.textSecondaryColor
                                    ),
                                    modifier = Modifier.bounceClick()
                                )
                            }
                        }

                        Spacer(modifier = Modifier.height(16.dp))

                        // Stepper + Slider
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            FilledTonalIconButton(
                                onClick = {
                                    val next = (boostGain - 100).coerceAtLeast(100)
                                    boostGain = next
                                    playbackManager.setLoudnessEnabled(true, next)
                                },
                                enabled = boostGain > 100,
                                modifier = Modifier.size(44.dp).bounceClick(),
                                shape = CircleShape
                            ) {
                                Icon(Icons.Default.Remove, contentDescription = null)
                            }

                            Slider(
                                state = rememberSliderState(
                                    value = boostGain.toFloat(),
                                    steps = 28,
                                    trackRange = 100f..3000f
                                ),
                                onValueChange = { newVal ->
                                    val rounded = ((newVal / 100).roundToInt() * 100).coerceIn(100, 3000)
                                    boostGain = rounded
                                    playbackManager.setLoudnessEnabled(true, rounded)
                                },
                                modifier = Modifier
                                    .weight(1f)
                                    .padding(horizontal = 8.dp),
                                colors = SliderDefaults.colors(
                                    thumbColor = warningColor,
                                    activeTrackColor = warningColor,
                                    inactiveTrackColor = warningColor.copy(alpha = 0.25f)
                                )
                            )

                            FilledTonalIconButton(
                                onClick = {
                                    val next = (boostGain + 100).coerceAtMost(3000)
                                    boostGain = next
                                    playbackManager.setLoudnessEnabled(true, next)
                                },
                                enabled = boostGain < 3000,
                                modifier = Modifier.size(44.dp).bounceClick(),
                                shape = CircleShape
                            ) {
                                Icon(Icons.Default.Add, contentDescription = null)
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(24.dp))

                    // Dialog Actions (Cancel / Save)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.End,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        TextButton(
                            onClick = {
                                playbackManager.setLoudnessEnabled(initialEnabled, initialGain)
                                onDismiss()
                            },
                            shape = RoundedCornerShape(16.dp),
                            modifier = Modifier.bounceClick()
                        ) {
                            Text(stringResource(R.string.cancel), color = blurColors.textSecondaryColor)
                        }

                        Spacer(modifier = Modifier.width(8.dp))

                        val confirmBtnColor = if (boostEnabled) warningColor else (if (blurColors.hasBlur) blurColors.primaryTint else MaterialTheme.colorScheme.primary)
                        val confirmTextColor = if (blurColors.hasBlur && blurColors.isDark) Color.Black else Color.White

                        Button(
                            onClick = {
                                playbackManager.setLoudnessEnabled(boostEnabled, boostGain)
                                onConfirm(boostEnabled, boostGain)
                            },
                            shape = RoundedCornerShape(16.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = confirmBtnColor,
                                contentColor = confirmTextColor
                            ),
                            modifier = Modifier.bounceClick()
                        ) {
                            Text(
                                text = stringResource(R.string.save),
                                fontWeight = FontWeight.SemiBold,
                                color = confirmTextColor
                            )
                        }
                    }
                }
            }
        }
    }
}
