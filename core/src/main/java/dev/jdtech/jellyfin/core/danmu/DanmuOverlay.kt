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
private const val SCROLL_LANES = 12
private const val FIXED_LANES = 4
private const val LANE_HEIGHT_DP = 42f

private data class PreparedDanmu(
    val text: String,
    val color: Int,
    val time: Float,
    val mode: Int,
    val lane: Int,
    val textWidth: Float,
    val fontSize: Float,
    val duration: Float,
)

/**
 * Draws danmu comments on top of the video. The overlay is driven by [positionProvider] so it works
 * with both player backends (ExoPlayer and mpv) without knowing which one is in use.
 *
 * Rendering is synchronized with the display refresh via [withFrameNanos] instead of a fixed timer,
 * which removes visible stutter when the player reports a coarse position.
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
    val referenceWidth = LocalConfiguration.current.screenWidthDp * density
    val paint = remember {
        Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = Typeface.DEFAULT_BOLD }
    }

    // Blocked words and layout are applied once per settings change, not per frame.
    val prepared =
        remember(comments, settings, referenceWidth, density) {
            prepareComments(comments, settings, paint, referenceWidth, density)
        }
    if (prepared.isEmpty()) return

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
        val laneHeight = LANE_HEIGHT_DP * density
        val alpha = (settings.opacity * 255f).toInt().coerceIn(0, 255)

        // prepared is sorted by time. Find the first comment that has not appeared yet, then walk
        // backwards until the last one whose visibility window has ended. Only visible comments
        // are drawn, and two drawText calls per comment are enough (stroke + fill).
        var low = 0
        var high = prepared.size
        while (low < high) {
            val mid = (low + high) ushr 1
            if (prepared[mid].time <= time) low = mid + 1 else high = mid
        }

        paint.alpha = alpha
        drawIntoCanvas { canvas ->
            val nativeCanvas = canvas.nativeCanvas
            for (index in low - 1 downTo 0) {
                val item = prepared[index]
                val elapsed = time - item.time
                if (elapsed > item.duration) break

                val x =
                    when (item.mode) {
                        6 -> -item.textWidth + elapsed * speed
                        4,
                        5 -> (width - item.textWidth) / 2f
                        else -> width - elapsed * speed
                    }
                val y =
                    when (item.mode) {
                        4 -> height - (item.lane + 1) * laneHeight
                        else -> (item.lane + 1) * laneHeight
                    }
                if (y < item.fontSize || y > height) continue
                if (x > width || x + item.textWidth < 0f) continue

                paint.textSize = item.fontSize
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
    density: Float,
): List<PreparedDanmu> {
    val scrollLanes = FloatArray(SCROLL_LANES)
    val topLanes = FloatArray(FIXED_LANES)
    val bottomLanes = FloatArray(FIXED_LANES)
    val speed = max(referenceWidth, 1f) / (SCROLL_DURATION_SECONDS / settings.speedScale)
    val prepared = ArrayList<PreparedDanmu>(comments.size)

    for (comment in comments.sortedBy { it.time }) {
        if (settings.isBlocked(comment.text)) continue

        val fontSize = (comment.fontSize * density * settings.fontSizeScale).coerceIn(10f, 96f)
        paint.textSize = fontSize
        val textWidth = paint.measureText(comment.text).coerceAtLeast(1f)
        val duration =
            when (comment.mode) {
                4,
                5 -> FIXED_DURATION_SECONDS
                else -> (referenceWidth + textWidth) / speed
            }
        val freeUntil = comment.time + duration + 0.2f
        val lane =
            when (comment.mode) {
                4 -> assignLane(bottomLanes, comment.time, freeUntil)
                5 -> assignLane(topLanes, comment.time, freeUntil)
                else -> assignLane(scrollLanes, comment.time, freeUntil)
            }
        prepared.add(
            PreparedDanmu(
                text = comment.text,
                color = comment.color.toInt(),
                time = comment.time,
                mode = comment.mode,
                lane = lane,
                textWidth = textWidth,
                fontSize = fontSize,
                duration = duration,
            ),
        )
    }
    return prepared
}

private fun assignLane(freeAt: FloatArray, time: Float, freeUntil: Float): Int {
    var lane = freeAt.indexOfFirst { it <= time }
    if (lane < 0) lane = freeAt.indices.minByOrNull { freeAt[it] } ?: 0
    freeAt[lane] = freeUntil
    return lane
}
