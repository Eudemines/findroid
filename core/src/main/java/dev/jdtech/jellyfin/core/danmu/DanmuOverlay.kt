package dev.jdtech.jellyfin.core.danmu

import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import dev.jdtech.jellyfin.models.DanmuComment
import dev.jdtech.jellyfin.settings.domain.DanmuSettings
import kotlin.math.max

private const val SCROLL_DURATION_SECONDS = 8f
private const val FIXED_DURATION_SECONDS = 4f
private const val LANE_HEIGHT_DP = 36f
private const val MIN_LANES = 12
private const val MAX_LANES = 28

private const val REGION_TOP = 0
private const val REGION_SCROLL = 1
private const val REGION_BOTTOM = 2

private data class PreparedDanmu(
    val text: String,
    val color: Int,
    val time: Float,
    val mode: Int,
    val lane: Int,
    val region: Int,
    val textWidth: Float,
    val fontSize: Float,
    val duration: Float,
)

private data class DanmuLayout(
    val items: List<PreparedDanmu>,
    val topFixedLanes: Int,
    val laneHeight: Float,
)

/**
 * Draws danmu comments on top of the video. The overlay is driven by [positionProvider] so it works
 * with both player backends (ExoPlayer and mpv) without knowing which one is in use.
 *
 * Layout follows Bilibili's approach: top/bottom fixed comments and scrolling comments use separate
 * screen regions, and lanes are never reused while still occupied. When every lane is busy the
 * comment is dropped instead of being stacked on top of another one, which keeps dense sections
 * readable instead of turning into an unreadable blob.
 */
@Composable
fun DanmuOverlay(
    comments: List<DanmuComment>,
    positionProvider: () -> Long,
    settings: DanmuSettings,
    modifier: Modifier = Modifier,
) {
    if (!settings.enabled || comments.isEmpty()) return

    val density = LocalDensity.current.density
    val configuration = LocalConfiguration.current
    val referenceWidth = configuration.screenWidthDp * density
    val referenceHeight = configuration.screenHeightDp * density
    val paint = remember {
        Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = Typeface.DEFAULT_BOLD }
    }

    // Blocked words, lane allocation and text measurement are done once per settings change,
    // never inside the frame loop.
    val layout =
        remember(comments, settings, referenceWidth, referenceHeight, density) {
            prepareComments(comments, settings, paint, referenceWidth, referenceHeight, density)
        }
    if (layout.items.isEmpty()) return

    var positionMs by remember { mutableLongStateOf(0L) }
    val currentPositionProvider = rememberUpdatedState(positionProvider)
    LaunchedEffect(Unit) {
        while (true) {
            withFrameNanos { positionMs = currentPositionProvider.value() }
        }
    }

    Canvas(modifier = modifier) {
        val width = size.width
        val height = size.height
        if (width <= 0f || height <= 0f) return@Canvas

        // A negative offset makes danmu appear later; a positive one makes them appear earlier.
        val time = positionMs / 1000f + settings.timeOffsetSeconds
        val speed = max(width, 1f) / (SCROLL_DURATION_SECONDS / settings.speedScale)
        val laneHeight = layout.laneHeight
        val alpha = (settings.opacity * 255f).toInt().coerceIn(0, 255)
        val scaleX = width / referenceWidth

        // items are sorted by time. Find the first one that has not appeared yet, then walk
        // backwards until the last one whose visibility window has ended.
        var low = 0
        var high = layout.items.size
        while (low < high) {
            val mid = (low + high) ushr 1
            if (layout.items[mid].time <= time) low = mid + 1 else high = mid
        }

        paint.alpha = alpha
        drawIntoCanvas { canvas ->
            val nativeCanvas = canvas.nativeCanvas
            for (index in low - 1 downTo 0) {
                val item = layout.items[index]
                val elapsed = time - item.time
                if (elapsed > item.duration) break

                val textWidth = item.textWidth * scaleX
                val x =
                    when (item.mode) {
                        6 -> -textWidth + elapsed * speed
                        4,
                        5 -> (width - textWidth) / 2f
                        else -> width - elapsed * speed
                    }
                val y =
                    when (item.region) {
                        REGION_TOP -> (item.lane + 1) * laneHeight
                        REGION_BOTTOM -> height - (item.lane + 1) * laneHeight
                        else -> (layout.topFixedLanes + item.lane + 1) * laneHeight
                    }
                if (y < item.fontSize || y > height) continue
                if (x > width || x + textWidth < 0f) continue

                paint.textSize = item.fontSize * scaleX
                paint.style = Paint.Style.STROKE
                paint.strokeWidth = 3f
                paint.color = Color.BLACK
                nativeCanvas.drawText(item.text, x, y, paint)

                paint.style = Paint.Style.FILL
                paint.color = item.color
                nativeCanvas.drawText(item.text, x, y, paint)
            }
        }
    }
}

private fun prepareComments(
    comments: List<DanmuComment>,
    settings: DanmuSettings,
    paint: Paint,
    referenceWidth: Float,
    referenceHeight: Float,
    density: Float,
): DanmuLayout {
    val laneHeight = LANE_HEIGHT_DP * density * settings.fontSizeScale
    val totalLanes = (referenceHeight / laneHeight).toInt().coerceIn(MIN_LANES, MAX_LANES)
    // Top/bottom fixed comments get about a quarter of the screen each; scrolling comments use
    // the middle. This mirrors Bilibili's screen-area split and prevents the two kinds from
    // overlapping each other.
    val topFixedLanes = (totalLanes * 0.25f).toInt().coerceIn(3, 8)
    val bottomFixedLanes = (totalLanes * 0.2f).toInt().coerceIn(2, 6)
    val scrollLaneCount = (totalLanes - topFixedLanes - bottomFixedLanes).coerceAtLeast(4)

    val scrollLanes = FloatArray(scrollLaneCount)
    val topLanes = FloatArray(topFixedLanes)
    val bottomLanes = FloatArray(bottomFixedLanes)
    val speed = max(referenceWidth, 1f) / (SCROLL_DURATION_SECONDS / settings.speedScale)
    val prepared = ArrayList<PreparedDanmu>(comments.size)

    for (comment in comments.sortedBy { it.time }) {
        if (settings.isBlocked(comment.text)) continue

        val fontSize = (comment.fontSize * density * settings.fontSizeScale).coerceIn(10f, 96f)
        paint.textSize = fontSize
        val textWidth = paint.measureText(comment.text).coerceAtLeast(1f)

        val lane: Int
        val region: Int
        val duration: Float
        when (comment.mode) {
            4,
            5 -> {
                duration = FIXED_DURATION_SECONDS
                val lanes = if (comment.mode == 5) topLanes else bottomLanes
                region = if (comment.mode == 5) REGION_TOP else REGION_BOTTOM
                lane = assignFixedLane(lanes, comment.time, duration) ?: continue
            }
            else -> {
                // All scrolling comments travel at the same speed, so the lane only needs to be
                // free until the previous comment's tail has entered the screen. Waiting for the
                // whole comment to leave (the old behaviour) wasted most of the capacity.
                duration = (referenceWidth + textWidth) / speed
                region = REGION_SCROLL
                lane = assignScrollLane(scrollLanes, comment.time, textWidth, speed) ?: continue
            }
        }

        prepared.add(
            PreparedDanmu(
                text = comment.text,
                color = comment.color.toInt(),
                time = comment.time,
                mode = comment.mode,
                lane = lane,
                region = region,
                textWidth = textWidth,
                fontSize = fontSize,
                duration = duration,
            ),
        )
    }
    return DanmuLayout(prepared.sortedBy { it.time }, topFixedLanes, laneHeight)
}

/** Returns null when all lanes are busy, so the comment is dropped instead of overlapping. */
private fun assignFixedLane(freeAt: FloatArray, time: Float, duration: Float): Int? {
    for (i in freeAt.indices) {
        if (freeAt[i] <= time) {
            freeAt[i] = time + duration + 0.2f
            return i
        }
    }
    return null
}

private fun assignScrollLane(
    freeAt: FloatArray,
    time: Float,
    textWidth: Float,
    speed: Float,
): Int? {
    // Time needed for this comment's tail to clear the right edge, plus a small gap.
    val occupy = textWidth / speed + 0.1f
    for (i in freeAt.indices) {
        if (freeAt[i] <= time) {
            freeAt[i] = time + occupy
            return i
        }
    }
    return null
}
