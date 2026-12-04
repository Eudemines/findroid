package dev.jdtech.jellyfin.core.danmu

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import dev.jdtech.jellyfin.core.R
import dev.jdtech.jellyfin.core.presentation.theme.Spacings
import dev.jdtech.jellyfin.settings.domain.DanmuSettings
import kotlin.math.roundToInt

/** 参考 B 站风格的弹幕设置面板，手机端和 TV 端共用。 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun DanmuSettingsDialog(
    settings: DanmuSettings,
    onSettingsChange: (DanmuSettings) -> Unit,
    onDismiss: () -> Unit,
) {
    var newWord by remember { mutableStateOf("") }

    Dialog(onDismissRequest = onDismiss) {
        Card(
            modifier = Modifier.fillMaxWidth().heightIn(max = 540.dp),
            shape = MaterialTheme.shapes.extraLarge,
            colors =
                CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                ),
        ) {
            Column {
                Spacer(modifier = Modifier.height(Spacings.default))
                Text(
                    text = stringResource(R.string.danmu_settings),
                    modifier = Modifier.fillMaxWidth().padding(horizontal = Spacings.default),
                    style = MaterialTheme.typography.headlineSmall,
                )
                Spacer(modifier = Modifier.height(Spacings.medium))
                Column(
                    modifier =
                        Modifier.padding(horizontal = Spacings.default)
                            .verticalScroll(rememberScrollState()),
                ) {
                    SettingRow(title = stringResource(R.string.danmu_enable)) {
                        Switch(
                            checked = settings.enabled,
                            onCheckedChange = { onSettingsChange(settings.copy(enabled = it)) },
                        )
                    }
                    HorizontalDivider()

                    SettingSlider(
                        label = stringResource(R.string.danmu_font_size),
                        valueLabel = "${(settings.fontSizeScale * 100).roundToInt()}%",
                        value = settings.fontSizeScale,
                        range = DanmuSettings.MIN_FONT_SCALE..DanmuSettings.MAX_FONT_SCALE,
                        steps = 30,
                        onChange = { onSettingsChange(settings.copy(fontSizeScale = it)) },
                    )
                    HorizontalDivider()

                    SettingSlider(
                        label = stringResource(R.string.danmu_speed),
                        valueLabel = "${(settings.speedScale * 100).roundToInt()}%",
                        value = settings.speedScale,
                        range = DanmuSettings.MIN_SPEED_SCALE..DanmuSettings.MAX_SPEED_SCALE,
                        steps = 30,
                        onChange = { onSettingsChange(settings.copy(speedScale = it)) },
                    )
                    HorizontalDivider()

                    SettingSlider(
                        label = stringResource(R.string.danmu_opacity),
                        valueLabel = "${(settings.opacity * 100).roundToInt()}%",
                        value = settings.opacity,
                        range = 0.2f..1f,
                        steps = 16,
                        onChange = { onSettingsChange(settings.copy(opacity = it)) },
                    )
                    HorizontalDivider()

                    Column(modifier = Modifier.padding(vertical = Spacings.small)) {
                        Text(
                            text = stringResource(R.string.danmu_time_offset),
                            style = MaterialTheme.typography.titleMedium,
                        )
                        Text(
                            text = stringResource(R.string.danmu_time_offset_hint),
                            style = MaterialTheme.typography.bodyMedium,
                        )
                        Text(
                            text = "${formatOffset(settings.timeOffsetSeconds)}s",
                            style = MaterialTheme.typography.bodyMedium,
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(Spacings.small),
                        ) {
                            TextButton(
                                modifier = Modifier.weight(1f),
                                onClick = {
                                    onSettingsChange(
                                        settings.copy(
                                            timeOffsetSeconds =
                                                (settings.timeOffsetSeconds -
                                                        DanmuSettings.TIME_OFFSET_STEP)
                                                    .coerceAtLeast(
                                                        DanmuSettings.MIN_TIME_OFFSET,
                                                    ),
                                        ),
                                    )
                                },
                            ) {
                                Text("-0.5s")
                            }
                            TextButton(
                                modifier = Modifier.weight(1f),
                                onClick = {
                                    onSettingsChange(
                                        settings.copy(
                                            timeOffsetSeconds =
                                                (settings.timeOffsetSeconds +
                                                        DanmuSettings.TIME_OFFSET_STEP)
                                                    .coerceAtMost(
                                                        DanmuSettings.MAX_TIME_OFFSET,
                                                    ),
                                        ),
                                    )
                                },
                            ) {
                                Text("+0.5s")
                            }
                        }
                    }
                    HorizontalDivider()

                    Column(modifier = Modifier.padding(vertical = Spacings.small)) {
                        Text(
                            text = stringResource(R.string.danmu_blocked_words),
                            style = MaterialTheme.typography.titleMedium,
                        )
                        if (settings.blockedWords.isEmpty()) {
                            Text(
                                text = stringResource(R.string.danmu_no_blocked_words),
                                style = MaterialTheme.typography.bodyMedium,
                            )
                        } else {
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(Spacings.small)) {
                                settings.blockedWords.forEach { word ->
                                    TextButton(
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
                            horizontalArrangement = Arrangement.spacedBy(Spacings.small),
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
                                                blockedWords =
                                                    settings.blockedWords + newWord.trim(),
                                            ),
                                        )
                                        newWord = ""
                                    }
                                },
                            ) {
                                Icon(
                                    painter = painterResource(R.drawable.ic_plus),
                                    contentDescription =
                                        stringResource(R.string.danmu_add_blocked_word),
                                )
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(Spacings.medium))
                Row(
                    modifier = Modifier.padding(horizontal = Spacings.default).fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                ) {
                    TextButton(onClick = { onSettingsChange(DanmuSettings()) }) {
                        Text(stringResource(R.string.danmu_reset))
                    }
                    TextButton(onClick = onDismiss) {
                        Text(stringResource(R.string.danmu_done))
                    }
                }
                Spacer(modifier = Modifier.height(Spacings.medium))
            }
        }
    }
}

@Composable
private fun SettingRow(
    title: String,
    content: @Composable () -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = Spacings.small),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(text = title, style = MaterialTheme.typography.titleMedium)
        content()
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
    Column(modifier = Modifier.padding(vertical = Spacings.small)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(text = label, style = MaterialTheme.typography.titleMedium)
            Text(text = valueLabel, style = MaterialTheme.typography.bodyMedium)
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
