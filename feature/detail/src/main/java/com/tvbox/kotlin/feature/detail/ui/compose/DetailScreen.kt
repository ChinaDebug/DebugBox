package com.tvbox.kotlin.feature.detail.ui.compose

import android.app.Activity
import android.view.ViewTreeObserver
import android.content.Context
import android.content.ContextWrapper
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.withFrameNanos
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import com.tvbox.kotlin.core.common.bean.VodInfo
import com.tvbox.kotlin.core.common.bean.episodeGroupSize
import com.tvbox.kotlin.core.common.util.DeviceUtils
import com.tvbox.kotlin.core.design.component.PolarisActionButton
import com.tvbox.kotlin.core.design.component.PolarisAsyncImage
import com.tvbox.kotlin.core.design.component.PolarisButtonVariant
import com.tvbox.kotlin.core.design.component.PolarisChip
import com.tvbox.kotlin.core.design.component.PolarisEmpty
import com.tvbox.kotlin.core.design.component.PolarisError
import com.tvbox.kotlin.core.design.component.PolarisImmersiveBackdrop
import com.tvbox.kotlin.core.design.component.PolarisLoading
import com.tvbox.kotlin.core.design.component.PolarisPreviewMask
import com.tvbox.kotlin.core.design.component.PolarisWallpaperBackdrop
import com.tvbox.kotlin.core.design.component.rememberPosterRegionLuminances
import com.tvbox.kotlin.core.design.component.polarisMarquee
import com.tvbox.kotlin.core.design.focus.polarisFocus
import com.tvbox.kotlin.core.design.icon.PolarisIcons
import com.tvbox.kotlin.core.design.scaffold.rememberStableStatusBarTopPx
import com.tvbox.kotlin.core.design.window.LocalWindowSize
import com.tvbox.kotlin.core.design.window.PolarisWindowSize
import com.tvbox.kotlin.core.ui.R as uiR
import com.tvbox.kotlin.feature.detail.R
import com.tvbox.kotlin.feature.detail.ui.LoadState
import kotlin.math.roundToInt

/**
 * 详情页 Compose 界面。
 *
 * 预览播放器是 View 内核，通过 [previewHost] 注入；宿主始终位于同一个组合槽位，
 * 窗口态与全屏态只改变其偏移与尺寸，避免 Fragment 容器被重建。
 */
@Composable
fun DetailScreen(
    loadState: LoadState,
    info: VodInfo?,
    posterPic: String?,
    selectedFlag: String?,
    selectedEpisode: Int,
    collected: Boolean,
    sortReversed: Boolean,
    showPreview: Boolean,
    fullScreen: Boolean,
    previewHost: @Composable (Modifier) -> Unit,
    onToggleFullScreen: () -> Unit,
    onBack: () -> Unit,
    onToggleCollect: () -> Unit,
    onToggleSort: () -> Unit,
    onQuickSearch: () -> Unit,
    onPush: () -> Unit,
    onShowDesc: () -> Unit,
    onCopyUrl: () -> Unit,
    onSelectFlag: (String) -> Unit,
    onSelectEpisode: (Int) -> Unit,
    onRetry: () -> Unit,
) {
    ApplyImmersive(fullScreen)
    var previewBounds by remember { mutableStateOf<Rect?>(null) }
    val density = LocalDensity.current
    // 竖屏顶部避让的稳定值：退出全屏时系统栏以动画显示，insets 会被逐帧更新，
    // 预览窗会跟着上下移动；统一取「状态栏可见」的稳定高度，位置一次到位
    val stableStatusTop = rememberStableStatusBarTopPx()
    // 遥控焦点入口：加载完成后聚焦首个操作按钮，保证 D-pad 可直接导航
    val playFocusRequester = remember { FocusRequester() }
    LaunchedEffect(loadState) {
        if (loadState == LoadState.SUCCESS) {
            kotlinx.coroutines.delay(150)
            runCatching { playFocusRequester.requestFocus() }
        }
    }

    Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        if (!fullScreen) {
            val portraitLayout = LocalConfiguration.current.let {
                it.screenWidthDp < it.screenHeightDp
            }
            // 横屏系统栏已隐藏，只避让左右挖孔；页面内容本身有 24dp 水平留白，
            // 先扣除再避让，避免安全区与留白叠加导致内容离屏幕边缘过远
            val landscapeSideInsets = run {
                val density = LocalDensity.current
                val layoutDirection = LocalLayoutDirection.current
                val trim = with(density) { 24.dp.roundToPx() }
                val horizontalCutout = WindowInsets.displayCutout.only(WindowInsetsSides.Horizontal)
                WindowInsets(
                    left = (horizontalCutout.getLeft(density, layoutDirection) - trim).coerceAtLeast(0),
                    top = 0,
                    right = (horizontalCutout.getRight(density, layoutDirection) - trim).coerceAtLeast(0),
                    bottom = 0,
                )
            }
            Column(
                Modifier
                    .fillMaxSize()
                    // 页面内容必须绘制在背景遮罩层之上
                    .zIndex(1f)
                    .windowInsetsPadding(
                        // 竖屏避让状态栏与顶部挖孔；横屏只避让左右挖孔，壁纸背景仍铺满
                        if (portraitLayout) {
                            val layoutDirection = LocalLayoutDirection.current
                            val systemBars = WindowInsets.systemBars
                            WindowInsets(
                                left = systemBars.getLeft(density, layoutDirection),
                                top = stableStatusTop,
                                right = systemBars.getRight(density, layoutDirection),
                                bottom = systemBars.getBottom(density),
                            ).union(WindowInsets.displayCutout.only(WindowInsetsSides.Top))
                        } else {
                            landscapeSideInsets
                        }
                    )
                    // 移除左上角标题后补足与状态栏的呼吸间距
                    .padding(top = 8.dp)
            ) {
                when (loadState) {
                    LoadState.LOADING, LoadState.IDLE -> PolarisLoading(modifier = Modifier.weight(1f))
                    LoadState.ERROR -> PolarisError(
                        message = stringResource(R.string.detail_empty),
                        modifier = Modifier.weight(1f),
                        onRetry = onRetry,
                    )
                    LoadState.EMPTY -> PolarisEmpty(
                        title = stringResource(R.string.detail_empty),
                        modifier = Modifier.weight(1f),
                    )
                    LoadState.SUCCESS -> {
                        if (info == null) {
                            PolarisLoading(modifier = Modifier.weight(1f))
                        } else {
                            DetailBody(
                                info = info,
                                posterPic = posterPic,
                                selectedFlag = selectedFlag,
                                selectedEpisode = selectedEpisode,
                                collected = collected,
                                sortReversed = sortReversed,
                                showPreview = showPreview,
                                onPreviewBounds = { previewBounds = if (showPreview) it else null },
                                onPlayOrFullscreen = onToggleFullScreen,
                                onToggleCollect = onToggleCollect,
                                onToggleSort = onToggleSort,
                                onQuickSearch = onQuickSearch,
                                onPush = onPush,
                                onShowDesc = onShowDesc,
                                onCopyUrl = onCopyUrl,
                                onSelectFlag = onSelectFlag,
                                onSelectEpisode = onSelectEpisode,
                                playFocusRequester = playFocusRequester,
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }
                }
            }
        }

        // 预览播放器宿主：始终同一槽位，窗口态按占位区偏移，全屏态铺满
        val hostModifier = when {
            fullScreen -> Modifier.fillMaxSize()
            previewBounds != null -> {
                val b = previewBounds!!
                Modifier
                    .offset { IntOffset(b.left.roundToInt(), b.top.roundToInt()) }
                    .size(
                        width = with(density) { b.width.toDp() },
                        height = with(density) { b.height.toDp() },
                    )
            }
            // 海报模式不显示预览窗，但保留最小尺寸宿主，避免 Surface 被销毁后重新创建
            else -> Modifier.size(1.dp)
        }
        // 不使用 Compose clip：clip 会把 AndroidView 包进图形层，SurfaceView 在层内首帧可能不上屏，
        // 且失去独立层直出（HDR 元数据不直通）。预览窗的圆角由上层遮罩让出像素实现。
        Box(hostModifier) {
            previewHost(Modifier.fillMaxSize())
        }

        // 背景兼圆角遮罩：全页背景只渲染这一份，清出预览窗圆角洞后由宿主与画面填充
        if (!fullScreen) {
            PolarisPreviewMask(
                bounds = previewBounds.takeIf { showPreview },
                cornerRadius = 10.dp,
            ) {
                if (LocalWindowSize.current == PolarisWindowSize.Compact) {
                    PolarisImmersiveBackdrop(pic = posterPic ?: info?.pic, posterAlpha = 1f)
                } else {
                    PolarisWallpaperBackdrop(fallback = painterResource(uiR.drawable.app_bg))
                }
            }
        }

        // 预览窗触摸层：点击进全屏，不参与焦点体系
        if (!fullScreen && showPreview && previewBounds != null) {
            val b = previewBounds!!
            Box(
                Modifier
                    .offset { IntOffset(b.left.roundToInt(), b.top.roundToInt()) }
                    .size(
                        width = with(density) { b.width.toDp() },
                        height = with(density) { b.height.toDp() },
                    )
                    // 仅响应触摸：不参与焦点体系，避免抢占遥控焦点
                    .pointerInput(Unit) { detectTapGestures { onToggleFullScreen() } }
            )
        }

        // 竖屏预览窗右下角全屏入口：常显图标提示可点，点击由下方触摸层统一处理
        if (!fullScreen && showPreview && previewBounds != null &&
            LocalWindowSize.current == PolarisWindowSize.Compact
        ) {
            val b = previewBounds!!
            // 与直播竖屏预览窗的入口保持同一尺寸与落点：图标 20dp，中心距窗右 29dp、距窗底 23dp
            val iconSize = with(density) { 20.dp.toPx() }
            val centerRight = with(density) { 29.dp.toPx() }
            val centerBottom = with(density) { 23.dp.toPx() }
            Box(
                Modifier
                    .offset {
                        IntOffset(
                            (b.right - centerRight - iconSize / 2).roundToInt(),
                            (b.bottom - centerBottom - iconSize / 2).roundToInt(),
                        )
                    }
                    .size(20.dp),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = PolarisIcons.Fullscreen,
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier.size(20.dp),
                )
            }
        }
    }
}

@Composable
private fun DetailBody(
    info: VodInfo,
    posterPic: String?,
    selectedFlag: String?,
    selectedEpisode: Int,
    collected: Boolean,
    sortReversed: Boolean,
    showPreview: Boolean,
    onPreviewBounds: (Rect?) -> Unit,
    onPlayOrFullscreen: () -> Unit,
    onToggleCollect: () -> Unit,
    onToggleSort: () -> Unit,
    onQuickSearch: () -> Unit,
    onPush: () -> Unit,
    onShowDesc: () -> Unit,
    onCopyUrl: () -> Unit,
    onSelectFlag: (String) -> Unit,
    onSelectEpisode: (Int) -> Unit,
    playFocusRequester: FocusRequester? = null,
    modifier: Modifier = Modifier,
) {
    val windowSize = LocalWindowSize.current
    // 遥控焦点链：操作按钮 → 当前高亮线路 → 当前高亮集数分组 → 当前播放集
    val flagFocus = remember { FocusRequester() }
    val groupFocus = remember { FocusRequester() }
    val episodeFocus = remember { FocusRequester() }
    val currentFlag = selectedFlag ?: info.playFlag ?: info.seriesFlags?.firstOrNull()?.name
    val currentSeriesSize = info.seriesMap?.get(currentFlag)?.size ?: 0
    val groupCount = remember(currentSeriesSize) { calculateGroupCount(currentSeriesSize) }
    val groupTotal = if (currentSeriesSize == 0) 0 else (currentSeriesSize + groupCount - 1) / groupCount
    val hasFlags = info.seriesFlags.orEmpty().any { !it.name.isNullOrBlank() }
    // 向下入口：有线路优先当前线路，其次当前分组，最后当前播放集；都没有时交给默认 2D 搜索
    val seriesEntry: FocusRequester? = when {
        hasFlags -> flagFocus
        groupTotal > 1 -> groupFocus
        currentSeriesSize > 0 -> episodeFocus
        else -> null
    }
    Column(
        modifier
            .fillMaxSize()
            // 与集数网格的列数计算共用同一组内边距常量，避免两处数值失配
            .padding(
                horizontal = if (windowSize == PolarisWindowSize.Compact) {
                    COMPACT_SIDE_PADDING.dp
                } else {
                    LANDSCAPE_SIDE_PADDING.dp
                }
            )
    ) {
        if (windowSize == PolarisWindowSize.Compact) {
            // 竖屏背景已是整幅海报：海报卡片只隐藏绘制，仍按原尺寸占位，保证下方控件位置不变
            PreviewPlaceholder(
                info = info,
                showPreview = showPreview,
                onPreviewBounds = onPreviewBounds,
                modifier = Modifier.fillMaxWidth().aspectRatio(16f / 9f),
                visible = false,
            )
            // 信息区叠在海报原图上：分别采样片名区与简介区所在海报位置的实际亮度，
            // 文字各自按所在区间决定深浅（浅色区域用深色字，深色区域用浅色字）
            val config = LocalConfiguration.current
            val screenAspect = config.screenWidthDp.toFloat() /
                config.screenHeightDp.coerceAtLeast(1)
            val luminances = rememberPosterRegionLuminances(
                rawUrl = posterPic ?: info.pic,
                screenAspect = screenAspect,
                regions = INFO_LUMINANCE_REGIONS,
            )
            InfoPanel(
                info = info,
                collected = collected,
                sortReversed = sortReversed,
                showPreview = showPreview,
                onPlayOrFullscreen = onPlayOrFullscreen,
                onToggleCollect = onToggleCollect,
                onToggleSort = onToggleSort,
                onQuickSearch = onQuickSearch,
                onPush = onPush,
                onShowDesc = onShowDesc,
                onCopyUrl = onCopyUrl,
                playFocusRequester = playFocusRequester,
                seriesTopFocus = seriesEntry,
                titleLuminance = luminances.getOrNull(0),
                bodyLuminance = luminances.getOrNull(1),
                modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
            )
        } else {
            Row(Modifier.fillMaxWidth()) {
                // 播放器预览按 16:9 占位；海报模式展示完整竖版海报卡片，不裁剪主体
                val posterModifier = if (showPreview) {
                    Modifier.fillMaxWidth(0.41f).aspectRatio(16f / 9f)
                } else {
                    val configuration = LocalConfiguration.current
                    val posterHeight = (configuration.screenHeightDp * 0.58f).dp
                    Modifier.width(posterHeight * 2f / 3f).height(posterHeight)
                }
                PreviewPlaceholder(
                    info = info,
                    showPreview = showPreview,
                    onPreviewBounds = onPreviewBounds,
                    modifier = posterModifier,
                )
                InfoPanel(
                    info = info,
                    collected = collected,
                    sortReversed = sortReversed,
                    showPreview = showPreview,
                    onPlayOrFullscreen = onPlayOrFullscreen,
                    onToggleCollect = onToggleCollect,
                    onToggleSort = onToggleSort,
                    onQuickSearch = onQuickSearch,
                    onPush = onPush,
                    onShowDesc = onShowDesc,
                    onCopyUrl = onCopyUrl,
                    playFocusRequester = playFocusRequester,
                    seriesTopFocus = seriesEntry,
                    modifier = Modifier.weight(1f).padding(start = 14.dp),
                )
            }
        }
        Spacer(Modifier.height(10.dp))
        HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.35f))
        // 分隔线与线路按钮之间留出间距，避免贴在一起
        Spacer(Modifier.height(8.dp))
        SeriesSection(
            info = info,
            selectedFlag = selectedFlag,
            selectedEpisode = selectedEpisode,
            sortReversed = sortReversed,
            onToggleSort = onToggleSort,
            onSelectFlag = onSelectFlag,
            onSelectEpisode = onSelectEpisode,
            flagFocusRequester = if (hasFlags) flagFocus else null,
            groupFocusRequester = if (groupTotal > 1) groupFocus else null,
            episodeFocusRequester = if (currentSeriesSize > 0) episodeFocus else null,
            modifier = Modifier.weight(1f),
        )
    }
}

@Composable
private fun PreviewPlaceholder(
    info: VodInfo,
    showPreview: Boolean,
    onPreviewBounds: (Rect?) -> Unit,
    modifier: Modifier,
    // 竖屏背景已是整幅海报：只保留占位空间，不绘制卡片
    visible: Boolean = true,
) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            // 预览开启时该区域由播放器宿主占用：占位卡片不能留不透明底色，
            // 否则页面内容层（zIndex 高于宿主）会把预览画面整块盖住，表现为预览窗只剩背景
            .background(
                if (visible && !showPreview) MaterialTheme.colorScheme.surfaceVariant else Color.Transparent
            )
            .onGloballyPositioned { onPreviewBounds(it.boundsInRoot()) },
    ) {
        if (visible && !showPreview) {
            PolarisAsyncImage(info.pic, contentDescription = info.name, modifier = Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun InfoPanel(
    info: VodInfo,
    collected: Boolean,
    sortReversed: Boolean,
    showPreview: Boolean,
    onPlayOrFullscreen: () -> Unit,
    onToggleCollect: () -> Unit,
    onToggleSort: () -> Unit,
    onQuickSearch: () -> Unit,
    onPush: () -> Unit,
    onShowDesc: () -> Unit,
    onCopyUrl: () -> Unit,
    playFocusRequester: FocusRequester? = null,
    seriesTopFocus: FocusRequester? = null,
    titleLuminance: Float? = null,
    bodyLuminance: Float? = null,
    modifier: Modifier = Modifier,
) {
    val compact = LocalWindowSize.current == PolarisWindowSize.Compact
    // 竖屏信息区直接叠在海报上：片名与正文分别按各自区间亮度选深/浅文字，
    // 并配反色阴影，保证杂色海报上的可读性
    val titleOnDark = titleLuminance?.let { it < 0.5f }
    val bodyOnDark = bodyLuminance?.let { it < 0.5f }
    fun textShadow(onDark: Boolean?): Shadow? = when (onDark) {
        true -> Shadow(Color.Black.copy(alpha = 0.45f), blurRadius = 6f)
        false -> Shadow(Color.White.copy(alpha = 0.55f), blurRadius = 6f)
        null -> null
    }
    val titleShadow = textShadow(titleOnDark)
    val bodyShadow = textShadow(bodyOnDark)
    val titleColor = when (titleOnDark) {
        true -> Color.White
        false -> Color(0xFF141414)
        null -> MaterialTheme.colorScheme.onSurface
    }
    val subColor = when (bodyOnDark) {
        true -> Color.White.copy(alpha = 0.84f)
        false -> Color(0xFF141414).copy(alpha = 0.78f)
        null -> MaterialTheme.colorScheme.onSurfaceVariant
    }
    val titleStyle = MaterialTheme.typography.headlineMedium.copy(shadow = titleShadow)
    val bodyStyle = MaterialTheme.typography.bodyMedium.copy(shadow = bodyShadow)
    val smallStyle = MaterialTheme.typography.bodySmall.copy(shadow = bodyShadow)
    // 所有操作按钮统一向下指向线路/集数分组
    val downToSeries = Modifier.focusProperties {
        if (seriesTopFocus != null) down = seriesTopFocus
    }
    // 操作按钮高度 34；竖屏固定 64dp 保证单排，横屏随字号档位按内容自适应、最小 64dp 避免裁剪
    val buttonWidth: Dp? = if (compact) 64.dp else null
    // 按钮区贴住信息区底部（信息文字在上、操作按钮在下）
    Column(
        // 控制信息区高度，给下方集数列表留出更多行（提高布局密度）
        modifier = modifier.heightIn(min = if (compact) 0.dp else 200.dp),
        verticalArrangement = Arrangement.SpaceBetween,
    ) {
        Column {
            Text(
                text = info.name ?: "",
                style = titleStyle,
                color = titleColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(6.dp))
            val meta = buildList {
                if (info.year > 0) add(info.year.toString())
                info.area?.takeIf { it.isNotBlank() }?.let(::add)
                info.lang?.takeIf { it.isNotBlank() }?.let(::add)
                info.type?.takeIf { it.isNotBlank() }?.let(::add)
            }.joinToString(" · ")
            if (meta.isNotBlank()) {
                Text(meta, style = bodyStyle, color = subColor)
            }
            val actor = info.actor?.trim().orEmpty()
            if (actor.isNotBlank()) {
                Text(
                    text = stringResource(uiR.string.det_actor) + ": " + actor,
                    style = smallStyle,
                    color = subColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            val director = info.director?.trim().orEmpty()
            if (director.isNotBlank()) {
                Text(
                    text = stringResource(uiR.string.det_dir) + ": " + director,
                    style = smallStyle,
                    color = subColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            val desc = removeHtmlTag(info.des)
            if (desc.isNotBlank()) {
                Text(
                    text = desc,
                    style = bodyStyle,
                    color = subColor,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                    // 简介正文仅展示，不进入焦点体系；查看完整简介走下方「简介」按钮
                    modifier = Modifier.padding(top = 8.dp),
                )
            }
        }
        FlowRow(
            // 竖屏可用宽度仅 388dp：4 个 64dp 文字按钮 + 64dp 收藏 + 34dp 链接图标 + 5 段 5dp 间距 = 379dp，
            // 必须压在这一行内，否则链接图标会换行、顶掉下方集数列表的可视高度
            horizontalArrangement = Arrangement.spacedBy(5.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier.padding(top = 12.dp),
        ) {
            // 全屏 / 快搜 / 推送 / 简介 / 收藏 / 复制链接，单行紧凑排列
            DetailActionButton(
                text = if (showPreview) stringResource(R.string.detail_fullscreen) else stringResource(uiR.string.det_play),
                // 有预览窗时是进入全屏的入口，用全屏图标与预览窗右下角入口对应
                trailingIcon = if (showPreview) PolarisIcons.Fullscreen else null,
                primary = false,
                width = buttonWidth,
                onClick = onPlayOrFullscreen,
                modifier = downToSeries.then(
                    if (playFocusRequester != null) Modifier.focusRequester(playFocusRequester) else Modifier
                ),
            )
            DetailActionButton(
                text = stringResource(R.string.detail_quick_search),
                width = buttonWidth,
                onClick = onQuickSearch,
                modifier = downToSeries,
            )
            DetailActionButton(
                text = stringResource(uiR.string.det_push),
                width = buttonWidth,
                onClick = onPush,
                modifier = downToSeries,
            )
            DetailActionButton(
                text = stringResource(uiR.string.det_desc),
                width = buttonWidth,
                onClick = onShowDesc,
                modifier = downToSeries,
            )
            DetailActionButton(
                text = if (collected) stringResource(uiR.string.det_fav_star) else stringResource(uiR.string.det_fav_unstar),
                selected = collected,
                width = buttonWidth,
                onClick = onToggleCollect,
                modifier = downToSeries,
            )
            // 复制播放地址：紧凑链接图标按钮
            val linkShape = RoundedCornerShape(10.dp)
            Box(
                modifier = Modifier
                    .size(width = 34.dp, height = 34.dp)
                    .background(MaterialTheme.colorScheme.surfaceVariant, linkShape)
                    .then(downToSeries)
                    .polarisFocus(shape = linkShape, scale = 1.04f, onClick = onCopyUrl),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    PolarisIcons.Link,
                    contentDescription = stringResource(R.string.detail_copy_url),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(17.dp),
                )
            }
        }
    }
}

/** 详情页操作按钮：高度 34；宽度为空时按内容自适应（横屏随字号缩放），竖屏固定 64dp */
@Composable
private fun DetailActionButton(
    text: String,
    width: Dp?,
    primary: Boolean = false,
    selected: Boolean = false,
    trailingIcon: ImageVector? = null,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    PolarisActionButton(
        text = text,
        onClick = onClick,
        modifier = if (width == null) modifier.widthIn(min = 64.dp) else modifier,
        variant = when {
            primary -> PolarisButtonVariant.Primary
            selected -> PolarisButtonVariant.Selected
            else -> PolarisButtonVariant.Secondary
        },
        width = width,
        height = 34.dp,
        trailingIcon = trailingIcon,
        // 横屏按内容自适应时恢复标准左右内边距；竖屏固定宽度内保持紧凑内边距以塞进单排
        contentPadding = PaddingValues(horizontal = if (width == null) 14.dp else 3.dp),
    )
}

@Composable
private fun SeriesSection(
    info: VodInfo,
    selectedFlag: String?,
    selectedEpisode: Int,
    sortReversed: Boolean,
    onToggleSort: () -> Unit,
    onSelectFlag: (String) -> Unit,
    onSelectEpisode: (Int) -> Unit,
    flagFocusRequester: FocusRequester? = null,
    groupFocusRequester: FocusRequester? = null,
    episodeFocusRequester: FocusRequester? = null,
    modifier: Modifier = Modifier,
) {
    val flag = selectedFlag ?: info.playFlag ?: info.seriesFlags?.firstOrNull()?.name
    val series = info.seriesMap?.get(flag).orEmpty()
    val windowSize = LocalWindowSize.current
    val textMeasurer = rememberTextMeasurer()
    val density = LocalDensity.current
    val screenWidth = LocalConfiguration.current.screenWidthDp
    val itemTextStyle = MaterialTheme.typography.titleSmall
    // 竖屏靠触摸滚动，优先保证集名完整：按最长集名求能完整放下的最多列数
    val longestNameWidth = remember(series, itemTextStyle) {
        var maxPx = 0
        series.forEach { item ->
            val name = item.name
            if (!name.isNullOrEmpty()) {
                val width = textMeasurer.measure(
                    text = name,
                    style = itemTextStyle,
                    maxLines = 1,
                ).size.width
                if (width > maxPx) maxPx = width
            }
        }
        with(density) { maxPx.toDp().value }
    }
    val span = when (windowSize) {
        PolarisWindowSize.Compact -> {
            val available = screenWidth - COMPACT_SIDE_PADDING * 2 - GRID_SIDE_PADDING * 2
            adaptiveEpisodeSpan(
                neededCellWidth = longestNameWidth + EPISODE_TEXT_PADDING,
                availableWidth = available,
                spacing = GRID_SPACING,
                max = 4,
            )
        }
        // 横屏同样按最长集名递减列数，长集名不再被省略号截断；保留 3 列下限避免极端长名把网格压成单列
        else -> {
            val available = screenWidth - LANDSCAPE_SIDE_PADDING * 2 - GRID_SIDE_PADDING * 2
            adaptiveEpisodeSpan(
                neededCellWidth = longestNameWidth + EPISODE_TEXT_PADDING,
                availableWidth = available,
                spacing = GRID_SPACING,
                max = 5,
                min = 3,
            )
        }
    }
    val groupCount = remember(series.size) { calculateGroupCount(series.size) }
    val groupTotal = if (series.isEmpty()) 0 else (series.size + groupCount - 1) / groupCount
    var groupIndex by remember(flag, series.size) {
        mutableIntStateOf((selectedEpisode / groupCount.coerceAtLeast(1)).coerceIn(0, (groupTotal - 1).coerceAtLeast(0)))
    }
    // 每个分组的首个集数焦点：切换分组后按向下可进入该组集数，
    // 不能复用"当前播放集"的焦点请求器（切到其它分组时它不在组合中，向下会失效）
    val groupFirstFocus = remember(flag, groupCount) { HashMap<Int, FocusRequester>() }
    LaunchedEffect(selectedEpisode, groupCount, groupTotal) {
        if (groupTotal > 0) {
            groupIndex = (selectedEpisode / groupCount.coerceAtLeast(1)).coerceIn(0, groupTotal - 1)
        }
    }
    // 线路与分组为横向滚动条：高亮项滚到偏中位置，让左右两侧都留有可见邻项，
    // 横竖屏切换后窗口尺寸变化需要重新校正位置
    val flagListState = rememberLazyListState()
    val currentFlagIndex = remember(flag, info.seriesFlags) {
        info.seriesFlags.orEmpty().indexOfFirst { (it.name ?: "") == (flag ?: "") }
    }
    LaunchedEffect(currentFlagIndex, windowSize) {
        if (currentFlagIndex >= 0) {
            withFrameNanos { }
            val viewport = flagListState.layoutInfo.let { it.viewportEndOffset - it.viewportStartOffset }
            val offset = if (viewport > 0) -viewport / 3 else 0
            runCatching { flagListState.animateScrollToItem(currentFlagIndex, offset) }
        }
    }
    val groupListState = rememberLazyListState()
    LaunchedEffect(groupIndex, groupTotal, windowSize) {
        if (groupTotal > 0) {
            withFrameNanos { }
            val viewport = groupListState.layoutInfo.let { it.viewportEndOffset - it.viewportStartOffset }
            val offset = if (viewport > 0) -viewport / 3 else 0
            runCatching {
                groupListState.animateScrollToItem(groupIndex.coerceIn(0, groupTotal - 1), offset)
            }
        }
    }

    Column(modifier) {
        // 第一行：线路/播放源标签
        LazyRow(
            state = flagListState,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            contentPadding = PaddingValues(horizontal = 2.dp),
        ) {
            itemsIndexed(info.seriesFlags.orEmpty()) { index, flagItem ->
                val name = flagItem.name ?: return@itemsIndexed
                val isCurrentFlag = name == (flag ?: "")
                // 向下优先进入当前集数分组，无分组时直达当前播放集
                val downTarget = groupFocusRequester ?: episodeFocusRequester
                PolarisChip(
                    text = name,
                    selected = isCurrentFlag,
                    height = 28.dp,
                    modifier = Modifier
                        .then(
                            if (isCurrentFlag && flagFocusRequester != null) {
                                Modifier.focusRequester(flagFocusRequester)
                            } else Modifier
                        )
                        .then(
                            if (downTarget != null) {
                                Modifier.focusProperties { down = downTarget }
                            } else Modifier
                        ),
                    onClick = { onSelectFlag(name) },
                )
            }
        }
        // 第二行：排序 + 分组区间（正序在区间按钮左侧）
        Spacer(Modifier.height(6.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            PolarisChip(
                text = if (sortReversed) stringResource(uiR.string.det_sort_reverse)
                else stringResource(uiR.string.det_sort_normal),
                selected = sortReversed,
                height = 28.dp,
                // 最小宽度而非固定宽度：字号档位放大后「正序/倒序」按内容撑开，避免被裁成省略号
                modifier = Modifier.widthIn(min = 56.dp),
                onClick = onToggleSort,
            )
            if (groupTotal > 1) {
                Spacer(Modifier.width(6.dp))
                LazyRow(
                    state = groupListState,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    contentPadding = PaddingValues(horizontal = 2.dp),
                    modifier = Modifier.weight(1f),
                ) {
                    items((0 until groupTotal).toList()) { index ->
                        val start = index * groupCount
                        val end = minOf(start + groupCount, series.size)
                        val label = if (info.reverseSort) {
                            "${series.size - start}-${series.size - end + 1}"
                        } else {
                            "${start + 1}-$end"
                        }
                        val isCurrentGroup = index == groupIndex
                        // 向下目标：该分组包含当前播放集时直达当前播放集，否则进入该分组首个集数
                        val containsSelected = index == selectedEpisode / groupCount.coerceAtLeast(1)
                        val groupDownFocus = if (containsSelected) episodeFocusRequester
                        else groupFirstFocus.getOrPut(index) { FocusRequester() }
                        PolarisChip(
                            text = label,
                            selected = isCurrentGroup,
                            height = 28.dp,
                            // 当前分组向下进入集数，向上回到当前线路
                            modifier = Modifier
                                .then(
                                    if (isCurrentGroup && groupFocusRequester != null) {
                                        Modifier.focusRequester(groupFocusRequester)
                                    } else Modifier
                                )
                                .then(
                                    if (isCurrentGroup && groupDownFocus != null) {
                                        Modifier.focusProperties { down = groupDownFocus }
                                    } else Modifier
                                )
                                .then(
                                    if (isCurrentGroup && flagFocusRequester != null) {
                                        Modifier.focusProperties { up = flagFocusRequester }
                                    } else Modifier
                                ),
                            onClick = { groupIndex = index },
                        )
                    }
                }
            }
        }
        Spacer(Modifier.height(8.dp))
        if (series.isEmpty()) {
            PolarisEmpty(stringResource(R.string.detail_no_playlist), modifier = Modifier.weight(1f))
        } else {
            val start = groupIndex * groupCount
            val end = minOf(start + groupCount, series.size)
            val localItems = series.subList(start, end)
            LazyVerticalGrid(
                columns = GridCells.Fixed(span),
                contentPadding = PaddingValues(horizontal = 4.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.weight(1f),
            ) {
                itemsIndexed(localItems, key = { index, _ -> "$flag-${start + index}" }) { index, item ->
                    val absoluteIndex = start + index
                    val selected = absoluteIndex == selectedEpisode
                    // 集名过长时聚焦滚动显示，避免省略号截断后无法看全
                    var focused by remember { mutableStateOf(false) }
                    // 剧集按钮：紧凑高度、圆角（同 item_series）
                    val epShape = RoundedCornerShape(8.dp)
                    // 反向按键：仅第一行集数上跳到当前高亮分组（无分组时回线路），
                    // 其余行保持网格默认的同列上移，避免每按一次上就离开选集区
                    val upTarget = if (index < span) groupFocusRequester ?: flagFocusRequester else null
                    // 分组首项作为该分组的向下入口
                    val groupEntryFocus = if (index == 0) {
                        groupFirstFocus.getOrPut(groupIndex) { FocusRequester() }
                    } else null
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(38.dp)
                            // 当前播放集作为分组向下焦点目标
                            .then(
                                if (selected && episodeFocusRequester != null) {
                                    Modifier.focusRequester(episodeFocusRequester)
                                } else Modifier
                            )
                            .then(
                                if (groupEntryFocus != null) Modifier.focusRequester(groupEntryFocus) else Modifier
                            )
                            .then(
                                if (upTarget != null) Modifier.focusProperties { up = upTarget } else Modifier
                            )
                            .background(
                                if (selected) MaterialTheme.colorScheme.primary.copy(alpha = 0.85f)
                                else MaterialTheme.colorScheme.surfaceVariant,
                                epShape,
                            )
                            .onFocusChanged { focused = it.isFocused }
                            .polarisFocus(
                                shape = epShape,
                                scale = 1.04f,
                                onClick = { if (absoluteIndex >= 0) onSelectEpisode(absoluteIndex) },
                            ),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = item.name ?: "",
                            style = MaterialTheme.typography.titleSmall,
                            color = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier
                                .padding(horizontal = 6.dp)
                                .then(
                                    if (focused) {
                                        // 默认 30dp/s 滚动长集名耗时过久，适度提速并缩短起播与回卷等待
                                        Modifier.polarisMarquee(
                                            velocity = 48.dp,
                                            initialDelayMillis = 500,
                                            repeatDelayMillis = 800,
                                        )
                                    } else {
                                        Modifier
                                    }
                                ),
                        )
                    }
                }
            }
        }
    }
}

/** 竖屏信息区片名与正文在屏幕高度的采样区间（0..1），分别决定各自文字深浅 */
private val INFO_LUMINANCE_REGIONS = listOf(0.28f to 0.345f, 0.35f to 0.48f)

/** 竖屏内容区左右内边距 */
private const val COMPACT_SIDE_PADDING = 16f

/** 横屏内容区左右内边距 */
private const val LANDSCAPE_SIDE_PADDING = 24f

/** 集数网格内边距 */
private const val GRID_SIDE_PADDING = 4f

/** 集数网格列间距 */
private const val GRID_SPACING = 8f

/** 集数按钮内文字左右留白（含测量余量） */
private const val EPISODE_TEXT_PADDING = 16f

/**
 * 集数排列数：在 [max] 列范围内选能完整容纳最长集名的最大列数，
 * 递减到 [min] 仍放不下时取 [min] 列，由聚焦跑马灯补全集名。
 */
private fun adaptiveEpisodeSpan(
    neededCellWidth: Float,
    availableWidth: Float,
    spacing: Float,
    max: Int,
    min: Int = 1,
): Int {
    for (columns in max downTo min) {
        val cell = (availableWidth - spacing * (columns - 1)) / columns
        if (cell >= neededCellWidth) return columns
    }
    return min
}

/** 与旧详情页一致的分组粒度：剧集越多每组分集数越大 */
private fun calculateGroupCount(size: Int): Int = episodeGroupSize(size)

private fun removeHtmlTag(info: String?): String =
    info?.replace(Regex("<.*?>"), "")?.trim() ?: ""

@Composable
private fun ApplyImmersive(fullScreen: Boolean) {
    val view = LocalView.current
    val context = LocalContext.current
    val configuration = LocalConfiguration.current
    val landscape = configuration.screenWidthDp >= configuration.screenHeightDp
    val lightIcons = MaterialTheme.colorScheme.onBackground.luminance() < 0.5f
    DisposableEffect(fullScreen, landscape, lightIcons) {
        if (view.isInEditMode) return@DisposableEffect onDispose { }
        val activity = context.findActivity() ?: return@DisposableEffect onDispose { }
        val window = activity.window
        val applyBars = {
            val controller = WindowCompat.getInsetsController(window, view)
            controller.isAppearanceLightStatusBars = lightIcons
            controller.isAppearanceLightNavigationBars = lightIcons
            controller.systemBarsBehavior =
                WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            if (fullScreen || landscape || DeviceUtils.isTvDevice(context)) {
                WindowCompat.setDecorFitsSystemWindows(window, false)
                controller.hide(WindowInsetsCompat.Type.statusBars())
                controller.hide(WindowInsetsCompat.Type.navigationBars())
            } else {
                // 竖屏保留沉浸式状态栏与底部导航栏
                controller.show(WindowInsetsCompat.Type.statusBars())
                controller.show(WindowInsetsCompat.Type.navigationBars())
            }
        }
        applyBars()
        // 窗口未获得焦点时下发的系统栏请求会被系统丢弃，获焦后重新应用
        val focusListener = ViewTreeObserver.OnWindowFocusChangeListener { hasFocus ->
            if (hasFocus) applyBars()
        }
        view.viewTreeObserver.addOnWindowFocusChangeListener(focusListener)
        onDispose {
            runCatching { view.viewTreeObserver.removeOnWindowFocusChangeListener(focusListener) }
        }
    }
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}
