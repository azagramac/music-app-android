package dev.azagra.music.widget

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import androidx.core.graphics.createBitmap
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * Renders lightweight Material 3 Expressive wavy progress indicators for RemoteViews:
 * - Linear wavy track + vertical rounded thumb + thin remaining track (WIDE, SQUARE, TALL, STRIP).
 * - Curved arc wavy track + radial rounded thumb + thin remaining arc (CIRCLE).
 */
object WidgetProgressRenderer {
    private const val MAX_CACHED_BITMAPS = 24
    private val bitmapCache = object : LinkedHashMap<String, Bitmap>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Bitmap>?): Boolean {
            return size > MAX_CACHED_BITMAPS
        }
    }

    @Synchronized
    fun clearCache() {
        bitmapCache.clear()
    }

    /**
     * Draws the linear Material 3 Expressive wavy progress bar into a compact ARGB_8888 Bitmap,
     * caching by quantized progress/phase step to avoid per-tick allocations.
     */
    fun drawLinearWavyProgress(
        widthPx: Int,
        heightPx: Int,
        progressFraction: Float,
        activeColor: Int,
        trackColor: Int,
        isPlaying: Boolean = true,
        wavelengthPx: Float = 36f,
        amplitudePx: Float = 5.5f,
        phaseRad: Float = 0f,
    ): Bitmap {
        val w = widthPx.coerceAtLeast(32)
        val h = heightPx.coerceAtLeast(16)
        val p = progressFraction.coerceIn(0f, 1f)
        val quantizedProgress = (p * 300f).toInt()
        val quantizedPhase = if (isPlaying) ((phaseRad / (2.0 * PI)) * 24.0).toInt() else 0
        val cacheKey = "L:$w:$h:$quantizedProgress:$activeColor:$trackColor:$isPlaying:$quantizedPhase"
        synchronized(this) {
            bitmapCache[cacheKey]?.takeIf { !it.isRecycled }?.let { return it }
        }

        val bmp = createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)

        val centerY = h / 2f
        val padX = (h * 0.35f).coerceAtLeast(6f)
        val startX = padX
        val endX = w - padX
        val usableW = (endX - startX).coerceAtLeast(1f)
        val thumbX = startX + usableW * p
        val gapPx = 7f

        // 1. Remaining straight thin track (right of thumb)
        val trackStart = (thumbX + gapPx).coerceAtMost(endX)
        if (trackStart < endX) {
            val trackPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = trackColor
                style = Paint.Style.STROKE
                strokeWidth = (h * 0.13f).coerceIn(2.5f, 4.5f)
                strokeCap = Paint.Cap.ROUND
            }
            canvas.drawLine(trackStart, centerY, endX, centerY, trackPaint)
        }

        // 2. Elapsed wavy (when playing) or flat (when paused) active track (left of thumb)
        val activeEnd = (thumbX - gapPx).coerceAtLeast(startX)
        if (activeEnd > startX) {
            val activePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = activeColor
                style = Paint.Style.STROKE
                strokeWidth = (h * 0.18f).coerceIn(3.5f, 6.5f)
                strokeCap = Paint.Cap.ROUND
                strokeJoin = Paint.Join.ROUND
            }
            val effectiveAmp = if (isPlaying) amplitudePx.coerceAtMost(h * 0.28f) else 0f
            if (effectiveAmp <= 0.1f) {
                canvas.drawLine(startX, centerY, activeEnd, centerY, activePaint)
            } else {
                val path = Path()
                val step = 2f
                var x = startX
                path.moveTo(x, centerY + sin((((x - startX) / wavelengthPx) * 2.0 * PI) - phaseRad).toFloat() * effectiveAmp)
                while (x < activeEnd) {
                    x = (x + step).coerceAtMost(activeEnd)
                    val y = centerY + sin((((x - startX) / wavelengthPx) * 2.0 * PI) - phaseRad).toFloat() * effectiveAmp
                    path.lineTo(x, y)
                }
                canvas.drawPath(path, activePaint)
            }
        }

        // 3. Vertical rounded thumb marker at the split point
        val thumbHalfH = (h * 0.36f).coerceIn(6f, 14f)
        val thumbPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = activeColor
            style = Paint.Style.STROKE
            strokeWidth = (h * 0.18f).coerceIn(3.5f, 6.5f)
            strokeCap = Paint.Cap.ROUND
        }
        canvas.drawLine(thumbX, centerY - thumbHalfH, thumbX, centerY + thumbHalfH, thumbPaint)

        synchronized(this) {
            bitmapCache[cacheKey] = bmp
        }
        return bmp
    }

    /**
     * Draws the bottom curved wavy arc progress bar for the CIRCLE widget variant,
     * spanning the lower arc between the Previous (left) and Next (right) buttons.
     */
    fun drawArcWavyProgress(
        sizePx: Int,
        progressFraction: Float,
        activeColor: Int,
        trackColor: Int,
        isPlaying: Boolean = true,
        phaseRad: Float = 0f,
    ): Bitmap {
        val size = sizePx.coerceAtLeast(160)
        val p = progressFraction.coerceIn(0f, 1f)
        val quantizedProgress = (p * 300f).toInt()
        val quantizedPhase = if (isPlaying) ((phaseRad / (2.0 * PI)) * 24.0).toInt() else 0
        val cacheKey = "A:$size:$quantizedProgress:$activeColor:$trackColor:$isPlaying:$quantizedPhase"
        synchronized(this) {
            bitmapCache[cacheKey]?.takeIf { !it.isRecycled }?.let { return it }
        }
        val bmp = createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)

        val cx = size / 2f
        val cy = size / 2f
        val radius = size * 0.39f

        // Bottom arc: left = 132° (lower-left), right = 48° (lower-right), sweeping through 90° (bottom)
        val startDeg = 132f
        val endDeg = 48f
        val totalSweepDeg = endDeg - startDeg // -84° (counter-clockwise along bottom)
        val splitDeg = startDeg + totalSweepDeg * p
        val gapDeg = 4.5f

        val activeStroke = (size * 0.022f).coerceIn(4f, 8f)
        val trackStroke = (size * 0.015f).coerceIn(2.5f, 5f)

        // 1. Remaining smooth arc (from splitDeg - gapDeg to endDeg)
        val trackStartDeg = splitDeg - gapDeg
        if (trackStartDeg > endDeg) {
            val oval = RectF(cx - radius, cy - radius, cx + radius, cy + radius)
            val trackPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = trackColor
                style = Paint.Style.STROKE
                strokeWidth = trackStroke
                strokeCap = Paint.Cap.ROUND
            }
            canvas.drawArc(oval, endDeg, trackStartDeg - endDeg, false, trackPaint)
        }

        // 2. Elapsed wavy arc (from startDeg down to splitDeg + gapDeg)
        val activeEndDeg = splitDeg + gapDeg
        if (startDeg > activeEndDeg) {
            val activePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = activeColor
                style = Paint.Style.STROKE
                strokeWidth = activeStroke
                strokeCap = Paint.Cap.ROUND
                strokeJoin = Paint.Join.ROUND
            }
            val amp = if (isPlaying) size * 0.022f else 0f
            val waves = 5.5f
            val path = Path()
            val steps = 72
            for (i in 0..steps) {
                val t = i.toFloat() / steps
                val deg = startDeg + (activeEndDeg - startDeg) * t
                val rad = Math.toRadians(deg.toDouble())
                val progressAngle = (startDeg - deg) / (startDeg - endDeg)
                val r = radius + sin((progressAngle * waves * 2.0 * PI) - phaseRad).toFloat() * amp
                val x = cx + cos(rad).toFloat() * r
                val y = cy + sin(rad).toFloat() * r
                if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
            }
            canvas.drawPath(path, activePaint)
        }

        // 3. Radial rounded thumb marker at splitDeg
        val splitRad = Math.toRadians(splitDeg.toDouble())
        val thumbHalf = size * 0.042f
        val x1 = cx + cos(splitRad).toFloat() * (radius - thumbHalf)
        val y1 = cy + sin(splitRad).toFloat() * (radius - thumbHalf)
        val x2 = cx + cos(splitRad).toFloat() * (radius + thumbHalf)
        val y2 = cy + sin(splitRad).toFloat() * (radius + thumbHalf)
        val thumbPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = activeColor
            style = Paint.Style.STROKE
            strokeWidth = activeStroke
            strokeCap = Paint.Cap.ROUND
        }
        canvas.drawLine(x1, y1, x2, y2, thumbPaint)

        synchronized(this) {
            bitmapCache[cacheKey] = bmp
        }
        return bmp
    }
}
