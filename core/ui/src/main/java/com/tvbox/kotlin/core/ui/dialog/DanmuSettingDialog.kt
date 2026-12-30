package com.tvbox.kotlin.core.ui.dialog

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.tvbox.kotlin.core.common.AppConstants
import com.tvbox.kotlin.core.common.util.AppPreferencesHolder
import com.tvbox.kotlin.core.design.focus.polarisFocus
import com.tvbox.kotlin.core.ui.R as uiR
import com.tvbox.kotlin.core.ui.dialog.compose.PolarisComposeDialog
import com.tvbox.kotlin.core.ui.dialog.compose.PolarisDialogButton
import com.tvbox.kotlin.core.ui.dialog.compose.PolarisDialogCard
import com.tvbox.kotlin.core.ui.dialog.compose.PolarisDialogSettingRow
import com.tvbox.kotlin.core.ui.dialog.compose.polarisVs
import java.text.DecimalFormat

/**
 * 弹幕设置对话框（Compose 版）：
 * 开关、弹幕玩法分组（花式弹幕、随机颜色、弹幕脉动、全屏特效，均不选即关闭玩法，
 * 花式样式作为其子分组，随花式弹幕开关启用/置灰）、速度、大小、行数、透明度、
 * 弹幕接口、在线搜索、恢复源弹幕。
 * 尺寸为 vs_420 宽。
 *
 * 事件语义：全部选项仅应用设置即可生效（needReload=false），随机颜色在渲染期取色无需重载弹幕。
 */
class DanmuSettingDialog(
    context: Context,
    private val onChanged: (danmuOpen: Boolean, needReload: Boolean) -> Unit,
    private val onSearchOnline: (() -> Unit)? = null,
    private val onRestoreSource: (() -> Unit)? = null,
) : PolarisComposeDialog(context) {

    private val speeds = listOf(2.4f, 1.8f, 1.5f, 1.0f)
    private val sizes = listOf(
        0.6f, 0.7f, 0.8f, 0.9f, 1.0f, 1.1f, 1.2f, 1.3f, 1.4f,
        1.5f, 1.6f, 1.7f, 1.8f, 1.9f, 2.0f,
    )

    private var onOffIndex by mutableIntStateOf(
        if (AppPreferencesHolder.getBoolean(AppConstants.DANMU_OPEN, false)) 1 else 0
    )
    private var randomColor by mutableStateOf(
        AppPreferencesHolder.getBoolean(AppConstants.DANMU_COLOR, false)
    )
    private var fancy by mutableStateOf(
        AppPreferencesHolder.getBoolean(AppConstants.DANMU_FANCY, false)
    )
    private var fancyStyle by mutableIntStateOf(
        AppPreferencesHolder.getInt(AppConstants.DANMU_FANCY_STYLE, 1).let { if (it in 1..12) it else 1 }
    )
    private var motionEnabled by mutableStateOf(
        AppPreferencesHolder.getBoolean(AppConstants.DANMU_MOTION, true)
    )
    private var particleEnabled by mutableStateOf(
        AppPreferencesHolder.getInt(AppConstants.DANMU_PARTICLE, 0) != 0
    )
    private var speedIndex by mutableIntStateOf(
        speeds.indexOf(AppPreferencesHolder.getFloat(AppConstants.DANMU_SPEED, 1.5f))
            .coerceAtLeast(0)
    )
    private var sizeIndex by mutableIntStateOf(
        (sizes.indexOf(AppPreferencesHolder.getFloat(AppConstants.DANMU_SIZE_SCALE, 1.0f)) + 1)
            .let { if (it in 1..sizes.size) it else 1 }
    )
    private var lineCount by mutableIntStateOf(
        AppPreferencesHolder.getInt(AppConstants.DANMU_MAX_LINE, 3)
    )
    private var alphaPercent by mutableIntStateOf(
        (DecimalFormat("#.0").format(
            AppPreferencesHolder.getFloat(AppConstants.DANMU_ALPHA, 90 / 100.0f)
        ).toFloat() * 100).toInt()
    )
    private var apiLabel by mutableStateOf(customApiLabel(currentDanmuApi()))

    init {
        setDialogContent { close ->
            val maxHeight = (LocalConfiguration.current.screenHeightDp * 0.74f).dp
            val restoreAction = onRestoreSource
            val searchAction = onSearchOnline
            PolarisDialogCard(maxWidth = polarisVs(420), contentPadding = polarisVs(30)) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = maxHeight)
                        .verticalScroll(rememberScrollState()),
                ) {
                    Text(
                        text = stringResource(uiR.string.danmu_setting),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Spacer(Modifier.height(polarisVs(10)))
                    ChoiceRow(
                        label = stringResource(uiR.string.danmu_enable),
                        options = listOf(
                            stringResource(uiR.string.state_off),
                            stringResource(uiR.string.state_on),
                        ),
                        selected = onOffIndex,
                    ) { position ->
                        onOffIndex = position
                        val open = position == 1
                        AppPreferencesHolder.putBooleanSync(AppConstants.DANMU_OPEN, open)
                        // 开关只控制显隐：已解析的弹幕保留，重新开启按当前进度续播
                        onChanged(open, false)
                    }
                    val danmuOn = onOffIndex == 1
                    DanmuGroupCard(
                        title = stringResource(uiR.string.danmu_mode),
                        enabled = danmuOn,
                    ) {
                        val modes = listOf(
                            stringResource(uiR.string.danmu_fancy) to fancy,
                            stringResource(uiR.string.danmu_random_color) to randomColor,
                            stringResource(uiR.string.danmu_motion) to motionEnabled,
                            stringResource(uiR.string.danmu_particle) to particleEnabled,
                        )
                        // 四种玩法各自独立开关，均不选即视为关闭玩法
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(polarisVs(5)),
                        ) {
                            modes.forEachIndexed { index, (label, checked) ->
                                ChoiceChip(
                                    text = if (checked) "√ $label" else label,
                                    selected = checked,
                                    enabled = danmuOn,
                                    modifier = Modifier.weight(1f),
                                    compact = true,
                                ) {
                                    when (index) {
                                        0 -> {
                                            fancy = !fancy
                                            AppPreferencesHolder.putBooleanSync(
                                                AppConstants.DANMU_FANCY,
                                                fancy,
                                            )
                                            AppPreferencesHolder.putIntSync(
                                                AppConstants.DANMU_FANCY_STYLE,
                                                fancyStyle,
                                            )
                                            onChanged(
                                                AppPreferencesHolder.getBoolean(AppConstants.DANMU_OPEN, false),
                                                false,
                                            )
                                        }
                                        1 -> {
                                            randomColor = !randomColor
                                            AppPreferencesHolder.putBooleanSync(
                                                AppConstants.DANMU_COLOR,
                                                randomColor,
                                            )
                                            onChanged(
                                                AppPreferencesHolder.getBoolean(AppConstants.DANMU_OPEN, false),
                                                false,
                                            )
                                        }
                                        2 -> {
                                            motionEnabled = !motionEnabled
                                            AppPreferencesHolder.putBooleanSync(
                                                AppConstants.DANMU_MOTION,
                                                motionEnabled,
                                            )
                                            onChanged(
                                                AppPreferencesHolder.getBoolean(AppConstants.DANMU_OPEN, false),
                                                false,
                                            )
                                        }
                                        else -> {
                                            particleEnabled = !particleEnabled
                                            AppPreferencesHolder.putIntSync(
                                                AppConstants.DANMU_PARTICLE,
                                                if (particleEnabled) 1 else 0,
                                            )
                                            onChanged(
                                                AppPreferencesHolder.getBoolean(AppConstants.DANMU_OPEN, false),
                                                false,
                                            )
                                        }
                                    }
                                }
                            }
                        }
                        DanmuGroupCard(
                            title = stringResource(uiR.string.danmu_fancy_style),
                            enabled = danmuOn && fancy,
                            nested = true,
                        ) {
                            ChoiceRow(
                                label = "",
                                options = listOf(
                                    stringResource(uiR.string.danmu_fancy_random),
                                    stringResource(uiR.string.danmu_fancy_simple),
                                    stringResource(uiR.string.danmu_fancy_capsule),
                                    stringResource(uiR.string.danmu_fancy_neon),
                                    stringResource(uiR.string.danmu_fancy_badge),
                                    stringResource(uiR.string.danmu_fancy_sign),
                                    stringResource(uiR.string.danmu_fancy_esport),
                                    stringResource(uiR.string.danmu_fancy_sticker),
                                    stringResource(uiR.string.danmu_fancy_holo),
                                    stringResource(uiR.string.danmu_fancy_sparkle),
                                    stringResource(uiR.string.danmu_fancy_underline),
                                    stringResource(uiR.string.danmu_fancy_gradient),
                                ),
                                // 存储值与 DanmakuFancyStyle 一致：5 随机 / 1 简约 / 2 胶囊 / 3 霓虹 / 4 徽章 / 6 灯牌 / 7 斜切 / 8 贴纸 / 9 流光 / 10 星饰 / 11 底线 / 12 渐变
                                selected = FANCY_STYLE_VALUES.indexOf(fancyStyle),
                                enabled = danmuOn && fancy,
                                wrap = true,
                                compact = true,
                            ) { position ->
                                fancyStyle = FANCY_STYLE_VALUES[position]
                                AppPreferencesHolder.putIntSync(AppConstants.DANMU_FANCY_STYLE, fancyStyle)
                                onChanged(
                                    AppPreferencesHolder.getBoolean(AppConstants.DANMU_OPEN, false),
                                    false,
                                )
                            }
                        }
                    }
                    ChoiceRow(
                        label = stringResource(uiR.string.danmu_speed),
                        options = listOf(
                            stringResource(uiR.string.danmu_speed_very_slow),
                            stringResource(uiR.string.danmu_speed_slow),
                            stringResource(uiR.string.danmu_speed_normal),
                            stringResource(uiR.string.danmu_speed_fast),
                        ),
                        selected = speedIndex,
                    ) { position ->
                        speedIndex = position
                        AppPreferencesHolder.putFloatSync(AppConstants.DANMU_SPEED, speeds[position])
                        // 速度由渲染层逐帧读取倍率，无需重新解析弹幕
                        onChanged(
                            AppPreferencesHolder.getBoolean(AppConstants.DANMU_OPEN, false),
                            false,
                        )
                    }
                    StepperRow(
                        label = stringResource(uiR.string.danmu_size),
                        value = stringResource(uiR.string.danmu_size_fmt, sizeIndex),
                        onMinus = {
                            if (sizeIndex > 1) {
                                sizeIndex--
                                AppPreferencesHolder.putFloatSync(
                                    AppConstants.DANMU_SIZE_SCALE,
                                    sizes[sizeIndex - 1],
                                )
                                onChanged(
                                    AppPreferencesHolder.getBoolean(AppConstants.DANMU_OPEN, false),
                                    false,
                                )
                            }
                        },
                        onPlus = {
                            if (sizeIndex < sizes.size) {
                                sizeIndex++
                                AppPreferencesHolder.putFloatSync(
                                    AppConstants.DANMU_SIZE_SCALE,
                                    sizes[sizeIndex - 1],
                                )
                                onChanged(
                                    AppPreferencesHolder.getBoolean(AppConstants.DANMU_OPEN, false),
                                    false,
                                )
                            }
                        },
                    )
                    StepperRow(
                        label = stringResource(uiR.string.danmu_lines),
                        value = stringResource(uiR.string.danmu_lines_fmt, lineCount),
                        onMinus = {
                            if (lineCount > 1) {
                                lineCount--
                                AppPreferencesHolder.putIntSync(AppConstants.DANMU_MAX_LINE, lineCount)
                                onChanged(
                                    AppPreferencesHolder.getBoolean(AppConstants.DANMU_OPEN, false),
                                    false,
                                )
                            }
                        },
                        onPlus = {
                            if (lineCount < 15) {
                                lineCount++
                                AppPreferencesHolder.putIntSync(AppConstants.DANMU_MAX_LINE, lineCount)
                                onChanged(
                                    AppPreferencesHolder.getBoolean(AppConstants.DANMU_OPEN, false),
                                    false,
                                )
                            }
                        },
                    )
                    StepperRow(
                        label = stringResource(uiR.string.danmu_alpha),
                        value = "$alphaPercent%",
                        onMinus = {
                            if (alphaPercent > 10) {
                                alphaPercent -= 10
                                AppPreferencesHolder.putFloatSync(
                                    AppConstants.DANMU_ALPHA,
                                    alphaPercent / 100.0f,
                                )
                                onChanged(
                                    AppPreferencesHolder.getBoolean(AppConstants.DANMU_OPEN, false),
                                    false,
                                )
                            }
                        },
                        onPlus = {
                            if (alphaPercent < 100) {
                                alphaPercent += 10
                                AppPreferencesHolder.putFloatSync(
                                    AppConstants.DANMU_ALPHA,
                                    alphaPercent / 100.0f,
                                )
                                onChanged(
                                    AppPreferencesHolder.getBoolean(AppConstants.DANMU_OPEN, false),
                                    false,
                                )
                            }
                        },
                    )
                    Spacer(Modifier.height(polarisVs(5)))
                    if (searchAction != null) {
                        PolarisDialogButton(
                            text = stringResource(uiR.string.danmu_search_online),
                            height = polarisVs(40),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            close()
                            searchAction.invoke()
                        }
                    }
                    if (restoreAction != null) {
                        Spacer(Modifier.height(polarisVs(10)))
                        PolarisDialogButton(
                            text = stringResource(uiR.string.danmu_use_source),
                            height = polarisVs(40),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            close()
                            restoreAction.invoke()
                        }
                    }
                    Spacer(Modifier.height(polarisVs(10)))
                    PolarisDialogSettingRow(
                        label = stringResource(uiR.string.danmu_api_title),
                        value = apiLabel,
                        height = polarisVs(40),
                    ) {
                        DanmuApiDialog(context) { url -> apiLabel = customApiLabel(url) }.show()
                    }
                }
            }
        }
    }

    private fun currentDanmuApi(): String =
        AppPreferencesHolder.getString(AppConstants.DANMU_API, AppConstants.DEFAULT_DANMU_API)
            .trim()
            .ifEmpty { AppConstants.DEFAULT_DANMU_API }

    private fun customApiLabel(url: String): String =
        if (url.trim().trimEnd('/') == AppConstants.DEFAULT_DANMU_API) "" else url

    @OptIn(ExperimentalLayoutApi::class)
    @androidx.compose.runtime.Composable
    private fun ChoiceRow(
        label: String,
        options: List<String>,
        selected: Int,
        checked: ((Int) -> Boolean)? = null,
        enabled: Boolean = true,
        wrap: Boolean = false,
        compact: Boolean = false,
        onSelect: (Int) -> Unit,
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(vertical = if (compact) polarisVs(3) else polarisVs(5)),
            verticalAlignment = if (wrap) Alignment.Top else Alignment.CenterVertically,
        ) {
            if (label.isNotEmpty()) {
                Text(
                    text = label,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = if (enabled) 1f else 0.45f),
                )
                Spacer(Modifier.width(polarisVs(10)))
            }
            if (wrap) {
                // 按可用宽度自动换行，不横向滚动
                FlowRow(
                    modifier = Modifier.weight(1f),
                    horizontalArrangement = Arrangement.spacedBy(polarisVs(5)),
                    verticalArrangement = Arrangement.spacedBy(polarisVs(5)),
                ) {
                    ChoiceChips(options, selected, checked, enabled, compact, onSelect)
                }
            } else {
                // 选项保持自然宽度并支持横向滚动，平分剩余宽度会把文字挤压变形
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(polarisVs(5)),
                ) {
                    ChoiceChips(options, selected, checked, enabled, compact, onSelect)
                }
            }
        }
    }

    @androidx.compose.runtime.Composable
    private fun ChoiceChips(
        options: List<String>,
        selected: Int,
        checked: ((Int) -> Boolean)?,
        enabled: Boolean,
        compact: Boolean,
        onSelect: (Int) -> Unit,
    ) {
        options.forEachIndexed { index, option ->
            val isChecked = checked?.invoke(index) ?: (index == selected)
            ChoiceChip(
                text = if (isChecked) "√ $option" else option,
                selected = isChecked,
                enabled = enabled,
                compact = compact,
            ) { onSelect(index) }
        }
    }

    /** 分组框：线框与标题样式对齐画面设置的分组卡片；nested 用于子分组，线框更轻 */
    @androidx.compose.runtime.Composable
    private fun DanmuGroupCard(
        title: String,
        enabled: Boolean = true,
        nested: Boolean = false,
        content: @androidx.compose.runtime.Composable ColumnScope.() -> Unit,
    ) {
        val shape = RoundedCornerShape(if (nested) 10.dp else 12.dp)
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = if (nested) polarisVs(2) else polarisVs(5))
                .border(
                    1.dp,
                    MaterialTheme.colorScheme.outline.copy(alpha = if (nested) 0.22f else 0.35f),
                    shape,
                )
                .clip(shape)
                .padding(
                    horizontal = polarisVs(if (nested) 10 else 12),
                    vertical = polarisVs(if (nested) 6 else 8),
                ),
            verticalArrangement = Arrangement.spacedBy(polarisVs(if (nested) 4 else 5)),
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(
                    alpha = if (enabled) 1f else 0.45f
                ),
            )
            content()
        }
    }

    @androidx.compose.runtime.Composable
    private fun ChoiceChip(
        text: String,
        selected: Boolean,
        modifier: Modifier = Modifier,
        enabled: Boolean = true,
        compact: Boolean = false,
        onClick: () -> Unit,
    ) {
        val shape = RoundedCornerShape(if (compact) 8.dp else 10.dp)
        var focused by remember { mutableStateOf(false) }
        // 选中只换背景与文字色，聚焦只由 polarisFocus 绘制单层白描边，避免双重边框
        val background = when {
            enabled && focused -> MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)
            selected -> MaterialTheme.colorScheme.primary.copy(alpha = 0.22f)
            else -> MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f)
        }
        Box(
            modifier = modifier
                // 单字选项（快/慢）也要保持固定交互宽度，避免按钮随文字缩成小方块
                .heightIn(min = polarisVs(if (compact) 30 else 36))
                .widthIn(min = polarisVs(if (compact) 40 else 56))
                .alpha(if (enabled) 1f else 0.45f)
                .clip(shape)
                .background(background, shape)
                .then(
                    if (enabled) {
                        Modifier
                            .onFocusChanged { focused = it.isFocused }
                            .polarisFocus(
                                shape = shape,
                                scale = 1.02f,
                                focusRing = 2.dp,
                                // 聚焦底色由本组件自行绘制，关闭统一底色避免双层提亮
                                focusBackground = Color.Transparent,
                                onClick = onClick,
                            )
                    } else {
                        Modifier
                    }
                )
                .padding(horizontal = polarisVs(if (compact) 9 else 12)),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = text,
                style = MaterialTheme.typography.bodySmall,
                color = if (selected) MaterialTheme.colorScheme.primary
                else MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
            )
        }
    }

    @androidx.compose.runtime.Composable
    private fun StepperRow(
        label: String,
        value: String,
        onMinus: () -> Unit,
        onPlus: () -> Unit,
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().height(polarisVs(45)),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Spacer(Modifier.weight(1f))
            // - / 值 / + 固定宽度居中，间距统一且不过大
            Row(
                modifier = Modifier.width(polarisVs(190)),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                PolarisDialogButton(
                    text = "-",
                    height = polarisVs(36),
                    modifier = Modifier.width(polarisVs(40)),
                    onClick = onMinus,
                )
                Spacer(Modifier.width(polarisVs(6)))
                Text(
                    text = value,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.width(polarisVs(64)),
                )
                Spacer(Modifier.width(polarisVs(6)))
                PolarisDialogButton(
                    text = "+",
                    height = polarisVs(36),
                    modifier = Modifier.width(polarisVs(40)),
                    onClick = onPlus,
                )
            }
        }
    }

    private companion object {
        /** 样式存储值顺序：与 DanmakuFancyStyle 一致 */
        val FANCY_STYLE_VALUES = intArrayOf(5, 1, 2, 3, 4, 6, 7, 8, 9, 10, 11, 12)
    }
}
