package com.tvbox.kotlin.feature.play.ui

import android.os.SystemClock
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.tvbox.kotlin.core.design.component.PolarisThinSlider
import com.tvbox.kotlin.core.design.component.polarisGlass
import com.tvbox.kotlin.core.design.focus.polarisFocus
import com.tvbox.kotlin.core.player.effect.anime4k.Anime4kEffects
import com.tvbox.kotlin.core.player.effect.anime4k.Anime4kSettings
import com.tvbox.kotlin.core.ui.R as uiR
import com.tvbox.kotlin.core.ui.dialog.compose.PolarisComposeDialog
import com.tvbox.kotlin.core.ui.dialog.compose.PolarisDialogButton
import com.tvbox.kotlin.core.ui.dialog.compose.polarisGlassSurfaceColor
import com.tvbox.kotlin.core.ui.dialog.compose.polarisVs
import java.util.Locale

/** 拖动滑杆时刷新画面的最小间隔，避免高频 seek 堆积 */
private const val PREVIEW_INTERVAL_MS = 200L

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
            val shape = RoundedCornerShape(polarisVs(20))
            Box(
                Modifier
                    .fillMaxSize()
                    .padding(
                        top = polarisVs(24),
                        bottom = polarisVs(24),
                        end = polarisVs(24),
                    ),
                contentAlignment = Alignment.CenterEnd,
            ) {
                Surface(
                    modifier = Modifier
                        .width(polarisVs(460))
                        .heightIn(max = polarisVs(620))
                        .polarisGlass(
                            shape = shape,
                            alpha = 0.05f,
                            borderAlpha = 0.55f,
                            tint = polarisGlassSurfaceColor(alpha = 0.98f),
                        ),
                    shape = shape,
                    color = Color.Transparent,
                ) {
                    Column(
                        Modifier
                            .verticalScroll(rememberScrollState())
                            .padding(polarisVs(20)),
                    ) {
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
                        modifier = Modifier.fillMaxWidth().height(polarisVs(30)),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = stringResource(param.labelRes),
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
                            color = if (active) MaterialTheme.colorScheme.primary
                            else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.width(polarisVs(120)),
                        )
                        PolarisThinSlider(
                            value = value,
                            valueRange = param.min..param.max,
                            onValueChange = {
                                values[index] = it
                                previewColor()
                            },
                            height = polarisVs(30),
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
                            modifier = Modifier.width(polarisVs(64)),
                        )
                    }
                }
                Spacer(Modifier.height(polarisVs(12)))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(
                        polarisVs(10),
                        Alignment.End,
                    ),
                ) {
                    PolarisDialogButton(
                        text = stringResource(uiR.string.picture_reset_default),
                        modifier = Modifier.width(polarisVs(96)).height(polarisVs(36)),
                    ) { resetDefault() }
                    PolarisDialogButton(
                        text = stringResource(uiR.string.dialog_confirm),
                        modifier = Modifier.width(polarisVs(96)).height(polarisVs(36)),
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
                        // 暂停态下没有新帧，微调位置重绘一帧，便于直接比对调节效果
                        Anime4kEffects.applyTo(host.videoView)
                        close()
                    }
                }
                    }
                }
            }
        }
    }

    private var lastPreviewAt = 0L

    /** 拖动滑杆时即时写入参数并刷新画面：播放中下一帧生效，暂停时微 seek 重绘一帧 */
    private fun previewColor() {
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
        val now = SystemClock.uptimeMillis()
        if (now - lastPreviewAt < PREVIEW_INTERVAL_MS) return
        lastPreviewAt = now
        Anime4kEffects.applyTo(host.videoView)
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
        previewColor()
    }

    private fun percent(value: Float): String = String.format(Locale.US, "%.0f%%", value * 100)

    private fun signedPercent(value: Float): String = String.format(Locale.US, "%+.0f%%", value * 100)

    private fun decimal(value: Float): String = String.format(Locale.US, "%.2f", value)

    private fun integer(value: Float): String = String.format(Locale.US, "%.0f", value)
}
