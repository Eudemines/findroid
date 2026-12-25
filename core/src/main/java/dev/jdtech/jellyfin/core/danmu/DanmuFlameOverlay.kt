package dev.jdtech.jellyfin.core.danmu

import android.view.View
import android.view.ViewGroup
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import dev.jdtech.jellyfin.models.DanmuComment
import dev.jdtech.jellyfin.settings.domain.DanmuSettings
import master.flame.danmaku.danmaku.model.BaseDanmaku
import master.flame.danmaku.danmaku.model.DanmakuTimer
import master.flame.danmaku.danmaku.model.IDanmakus
import master.flame.danmaku.danmaku.model.android.DanmakuContext
import master.flame.danmaku.danmaku.model.android.Danmakus
import master.flame.danmaku.danmaku.parser.BaseDanmakuParser
import master.flame.danmaku.ui.widget.DanmakuView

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
    var danmakuView by remember(container) { mutableStateOf<DanmakuView?>(null) }

    // 创建原生 DanmakuView 并挂到播放器内容帧中，不参与 Compose 的指针事件分发
    DisposableEffect(container) {
        val parent = container
        if (parent == null) {
            danmakuView = null
            return@DisposableEffect onDispose {}
        }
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
                visibility = View.GONE
            }
        parent.addView(view)
        danmakuView = view
        onDispose {
            danmakuView = null
            parent.removeView(view)
            view.release()
        }
    }

    // 弹幕数据或设置变化时重建 DFM 绘制任务
    DisposableEffect(danmakuView, comments, settings) {
        val view = danmakuView
        if (view == null || !settings.enabled || comments.isEmpty()) {
            view?.visibility = View.GONE
            return@DisposableEffect onDispose {}
        }
        val danmakuContext =
            DanmakuContext.create().apply {
                setScrollSpeedFactor(settings.speedScale)
                setScaleTextSize(settings.fontSizeScale)
                setDanmakuTransparency(settings.opacity)
            }
        val parser = CommentDanmakuParser(comments, settings, danmakuContext)
        view.visibility = View.VISIBLE
        view.prepare(parser, danmakuContext)
        // 必须先 prepare 再设置偏移：prepare 之前 handler 为空，setOffsetTime 会被忽略
        view.setOffsetTime((settings.timeOffsetSeconds * 1000).toInt())
        view.show()
        // 关键：start 才会进入 DrawHandler 的 RESUME/UPDATE 绘制循环并启动缓存线程，
        // 仅调用 prepare + show 时 DFM 不会渲染任何弹幕
        view.start(0L)

        onDispose {
            view.hide()
            view.release()
            view.visibility = View.GONE
        }
    }

    // 每帧把播放器位置写入 DFM 的静态时间源，弹幕即跟随视频时间轴
    DisposableEffect(danmakuView, positionProvider) {
        val view = danmakuView ?: return@DisposableEffect onDispose {}
        val updater =
            object : Runnable {
                override fun run() {
                    DanmakuTimer.videoTime = positionProvider()
                    view.postDelayed(this, 16L)
                }
            }
        view.post(updater)
        onDispose { view.removeCallbacks(updater) }
    }
}

/** 把已解析的 [DanmuComment] 列表包装成 DFM 识别的数据源。 */
private class CommentDanmakuParser(
    private val comments: List<DanmuComment>,
    private val settings: DanmuSettings,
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
            // 与自研实现一致：忽略 XML 每条弹幕的字号，统一用 B 站标准字号作基准。
            item.textSize = 25f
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
