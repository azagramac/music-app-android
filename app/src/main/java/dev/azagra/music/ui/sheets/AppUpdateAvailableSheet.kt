package dev.azagra.music.ui.sheets

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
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
import dev.azagra.music.BuildConfig
import dev.azagra.music.R
import dev.azagra.music.core.AppUpdateManager
import dev.azagra.music.core.GitHubReleaseInfo
import dev.azagra.music.core.UpdateDownloadState
import dev.azagra.music.tools.PlaybackManager
import dev.azagra.music.ui.components.AppBlurBackdrop
import dev.azagra.music.ui.components.rememberBlurSheetColors
import dev.azagra.music.ui.theme.quicksand
import dev.azagra.music.ui.utils.bounceClick
import kotlinx.coroutines.launch

/**
 * Bottom sheet modeled after [UpdateChangelogSheet] that notifies the user when a newer release
 * is available on GitHub Releases, displays its changelog, and downloads + triggers installation
 * ONLY if the user explicitly accepts.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AppUpdateAvailableSheet(
    release: GitHubReleaseInfo,
    onDismiss: () -> Unit,
    onSkipVersion: () -> Unit,
) {
    val context = LocalContext.current
    val playbackManager = remember { PlaybackManager.getInstance(context) }
    val blurColors = rememberBlurSheetColors(playbackManager.currentSong)
    val scope = rememberCoroutineScope()

    var downloadState by remember(release.tagName) { mutableStateOf<UpdateDownloadState>(UpdateDownloadState.Idle) }
    val sheetState = rememberBottomSheetState(
        initialValue = SheetValue.Expanded,
        enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded),
    )

    val currentClean = BuildConfig.VERSION_NAME.removePrefix("v")
    val remoteClean = release.versionName.removePrefix("v")
    val versionBadgeText = stringResource(R.string.update_sheet_version_transition, currentClean, remoteClean)

    ModalBottomSheet(
        onDismissRequest = {
            if (downloadState !is UpdateDownloadState.Downloading) {
                onDismiss()
            }
        },
        sheetState = sheetState,
        containerColor = blurColors.containerColor,
        shape = RoundedCornerShape(topStart = 32.dp, topEnd = 32.dp),
        dragHandle = null,
        scrimColor = if (blurColors.hasBlur && !blurColors.isDark) Color.Black.copy(alpha = 0.25f) else BottomSheetDefaults.ScrimColor,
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
                    color = blurColors.primaryTint.copy(alpha = 0.16f),
                    modifier = Modifier.size(56.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Default.NewReleases,
                            contentDescription = null,
                            tint = blurColors.primaryTint,
                            modifier = Modifier.size(30.dp)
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

                Spacer(modifier = Modifier.height(6.dp))

                Surface(
                    shape = RoundedCornerShape(50),
                    color = blurColors.primaryTint.copy(alpha = 0.14f)
                ) {
                    Text(
                        text = versionBadgeText,
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = blurColors.primaryTint,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp)
                    )
                }

                Spacer(modifier = Modifier.height(14.dp))

                if (release.changelogLines.isNotEmpty()) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 260.dp)
                            .verticalScroll(rememberScrollState())
                            .background(
                                color = if (blurColors.hasBlur) Color.White.copy(alpha = 0.08f) else MaterialTheme.colorScheme.surfaceContainerLow,
                                shape = RoundedCornerShape(20.dp)
                            )
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        release.changelogLines.forEach { line ->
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
                }

                when (val state = downloadState) {
                    is UpdateDownloadState.Downloading -> {
                        val dlMb = String.format(java.util.Locale.US, "%.1f", state.downloadedBytes / (1024.0 * 1024.0))
                        val totalMb = String.format(java.util.Locale.US, "%.1f", state.totalBytes / (1024.0 * 1024.0))
                        Text(
                            text = stringResource(R.string.app_update_downloading, state.percent, dlMb, totalMb),
                            style = MaterialTheme.typography.bodySmall,
                            color = blurColors.secondaryTextColor
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        LinearProgressIndicator(
                            progress = { (state.percent / 100f).coerceIn(0f, 1f) },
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

                val isBusy = downloadState is UpdateDownloadState.Downloading
                val readyFile = (downloadState as? UpdateDownloadState.ReadyToInstall)?.apkFile
                    ?: (downloadState as? UpdateDownloadState.PermissionNeeded)?.apkFile

                Button(
                    enabled = !isBusy && release.apkDownloadUrl != null,
                    onClick = {
                        if (readyFile != null && readyFile.exists()) {
                            val launched = AppUpdateManager.launchApkInstaller(context, readyFile)
                            if (!launched) {
                                downloadState = UpdateDownloadState.PermissionNeeded(readyFile)
                            }
                        } else {
                            scope.launch {
                                val file = AppUpdateManager.downloadApk(context, release) { st ->
                                    downloadState = st
                                }
                                if (file != null) {
                                    val launched = AppUpdateManager.launchApkInstaller(context, file)
                                    if (!launched) {
                                        downloadState = UpdateDownloadState.PermissionNeeded(file)
                                    }
                                }
                            }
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
                        imageVector = Icons.Default.Download,
                        contentDescription = null,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = if (readyFile != null) {
                            stringResource(R.string.app_update_install_now)
                        } else {
                            stringResource(R.string.app_update_download_install)
                        },
                        fontWeight = FontWeight.Bold
                    )
                }

                Spacer(modifier = Modifier.height(8.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        enabled = !isBusy,
                        onClick = onDismiss,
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
