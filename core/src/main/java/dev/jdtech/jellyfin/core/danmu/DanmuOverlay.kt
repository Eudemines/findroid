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
/** B 站标准字号，作为全局统一字号的基准。 */
private const val BASE_FONT_SIZE = 25f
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
    /** 所有弹幕中最长的可见时长，用于安全终止倒序遍历。 */
    val maxDuration: Float,
)

/**
 * 在视频上方绘制弹幕。叠加层由 [positionProvider] 驱动，因此无需关心底层用的是 ExoPlayer 还是 mpv。
 *
 * 布局参考 B 站：顶部/底部固定弹幕与滚动弹幕各占独立屏幕区域，轨道被占用期间不会复用。 当所有轨道都忙时直接丢弃该条弹幕，而不是叠到其他弹幕上，这样密集段落仍能保持可读， 不会糊成一团。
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

    // 屏蔽词过滤、轨道分配和文本测量只在设置变化时执行一次，绝不放进逐帧循环。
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

        // 负值偏移让弹幕延后出现，正值偏移让弹幕提前出现。
        val time = positionMs / 1000f + settings.timeOffsetSeconds
        val speed = max(width, 1f) / (SCROLL_DURATION_SECONDS / settings.speedScale)
        val laneHeight = layout.laneHeight
        val alpha = (settings.opacity * 255f).toInt().coerceIn(0, 255)
        val scaleX = width / referenceWidth

        // items 按时间排序。先找到第一条尚未出现的弹幕，再向前倒序遍历。
        // 终止条件必须用全局最长可见时长：不同弹幕时长不同（滚动约 8 秒、固定 4 秒），
        // 若用当前弹幕的时长提前 break，会把更早出现但仍未走完的滚动弹幕一起丢掉。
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
                if (elapsed > layout.maxDuration) break
                if (elapsed > item.duration) continue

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
    // 固定在顶部的弹幕只占最上方少量行，滚动弹幕从靠近顶部处开始铺开，
    // 底部固定弹幕留在最下方，让整体视觉重心靠上。
    val topFixedLanes = (totalLanes * 0.1f).toInt().coerceIn(2, 4)
    val bottomFixedLanes = (totalLanes * 0.15f).toInt().coerceIn(2, 4)
    val scrollLaneCount = (totalLanes - topFixedLanes - bottomFixedLanes).coerceAtLeast(4)

    val scrollLanes = FloatArray(scrollLaneCount)
    val topLanes = FloatArray(topFixedLanes)
    val bottomLanes = FloatArray(bottomFixedLanes)
    val speed = max(referenceWidth, 1f) / (SCROLL_DURATION_SECONDS / settings.speedScale)
    val prepared = ArrayList<PreparedDanmu>(comments.size)

    for (comment in comments.sortedBy { it.time }) {
        if (settings.isBlocked(comment.text)) continue

        // 字号由播放器的全局设置统一决定，不再跟随每条弹幕在 XML 中声明的字号。
        val fontSize = (BASE_FONT_SIZE * density * settings.fontSizeScale).coerceIn(10f, 96f)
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
                // 所有滚动弹幕速度相同，因此轨道只需等到上一条弹幕的尾部进入屏幕即可复用。
                // 旧实现要等整条弹幕完全离屏，浪费了大量轨道容量。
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
    val sorted = prepared.sortedBy { it.time }
    return DanmuLayout(
        sorted,
        topFixedLanes,
        laneHeight,
        sorted.maxOfOrNull { it.duration } ?: FIXED_DURATION_SECONDS,
    )
}

/** 所有轨道都忙时返回 null，此时丢弃该弹幕而不是让它重叠。 */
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
    // 本条弹幕尾部完全进入右边缘所需的时间，再加一点安全间隔。
    val occupy = textWidth / speed + 0.1f
    for (i in freeAt.indices) {
        if (freeAt[i] <= time) {
            freeAt[i] = time + occupy
            return i
        }
    }
    return null
}
