package dev.jdtech.jellyfin.settings.domain

/** 用户可调整的弹幕播放设置，由播放器与设置面板共用。 */
data class DanmuSettings(
    val enabled: Boolean = true,
    /** 全局统一的弹幕字号倍率，默认取最小值。 */
    val fontSizeScale: Float = MIN_FONT_SCALE,
    /** 滚动速度倍率，数值越大越快。 */
    val speedScale: Float = 1f,
    /** 叠加到每条弹幕时间戳上的秒数，用于让弹幕提前或延后出现。 */
    val timeOffsetSeconds: Float = 0f,
    /** 包含任意这些词的弹幕将被隐藏。 */
    val blockedWords: Set<String> = emptySet(),
    /** 弹幕不透明度，取值范围 0f..1f。 */
    val opacity: Float = 1f,
) {
    companion object {
        const val MIN_FONT_SCALE = 0.5f
        const val MAX_FONT_SCALE = 2.0f
        const val MIN_SPEED_SCALE = 0.5f
        const val MAX_SPEED_SCALE = 2.0f
        const val MIN_TIME_OFFSET = -30f
        const val MAX_TIME_OFFSET = 30f
        const val TIME_OFFSET_STEP = 0.5f
    }

    fun isBlocked(text: String): Boolean = blockedWords.any { word ->
        word.isNotBlank() && text.contains(word, ignoreCase = true)
    }
}
