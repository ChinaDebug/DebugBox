package com.tvbox.kotlin.core.ui.dialog

import android.content.Context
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
 * 开关、玩法（随机颜色/花式）、速度、大小、行数、透明度、弹幕接口、在线搜索、恢复源弹幕。
 * 尺寸为 vs_420 宽。
 *
 * 事件语义：随机颜色变更需重载（needReload=true）；
 * 开关只控制显隐，速度/大小/行数/透明度/花式仅应用设置即可生效（needReload=false）。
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
                    ChoiceRow(
                        label = stringResource(uiR.string.danmu_mode),
                        options = listOf(
                            stringResource(uiR.string.state_off),
                            stringResource(uiR.string.danmu_random_color),
                            stringResource(uiR.string.danmu_fancy),
                        ),
                        selected = 0,
                        checked = { position ->
                            when (position) {
                                0 -> !randomColor && !fancy
                                1 -> randomColor
                                else -> fancy
                            }
                        },
                    ) { position ->
                        when (position) {
                            0 -> {
                                if (!randomColor && !fancy) return@ChoiceRow
                                randomColor = false
                                fancy = false
                                AppPreferencesHolder.putBooleanSync(AppConstants.DANMU_COLOR, false)
                                AppPreferencesHolder.putBooleanSync(AppConstants.DANMU_FANCY, false)
                                onChanged(
                                    AppPreferencesHolder.getBoolean(AppConstants.DANMU_OPEN, false),
                                    true,
                                )
                            }
                            1 -> {
                                randomColor = !randomColor
                                AppPreferencesHolder.putBooleanSync(AppConstants.DANMU_COLOR, randomColor)
                                onChanged(
                                    AppPreferencesHolder.getBoolean(AppConstants.DANMU_OPEN, false),
                                    true,
                                )
                            }
                            else -> {
                                fancy = !fancy
                                AppPreferencesHolder.putBooleanSync(AppConstants.DANMU_FANCY, fancy)
                                // 花式背景在渲染期生成，切换无需重新解析弹幕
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

    @androidx.compose.runtime.Composable
    private fun ChoiceRow(
        label: String,
        options: List<String>,
        selected: Int,
        checked: ((Int) -> Boolean)? = null,
        onSelect: (Int) -> Unit,
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(vertical = polarisVs(5)),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Spacer(Modifier.width(polarisVs(10)))
            // 选项保持自然宽度并支持横向滚动，平分剩余宽度会把文字挤压变形
            Row(
                modifier = Modifier
                    .weight(1f)
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(polarisVs(5)),
            ) {
                options.forEachIndexed { index, option ->
                    val isChecked = checked?.invoke(index) ?: (index == selected)
                    ChoiceChip(
                        text = if (isChecked) "√ $option" else option,
                        selected = isChecked,
                    ) { onSelect(index) }
                }
            }
        }
    }

    @androidx.compose.runtime.Composable
    private fun ChoiceChip(
        text: String,
        selected: Boolean,
        modifier: Modifier = Modifier,
        onClick: () -> Unit,
    ) {
        val shape = RoundedCornerShape(10.dp)
        var focused by remember { mutableStateOf(false) }
        // 选中只换背景与文字色，聚焦只由 polarisFocus 绘制单层白描边，避免双重边框
        val background = when {
            focused -> MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)
            selected -> MaterialTheme.colorScheme.primary.copy(alpha = 0.22f)
            else -> MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f)
        }
        Box(
            modifier = modifier
                // 单字选项（快/慢）也要保持固定交互宽度，避免按钮随文字缩成小方块
                .heightIn(min = polarisVs(36))
                .widthIn(min = polarisVs(56))
                .clip(shape)
                .background(background, shape)
                .onFocusChanged { focused = it.isFocused }
                .polarisFocus(
                    shape = shape,
                    scale = 1.02f,
                    focusRing = 2.dp,
                    // 聚焦底色由本组件自行绘制，关闭统一底色避免双层提亮
                    focusBackground = Color.Transparent,
                    onClick = onClick,
                )
                .padding(horizontal = polarisVs(12)),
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
}
