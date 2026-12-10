package dev.jdtech.jellyfin.core.danmu

import android.view.ViewGroup
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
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
 */
@Composable
fun DanmuFlameOverlay(
    comments: List<DanmuComment>,
    positionProvider: () -> Long,
    settings: DanmuSettings,
    modifier: Modifier = Modifier,
) {
    if (!settings.enabled || comments.isEmpty()) return

    val context = LocalContext.current
    val danmakuView =
        remember(context) {
            DanmakuView(context).apply {
                layoutParams =
                    ViewGroup.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.MATCH_PARENT,
                    )
                // 关闭 DFM 自带点击交互，避免吞掉播放器的手势
                isClickable = false
                isFocusable = false
            }
        }

    AndroidView(
        factory = { danmakuView },
        modifier = modifier,
        update = { view -> applySettings(view, settings) },
    )

    DisposableEffect(comments, settings) {
        val danmakuContext = DanmakuContext.create()
        applyContextSettings(danmakuContext, settings)
        val parser = CommentDanmakuParser(comments, settings, danmakuContext)
        danmakuView.prepare(parser, danmakuContext)
        danmakuView.show()

        onDispose {
            danmakuView.hide()
            danmakuView.release()
        }
    }

    // 每帧把播放器位置写入 DFM 的静态时间源，弹幕即跟随视频时间轴。
    DisposableEffect(positionProvider) {
        val updater =
            object : Runnable {
                override fun run() {
                    DanmakuTimer.videoTime = positionProvider()
                    danmakuView.postDelayed(this, 16L)
                }
            }
        danmakuView.post(updater)
        onDispose { danmakuView.removeCallbacks(updater) }
    }
}

/** 把现有设置映射到 DFM 的显示参数。 */
private fun applySettings(view: DanmakuView, settings: DanmuSettings) {
    view.setOffsetTime((settings.timeOffsetSeconds * 1000).toInt())
}

private fun applyContextSettings(context: DanmakuContext, settings: DanmuSettings) {
    context.setScrollSpeedFactor(settings.speedScale)
    context.setScaleTextSize(settings.fontSizeScale)
    context.setDanmakuTransparency(settings.opacity)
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
