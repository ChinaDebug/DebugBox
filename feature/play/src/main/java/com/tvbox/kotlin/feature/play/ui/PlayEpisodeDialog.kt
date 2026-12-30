package com.tvbox.kotlin.feature.play.ui

import android.content.Context
import android.graphics.Color as AndroidColor
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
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
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.tvbox.kotlin.core.common.bean.VodInfo
import com.tvbox.kotlin.core.common.bean.episodeGroupSize
import com.tvbox.kotlin.core.design.component.PolarisChip
import com.tvbox.kotlin.core.design.component.polarisGlass
import com.tvbox.kotlin.core.design.focus.polarisFocus
import com.tvbox.kotlin.core.ui.R as CoreUiR
import com.tvbox.kotlin.core.ui.dialog.compose.PolarisComposeDialog
import com.tvbox.kotlin.core.ui.dialog.compose.PolarisDialogInitialFocus
import com.tvbox.kotlin.core.ui.dialog.compose.polarisGlassSurfaceColor
import com.tvbox.kotlin.core.ui.dialog.compose.polarisVs
import kotlinx.coroutines.delay

/**
 * 选集面板（Compose 版）：从控制栏快捷入口唤出，贴在播放画面右侧，不带片名标题。
 * - 线路与排序标签沿用详情页分组区排版，切线路只刷新列表不换源；
 * - 面板高度按集数行数自适应，超过屏幕 78% 后由网格内部滚动；
 * - 4 列剧集网格，当前播放集高亮并作为初始焦点；点击回调 (flag, episodeIndex)。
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
    /** 当前是否倒序展示：与播放数据共用同一排序标记，seriesMap 本身已按展示顺序排列 */
    private var sortReversed by mutableStateOf(vodInfo.reverseSort)
    /** 上次观察到的真实播放线路/集：仅在其变化时把浏览态复位，避免浏览切线路被轮询拉回 */
    private var observedLiveFlag: String = vodInfo.playFlag ?: ""
    private var observedLiveIndex: Int = vodInfo.playEpisodeIndex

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
        val initIndex = if (displayFlag == vodInfo.playFlag) vodInfo.playEpisodeIndex else currentEpisodeIndex
        refreshSeries(displayFlag, initIndex)

        setDialogContent { close ->
            val accent = if (themeColor == AndroidColor.WHITE) {
                MaterialTheme.colorScheme.primary
            } else {
                Color(themeColor)
            }
            val gridState = rememberLazyGridState()
            // 线路与分组为横向滚动条：高亮项滚到偏中位置，左右都保留可见邻项；
            // 旋转后窗口尺寸变化需要重新校正滚动位置
            val orientation = LocalConfiguration.current.orientation
            val flagListState = rememberLazyListState()
            val currentFlagIndex = remember(displayFlag, flags) {
                flags.indexOfFirst { (it.name ?: "") == displayFlag }
            }
            LaunchedEffect(currentFlagIndex, orientation) {
                if (currentFlagIndex >= 0) {
                    withFrameNanos { }
                    val viewport = flagListState.layoutInfo.let { it.viewportEndOffset - it.viewportStartOffset }
                    val offset = if (viewport > 0) -viewport / 3 else 0
                    runCatching { flagListState.animateScrollToItem(currentFlagIndex, offset) }
                }
            }
            val groupListState = rememberLazyListState()
            val selectedRequester = remember { FocusRequester() }
            // 列数按最长集名自适应，保证集名完整显示，规则与详情页集数区一致
            val textMeasurer = rememberTextMeasurer()
            val itemTextStyle = MaterialTheme.typography.bodySmall
            val density = LocalDensity.current
            val longestNameWidth = remember(displayFlag) {
                var maxPx = 0
                displaySeries.forEach { item ->
                    val name = item.name
                    if (!name.isNullOrEmpty()) {
                        val width = textMeasurer.measure(name, itemTextStyle, maxLines = 1).size.width
                        if (width > maxPx) maxPx = width
                    }
                }
                with(density) { maxPx.toDp().value }
            }
            val panelWidth = polarisVs(480)
            val horizontalPadding = polarisVs(12)
            val columns = adaptiveEpisodeSpan(
                neededCellWidth = longestNameWidth + EPISODE_TEXT_PADDING,
                availableWidth = panelWidth.value - horizontalPadding.value * 2,
                spacing = CELL_GAP.value,
                max = MAX_EPISODE_COLUMNS,
            )
            val groupEntryRequester = remember { FocusRequester() }
            val groupCount = remember(displaySeries.size) { episodeGroupSize(displaySeries.size) }
            val groupTotal = if (displaySeries.isEmpty()) {
                0
            } else {
                (displaySeries.size + groupCount - 1) / groupCount
            }
            var groupIndex by remember {
                // 初始直接定位到当前播放集所在分组，避免首帧先落在第 1 组再跳转
                mutableIntStateOf(
                    (selectedEpisodeIndex / groupCount.coerceAtLeast(1))
                        .coerceIn(0, (groupTotal - 1).coerceAtLeast(0))
                )
            }
            val selectedGroup = selectedEpisodeIndex / groupCount.coerceAtLeast(1)
            LaunchedEffect(groupIndex, groupTotal, orientation) {
                if (groupTotal > 0) {
                    withFrameNanos { }
                    val viewport = groupListState.layoutInfo.let { it.viewportEndOffset - it.viewportStartOffset }
                    val offset = if (viewport > 0) -viewport / 3 else 0
                    runCatching {
                        groupListState.animateScrollToItem(
                            groupIndex.coerceIn(0, groupTotal - 1),
                            offset,
                        )
                    }
                }
            }
            // 分组跟随当前播放集：切线路、正倒序或外部换集后自动落到对应分组
            LaunchedEffect(displayFlag, selectedEpisodeIndex, groupTotal) {
                if (groupTotal <= 0) return@LaunchedEffect
                val target = selectedGroup.coerceIn(0, groupTotal - 1)
                if (target != groupIndex) groupIndex = target
            }
            val groupStart = (groupIndex * groupCount).coerceAtMost(displaySeries.size)
            val groupEnd = (groupStart + groupCount).coerceAtMost(displaySeries.size)
            val groupItems = displaySeries.subList(groupStart, groupEnd).toList()
            // 面板打开期间真实播放可能自动续播或外部切集：仅在真实态变化时复位浏览位置，
            // 用户主动浏览其它线路/集时不打断
            LaunchedEffect(Unit) {
                while (true) {
                    val liveFlag = vodInfo.playFlag ?: ""
                    val liveIndex = vodInfo.playEpisodeIndex
                    if (liveFlag.isNotEmpty() &&
                        (liveFlag != observedLiveFlag || liveIndex != observedLiveIndex)
                    ) {
                        observedLiveFlag = liveFlag
                        observedLiveIndex = liveIndex
                        if (displayFlag != liveFlag) {
                            displayFlag = liveFlag
                            refreshSeries(liveFlag, liveIndex)
                        } else {
                            selectedEpisodeIndex = liveIndex.coerceIn(
                                0,
                                (displaySeries.size - 1).coerceAtLeast(0),
                            )
                        }
                        groupIndex = (selectedEpisodeIndex / groupCount.coerceAtLeast(1))
                            .coerceIn(0, (groupTotal - 1).coerceAtLeast(0))
                    }
                    delay(400)
                }
            }
            LaunchedEffect(displayFlag, selectedEpisodeIndex, groupIndex) {
                if (groupItems.isEmpty()) return@LaunchedEffect
                val localIndex = (selectedEpisodeIndex - groupStart).coerceIn(0, groupItems.lastIndex)
                runCatching { gridState.scrollToItem(localIndex) }
                withFrameNanos { }
                runCatching { selectedRequester.requestFocus() }
            }
            // 浏览非当前集所在分组时，焦点落到该分组首项，避免遥控焦点丢失
            LaunchedEffect(groupIndex) {
                if (groupTotal <= 0 || groupIndex == selectedGroup) return@LaunchedEffect
                withFrameNanos { }
                runCatching { groupEntryRequester.requestFocus() }
            }
            // 窗口获取焦点后遥控才进入 Compose，此前请求的焦点会被根节点复位
            PolarisDialogInitialFocus(selectedRequester)
            // 面板高度按当前分组行数计算，超过屏幕 78% 后由网格内部滚动
            val verticalPadding = polarisVs(12)
            val rowCount = ((groupItems.size + columns - 1) / columns).coerceAtLeast(1)
            val contentHeight = verticalPadding * 2 + CHIP_HEIGHT * 2 + CHIP_GAP * 2 +
                CELL_HEIGHT * rowCount + CELL_GAP * (rowCount - 1)
            val maxHeight = LocalConfiguration.current.screenHeightDp.dp * 0.78f
            val panelHeight = contentHeight.coerceAtMost(maxHeight)
            val shape = RoundedCornerShape(polarisVs(20))
            Box(
                Modifier
                    .fillMaxSize()
                    .padding(
                        top = polarisVs(20),
                        bottom = polarisVs(20),
                        end = polarisVs(20),
                    ),
                contentAlignment = Alignment.CenterEnd,
            ) {
                Surface(
                    modifier = Modifier
                        .height(panelHeight)
                        .width(panelWidth)
                        // 玻璃底：面板半透明，播放画面保持可见
                        .polarisGlass(
                            shape = shape,
                            alpha = 0.05f,
                            borderAlpha = 0.55f,
                            tint = polarisGlassSurfaceColor(),
                        )
                        // 吞掉面板内的点击，避免穿透遮罩误关闭
                        .pointerInput(Unit) { detectTapGestures { } },
                    shape = shape,
                    color = Color.Transparent,
                ) {
                    Column(Modifier.padding(horizontal = horizontalPadding, vertical = verticalPadding)) {
                        // 线路：横排，高亮项自动滚入可视区
                        LazyRow(
                            state = flagListState,
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(CHIP_GAP),
                        ) {
                            items(flags) { flag ->
                                val name = flag.name ?: ""
                                PolarisChip(
                                    text = name,
                                    selected = name == displayFlag,
                                    height = CHIP_HEIGHT,
                                    onClick = { switchFlag(name) },
                                )
                            }
                        }
                        Spacer(Modifier.height(CHIP_GAP))
                        // 排序开关在左、集数分组区间在后，与详情页分组区一致
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            PolarisChip(
                                text = stringResource(
                                    if (sortReversed) CoreUiR.string.det_sort_reverse
                                    else CoreUiR.string.det_sort_normal
                                ),
                                selected = sortReversed,
                                height = CHIP_HEIGHT,
                                // 最小宽度而非固定宽度：字号放大后按内容撑开，避免排序文案被裁切
                                modifier = Modifier.widthIn(min = SORT_CHIP_WIDTH),
                                onClick = { handleReverse() },
                            )
                            if (groupTotal > 1) {
                                Spacer(Modifier.width(CHIP_GAP))
                                LazyRow(
                                    state = groupListState,
                                    modifier = Modifier.weight(1f),
                                    horizontalArrangement = Arrangement.spacedBy(CHIP_GAP),
                                ) {
                                    items((0 until groupTotal).toList()) { index ->
                                        val start = index * groupCount
                                        val end = (start + groupCount).coerceAtMost(displaySeries.size)
                                        PolarisChip(
                                            text = if (sortReversed) {
                                                "${displaySeries.size - start}-${displaySeries.size - end + 1}"
                                            } else {
                                                "${start + 1}-$end"
                                            },
                                            selected = index == groupIndex,
                                            height = CHIP_HEIGHT,
                                            onClick = { groupIndex = index },
                                        )
                                    }
                                }
                            }
                        }
                        Spacer(Modifier.height(CHIP_GAP))
                        // 侧栏较窄，固定 4 列，保证「第xx集」这类集名不被省略
                        LazyVerticalGrid(
                            columns = GridCells.Fixed(columns),
                            state = gridState,
                            modifier = Modifier.weight(1f).fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(CELL_GAP),
                            verticalArrangement = Arrangement.spacedBy(CELL_GAP),
                        ) {
                            itemsIndexed(groupItems) { index, series ->
                                val absolute = groupStart + index
                                EpisodeCell(
                                    text = series.name ?: "",
                                    selected = absolute == selectedEpisodeIndex,
                                    accent = accent,
                                    focusRequester = when {
                                        absolute == selectedEpisodeIndex -> selectedRequester
                                        index == 0 && groupIndex != selectedGroup -> groupEntryRequester
                                        else -> null
                                    },
                                ) { handleEpisodeClick(absolute, close) }
                            }
                        }
                    }
                }
            }
        }
    }

    /** 切换浏览线路：只更新面板展示，不改变真实播放数据，按共用规则定位同一集 */
    private fun switchFlag(flag: String) {
        if (flag == displayFlag) return
        val fromFlag = displayFlag
        displayFlag = flag
        sortReversed = vodInfo.reverseSort
        // 与详情页共用同一套集匹配规则，保证跨线路切到同名/同集数/同位置集
        refreshSeries(flag, vodInfo.findEpisodeIndexInFlag(fromFlag, selectedEpisodeIndex, flag))
    }

    /**
     * 按播放数据当前顺序重建列表。
     *
     * seriesMap 已被详情页/播放器的正倒序操作物理反转，这里直接采用，
     * 不能按 sortReversed 再反转一次，否则会与详情页的集数顺序相反。
     */
    private fun refreshSeries(flag: String, targetIndex: Int) {
        displaySeries.clear()
        indexMapping.clear()
        val original = vodInfo.seriesMap?.get(flag) ?: emptyList()
        original.forEachIndexed { index, series ->
            displaySeries.add(series)
            indexMapping.add(index)
        }
        selectedEpisodeIndex = targetIndex.coerceIn(0, (displaySeries.size - 1).coerceAtLeast(0))
        if (selectedEpisodeIndex >= displaySeries.size) selectedEpisodeIndex = 0
    }

    /** 切换正/倒序：交给播放数据统一反转，面板按反转后的顺序重建并保持当前集 */
    private fun handleReverse() {
        if (displaySeries.size < 2) return
        val anchor = indexMapping.getOrNull(selectedEpisodeIndex) ?: 0
        val newIndex = displaySeries.size - 1 - anchor
        reverseListener?.invoke()
        // 排序会同步翻转真实播放集索引（仍是同一集），刷新观察值避免轮询误判为播放变化
        observedLiveFlag = vodInfo.playFlag ?: ""
        observedLiveIndex = vodInfo.playEpisodeIndex
        sortReversed = vodInfo.reverseSort
        refreshSeries(displayFlag, newIndex)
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
                .height(CELL_HEIGHT)
                .clip(shape)
                .background(background, shape)
                .onFocusChanged { focused = it.isFocused }
                .then(if (focusRequester != null) Modifier.focusRequester(focusRequester) else Modifier)
                .polarisFocus(
                    shape = shape,
                    scale = 1.0f,
                    // 聚焦底色由本组件自行绘制，关闭统一底色避免双层提亮
                    focusBackground = Color.Transparent,
                    onClick = onClick,
                )
                .padding(horizontal = polarisVs(8)),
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
        /** 侧栏可用宽度内的列数上限 */
        const val MAX_EPISODE_COLUMNS = 6
        /** 集数按钮内文字左右留白（含测量余量） */
        const val EPISODE_TEXT_PADDING = 16f
        /** 线路/排序标签与集数格子尺寸，与详情页分组区保持一致 */
        val CHIP_HEIGHT = 28.dp
        val SORT_CHIP_WIDTH = 56.dp
        val CHIP_GAP = 8.dp
        val CELL_HEIGHT = 38.dp
        val CELL_GAP = 8.dp
    }
}

/**
 * 在 [max] 列范围内选能完整容纳最长集名的最大列数，
 * 单列仍放不下时退回 1 列，由聚焦跑马灯补全集名。
 */
private fun adaptiveEpisodeSpan(
    neededCellWidth: Float,
    availableWidth: Float,
    spacing: Float,
    max: Int,
): Int {
    for (columns in max downTo 1) {
        val cell = (availableWidth - spacing * (columns - 1)) / columns
        if (cell >= neededCellWidth) return columns
    }
    return 1
}
