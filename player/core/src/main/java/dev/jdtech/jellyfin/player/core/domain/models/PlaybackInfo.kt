package dev.jdtech.jellyfin.player.core.domain.models

import android.os.Parcelable
import kotlinx.parcelize.Parcelize

/** 播放信息面板所需的信息，由播放列表管理器在媒体源确定后生成。 */
@Parcelize
data class PlaybackInfo(
    val sourceName: String,
    val container: String,
    val protocol: String,
    val fileSize: Long,
    val sourceBitrate: Long,
    val isTranscoding: Boolean,
    val videoCodec: String,
    val videoProfile: String,
    val videoResolution: String,
    val videoFrameRate: String,
    val videoBitrate: Long,
    val videoHdr: String,
    val audioCodec: String,
    val audioChannels: String,
    val audioSampleRate: String,
    val audioLanguage: String,
    val audioBitrate: Long,
    val subtitleLanguages: List<String>,
) : Parcelable
