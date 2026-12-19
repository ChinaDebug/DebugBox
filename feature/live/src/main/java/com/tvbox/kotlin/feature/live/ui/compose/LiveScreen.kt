package com.tvbox.kotlin.feature.live.ui.compose

import android.graphics.Outline
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import android.view.View
import android.view.ViewOutlineProvider
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.tvbox.kotlin.core.common.bean.Epginfo
import com.tvbox.kotlin.core.common.util.DeviceUtils
import com.tvbox.kotlin.core.common.bean.LiveChannelGroup
import com.tvbox.kotlin.core.common.bean.LiveChannelItem
import com.tvbox.kotlin.core.design.component.PolarisBackdropState
import com.tvbox.kotlin.core.design.component.PolarisChip
import com.tvbox.kotlin.core.design.component.PolarisImmersiveBackdrop
import com.tvbox.kotlin.core.design.component.PolarisWallpaperBackdrop
import com.tvbox.kotlin.core.design.component.polarisGlass
import com.tvbox.kotlin.core.design.focus.polarisFocus
import com.tvbox.kotlin.core.design.icon.PolarisIcons
import com.tvbox.kotlin.core.design.scaffold.legacyStatusBarHeightPx
import com.tvbox.kotlin.core.player.MyVideoView
import com.tvbox.kotlin.core.ui.R as uiR
import com.tvbox.kotlin.core.ui.dialog.compose.polarisVs
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.delay
import java.util.Date
import kotlin.math.PI
import kotlin.math.sin
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.offset

/** EPG 日期条目（今天/明天） */
data class LiveEpgDate(
    val index: Int,
    val datePresented: String,
    val dateParamVal: Date
)

/** 直播设置分组 */
data class LiveSettingGroup(
    val groupIndex: Int,
    val groupName: String,
    val items: MutableList<LiveSettingItem> = mutableListOf()
)

/** 直播设置项 */
data class LiveSettingItem(
    val itemIndex: Int,
    val itemName: String,
    val selected: Boolean = false
)

/**
 * 直播页 UI 状态快照。
 * 所有面板可见性、列表选中/焦点与频道信息均由宿主 Activity 更新，Compose 只负责渲染。
 */
data class LiveUiState(
    val channelListVisible: Boolean = false,
    val epgMode: Boolean = false,
    val settingVisible: Boolean = false,
    val channelInfoVisible: Boolean = false,
    val groups: List<LiveChannelGroup> = emptyList(),
    val selectedGroup: Int = -1,
    val focusedGroup: Int = -1,
    /** 当前播放频道所在分组索引，用于分组列持续高亮，与浏览选中互不影响 */
    val playingGroup: Int = -1,
    /** 竖屏频道列表当前分组是否展开（可全部折叠） */
    val channelGroupExpanded: Boolean = true,
    val channels: List<LiveChannelItem> = emptyList(),
    val selectedChannel: Int = -1,
    val focusedChannel: Int = -1,
    val epgDates: List<LiveEpgDate> = emptyList(),
    val selectedEpgDate: Int = 0,
    val focusedEpgDate: Int = -1,
    val epgItems: List<Epginfo> = emptyList(),
    val selectedEpg: Int = -1,
    val focusedEpg: Int = -1,
    val epgIncludeBack: Boolean = false,
    val settingGroups: List<LiveSettingGroup> = emptyList(),
    val selectedSettingGroup: Int = -1,
    val focusedSettingGroup: Int = -1,
    val settingItems: List<LiveSettingItem> = emptyList(),
    val selectedSettingItem: Int = -1,
    val focusedSettingItem: Int = -1,
    val channelNumberInput: String = "",
    val channelName: String = "",
    val channelNumber: Int = 0,
    val sourceText: String = "1/1",
    val videoSizeText: String = "",
    val currentProgramTime: String = "00:00 - 23:59",
    val currentProgramName: String = "",
    val nextProgramTime: String = "00:00 - 23:59",
    val nextProgramName: String = "",
    val clockText: String = "",
    val weekText: String = "",
    val dateText: String = "",
    val netSpeedText: String = "0.00MB/s",
    val bufferSpeedText: String = "",
    val bufferSpeedVisible: Boolean = false,
    val logoDrawable: Drawable? = null,
    val showTime: Boolean = false,
    val showNetSpeed: Boolean = false,
)

/** 直播页交互回调集合，由宿主 Activity 实现 */
class LiveActions(
    val selectGroup: (Int) -> Unit = {},
    /** 竖屏：点击分组展开/折叠，允许全部折叠 */
    val toggleGroup: (Int) -> Unit = {},
    val focusGroup: (Int) -> Unit = {},
    val selectChannel: (Int) -> Unit = {},
    val focusChannel: (Int) -> Unit = {},
    val openEpgPanel: () -> Unit = {},
    val closeEpgPanel: () -> Unit = {},
    val selectEpgDate: (Int) -> Unit = {},
    val focusEpgDate: (Int) -> Unit = {},
    val selectEpg: (Int) -> Unit = {},
    val focusEpg: (Int) -> Unit = {},
    val selectSettingGroup: (Int) -> Unit = {},
    val focusSettingGroup: (Int) -> Unit = {},
    val selectSettingItem: (Int) -> Unit = {},
    val focusSettingItem: (Int) -> Unit = {},
    /** 竖屏：切换下方区域的频道节目单/设置面板 */
    val toggleSetting: () -> Unit = {},
    /** 竖屏：进入横屏全屏 */
    val enterFullscreen: () -> Unit = {},
)

private val InfoShadow = Shadow(color = Color(0xCC000000), offset = Offset(2f, 2f), blurRadius = 4f)

/** @param onVideo 叠在视频画面上时用白字+黑阴影；页面面板区跟随主题文字色 */
@Composable
private fun infoStyle(
    size: TextUnit,
    weight: FontWeight = FontWeight.Normal,
    onVideo: Boolean = true,
): TextStyle = TextStyle(
    fontSize = size,
    fontWeight = weight,
    color = if (onVideo) Color.White else MaterialTheme.colorScheme.onSurface,
    shadow = if (onVideo) InfoShadow else null,
)

/** 直播页面板玻璃底：深色主题深玻璃、浅色主题浅玻璃 */
@Composable
private fun livePanelBg(): Color =
    if (MaterialTheme.colorScheme.background.luminance() < 0.5f) Color(0xE60E0E0E)
    else Color(0xF2F4F4F4)

/** 关闭字体上下额外留白，固定高度容器内的单行文字可精确垂直居中 */
private val CenteredTextStyle = TextStyle(
    platformStyle = PlatformTextStyle(includeFontPadding = false),
    lineHeightStyle = LineHeightStyle(
        alignment = LineHeightStyle.Alignment.Center,
        trim = LineHeightStyle.Trim.None,
    ),
)

/**
 * 直播页 Compose 入口：底层播放视图 + 频道/EPG/设置面板 + 频道信息与时间网速浮层。
 *
 * 播放内核 [MyVideoView] 与手势控制器保持原有实现，通过 [AndroidView] 承载；
 * Compose 只接管面板、浮层与遥控焦点。
 */
@Composable
fun LiveScreen(
    state: LiveUiState,
    actions: LiveActions,
    videoView: MyVideoView,
) {
    // 竖屏（移动端）：顶部 16:9 播放窗 + 下方常驻节目单，背景复用首页取色快照；
    // 横屏（全屏）保持全屏设计
    val configuration = LocalConfiguration.current
    val compact = configuration.screenWidthDp < configuration.screenHeightDp
    BoxWithConstraints(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        // 移动端挖孔避让：竖屏顶部并入状态栏，横屏仅左右预留；TV 无挖孔保持既有全屏设计
        val isTv = DeviceUtils.isTvDevice(LocalContext.current)
        val cutoutInsets = if (isTv) WindowInsets(0) else WindowInsets.displayCutout
        val horizontalSafe = cutoutInsets.only(WindowInsetsSides.Horizontal)
        val barPadding = WindowInsets.systemBars
            .union(cutoutInsets)
            .union(WindowInsets(0, legacyStatusBarHeightPx(), 0, 0))
            .asPaddingValues()
        val topInset = barPadding.calculateTopPadding()
        val bottomInset = barPadding.calculateBottomPadding()
        // 竖屏播放窗按 16:9 且左右留边，四角圆角裁剪
        val previewWidth = maxWidth - 20.dp
        val previewHeight = previewWidth * 9f / 16f
        val previewTop = topInset + 8.dp

        if (compact) {
            // 快照尚未取色时（如横屏冷启动直接进直播）回退壁纸背景，避免旋转到竖屏后背景显示为黑
            val snapshotColor = PolarisBackdropState.color
            if (PolarisBackdropState.picUrl == null && snapshotColor.luminance() < 0.15f) {
                PolarisWallpaperBackdrop(fallback = painterResource(uiR.drawable.app_bg))
            } else {
                PolarisImmersiveBackdrop(
                    pic = PolarisBackdropState.picUrl,
                    color = snapshotColor,
                    posterAlpha = 0f,
                )
            }
        }

        // 播放视图：竖屏为顶部 16:9 预览窗（纹理层 + 圆角裁剪），横屏铺满全屏
        // 圆角半径按 Compose 侧（已折算设计基准）密度换算，与 clip 的 12dp 保持一致，
        // 否则 View 层按系统密度算出的半径更大，四角会出现两条错位的圆弧
        val cornerRadius = with(LocalDensity.current) { 12.dp.toPx() }
        AndroidView(
            factory = {
                videoView.apply {
                    // 首帧挂载即按当前布局选择渲染层，避免竖屏先建 Surface 再切换纹理造成黑屏
                    previewWindowMode = compact
                    outlineProvider = PreviewOutlineProvider(cornerRadius)
                }
            },
            modifier = if (compact) {
                Modifier
                    .width(previewWidth)
                    .height(previewHeight)
                    .offset(y = previewTop)
                    .clip(RoundedCornerShape(12.dp))
                    // 预览窗固定常显：未播放时显示黑底占位，不隐藏也不透出背景
                    .background(Color.Black)
                    .align(Alignment.TopCenter)
            } else {
                Modifier.fillMaxSize().background(Color.Black)
            },
            update = { view ->
                // 竖屏小窗用纹理渲染层才能裁出平滑圆角；横屏全屏恢复 SurfaceView 不裁剪
                view.previewWindowMode = compact
                val provider = view.outlineProvider as? PreviewOutlineProvider
                if (provider != null && provider.radius != cornerRadius) {
                    provider.radius = cornerRadius
                    view.invalidateOutline()
                }
                view.clipToOutline = compact
            },
        )

        if (compact) {
            // 竖屏播放窗右上角：设置 / 全屏入口
            Row(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(top = previewTop + 6.dp, end = 22.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                PortraitOverlayButton(
                    icon = PolarisIcons.Settings,
                    active = state.settingVisible,
                    onClick = actions.toggleSetting,
                )
                PortraitOverlayButton(
                    icon = PolarisIcons.Fullscreen,
                    active = false,
                    onClick = actions.enterFullscreen,
                )
            }
            // 竖屏下方常驻区域：小窗 | 分隔线 | 节目信息 | 分隔线 | 节目单/设置
            val panelModifier = Modifier
                .fillMaxSize()
                .padding(
                    start = 14.dp,
                    end = 14.dp,
                    top = previewTop + previewHeight + 8.dp,
                    bottom = bottomInset + 8.dp,
                )
            Column(panelModifier) {
                HorizontalLine()
                ChannelInfoBar(
                    state = state,
                    portrait = true,
                    onOpenEpg = actions.openEpgPanel,
                )
                HorizontalLine()
                Box(Modifier.fillMaxWidth().weight(1f)) {
                    when {
                        state.settingVisible ->
                            PortraitSettingPanel(state, actions, Modifier.fillMaxSize())
                        state.epgMode ->
                            PortraitEpgPanel(state, actions, Modifier.fillMaxSize())
                        else ->
                            PortraitChannelList(state, actions, Modifier.fillMaxSize())
                    }
                }
            }
        } else {
            // 底部频道信息条
            AnimatedVisibility(
                visible = state.channelInfoVisible,
                modifier = Modifier.align(Alignment.BottomCenter),
                enter = slideInVertically(tween(250)) { it / 2 } + fadeIn(tween(250)),
                exit = slideOutVertically(tween(250)) { it / 2 } + fadeOut(tween(250)),
            ) {
                ChannelInfoBar(state)
            }

            // 左侧频道/EPG 面板
            AnimatedVisibility(
                visible = state.channelListVisible,
                modifier = Modifier
                    .align(Alignment.CenterStart)
                    .windowInsetsPadding(horizontalSafe)
                    .padding(polarisVs(20)),
                enter = slideInHorizontally(tween(250)) { -it / 2 } + fadeIn(tween(250)),
                exit = slideOutHorizontally(tween(250)) { -it / 2 } + fadeOut(tween(250)),
            ) {
                ChannelPanel(state, actions)
            }

            // 右侧设置面板
            AnimatedVisibility(
                visible = state.settingVisible,
                modifier = Modifier
                    .align(Alignment.CenterEnd)
                    .windowInsetsPadding(horizontalSafe)
                    .padding(polarisVs(20)),
                enter = slideInHorizontally(tween(250)) { it / 2 } + fadeIn(tween(250)),
                exit = slideOutHorizontally(tween(250)) { it / 2 } + fadeOut(tween(250)),
            ) {
                SettingPanel(state, actions)
            }
        }

        // 时间（偏好开启时显示）：竖屏移到播放窗左上角，避免与右上控制按钮重叠
        if (state.showTime) {
            Text(
                text = state.clockText,
                style = infoStyle(if (compact) 14.sp else 18.sp, FontWeight.Bold),
                modifier = if (compact) {
                    Modifier.align(Alignment.TopStart)
                        .padding(top = previewTop + 8.dp, start = 22.dp)
                } else {
                    Modifier.align(Alignment.TopEnd)
                        .windowInsetsPadding(horizontalSafe)
                        .padding(top = 8.dp, end = 12.dp)
                },
            )
        }

        // 缓冲网速（仅加载/缓冲期间显示）
        if (state.bufferSpeedVisible) {
            Row(
                modifier = if (compact) {
                    Modifier.align(Alignment.TopEnd)
                        .padding(top = previewTop + 50.dp, end = 22.dp)
                } else {
                    Modifier.align(Alignment.TopEnd).padding(top = 54.dp, end = 12.dp)
                },
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(text = state.bufferSpeedText, style = infoStyle(16.sp, FontWeight.Bold))
                Spacer(Modifier.width(6.dp))
                CircularProgressIndicator(
                    modifier = Modifier.size(16.dp),
                    color = Color.White,
                    strokeWidth = 1.5.dp,
                )
            }
        }

        // 网速（偏好开启时显示）：竖屏显示在播放窗右下角，避免遮挡下方节目单
        if (state.showNetSpeed) {
            Text(
                text = state.netSpeedText,
                style = infoStyle(16.sp, FontWeight.Bold),
                modifier = if (compact) {
                    Modifier.align(Alignment.TopEnd)
                        .padding(top = previewTop + previewHeight - 26.dp, end = 22.dp)
                } else {
                    Modifier.align(Alignment.BottomEnd)
                        .windowInsetsPadding(horizontalSafe)
                        .padding(end = 12.dp, bottom = 6.dp)
                },
            )
        }

        // 数字键输入的频道号
        if (state.channelNumberInput.isNotEmpty()) {
            Text(
                text = state.channelNumberInput,
                style = infoStyle(if (compact) 64.sp else 96.sp, FontWeight.Bold),
                modifier = if (compact) {
                    Modifier.align(Alignment.TopCenter)
                        .padding(top = previewTop + previewHeight / 2 - 40.dp)
                } else {
                    Modifier.align(Alignment.TopEnd).padding(top = 24.dp, end = 40.dp)
                },
            )
        }
    }
}

/** 竖屏播放窗右上角浮层按钮（设置/全屏） */
@Composable
private fun PortraitOverlayButton(
    icon: ImageVector,
    active: Boolean,
    onClick: () -> Unit,
) {
    val shape = RoundedCornerShape(50)
    Box(
        modifier = Modifier
            .size(34.dp)
            .clip(shape)
            .background(
                if (active) MaterialTheme.colorScheme.primary.copy(alpha = 0.85f)
                else Color.Black.copy(alpha = 0.35f)
            )
            // 玻璃高光描边，与项目其他浮层按钮保持同一质感
            .polarisGlass(shape, sheenOnly = true)
            .polarisFocus(shape = shape, scale = 1.06f, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = Color.White,
            modifier = Modifier.size(18.dp),
        )
    }
}

// ------------------------------------------------------------------
// 频道 / EPG 面板
// ------------------------------------------------------------------

@Composable
private fun ChannelPanel(state: LiveUiState, actions: LiveActions) {
    // 各列焦点引用：方向键跨列移动时主动请求，避免几何焦点搜索跳过垂直居中的日期列
    val groupFocusRequester = remember { FocusRequester() }
    val channelFocusRequester = remember { FocusRequester() }
    val epgDateFocusRequester = remember { FocusRequester() }
    val epgListFocusRequester = remember { FocusRequester() }
    val leftHandleFocusRequester = remember { FocusRequester() }
    val rightHandleFocusRequester = remember { FocusRequester() }
    Row(
        modifier = Modifier
            .fillMaxHeight()
            .clip(RoundedCornerShape(20.dp))
            // 面板统一为半透明玻璃底，与项目其他弹窗风格一致
            .polarisGlass(RoundedCornerShape(20.dp), tint = livePanelBg()),
    ) {
        when {
            state.epgMode -> {
                // EPG 模式：左切换条 | 分隔线 | 频道 | 分隔线 | EPG（分组列与右切换条隐藏）
                HandleBar(
                    topText = stringResource(uiR.string.live_more),
                    bottomText = stringResource(uiR.string.live_program),
                    onClick = actions.closeEpgPanel,
                    focusRequester = leftHandleFocusRequester,
                    channelFocusRequester = channelFocusRequester,
                    onLeftOfChannels = true,
                )
                VerticalLine()
                ChannelColumn(
                    state = state,
                    actions = actions,
                    focusRequester = channelFocusRequester,
                    leftFocusRequester = leftHandleFocusRequester,
                    epgDateFocusRequester = epgDateFocusRequester,
                )
                VerticalLine()
                EpgPanel(
                    state = state,
                    actions = actions,
                    dateFocusRequester = epgDateFocusRequester,
                    listFocusRequester = epgListFocusRequester,
                    channelFocusRequester = channelFocusRequester,
                )
            }
            else -> {
                GroupColumn(
                    state = state,
                    actions = actions,
                    focusRequester = groupFocusRequester,
                    channelFocusRequester = channelFocusRequester,
                )
                VerticalLine()
                ChannelColumn(
                    state = state,
                    actions = actions,
                    focusRequester = channelFocusRequester,
                    leftFocusRequester = groupFocusRequester,
                    rightFocusRequester = rightHandleFocusRequester,
                )
                VerticalLine()
                HandleBar(
                    topText = stringResource(uiR.string.live_program),
                    bottomText = stringResource(uiR.string.live_info),
                    onClick = actions.openEpgPanel,
                    expand = false,
                    focusRequester = rightHandleFocusRequester,
                    channelFocusRequester = channelFocusRequester,
                    onLeftOfChannels = false,
                )
            }
        }
    }
}

/** 竖屏 EPG 节目单：日期列 + 节目列表，直接嵌入播放窗下方 */
@Composable
private fun PortraitEpgPanel(
    state: LiveUiState,
    actions: LiveActions,
    modifier: Modifier = Modifier,
) {
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        EpgDateColumn(
            state = state,
            actions = actions,
            modifier = Modifier.width(88.dp).align(Alignment.CenterVertically),
        )
        VerticalLine()
        EpgListColumn(state, actions, Modifier.weight(1f).fillMaxHeight())
        VerticalLine()
        HandleBar(
            topText = stringResource(uiR.string.live_more),
            bottomText = stringResource(uiR.string.live_program),
            onClick = actions.closeEpgPanel,
        )
    }
}

/** 竖屏频道列表：可折叠分组的频道列表，铺满信息区下方区域 */
@Composable
private fun PortraitChannelList(
    state: LiveUiState,
    actions: LiveActions,
    modifier: Modifier = Modifier,
) {
    val listState = rememberLazyListState()
    val focusRequester = remember { FocusRequester() }
    val target = state.selectedChannel.takeIf { it in state.channels.indices } ?: 0
    // 竖屏节目单常驻且无浮层入口，必须主动建立一次初始焦点，否则遥控方向键无法进入列表；
    // 只建立一次，避免切换分组/数据刷新时把焦点从分组行抢回频道项
    var initialFocusDone by remember { mutableStateOf(false) }
    LaunchedEffect(state.settingVisible, state.epgMode, state.channels.size) {
        if (initialFocusDone || state.settingVisible || state.epgMode || state.channels.isEmpty()) {
            return@LaunchedEffect
        }
        delay(60)
        runCatching { focusRequester.requestFocus() }
        initialFocusDone = true
    }
    val expanded = state.channelGroupExpanded && state.selectedGroup >= 0
    // 展开当前播放分组时把分组标题滚动到可见位置
    LaunchedEffect(state.selectedGroup, expanded) {
        if (!expanded || state.selectedGroup < 0) return@LaunchedEffect
        listState.scrollToItem(state.selectedGroup)
    }
    LazyColumn(
        state = listState,
        modifier = modifier,
        contentPadding = PaddingValues(top = 6.dp, bottom = 16.dp),
    ) {
        state.groups.forEachIndexed { groupIndex, group ->
            val groupExpanded = groupIndex == state.selectedGroup && state.channelGroupExpanded
            item(key = "pg$groupIndex") {
                PortraitGroupRow(
                    name = group.groupName ?: "",
                    expanded = groupExpanded,
                    selected = groupIndex == state.selectedGroup,
                    onFocus = { actions.focusGroup(groupIndex) },
                    onClick = { actions.toggleGroup(groupIndex) },
                )
            }
            if (groupExpanded) {
                itemsIndexed(
                    state.channels,
                    key = { index, _ -> "pc${groupIndex}_$index" },
                ) { index, channel ->
                    PortraitChannelRow(
                        number = channel.channelNum,
                        name = channel.channelName ?: "",
                        selected = index == state.selectedChannel,
                        focusRequester = if (index == target) focusRequester else null,
                        onFocus = { actions.focusChannel(index) },
                        onClick = { actions.selectChannel(index) },
                    )
                }
            }
        }
    }
}

@Composable
private fun PortraitGroupRow(
    name: String,
    expanded: Boolean,
    selected: Boolean,
    onFocus: () -> Unit,
    onClick: () -> Unit,
) {
    val shape = RoundedCornerShape(10.dp)
    var focused by remember { mutableStateOf(false) }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 8.dp)
            .height(44.dp)
            .clip(shape)
            // 竖屏分组选中不铺底色，避免与下方选中频道的高亮重复；仅聚焦时显示反馈
            .background(focusOnlyBackground(focused), shape)
            .polarisFocus(
                shape = shape,
                scale = 1f,
                // 聚焦底色由本组件自行绘制，关闭统一底色避免双层提亮
                focusBackground = Color.Transparent,
                onClick = onClick,
                onFocusChanged = { focused = it; if (it) onFocus() },
            )
            .padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = name,
            style = MaterialTheme.typography.titleMedium.merge(CenteredTextStyle),
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
            color = itemColor(selected, focused),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        Icon(
            imageVector = PolarisIcons.ArrowDown,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f),
            modifier = Modifier
                .size(16.dp)
                .rotate(if (expanded) 180f else 0f),
        )
    }
}

@Composable
private fun PortraitChannelRow(
    number: Int,
    name: String,
    selected: Boolean,
    focusRequester: FocusRequester? = null,
    onFocus: () -> Unit,
    onClick: () -> Unit,
) {
    val shape = RoundedCornerShape(8.dp)
    var focused by remember { mutableStateOf(false) }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 8.dp)
            .height(40.dp)
            .clip(shape)
            // 当前播放频道保留浅色选中底，聚焦项用更深的主题色底
            .background(itemBackground(selected, focused), shape)
            .then(if (focusRequester != null) Modifier.focusRequester(focusRequester) else Modifier)
            .polarisFocus(
                shape = shape,
                scale = 1f,
                // 聚焦底色由本组件自行绘制，关闭统一底色避免双层提亮
                focusBackground = Color.Transparent,
                onClick = onClick,
                onFocusChanged = { focused = it; if (it) onFocus() },
            )
            .padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // 带描边的小圆角编号块（同 channel_num_bg）
        Box(
            modifier = Modifier
                .width(32.dp)
                .height(18.dp)
                .border(1.dp, MaterialTheme.colorScheme.onSurface.copy(alpha = 0.45f), RoundedCornerShape(4.dp)),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = number.toString(),
                style = CenteredTextStyle,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                color = itemColor(selected, focused),
            )
        }
        Spacer(Modifier.width(10.dp))
        Text(
            text = name,
            style = CenteredTextStyle,
            fontSize = 15.sp,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
            color = itemColor(selected, focused),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
    }
}

@Composable
private fun GroupColumn(
    state: LiveUiState,
    actions: LiveActions,
    modifier: Modifier = Modifier.width(polarisVs(200)),
    focusRequester: FocusRequester? = null,
    channelFocusRequester: FocusRequester? = null,
) {
    val listState = rememberLazyListState()
    val internalFocusRequester = remember { FocusRequester() }
    val itemFocusRequester = focusRequester ?: internalFocusRequester
    val target = state.selectedGroup.takeIf { it in state.groups.indices } ?: 0
    // 面板打开时把分组列表滚到当前分组，便于从此处按右键进入频道列表
    LaunchedEffect(state.channelListVisible) {
        if (state.channelListVisible && target in state.groups.indices) {
            listState.scrollToItem(target)
        }
    }
    LazyColumn(
        state = listState,
        modifier = modifier.fillMaxHeight(),
        contentPadding = PaddingValues(polarisVs(15)),
        verticalArrangement = Arrangement.spacedBy(polarisVs(10)),
    ) {
        itemsIndexed(state.groups) { index, group ->
            val selected = index == state.selectedGroup
            val focused = index == state.focusedGroup
            val playing = index == state.playingGroup
            // 分组项：60mm 高、16sp 加粗居中文字（同 item_live_channel_group）
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(polarisVs(60))
                    .then(if (index == target) Modifier.focusRequester(itemFocusRequester) else Modifier)
                    // 分组右移显式进入频道列，保持与频道列滚动位置无关的可达性
                    .onPreviewKeyEvent { event ->
                        if (event.type == KeyEventType.KeyDown && event.key == Key.DirectionRight &&
                            channelFocusRequester != null
                        ) {
                            runCatching { channelFocusRequester.requestFocus() }
                            true
                        } else {
                            false
                        }
                    }
                    .polarisFocus(
                        shape = RoundedCornerShape(polarisVs(10)),
                        scale = 1f,
                        onClick = { actions.selectGroup(index) },
                        onFocusChanged = { actions.focusGroup(if (it) index else -1) },
                    )
                    .background(focusOnlyBackground(focused), RoundedCornerShape(polarisVs(10)))
                    .padding(horizontal = polarisVs(10)),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                // 当前播放频道所在分组：左侧竖条 + 主题色文字，与频道行标识保持一致
                Box(
                    modifier = Modifier
                        .width(polarisVs(4))
                        .height(polarisVs(34))
                        .background(
                            if (playing) MaterialTheme.colorScheme.primary else Color.Transparent,
                            RoundedCornerShape(polarisVs(2)),
                        ),
                )
                Spacer(Modifier.width(polarisVs(8)))
                Text(
                    text = group.groupName ?: "",
                    style = CenteredTextStyle,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold,
                    color = if (playing) MaterialTheme.colorScheme.primary else itemColor(selected, focused),
                    textAlign = TextAlign.Center,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

@Composable
private fun ChannelColumn(
    state: LiveUiState,
    actions: LiveActions,
    modifier: Modifier = Modifier.width(polarisVs(340)),
    focusRequester: FocusRequester? = null,
    /** 频道列左侧目标：非 EPG 为分组列，EPG 为左切换条 */
    leftFocusRequester: FocusRequester? = null,
    /** 频道列右侧目标：非 EPG 为展开/收起切换条 */
    rightFocusRequester: FocusRequester? = null,
    epgDateFocusRequester: FocusRequester? = null,
) {
    val listState = rememberLazyListState()
    val internalFocusRequester = remember { FocusRequester() }
    val itemFocusRequester = focusRequester ?: internalFocusRequester
    val target = state.selectedChannel.takeIf { it in state.channels.indices } ?: 0
    // 每次呼出面板：滚动到当前播放频道并聚焦一次；之后切换分组只滚动不再抢焦点，
    // 保证分组列可以正常选中
    var autoFocused by remember { mutableStateOf(false) }
    LaunchedEffect(state.channelListVisible, state.channels.size) {
        if (!state.channelListVisible) {
            autoFocused = false
            return@LaunchedEffect
        }
        if (state.channels.isEmpty() || target !in state.channels.indices) return@LaunchedEffect
        listState.scrollToItem(target)
        if (!autoFocused) {
            delay(60)
            runCatching { itemFocusRequester.requestFocus() }
            autoFocused = true
        }
    }
    LazyColumn(
        state = listState,
        modifier = modifier.fillMaxHeight(),
        contentPadding = PaddingValues(polarisVs(15)),
        verticalArrangement = Arrangement.spacedBy(polarisVs(10)),
    ) {
        itemsIndexed(state.channels) { index, channel ->
            val selected = index == state.selectedChannel
            val focused = index == state.focusedChannel
            val shape = RoundedCornerShape(polarisVs(10))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(polarisVs(60))
                    .then(if (index == target) Modifier.focusRequester(itemFocusRequester) else Modifier)
                    // 左右跨列焦点显式指定，避免几何搜索跳过分组列、切换条或日期列
                    .onPreviewKeyEvent { event ->
                        if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                        when {
                            event.key == Key.DirectionLeft && leftFocusRequester != null -> {
                                runCatching { leftFocusRequester.requestFocus() }
                                true
                            }
                            event.key == Key.DirectionRight && state.epgMode &&
                                state.epgDates.isNotEmpty() && epgDateFocusRequester != null -> {
                                runCatching { epgDateFocusRequester.requestFocus() }
                                true
                            }
                            event.key == Key.DirectionRight && !state.epgMode &&
                                rightFocusRequester != null -> {
                                runCatching { rightFocusRequester.requestFocus() }
                                true
                            }
                            else -> false
                        }
                    }
                    .polarisFocus(
                        shape = shape,
                        scale = 1f,
                        onClick = { actions.selectChannel(index) },
                        onFocusChanged = { actions.focusChannel(if (it) index else -1) },
                    )
                    // 当前播放频道不加背景，仅用左侧竖条与主题色文字标识，选中态与聚焦态互不干扰
                    .background(focusOnlyBackground(focused), shape)
                    .padding(horizontal = polarisVs(10)),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier = Modifier
                        .width(polarisVs(4))
                        .height(polarisVs(34))
                        .background(
                            if (selected) MaterialTheme.colorScheme.primary else Color.Transparent,
                            RoundedCornerShape(polarisVs(2)),
                        ),
                )
                Spacer(Modifier.width(polarisVs(8)))
                // 带描边的小圆角编号块（同 channel_num_bg）
                Box(
                    modifier = Modifier
                        .width(polarisVs(60))
                        .height(polarisVs(35))
                        .border(
                            1.dp,
                            MaterialTheme.colorScheme.onSurface.copy(alpha = 0.45f),
                            RoundedCornerShape(polarisVs(10)),
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = channel.channelNum.toString(),
                        style = CenteredTextStyle,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold,
                        color = itemColor(selected, focused),
                    )
                }
                Spacer(Modifier.width(polarisVs(15)))
                Text(
                    text = channel.channelName ?: "",
                    style = CenteredTextStyle,
                    fontSize = 15.sp,
                    color = itemColor(selected, focused),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

@Composable
private fun EpgPanel(
    state: LiveUiState,
    actions: LiveActions,
    dateFocusRequester: FocusRequester? = null,
    listFocusRequester: FocusRequester? = null,
    channelFocusRequester: FocusRequester? = null,
) {
    Row(
        Modifier.width(polarisVs(460)).fillMaxHeight(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        EpgDateColumn(
            state = state,
            actions = actions,
            focusRequester = dateFocusRequester,
            channelFocusRequester = channelFocusRequester,
            listFocusRequester = listFocusRequester,
            modifier = Modifier
                .width(polarisVs(120))
                .align(Alignment.CenterVertically),
        )
        VerticalLine()
        EpgListColumn(
            state = state,
            actions = actions,
            modifier = Modifier.weight(1f).fillMaxHeight(),
            focusRequester = listFocusRequester,
            dateFocusRequester = dateFocusRequester,
        )
    }
}

@Composable
private fun EpgDateColumn(
    state: LiveUiState,
    actions: LiveActions,
    modifier: Modifier = Modifier.width(polarisVs(120)),
    focusRequester: FocusRequester? = null,
    channelFocusRequester: FocusRequester? = null,
    listFocusRequester: FocusRequester? = null,
) {
    val portrait = LocalConfiguration.current.let { it.screenWidthDp < it.screenHeightDp }
    val itemHeight = if (portrait) 40.dp else polarisVs(60)
    val listState = rememberLazyListState()
    // 日期列默认聚焦当前选中日期，保证从频道列右移进入的是今天/明天所在项
    val target = state.selectedEpgDate.takeIf { it in state.epgDates.indices } ?: 0
    LaunchedEffect(state.channelListVisible, state.epgMode, target) {
        if (state.channelListVisible && state.epgMode && target in state.epgDates.indices) {
            listState.scrollToItem(target)
        }
    }
    // 展开 EPG 面板后焦点落到日期列当前日期（今天），而不是当前时段的节目项
    LaunchedEffect(state.channelListVisible, state.epgMode) {
        if (!state.channelListVisible || !state.epgMode || focusRequester == null) return@LaunchedEffect
        delay(60)
        runCatching { focusRequester.requestFocus() }
    }
    // 日期列高度随内容，整体在面板内垂直居中
    LazyColumn(
        state = listState,
        modifier = modifier,
        contentPadding = PaddingValues(
            vertical = if (portrait) 8.dp else polarisVs(15),
            horizontal = if (portrait) 6.dp else polarisVs(10),
        ),
        verticalArrangement = Arrangement.spacedBy(if (portrait) 6.dp else polarisVs(10)),
    ) {
        itemsIndexed(state.epgDates) { index, date ->
            val selected = index == state.selectedEpgDate
            val focused = index == state.focusedEpgDate
            // 日期文字在条目内垂直水平居中
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(itemHeight)
                    .then(
                        if (focusRequester != null && index == target) {
                            Modifier.focusRequester(focusRequester)
                        } else {
                            Modifier
                        }
                    )
                    // 左回频道列、右进节目列表，保证日期列左右方向都可双向到达
                    .onPreviewKeyEvent { event ->
                        if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                        when {
                            event.key == Key.DirectionLeft && channelFocusRequester != null -> {
                                runCatching { channelFocusRequester.requestFocus() }
                                true
                            }
                            event.key == Key.DirectionRight && listFocusRequester != null -> {
                                runCatching { listFocusRequester.requestFocus() }
                                true
                            }
                            else -> false
                        }
                    }
                    .polarisFocus(
                        shape = RoundedCornerShape(polarisVs(10)),
                        scale = 1f,
                        onClick = { actions.selectEpgDate(index) },
                        onFocusChanged = { actions.focusEpgDate(if (it) index else -1) },
                    )
                    .background(itemBackground(selected, focused), RoundedCornerShape(polarisVs(10)))
                    .padding(horizontal = if (portrait) 4.dp else polarisVs(10)),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = date.datePresented,
                    style = CenteredTextStyle,
                    fontSize = if (portrait) 14.sp else 15.sp,
                    fontWeight = FontWeight.Bold,
                    color = itemColor(selected, focused),
                    textAlign = TextAlign.Center,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun EpgListColumn(
    state: LiveUiState,
    actions: LiveActions,
    modifier: Modifier = Modifier,
    focusRequester: FocusRequester? = null,
    dateFocusRequester: FocusRequester? = null,
) {
    val listState = rememberLazyListState()
    val internalFocusRequester = remember { FocusRequester() }
    val itemFocusRequester = focusRequester ?: internalFocusRequester
    val target = state.selectedEpg.takeIf { it in state.epgItems.indices } ?: 0
    LaunchedEffect(state.channelListVisible, state.epgMode) {
        if (!state.channelListVisible || !state.epgMode) return@LaunchedEffect
        // 只滚动到当前时段节目，不抢焦点：展开面板后焦点应落在日期列（今天）
        if (target in state.epgItems.indices) listState.scrollToItem(target)
    }
    LazyColumn(
        state = listState,
        modifier = modifier.fillMaxHeight(),
        contentPadding = PaddingValues(polarisVs(15)),
        verticalArrangement = Arrangement.spacedBy(polarisVs(10)),
    ) {
        itemsIndexed(state.epgItems) { index, epg ->
            val selected = index == state.selectedEpg
            val focused = index == state.focusedEpg
            val now = remember { Date() }
            val start = epg.startdateTime
            val end = epg.enddateTime
            val liveNow = epg.index >= 0 && start != null && end != null &&
                !now.before(start) && !now.after(end)
            val badge = when {
                // 占位项（index < 0）不显示任何播出状态
                epg.index < 0 -> null
                liveNow -> stringResource(uiR.string.live_now)
                state.epgIncludeBack && end != null && now.after(end) -> stringResource(uiR.string.live_epg_back)
                state.epgIncludeBack && start != null && now.before(start) -> stringResource(uiR.string.live_reserve)
                else -> null
            }
            // EPG 列表项：左侧两行（时间 vs_15 / 节目名 ts_18），右侧 vs_100 放回看/播出状态
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = polarisVs(90))
                    .then(if (index == target) Modifier.focusRequester(itemFocusRequester) else Modifier)
                    // 左移显式回到日期列，避免几何搜索落到频道列首个可聚焦项
                    .onPreviewKeyEvent { event ->
                        if (event.type == KeyEventType.KeyDown && event.key == Key.DirectionLeft &&
                            dateFocusRequester != null
                        ) {
                            runCatching { dateFocusRequester.requestFocus() }
                            true
                        } else {
                            false
                        }
                    }
                    .polarisFocus(
                        shape = RoundedCornerShape(polarisVs(10)),
                        scale = 1f,
                        onClick = { actions.selectEpg(index) },
                        onFocusChanged = { actions.focusEpg(if (it) index else -1) },
                    )
                    // EPG 列表项只在聚焦时铺主题色底，选中态由文字主题色区分，不额外加背景块
                    .background(focusOnlyBackground(focused), RoundedCornerShape(polarisVs(10)))
                    .padding(horizontal = polarisVs(6), vertical = polarisVs(5)),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text(
                        text = "${epg.start ?: ""} - ${epg.end ?: ""}",
                        fontSize = 10.sp,
                        color = if (liveNow) MaterialTheme.colorScheme.primary
                        else MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = epg.title ?: "",
                        fontSize = 12.sp,
                        color = if (liveNow) MaterialTheme.colorScheme.primary
                        else MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.clipToBounds().basicMarquee(),
                    )
                }
                Column(
                    modifier = Modifier.width(polarisVs(100)),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    // 状态标签：边框紧贴文字，粗体，居中于波动条正上方
                    if (badge != null) {
                        Box(
                            modifier = Modifier
                                .wrapContentWidth()
                                .height(polarisVs(24))
                                // border 在前、padding 在后，边框内才有文字左右留白
                                .border(
                                    1.dp,
                                    MaterialTheme.colorScheme.onSurface.copy(alpha = 0.45f),
                                    RoundedCornerShape(polarisVs(4)),
                                )
                                .padding(horizontal = polarisVs(6)),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = badge,
                                style = CenteredTextStyle,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface,
                                textAlign = TextAlign.Center,
                                maxLines = 1,
                            )
                        }
                    }
                    // 仅在节目播出中使用白色波形
                    if (liveNow) {
                        AudioWave(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(polarisVs(20))
                                .padding(polarisVs(5)),
                            barColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.75f),
                        )
                    }
                }
            }
        }
    }
}

/** 音频波形：正弦包络驱动的圆角柱，近似 AudioWaveView 效果 */
@Composable
private fun AudioWave(modifier: Modifier = Modifier, barColor: Color) {
    val transition = rememberInfiniteTransition(label = "live_wave")
    val phase by transition.animateFloat(
        initialValue = 0f,
        targetValue = (2 * PI).toFloat(),
        animationSpec = infiniteRepeatable(tween(1600, easing = LinearEasing)),
        label = "live_wave_phase",
    )
    Canvas(modifier) {
        val count = 21
        val gap = 2.dp.toPx()
        val barWidth = ((size.width - gap * (count - 1)) / count).coerceAtLeast(1f)
        val radius = (barWidth / 2f).coerceAtMost(2.dp.toPx())
        val minHeight = 2.dp.toPx()
        for (i in 0 until count) {
            val x = i.toFloat() / (count - 1)
            // 两端保留基础高度，保证波形可见范围左右对称，视觉中心与标签对齐
            val envelope = 0.30f + 0.70f * sin(PI * x).toFloat()
            val wave1 = sin(x * 3.0 * PI + phase).toFloat()
            val wave2 = sin(x * 7.0 * PI - phase * 1.6 + 1.3).toFloat()
            val mix = 0.6f * wave1 + 0.4f * wave2
            val barHeight = (envelope * (0.18f + 0.72f * (mix * 0.5f + 0.5f)) * size.height)
                .coerceAtLeast(minHeight)
            drawRoundRect(
                color = barColor,
                topLeft = Offset(i * (barWidth + gap), size.height - barHeight),
                size = Size(barWidth, barHeight),
                cornerRadius = CornerRadius(radius),
            )
        }
    }
}

// ------------------------------------------------------------------
// 设置面板
// ------------------------------------------------------------------

@Composable
private fun SettingPanel(state: LiveUiState, actions: LiveActions) {
    Row(
        modifier = Modifier
            .fillMaxHeight()
            .clip(RoundedCornerShape(20.dp))
            // 面板统一为半透明玻璃底，与项目其他弹窗风格一致
            .polarisGlass(RoundedCornerShape(20.dp), tint = livePanelBg()),
    ) {
        SettingItemColumn(state, actions)
        VerticalLine()
        SettingGroupColumn(state, actions)
    }
}

/**
 * 竖屏设置面板：直接嵌入界面（不使用窗口卡片），分组竖列在左、功能项竖列在右。
 */
@Composable
private fun PortraitSettingPanel(
    state: LiveUiState,
    actions: LiveActions,
    modifier: Modifier = Modifier,
) {
    Row(modifier) {
        // 竖屏设置：功能项竖列在左，分组竖列在右
        SettingItemColumn(state, actions, Modifier.weight(1f), centered = false)
        VerticalLine()
        SettingGroupColumn(state, actions, Modifier.width(polarisVs(190)))
    }
}

@Composable
private fun SettingItemColumn(
    state: LiveUiState,
    actions: LiveActions,
    modifier: Modifier = Modifier.width(polarisVs(160)),
    centered: Boolean = true,
) {
    // 竖屏按实际 dp 适配，避免 vs 基准切换后行高过小
    val portrait = LocalConfiguration.current.let { it.screenWidthDp < it.screenHeightDp }
    val itemHeight = if (portrait) 42.dp else polarisVs(60)
    val itemHPad = if (portrait) 10.dp else polarisVs(10)
    val contentPad = if (portrait) 8.dp else polarisVs(15)
    LazyColumn(
        modifier = modifier.fillMaxHeight(),
        contentPadding = PaddingValues(contentPad),
        verticalArrangement = Arrangement.spacedBy(if (portrait) 6.dp else polarisVs(10)),
    ) {
        itemsIndexed(state.settingItems) { index, item ->
            val focused = index == state.focusedSettingItem
            val shape = RoundedCornerShape(polarisVs(10))
            // 用 Box 承载固定行高，文字在行内垂直居中，不再依赖上下 padding 估算
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(itemHeight)
                    .polarisFocus(
                        shape = shape,
                        scale = 1f,
                        onClick = { actions.selectSettingItem(index) },
                        onFocusChanged = { actions.focusSettingItem(if (it) index else -1) },
                    )
                    .background(itemBackground(item.selected, focused), shape)
                    .padding(horizontal = itemHPad),
                contentAlignment = if (centered) Alignment.Center else Alignment.CenterStart,
            ) {
                Text(
                    text = item.itemName,
                    style = CenteredTextStyle,
                    fontSize = if (portrait) 14.sp else 15.sp,
                    color = itemColor(item.selected, focused),
                    textAlign = if (centered) TextAlign.Center else TextAlign.Start,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }
}

@Composable
private fun SettingGroupColumn(
    state: LiveUiState,
    actions: LiveActions,
    modifier: Modifier = Modifier.width(polarisVs(180)),
) {
    val portrait = LocalConfiguration.current.let { it.screenWidthDp < it.screenHeightDp }
    val itemHeight = if (portrait) 42.dp else polarisVs(60)
    val itemHPad = if (portrait) 6.dp else polarisVs(10)
    val contentPad = if (portrait) 8.dp else polarisVs(15)
    val listState = rememberLazyListState()
    val focusRequester = remember { FocusRequester() }
    val target = state.selectedSettingGroup.takeIf { it in state.settingGroups.indices } ?: 0
    LaunchedEffect(state.settingVisible) {
        if (!state.settingVisible) return@LaunchedEffect
        if (target in state.settingGroups.indices) listState.scrollToItem(target)
        delay(60)
        runCatching { focusRequester.requestFocus() }
    }
    LazyColumn(
        state = listState,
        modifier = modifier.fillMaxHeight(),
        contentPadding = PaddingValues(contentPad),
        verticalArrangement = Arrangement.spacedBy(if (portrait) 6.dp else polarisVs(10)),
    ) {
        itemsIndexed(state.settingGroups) { index, group ->
            val selected = index == state.selectedSettingGroup
            val focused = index == state.focusedSettingGroup
            val shape = RoundedCornerShape(polarisVs(10))
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(itemHeight)
                    .then(if (index == target) Modifier.focusRequester(focusRequester) else Modifier)
                    .polarisFocus(
                        shape = shape,
                        scale = 1f,
                        onClick = { actions.selectSettingGroup(index) },
                        onFocusChanged = { actions.focusSettingGroup(if (it) index else -1) },
                    )
                    .background(itemBackground(selected, focused), shape)
                    .padding(horizontal = itemHPad),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = group.groupName,
                    style = CenteredTextStyle,
                    fontSize = if (portrait) 14.sp else 15.sp,
                    fontWeight = FontWeight.Bold,
                    color = itemColor(selected, focused),
                    textAlign = TextAlign.Center,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }
}

// ------------------------------------------------------------------
// 频道信息条
// ------------------------------------------------------------------

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ChannelInfoBar(
    state: LiveUiState,
    portrait: Boolean = false,
    onOpenEpg: (() -> Unit)? = null,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            // 竖屏信息区直接嵌入界面，不使用背景；横屏保留底部纯黑向上渐隐（同 shape_live_bg_bottom）
            .then(
                if (portrait) {
                    Modifier
                } else {
                    Modifier.background(
                        Brush.verticalGradient(
                            listOf(
                                Color.Transparent,
                                Color.Black.copy(alpha = 0.80f),
                                Color.Black,
                            )
                        )
                    )
                }
            )
            // 挖孔屏横屏：渐变背景铺满到屏幕边缘，仅内容避开左右挖孔
            .windowInsetsPadding(
                WindowInsets.displayCutout.only(WindowInsetsSides.Horizontal)
            )
            .padding(
                start = if (portrait) 4.dp else polarisVs(60),
                end = if (portrait) 4.dp else polarisVs(60),
                top = if (portrait) 8.dp else polarisVs(30),
                bottom = if (portrait) 8.dp else polarisVs(30),
            ),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // 台标尺寸：横屏宽 vs_200、随信息区高度；竖屏缩小为占用较小空间
        ChannelLogo(
            drawable = state.logoDrawable,
            portrait = portrait,
            modifier = if (portrait) {
                Modifier.width(64.dp).height(40.dp)
            } else {
                // 台标高度贴近信息列内容高度，避免固定过大高度把底部渐变条撑高
                Modifier.width(polarisVs(200)).height(polarisVs(100))
            },
        )
        Spacer(Modifier.width(if (portrait) 10.dp else polarisVs(25)))
        Column(
            // 文本区域由行布局自动截到节目按钮左侧，超出仍走 marquee 滚动
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(if (portrait) 4.dp else polarisVs(5)),
        ) {
            // 第一行：当前节目时间 + 名称（横屏附带系统时间）
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier
                        .width(if (portrait) 4.dp else polarisVs(6))
                        .height(if (portrait) 16.dp else 28.dp)
                        .background(MaterialTheme.colorScheme.primary)
                )
                Spacer(Modifier.width(if (portrait) 6.dp else polarisVs(10)))
                Text(
                    text = state.currentProgramTime,
                    style = infoStyle(if (portrait) 13.sp else 24.sp, onVideo = !portrait),
                    maxLines = 1,
                )
                Spacer(Modifier.width(if (portrait) 8.dp else polarisVs(12)))
                Text(
                    text = state.currentProgramName,
                    style = infoStyle(if (portrait) 14.sp else 24.sp, FontWeight.Bold, onVideo = !portrait),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    // clipToBounds 裁剪 marquee 复制文本，避免长节目名溢出到右侧按钮之外
                    modifier = Modifier.weight(1f).clipToBounds().basicMarquee(),
                )
                if (!portrait) {
                    Spacer(Modifier.width(polarisVs(12)))
                    Text(
                        text = state.clockText,
                        style = infoStyle(24.sp),
                        maxLines = 1,
                    )
                }
            }
            // 第二行：频道号/名称/分辨率/线路 + 星期（竖屏右侧为节目单入口）
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(if (portrait) 6.dp else polarisVs(8)),
            ) {
                val chipSize = if (portrait) 9.sp else 10.sp
                InfoChip(state.channelNumber.toString(), chipSize, onVideo = !portrait)
                InfoChip(
                    text = state.channelName,
                    fontSize = chipSize,
                    onVideo = !portrait,
                    marquee = true,
                    modifier = if (portrait) {
                        // 竖屏窄屏下优先压缩频道名，避免把线路/节目按钮挤出屏幕；
                        // 限制最大宽度并配合 marquee 滚动查看完整名称
                        Modifier.widthIn(max = 150.dp).weight(1f, fill = false)
                    } else {
                        Modifier.widthIn(max = polarisVs(360))
                    },
                )
                InfoChip(state.videoSizeText, chipSize, onVideo = !portrait)
                InfoChip(state.sourceText, chipSize, onVideo = !portrait)
                Spacer(Modifier.weight(1f))
                if (!portrait) {
                    Text(
                        text = state.weekText,
                        style = infoStyle(12.sp),
                        maxLines = 1,
                    )
                }
            }
            // 第三行：下一节目 + 日期（竖屏不显示日期）
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = state.nextProgramTime,
                    style = infoStyle(if (portrait) 11.sp else 13.sp, onVideo = !portrait),
                    maxLines = 1,
                )
                Spacer(Modifier.width(if (portrait) 8.dp else polarisVs(10)))
                Text(
                    text = state.nextProgramName,
                    style = infoStyle(if (portrait) 11.sp else 13.sp, onVideo = !portrait),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    // clipToBounds 裁剪 marquee 复制文本，避免长节目名溢出到右侧按钮之外
                    modifier = Modifier.weight(1f).clipToBounds().basicMarquee(),
                )
                if (!portrait) {
                    Spacer(Modifier.width(polarisVs(12)))
                    Text(
                        text = state.dateText,
                        style = infoStyle(12.sp),
                        maxLines = 1,
                    )
                }
            }
        }
        // 竖屏节目单入口恒定贴在信息条最右侧，文本宽度由行布局自动避让
        if (portrait && onOpenEpg != null) {
            Spacer(Modifier.width(8.dp))
            PolarisChip(
                text = stringResource(uiR.string.live_program).replace(" ", ""),
                selected = false,
                height = 22.dp,
                onClick = onOpenEpg,
            )
        }
    }
}

@Composable
private fun ChannelLogo(
    drawable: Drawable?,
    portrait: Boolean = false,
    modifier: Modifier = Modifier,
) {
    val bitmap = remember(drawable) { (drawable as? BitmapDrawable)?.bitmap }
    Box(modifier = modifier, contentAlignment = Alignment.Center) {
        if (bitmap != null) {
            Image(
                bitmap = bitmap.asImageBitmap(),
                contentDescription = null,
                contentScale = ContentScale.Fit,
                modifier = Modifier.fillMaxSize().padding(if (portrait) 2.dp else polarisVs(10)),
            )
        } else {
            Image(
                painter = painterResource(uiR.drawable.img_logo_placeholder),
                contentDescription = null,
                contentScale = ContentScale.Fit,
                modifier = Modifier.fillMaxSize().padding(if (portrait) 8.dp else 24.dp),
            )
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun InfoChip(
    text: String,
    fontSize: TextUnit,
    modifier: Modifier = Modifier,
    onVideo: Boolean = true,
    marquee: Boolean = false,
) {
    if (text.isBlank()) return
    Text(
        text = text,
        style = infoStyle(fontSize, FontWeight.Bold, onVideo),
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = modifier
            .clip(RoundedCornerShape(4.dp))
            .background(
                if (onVideo) Color.Black.copy(alpha = 0.45f)
                else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.10f)
            )
            .padding(horizontal = 8.dp, vertical = 3.dp)
            // 内容超出限定宽度时滚动显示，确保完整频道名可查看
            .then(if (marquee) Modifier.clipToBounds().basicMarquee() else Modifier),
    )
}

// ------------------------------------------------------------------
// 通用小部件
// ------------------------------------------------------------------

/** 面板分隔竖线（#3D3D3D） */
@Composable
private fun VerticalLine() {
    Box(
        Modifier
            .width(1.dp)
            .fillMaxHeight()
            .background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.16f))
    )
}

/** 区域分隔横线（#3D3D3D），用于竖屏小窗/信息区/节目单之间 */
@Composable
private fun HorizontalLine() {
    Box(
        Modifier
            .fillMaxWidth()
            .height(1.dp)
            .background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.16f))
    )
}

/** 面板边缘的"节目/信息"切换条；聚焦底色与描边只包裹内容块，不铺满整条高度 */
@Composable
private fun HandleBar(
    topText: String,
    bottomText: String,
    onClick: () -> Unit,
    // true=左向箭头（竖屏固定、横屏 EPG 已展开），false=右向箭头（横屏收起态点击展开）
    expand: Boolean = true,
    focusRequester: FocusRequester? = null,
    channelFocusRequester: FocusRequester? = null,
    // 本切换条是否位于频道列左侧：左侧条右移、右侧条左移都回到频道列
    onLeftOfChannels: Boolean = false,
) {
    var focused by remember { mutableStateOf(false) }
    val portrait = LocalConfiguration.current.let { it.screenWidthDp < it.screenHeightDp }
    val barWidth = if (portrait) 32.dp else polarisVs(30)
    val shape = RoundedCornerShape(polarisVs(10))
    val toChannelKey = if (onLeftOfChannels) Key.DirectionRight else Key.DirectionLeft
    Box(
        modifier = Modifier.fillMaxHeight().width(barWidth),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(shape)
                .then(if (focusRequester != null) Modifier.focusRequester(focusRequester) else Modifier)
                .onFocusChanged { focused = it.isFocused }
                // 切换条与频道列双向直达，避免焦点在面板边缘丢失
                .onPreviewKeyEvent { event ->
                    if (event.type == KeyEventType.KeyDown && event.key == toChannelKey &&
                        channelFocusRequester != null
                    ) {
                        runCatching { channelFocusRequester.requestFocus() }
                        true
                    } else {
                        false
                    }
                }
                .polarisFocus(
                    shape = shape,
                    scale = 1f,
                    onClick = onClick,
                )
                .background(
                    if (focused) MaterialTheme.colorScheme.primary.copy(alpha = 0.40f)
                    else Color.Transparent,
                    shape,
                )
                .padding(
                    horizontal = if (portrait) 4.dp else polarisVs(3),
                    vertical = if (portrait) 10.dp else polarisVs(16),
                ),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(
                if (portrait) 6.dp else polarisVs(8),
                Alignment.CenterVertically,
            ),
        ) {
            // 切换条位于面板内，文字与图标统一跟随主题
            Text(
                text = verticalText(topText),
                style = infoStyle(12.sp, FontWeight.Bold, onVideo = false),
                textAlign = TextAlign.Center,
            )
            Image(
                painter = painterResource(uiR.drawable.scrollviewleft),
                contentDescription = null,
                colorFilter = ColorFilter.tint(MaterialTheme.colorScheme.onSurface),
                modifier = Modifier
                    .size(polarisVs(18))
                    .padding(polarisVs(2))
                    // 展开态箭头向左，收起态水平翻转指向右
                    .graphicsLayer { if (!expand) scaleX = -1f },
            )
            Text(
                text = verticalText(bottomText),
                style = infoStyle(12.sp, FontWeight.Bold, onVideo = false),
                textAlign = TextAlign.Center,
            )
        }
    }
}

/** 把中文文本转成逐字换行的竖排形式，用于窄切换条 */
private fun verticalText(text: String): String =
    text.toCharArray().joinToString("\n")

/** 列表文字：选中且未聚焦时用主题色，聚焦或普通状态为白色 */
@Composable
private fun itemColor(selected: Boolean, focused: Boolean): Color =
    if (selected && !focused) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface

/** 分组/频道列：选中项不铺底色，仅聚焦时显示主题色底 */
@Composable
private fun focusOnlyBackground(focused: Boolean): Color =
    if (focused) MaterialTheme.colorScheme.primary.copy(alpha = 0.40f) else Color.Transparent

/**
 * 列表项统一背景：未选中透明，选中为主题色 18% 底，聚焦为主题色 40% 底；
 * 白描边由 polarisFocus 绘制，触摸点选与遥控选中视觉一致。
 */
@Composable
private fun itemBackground(selected: Boolean, focused: Boolean): Color = when {
    focused -> MaterialTheme.colorScheme.primary.copy(alpha = 0.40f)
    selected -> MaterialTheme.colorScheme.primary.copy(alpha = 0.18f)
    else -> Color.Transparent
}

/** 可动态调整半径的圆角 outline：预览窗旋转/密度变化后与 Compose clip 保持同一半径 */
private class PreviewOutlineProvider(var radius: Float) : ViewOutlineProvider() {
    override fun getOutline(view: View, outline: Outline) {
        outline.setRoundRect(0, 0, view.width, view.height, radius)
    }
}
