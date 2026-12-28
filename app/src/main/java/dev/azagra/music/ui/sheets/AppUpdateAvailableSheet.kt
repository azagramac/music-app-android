package dev.azagra.music.ui.sheets

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.NewReleases
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Science
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Verified
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import dev.azagra.music.BuildConfig
import dev.azagra.music.R
import dev.azagra.music.core.AppUpdateManager
import dev.azagra.music.core.GitHubReleaseInfo
import dev.azagra.music.core.OtaInstallResult
import dev.azagra.music.core.UpdateDownloadState
import dev.azagra.music.tools.PlaybackManager
import dev.azagra.music.ui.components.AppBlurBackdrop
import dev.azagra.music.ui.components.rememberBlurSheetColors
import dev.azagra.music.ui.theme.quicksand
import dev.azagra.music.ui.utils.bounceClick
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import java.io.File
import java.util.Locale

/**
 * Material 3 Expressive OTA update sheet supporting Stable & Pre-release channels,
 * streaming progress with [LinearWavyProgressIndicator], SHA-256 verification status,
 * automatic install resume after granting unknown-sources permission, and optional
 * non-downgrade graduation to the Stable channel.
 */
@OptIn(
    ExperimentalMaterial3Api::class,
    ExperimentalMaterial3ExpressiveApi::class,
    ExperimentalLayoutApi::class,
)
@Composable
fun AppUpdateAvailableSheet(
    release: GitHubReleaseInfo,
    onDismiss: () -> Unit,
    onSkipVersion: () -> Unit,
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val playbackManager = remember { PlaybackManager.getInstance(context) }
    val blurColors = rememberBlurSheetColors(playbackManager.currentSong)
    val scope = rememberCoroutineScope()

    var activeRelease by remember(release.tagName) { mutableStateOf(release) }
    var downloadState by remember(activeRelease.tagName) {
        mutableStateOf<UpdateDownloadState>(UpdateDownloadState.Idle)
    }
    var downloadJob by remember { mutableStateOf<Job?>(null) }

    val sheetState = rememberBottomSheetState(
        initialValue = SheetValue.Expanded,
        enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded),
    )

    fun triggerInstall(apkFile: File) {
        when (val res = AppUpdateManager.launchInstaller(context, apkFile)) {
            is OtaInstallResult.Launched -> {
                downloadState = UpdateDownloadState.ReadyToInstall(apkFile)
            }
            is OtaInstallResult.PermissionRequired -> {
                downloadState = UpdateDownloadState.PermissionNeeded(apkFile)
            }
            is OtaInstallResult.Failed -> {
                downloadState = UpdateDownloadState.Error(res.reason)
            }
        }
    }

    fun startDownload(target: GitHubReleaseInfo) {
        if (downloadJob?.isActive == true) return
        activeRelease = target
        downloadJob = scope.launch {
            val file = AppUpdateManager.downloadApk(context, target) { st ->
                downloadState = st
            }
            if (file != null) {
                triggerInstall(file)
            }
        }
    }

    // Automatically launch installer when returning from Android Settings after granting unknown-sources permission
    DisposableEffect(lifecycleOwner, downloadState) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                val pending = (downloadState as? UpdateDownloadState.PermissionNeeded)?.apkFile
                if (pending != null && pending.exists() && context.packageManager.canRequestPackageInstalls()) {
                    triggerInstall(pending)
                }
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val isBusy = downloadState is UpdateDownloadState.Downloading ||
        downloadState is UpdateDownloadState.Verifying

    val currentClean = BuildConfig.VERSION_NAME.removePrefix("v").removePrefix("V")
    val remoteClean = activeRelease.versionName.removePrefix("v").removePrefix("V")
    val versionBadgeText = stringResource(R.string.update_sheet_version_transition, currentClean, remoteClean)
    val channelColor = if (activeRelease.isPrerelease) {
        MaterialTheme.colorScheme.tertiary
    } else {
        blurColors.primaryTint
    }

    ModalBottomSheet(
        onDismissRequest = {
            if (!isBusy) {
                AppUpdateManager.dismissUpdate(context, activeRelease)
                onDismiss()
            }
        },
        sheetState = sheetState,
        containerColor = blurColors.containerColor,
        shape = RoundedCornerShape(topStart = 32.dp, topEnd = 32.dp),
        dragHandle = null,
        scrimColor = if (blurColors.hasBlur && !blurColors.isDark) {
            Color.Black.copy(alpha = 0.25f)
        } else {
            BottomSheetDefaults.ScrimColor
        },
        contentWindowInsets = { WindowInsets(0, 0, 0, 0) }
    ) {
        AppBlurBackdrop(
            hasBlurBackground = blurColors.hasBlur,
            isDarkTheme = blurColors.isDark,
            currentSong = playbackManager.currentSong,
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(topStart = 32.dp, topEnd = 32.dp),
            isSheet = true
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = 24.dp, vertical = 20.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Surface(
                    shape = CircleShape,
                    color = channelColor.copy(alpha = 0.16f),
                    modifier = Modifier.size(56.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = if (activeRelease.isPrerelease) {
                                Icons.Default.Science
                            } else {
                                Icons.Default.NewReleases
                            },
                            contentDescription = null,
                            tint = channelColor,
                            modifier = Modifier.size(28.dp)
                        )
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))

                Text(
                    text = stringResource(R.string.app_update_available_title),
                    style = MaterialTheme.typography.headlineSmall,
                    fontFamily = quicksand,
                    fontWeight = FontWeight.Bold,
                    color = blurColors.textColor,
                    textAlign = TextAlign.Center
                )

                Spacer(modifier = Modifier.height(8.dp))

                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    // Channel pill (Stable vs Pre-release)
                    Surface(
                        shape = CircleShape,
                        color = channelColor.copy(alpha = 0.14f),
                        border = BorderStroke(1.dp, channelColor.copy(alpha = 0.35f)),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp),
                        ) {
                            Icon(
                                imageVector = if (activeRelease.isPrerelease) {
                                    Icons.Default.Science
                                } else {
                                    Icons.Default.Verified
                                },
                                contentDescription = null,
                                tint = channelColor,
                                modifier = Modifier.size(14.dp),
                            )
                            Text(
                                text = stringResource(
                                    if (activeRelease.isPrerelease) {
                                        R.string.app_update_channel_prerelease
                                    } else {
                                        R.string.app_update_channel_stable
                                    }
                                ),
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = channelColor,
                            )
                        }
                    }

                    // Version transition pill
                    Surface(
                        shape = CircleShape,
                        color = blurColors.primaryTint.copy(alpha = 0.14f),
                    ) {
                        Text(
                            text = versionBadgeText,
                            style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
                            fontWeight = FontWeight.SemiBold,
                            color = blurColors.primaryTint,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp)
                        )
                    }

                    // SHA-256 verified release asset badge
                    if (activeRelease.sha256DownloadUrl != null) {
                        Surface(
                            shape = CircleShape,
                            color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.7f),
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Shield,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSecondaryContainer,
                                    modifier = Modifier.size(13.dp),
                                )
                                Text(
                                    text = "SHA-256",
                                    style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                                )
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(14.dp))

                val notes = activeRelease.changelogLines.ifEmpty {
                    listOf(stringResource(R.string.app_update_default_changelog))
                }

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 240.dp)
                        .verticalScroll(rememberScrollState())
                        .background(
                            color = if (blurColors.hasBlur) {
                                Color.White.copy(alpha = 0.08f)
                            } else {
                                MaterialTheme.colorScheme.surfaceContainerLow
                            },
                            shape = RoundedCornerShape(20.dp)
                        )
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    notes.forEach { line ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.Top
                        ) {
                            Text(
                                text = "•",
                                color = blurColors.primaryTint,
                                fontWeight = FontWeight.Bold,
                                fontSize = 14.sp
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = line,
                                style = MaterialTheme.typography.bodyMedium,
                                color = blurColors.textColor
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(14.dp))

                when (val state = downloadState) {
                    is UpdateDownloadState.Downloading -> {
                        val dlMb = String.format(Locale.US, "%.1f", state.downloadedBytes / (1024.0 * 1024.0))
                        val totalMb = String.format(Locale.US, "%.1f", state.totalBytes / (1024.0 * 1024.0))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = stringResource(R.string.app_update_downloading, state.percent, dlMb, totalMb),
                                style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"),
                                color = blurColors.textSecondaryColor
                            )
                        }
                        Spacer(modifier = Modifier.height(10.dp))
                        LinearWavyProgressIndicator(
                            progress = { (state.percent / 100f).coerceIn(0f, 1f) },
                            color = blurColors.primaryTint,
                            trackColor = blurColors.primaryTint.copy(alpha = 0.2f),
                            modifier = Modifier.fillMaxWidth()
                        )
                        Spacer(modifier = Modifier.height(14.dp))
                    }
                    is UpdateDownloadState.Verifying -> {
                        Text(
                            text = stringResource(R.string.app_update_verifying),
                            style = MaterialTheme.typography.bodySmall,
                            color = blurColors.primaryTint,
                            fontWeight = FontWeight.SemiBold,
                        )
                        Spacer(modifier = Modifier.height(10.dp))
                        LinearWavyProgressIndicator(
                            color = blurColors.primaryTint,
                            trackColor = blurColors.primaryTint.copy(alpha = 0.2f),
                            modifier = Modifier.fillMaxWidth()
                        )
                        Spacer(modifier = Modifier.height(14.dp))
                    }
                    is UpdateDownloadState.PermissionNeeded -> {
                        Text(
                            text = stringResource(R.string.app_update_permission_needed),
                            style = MaterialTheme.typography.bodySmall,
                            color = blurColors.primaryTint,
                            textAlign = TextAlign.Center
                        )
                        Spacer(modifier = Modifier.height(10.dp))
                    }
                    is UpdateDownloadState.Error -> {
                        Text(
                            text = stringResource(R.string.app_update_error, state.message),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error,
                            textAlign = TextAlign.Center
                        )
                        Spacer(modifier = Modifier.height(10.dp))
                    }
                    else -> Unit
                }

                val readyFile = (downloadState as? UpdateDownloadState.ReadyToInstall)?.apkFile
                    ?: (downloadState as? UpdateDownloadState.PermissionNeeded)?.apkFile
                val isError = downloadState is UpdateDownloadState.Error

                Button(
                    enabled = !isBusy && activeRelease.apkDownloadUrl != null,
                    onClick = {
                        if (readyFile != null && readyFile.exists()) {
                            triggerInstall(readyFile)
                        } else {
                            startDownload(activeRelease)
                        }
                    },
                    shape = RoundedCornerShape(50),
                    colors = ButtonDefaults.buttonColors(containerColor = blurColors.primaryTint),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(50.dp)
                        .bounceClick()
                ) {
                    Icon(
                        imageVector = if (isError) Icons.Default.Refresh else Icons.Default.Download,
                        contentDescription = null,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = when {
                            readyFile != null -> stringResource(R.string.app_update_install_now)
                            isError -> stringResource(R.string.app_update_retry)
                            else -> stringResource(R.string.app_update_download_install)
                        },
                        fontWeight = FontWeight.Bold
                    )
                }

                activeRelease.stableSwitchOption?.let { stableOption ->
                    Spacer(modifier = Modifier.height(8.dp))
                    FilledTonalButton(
                        enabled = !isBusy && stableOption.apkDownloadUrl != null,
                        onClick = {
                            downloadState = UpdateDownloadState.Idle
                            startDownload(stableOption)
                        },
                        shape = RoundedCornerShape(50),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(46.dp)
                            .bounceClick()
                    ) {
                        Icon(
                            imageVector = Icons.Default.Verified,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = stringResource(
                                R.string.app_update_switch_stable,
                                "v${stableOption.versionName.removePrefix("v")}",
                            ),
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }

                Spacer(modifier = Modifier.height(8.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        enabled = !isBusy,
                        onClick = {
                            AppUpdateManager.dismissUpdate(context, activeRelease)
                            onDismiss()
                        },
                        shape = RoundedCornerShape(50),
                        modifier = Modifier.weight(1f)
                    ) {
                        Text(stringResource(R.string.app_update_later))
                    }
                    TextButton(
                        enabled = !isBusy,
                        onClick = onSkipVersion,
                        modifier = Modifier.weight(1f)
                    ) {
                        Text(stringResource(R.string.app_update_skip))
                    }
                }
            }
        }
    }
}
