package com.tvbox.kotlin.feature.play.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.tvbox.kotlin.core.design.component.PolarisThinSlider
import com.tvbox.kotlin.core.design.focus.polarisFocus
import com.tvbox.kotlin.core.player.effect.anime4k.Anime4kSettings
import com.tvbox.kotlin.core.ui.R as uiR
import com.tvbox.kotlin.core.ui.dialog.compose.PolarisComposeDialog
import com.tvbox.kotlin.core.ui.dialog.compose.PolarisDialogButton
import com.tvbox.kotlin.core.ui.dialog.compose.PolarisDialogCard
import com.tvbox.kotlin.core.ui.dialog.compose.polarisVs
import java.util.Locale

/**
 * 自定义画面调节（Compose 版）：
 * 饱和度 / 对比度 / 亮度 / 伽马 / 色温 / 色相 / 锐度 / 阴影提升，
 * 确认后立即生效并持久化。弹窗不压暗画面，便于边看边调。
 * 尺寸同 dialog_picture_custom（vs_700 宽）。
 */
class PictureCustomDialog(
    private val host: PlayHost,
    private val onApplied: () -> Unit,
) : PolarisComposeDialog(host.context, scrimAlpha = 0f) {

    private class Param(
        val labelRes: Int,
        val min: Float,
        val max: Float,
        val format: (Float) -> String,
    )

    private val params = listOf(
        Param(uiR.string.picture_saturation, 0.5f, 2.0f, ::percent),
        Param(uiR.string.picture_contrast, 0.5f, 1.8f, ::percent),
        Param(uiR.string.picture_brightness, -0.2f, 0.2f, ::signedPercent),
        Param(uiR.string.picture_gamma, 0.5f, 2.0f, ::decimal),
        Param(uiR.string.picture_temperature, -100f, 100f, ::integer),
        Param(uiR.string.picture_hue, -180f, 180f, ::integer),
        Param(uiR.string.picture_sharpen, 0f, 0.8f, ::decimal),
        Param(uiR.string.picture_shadow, 0f, 0.6f, ::decimal),
    )

    private val values = mutableStateListOf(
        Anime4kSettings.saturation(),
        Anime4kSettings.contrast(),
        Anime4kSettings.brightness(),
        Anime4kSettings.gamma(),
        Anime4kSettings.temperature(),
        Anime4kSettings.hue(),
        Anime4kSettings.sharpen(),
        Anime4kSettings.shadowLift(),
    )

    init {
        setDialogContent { close ->
            PolarisDialogCard(maxWidth = polarisVs(700), contentPadding = polarisVs(30)) {
                // 当前正在聚焦或拖动的参数下标，用于高亮对应名称与数值
                var activeIndex by remember { mutableIntStateOf(-1) }
                Box(
                    modifier = Modifier.fillMaxWidth(),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = stringResource(uiR.string.preset_custom_adjust),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                Spacer(Modifier.height(polarisVs(12)))
                params.forEachIndexed { index, param ->
                    val value = values.getOrElse(index) { param.min }
                    val active = activeIndex == index
                    Row(
                        modifier = Modifier.fillMaxWidth().height(polarisVs(34)),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = stringResource(param.labelRes),
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
                            color = if (active) MaterialTheme.colorScheme.primary
                            else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.width(polarisVs(150)),
                        )
                        PolarisThinSlider(
                            value = value,
                            valueRange = param.min..param.max,
                            onValueChange = { values[index] = it },
                            height = polarisVs(34),
                            onActiveChanged = { isActive ->
                                if (isActive) {
                                    activeIndex = index
                                } else if (activeIndex == index) {
                                    activeIndex = -1
                                }
                            },
                            modifier = Modifier
                                .weight(1f)
                                .padding(horizontal = polarisVs(12)),
                        )
                        Text(
                            text = param.format(value),
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
                            color = if (active) MaterialTheme.colorScheme.primary
                            else MaterialTheme.colorScheme.onSurface,
                            textAlign = TextAlign.End,
                            modifier = Modifier.width(polarisVs(72)),
                        )
                    }
                }
                Spacer(Modifier.height(polarisVs(20)))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(polarisVs(10)),
                ) {
                    PolarisDialogButton(
                        text = stringResource(uiR.string.picture_reset_default),
                        modifier = Modifier.weight(1f),
                    ) { resetDefault() }
                    PolarisDialogButton(
                        text = stringResource(uiR.string.dialog_cancel),
                        modifier = Modifier.weight(1f),
                    ) { close() }
                    PolarisDialogButton(
                        text = stringResource(uiR.string.dialog_confirm),
                        modifier = Modifier.weight(1f),
                        primary = true,
                    ) {
                        Anime4kSettings.setColor(
                            host.context,
                            values[0],
                            values[1],
                            values[2],
                            values[3],
                            values[4],
                            values[5],
                            values[7],
                            values[6],
                        )
                        onApplied()
                        close()
                    }
                }
            }
        }
    }

    private fun resetDefault() {
        values[0] = Anime4kSettings.DEFAULT_SATURATION
        values[1] = Anime4kSettings.DEFAULT_CONTRAST
        values[2] = Anime4kSettings.DEFAULT_BRIGHTNESS
        values[3] = Anime4kSettings.DEFAULT_GAMMA
        values[4] = Anime4kSettings.DEFAULT_TEMPERATURE
        values[5] = Anime4kSettings.DEFAULT_HUE
        values[6] = Anime4kSettings.DEFAULT_SHARPEN
        values[7] = Anime4kSettings.DEFAULT_SHADOW_LIFT
    }

    private fun percent(value: Float): String = String.format(Locale.US, "%.0f%%", value * 100)

    private fun signedPercent(value: Float): String = String.format(Locale.US, "%+.0f%%", value * 100)

    private fun decimal(value: Float): String = String.format(Locale.US, "%.2f", value)

    private fun integer(value: Float): String = String.format(Locale.US, "%.0f", value)
}
