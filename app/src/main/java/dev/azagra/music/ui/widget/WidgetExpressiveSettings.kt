package dev.azagra.music.ui.widget

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.PlaylistAdd
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material.icons.filled.Speaker
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.azagra.music.R
import dev.azagra.music.tools.SettingsManager
import dev.azagra.music.ui.components.BouncySwitch
import dev.azagra.music.widget.WidgetColors
import dev.azagra.music.widget.WidgetProgressRenderer
import dev.azagra.music.widget.WidgetVariant
import kotlin.math.roundToInt

private val SEED_SWATCHES = listOf(
    0xFF386B52.toInt(), // Sage Green
    0xFF6650A4.toInt(), // M3 Purple
    0xFFB04B38.toInt(), // Sunset Peach
    0xFF2E6580.toInt(), // Ocean Breeze
    0xFF6E568F.toInt(), // Lavender Mist
    0xFF7F5700.toInt(), // Warm Amber
    0xFF006A6A.toInt(), // Teal
    0xFF984061.toInt(), // Rose
    0xFF141316.toInt(), // Monochrome
)

@Composable
fun ExpressiveWidgetLivePreview(
    settingsManager: SettingsManager,
    previewIsNight: Boolean,
    previewVariant: WidgetVariant,
    onVariantSelected: (WidgetVariant) -> Unit,
    revisionKey: Int,
) {
    val context = LocalContext.current
    val palette = remember(revisionKey, previewIsNight) {
        val base = WidgetColors.resolve(context, settingsManager)
        // Allow preview toggle to test both Light & Dark when theme mode is System
        if (settingsManager.widgetThemeMode == 0 && base.isDark != previewIsNight) {
            val highContrast = settingsManager.widgetContrast == 1
            val simulated = when (settingsManager.widgetColorSource) {
                1 -> if (settingsManager.useCustomColors) {
                    WidgetColors.fromAppPaletteIndex(settingsManager.customColorPalette, previewIsNight, highContrast)
                } else {
                    WidgetColors.fromSeedColor(0xFF386B52.toInt(), previewIsNight, highContrast)
                }
                2 -> if (settingsManager.widgetCustomPalette in 1..6) {
                    WidgetColors.fromAppPaletteIndex(settingsManager.widgetCustomPalette, previewIsNight, highContrast)
                } else {
                    WidgetColors.fromSeedColor(settingsManager.widgetSeedColor, previewIsNight, highContrast)
                }
                else -> WidgetColors.fromSeedColor(0xFF386B52.toInt(), previewIsNight, highContrast)
            }
            val overridden = WidgetColors.applyOverrides(
                base = simulated,
                containerOverride = settingsManager.widgetOverrideContainerColor.takeIf { it != 0 },
                playOverride = settingsManager.widgetOverridePlayColor.takeIf { it != 0 },
                outputOverride = settingsManager.widgetOverrideOutputColor.takeIf { it != 0 },
                accentOverride = settingsManager.widgetOverrideAccentColor.takeIf { it != 0 },
                highContrast = highContrast,
            )
            if (settingsManager.widgetContainerOpacity < 0.99f) {
                overridden.copy(container = WidgetColors.withAlpha(overridden.container, settingsManager.widgetContainerOpacity))
            } else {
                overridden
            }
        } else {
            base
        }
    }

    val waveTransition = rememberInfiniteTransition(label = "WidgetWavePreview")
    val wavePhase by waveTransition.animateFloat(
        initialValue = 0f,
        targetValue = (2.0 * Math.PI).toFloat(),
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 2200, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "WavePhase",
    )
    // Quantize phase to ~12 steps so Bitmap allocations stay light in preview
    val quantizedStep = ((wavePhase / (2f * Math.PI.toFloat())) * 12f).toInt()
    val quantizedPhase = (quantizedStep / 12f) * (2f * Math.PI.toFloat())

    val linearWave = remember(palette, quantizedStep) {
        WidgetProgressRenderer.drawLinearWavyProgress(
            widthPx = 300,
            heightPx = 28,
            progressFraction = 0.56f,
            activeColor = palette.progressActive,
            trackColor = palette.progressTrack,
            isPlaying = true,
            phaseRad = quantizedPhase,
        ).asImageBitmap()
    }
    val arcWave = remember(palette, quantizedStep) {
        WidgetProgressRenderer.drawArcWavyProgress(
            sizePx = 320,
            progressFraction = 0.52f,
            activeColor = palette.progressActive,
            trackColor = palette.progressTrack,
            isPlaying = true,
            phaseRad = quantizedPhase,
        ).asImageBitmap()
    }

    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        // Variant switcher pills
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            listOf(
                WidgetVariant.WIDE to "4×2",
                WidgetVariant.LARGE to "4×3",
                WidgetVariant.CIRCLE to "2×2 ○",
                WidgetVariant.SQUARE to "2×2 □",
                WidgetVariant.TALL to "2×4",
                WidgetVariant.STRIP to "4×1",
            ).forEach { (variant, label) ->
                FilterChip(
                    selected = previewVariant == variant,
                    onClick = { onVariantSelected(variant) },
                    label = { Text(label, fontSize = 12.sp) },
                )
            }
        }

        Spacer(modifier = Modifier.height(12.dp))

        val containerColor = Color(palette.container)
        val onSurface = Color(palette.onSurface)
        val onSurfaceVariant = Color(palette.onSurfaceVariant)
        val playBg = Color(palette.playContainer)
        val onPlay = Color(palette.onPlayContainer)
        val outputBg = Color(palette.outputContainer)
        val onOutput = Color(palette.onOutputContainer)
        val accent = Color(palette.equalizerActive)

        when (previewVariant) {
            WidgetVariant.CIRCLE -> {
                Box(
                    modifier = Modifier
                        .size(188.dp)
                        .clip(CircleShape)
                        .background(containerColor),
                ) {
                    Image(
                        bitmap = arcWave,
                        contentDescription = null,
                        modifier = Modifier.fillMaxSize(),
                        contentScale = ContentScale.Fit,
                    )
                    Icon(
                        imageVector = Icons.Default.GraphicEq,
                        contentDescription = null,
                        tint = accent,
                        modifier = Modifier
                            .align(Alignment.TopCenter)
                            .padding(top = 18.dp)
                            .size(26.dp),
                    )
                    Box(
                        modifier = Modifier
                            .align(Alignment.Center)
                            .size(58.dp)
                            .clip(CircleShape)
                            .background(playBg),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(Icons.Default.Pause, contentDescription = null, tint = onPlay, modifier = Modifier.size(26.dp))
                    }
                    Icon(
                        Icons.Default.SkipPrevious,
                        contentDescription = null,
                        tint = onSurface,
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .padding(start = 26.dp, bottom = 36.dp)
                            .size(22.dp),
                    )
                    Icon(
                        Icons.Default.SkipNext,
                        contentDescription = null,
                        tint = onSurface,
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .padding(end = 26.dp, bottom = 36.dp)
                            .size(22.dp),
                    )
                }
            }

            WidgetVariant.SQUARE -> {
                Column(
                    modifier = Modifier
                        .size(188.dp)
                        .clip(RoundedCornerShape(28.dp))
                        .background(containerColor)
                        .padding(14.dp),
                    verticalArrangement = Arrangement.SpaceBetween,
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(Icons.Default.GraphicEq, contentDescription = null, tint = accent, modifier = Modifier.size(24.dp))
                        if (settingsManager.widgetShowOutputBadge) {
                            Box(
                                modifier = Modifier
                                    .size(32.dp)
                                    .clip(CircleShape)
                                    .background(outputBg),
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(Icons.Default.Speaker, contentDescription = null, tint = onOutput, modifier = Modifier.size(16.dp))
                            }
                        }
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Jams", color = onSurface, fontSize = 18.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                            Text("Android", color = onSurfaceVariant, fontSize = 13.sp, maxLines = 1)
                        }
                        Box(
                            modifier = Modifier
                                .size(50.dp)
                                .clip(CircleShape)
                                .background(playBg),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(Icons.Default.Pause, contentDescription = null, tint = onPlay, modifier = Modifier.size(22.dp))
                        }
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(Icons.Default.SkipPrevious, contentDescription = null, tint = onSurface, modifier = Modifier.size(22.dp))
                        Image(
                            bitmap = linearWave,
                            contentDescription = null,
                            modifier = Modifier
                                .weight(1f)
                                .height(18.dp)
                                .padding(horizontal = 4.dp),
                            contentScale = ContentScale.FillBounds,
                        )
                        Icon(Icons.Default.SkipNext, contentDescription = null, tint = onSurface, modifier = Modifier.size(22.dp))
                    }
                }
            }

            WidgetVariant.TALL -> {
                Column(
                    modifier = Modifier
                        .width(188.dp)
                        .height(260.dp)
                        .clip(RoundedCornerShape(28.dp))
                        .background(containerColor)
                        .padding(16.dp),
                    verticalArrangement = Arrangement.SpaceBetween,
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(Icons.Default.GraphicEq, contentDescription = null, tint = accent, modifier = Modifier.size(24.dp))
                        if (settingsManager.widgetShowOutputBadge) {
                            Box(
                                modifier = Modifier
                                    .size(32.dp)
                                    .clip(CircleShape)
                                    .background(outputBg),
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(Icons.Default.Speaker, contentDescription = null, tint = onOutput, modifier = Modifier.size(16.dp))
                            }
                        }
                    }
                    Column {
                        Text("Jams", color = onSurface, fontSize = 20.sp, fontWeight = FontWeight.Bold, maxLines = 2)
                        Text("Android", color = onSurfaceVariant, fontSize = 13.sp, maxLines = 1)
                    }
                    Column {
                        Image(
                            bitmap = linearWave,
                            contentDescription = null,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(20.dp),
                            contentScale = ContentScale.FillBounds,
                        )
                        if (settingsManager.widgetShowTime) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Text("1:42", color = onSurfaceVariant, fontSize = 11.sp)
                                Text("3:15", color = onSurfaceVariant, fontSize = 11.sp)
                            }
                        }
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceEvenly,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(Icons.Default.SkipPrevious, contentDescription = null, tint = onSurface, modifier = Modifier.size(24.dp))
                        Box(
                            modifier = Modifier
                                .size(54.dp)
                                .clip(CircleShape)
                                .background(playBg),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(Icons.Default.Pause, contentDescription = null, tint = onPlay, modifier = Modifier.size(24.dp))
                        }
                        Icon(Icons.Default.SkipNext, contentDescription = null, tint = onSurface, modifier = Modifier.size(24.dp))
                    }
                    if (settingsManager.widgetShowPlaylistButton || settingsManager.widgetShowFavoriteButton) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.Center,
                        ) {
                            if (settingsManager.widgetShowPlaylistButton) {
                                Icon(Icons.AutoMirrored.Filled.PlaylistAdd, contentDescription = null, tint = onSurface, modifier = Modifier.size(22.dp))
                                Spacer(modifier = Modifier.width(20.dp))
                            }
                            if (settingsManager.widgetShowFavoriteButton) {
                                Icon(Icons.Default.Favorite, contentDescription = null, tint = accent, modifier = Modifier.size(22.dp))
                            }
                        }
                    }
                }
            }

            WidgetVariant.STRIP -> {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(74.dp)
                        .clip(RoundedCornerShape(24.dp))
                        .background(containerColor)
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                    verticalArrangement = Arrangement.SpaceBetween,
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(
                            modifier = Modifier
                                .size(44.dp)
                                .clip(CircleShape)
                                .background(playBg),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(Icons.Default.Pause, contentDescription = null, tint = onPlay, modifier = Modifier.size(20.dp))
                        }
                        Text(
                            text = "Jams · Android",
                            color = onSurface,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier
                                .weight(1f)
                                .padding(horizontal = 12.dp),
                        )
                        Icon(Icons.Default.SkipPrevious, contentDescription = null, tint = onSurface, modifier = Modifier.size(22.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Icon(Icons.Default.SkipNext, contentDescription = null, tint = onSurface, modifier = Modifier.size(22.dp))
                    }
                    Image(
                        bitmap = linearWave,
                        contentDescription = null,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(10.dp),
                        contentScale = ContentScale.FillBounds,
                    )
                }
            }

            WidgetVariant.LARGE -> {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(228.dp)
                        .clip(RoundedCornerShape(28.dp))
                        .background(containerColor)
                        .padding(horizontal = 18.dp, vertical = 14.dp),
                    verticalArrangement = Arrangement.SpaceBetween,
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(Icons.Default.GraphicEq, contentDescription = null, tint = accent, modifier = Modifier.size(26.dp))
                        if (settingsManager.widgetShowOutputBadge) {
                            Box(
                                modifier = Modifier
                                    .size(34.dp)
                                    .clip(CircleShape)
                                    .background(outputBg),
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(Icons.Default.Speaker, contentDescription = null, tint = onOutput, modifier = Modifier.size(18.dp))
                            }
                        }
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(
                            modifier = Modifier
                                .size(86.dp)
                                .clip(RoundedCornerShape(20.dp))
                                .background(playBg.copy(alpha = 0.35f)),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(Icons.Default.MusicNote, contentDescription = null, tint = onSurface, modifier = Modifier.size(36.dp))
                        }
                        Spacer(modifier = Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Jams", color = onSurface, fontSize = 20.sp, fontWeight = FontWeight.Bold, maxLines = 2)
                            Text("Android", color = onSurfaceVariant, fontSize = 14.sp, maxLines = 1)
                        }
                        Box(
                            modifier = Modifier
                                .size(58.dp)
                                .clip(CircleShape)
                                .background(playBg),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(Icons.Default.Pause, contentDescription = null, tint = onPlay, modifier = Modifier.size(26.dp))
                        }
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Icon(Icons.Default.SkipPrevious, contentDescription = null, tint = onSurface, modifier = Modifier.size(22.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Image(
                                bitmap = linearWave,
                                contentDescription = null,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(20.dp),
                                contentScale = ContentScale.FillBounds,
                            )
                            if (settingsManager.widgetShowTime) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                ) {
                                    Text("1:42", color = onSurfaceVariant, fontSize = 10.sp)
                                    Text("3:15", color = onSurfaceVariant, fontSize = 10.sp)
                                }
                            }
                        }
                        Icon(Icons.Default.SkipNext, contentDescription = null, tint = onSurface, modifier = Modifier.size(22.dp))
                        if (settingsManager.widgetShowPlaylistButton) {
                            Icon(Icons.AutoMirrored.Filled.PlaylistAdd, contentDescription = null, tint = onSurface, modifier = Modifier.size(22.dp))
                        }
                        if (settingsManager.widgetShowFavoriteButton) {
                            Icon(Icons.Default.FavoriteBorder, contentDescription = null, tint = onSurface, modifier = Modifier.size(22.dp))
                        }
                    }
                }
            }

            WidgetVariant.WIDE -> {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(176.dp)
                        .clip(RoundedCornerShape(28.dp))
                        .background(containerColor)
                        .padding(horizontal = 18.dp, vertical = 14.dp),
                    verticalArrangement = Arrangement.SpaceBetween,
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(Icons.Default.GraphicEq, contentDescription = null, tint = accent, modifier = Modifier.size(26.dp))
                        if (settingsManager.widgetShowOutputBadge) {
                            Box(
                                modifier = Modifier
                                    .size(34.dp)
                                    .clip(CircleShape)
                                    .background(outputBg),
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(Icons.Default.Speaker, contentDescription = null, tint = onOutput, modifier = Modifier.size(18.dp))
                            }
                        }
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Jams", color = onSurface, fontSize = 21.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                            Text("Android", color = onSurfaceVariant, fontSize = 14.sp, maxLines = 1)
                        }
                        Box(
                            modifier = Modifier
                                .size(58.dp)
                                .clip(CircleShape)
                                .background(playBg),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(Icons.Default.Pause, contentDescription = null, tint = onPlay, modifier = Modifier.size(26.dp))
                        }
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Icon(Icons.Default.SkipPrevious, contentDescription = null, tint = onSurface, modifier = Modifier.size(22.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Image(
                                bitmap = linearWave,
                                contentDescription = null,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(20.dp),
                                contentScale = ContentScale.FillBounds,
                            )
                            if (settingsManager.widgetShowTime) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                ) {
                                    Text("1:42", color = onSurfaceVariant, fontSize = 10.sp)
                                    Text("3:15", color = onSurfaceVariant, fontSize = 10.sp)
                                }
                            }
                        }
                        Icon(Icons.Default.SkipNext, contentDescription = null, tint = onSurface, modifier = Modifier.size(22.dp))
                        if (settingsManager.widgetShowPlaylistButton) {
                            Icon(Icons.AutoMirrored.Filled.PlaylistAdd, contentDescription = null, tint = onSurface, modifier = Modifier.size(22.dp))
                        }
                        if (settingsManager.widgetShowFavoriteButton) {
                            Icon(Icons.Default.FavoriteBorder, contentDescription = null, tint = onSurface, modifier = Modifier.size(22.dp))
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ExpressiveWidgetSettingsPanel(
    settingsManager: SettingsManager,
    onSettingsChanged: () -> Unit,
) {
    var smallCircle by remember { mutableStateOf(settingsManager.widgetSmallShapeCircle) }
    var colorSource by remember { mutableIntStateOf(settingsManager.widgetColorSource) }
    var themeMode by remember { mutableIntStateOf(settingsManager.widgetThemeMode) }
    var contrast by remember { mutableIntStateOf(settingsManager.widgetContrast) }
    var customPalette by remember { mutableIntStateOf(settingsManager.widgetCustomPalette) }
    var seedColor by remember { mutableIntStateOf(settingsManager.widgetSeedColor) }
    var opacity by remember { mutableFloatStateOf(settingsManager.widgetContainerOpacity) }
    var showTime by remember { mutableStateOf(settingsManager.widgetShowTime) }
    var showPlaylist by remember { mutableStateOf(settingsManager.widgetShowPlaylistButton) }
    var showFavorite by remember { mutableStateOf(settingsManager.widgetShowFavoriteButton) }
    var showOutput by remember { mutableStateOf(settingsManager.widgetShowOutputBadge) }
    var playMorph by remember { mutableStateOf(settingsManager.widgetPlayMorphOnPause) }
    var overrideContainer by remember { mutableIntStateOf(settingsManager.widgetOverrideContainerColor) }
    var overridePlay by remember { mutableIntStateOf(settingsManager.widgetOverridePlayColor) }
    var overrideOutput by remember { mutableIntStateOf(settingsManager.widgetOverrideOutputColor) }
    var overrideAccent by remember { mutableIntStateOf(settingsManager.widgetOverrideAccentColor) }

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        // 1. Compact Shape (Circle vs Rounded)
        ExpressiveCard(title = stringResource(R.string.widget_small_shape_title)) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(
                    selected = smallCircle,
                    onClick = {
                        smallCircle = true
                        settingsManager.widgetSmallShapeCircle = true
                        onSettingsChanged()
                    },
                    label = { Text(stringResource(R.string.widget_small_shape_circle)) },
                )
                FilterChip(
                    selected = !smallCircle,
                    onClick = {
                        smallCircle = false
                        settingsManager.widgetSmallShapeCircle = false
                        onSettingsChanged()
                    },
                    label = { Text(stringResource(R.string.widget_small_shape_rounded)) },
                )
            }
        }

        // 2. Color & Theme Section
        ExpressiveCard(title = stringResource(R.string.widget_color_section)) {
            Text(
                text = stringResource(R.string.widget_color_source_title),
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.SemiBold,
            )
            Spacer(modifier = Modifier.height(6.dp))
            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                listOf(
                    0 to stringResource(R.string.widget_color_source_system),
                    1 to stringResource(R.string.widget_color_source_app),
                    2 to stringResource(R.string.widget_color_source_custom),
                ).forEach { (id, label) ->
                    FilterChip(
                        selected = colorSource == id,
                        onClick = {
                            colorSource = id
                            settingsManager.widgetColorSource = id
                            onSettingsChanged()
                        },
                        label = { Text(label) },
                    )
                }
            }

            if (colorSource == 2) {
                Spacer(modifier = Modifier.height(12.dp))
                Text(
                    text = stringResource(R.string.widget_seed_color_title),
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                )
                Spacer(modifier = Modifier.height(8.dp))
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    SEED_SWATCHES.forEach { swatch ->
                        val selected = customPalette == 0 && seedColor == swatch
                        Box(
                            modifier = Modifier
                                .size(38.dp)
                                .clip(CircleShape)
                                .background(Color(swatch))
                                .border(
                                    width = if (selected) 3.dp else 1.dp,
                                    color = if (selected) MaterialTheme.colorScheme.onSurface else Color.White.copy(alpha = 0.25f),
                                    shape = CircleShape,
                                )
                                .clickable {
                                    customPalette = 0
                                    seedColor = swatch
                                    settingsManager.widgetCustomPalette = 0
                                    settingsManager.widgetSeedColor = swatch
                                    onSettingsChanged()
                                },
                            contentAlignment = Alignment.Center,
                        ) {
                            if (selected) {
                                Icon(Icons.Default.Check, contentDescription = null, tint = Color.White, modifier = Modifier.size(18.dp))
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))
                Text(
                    text = stringResource(R.string.widget_overrides_title),
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                )
                Spacer(modifier = Modifier.height(6.dp))
                RoleOverrideRow(
                    label = stringResource(R.string.widget_override_container),
                    current = overrideContainer,
                    onSelect = {
                        overrideContainer = it
                        settingsManager.widgetOverrideContainerColor = it
                        onSettingsChanged()
                    },
                )
                RoleOverrideRow(
                    label = stringResource(R.string.widget_override_play),
                    current = overridePlay,
                    onSelect = {
                        overridePlay = it
                        settingsManager.widgetOverridePlayColor = it
                        onSettingsChanged()
                    },
                )
                RoleOverrideRow(
                    label = stringResource(R.string.widget_override_output),
                    current = overrideOutput,
                    onSelect = {
                        overrideOutput = it
                        settingsManager.widgetOverrideOutputColor = it
                        onSettingsChanged()
                    },
                )
                RoleOverrideRow(
                    label = stringResource(R.string.widget_override_accent),
                    current = overrideAccent,
                    onSelect = {
                        overrideAccent = it
                        settingsManager.widgetOverrideAccentColor = it
                        onSettingsChanged()
                    },
                )
            }

            Spacer(modifier = Modifier.height(12.dp))
            Text(
                text = stringResource(R.string.widget_theme_mode_title),
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.SemiBold,
            )
            Spacer(modifier = Modifier.height(6.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(
                    0 to stringResource(R.string.widget_color_source_system),
                    1 to stringResource(R.string.theme_light),
                    2 to stringResource(R.string.theme_dark),
                ).forEach { (id, label) ->
                    FilterChip(
                        selected = themeMode == id,
                        onClick = {
                            themeMode = id
                            settingsManager.widgetThemeMode = id
                            onSettingsChanged()
                        },
                        label = { Text(label) },
                    )
                }
            }

            Spacer(modifier = Modifier.height(12.dp))
            Text(
                text = stringResource(R.string.widget_contrast_title),
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.SemiBold,
            )
            Spacer(modifier = Modifier.height(6.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(
                    selected = contrast == 0,
                    onClick = {
                        contrast = 0
                        settingsManager.widgetContrast = 0
                        onSettingsChanged()
                    },
                    label = { Text(stringResource(R.string.widget_contrast_normal)) },
                )
                FilterChip(
                    selected = contrast == 1,
                    onClick = {
                        contrast = 1
                        settingsManager.widgetContrast = 1
                        onSettingsChanged()
                    },
                    label = { Text(stringResource(R.string.widget_contrast_high)) },
                )
            }

            Spacer(modifier = Modifier.height(12.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = stringResource(R.string.widget_opacity_title),
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                )
                Text(
                    text = "${(opacity * 100f).roundToInt()}%",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
            Slider(
                state = rememberSliderState(
                    value = opacity,
                    trackRange = 0.60f..1.0f,
                ),
                onValueChange = {
                    opacity = it
                    settingsManager.widgetContainerOpacity = it
                },
                onValueChangeFinished = onSettingsChanged,
            )
        }

        // 3. Visible Controls & Behavior Toggles
        ExpressiveCard(title = stringResource(R.string.widget_elements_section)) {
            ToggleRow(
                title = stringResource(R.string.widget_show_time_title),
                subtitle = stringResource(R.string.widget_show_time_desc),
                checked = showTime,
                onCheckedChange = {
                    showTime = it
                    settingsManager.widgetShowTime = it
                    onSettingsChanged()
                },
            )
            ToggleRow(
                title = stringResource(R.string.widget_show_playlist_title),
                subtitle = stringResource(R.string.widget_show_playlist_desc),
                checked = showPlaylist,
                onCheckedChange = {
                    showPlaylist = it
                    settingsManager.widgetShowPlaylistButton = it
                    onSettingsChanged()
                },
            )
            ToggleRow(
                title = stringResource(R.string.widget_show_favorite_title),
                subtitle = stringResource(R.string.widget_show_favorite_desc),
                checked = showFavorite,
                onCheckedChange = {
                    showFavorite = it
                    settingsManager.widgetShowFavoriteButton = it
                    onSettingsChanged()
                },
            )
            ToggleRow(
                title = stringResource(R.string.widget_show_output_title),
                subtitle = stringResource(R.string.widget_show_output_desc),
                checked = showOutput,
                onCheckedChange = {
                    showOutput = it
                    settingsManager.widgetShowOutputBadge = it
                    onSettingsChanged()
                },
            )
            ToggleRow(
                title = stringResource(R.string.widget_play_morph_title),
                subtitle = stringResource(R.string.widget_play_morph_desc),
                checked = playMorph,
                onCheckedChange = {
                    playMorph = it
                    settingsManager.widgetPlayMorphOnPause = it
                    onSettingsChanged()
                },
            )
        }
    }
}

@Composable
private fun ExpressiveCard(
    title: String,
    content: @Composable ColumnScope.() -> Unit,
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(22.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.25f)),
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.primary,
            )
            Spacer(modifier = Modifier.height(10.dp))
            content()
        }
    }
}

@Composable
private fun ToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
            Text(text = title, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        BouncySwitch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            thumbContent = {
                Icon(
                    imageVector = if (checked) Icons.Default.Check else Icons.Default.Close,
                    contentDescription = null,
                    modifier = Modifier.size(SwitchDefaults.IconSize),
                )
            },
        )
    }
}

@Composable
private fun RoleOverrideRow(
    label: String,
    current: Int,
    onSelect: (Int) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp)
            .horizontalScroll(rememberScrollState()),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            modifier = Modifier.width(84.dp),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        FilterChip(
            selected = current == 0,
            onClick = { onSelect(0) },
            label = { Text(stringResource(R.string.widget_overrides_reset), fontSize = 11.sp) },
        )
        SEED_SWATCHES.take(6).forEach { swatch ->
            val selected = current == swatch
            Box(
                modifier = Modifier
                    .size(28.dp)
                    .clip(CircleShape)
                    .background(Color(swatch))
                    .border(
                        width = if (selected) 2.5.dp else 1.dp,
                        color = if (selected) MaterialTheme.colorScheme.onSurface else Color.White.copy(alpha = 0.2f),
                        shape = CircleShape,
                    )
                    .clickable { onSelect(swatch) },
            )
        }
    }
}
