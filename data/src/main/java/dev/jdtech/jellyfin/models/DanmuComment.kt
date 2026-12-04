package dev.jdtech.jellyfin.models

/**
 * 从 B 站风格 XML 文件中解析出的一条弹幕。
 *
 * @param time 出现时间，单位为从视频开头起的秒数。
 * @param mode 显示模式：1 右向左滚动、4 底部固定、5 顶部固定、6 左向右滚动。
 * @param fontSize XML 中声明的字号（作为相对大小使用）。
 * @param color ARGB 颜色。
 * @param text 弹幕文本。
 */
data class DanmuComment(
    val time: Float,
    val mode: Int,
    val fontSize: Int,
    val color: Long,
    val text: String,
)
