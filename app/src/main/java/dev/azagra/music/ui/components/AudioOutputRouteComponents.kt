package dev.azagra.music.ui.components

import android.content.Intent
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.provider.Settings
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bluetooth
import androidx.compose.material.icons.filled.BluetoothAudio
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Headphones
import androidx.compose.material.icons.filled.PhoneAndroid
import androidx.compose.material.icons.filled.Speaker
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.Usb
import androidx.compose.material.icons.outlined.Speaker
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.azagra.music.R
import dev.azagra.music.audio.BluetoothCodecInfo
import dev.azagra.music.audio.OutputConfiguration
import dev.azagra.music.core.runSafeUnit
import dev.azagra.music.tools.AudioDeviceOption
import dev.azagra.music.tools.PlaybackManager
import dev.azagra.music.ui.activities.AudioSettingsActivity
import dev.azagra.music.ui.utils.bounceClick

@Immutable
enum class AudioRouteKind {
    ANDROID_AUTO,
    BLUETOOTH,
    HEADPHONES_DAC,
    SPEAKER,
}

@Immutable
data class ActiveAudioRouteUi(
    val kind: AudioRouteKind,
    val outputName: String,
    val isHighlighted: Boolean,
    val preferredDeviceId: Int,
    val isDirectOutputActive: Boolean,
    val isHiResDspActive: Boolean,
    val bluetoothCodecInfo: BluetoothCodecInfo?,
    val isCarModeActive: Boolean,
)

fun classifyAudioRouteKind(
    isCarModeActive: Boolean,
    hasBluetoothCodec: Boolean,
    outputDeviceType: OutputConfiguration.Device.Type?,
    connectedAndroidDeviceTypes: Set<Int>,
): AudioRouteKind {
    if (isCarModeActive) return AudioRouteKind.ANDROID_AUTO
    if (
        hasBluetoothCodec ||
        outputDeviceType == OutputConfiguration.Device.Type.BLUETOOTH ||
        connectedAndroidDeviceTypes.any {
            it == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP ||
                it == AudioDeviceInfo.TYPE_BLUETOOTH_SCO ||
                it == AudioDeviceInfo.TYPE_BLE_HEADSET ||
                it == AudioDeviceInfo.TYPE_BLE_SPEAKER
        }
    ) {
        return AudioRouteKind.BLUETOOTH
    }
    if (
        outputDeviceType == OutputConfiguration.Device.Type.USB ||
        outputDeviceType == OutputConfiguration.Device.Type.HEADPHONES ||
        connectedAndroidDeviceTypes.any {
            it == AudioDeviceInfo.TYPE_USB_DEVICE ||
                it == AudioDeviceInfo.TYPE_USB_HEADSET ||
                it == AudioDeviceInfo.TYPE_USB_ACCESSORY ||
                it == AudioDeviceInfo.TYPE_WIRED_HEADPHONES ||
                it == AudioDeviceInfo.TYPE_WIRED_HEADSET
        }
    ) {
        return AudioRouteKind.HEADPHONES_DAC
    }
    return AudioRouteKind.SPEAKER
}

val CarAudioWavesVector: ImageVector by lazy {
    ImageVector.Builder(
        name = "CarAudioWaves",
        defaultWidth = 24.dp,
        defaultHeight = 24.dp,
        viewportWidth = 24f,
        viewportHeight = 24f,
    ).apply {
        // Car silhouette (lower-left / center)
        path(
            stroke = SolidColor(Color.Black),
            strokeLineWidth = 1.8f,
            strokeLineCap = StrokeCap.Round,
            strokeLineJoin = StrokeJoin.Round,
        ) {
            moveTo(3.5f, 15.2f)
            lineTo(5.0f, 10.6f)
            curveTo(5.3f, 9.7f, 6.1f, 9.1f, 7.1f, 9.1f)
            lineTo(13.9f, 9.1f)
            curveTo(14.9f, 9.1f, 15.7f, 9.7f, 16.0f, 10.6f)
            lineTo(17.5f, 15.2f)
            lineTo(17.5f, 18.6f)
            curveTo(17.5f, 19.2f, 17.0f, 19.6f, 16.4f, 19.6f)
            lineTo(15.6f, 19.6f)
            curveTo(15.0f, 19.6f, 14.5f, 19.2f, 14.5f, 18.6f)
            lineTo(14.5f, 17.8f)
            lineTo(6.5f, 17.8f)
            lineTo(6.5f, 18.6f)
            curveTo(6.5f, 19.2f, 6.0f, 19.6f, 5.4f, 19.6f)
            lineTo(4.6f, 19.6f)
            curveTo(4.0f, 19.6f, 3.5f, 19.2f, 3.5f, 18.6f)
            close()
        }
        // Windshield / cabin divider
        path(
            stroke = SolidColor(Color.Black),
            strokeLineWidth = 1.6f,
            strokeLineCap = StrokeCap.Round,
        ) {
            moveTo(4.5f, 13.6f)
            lineTo(16.5f, 13.6f)
        }
        // Headlights
        path(fill = SolidColor(Color.Black)) {
            moveTo(6.8f, 15.6f)
            moveToRelative(-1.05f, 0f)
            arcToRelative(1.05f, 1.05f, 0f, true, true, 2.1f, 0f)
            arcToRelative(1.05f, 1.05f, 0f, true, true, -2.1f, 0f)
            moveTo(14.2f, 15.6f)
            moveToRelative(-1.05f, 0f)
            arcToRelative(1.05f, 1.05f, 0f, true, true, 2.1f, 0f)
            arcToRelative(1.05f, 1.05f, 0f, true, true, -2.1f, 0f)
        }
        // Wireless audio waves (top-right)
        path(
            stroke = SolidColor(Color.Black),
            strokeLineWidth = 1.7f,
            strokeLineCap = StrokeCap.Round,
        ) {
            moveTo(17.1f, 6.2f)
            curveTo(18.1f, 6.5f, 18.8f, 7.2f, 19.1f, 8.2f)
            moveTo(17.6f, 3.5f)
            curveTo(19.9f, 4.0f, 21.4f, 5.6f, 21.9f, 7.9f)
        }
    }.build()
}

fun AudioRouteKind.toIcon(): ImageVector = when (this) {
    AudioRouteKind.ANDROID_AUTO -> CarAudioWavesVector
    AudioRouteKind.BLUETOOTH -> Icons.Default.BluetoothAudio
    AudioRouteKind.HEADPHONES_DAC -> Icons.Default.Headphones
    AudioRouteKind.SPEAKER -> Icons.Outlined.Speaker
}

@Composable
fun rememberActiveAudioRouteState(playbackManager: PlaybackManager): ActiveAudioRouteUi {
    val uiState by playbackManager.uiState.collectAsStateWithLifecycle()
    val audioManager = playbackManager.audioManager

    var connectedDeviceTypes by remember(audioManager) {
        mutableStateOf(readOutputDeviceTypes(audioManager))
    }

    DisposableEffect(audioManager) {
        val callback = object : AudioDeviceCallback() {
            override fun onAudioDevicesAdded(addedDevices: Array<out AudioDeviceInfo>?) {
                connectedDeviceTypes = readOutputDeviceTypes(audioManager)
            }

            override fun onAudioDevicesRemoved(removedDevices: Array<out AudioDeviceInfo>?) {
                connectedDeviceTypes = readOutputDeviceTypes(audioManager)
            }
        }
        audioManager.registerAudioDeviceCallback(callback, null)
        onDispose {
            runSafeUnit("AudioOutputRoute", "unregisterAudioDeviceCallback") {
                audioManager.unregisterAudioDeviceCallback(callback)
            }
        }
    }

    return remember(uiState, connectedDeviceTypes) {
        val kind = classifyAudioRouteKind(
            isCarModeActive = uiState.isCarModeActive,
            hasBluetoothCodec = uiState.bluetoothCodecInfo != null,
            outputDeviceType = uiState.outputConfiguration?.device?.type,
            connectedAndroidDeviceTypes = connectedDeviceTypes,
        )
        ActiveAudioRouteUi(
            kind = kind,
            outputName = uiState.currentOutputName,
            isHighlighted = kind != AudioRouteKind.SPEAKER || uiState.preferredAudioDeviceId >= 0,
            preferredDeviceId = uiState.preferredAudioDeviceId,
            isDirectOutputActive = uiState.isDirectOutputActive,
            isHiResDspActive = uiState.isHiResDspActive,
            bluetoothCodecInfo = uiState.bluetoothCodecInfo,
            isCarModeActive = uiState.isCarModeActive,
        )
    }
}

private fun readOutputDeviceTypes(audioManager: AudioManager): Set<Int> {
    val devices = runCatching { audioManager.getDevices(AudioManager.GET_DEVICES_OUTPUTS) }.getOrNull()
        ?: return emptySet()
    return devices.mapTo(mutableSetOf()) { it.type }
}

@Composable
fun AudioOutputRouteButton(
    routeState: ActiveAudioRouteUi,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    size: Dp = 42.dp,
    customActiveColor: Color? = null,
) {
    val targetBg = if (routeState.isHighlighted) {
        customActiveColor ?: MaterialTheme.colorScheme.primary
    } else {
        MaterialTheme.colorScheme.surfaceContainerHigh
    }
    val targetTint = if (routeState.isHighlighted) {
        MaterialTheme.colorScheme.onPrimary
    } else {
        MaterialTheme.colorScheme.onSurfaceVariant
    }

    val containerColor by animateColorAsState(
        targetValue = targetBg,
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
        label = "audioRouteBtnBg",
    )
    val contentColor by animateColorAsState(
        targetValue = targetTint,
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
        label = "audioRouteBtnTint",
    )

    Surface(
        onClick = onClick,
        shape = CircleShape,
        color = containerColor,
        modifier = modifier
            .size(size)
            .bounceClick(scaleDown = 0.92f),
    ) {
        Box(contentAlignment = Alignment.Center) {
            AnimatedContent(
                targetState = routeState.kind,
                transitionSpec = {
                    (fadeIn(spring(stiffness = Spring.StiffnessMedium)) +
                        scaleIn(initialScale = 0.78f, animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMedium))) togetherWith
                        (fadeOut(spring(stiffness = Spring.StiffnessMedium)) +
                            scaleOut(targetScale = 0.78f, animationSpec = spring(stiffness = Spring.StiffnessMedium)))
                },
                label = "audioRouteIconMorph",
            ) { kind ->
                Icon(
                    imageVector = kind.toIcon(),
                    contentDescription = routeState.outputName.ifBlank { stringResource(R.string.audio_route_selector_title) },
                    tint = contentColor,
                    modifier = Modifier.size(if (size >= 44.dp) 22.dp else 20.dp),
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AudioOutputSelectorSheet(
    playbackManager: PlaybackManager,
    routeState: ActiveAudioRouteUi,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val sheetState = rememberBottomSheetState(
        initialValue = SheetValue.Hidden,
        enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded),
    )
    val outputDevices = remember(routeState.preferredDeviceId, routeState.kind) {
        playbackManager.getAvailableAudioOutputDevices()
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        dragHandle = {
            BottomSheetDefaults.DragHandle(color = MaterialTheme.colorScheme.outlineVariant)
        },
        contentWindowInsets = { WindowInsets(0, 0, 0, 0) },
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp)
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = stringResource(R.string.audio_route_selector_title),
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface,
                )

                Surface(
                    shape = CircleShape,
                    color = if (routeState.isHighlighted) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerHigh,
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Icon(
                            imageVector = routeState.kind.toIcon(),
                            contentDescription = null,
                            tint = if (routeState.isHighlighted) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(15.dp),
                        )
                        Text(
                            text = when {
                                routeState.isCarModeActive -> stringResource(R.string.audio_car_mode_badge)
                                routeState.bluetoothCodecInfo != null -> routeState.bluetoothCodecInfo.codecName
                                routeState.isDirectOutputActive -> stringResource(R.string.output_chain_mode_direct)
                                routeState.isHiResDspActive -> stringResource(R.string.hires_dsp_active)
                                else -> routeState.outputName.ifBlank { stringResource(R.string.output_speaker) }
                            },
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = if (routeState.isHighlighted) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                        )
                    }
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                RouteDeviceOptionRow(
                    title = stringResource(R.string.audio_preferred_device_auto),
                    subtitle = routeState.outputName.takeIf { it.isNotBlank() },
                    icon = if (routeState.isCarModeActive) CarAudioWavesVector else Icons.Default.PhoneAndroid,
                    selected = routeState.preferredDeviceId < 0,
                    onClick = {
                        playbackManager.updatePreferredAudioDeviceId(-1)
                        onDismiss()
                    },
                )

                outputDevices.forEach { device ->
                    RouteDeviceOptionRow(
                        title = device.name,
                        subtitle = device.typeLabel,
                        icon = deviceOptionIcon(device),
                        selected = routeState.preferredDeviceId == device.id,
                        onClick = {
                            playbackManager.updatePreferredAudioDeviceId(device.id)
                            onDismiss()
                        },
                    )
                }
            }

            Spacer(modifier = Modifier.height(2.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                FilledTonalButton(
                    onClick = {
                        runSafeUnit("AudioOutputSelector", "openBluetoothSettings") {
                            context.startActivity(
                                Intent(Settings.ACTION_BLUETOOTH_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                            )
                        }
                        onDismiss()
                    },
                    shape = CircleShape,
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .bounceClick(0.95f),
                ) {
                    Icon(
                        imageVector = Icons.Default.Bluetooth,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = stringResource(R.string.audio_route_bluetooth_settings),
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }

                FilledTonalButton(
                    onClick = {
                        runSafeUnit("AudioOutputSelector", "openAudioSettings") {
                            context.startActivity(Intent(context, AudioSettingsActivity::class.java))
                        }
                        onDismiss()
                    },
                    shape = CircleShape,
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .bounceClick(0.95f),
                ) {
                    Icon(
                        imageVector = Icons.Default.Tune,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = stringResource(R.string.audio_settings),
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

private fun deviceOptionIcon(device: AudioDeviceOption): ImageVector = when {
    device.typeLabel.contains("USB", ignoreCase = true) -> Icons.Default.Usb
    device.typeLabel.contains("Bluetooth", ignoreCase = true) -> Icons.Default.BluetoothAudio
    device.typeLabel.contains("Wired", ignoreCase = true) -> Icons.Default.Headphones
    else -> Icons.Default.Speaker
}

@Composable
private fun RouteDeviceOptionRow(
    title: String,
    subtitle: String?,
    icon: ImageVector,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val containerColor = if (selected) {
        MaterialTheme.colorScheme.secondaryContainer
    } else {
        MaterialTheme.colorScheme.surfaceContainer
    }
    val contentColor = if (selected) {
        MaterialTheme.colorScheme.onSecondaryContainer
    } else {
        MaterialTheme.colorScheme.onSurface
    }
    val secondaryColor = if (selected) {
        MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.78f)
    } else {
        MaterialTheme.colorScheme.onSurfaceVariant
    }

    Surface(
        shape = RoundedCornerShape(18.dp),
        color = containerColor,
        border = if (selected) {
            BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.45f))
        } else {
            BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.2f))
        },
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .bounceClick(0.97f)
            .clickable(onClick = onClick),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Surface(
                shape = CircleShape,
                color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceContainerHigh,
                modifier = Modifier.size(40.dp),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(20.dp),
                    )
                }
            }

            Spacer(modifier = Modifier.width(12.dp))

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                    color = contentColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (!subtitle.isNullOrBlank()) {
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = secondaryColor,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }

            if (selected) {
                Spacer(modifier = Modifier.width(8.dp))
                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(24.dp),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Default.Check,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onPrimary,
                            modifier = Modifier.size(16.dp),
                        )
                    }
                }
            }
        }
    }
}
