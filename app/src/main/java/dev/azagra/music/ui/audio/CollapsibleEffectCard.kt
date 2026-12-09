package dev.azagra.music.ui.audio

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.roundToInt

/**
 * Compact Material 3 Expressive effect card with a right-aligned switch that smoothly expands
 * when enabled (or manually expanded) to keep inactive effects visually quiet.
 */
@Composable
fun CollapsibleEffectCard(
    title: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    icon: ImageVector? = null,
    expanded: Boolean = checked,
    onHeaderClick: (() -> Unit)? = null,
    containerColor: Color = MaterialTheme.colorScheme.surfaceContainerHigh,
    borderColor: Color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.25f),
    accentColor: Color = MaterialTheme.colorScheme.primary,
    onSurfaceColor: Color = MaterialTheme.colorScheme.onSurface,
    onSurfaceVariantColor: Color = MaterialTheme.colorScheme.onSurfaceVariant,
    content: @Composable ColumnScope.() -> Unit,
) {
    val haptics = LocalHapticFeedback.current

    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(22.dp),
        color = containerColor,
        border = BorderStroke(
            width = if (checked) 1.dp else 0.75.dp,
            color = if (checked) accentColor.copy(alpha = 0.35f) else borderColor,
        ),
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(enabled = onHeaderClick != null) { onHeaderClick?.invoke() }
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(
                    modifier = Modifier.weight(1f),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (icon != null) {
                        Icon(
                            imageVector = icon,
                            contentDescription = null,
                            tint = if (checked) accentColor else onSurfaceVariantColor,
                            modifier = Modifier.size(20.dp),
                        )
                        Spacer(modifier = Modifier.width(12.dp))
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = title,
                            color = onSurfaceColor,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        if (!subtitle.isNullOrBlank()) {
                            Text(
                                text = subtitle,
                                color = if (checked) accentColor else onSurfaceVariantColor,
                                fontSize = 12.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
                Spacer(modifier = Modifier.width(12.dp))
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
            }

            AnimatedVisibility(
                visible = expanded,
                enter = expandVertically() + fadeIn(),
                exit = shrinkVertically() + fadeOut(),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 16.dp, end = 16.dp, bottom = 14.dp),
                    content = content,
                )
            }
        }
    }
}

/**
 * Sleek discrete dot-step slider (ideal for Reverb room presets or BS2B Crossfeed profiles),
 * matching the clean Material 3 Expressive slider aesthetic with haptic step ticks.
 */
@Composable
fun DiscreteStepSlider(
    selectedIndex: Int,
    stepLabels: List<String>,
    onSelectIndex: (Int) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    accentColor: Color = MaterialTheme.colorScheme.primary,
    trackColor: Color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.25f),
    labelColor: Color = MaterialTheme.colorScheme.onSurfaceVariant,
) {
    if (stepLabels.size < 2) return

    val haptics = LocalHapticFeedback.current
    val clampedIndex = selectedIndex.coerceIn(0, stepLabels.lastIndex)
    val latestSelected by rememberUpdatedState(clampedIndex)
    val latestOnSelect by rememberUpdatedState(onSelectIndex)
    val latestEnabled by rememberUpdatedState(enabled)

    val effectiveAccent = if (enabled) accentColor else accentColor.copy(alpha = 0.4f)

    Column(
        modifier = modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(34.dp)
                .pointerInput(stepLabels.size) {
                    val pad = 14.dp.toPx()
                    val left = pad
                    val right = (size.width - pad).coerceAtLeast(left + 1f)
                    val lastIdx = stepLabels.lastIndex
                    detectTapGestures { offset ->
                        if (!latestEnabled) return@detectTapGestures
                        val norm = ((offset.x - left) / (right - left)).coerceIn(0f, 1f)
                        val idx = (norm * lastIdx).roundToInt().coerceIn(0, lastIdx)
                        if (idx != latestSelected) {
                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            latestOnSelect(idx)
                        }
                    }
                }
                .pointerInput(stepLabels.size) {
                    val pad = 14.dp.toPx()
                    val left = pad
                    val right = (size.width - pad).coerceAtLeast(left + 1f)
                    val lastIdx = stepLabels.lastIndex
                    detectDragGestures { change, _ ->
                        if (!latestEnabled) return@detectDragGestures
                        change.consume()
                        val norm = ((change.position.x - left) / (right - left)).coerceIn(0f, 1f)
                        val idx = (norm * lastIdx).roundToInt().coerceIn(0, lastIdx)
                        if (idx != latestSelected) {
                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            latestOnSelect(idx)
                        }
                    }
                },
        ) {
            val pad = 14.dp.toPx()
            val left = pad
            val right = (size.width - pad).coerceAtLeast(left + 1f)
            val cy = size.height * 0.5f
            val lastIdx = stepLabels.lastIndex
            val selectedX = left + (right - left) * (clampedIndex.toFloat() / lastIdx.toFloat())

            // Full inactive track
            drawLine(
                color = trackColor,
                start = Offset(left, cy),
                end = Offset(right, cy),
                strokeWidth = 3.dp.toPx(),
                cap = StrokeCap.ROUND,
            )
            // Active track
            if (clampedIndex > 0) {
                drawLine(
                    color = effectiveAccent,
                    start = Offset(left, cy),
                    end = Offset(selectedX, cy),
                    strokeWidth = 3.5.dp.toPx(),
                    cap = StrokeCap.ROUND,
                )
            }
            // Step dots
            for (i in 0..lastIdx) {
                val x = left + (right - left) * (i.toFloat() / lastIdx.toFloat())
                val isSelected = i == clampedIndex
                drawCircle(
                    color = if (i <= clampedIndex) effectiveAccent else trackColor.copy(alpha = 0.65f),
                    radius = if (isSelected) 7.dp.toPx() else 2.5.dp.toPx(),
                    center = Offset(x, cy),
                )
            }
        }

        Spacer(modifier = Modifier.height(2.dp))

        Text(
            text = stepLabels[clampedIndex],
            color = if (enabled) labelColor else labelColor.copy(alpha = 0.5f),
            fontSize = 12.sp,
            fontWeight = FontWeight.Medium,
        )
    }
}
