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
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import dev.jdtech.jellyfin.models.DanmuComment
import kotlin.math.max
import kotlinx.coroutines.delay

private const val SCROLL_DURATION_SECONDS = 8f
private const val FIXED_DURATION_SECONDS = 4f
private const val SCROLL_LANES = 12
private const val FIXED_LANES = 4
private const val FRAME_INTERVAL_MS = 33L
private const val LANE_HEIGHT_DP = 42f

private data class PreparedDanmu(
    val comment: DanmuComment,
    val lane: Int,
    val textWidth: Float,
    val fontSize: Float,
    val duration: Float,
)

/**
 * Draws danmu comments on top of the video. The overlay is driven by [positionProvider] so it works
 * with both player backends (ExoPlayer and mpv) without knowing which one is in use.
 */
@Composable
fun DanmuOverlay(
    comments: List<DanmuComment>,
    positionProvider: () -> Long,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    opacity: Float = 1f,
) {
    if (!enabled || comments.isEmpty()) return

    val density = LocalDensity.current.density
    val referenceWidth = LocalConfiguration.current.screenWidthDp * density
    val textPaint = remember {
        Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = Typeface.DEFAULT_BOLD }
    }
    val outlinePaint = remember {
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            color = Color.BLACK
            strokeWidth = 3f
            typeface = Typeface.DEFAULT_BOLD
        }
    }

    val prepared =
        remember(comments, referenceWidth, density) {
            prepareComments(comments, textPaint, referenceWidth, density)
        }

    var positionMs by remember { mutableLongStateOf(0L) }
    val currentPositionProvider = rememberUpdatedState(positionProvider)
    LaunchedEffect(Unit) {
        while (true) {
            positionMs = currentPositionProvider.value()
            delay(FRAME_INTERVAL_MS)
        }
    }

    Canvas(modifier = modifier) {
        val width = size.width
        val height = size.height
        if (width <= 0f || height <= 0f) return@Canvas

        val time = positionMs / 1000f
        val speed = max(width, 1f) / SCROLL_DURATION_SECONDS
        val laneHeight = LANE_HEIGHT_DP * density
        val alpha = (opacity * 255f).toInt().coerceIn(0, 255)

        // Comments are sorted by time. Find the first one that has not appeared yet, then walk
        // backwards until the last one whose visibility window has ended.
        var low = 0
        var high = prepared.size
        while (low < high) {
            val mid = (low + high) ushr 1
            if (prepared[mid].comment.time <= time) low = mid + 1 else high = mid
        }

        for (index in low - 1 downTo 0) {
            val item = prepared[index]
            val elapsed = time - item.comment.time
            if (elapsed > item.duration) break

            val x =
                when (item.comment.mode) {
                    6 -> -item.textWidth + elapsed * speed
                    4,
                    5 -> (width - item.textWidth) / 2f
                    else -> width - elapsed * speed
                }
            val y =
                when (item.comment.mode) {
                    4 -> height - (item.lane + 1) * laneHeight
                    else -> (item.lane + 1) * laneHeight
                }
            if (y < item.fontSize || y > height) continue
            if (x > width || x + item.textWidth < 0f) continue

            textPaint.textSize = item.fontSize
            textPaint.color = item.comment.color.toInt()
            textPaint.alpha = alpha
            outlinePaint.textSize = item.fontSize
            outlinePaint.alpha = alpha

            drawIntoCanvas { canvas ->
                val nativeCanvas = canvas.nativeCanvas
                val text = item.comment.text
                nativeCanvas.drawText(text, x - 1.5f, y - 1.5f, outlinePaint)
                nativeCanvas.drawText(text, x + 1.5f, y - 1.5f, outlinePaint)
                nativeCanvas.drawText(text, x - 1.5f, y + 1.5f, outlinePaint)
                nativeCanvas.drawText(text, x + 1.5f, y + 1.5f, outlinePaint)
                nativeCanvas.drawText(text, x, y, textPaint)
            }
        }
    }
}

private fun prepareComments(
    comments: List<DanmuComment>,
    paint: Paint,
    referenceWidth: Float,
    density: Float,
): List<PreparedDanmu> {
    val scrollLanes = FloatArray(SCROLL_LANES)
    val topLanes = FloatArray(FIXED_LANES)
    val bottomLanes = FloatArray(FIXED_LANES)
    val speed = max(referenceWidth, 1f) / SCROLL_DURATION_SECONDS
    val prepared = ArrayList<PreparedDanmu>(comments.size)

    for (comment in comments.sortedBy { it.time }) {
        val fontSize = (comment.fontSize * density).coerceIn(14f, 72f)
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
        prepared.add(PreparedDanmu(comment, lane, textWidth, fontSize, duration))
    }
    return prepared
}

private fun assignLane(freeAt: FloatArray, time: Float, freeUntil: Float): Int {
    var lane = freeAt.indexOfFirst { it <= time }
    if (lane < 0) lane = freeAt.indices.minByOrNull { freeAt[it] } ?: 0
    freeAt[lane] = freeUntil
    return lane
}
