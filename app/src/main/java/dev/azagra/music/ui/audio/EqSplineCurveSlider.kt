package dev.azagra.music.ui.audio

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.abs

/**
 * Shared audiophile accent tokens:
 * - Hi-Res gold matching the track badge in PlayerComponents.kt
 * - Ear BT blue (#4285F4)
 * - Android Auto green (#A4C639)
 */
object EqThemeTokens {
    val HiResGoldDark = Color(0xFFFFC107)
    val HiResGoldLight = Color(0xFFB27900)
    val HiResGoldBorderStart = Color(0xFFFFD54F)
    val HiResGoldBorderEnd = Color(0xFFFFA000)
    val EarBtBlue = Color(0xFF4285F4)
    val AndroidAutoGreen = Color(0xFFA4C639)

    fun hiResAccent(isDarkTheme: Boolean): Color =
        if (isDarkTheme) HiResGoldDark else HiResGoldLight

    fun presetAccent(presetId: String?, isDarkTheme: Boolean, fallback: Color): Color = when (presetId) {
        dev.azagra.music.audio.ParametricEqPresets.ID_EAR_BT -> EarBtBlue
        dev.azagra.music.audio.ParametricEqPresets.ID_HI_RES -> hiResAccent(isDarkTheme)
        dev.azagra.music.audio.ParametricEqPresets.ID_ANDROID_AUTO -> AndroidAutoGreen
        else -> fallback
    }
}

/**
 * Interactive Material 3 Expressive Equalizer curve with vertical sliders, live dB readouts,
 * smooth cubic Bezier spline, translucent gradient fill, and 0.1 dB millimetric drag precision.
 *
 * Supports:
 * - Single-band vertical fine drag (0.1 dB resolution with gentle snap to 0.0 dB + haptic tick)
 * - Continuous horizontal sweep across bands to sculpt curves fluidly
 * - Tap to set a band's gain and double-tap on any band to reset it to 0.0 dB
 */
@Composable
fun EqSplineCurveSlider(
    gainsDb: List<Float>,
    frequencyLabels: List<String>,
    onBandChange: (bandIndex: Int, newGainDb: Float) -> Unit,
    modifier: Modifier = Modifier,
    minDb: Float = -12f,
    maxDb: Float = 12f,
    enabled: Boolean = true,
    accentColor: Color = MaterialTheme.colorScheme.primary,
    trackColor: Color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.22f),
    labelColor: Color = MaterialTheme.colorScheme.onSurfaceVariant,
    graphHeight: Dp = 210.dp,
    onDragFinished: (() -> Unit)? = null,
) {
    if (gainsDb.isEmpty()) return

    val haptics = LocalHapticFeedback.current
    val latestGains by rememberUpdatedState(gainsDb)
    val latestOnBandChange by rememberUpdatedState(onBandChange)
    val latestOnDragFinished by rememberUpdatedState(onDragFinished)
    val latestEnabled by rememberUpdatedState(enabled)

    var activeBandIndex by remember { mutableIntStateOf(-1) }
    val effectiveAccent = if (enabled) accentColor else accentColor.copy(alpha = 0.38f)
    val effectiveTrack = if (enabled) trackColor else trackColor.copy(alpha = 0.14f)

    Column(modifier = modifier.fillMaxWidth()) {
        // 1. Live numeric dB readouts aligned directly over each band
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 2.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            gainsDb.forEachIndexed { idx, gain ->
                val isActive = idx == activeBandIndex && enabled
                Text(
                    text = EqMathUtils.formatGainDb(gain),
                    color = when {
                        isActive -> effectiveAccent
                        enabled -> labelColor.copy(alpha = 0.88f)
                        else -> labelColor.copy(alpha = 0.45f)
                    },
                    fontSize = if (gainsDb.size > 6) 9.5.sp else 11.sp,
                    fontWeight = if (isActive) FontWeight.Bold else FontWeight.Medium,
                    textAlign = TextAlign.Center,
                    maxLines = 1,
                    modifier = Modifier.weight(1f),
                )
            }
        }

        Spacer(modifier = Modifier.height(6.dp))

        // 2. Interactive spline curve + vertical slider tracks
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(graphHeight)
                .pointerInput(gainsDb.size, minDb, maxDb) {
                    val horizontalPadPx = size.width.toFloat() / (gainsDb.size * 2f)
                    val topPadPx = 14.dp.toPx()
                    val bottomPadPx = size.height - 14.dp.toPx()
                    val leftX = horizontalPadPx
                    val rightX = size.width - horizontalPadPx

                    detectTapGestures(
                        onTap = { offset ->
                            if (!latestEnabled) return@detectTapGestures
                            val band = EqMathUtils.xToBandIndex(offset.x, leftX, rightX, latestGains.size)
                            val rawDb = EqMathUtils.yToGainDb(offset.y, topPadPx, bottomPadPx, minDb, maxDb)
                            val quantized = EqMathUtils.quantizeGainDb(rawDb, minDb, maxDb)
                            if (quantized == 0f && abs(latestGains.getOrElse(band) { 0f }) > 0.05f) {
                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            }
                            latestOnBandChange(band, quantized)
                            latestOnDragFinished?.invoke()
                        },
                        onDoubleTap = { offset ->
                            if (!latestEnabled) return@detectTapGestures
                            val band = EqMathUtils.xToBandIndex(offset.x, leftX, rightX, latestGains.size)
                            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                            latestOnBandChange(band, 0f)
                            latestOnDragFinished?.invoke()
                        },
                    )
                }
                .pointerInput(gainsDb.size, minDb, maxDb) {
                    val horizontalPadPx = size.width.toFloat() / (gainsDb.size * 2f)
                    val topPadPx = 14.dp.toPx()
                    val bottomPadPx = size.height - 14.dp.toPx()
                    val leftX = horizontalPadPx
                    val rightX = size.width - horizontalPadPx

                    detectDragGestures(
                        onDragStart = { startOffset ->
                            if (!latestEnabled) return@detectDragGestures
                            val band = EqMathUtils.xToBandIndex(startOffset.x, leftX, rightX, latestGains.size)
                            activeBandIndex = band
                            val rawDb = EqMathUtils.yToGainDb(startOffset.y, topPadPx, bottomPadPx, minDb, maxDb)
                            val quantized = EqMathUtils.quantizeGainDb(rawDb, minDb, maxDb)
                            latestOnBandChange(band, quantized)
                        },
                        onDrag = { change, _ ->
                            if (!latestEnabled) return@detectDragGestures
                            change.consume()
                            val pos = change.position
                            val band = EqMathUtils.xToBandIndex(pos.x, leftX, rightX, latestGains.size)
                            val prevGain = latestGains.getOrElse(band) { 0f }
                            activeBandIndex = band
                            val rawDb = EqMathUtils.yToGainDb(pos.y, topPadPx, bottomPadPx, minDb, maxDb)
                            val quantized = EqMathUtils.quantizeGainDb(rawDb, minDb, maxDb)
                            if (quantized == 0f && prevGain != 0f) {
                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            }
                            if (abs(quantized - prevGain) >= 0.05f) {
                                latestOnBandChange(band, quantized)
                            }
                        },
                        onDragEnd = {
                            activeBandIndex = -1
                            latestOnDragFinished?.invoke()
                        },
                        onDragCancel = {
                            activeBandIndex = -1
                            latestOnDragFinished?.invoke()
                        },
                    )
                },
        ) {
            val count = gainsDb.size
            val colWidth = size.width / count.toFloat()
            val topPadPx = 14.dp.toPx()
            val bottomPadPx = size.height - 14.dp.toPx()
            val zeroY = EqMathUtils.gainDbToY(0f, topPadPx, bottomPadPx, minDb, maxDb)

            // Subtle dashed 0 dB center reference line
            drawLine(
                color = effectiveTrack.copy(alpha = effectiveTrack.alpha * 0.9f),
                start = Offset(colWidth * 0.3f, zeroY),
                end = Offset(size.width - colWidth * 0.3f, zeroY),
                strokeWidth = 1.dp.toPx(),
                pathEffect = PathEffect.dashPathEffect(floatArrayOf(6.dp.toPx(), 6.dp.toPx())),
            )

            // Compute node coordinates
            val points = Array(count) { idx ->
                val cx = colWidth * (idx + 0.5f)
                val cy = EqMathUtils.gainDbToY(gainsDb[idx], topPadPx, bottomPadPx, minDb, maxDb)
                Offset(cx, cy)
            }

            // Build smooth monotonic cubic Bezier spline path
            val curvePath = Path()
            val fillPath = Path()
            curvePath.moveTo(points[0].x, points[0].y)
            fillPath.moveTo(points[0].x, bottomPadPx)
            fillPath.lineTo(points[0].x, points[0].y)

            for (i in 0 until count - 1) {
                val p0 = points[i]
                val p1 = points[i + 1]
                val midX = (p0.x + p1.x) * 0.5f
                curvePath.cubicTo(midX, p0.y, midX, p1.y, p1.x, p1.y)
                fillPath.cubicTo(midX, p0.y, midX, p1.y, p1.x, p1.y)
            }
            fillPath.lineTo(points[count - 1].x, bottomPadPx)
            fillPath.close()

            // Soft vertical gradient fill under the spline curve (matching Modern UI reference)
            drawPath(
                path = fillPath,
                brush = Brush.verticalGradient(
                    colors = listOf(
                        effectiveAccent.copy(alpha = if (enabled) 0.24f else 0.08f),
                        effectiveAccent.copy(alpha = 0.01f),
                    ),
                    startY = topPadPx,
                    endY = bottomPadPx,
                ),
            )

            // Vertical slider tracks (inactive full track + active lower fill)
            val trackStrokePx = 3.dp.toPx()
            val activeStrokePx = 3.5.dp.toPx()
            for (i in 0 until count) {
                val pt = points[i]
                drawLine(
                    color = effectiveTrack,
                    start = Offset(pt.x, topPadPx),
                    end = Offset(pt.x, bottomPadPx),
                    strokeWidth = trackStrokePx,
                    cap = StrokeCap.Round,
                )
                drawLine(
                    color = effectiveAccent.copy(alpha = if (i == activeBandIndex) 0.95f else 0.65f),
                    start = Offset(pt.x, pt.y),
                    end = Offset(pt.x, bottomPadPx),
                    strokeWidth = activeStrokePx,
                    cap = StrokeCap.Round,
                )
            }

            // Smooth glowing spline curve connecting all band nodes
            drawPath(
                path = curvePath,
                color = effectiveAccent,
                style = Stroke(
                    width = 2.6.dp.toPx(),
                    cap = StrokeCap.Round,
                    join = StrokeJoin.Round,
                ),
            )

            // Draggable circular band nodes
            val baseRadius = 5.5.dp.toPx()
            val activeRadius = 7.5.dp.toPx()
            for (i in 0 until count) {
                val pt = points[i]
                val isSelected = i == activeBandIndex && enabled
                if (isSelected) {
                    drawCircle(
                        color = effectiveAccent.copy(alpha = 0.28f),
                        radius = 14.dp.toPx(),
                        center = pt,
                    )
                }
                drawCircle(
                    color = effectiveAccent,
                    radius = if (isSelected) activeRadius else baseRadius,
                    center = pt,
                )
            }
        }

        Spacer(modifier = Modifier.height(6.dp))

        // 3. Frequency labels aligned under each band
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 2.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            for (i in gainsDb.indices) {
                val label = frequencyLabels.getOrElse(i) { "" }
                val isActive = i == activeBandIndex && enabled
                Text(
                    text = label,
                    color = if (isActive) effectiveAccent else labelColor.copy(alpha = if (enabled) 0.85f else 0.45f),
                    fontSize = if (gainsDb.size > 6) 10.sp else 11.5.sp,
                    fontWeight = if (isActive) FontWeight.Bold else FontWeight.Medium,
                    textAlign = TextAlign.Center,
                    maxLines = 1,
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}
