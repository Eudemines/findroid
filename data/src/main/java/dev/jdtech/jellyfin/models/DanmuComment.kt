package dev.jdtech.jellyfin.models

/**
 * A single danmu (bullet comment) entry decoded from a Bilibili-style XML file.
 *
 * @param time Appearance time in seconds from the start of the video.
 * @param mode Display mode: 1 scroll right-to-left, 4 bottom, 5 top, 6 scroll left-to-right.
 * @param fontSize Requested font size in the XML (used as a relative size).
 * @param color ARGB color.
 * @param text Comment text.
 */
data class DanmuComment(
    val time: Float,
    val mode: Int,
    val fontSize: Int,
    val color: Long,
    val text: String,
)
