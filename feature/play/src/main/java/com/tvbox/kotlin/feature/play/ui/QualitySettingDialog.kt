package com.tvbox.kotlin.feature.play.ui

import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.tvbox.kotlin.core.design.focus.polarisFocus
import com.tvbox.kotlin.core.player.effect.anime4k.Anime4kEffects
import com.tvbox.kotlin.core.player.effect.anime4k.Anime4kSettings
import com.tvbox.kotlin.core.player.effect.anime4k.Anime4kStatus
import com.tvbox.kotlin.core.player.effect.anime4k.Anime4kTier
import com.tvbox.kotlin.core.ui.R as uiR
import com.tvbox.kotlin.core.ui.dialog.compose.PolarisComposeDialog
import com.tvbox.kotlin.core.ui.dialog.compose.PolarisDialogCard
import com.tvbox.kotlin.core.ui.dialog.compose.polarisVs

/**
 * 画质增强（Anime4K）设置弹窗（Compose 版）。
 * 开关、档位、去模糊保存后立即重建效果链并应用到当前 ExoPlayer。
 * 尺寸同 dialog_quality_setting（vs_420 宽）。
 */
class QualitySettingDialog(
    context: Context,
    private val host: PlayHost,
) : PolarisComposeDialog(context) {

    private val tiers = Anime4kTier.entries
    private val enabledIndex = mutableStateListOf(if (Anime4kSettings.isEnabledPref(context)) 0 else 1)
    private val tierIndex = mutableStateListOf(
        Anime4kTier.current(context).ordinal.coerceIn(0, tiers.lastIndex)
    )
    private val deblurIndex = mutableStateListOf(if (Anime4kSettings.isDeblurPref(context)) 0 else 1)

    init {
        setDialogContent {
            PolarisDialogCard(maxWidth = polarisVs(420), contentPadding = polarisVs(30)) {
                Text(
                    text = stringResource(uiR.string.quality_enhance),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(polarisVs(10)))
                QualityChoiceRow(
                    label = stringResource(uiR.string.quality_enable),
                    options = listOf(
                        stringResource(uiR.string.state_on),
                        stringResource(uiR.string.state_off),
                    ),
                    selected = enabledIndex[0],
                ) { position ->
                    enabledIndex[0] = position
                    Anime4kSettings.setEnabled(context, position == 0)
                    applyEffects()
                }
                QualityChoiceRow(
                    label = stringResource(uiR.string.quality_tier),
                    options = tiers.map { it.label },
                    selected = tierIndex[0],
                ) { position ->
                    tierIndex[0] = position
                    Anime4kTier.set(context, tiers[position])
                    applyEffects()
                }
                QualityChoiceRow(
                    label = stringResource(uiR.string.quality_deblur),
                    options = listOf(
                        stringResource(uiR.string.state_on),
                        stringResource(uiR.string.state_off),
                    ),
                    selected = deblurIndex[0],
                ) { position ->
                    deblurIndex[0] = position
                    Anime4kSettings.setDeblur(context, position == 0)
                    applyEffects()
                }
            }
        }
    }

    /** 重建效果链并应用到当前播放器；软解时提示切换硬解 */
    private fun applyEffects() {
        Anime4kEffects.applyTo(host.videoView)
        if (Anime4kSettings.enabled() &&
            Anime4kStatus.isSoftVideoRenderer(host.videoView.exoPlayer)
        ) {
            Toast.makeText(context, uiR.string.quality_soft_decode_tip, Toast.LENGTH_LONG).show()
        }
    }
}

/** 一行标签 + 横向选项；选中项加√并高亮 */
@androidx.compose.runtime.Composable
private fun QualityChoiceRow(
    label: String,
    options: List<String>,
    selected: Int,
    onSelect: (Int) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = polarisVs(5)),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface,
        )
        Spacer(Modifier.width(polarisVs(10)))
        Row(
            modifier = Modifier.weight(1f),
            horizontalArrangement = Arrangement.spacedBy(polarisVs(5)),
        ) {
            options.forEachIndexed { index, option ->
                QualityChip(
                    text = if (index == selected) "√ $option" else option,
                    selected = index == selected,
                    modifier = Modifier.weight(1f),
                ) { onSelect(index) }
            }
        }
    }
}

@androidx.compose.runtime.Composable
private fun QualityChip(
    text: String,
    selected: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val shape = RoundedCornerShape(10.dp)
    var focused by remember { mutableStateOf(false) }
    // 选中只换背景/文字色，聚焦只保留一层白描边
    val background = when {
        focused -> MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)
        selected -> MaterialTheme.colorScheme.primary.copy(alpha = 0.20f)
        else -> MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f)
    }
    Box(
        modifier = modifier
            .heightIn(min = polarisVs(46))
            .clip(shape)
            .background(background, shape)
            .onFocusChanged { focused = it.isFocused }
            .polarisFocus(shape = shape, scale = 1.0f, focusRing = 2.dp, onClick = onClick)
            .padding(horizontal = polarisVs(10)),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.bodyMedium,
            color = if (selected) MaterialTheme.colorScheme.primary
            else MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
        )
    }
}
