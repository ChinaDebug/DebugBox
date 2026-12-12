package com.tvbox.kotlin.feature.play.ui

import android.content.Context
import android.graphics.Color as AndroidColor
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.getValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.tvbox.kotlin.core.common.bean.VodInfo
import com.tvbox.kotlin.core.design.focus.polarisFocus
import com.tvbox.kotlin.core.ui.R as CoreUiR
import com.tvbox.kotlin.core.ui.dialog.compose.PolarisComposeDialog
import com.tvbox.kotlin.core.ui.dialog.compose.PolarisDialogButton
import com.tvbox.kotlin.core.ui.dialog.compose.PolarisDialogCard
import com.tvbox.kotlin.core.ui.dialog.compose.polarisVs
import java.util.Collections

/**
 * 选集弹窗（Compose 版）：
 * - 顶部横排线路，点击切换剧集列表；
 * - 下方 6 列剧集网格，当前播放集高亮；
 * - 倒序按钮反转剧集顺序；点击剧集回调 (flag, episodeIndex)。
 * 尺寸同 dialog_play_episode（vs_1200 x vs_700）。
 */
class PlayEpisodeDialog(
    context: Context,
    private val vodInfo: VodInfo,
    private val currentFlag: String?,
    private val currentEpisodeIndex: Int,
) : PolarisComposeDialog(context) {

    private var episodeSelectedListener: ((flag: String, episodeIndex: Int) -> Unit)? = null
    private var reverseListener: (() -> Unit)? = null
    private var themeColor: Int = AndroidColor.WHITE

    private var displayFlag by mutableStateOf(currentFlag ?: "")
    private val displaySeries = mutableStateListOf<VodInfo.VodSeries>()
    private val indexMapping = mutableStateListOf<Int>()
    private var selectedEpisodeIndex by mutableIntStateOf(currentEpisodeIndex)

    private val flags: List<VodInfo.VodSeriesFlag> = vodInfo.seriesFlags ?: emptyList()

    fun setThemeColor(color: Int): PlayEpisodeDialog {
        themeColor = color
        return this
    }

    fun onEpisodeSelected(listener: (flag: String, episodeIndex: Int) -> Unit): PlayEpisodeDialog {
        episodeSelectedListener = listener
        return this
    }

    fun onReverse(listener: () -> Unit): PlayEpisodeDialog {
        reverseListener = listener
        return this
    }

    init {
        if (displayFlag.isEmpty()) displayFlag = flags.firstOrNull()?.name ?: ""
        refreshSeries(displayFlag)

        setDialogContent { close ->
            val accent = if (themeColor == AndroidColor.WHITE) {
                MaterialTheme.colorScheme.primary
            } else {
                Color(themeColor)
            }
            val gridState = rememberLazyGridState()
            val selectedRequester = remember { FocusRequester() }
            LaunchedEffect(displayFlag, selectedEpisodeIndex) {
                if (displaySeries.isNotEmpty()) {
                    runCatching { gridState.scrollToItem(selectedEpisodeIndex) }
                    withFrameNanos { }
                    runCatching { selectedRequester.requestFocus() }
                }
            }
            // 竖屏屏幕窄，6 列会把长集名压成省略号，减少到 4 列
            val configuration = LocalConfiguration.current
            val spanCount = if (configuration.screenWidthDp < configuration.screenHeightDp) {
                PORTRAIT_SPAN_COUNT
            } else {
                GRID_SPAN_COUNT
            }
            PolarisDialogCard(maxWidth = polarisVs(1200), contentPadding = polarisVs(30)) {
                Column(Modifier.fillMaxWidth().height(polarisVs(620))) {
                    // 标题栏：标题居中，倒序/关闭固定在右侧
                    Box(
                        modifier = Modifier.fillMaxWidth(),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = vodInfo.name ?: "选集",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = accent,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            textAlign = TextAlign.Center,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = polarisVs(310)),
                        )
                        Row(
                            modifier = Modifier.align(Alignment.CenterEnd),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            PolarisDialogButton(
                                text = stringResource(CoreUiR.string.det_sort_reverse),
                                modifier = Modifier.width(polarisVs(150)),
                            ) { handleReverse() }
                            Spacer(Modifier.width(polarisVs(15)))
                            PolarisDialogButton(
                                text = stringResource(CoreUiR.string.vod_sub_close),
                                modifier = Modifier.width(polarisVs(130)),
                            ) { close() }
                        }
                    }
                    Spacer(Modifier.height(polarisVs(10)))
                    // 线路横排
                    LazyRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(polarisVs(10)),
                    ) {
                        items(flags) { flag ->
                            val name = flag.name ?: ""
                            FlagChip(
                                text = name,
                                selected = name == displayFlag,
                                accent = accent,
                            ) { switchFlag(name) }
                        }
                    }
                    Spacer(Modifier.height(polarisVs(10)))
                    // 剧集网格：竖屏窄屏减少列数，避免「第xx集」这类集名被省略
                    LazyVerticalGrid(
                        columns = GridCells.Fixed(spanCount),
                        state = gridState,
                        modifier = Modifier.weight(1f).fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(polarisVs(10)),
                        verticalArrangement = Arrangement.spacedBy(polarisVs(10)),
                    ) {
                        itemsIndexed(displaySeries) { index, series ->
                            EpisodeCell(
                                text = series.name ?: "",
                                selected = index == selectedEpisodeIndex,
                                accent = accent,
                                focusRequester = if (index == selectedEpisodeIndex) {
                                    selectedRequester
                                } else null,
                            ) { handleEpisodeClick(index, close) }
                        }
                    }
                }
            }
        }
    }

    /** 切换线路并刷新剧集列表 */
    private fun switchFlag(flag: String) {
        displayFlag = flag
        refreshSeries(flag)
    }

    /** 重新构建 displaySeries 与索引映射，保留原始顺序 */
    private fun refreshSeries(flag: String) {
        displaySeries.clear()
        indexMapping.clear()
        val original = vodInfo.seriesMap?.get(flag) ?: emptyList()
        original.forEachIndexed { index, series ->
            displaySeries.add(series)
            indexMapping.add(index)
        }
        selectedEpisodeIndex = if (flag == currentFlag) currentEpisodeIndex else 0
        if (selectedEpisodeIndex >= displaySeries.size) selectedEpisodeIndex = 0
    }

    /** 倒序：交换 displaySeries 与 indexMapping，并重新计算选中位置 */
    private fun handleReverse() {
        Collections.reverse(displaySeries)
        Collections.reverse(indexMapping)
        val originalIndex = if (displayFlag == currentFlag) currentEpisodeIndex else -1
        selectedEpisodeIndex = if (originalIndex >= 0) {
            indexMapping.indexOf(originalIndex).let { if (it >= 0) it else 0 }
        } else {
            0
        }
        reverseListener?.invoke()
    }

    /** 选中剧集，回调真实索引 */
    private fun handleEpisodeClick(displayIndex: Int, close: () -> Unit) {
        if (displayIndex < 0 || displayIndex >= indexMapping.size) return
        val realIndex = indexMapping[displayIndex]
        selectedEpisodeIndex = displayIndex
        episodeSelectedListener?.invoke(displayFlag, realIndex)
        close()
    }

    @androidx.compose.runtime.Composable
    private fun FlagChip(text: String, selected: Boolean, accent: Color, onClick: () -> Unit) {
        val shape = RoundedCornerShape(10.dp)
        var focused by remember { mutableStateOf(false) }
        // 选中只换背景/文字色，聚焦只保留一层白描边，避免红框+白框叠加
        val background = when {
            focused -> accent.copy(alpha = 0.35f)
            selected -> accent.copy(alpha = 0.20f)
            else -> MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f)
        }
        Box(
            modifier = Modifier
                .height(polarisVs(50))
                .clip(shape)
                .background(background, shape)
                .onFocusChanged { focused = it.isFocused }
                .polarisFocus(shape = shape, scale = 1.0f, onClick = onClick)
                .padding(horizontal = polarisVs(20)),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = text,
                style = MaterialTheme.typography.bodyMedium,
                color = if (selected) accent else MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }

    @androidx.compose.runtime.Composable
    private fun EpisodeCell(
        text: String,
        selected: Boolean,
        accent: Color,
        focusRequester: FocusRequester?,
        onClick: () -> Unit,
    ) {
        val shape = RoundedCornerShape(8.dp)
        var focused by remember { mutableStateOf(false) }
        val background = when {
            focused -> accent.copy(alpha = 0.35f)
            selected -> accent
            else -> MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f)
        }
        val contentColor = if (selected) Color.White else MaterialTheme.colorScheme.onSurface
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = polarisVs(50))
                .clip(shape)
                .background(background, shape)
                .onFocusChanged { focused = it.isFocused }
                .then(if (focusRequester != null) Modifier.focusRequester(focusRequester) else Modifier)
                .polarisFocus(shape = shape, scale = 1.0f, onClick = onClick)
                .padding(horizontal = polarisVs(10)),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = text,
                style = MaterialTheme.typography.bodySmall,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                color = contentColor,
                textAlign = TextAlign.Center,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }

    private companion object {
        const val GRID_SPAN_COUNT = 6
        const val PORTRAIT_SPAN_COUNT = 4
    }
}
