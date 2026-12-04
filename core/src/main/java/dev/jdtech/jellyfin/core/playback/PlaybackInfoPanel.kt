package dev.jdtech.jellyfin.core.playback

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.jdtech.jellyfin.core.R
import dev.jdtech.jellyfin.player.core.domain.models.PlaybackInfo
import kotlinx.coroutines.delay

/** 播放信息面板所需的实时数据，每秒刷新一次。 */
private data class LiveSnapshot(
    val positionMs: Long,
    val durationMs: Long,
    val bitrate: Long,
    val buffered: Int,
    val backend: String,
)

/** 覆盖在视频上的半透明播放信息面板，打开 30 秒后自动关闭。 */
@Composable
fun PlaybackInfoPanel(
    info: PlaybackInfo,
    token: Int,
    positionProvider: () -> Long,
    durationProvider: () -> Long,
    bitrateProvider: () -> Long,
    bufferedProvider: () -> Int,
    backendProvider: () -> String,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    // 折叠状态只影响面板内容，30 秒自动关闭计时不受影响。
    var expanded by remember { mutableStateOf(true) }
    var snapshot by remember {
        mutableStateOf(
            LiveSnapshot(
                positionMs = positionProvider(),
                durationMs = durationProvider(),
                bitrate = bitrateProvider(),
                buffered = bufferedProvider(),
                backend = backendProvider(),
            ),
        )
    }

    // 每秒采样一次实时信息，进度和码率变化不会引起布局重算。
    LaunchedEffect(token) {
        while (true) {
            snapshot =
                LiveSnapshot(
                    positionMs = positionProvider(),
                    durationMs = durationProvider(),
                    bitrate = bitrateProvider(),
                    buffered = bufferedProvider(),
                    backend = backendProvider(),
                )
            delay(1000L)
        }
    }

    LaunchedEffect(token) {
        delay(30_000L)
        onDismiss()
    }

    val unknown = stringResource(R.string.playback_info_unknown)
    Box(modifier.fillMaxSize(), contentAlignment = Alignment.TopEnd) {
        Card(
            shape = RoundedCornerShape(12.dp),
            colors = CardDefaults.cardColors(containerColor = Color(0xCC0A0A0A)),
            modifier = Modifier.padding(16.dp).widthIn(max = 380.dp).clickable { onDismiss() },
        ) {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()).padding(16.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = stringResource(R.string.playback_info),
                            color = Color.White,
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Bold,
                        )
                        Text(
                            text = stringResource(R.string.playback_info_hint),
                            color = Color.White.copy(alpha = 0.55f),
                            fontSize = 11.sp,
                        )
                    }
                    IconButton(onClick = { expanded = !expanded }) {
                        Icon(
                            painter =
                                painterResource(
                                    id =
                                        if (expanded) {
                                            R.drawable.ic_chevron_up
                                        } else {
                                            R.drawable.ic_chevron_down
                                        },
                                ),
                            contentDescription =
                                stringResource(
                                    if (expanded) {
                                        R.string.playback_info_collapse
                                    } else {
                                        R.string.playback_info_expand
                                    },
                                ),
                            tint = Color.White,
                        )
                    }
                }
                Spacer(Modifier.height(10.dp))

                if (expanded) {
                    SectionTitle(stringResource(R.string.playback_info_play_method))
                    InfoRow(
                        stringResource(R.string.playback_info_play_method),
                        if (info.isTranscoding) {
                            stringResource(R.string.playback_info_transcode)
                        } else {
                            stringResource(R.string.playback_info_direct)
                        },
                        unknown,
                    )
                    InfoRow(
                        stringResource(R.string.playback_info_backend),
                        snapshot.backend,
                        unknown,
                    )
                    InfoRow(
                        stringResource(R.string.playback_info_current_bitrate),
                        formatBitrate(snapshot.bitrate, unknown),
                        unknown,
                    )
                    InfoRow(
                        stringResource(R.string.playback_info_buffer),
                        "${snapshot.buffered}%",
                        unknown,
                    )
                    InfoRow(
                        stringResource(R.string.playback_info_progress),
                        "${formatDuration(snapshot.positionMs)} / ${formatDuration(snapshot.durationMs)}",
                        unknown,
                    )

                    SectionTitle(stringResource(R.string.playback_info_source))
                    InfoRow(stringResource(R.string.playback_info_source), info.sourceName, unknown)
                    InfoRow(stringResource(R.string.playback_info_protocol), info.protocol, unknown)
                    InfoRow(
                        stringResource(R.string.playback_info_container),
                        info.container,
                        unknown,
                    )
                    InfoRow(
                        stringResource(R.string.playback_info_size),
                        formatSize(info.fileSize, unknown),
                        unknown,
                    )
                    InfoRow(
                        stringResource(R.string.playback_info_source_bitrate),
                        formatBitrate(info.sourceBitrate, unknown),
                        unknown,
                    )

                    SectionTitle(stringResource(R.string.playback_info_video))
                    InfoRow(
                        stringResource(R.string.playback_info_codec),
                        listOf(info.videoCodec, info.videoProfile)
                            .filter { it.isNotBlank() }
                            .joinToString(" "),
                        unknown,
                    )
                    InfoRow(
                        stringResource(R.string.playback_info_resolution),
                        info.videoResolution,
                        unknown,
                    )
                    InfoRow(
                        stringResource(R.string.playback_info_frame_rate),
                        if (info.videoFrameRate.isBlank()) "" else "${info.videoFrameRate} fps",
                        unknown,
                    )
                    InfoRow(stringResource(R.string.playback_info_hdr), info.videoHdr, unknown)
                    InfoRow(
                        stringResource(R.string.playback_info_source_bitrate),
                        formatBitrate(info.videoBitrate, unknown),
                        unknown,
                    )

                    SectionTitle(stringResource(R.string.playback_info_audio))
                    InfoRow(stringResource(R.string.playback_info_codec), info.audioCodec, unknown)
                    InfoRow(
                        stringResource(R.string.playback_info_channels),
                        info.audioChannels,
                        unknown,
                    )
                    InfoRow(
                        stringResource(R.string.playback_info_sample_rate),
                        info.audioSampleRate,
                        unknown,
                    )
                    InfoRow(
                        stringResource(R.string.playback_info_language),
                        info.audioLanguage,
                        unknown,
                    )
                    InfoRow(
                        stringResource(R.string.playback_info_source_bitrate),
                        formatBitrate(info.audioBitrate, unknown),
                        unknown,
                    )

                    SectionTitle(stringResource(R.string.playback_info_subtitle))
                    InfoRow(
                        stringResource(R.string.playback_info_language),
                        info.subtitleLanguages.joinToString(", "),
                        unknown,
                    )
                } else {
                    // 折叠后保留最常用的三项，方便不遮挡画面时继续观察播放状态。
                    InfoRow(
                        stringResource(R.string.playback_info_play_method),
                        if (info.isTranscoding) {
                            stringResource(R.string.playback_info_transcode)
                        } else {
                            stringResource(R.string.playback_info_direct)
                        },
                        unknown,
                    )
                    InfoRow(
                        stringResource(R.string.playback_info_current_bitrate),
                        formatBitrate(snapshot.bitrate, unknown),
                        unknown,
                    )
                    InfoRow(
                        stringResource(R.string.playback_info_progress),
                        "${formatDuration(snapshot.positionMs)} / ${formatDuration(snapshot.durationMs)}",
                        unknown,
                    )
                }
            }
        }
    }
}

@Composable
private fun SectionTitle(text: String) {
    Text(
        text = text,
        color = Color(0xFF81D4FA),
        fontSize = 12.sp,
        fontWeight = FontWeight.SemiBold,
        modifier = Modifier.padding(top = 6.dp, bottom = 2.dp),
    )
}

@Composable
private fun InfoRow(label: String, value: String, unknown: String) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp),
        horizontalArrangement = Arrangement.Start,
        verticalAlignment = Alignment.Top,
    ) {
        Text(
            text = label,
            color = Color.White.copy(alpha = 0.6f),
            fontSize = 12.sp,
            modifier = Modifier.width(88.dp),
        )
        Text(
            text = value.ifBlank { unknown },
            color = Color.White,
            fontSize = 12.sp,
        )
    }
}

private fun formatBitrate(bitsPerSecond: Long, unknown: String): String =
    when {
        bitsPerSecond >= 1_000_000L -> "%.2f Mbps".format(bitsPerSecond / 1_000_000f)
        bitsPerSecond >= 1_000L -> "%.0f kbps".format(bitsPerSecond / 1_000f)
        else -> unknown
    }

private fun formatSize(bytes: Long, unknown: String): String =
    when {
        bytes >= 1_073_741_824L -> "%.2f GB".format(bytes / 1_073_741_824f)
        bytes >= 1_048_576L -> "%.1f MB".format(bytes / 1_048_576f)
        bytes >= 1_024L -> "%.0f KB".format(bytes / 1_024f)
        else -> unknown
    }

private fun formatDuration(milliseconds: Long): String {
    if (milliseconds <= 0L) return "00:00"
    val totalSeconds = milliseconds / 1000L
    val hours = totalSeconds / 3600L
    val minutes = (totalSeconds % 3600L) / 60L
    val seconds = totalSeconds % 60L
    return if (hours > 0L) {
        "%02d:%02d:%02d".format(hours, minutes, seconds)
    } else {
        "%02d:%02d".format(minutes, seconds)
    }
}
