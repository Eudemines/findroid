package dev.jdtech.jellyfin.settings.domain

/** User adjustable danmu playback settings, shared by the player and the settings dialog. */
data class DanmuSettings(
    val enabled: Boolean = true,
    /** Multiplier applied to the font size declared in the XML. */
    val fontSizeScale: Float = 1f,
    /** Multiplier applied to the scrolling speed; larger means faster. */
    val speedScale: Float = 1f,
    /** Seconds added to every comment timestamp to make danmu appear earlier or later. */
    val timeOffsetSeconds: Float = 0f,
    /** Comments containing any of these words are hidden. */
    val blockedWords: Set<String> = emptySet(),
    /** Danmu opacity in 0f..1f. */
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
