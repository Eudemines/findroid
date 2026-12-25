package dev.jdtech.jellyfin.core.danmu

import android.view.View
import android.view.ViewGroup
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.platform.LocalDensity
import dev.jdtech.jellyfin.models.DanmuComment
import dev.jdtech.jellyfin.settings.domain.DanmuSettings
import master.flame.danmaku.controller.DrawHandler
import master.flame.danmaku.danmaku.model.BaseDanmaku
import master.flame.danmaku.danmaku.model.DanmakuTimer
import master.flame.danmaku.danmaku.model.IDanmakus
import master.flame.danmaku.danmaku.model.android.DanmakuContext
import master.flame.danmaku.danmaku.model.android.Danmakus
import master.flame.danmaku.danmaku.parser.BaseDanmakuParser
import master.flame.danmaku.ui.widget.DanmakuView

/** 与自研渲染层保持一致的基准字号（sp 概念，按屏幕密度换算为 px）。 */
private const val BASE_FONT_SIZE = 25f

/**
 * 用 DanmakuFlameMaster 渲染弹幕的 PoC 叠加层。
 *
 * 与自研 DanmuOverlay 的区别：渲染交给成熟的 DFM 引擎，数据层（XML 获取/解析）与设置面板保持不变。 时间同步使用 fork 提供的
 * [DanmakuTimer.videoTime]，由调用方每帧写入播放器位置。
 *
 * 注意：[DanmakuView] 必须作为原生 View 直接挂到 ExoPlayer 的内容帧（视频之上、控制栏之下）。 若通过 Compose 的 AndroidView
 * 承载，AndroidView 会注入 pointerInteropFilter，使上层 ComposeView 吞掉所有触摸事件，导致 ExoPlayer 的上下控制栏与播放手势无法唤出。
 */
@Composable
fun DanmuFlameOverlay(
    container: ViewGroup?,
    comments: List<DanmuComment>,
    positionProvider: () -> Long,
    settings: DanmuSettings,
) {
    val density = LocalDensity.current.density
    val currentPositionProvider by rememberUpdatedState(positionProvider)

    // 数据或设置变化时创建全新的 DanmakuView：
    // DFM 的 DanmakuView 在 hide()/release() 后内部 mDanmakuVisible、quitFlag 等状态不能安全复用，
    // 复用旧实例再 prepare 会导致 SHOW_DANMAKUS 消息被 start() 清掉，弹幕永久不显示。
    DisposableEffect(container, comments, settings, density) {
        val parent = container
        if (parent == null || !settings.enabled || comments.isEmpty()) {
            return@DisposableEffect onDispose {}
        }
        val fontSize = (BASE_FONT_SIZE * density * settings.fontSizeScale).coerceIn(12f, 144f)
        // 按可视高度和当前字号动态计算行数上限：字号调大时行数自动减少，避免叠字
        val viewportHeight =
            parent.height.takeIf { it > 0 } ?: parent.resources.displayMetrics.heightPixels
        val totalLines = (viewportHeight / (fontSize * 1.2f)).toInt().coerceAtLeast(6)
        val fixedLines = 3
        val scrollLines = ((totalLines - fixedLines * 2) * 0.72f).toInt().coerceIn(6, 16)
        val danmakuContext =
            DanmakuContext.create().apply {
                setScrollSpeedFactor(settings.speedScale)
                setDanmakuTransparency(settings.opacity)
                // DFM 默认允许重叠，必须显式开启防重叠，否则同轨道弹幕会相互追尾叠字
                preventOverlapping(
                    mapOf(
                        BaseDanmaku.TYPE_SCROLL_RL to true,
                        BaseDanmaku.TYPE_SCROLL_LR to true,
                        BaseDanmaku.TYPE_FIX_TOP to true,
                        BaseDanmaku.TYPE_FIX_BOTTOM to true,
                    ),
                )
                setMaximumLines(
                    mapOf(
                        BaseDanmaku.TYPE_SCROLL_RL to scrollLines,
                        BaseDanmaku.TYPE_SCROLL_LR to scrollLines,
                        BaseDanmaku.TYPE_FIX_TOP to fixedLines,
                        BaseDanmaku.TYPE_FIX_BOTTOM to fixedLines,
                    ),
                )
                // 0 = 关闭同屏数量限流。DFM 的 QuantityDanmakuFilter 不只限制条数，
                // 还会在密集段按时间间隔强行丢弃滚动弹幕，导致观感过稀；
                // 密度改由行数上限 + 防重叠过滤器控制。
                setMaximumVisibleSizeInScreen(0)
                setDuplicateMergingEnabled(true)
                setDanmakuMargin(0)
            }
        val parser = CommentDanmakuParser(comments, settings, density, danmakuContext)
        val view =
            DanmakuView(parent.context).apply {
                layoutParams =
                    ViewGroup.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.MATCH_PARENT,
                    )
                // 不拦截触摸，让 ExoPlayer 控制栏与手势照常工作
                isClickable = false
                isFocusable = false
                visibility = View.VISIBLE
                // 等 DFM 的 PREPARE 完成（drawTask 与 mReady 就绪）后再启动绘制循环，
                // 避免 start() 中的 removeCallbacksAndMessages(null) 清掉尚未处理的 PREPARE 消息
                setCallback(
                    object : DrawHandler.Callback {
                        override fun prepared() {
                            post { start(0L) }
                        }

                        override fun updateTimer(timer: DanmakuTimer) = Unit

                        override fun danmakuShown(danmaku: BaseDanmaku) = Unit

                        override fun drawingFinished() = Unit
                    },
                )
            }
        parent.addView(view)
        view.prepare(parser, danmakuContext)
        // 必须先 prepare 再设置偏移：prepare 之前 handler 为空，setOffsetTime 会被忽略
        view.setOffsetTime((settings.timeOffsetSeconds * 1000).toInt())
        view.show()

        // 每帧把播放器位置写入 DFM 的静态时间源，弹幕即跟随视频时间轴
        val updater =
            object : Runnable {
                override fun run() {
                    DanmakuTimer.videoTime = currentPositionProvider()
                    view.postDelayed(this, 16L)
                }
            }
        view.post(updater)

        onDispose {
            view.removeCallbacks(updater)
            parent.removeView(view)
            view.release()
        }
    }
}

/** 把已解析的 [DanmuComment] 列表包装成 DFM 识别的数据源。 */
private class CommentDanmakuParser(
    private val comments: List<DanmuComment>,
    private val settings: DanmuSettings,
    private val density: Float,
    context: DanmakuContext,
) : BaseDanmakuParser() {
    init {
        // setDisplayer 内部会访问 mContext.mDanmakuFactory，必须先设置 config。
        setConfig(context)
        setDisplayer(context.getDisplayer())
        setTimer(DanmakuTimer())
    }

    override fun parse(): IDanmakus {
        val result = Danmakus()
        // 复用 DFM context 内部的 factory，其构造器是 protected，无法自行 new。
        val factory = mContext.mDanmakuFactory
        // 与自研实现一致：忽略 XML 每条弹幕的字号，使用统一基准字号乘以用户倍率。
        // DFM 的 textSize 是像素值，必须乘屏幕密度，否则默认 0.5 倍时只有约 12px，几乎看不见。
        val fontSize = (BASE_FONT_SIZE * density * settings.fontSizeScale).coerceIn(12f, 144f)
        for (comment in comments) {
            // 与自研渲染层保持一致：屏蔽词在构建 DFM 数据时过滤，不占用绘制时间。
            if (settings.isBlocked(comment.text)) continue
            val type =
                when (comment.mode) {
                    4 -> BaseDanmaku.TYPE_FIX_BOTTOM
                    5 -> BaseDanmaku.TYPE_FIX_TOP
                    6 -> BaseDanmaku.TYPE_SCROLL_LR
                    else -> BaseDanmaku.TYPE_SCROLL_RL
                }
            val item = factory.createDanmaku(type, mContext) ?: continue
            item.time = (comment.time * 1000).toLong()
            item.textSize = fontSize
            item.textColor = comment.color.toInt()
            item.textShadowColor =
                if (comment.color.toInt() == android.graphics.Color.BLACK) {
                    android.graphics.Color.WHITE
                } else {
                    android.graphics.Color.BLACK
                }
            item.text = comment.text
            item.setTimer(timer)
            item.flags = mContext.mGlobalFlagValues
            result.addItem(item)
        }
        return result
    }
}
