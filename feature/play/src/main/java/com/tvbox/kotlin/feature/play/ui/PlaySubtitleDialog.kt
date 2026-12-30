package com.tvbox.kotlin.feature.play.ui

import android.content.Context
import android.graphics.Typeface
import androidx.compose.foundation.background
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.tvbox.kotlin.core.common.util.SubtitleHelper
import com.tvbox.kotlin.core.player.TrackInfoBean
import com.tvbox.kotlin.core.ui.R as CoreUiR
import com.tvbox.kotlin.core.ui.dialog.compose.PolarisComposeDialog
import com.tvbox.kotlin.core.ui.dialog.compose.PolarisDialogButton
import com.tvbox.kotlin.core.ui.dialog.compose.PolarisDialogCard
import com.tvbox.kotlin.core.ui.dialog.compose.polarisVs
import kotlin.math.roundToInt

/**
 * 字幕设置弹窗（Compose 版）。
 * 字幕来源（内置/外置/在线/关闭）+ 字号、字体颜色、描边颜色、粗细、预览、时间调整、恢复默认。
 * 尺寸同 dialog_play_subtitle（vs_420 宽）。
 */
class PlaySubtitleDialog(
    context: Context,
) : PolarisComposeDialog(context) {

    private val hostContext = context
    private val textColorNames = SubtitleHelper.getTextColorNames(context)
    private val strokeColorNames = SubtitleHelper.getStrokeColorNames(context)
    private val boldNames = arrayOf(
        context.getString(CoreUiR.string.play_bold_normal),
        context.getString(CoreUiR.string.play_bold_bold),
    )

    private var subtitleSelectedListener: ((trackId: Int) -> Unit)? = null
    private var internalSubtitleListener: (() -> Unit)? = null
    private var pickExternalListener: (() -> Unit)? = null
    private var searchSubtitleListener: (() -> Unit)? = null
    private var textSizeListener: ((size: Int) -> Unit)? = null
    private var styleChangeListener: (() -> Unit)? = null
    private var timeDelayListener: ((milliseconds: Int) -> Unit)? = null

    private var textSize by mutableIntStateOf(SubtitleHelper.getTextSize(context))
    private var textColorIndex by mutableIntStateOf(SubtitleHelper.getTextColorIndex())
    private var strokeColorIndex by mutableIntStateOf(SubtitleHelper.getStrokeColorIndex())
    private var boldIndex by mutableIntStateOf(currentBoldIndex())
    private var timeDelay by mutableStateOf(SubtitleHelper.getTimeDelay() / 1000.0)

    fun onSubtitleSelected(listener: (trackId: Int) -> Unit): PlaySubtitleDialog {
        subtitleSelectedListener = listener
        return this
    }

    fun onInternalSubtitle(listener: () -> Unit): PlaySubtitleDialog {
        internalSubtitleListener = listener
        return this
    }

    fun onPickExternal(listener: () -> Unit): PlaySubtitleDialog {
        pickExternalListener = listener
        return this
    }

    fun onSearchSubtitle(listener: () -> Unit): PlaySubtitleDialog {
        searchSubtitleListener = listener
        return this
    }

    fun onTextSizeChange(listener: (size: Int) -> Unit): PlaySubtitleDialog {
        textSizeListener = listener
        return this
    }

    fun onStyleChange(listener: () -> Unit): PlaySubtitleDialog {
        styleChangeListener = listener
        return this
    }

    fun onTimeDelayChange(listener: (milliseconds: Int) -> Unit): PlaySubtitleDialog {
        timeDelayListener = listener
        return this
    }

    init {
        setDialogContent { close ->
            val cardHeight = polarisVs(620)
            PolarisDialogCard(maxWidth = polarisVs(420), contentPadding = polarisVs(15)) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = cardHeight)
                        .verticalScroll(rememberScrollState()),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text(
                        text = stringResource(CoreUiR.string.vod_sub_option),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.padding(polarisVs(10)),
                    )
                    // 字幕来源
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(polarisVs(4)),
                    ) {
                        SubtitleSourceButton(
                            stringResource(CoreUiR.string.vod_sub_int),
                            Modifier.weight(1f),
                        ) {
                            close()
                            internalSubtitleListener?.invoke()
                        }
                        SubtitleSourceButton(
                            stringResource(CoreUiR.string.vod_sub_ext),
                            Modifier.weight(1f),
                        ) {
                            close()
                            pickExternalListener?.invoke()
                        }
                        SubtitleSourceButton(
                            stringResource(CoreUiR.string.vod_sub_remote),
                            Modifier.weight(1f),
                        ) {
                            close()
                            searchSubtitleListener?.invoke()
                        }
                        SubtitleSourceButton(
                            stringResource(CoreUiR.string.vod_sub_close),
                            Modifier.weight(1f),
                        ) {
                            close()
                            subtitleSelectedListener?.invoke(TrackInfoBean.INVALID_TRACK_ID)
                        }
                    }
                    Spacer(Modifier.height(polarisVs(5)))
                    SubtitleStepperRow(
                        label = stringResource(CoreUiR.string.sub_size),
                        value = textSize.toString(),
                        onMinus = { changeTextSize(-SIZE_STEP) },
                        onPlus = { changeTextSize(SIZE_STEP) },
                    )
                    SubtitleStepperRow(
                        label = stringResource(CoreUiR.string.subtitle_font_color),
                        value = textColorNames[textColorIndex],
                        onMinus = { changeTextColor(-1) },
                        onPlus = { changeTextColor(1) },
                    )
                    SubtitleStepperRow(
                        label = stringResource(CoreUiR.string.subtitle_stroke_color),
                        value = strokeColorNames[strokeColorIndex],
                        onMinus = { changeStrokeColor(-1) },
                        onPlus = { changeStrokeColor(1) },
                    )
                    SubtitleStepperRow(
                        label = stringResource(CoreUiR.string.subtitle_font_weight),
                        value = boldNames[boldIndex],
                        onMinus = { changeBold(-1) },
                        onPlus = { changeBold(1) },
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth().height(polarisVs(45)),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = stringResource(CoreUiR.string.subtitle_preview),
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.width(polarisVs(110)),
                        )
                        Box(
                            modifier = Modifier
                                .width(polarisVs(180))
                                .clip(RoundedCornerShape(6.dp))
                                .background(Color(SubtitleHelper.getStrokeColor()))
                                .padding(horizontal = 4.dp, vertical = 2.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = SubtitleHelper.getStylePreviewText(hostContext),
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = if (SubtitleHelper.getTextBold() == Typeface.BOLD) {
                                    FontWeight.Bold
                                } else FontWeight.Normal,
                                color = Color(SubtitleHelper.getTextColor()),
                                textAlign = TextAlign.Center,
                            )
                        }
                    }
                    SubtitleStepperRow(
                        label = stringResource(CoreUiR.string.subtitle_offset),
                        value = formatTimeText(timeDelay),
                        onMinus = { changeTimeDelay(-TIME_STEP) },
                        onPlus = { changeTimeDelay(TIME_STEP) },
                    )
                    Spacer(Modifier.height(polarisVs(5)))
                    PolarisDialogButton(
                        text = stringResource(CoreUiR.string.subtitle_restore),
                        height = polarisVs(36),
                        modifier = Modifier.width(polarisVs(160)),
                    ) { resetSettings() }
                }
            }
        }
    }

    private fun changeTextSize(step: Int) {
        val newSize = (textSize + step).coerceIn(MIN_TEXT_SIZE, MAX_TEXT_SIZE)
        textSize = newSize
        SubtitleHelper.setTextSize(newSize)
        textSizeListener?.invoke(newSize)
        styleChangeListener?.invoke()
    }

    private fun changeTextColor(delta: Int) {
        val colors = SubtitleHelper.TEXT_COLORS
        textColorIndex = (textColorIndex + delta + colors.size) % colors.size
        SubtitleHelper.setTextColor(colors[textColorIndex])
        styleChangeListener?.invoke()
    }

    private fun changeStrokeColor(delta: Int) {
        val colors = SubtitleHelper.STROKE_COLORS
        strokeColorIndex = (strokeColorIndex + delta + colors.size) % colors.size
        SubtitleHelper.setStrokeColor(colors[strokeColorIndex])
        styleChangeListener?.invoke()
    }

    private fun changeBold(delta: Int) {
        boldIndex = (boldIndex + delta + BOLD_VALUES.size) % BOLD_VALUES.size
        SubtitleHelper.setTextBold(BOLD_VALUES[boldIndex])
        styleChangeListener?.invoke()
    }

    private fun changeTimeDelay(step: Double) {
        timeDelay = (timeDelay + step).coerceIn(-MAX_TIME_DELAY, MAX_TIME_DELAY)
        SubtitleHelper.setTimeDelay((timeDelay * 1000).roundToInt())
        timeDelayListener?.invoke((step * 1000).roundToInt())
    }

    private fun resetSettings() {
        SubtitleHelper.resetSettings(context)
        textSize = SubtitleHelper.getTextSize(context)
        textColorIndex = SubtitleHelper.getTextColorIndex()
        strokeColorIndex = SubtitleHelper.getStrokeColorIndex()
        boldIndex = currentBoldIndex()
        timeDelay = 0.0
        textSizeListener?.invoke(textSize)
        styleChangeListener?.invoke()
        timeDelayListener?.invoke(0)
    }

    private fun currentBoldIndex(): Int {
        val bold = SubtitleHelper.getTextBold()
        for (i in BOLD_VALUES.indices) {
            if (BOLD_VALUES[i] == bold) return i
        }
        return 0
    }

    private fun formatTimeText(time: Double): String = when {
        time == 0.0 -> hostContext.getString(CoreUiR.string.play_delay_seconds, "0")
        time > 0 -> hostContext.getString(CoreUiR.string.play_delay_plus_seconds, time.toString())
        else -> hostContext.getString(CoreUiR.string.play_delay_seconds, time.toString())
    }

    @androidx.compose.runtime.Composable
    private fun SubtitleSourceButton(
        text: String,
        modifier: Modifier = Modifier,
        onClick: () -> Unit,
    ) {
        PolarisDialogButton(text = text, height = polarisVs(36), modifier = modifier, onClick = onClick)
    }

    @androidx.compose.runtime.Composable
    private fun SubtitleStepperRow(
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
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface,
                textAlign = TextAlign.Center,
                modifier = Modifier.width(polarisVs(110)),
            )
            Spacer(Modifier.weight(1f))
            // - / 值 / + 固定宽度居中，与弹幕设置保持一致
            Row(
                modifier = Modifier.width(polarisVs(190)),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                StepButton("-", onMinus)
                Spacer(Modifier.width(polarisVs(6)))
                Text(
                    text = value,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.width(polarisVs(64)),
                )
                Spacer(Modifier.width(polarisVs(6)))
                StepButton("+", onPlus)
            }
        }
    }

    @androidx.compose.runtime.Composable
    private fun StepButton(text: String, onClick: () -> Unit) {
        PolarisDialogButton(
            text = text,
            height = polarisVs(36),
            modifier = Modifier.width(polarisVs(40)),
            onClick = onClick,
        )
    }

    private companion object {
        const val MIN_TEXT_SIZE = 10
        const val MAX_TEXT_SIZE = 60
        const val SIZE_STEP = 2
        const val MAX_TIME_DELAY = 10.0
        const val TIME_STEP = 0.5

        val BOLD_VALUES = intArrayOf(Typeface.NORMAL, Typeface.BOLD)
    }
}
