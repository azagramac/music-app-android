package dev.azagra.music.ui.activities

import dev.azagra.music.BuildConfig
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.widget.Toast
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ExitToApp
import androidx.compose.material.icons.filled.AllInclusive
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Bluetooth
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Cloud
import androidx.compose.material.icons.filled.DirectionsCar
import androidx.compose.material.icons.filled.Equalizer
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.HighQuality
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Route
import androidx.compose.material.icons.filled.Speaker
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material.icons.filled.Tune
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.TextObfuscationMode
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.material3.OutlinedSecureTextField
import dev.azagra.music.providers.ProvidersManager
import dev.azagra.music.providers.ScrobbleManager
import dev.azagra.music.security.CredentialVault
import dev.azagra.music.security.VaultUnlockDialog
import kotlinx.coroutines.launch
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import dev.azagra.music.R
import dev.azagra.music.audio.AudioAnalysisManager
import dev.azagra.music.audio.HiResCriterion
import dev.azagra.music.audio.RealQualityVerdict
import dev.azagra.music.audio.ReplayGainMode
import dev.azagra.music.hardware.NothingGlyphController
import dev.azagra.music.library.MusicProvider
import dev.azagra.music.tools.SettingsManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import dev.azagra.music.ui.audio.ActiveAudioRouteBanner
import dev.azagra.music.ui.components.BouncySwitch
import androidx.compose.ui.graphics.Color
import dev.azagra.music.tools.PlaybackManager
import dev.azagra.music.ui.components.AppBlurBackdrop
import dev.azagra.music.ui.theme.MusicTheme
import dev.azagra.music.ui.utils.bounceClick
import androidx.lifecycle.compose.collectAsStateWithLifecycle

class AudioSettingsActivity : AppCompatActivity() {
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
            var useCustomColors by remember { mutableStateOf(settingsManager.useCustomColors) }
            var customColorPalette by remember { mutableIntStateOf(settingsManager.customColorPalette) }
            var useAmoledPitchBlack by remember { mutableStateOf(settingsManager.useAmoledPitchBlack) }

            MusicTheme(
                darkTheme = targetDarkTheme,
                useCustomColors = useCustomColors,
                customColorPalette = customColorPalette,
                useAmoledPitchBlack = useAmoledPitchBlack
            ) {
                AudioSettingsScreen(onBack = { finish() })
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AudioSettingsScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val resources = LocalResources.current
    val settingsManager = remember { SettingsManager.getInstance(context) }
    val playbackManager = remember { PlaybackManager.getInstance(context) }
    val currentSong = playbackManager.currentSong
    val themeMode = settingsManager.themeMode
    val isSystemDark = isSystemInDarkTheme()
    val isDarkTheme = when (themeMode) {
        1 -> false
        2 -> true
        else -> isSystemDark
    }
    val hasBlurBackground = settingsManager.isBlurEnabled && ((isDarkTheme && settingsManager.isBlurDarkMode) || (!isDarkTheme && settingsManager.isBlurLightMode))

    var enableHiFi by remember { mutableStateOf(settingsManager.enableHiFi) }
    var hiResCriterion by remember { mutableIntStateOf(settingsManager.hiResCriterion) }
    var showHiResCriterionDialog by remember { mutableStateOf(false) }
    var showLossyHeadroomDialog by remember { mutableStateOf(false) }
    var showReplayGainModeDialog by remember { mutableStateOf(false) }
    var showReplayGainTargetDialog by remember { mutableStateOf(false) }
    var showQualityReportDialog by remember { mutableStateOf(false) }
    var qualityReportItems by remember { mutableStateOf<List<dev.azagra.music.data.AudioAnalysis>>(emptyList()) }
    var qualityReportFilter by remember { mutableStateOf<RealQualityVerdict?>(null) }
    val analysisManager = remember { AudioAnalysisManager.getInstance(context) }
    val analysisProgress by analysisManager.progress.collectAsStateWithLifecycle()
    val settingsScope = rememberCoroutineScope()
    var is32BitFloatEnabled by remember { mutableStateOf(settingsManager.is32BitFloatEnabled) }
    var isExclusiveModeEnabled by remember { mutableStateOf(settingsManager.isExclusiveModeEnabled) }
    var isOffloadEnabled by remember { mutableStateOf(settingsManager.isOffloadEnabled) }
    var isSkipSilenceEnabled by remember { mutableStateOf(settingsManager.isSkipSilenceEnabled) }
    var isCrossfade by remember { mutableStateOf(settingsManager.isCrossfade) }
    var crossfadeDurationSeconds by remember { mutableIntStateOf(settingsManager.crossfadeDurationSeconds) }
    var seamlessLooping by remember { mutableStateOf(settingsManager.seamlessLooping) }
    var stopOnTaskRemoved by remember { mutableStateOf(settingsManager.stopOnTaskRemoved) }
    var showCrossfadeDialog by remember { mutableStateOf(false) }
    var showDevicePickerDialog by remember { mutableStateOf(false) }
    var showAutoResumeDelayDialog by remember { mutableStateOf(false) }
    var showRemoteCacheDialog by remember { mutableStateOf(false) }
    var showScrobbleDialog by remember { mutableStateOf(false) }
    var showGlyphModeDialog by remember { mutableStateOf(false) }

    val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()

    if (showHiResCriterionDialog) {
        val selectedCriterion = HiResCriterion.fromId(hiResCriterion)
        AlertDialog(
            onDismissRequest = { showHiResCriterionDialog = false },
            containerColor = if (hasBlurBackground) (if (isDarkTheme) Color(0xFF1E1E1E).copy(alpha = 0.95f) else Color(0xFFF5F5F5).copy(alpha = 0.95f)) else MaterialTheme.colorScheme.surfaceContainerHigh,
            title = {
                Text(
                    stringResource(R.string.hires_criterion_title),
                    fontWeight = FontWeight.Bold,
                    color = if (hasBlurBackground) Color.White else MaterialTheme.colorScheme.onSurface
                )
            },
            text = {
                Column(modifier = Modifier.fillMaxWidth()) {
                    val options = listOf(
                        Triple(
                            HiResCriterion.STRICT,
                            stringResource(R.string.hires_criterion_strict),
                            stringResource(R.string.hires_criterion_strict_desc)
                        ),
                        Triple(
                            HiResCriterion.CATALOG,
                            stringResource(R.string.hires_criterion_catalog),
                            stringResource(R.string.hires_criterion_catalog_desc)
                        )
                    )
                    options.forEach { (criterion, label, desc) ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    hiResCriterion = criterion.id
                                    settingsManager.hiResCriterion = criterion.id
                                    showHiResCriterionDialog = false
                                }
                                .padding(vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            RadioButton(
                                selected = selectedCriterion == criterion,
                                onClick = {
                                    hiResCriterion = criterion.id
                                    settingsManager.hiResCriterion = criterion.id
                                    showHiResCriterionDialog = false
                                }
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = label,
                                    style = MaterialTheme.typography.bodyLarge,
                                    fontWeight = FontWeight.SemiBold,
                                    color = if (hasBlurBackground) Color.White else MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = desc,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = if (hasBlurBackground) Color.White.copy(alpha = 0.75f) else MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showHiResCriterionDialog = false }) {
                    Text(stringResource(R.string.cancel))
                }
            }
        )
    }

    if (showQualityReportDialog) {
        LaunchedEffect(showQualityReportDialog, analysisProgress.analyzedCount) {
            qualityReportItems = withContext(Dispatchers.IO) {
                analysisManager.getAllAnalyses().filter { it.qualityVerdict != null }
            }
        }
        val filtered = remember(qualityReportItems, qualityReportFilter) {
            val f = qualityReportFilter
            if (f == null) qualityReportItems
            else qualityReportItems.filter { it.qualityVerdict == f.name }
        }
        AlertDialog(
            onDismissRequest = { showQualityReportDialog = false },
            containerColor = if (hasBlurBackground) (if (isDarkTheme) Color(0xFF1E1E1E).copy(alpha = 0.96f) else Color(0xFFF5F5F5).copy(alpha = 0.96f)) else MaterialTheme.colorScheme.surfaceContainerHigh,
            title = {
                Text(
                    stringResource(R.string.quality_report_title),
                    fontWeight = FontWeight.Bold,
                    color = if (hasBlurBackground) Color.White else MaterialTheme.colorScheme.onSurface
                )
            },
            text = {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 420.dp)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = stringResource(R.string.quality_hint_disclaimer),
                        style = MaterialTheme.typography.bodySmall,
                        color = if (hasBlurBackground) Color.White.copy(alpha = 0.72f) else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    // Filter chips row
                    val filters = listOf<Pair<RealQualityVerdict?, String>>(
                        null to "${stringResource(R.string.quality_report_filter_all)} (${qualityReportItems.size})",
                        RealQualityVerdict.GENUINE to "${stringResource(R.string.quality_verdict_genuine)} (${qualityReportItems.count { it.qualityVerdict == RealQualityVerdict.GENUINE.name }})",
                        RealQualityVerdict.SUSPECT_TRANSCODE to "${stringResource(R.string.quality_verdict_suspect_transcode)} (${qualityReportItems.count { it.qualityVerdict == RealQualityVerdict.SUSPECT_TRANSCODE.name }})",
                        RealQualityVerdict.PADDED_BIT_DEPTH to "${stringResource(R.string.quality_verdict_padded_bit_depth)} (${qualityReportItems.count { it.qualityVerdict == RealQualityVerdict.PADDED_BIT_DEPTH.name }})",
                        RealQualityVerdict.UPSAMPLED_SUSPECT to "${stringResource(R.string.quality_verdict_upsampled_suspect)} (${qualityReportItems.count { it.qualityVerdict == RealQualityVerdict.UPSAMPLED_SUSPECT.name }})",
                        RealQualityVerdict.LOSSY_SOURCE to "${stringResource(R.string.quality_verdict_lossy_source)} (${qualityReportItems.count { it.qualityVerdict == RealQualityVerdict.LOSSY_SOURCE.name }})",
                    )
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        filters.forEach { (verdict, label) ->
                            FilterChip(
                                selected = qualityReportFilter == verdict,
                                onClick = { qualityReportFilter = verdict },
                                label = { Text(label, style = MaterialTheme.typography.labelMedium) }
                            )
                        }
                    }
                    HorizontalDivider()
                    if (filtered.isEmpty()) {
                        Text(
                            text = stringResource(R.string.quality_report_empty),
                            style = MaterialTheme.typography.bodyMedium,
                            color = if (hasBlurBackground) Color.White.copy(alpha = 0.8f) else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    } else {
                        filtered.take(60).forEach { entry ->
                            val fileName = entry.trackKey.substringAfterLast('/')
                            val cutoff = entry.spectralCutoffHz?.let { String.format(java.util.Locale.US, "%.1f kHz", it / 1000.0) } ?: "—"
                            val bits = entry.effectiveBitDepth?.let { "$it-bit" } ?: ""
                            Column(modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                                Text(
                                    text = fileName,
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.Medium,
                                    color = if (hasBlurBackground) Color.White else MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = "${entry.qualityVerdict} • $cutoff ${if (bits.isNotEmpty()) "• $bits" else ""}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = if (hasBlurBackground) Color.White.copy(alpha = 0.7f) else MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        settingsScope.launch {
                            val songs = withContext(Dispatchers.IO) { MusicProvider(context).getCachedSongs() }
                            analysisManager.startLibraryScan(songs, ignoreChargingConstraint = true)
                        }
                    }
                ) {
                    Text(stringResource(R.string.quality_report_scan_library))
                }
            },
            dismissButton = {
                TextButton(onClick = { showQualityReportDialog = false }) {
                    Text(stringResource(R.string.cancel))
                }
            }
        )
    }

    if (showReplayGainModeDialog) {
        val currentMode = ReplayGainMode.fromId(playbackManager.replayGainMode)
        val options = listOf(
            ReplayGainMode.OFF to stringResource(R.string.replaygain_mode_off),
            ReplayGainMode.TRACK to stringResource(R.string.replaygain_mode_track),
            ReplayGainMode.ALBUM to stringResource(R.string.replaygain_mode_album),
        )
        AlertDialog(
            onDismissRequest = { showReplayGainModeDialog = false },
            containerColor = if (hasBlurBackground) (if (isDarkTheme) Color(0xFF1E1E1E).copy(alpha = 0.95f) else Color(0xFFF5F5F5).copy(alpha = 0.95f)) else MaterialTheme.colorScheme.surfaceContainerHigh,
            title = {
                Text(
                    stringResource(R.string.replaygain_mode_title),
                    fontWeight = FontWeight.Bold,
                    color = if (hasBlurBackground) Color.White else MaterialTheme.colorScheme.onSurface
                )
            },
            text = {
                Column(modifier = Modifier.fillMaxWidth()) {
                    options.forEach { (mode, label) ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    playbackManager.updateReplayGainMode(mode.id)
                                    showReplayGainModeDialog = false
                                }
                                .padding(vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            RadioButton(
                                selected = currentMode == mode,
                                onClick = {
                                    playbackManager.updateReplayGainMode(mode.id)
                                    showReplayGainModeDialog = false
                                }
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = label,
                                style = MaterialTheme.typography.bodyLarge,
                                color = if (hasBlurBackground) Color.White else MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showReplayGainModeDialog = false }) {
                    Text(stringResource(R.string.cancel))
                }
            }
        )
    }

    if (showReplayGainTargetDialog) {
        val currentTarget = playbackManager.replayGainTargetLufs
        val options = listOf(
            -14.0f to "-14 LUFS",
            -16.0f to "-16 LUFS",
            -18.0f to stringResource(R.string.replaygain_target_recommended),
            -23.0f to "-23 LUFS (EBU R128)",
        )
        AlertDialog(
            onDismissRequest = { showReplayGainTargetDialog = false },
            containerColor = if (hasBlurBackground) (if (isDarkTheme) Color(0xFF1E1E1E).copy(alpha = 0.95f) else Color(0xFFF5F5F5).copy(alpha = 0.95f)) else MaterialTheme.colorScheme.surfaceContainerHigh,
            title = {
                Text(
                    stringResource(R.string.replaygain_target_title),
                    fontWeight = FontWeight.Bold,
                    color = if (hasBlurBackground) Color.White else MaterialTheme.colorScheme.onSurface
                )
            },
            text = {
                Column(modifier = Modifier.fillMaxWidth()) {
                    options.forEach { (lufs, label) ->
                        val isSelected = kotlin.math.abs(currentTarget - lufs) < 0.25f
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    playbackManager.updateReplayGainTargetLufs(lufs)
                                    showReplayGainTargetDialog = false
                                }
                                .padding(vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            RadioButton(
                                selected = isSelected,
                                onClick = {
                                    playbackManager.updateReplayGainTargetLufs(lufs)
                                    showReplayGainTargetDialog = false
                                }
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = label,
                                style = MaterialTheme.typography.bodyLarge,
                                color = if (hasBlurBackground) Color.White else MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showReplayGainTargetDialog = false }) {
                    Text(stringResource(R.string.cancel))
                }
            }
        )
    }

    if (showLossyHeadroomDialog) {
        val currentDb = playbackManager.lossyHeadroomDb
        val options = listOf(
            0.0f to stringResource(R.string.audio_lossy_headroom_off),
            -1.0f to "-1.0 dB",
            -1.5f to stringResource(R.string.audio_lossy_headroom_recommended),
            -2.0f to "-2.0 dB",
            -3.0f to "-3.0 dB",
        )
        AlertDialog(
            onDismissRequest = { showLossyHeadroomDialog = false },
            containerColor = if (hasBlurBackground) (if (isDarkTheme) Color(0xFF1E1E1E).copy(alpha = 0.95f) else Color(0xFFF5F5F5).copy(alpha = 0.95f)) else MaterialTheme.colorScheme.surfaceContainerHigh,
            title = {
                Text(
                    stringResource(R.string.audio_lossy_headroom_title),
                    fontWeight = FontWeight.Bold,
                    color = if (hasBlurBackground) Color.White else MaterialTheme.colorScheme.onSurface
                )
            },
            text = {
                Column(modifier = Modifier.fillMaxWidth()) {
                    options.forEach { (db, label) ->
                        val isSelected = kotlin.math.abs(currentDb - db) < 0.05f
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    playbackManager.updateLossyHeadroomDb(db)
                                    showLossyHeadroomDialog = false
                                }
                                .padding(vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            RadioButton(
                                selected = isSelected,
                                onClick = {
                                    playbackManager.updateLossyHeadroomDb(db)
                                    showLossyHeadroomDialog = false
                                }
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = label,
                                style = MaterialTheme.typography.bodyLarge,
                                color = if (hasBlurBackground) Color.White else MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showLossyHeadroomDialog = false }) {
                    Text(stringResource(R.string.cancel))
                }
            }
        )
    }

    if (showDevicePickerDialog) {
        val outputDevices = remember(playbackManager.preferredAudioDeviceId) {
            playbackManager.getAvailableAudioOutputDevices()
        }
        AlertDialog(
            onDismissRequest = { showDevicePickerDialog = false },
            containerColor = if (hasBlurBackground) (if (isDarkTheme) Color(0xFF1E1E1E).copy(alpha = 0.95f) else Color(0xFFF5F5F5).copy(alpha = 0.95f)) else MaterialTheme.colorScheme.surfaceContainerHigh,
            title = {
                Text(
                    stringResource(R.string.audio_preferred_device_title),
                    fontWeight = FontWeight.Bold,
                    color = if (hasBlurBackground) Color.White else MaterialTheme.colorScheme.onSurface
                )
            },
            text = {
                Column(modifier = Modifier.fillMaxWidth()) {
                    val selectedId = playbackManager.preferredAudioDeviceId
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                playbackManager.updatePreferredAudioDeviceId(-1)
                                showDevicePickerDialog = false
                            }
                            .padding(vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        RadioButton(
                            selected = selectedId < 0,
                            onClick = {
                                playbackManager.updatePreferredAudioDeviceId(-1)
                                showDevicePickerDialog = false
                            }
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = stringResource(R.string.audio_preferred_device_auto),
                            color = if (hasBlurBackground) Color.White else MaterialTheme.colorScheme.onSurface
                        )
                    }
                    outputDevices.forEach { dev ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    playbackManager.updatePreferredAudioDeviceId(dev.id)
                                    showDevicePickerDialog = false
                                }
                                .padding(vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            RadioButton(
                                selected = selectedId == dev.id,
                                onClick = {
                                    playbackManager.updatePreferredAudioDeviceId(dev.id)
                                    showDevicePickerDialog = false
                                }
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Column {
                                Text(
                                    text = dev.name,
                                    fontWeight = FontWeight.Medium,
                                    color = if (hasBlurBackground) Color.White else MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = dev.typeLabel,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = if (hasBlurBackground) Color.White.copy(alpha = 0.7f) else MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showDevicePickerDialog = false }) {
                    Text(stringResource(R.string.cancel))
                }
            }
        )
    }

    if (showAutoResumeDelayDialog) {
        val options = listOf(0, 1, 2, 3, 5)
        AlertDialog(
            onDismissRequest = { showAutoResumeDelayDialog = false },
            containerColor = if (hasBlurBackground) (if (isDarkTheme) Color(0xFF1E1E1E).copy(alpha = 0.95f) else Color(0xFFF5F5F5).copy(alpha = 0.95f)) else MaterialTheme.colorScheme.surfaceContainerHigh,
            title = {
                Text(
                    stringResource(R.string.auto_resume_delay_title),
                    fontWeight = FontWeight.Bold,
                    color = if (hasBlurBackground) Color.White else MaterialTheme.colorScheme.onSurface
                )
            },
            text = {
                Column(modifier = Modifier.fillMaxWidth()) {
                    val curDelay = playbackManager.autoResumeDelaySeconds
                    options.forEach { sec ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    playbackManager.updateAutoResumeDelaySeconds(sec)
                                    showAutoResumeDelayDialog = false
                                }
                                .padding(vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            RadioButton(
                                selected = curDelay == sec,
                                onClick = {
                                    playbackManager.updateAutoResumeDelaySeconds(sec)
                                    showAutoResumeDelayDialog = false
                                }
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = stringResource(R.string.auto_resume_delay_desc, sec),
                                color = if (hasBlurBackground) Color.White else MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showAutoResumeDelayDialog = false }) {
                    Text(stringResource(R.string.cancel))
                }
            }
        )
    }

    if (showRemoteCacheDialog) {
        val limitsMb = listOf(0, 512, 1024, 2048, 5120)
        val usedMb = String.format(java.util.Locale.US, "%.1f", playbackManager.getRemoteAudioCacheUsedBytes() / (1024.0 * 1024.0))
        AlertDialog(
            onDismissRequest = { showRemoteCacheDialog = false },
            containerColor = if (hasBlurBackground) (if (isDarkTheme) Color(0xFF1E1E1E).copy(alpha = 0.95f) else Color(0xFFF5F5F5).copy(alpha = 0.95f)) else MaterialTheme.colorScheme.surfaceContainerHigh,
            title = {
                Text(
                    stringResource(R.string.remote_cache_title),
                    fontWeight = FontWeight.Bold,
                    color = if (hasBlurBackground) Color.White else MaterialTheme.colorScheme.onSurface
                )
            },
            text = {
                Column(modifier = Modifier.fillMaxWidth()) {
                    val curMb = playbackManager.remoteAudioCacheSizeMb
                    Text(
                        text = stringResource(
                            R.string.remote_cache_desc,
                            if (curMb <= 0) stringResource(R.string.disabled) else "${curMb} MB",
                            usedMb
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = if (hasBlurBackground) Color.White.copy(alpha = 0.75f) else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(bottom = 8.dp)
                    )
                    limitsMb.forEach { limit ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    playbackManager.updateRemoteAudioCacheSizeMb(limit)
                                    showRemoteCacheDialog = false
                                }
                                .padding(vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            RadioButton(
                                selected = curMb == limit,
                                onClick = {
                                    playbackManager.updateRemoteAudioCacheSizeMb(limit)
                                    showRemoteCacheDialog = false
                                }
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = when (limit) {
                                    0 -> stringResource(R.string.disabled)
                                    512 -> "512 MB"
                                    else -> "${limit / 1024} GB"
                                },
                                color = if (hasBlurBackground) Color.White else MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                    Spacer(modifier = Modifier.height(8.dp))
                    OutlinedButton(
                        onClick = {
                            playbackManager.clearRemoteAudioCache()
                            Toast.makeText(context, resources.getString(R.string.remote_cache_cleared), Toast.LENGTH_SHORT).show()
                            showRemoteCacheDialog = false
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(stringResource(R.string.remote_cache_clear))
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showRemoteCacheDialog = false }) {
                    Text(stringResource(R.string.cancel))
                }
            }
        )
    }

    if (showScrobbleDialog) {
        val coroutineScope = rememberCoroutineScope()
        val credentialVault = remember { CredentialVault.getInstance(context) }
        val isVaultLocked by credentialVault.isLockedFlow.collectAsStateWithLifecycle()
        val isSensitiveVerified by credentialVault.isSensitiveVerifiedFlow.collectAsStateWithLifecycle()
        val requiresVaultAuth = isVaultLocked || (credentialVault.isEncryptionEnabled && !isSensitiveVerified)
        var showScrobbleUnlock by remember { mutableStateOf(false) }

        val lbTokenState = remember(requiresVaultAuth) { TextFieldState(if (requiresVaultAuth) "" else playbackManager.listenBrainzToken) }
        var lfmApiKey by remember(requiresVaultAuth) { mutableStateOf(if (requiresVaultAuth) "" else settingsManager.lastFmApiKey) }
        val lfmSecretState = remember(requiresVaultAuth) { TextFieldState(if (requiresVaultAuth) "" else settingsManager.lastFmApiSecret) }
        var lfmUser by remember(requiresVaultAuth) { mutableStateOf(settingsManager.lastFmUsername) }
        val lfmPassState = rememberTextFieldState()
        var isLoggingIn by remember { mutableStateOf(false) }

        if (showScrobbleUnlock) {
            VaultUnlockDialog(
                hasBlurBackground = hasBlurBackground,
                isDarkTheme = isDarkTheme,
                onUnlocked = {
                    showScrobbleUnlock = false
                    ProvidersManager.getInstance(context).reloadFromVault()
                    playbackManager.refreshCredentialsFromVault()
                    Toast.makeText(context, resources.getString(R.string.vault_unlocked_toast), Toast.LENGTH_SHORT).show()
                },
                onDismiss = { showScrobbleUnlock = false },
            )
        }

        AlertDialog(
            onDismissRequest = { showScrobbleDialog = false },
            containerColor = if (hasBlurBackground) (if (isDarkTheme) Color(0xFF1E1E1E).copy(alpha = 0.95f) else Color(0xFFF5F5F5).copy(alpha = 0.95f)) else MaterialTheme.colorScheme.surfaceContainerHigh,
            title = {
                Text(
                    stringResource(R.string.scrobble_section_title),
                    fontWeight = FontWeight.Bold,
                    color = if (hasBlurBackground) Color.White else MaterialTheme.colorScheme.onSurface
                )
            },
            text = {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = stringResource(R.string.subsonic_sync_title),
                            modifier = Modifier.weight(1f).padding(end = 8.dp),
                            color = if (hasBlurBackground) Color.White else MaterialTheme.colorScheme.onSurface
                        )
                        BouncySwitch(
                            checked = playbackManager.isSubsonicSyncEnabled,
                            onCheckedChange = { playbackManager.updateSubsonicSyncEnabled(it) }
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = stringResource(R.string.scrobble_broadcast_title),
                            modifier = Modifier.weight(1f).padding(end = 8.dp),
                            color = if (hasBlurBackground) Color.White else MaterialTheme.colorScheme.onSurface
                        )
                        BouncySwitch(
                            checked = playbackManager.isScrobbleBroadcastEnabled,
                            onCheckedChange = { playbackManager.updateScrobbleBroadcastEnabled(it) }
                        )
                    }
                    if (requiresVaultAuth) {
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = MaterialTheme.colorScheme.errorContainer,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Column(
                                modifier = Modifier.padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Lock,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.onErrorContainer,
                                        modifier = Modifier.size(18.dp),
                                    )
                                    Text(
                                        text = stringResource(R.string.vault_locked_banner_title),
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.onErrorContainer,
                                    )
                                }
                                Text(
                                    text = stringResource(R.string.vault_locked_banner_desc),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onErrorContainer,
                                )
                                Button(
                                    onClick = { showScrobbleUnlock = true },
                                    modifier = Modifier.fillMaxWidth(),
                                ) {
                                    Text(stringResource(R.string.vault_unlock_action))
                                }
                            }
                        }
                    }
                    OutlinedSecureTextField(
                        state = lbTokenState,
                        enabled = !requiresVaultAuth,
                        label = { Text(stringResource(R.string.listenbrainz_token_label)) },
                        textObfuscationMode = TextObfuscationMode.Hidden,
                        modifier = Modifier.fillMaxWidth()
                    )
                    HorizontalDivider()
                    Text(
                        text = if (playbackManager.isLastFmConnected) {
                            stringResource(R.string.lastfm_connected_as, playbackManager.lastFmUsername.ifBlank { "Last.fm" })
                        } else {
                            stringResource(R.string.lastfm_login_title)
                        },
                        fontWeight = FontWeight.Bold,
                        color = if (hasBlurBackground) Color.White else MaterialTheme.colorScheme.onSurface
                    )
                    if (playbackManager.isLastFmConnected) {
                        OutlinedButton(
                            onClick = { playbackManager.clearLastFmSession() },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(stringResource(R.string.lastfm_sign_out))
                        }
                    } else {
                        OutlinedTextField(
                            value = lfmApiKey,
                            onValueChange = { lfmApiKey = it },
                            label = { Text(stringResource(R.string.lastfm_api_key_label)) },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        OutlinedSecureTextField(
                            state = lfmSecretState,
                            label = { Text(stringResource(R.string.lastfm_api_secret_label)) },
                            textObfuscationMode = TextObfuscationMode.Hidden,
                            modifier = Modifier.fillMaxWidth()
                        )
                        OutlinedTextField(
                            value = lfmUser,
                            onValueChange = { lfmUser = it },
                            label = { Text(stringResource(R.string.lastfm_username_label)) },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        OutlinedSecureTextField(
                            state = lfmPassState,
                            label = { Text(stringResource(R.string.lastfm_password_label)) },
                            textObfuscationMode = TextObfuscationMode.Hidden,
                            modifier = Modifier.fillMaxWidth()
                        )
                        Button(
                            enabled = !requiresVaultAuth && !isLoggingIn && lfmApiKey.isNotBlank() && lfmSecretState.text.isNotBlank() && lfmUser.isNotBlank() && lfmPassState.text.isNotBlank(),
                            onClick = {
                                isLoggingIn = true
                                val secretStr = lfmSecretState.text.toString()
                                val passStr = lfmPassState.text.toString()
                                coroutineScope.launch {
                                    val res = ScrobbleManager.authenticateLastFm(lfmApiKey, secretStr, lfmUser, passStr)
                                    isLoggingIn = false
                                    res.onSuccess { sessionKey ->
                                        playbackManager.saveLastFmSession(lfmApiKey, secretStr, lfmUser, sessionKey)
                                        Toast.makeText(context, resources.getString(R.string.lastfm_connected_as, lfmUser), Toast.LENGTH_SHORT).show()
                                    }.onFailure { err ->
                                        Toast.makeText(context, err.message ?: "Error", Toast.LENGTH_SHORT).show()
                                    }
                                }
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(stringResource(R.string.lastfm_sign_in))
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        if (!requiresVaultAuth) {
                            playbackManager.updateListenBrainzToken(lbTokenState.text.toString())
                        }
                        showScrobbleDialog = false
                    }
                ) {
                    Text(stringResource(R.string.save))
                }
            },
            dismissButton = {
                TextButton(onClick = { showScrobbleDialog = false }) {
                    Text(stringResource(R.string.cancel))
                }
            }
        )
    }

    if (showGlyphModeDialog) {
        val modes = listOf(
            0 to stringResource(R.string.nothing_glyph_mode_progress),
            1 to stringResource(R.string.nothing_glyph_mode_pulse),
        )
        AlertDialog(
            onDismissRequest = { showGlyphModeDialog = false },
            containerColor = if (hasBlurBackground) (if (isDarkTheme) Color(0xFF1E1E1E).copy(alpha = 0.95f) else Color(0xFFF5F5F5).copy(alpha = 0.95f)) else MaterialTheme.colorScheme.surfaceContainerHigh,
            title = {
                Text(
                    stringResource(R.string.nothing_glyph_title),
                    fontWeight = FontWeight.Bold,
                    color = if (hasBlurBackground) Color.White else MaterialTheme.colorScheme.onSurface
                )
            },
            text = {
                Column(modifier = Modifier.fillMaxWidth()) {
                    val curMode = playbackManager.nothingGlyphMode
                    modes.forEach { (modeId, label) ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    playbackManager.updateNothingGlyphMode(modeId)
                                    showGlyphModeDialog = false
                                }
                                .padding(vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            RadioButton(
                                selected = curMode == modeId,
                                onClick = {
                                    playbackManager.updateNothingGlyphMode(modeId)
                                    showGlyphModeDialog = false
                                }
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = label,
                                color = if (hasBlurBackground) Color.White else MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showGlyphModeDialog = false }) {
                    Text(stringResource(R.string.cancel))
                }
            }
        )
    }

    if (showCrossfadeDialog) {
        var tempCrossfade by remember { mutableIntStateOf(crossfadeDurationSeconds) }
        AlertDialog(
            onDismissRequest = { showCrossfadeDialog = false },
            containerColor = if (hasBlurBackground) (if (isDarkTheme) Color(0xFF1E1E1E).copy(alpha = 0.95f) else Color(0xFFF5F5F5).copy(alpha = 0.95f)) else MaterialTheme.colorScheme.surfaceContainerHigh,
            title = {
                Text(
                    stringResource(R.string.crossfade_time),
                    fontWeight = FontWeight.Bold,
                    color = if (hasBlurBackground) Color.White else MaterialTheme.colorScheme.onSurface
                )
            },
            text = {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        text = if (tempCrossfade > 0) "${tempCrossfade}s" else stringResource(R.string.disabled),
                        style = MaterialTheme.typography.headlineMedium,
                        fontWeight = FontWeight.Bold,
                        color = if (hasBlurBackground) Color.White else MaterialTheme.colorScheme.primary
                    )
                    Spacer(modifier = Modifier.height(16.dp))
                    Slider(
                        state = rememberSliderState(
                            value = tempCrossfade.toFloat(),
                            steps = 11,
                            trackRange = 0f..12f
                        ),
                        onValueChange = { tempCrossfade = it.toInt() },
                        colors = SliderDefaults.colors(
                            thumbColor = if (hasBlurBackground) Color.White else MaterialTheme.colorScheme.primary,
                            activeTrackColor = if (hasBlurBackground) Color.White else MaterialTheme.colorScheme.primary,
                            inactiveTrackColor = if (hasBlurBackground) Color.White.copy(alpha = 0.3f) else MaterialTheme.colorScheme.surfaceVariant
                        )
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        crossfadeDurationSeconds = tempCrossfade
                        settingsManager.crossfadeDurationSeconds = tempCrossfade
                        val isEnabled = tempCrossfade > 0
                        isCrossfade = isEnabled
                        settingsManager.isCrossfade = isEnabled
                        showCrossfadeDialog = false
                    },
                    shape = RoundedCornerShape(percent = 50),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (hasBlurBackground) Color.White else MaterialTheme.colorScheme.primary,
                        contentColor = if (hasBlurBackground) Color.Black else MaterialTheme.colorScheme.onPrimary
                    )
                ) {
                    Text(stringResource(R.string.save), fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                Button(
                    onClick = { showCrossfadeDialog = false },
                    shape = RoundedCornerShape(percent = 50),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (hasBlurBackground) Color.White.copy(alpha = 0.15f) else MaterialTheme.colorScheme.surfaceVariant,
                        contentColor = if (hasBlurBackground) Color.White else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                ) {
                    Text(stringResource(R.string.cancel))
                }
            },
            shape = RoundedCornerShape(28.dp)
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
                            stringResource(R.string.audio_settings),
                            fontWeight = FontWeight.Bold,
                            style = MaterialTheme.typography.headlineLarge,
                            color = if (hasBlurBackground && currentSong != null) Color.White else MaterialTheme.colorScheme.primary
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
                                Box(contentAlignment = androidx.compose.ui.Alignment.Center) {
                                    Icon(
                                        Icons.AutoMirrored.Filled.ArrowBack,
                                        contentDescription = stringResource(R.string.cd_back),
                                        tint = if (hasBlurBackground && currentSong != null) Color.White else MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(24.dp)
                                    )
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
                .padding(horizontal = 16.dp, vertical = 8.dp)
        ) {
            // Live Route Banner & Quick Equalizer Access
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
                dynamicAccent = MaterialTheme.colorScheme.primary,
            )

            Spacer(modifier = Modifier.height(10.dp))

            SettingsSection(title = stringResource(R.string.section_equalizer)) {
                SettingsPreferenceItem(
                    headlineText = stringResource(R.string.audio_open_equalizer_title),
                    supportingText = stringResource(R.string.audio_open_equalizer_desc),
                    icon = Icons.Default.Equalizer,
                    position = SectionPosition.SINGLE,
                    onClick = {
                        context.startActivity(Intent(context, EqualizerActivity::class.java))
                    }
                )
            }

            Spacer(modifier = Modifier.height(14.dp))

            // Group 1: Output & Fidelity
            SettingsSection(title = stringResource(R.string.audio_section_output_fidelity)) {
                SettingsPreferenceItem(
                    headlineText = stringResource(R.string.audio_exclusive_mode),
                    supportingText = stringResource(R.string.audio_exclusive_mode_desc),
                    icon = Icons.Default.HighQuality,
                    position = SectionPosition.FIRST,
                    trailingContent = {
                        BouncySwitch(
                            checked = isExclusiveModeEnabled,
                            onCheckedChange = {
                                isExclusiveModeEnabled = it
                                playbackManager.updateExclusiveDirectOutputEnabled(it)
                            },
                            thumbContent = {
                                Icon(
                                    imageVector = if (isExclusiveModeEnabled) Icons.Default.Check else Icons.Default.Close,
                                    contentDescription = null,
                                    modifier = Modifier.size(SwitchDefaults.IconSize)
                                )
                            }
                        )
                    }
                )

                SettingsPreferenceItem(
                    headlineText = stringResource(R.string.audio_32bit_float),
                    supportingText = stringResource(R.string.audio_32bit_float_desc),
                    icon = Icons.Default.Equalizer,
                    position = SectionPosition.MIDDLE,
                    trailingContent = {
                        BouncySwitch(
                            checked = is32BitFloatEnabled,
                            onCheckedChange = {
                                is32BitFloatEnabled = it
                                playbackManager.update32BitFloatEnabled(it)
                            },
                            thumbContent = {
                                Icon(
                                    imageVector = if (is32BitFloatEnabled) Icons.Default.Check else Icons.Default.Close,
                                    contentDescription = null,
                                    modifier = Modifier.size(SwitchDefaults.IconSize)
                                )
                            }
                        )
                    }
                )

                SettingsPreferenceItem(
                    headlineText = stringResource(R.string.audio_dither_title),
                    supportingText = stringResource(R.string.audio_dither_desc),
                    icon = Icons.Default.GraphicEq,
                    position = SectionPosition.MIDDLE,
                    trailingContent = {
                        val isDither = playbackManager.isDitherEnabled
                        BouncySwitch(
                            checked = isDither,
                            onCheckedChange = { playbackManager.updateDitherEnabled(it) },
                            thumbContent = {
                                Icon(
                                    imageVector = if (isDither) Icons.Default.Check else Icons.Default.Close,
                                    contentDescription = null,
                                    modifier = Modifier.size(SwitchDefaults.IconSize)
                                )
                            }
                        )
                    }
                )

                SettingsPreferenceItem(
                    headlineText = stringResource(R.string.audio_preferred_device_title),
                    supportingText = run {
                        val prefId = playbackManager.preferredAudioDeviceId
                        val devName = if (prefId < 0) null else playbackManager.getAvailableAudioOutputDevices().firstOrNull { it.id == prefId }?.name
                        devName ?: stringResource(R.string.audio_preferred_device_auto)
                    },
                    icon = Icons.Default.Speaker,
                    position = SectionPosition.MIDDLE,
                    onClick = { showDevicePickerDialog = true }
                )

                SettingsPreferenceItem(
                    headlineText = stringResource(R.string.audio_smart_routing_title),
                    supportingText = stringResource(R.string.audio_smart_routing_desc),
                    icon = Icons.Default.Route,
                    position = SectionPosition.MIDDLE,
                    trailingContent = {
                        val isSmartRouting = playbackManager.isSmartOutputRoutingEnabled
                        BouncySwitch(
                            checked = isSmartRouting,
                            onCheckedChange = { playbackManager.updateSmartOutputRoutingEnabled(it) },
                            thumbContent = {
                                Icon(
                                    imageVector = if (isSmartRouting) Icons.Default.Check else Icons.Default.Close,
                                    contentDescription = null,
                                    modifier = Modifier.size(SwitchDefaults.IconSize)
                                )
                            }
                        )
                    }
                )

                SettingsPreferenceItem(
                    headlineText = stringResource(R.string.audio_offload_title),
                    supportingText = stringResource(R.string.audio_offload_desc),
                    icon = Icons.Default.Tune,
                    position = SectionPosition.MIDDLE,
                    trailingContent = {
                        BouncySwitch(
                            checked = isOffloadEnabled,
                            onCheckedChange = {
                                isOffloadEnabled = it
                                playbackManager.updateOffloadEnabled(it)
                            },
                            thumbContent = {
                                Icon(
                                    imageVector = if (isOffloadEnabled) Icons.Default.Check else Icons.Default.Close,
                                    contentDescription = null,
                                    modifier = Modifier.size(SwitchDefaults.IconSize)
                                )
                            }
                        )
                    }
                )

                SettingsPreferenceItem(
                    headlineText = stringResource(R.string.hifi_badge),
                    supportingText = stringResource(R.string.hifi_badge_desc),
                    icon = Icons.Default.MusicNote,
                    position = SectionPosition.MIDDLE,
                    trailingContent = {
                        BouncySwitch(
                            checked = enableHiFi,
                            onCheckedChange = {
                                enableHiFi = it
                                settingsManager.enableHiFi = it
                            },
                            thumbContent = {
                                Icon(
                                    imageVector = if (enableHiFi) Icons.Default.Check else Icons.Default.Close,
                                    contentDescription = null,
                                    modifier = Modifier.size(SwitchDefaults.IconSize)
                                )
                            }
                        )
                    }
                )

                SettingsPreferenceItem(
                    headlineText = stringResource(R.string.hires_criterion_title),
                    supportingText = if (HiResCriterion.fromId(hiResCriterion) == HiResCriterion.CATALOG) {
                        stringResource(R.string.hires_criterion_catalog) + " — " + stringResource(R.string.hires_criterion_catalog_desc)
                    } else {
                        stringResource(R.string.hires_criterion_strict) + " — " + stringResource(R.string.hires_criterion_strict_desc)
                    },
                    icon = Icons.Default.HighQuality,
                    position = SectionPosition.LAST,
                    onClick = { showHiResCriterionDialog = true }
                )
            }

            Spacer(modifier = Modifier.height(14.dp))

            // Group 2: Loudness & Real Quality
            SettingsSection(title = stringResource(R.string.audio_section_loudness_quality)) {
                SettingsPreferenceItem(
                    headlineText = stringResource(R.string.replaygain_mode_title),
                    supportingText = run {
                        val modeLabel = when (ReplayGainMode.fromId(playbackManager.replayGainMode)) {
                            ReplayGainMode.OFF -> stringResource(R.string.replaygain_mode_off)
                            ReplayGainMode.TRACK -> stringResource(R.string.replaygain_mode_track)
                            ReplayGainMode.ALBUM -> stringResource(R.string.replaygain_mode_album)
                        }
                        stringResource(R.string.replaygain_mode_desc, modeLabel)
                    },
                    icon = Icons.Default.Equalizer,
                    position = SectionPosition.FIRST,
                    onClick = { showReplayGainModeDialog = true }
                )

                if (playbackManager.replayGainMode != ReplayGainMode.OFF.id) {
                    SettingsPreferenceItem(
                        headlineText = stringResource(R.string.replaygain_target_title),
                        supportingText = stringResource(
                            R.string.replaygain_target_desc,
                            String.format(java.util.Locale.US, "%.0f", playbackManager.replayGainTargetLufs)
                        ),
                        icon = Icons.Default.Tune,
                        position = SectionPosition.MIDDLE,
                        onClick = { showReplayGainTargetDialog = true }
                    )

                    SettingsPreferenceItem(
                        headlineText = stringResource(R.string.replaygain_prevent_clipping_title),
                        supportingText = stringResource(R.string.replaygain_prevent_clipping_desc),
                        icon = Icons.Default.HighQuality,
                        position = SectionPosition.MIDDLE,
                        trailingContent = {
                            val prevent = playbackManager.replayGainPreventClipping
                            BouncySwitch(
                                checked = prevent,
                                onCheckedChange = { playbackManager.updateReplayGainPreventClipping(it) },
                                thumbContent = {
                                    Icon(
                                        imageVector = if (prevent) Icons.Default.Check else Icons.Default.Close,
                                        contentDescription = null,
                                        modifier = Modifier.size(SwitchDefaults.IconSize)
                                    )
                                }
                            )
                        }
                    )

                    SettingsPreferenceItem(
                        headlineText = stringResource(R.string.replaygain_charging_only_title),
                        supportingText = stringResource(R.string.replaygain_charging_only_desc),
                        icon = Icons.Default.Sync,
                        position = SectionPosition.MIDDLE,
                        trailingContent = {
                            val onlyCharging = playbackManager.replayGainAnalyzeOnlyCharging
                            BouncySwitch(
                                checked = onlyCharging,
                                onCheckedChange = { playbackManager.updateReplayGainAnalyzeOnlyCharging(it) },
                                thumbContent = {
                                    Icon(
                                        imageVector = if (onlyCharging) Icons.Default.Check else Icons.Default.Close,
                                        contentDescription = null,
                                        modifier = Modifier.size(SwitchDefaults.IconSize)
                                    )
                                }
                            )
                        }
                    )

                    SettingsPreferenceItem(
                        headlineText = stringResource(R.string.replaygain_scan_title),
                        supportingText = when {
                            analysisProgress.isRunning -> stringResource(
                                R.string.replaygain_scan_running,
                                analysisProgress.analyzedCount,
                                analysisProgress.totalCount,
                                analysisProgress.currentTrackTitle.orEmpty()
                            )
                            analysisProgress.pausedForBattery -> stringResource(
                                R.string.replaygain_scan_paused_battery,
                                analysisProgress.analyzedCount,
                                analysisProgress.totalCount
                            )
                            else -> stringResource(
                                R.string.replaygain_scan_idle,
                                analysisProgress.analyzedCount
                            )
                        },
                        icon = Icons.Default.GraphicEq,
                        position = SectionPosition.MIDDLE,
                        onClick = {
                            if (analysisProgress.isRunning) {
                                analysisManager.cancelScan()
                            } else {
                                settingsScope.launch {
                                    val songs = withContext(Dispatchers.IO) {
                                        MusicProvider(context).getCachedSongs()
                                    }
                                    analysisManager.startLibraryScan(songs, ignoreChargingConstraint = true)
                                }
                            }
                        }
                    )
                }

                SettingsPreferenceItem(
                    headlineText = stringResource(R.string.audio_lossy_headroom_title),
                    supportingText = run {
                        val curDb = playbackManager.lossyHeadroomDb
                        val label = if (curDb >= -0.05f) {
                            stringResource(R.string.audio_lossy_headroom_off)
                        } else {
                            String.format(java.util.Locale.US, "%.1f dB", curDb)
                        }
                        stringResource(R.string.audio_lossy_headroom_desc, label)
                    },
                    icon = Icons.Default.Tune,
                    position = SectionPosition.MIDDLE,
                    onClick = { showLossyHeadroomDialog = true }
                )

                SettingsPreferenceItem(
                    headlineText = stringResource(R.string.quality_report_title),
                    supportingText = stringResource(R.string.quality_report_desc),
                    icon = Icons.Default.AutoAwesome,
                    position = SectionPosition.LAST,
                    onClick = { showQualityReportDialog = true }
                )
            }

            Spacer(modifier = Modifier.height(14.dp))

            // Group 3: Playback & Automation
            SettingsSection(title = stringResource(R.string.audio_section_playback_automation)) {
                SettingsPreferenceItem(
                    headlineText = stringResource(R.string.audio_auto_car_eq_title),
                    supportingText = stringResource(R.string.audio_auto_car_eq_desc),
                    icon = Icons.Default.DirectionsCar,
                    position = SectionPosition.FIRST,
                    trailingContent = {
                        val isAutoCarEq = playbackManager.isAutoCarEqEnabled
                        BouncySwitch(
                            checked = isAutoCarEq,
                            onCheckedChange = { playbackManager.updateAutoCarEqEnabled(it) },
                            thumbContent = {
                                Icon(
                                    imageVector = if (isAutoCarEq) Icons.Default.Check else Icons.Default.Close,
                                    contentDescription = null,
                                    modifier = Modifier.size(SwitchDefaults.IconSize)
                                )
                            }
                        )
                    }
                )

                SettingsPreferenceItem(
                    headlineText = stringResource(R.string.auto_resume_bluetooth_title),
                    supportingText = stringResource(R.string.auto_resume_bluetooth_desc),
                    icon = Icons.Default.Bluetooth,
                    position = SectionPosition.MIDDLE,
                    trailingContent = {
                        val enabled = playbackManager.isAutoResumeBluetoothEnabled
                        BouncySwitch(
                            checked = enabled,
                            onCheckedChange = { playbackManager.updateAutoResumeBluetooth(it) },
                            thumbContent = {
                                Icon(
                                    imageVector = if (enabled) Icons.Default.Check else Icons.Default.Close,
                                    contentDescription = null,
                                    modifier = Modifier.size(SwitchDefaults.IconSize)
                                )
                            }
                        )
                    }
                )

                SettingsPreferenceItem(
                    headlineText = stringResource(R.string.auto_resume_auto_title),
                    supportingText = stringResource(R.string.auto_resume_auto_desc),
                    icon = Icons.Default.DirectionsCar,
                    position = SectionPosition.MIDDLE,
                    trailingContent = {
                        val enabled = playbackManager.isAutoResumeAndroidAutoEnabled
                        BouncySwitch(
                            checked = enabled,
                            onCheckedChange = { playbackManager.updateAutoResumeAndroidAuto(it) },
                            thumbContent = {
                                Icon(
                                    imageVector = if (enabled) Icons.Default.Check else Icons.Default.Close,
                                    contentDescription = null,
                                    modifier = Modifier.size(SwitchDefaults.IconSize)
                                )
                            }
                        )
                    }
                )

                SettingsPreferenceItem(
                    headlineText = stringResource(R.string.auto_resume_delay_title),
                    supportingText = stringResource(R.string.auto_resume_delay_desc, playbackManager.autoResumeDelaySeconds),
                    icon = Icons.Default.Tune,
                    position = SectionPosition.MIDDLE,
                    onClick = { showAutoResumeDelayDialog = true }
                )

                SettingsPreferenceItem(
                    headlineText = stringResource(R.string.crossfade_time),
                    supportingText = if (crossfadeDurationSeconds > 0) "${crossfadeDurationSeconds}s" else stringResource(R.string.disabled),
                    icon = Icons.Default.Tune,
                    position = SectionPosition.MIDDLE,
                    onClick = { showCrossfadeDialog = true }
                )

                SettingsPreferenceItem(
                    headlineText = stringResource(R.string.audio_skip_silence_title),
                    supportingText = stringResource(R.string.audio_skip_silence_desc),
                    icon = Icons.Default.MusicNote,
                    position = SectionPosition.MIDDLE,
                    trailingContent = {
                        BouncySwitch(
                            checked = isSkipSilenceEnabled,
                            onCheckedChange = {
                                isSkipSilenceEnabled = it
                                playbackManager.updateSkipSilenceEnabled(it)
                            },
                            thumbContent = {
                                Icon(
                                    imageVector = if (isSkipSilenceEnabled) Icons.Default.Check else Icons.Default.Close,
                                    contentDescription = null,
                                    modifier = Modifier.size(SwitchDefaults.IconSize)
                                )
                            }
                        )
                    }
                )

                SettingsPreferenceItem(
                    headlineText = stringResource(R.string.seamless_looping),
                    supportingText = stringResource(R.string.seamless_looping_desc),
                    icon = Icons.Default.AllInclusive,
                    position = SectionPosition.MIDDLE,
                    trailingContent = {
                        BouncySwitch(
                            checked = seamlessLooping,
                            onCheckedChange = {
                                seamlessLooping = it
                                settingsManager.seamlessLooping = it
                                playbackManager.updateLoopingState()
                            },
                            thumbContent = {
                                Icon(
                                    imageVector = if (seamlessLooping) Icons.Default.Check else Icons.Default.Close,
                                    contentDescription = null,
                                    modifier = Modifier.size(SwitchDefaults.IconSize)
                                )
                            }
                        )
                    }
                )

                SettingsPreferenceItem(
                    headlineText = stringResource(R.string.stop_on_task_removed),
                    supportingText = stringResource(R.string.stop_on_task_removed_desc),
                    icon = Icons.AutoMirrored.Filled.ExitToApp,
                    position = SectionPosition.LAST,
                    trailingContent = {
                        BouncySwitch(
                            checked = stopOnTaskRemoved,
                            onCheckedChange = {
                                stopOnTaskRemoved = it
                                settingsManager.stopOnTaskRemoved = it
                            },
                            thumbContent = {
                                Icon(
                                    imageVector = if (stopOnTaskRemoved) Icons.Default.Check else Icons.Default.Close,
                                    contentDescription = null,
                                    modifier = Modifier.size(SwitchDefaults.IconSize)
                                )
                            }
                        )
                    }
                )
            }

            Spacer(modifier = Modifier.height(14.dp))

            // Group 4: Streaming, Scrobbling & Hardware Extras
            SettingsSection(title = stringResource(R.string.audio_section_streaming_extras)) {
                SettingsPreferenceItem(
                    headlineText = stringResource(R.string.audio_remote_raw_title),
                    supportingText = stringResource(R.string.audio_remote_raw_desc),
                    icon = Icons.Default.Cloud,
                    position = SectionPosition.FIRST,
                    trailingContent = {
                        val isRemoteRaw = playbackManager.isRemoteRawLosslessEnabled
                        BouncySwitch(
                            checked = isRemoteRaw,
                            onCheckedChange = { playbackManager.updateRemoteRawLosslessEnabled(it) },
                            thumbContent = {
                                Icon(
                                    imageVector = if (isRemoteRaw) Icons.Default.Check else Icons.Default.Close,
                                    contentDescription = null,
                                    modifier = Modifier.size(SwitchDefaults.IconSize)
                                )
                            }
                        )
                    }
                )

                SettingsPreferenceItem(
                    headlineText = stringResource(R.string.remote_cache_title),
                    supportingText = run {
                        val curMb = playbackManager.remoteAudioCacheSizeMb
                        val usedMb = String.format(java.util.Locale.US, "%.1f", playbackManager.getRemoteAudioCacheUsedBytes() / (1024.0 * 1024.0))
                        stringResource(
                            R.string.remote_cache_desc,
                            if (curMb <= 0) stringResource(R.string.disabled) else "${curMb} MB",
                            usedMb
                        )
                    },
                    icon = Icons.Default.Storage,
                    position = SectionPosition.MIDDLE,
                    onClick = { showRemoteCacheDialog = true }
                )

                val showNothingGlyphOption = remember {
                    BuildConfig.HAS_NOTHING_GLYPH && NothingGlyphController.isDeviceSupported()
                }

                SettingsPreferenceItem(
                    headlineText = stringResource(R.string.scrobble_section_title),
                    supportingText = stringResource(R.string.scrobble_section_desc),
                    icon = Icons.Default.Sync,
                    position = if (showNothingGlyphOption) SectionPosition.MIDDLE else SectionPosition.LAST,
                    onClick = { showScrobbleDialog = true }
                )

                if (showNothingGlyphOption) {
                    SettingsPreferenceItem(
                        headlineText = stringResource(R.string.nothing_glyph_title),
                        supportingText = stringResource(R.string.nothing_glyph_desc),
                        icon = Icons.Default.AutoAwesome,
                        position = SectionPosition.LAST,
                        onClick = { showGlyphModeDialog = true },
                        trailingContent = {
                            val enabled = playbackManager.isNothingGlyphEnabled
                            BouncySwitch(
                                checked = enabled,
                                onCheckedChange = { playbackManager.updateNothingGlyphEnabled(it) },
                                thumbContent = {
                                    Icon(
                                        imageVector = if (enabled) Icons.Default.Check else Icons.Default.Close,
                                        contentDescription = null,
                                        modifier = Modifier.size(SwitchDefaults.IconSize)
                                    )
                                }
                            )
                        }
                    )
                }
            }

            Spacer(modifier = Modifier.height(24.dp))
        }
    }
}
}
