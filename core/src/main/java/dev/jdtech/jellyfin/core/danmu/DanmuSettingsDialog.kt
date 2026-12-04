package dev.jdtech.jellyfin.core.danmu

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import dev.jdtech.jellyfin.core.R
import dev.jdtech.jellyfin.settings.domain.DanmuSettings
import kotlin.math.roundToInt

/** Bilibili-style danmu settings panel used by both the phone and TV player. */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun DanmuSettingsDialog(
    settings: DanmuSettings,
    onSettingsChange: (DanmuSettings) -> Unit,
    onDismiss: () -> Unit,
) {
    var newWord by remember { mutableStateOf("") }

    Dialog(onDismissRequest = onDismiss) {
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = MaterialTheme.colorScheme.surface,
            modifier = Modifier.fillMaxWidth().padding(16.dp),
        ) {
            Column(
                modifier = Modifier.padding(20.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(
                    text = stringResource(R.string.danmu_settings),
                    style = MaterialTheme.typography.headlineSmall,
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(stringResource(R.string.danmu_enable))
                    Switch(
                        checked = settings.enabled,
                        onCheckedChange = { onSettingsChange(settings.copy(enabled = it)) },
                    )
                }

                SettingSlider(
                    label = stringResource(R.string.danmu_font_size),
                    valueLabel = "${(settings.fontSizeScale * 100).roundToInt()}%",
                    value = settings.fontSizeScale,
                    range = DanmuSettings.MIN_FONT_SCALE..DanmuSettings.MAX_FONT_SCALE,
                    steps = 30,
                    onChange = { onSettingsChange(settings.copy(fontSizeScale = it)) },
                )

                SettingSlider(
                    label = stringResource(R.string.danmu_speed),
                    valueLabel = "${(settings.speedScale * 100).roundToInt()}%",
                    value = settings.speedScale,
                    range = DanmuSettings.MIN_SPEED_SCALE..DanmuSettings.MAX_SPEED_SCALE,
                    steps = 30,
                    onChange = { onSettingsChange(settings.copy(speedScale = it)) },
                )

                SettingSlider(
                    label = stringResource(R.string.danmu_opacity),
                    valueLabel = "${(settings.opacity * 100).roundToInt()}%",
                    value = settings.opacity,
                    range = 0.2f..1f,
                    steps = 16,
                    onChange = { onSettingsChange(settings.copy(opacity = it)) },
                )

                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(stringResource(R.string.danmu_time_offset))
                        Text("${formatOffset(settings.timeOffsetSeconds)}s")
                    }
                    Text(
                        text = stringResource(R.string.danmu_time_offset_hint),
                        style = MaterialTheme.typography.bodySmall,
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Button(
                            modifier = Modifier.weight(1f),
                            onClick = {
                                onSettingsChange(
                                    settings.copy(
                                        timeOffsetSeconds =
                                            (settings.timeOffsetSeconds -
                                                    DanmuSettings.TIME_OFFSET_STEP)
                                                .coerceAtLeast(DanmuSettings.MIN_TIME_OFFSET),
                                    ),
                                )
                            },
                        ) {
                            Text("-0.5s")
                        }
                        Button(
                            modifier = Modifier.weight(1f),
                            onClick = {
                                onSettingsChange(
                                    settings.copy(
                                        timeOffsetSeconds =
                                            (settings.timeOffsetSeconds +
                                                    DanmuSettings.TIME_OFFSET_STEP)
                                                .coerceAtMost(DanmuSettings.MAX_TIME_OFFSET),
                                    ),
                                )
                            },
                        ) {
                            Text("+0.5s")
                        }
                    }
                }

                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(stringResource(R.string.danmu_blocked_words))
                    if (settings.blockedWords.isEmpty()) {
                        Text(
                            text = stringResource(R.string.danmu_no_blocked_words),
                            style = MaterialTheme.typography.bodySmall,
                        )
                    } else {
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            settings.blockedWords.forEach { word ->
                                Button(
                                    onClick = {
                                        onSettingsChange(
                                            settings.copy(
                                                blockedWords = settings.blockedWords - word,
                                            ),
                                        )
                                    },
                                ) {
                                    Text("$word ×")
                                }
                            }
                        }
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        OutlinedTextField(
                            value = newWord,
                            onValueChange = { newWord = it },
                            label = {
                                Text(stringResource(R.string.danmu_blocked_word_placeholder))
                            },
                            singleLine = true,
                            modifier = Modifier.weight(1f),
                        )
                        IconButton(
                            onClick = {
                                if (newWord.isNotBlank()) {
                                    onSettingsChange(
                                        settings.copy(
                                            blockedWords = settings.blockedWords + newWord.trim(),
                                        ),
                                    )
                                    newWord = ""
                                }
                            },
                        ) {
                            Text("+")
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Button(
                        modifier = Modifier.weight(1f),
                        onClick = { onSettingsChange(DanmuSettings()) },
                    ) {
                        Text(stringResource(R.string.danmu_reset))
                    }
                    Button(
                        modifier = Modifier.weight(1f),
                        onClick = onDismiss,
                    ) {
                        Text(stringResource(R.string.danmu_done))
                    }
                }
            }
        }
    }
}

@Composable
private fun SettingSlider(
    label: String,
    valueLabel: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    steps: Int,
    onChange: (Float) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(label)
            Text(valueLabel)
        }
        Slider(
            value = value,
            onValueChange = { onChange((it * 20f).roundToInt() / 20f) },
            valueRange = range,
            steps = steps,
        )
    }
}

private fun formatOffset(seconds: Float): String {
    val rounded = (seconds * 10f).roundToInt() / 10f
    return if (rounded >= 0f) "+$rounded" else "$rounded"
}
