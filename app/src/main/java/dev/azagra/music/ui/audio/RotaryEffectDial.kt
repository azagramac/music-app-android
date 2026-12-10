package dev.azagra.music.ui.audio

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

/**
 * Material 3 Expressive 2x2 rotary arc dial card (inspired by modern audiophile EQ consoles).
 *
 * - Supports unipolar mode (`0f..1f` from 150° to 390° for Bass Boost, Virtualizer, Volume Boost)
 *   and bipolar mode (`0f..1f` centered at `0.5f` / 270° for L/R Audio Balance).
 * - Uses smooth vertical drag sensitivity (200dp full sweep) for millimetric adjustment on touchscreens,
 *   plus integrated M3 Switch and live center readout.
 */
@Composable
fun RotaryEffectDialCard(
    title: String,
    valueLabel: String,
    fraction: Float,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    onFractionChange: (Float) -> Unit,
    modifier: Modifier = Modifier,
    bipolar: Boolean = false,
    steps: Int = 100,
    containerColor: Color = MaterialTheme.colorScheme.surfaceContainerHigh,
    borderColor: Color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.25f),
    accentColor: Color = MaterialTheme.colorScheme.primary,
    onSurfaceColor: Color = MaterialTheme.colorScheme.onSurface,
    onSurfaceVariantColor: Color = MaterialTheme.colorScheme.onSurfaceVariant,
    onDragFinished: (() -> Unit)? = null,
) {
    val haptics = LocalHapticFeedback.current
    val latestFraction by rememberUpdatedState(fraction.coerceIn(0f, 1f))
    val latestChecked by rememberUpdatedState(checked)
    val latestOnFractionChange by rememberUpdatedState(onFractionChange)
    val latestOnDragFinished by rememberUpdatedState(onDragFinished)

    var isDragging by remember { mutableStateOf(false) }
    var dragAccumFraction by remember { mutableFloatStateOf(fraction.coerceIn(0f, 1f)) }

    val effectiveAccent = if (checked) accentColor else onSurfaceVariantColor.copy(alpha = 0.38f)
    val trackColor = onSurfaceVariantColor.copy(alpha = if (checked) 0.24f else 0.14f)

    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(22.dp),
        color = containerColor,
        border = BorderStroke(
            width = if (checked) 1.dp else 0.75.dp,
            color = if (checked) accentColor.copy(alpha = 0.35f) else borderColor,
        ),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 14.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            Box(
                modifier = Modifier
                    .size(96.dp)
                    .pointerInput(bipolar, steps) {
                        val dragRangePx = 180.dp.toPx().coerceAtLeast(1f)
                        detectVerticalDragGestures(
                            onDragStart = {
                                if (!latestChecked) return@detectVerticalDragGestures
                                isDragging = true
                                dragAccumFraction = latestFraction
                            },
                            onVerticalDrag = { change, dragAmount ->
                                if (!latestChecked) return@detectVerticalDragGestures
                                change.consume()
                                val prev = latestFraction
                                // Dragging UP increases value, dragging DOWN decreases value
                                dragAccumFraction = (dragAccumFraction - dragAmount / dragRangePx).coerceIn(0f, 1f)
                                val quantized = EqMathUtils.quantizeDialFraction(
                                    rawFraction = dragAccumFraction,
                                    steps = steps,
                                    bipolarCenterSnap = bipolar,
                                )
                                if (bipolar && quantized == 0.5f && prev != 0.5f) {
                                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                }
                                if (abs(quantized - prev) >= (0.5f / steps.coerceAtLeast(1))) {
                                    latestOnFractionChange(quantized)
                                }
                            },
                            onDragEnd = {
                                isDragging = false
                                latestOnDragFinished?.invoke()
                            },
                            onDragCancel = {
                                isDragging = false
                                latestOnDragFinished?.invoke()
                            },
                        )
                    },
                contentAlignment = Alignment.Center,
            ) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val strokePx = 4.dp.toPx()
                    val activeStrokePx = 4.5.dp.toPx()
                    val pad = 10.dp.toPx()
                    val arcSize = Size(size.width - pad * 2f, size.height - pad * 2f)
                    val topLeft = Offset(pad, pad)
                    val startAngle = 150f
                    val sweepAngle = 240f

                    // Background arc
                    drawArc(
                        color = trackColor,
                        startAngle = startAngle,
                        sweepAngle = sweepAngle,
                        useCenter = false,
                        topLeft = topLeft,
                        size = arcSize,
                        style = Stroke(width = strokePx, cap = StrokeCap.Round),
                    )

                    val clamped = fraction.coerceIn(0f, 1f)
                    if (bipolar) {
                        val centerAngle = startAngle + sweepAngle * 0.5f // 270° (top)
                        val deltaSweep = (clamped - 0.5f) * sweepAngle
                        if (abs(deltaSweep) > 0.5f) {
                            drawArc(
                                color = effectiveAccent,
                                startAngle = centerAngle,
                                sweepAngle = deltaSweep,
                                useCenter = false,
                                topLeft = topLeft,
                                size = arcSize,
                                style = Stroke(width = activeStrokePx, cap = StrokeCap.Round),
                            )
                        }
                    } else if (clamped > 0.005f) {
                        drawArc(
                            color = effectiveAccent,
                            startAngle = startAngle,
                            sweepAngle = sweepAngle * clamped,
                            useCenter = false,
                            topLeft = topLeft,
                            size = arcSize,
                            style = Stroke(width = activeStrokePx, cap = StrokeCap.Round),
                        )
                    }

                    // Thumb dot on arc perimeter
                    val thumbDeg = startAngle + sweepAngle * clamped
                    val thumbRad = thumbDeg * (PI / 180.0)
                    val radius = arcSize.width * 0.5f
                    val cx = size.width * 0.5f + cos(thumbRad).toFloat() * radius
                    val cy = size.height * 0.5f + sin(thumbRad).toFloat() * radius
                    if (isDragging && checked) {
                        drawCircle(
                            color = effectiveAccent.copy(alpha = 0.28f),
                            radius = 12.dp.toPx(),
                            center = Offset(cx, cy),
                        )
                    }
                    drawCircle(
                        color = effectiveAccent,
                        radius = if (isDragging && checked) 6.5.dp.toPx() else 5.dp.toPx(),
                        center = Offset(cx, cy),
                    )
                }

                Text(
                    text = valueLabel,
                    color = if (checked) onSurfaceColor else onSurfaceVariantColor.copy(alpha = 0.65f),
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    textAlign = TextAlign.Center,
                    maxLines = 1,
                )
            }

            Switch(
                checked = checked,
                onCheckedChange = { newValue ->
                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onCheckedChange(newValue)
                },
                colors = SwitchDefaults.colors(
                    checkedThumbColor = MaterialTheme.colorScheme.onPrimary,
                    checkedTrackColor = accentColor,
                ),
            )

            Spacer(modifier = Modifier.height(4.dp))

            Text(
                text = title,
                color = if (checked) onSurfaceColor else onSurfaceVariantColor,
                fontSize = 13.sp,
                fontWeight = FontWeight.Medium,
                textAlign = TextAlign.Center,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}
