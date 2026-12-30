package com.tvbox.kotlin.feature.home.ui.compose

import android.content.Context
import android.content.Intent
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.widget.Toast
import com.tvbox.kotlin.core.ui.toast.PolarisToast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.gestures.BringIntoViewSpec
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.withFrameNanos
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tvbox.kotlin.core.common.bean.Movie
import com.tvbox.kotlin.core.common.bean.MovieSort
import com.tvbox.kotlin.core.common.bean.SourceBean
import com.tvbox.kotlin.core.design.theme.AppTextScale
import com.tvbox.kotlin.core.design.component.PolarisBackdropState
import com.tvbox.kotlin.core.design.component.PolarisChip
import com.tvbox.kotlin.core.ui.component.PolarisBottomBar
import com.tvbox.kotlin.core.design.component.PolarisAsyncImage
import com.tvbox.kotlin.core.design.component.PolarisBlurredPosterBackdrop
import com.tvbox.kotlin.core.design.component.PolarisImmersiveBackdrop
import com.tvbox.kotlin.core.design.component.PolarisEmpty
import com.tvbox.kotlin.core.design.component.PolarisError
import com.tvbox.kotlin.core.design.component.PolarisLoading
import com.tvbox.kotlin.core.design.component.PolarisWallpaperBackdrop
import com.tvbox.kotlin.core.design.component.polarisGlass
import com.tvbox.kotlin.core.design.component.polarisMarquee
import com.tvbox.kotlin.core.design.component.rememberPosterSurfaceColor
import com.tvbox.kotlin.core.design.component.PosterCard
import com.tvbox.kotlin.core.design.component.PosterGridItemPadding
import com.tvbox.kotlin.core.design.component.PosterGridSpacing
import com.tvbox.kotlin.core.design.component.samplePosterSurfaceColor
import com.tvbox.kotlin.core.design.component.SectionHeader
import com.tvbox.kotlin.core.design.focus.polarisFocus
import com.tvbox.kotlin.core.design.icon.PolarisIcons
import com.tvbox.kotlin.core.design.scaffold.PolarisScaffold
import com.tvbox.kotlin.core.design.scaffold.legacyStatusBarHeightPx
import com.tvbox.kotlin.core.design.window.LocalWindowSize
import com.tvbox.kotlin.core.design.window.PolarisWindowSize
import com.tvbox.kotlin.core.spider.ApiConfig
import com.tvbox.kotlin.core.ui.AppNavigator
import com.tvbox.kotlin.core.ui.R as uiR
import com.tvbox.kotlin.core.ui.dialog.compose.PolarisComposeDialog
import com.tvbox.kotlin.core.ui.dialog.compose.PolarisDialogActions
import com.tvbox.kotlin.core.ui.dialog.compose.PolarisDialogButton
import com.tvbox.kotlin.core.ui.dialog.compose.PolarisDialogCard
import com.tvbox.kotlin.core.ui.dialog.compose.PolarisDialogInitialFocus
import com.tvbox.kotlin.core.ui.dialog.compose.PolarisGridSelectPanel
import com.tvbox.kotlin.core.ui.dialog.compose.polarisVs
import com.tvbox.kotlin.feature.home.R
import com.tvbox.kotlin.feature.home.ui.HomeViewModel
import com.tvbox.kotlin.feature.collect.ui.CollectViewModel
import com.tvbox.kotlin.feature.collect.ui.compose.CollectScreen
import com.tvbox.kotlin.feature.drive.ui.DriveViewModel
import com.tvbox.kotlin.feature.drive.ui.compose.DriveScreenEmbedded
import com.tvbox.kotlin.feature.history.ui.HistoryViewModel
import com.tvbox.kotlin.feature.history.ui.compose.HistoryScreen
import com.tvbox.kotlin.feature.push.ui.PushViewModel
import com.tvbox.kotlin.feature.push.ui.compose.PushScreen
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs
import kotlin.math.floor

/**
 * 首页 Compose 入口：顶栏 + 侧边分类导航 + 分类/推荐内容。
 * 所有数据来自三个 ViewModel，页面本身不直接访问爬虫或数据库。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(
    homeViewModel: HomeViewModel,
    categoryViewModel: HomeCategoryViewModel,
    recommendViewModel: HomeRecommendViewModel,
    navigator: AppNavigator,
    apiConfig: ApiConfig,
    fastSearchMode: Boolean,
    showSourceCapsule: Boolean = true,
    historyChecking: Boolean = false,
    historyHasUpdate: Boolean = false,
    pageRequest: Pair<String, Long>? = null,
    onSourceSelected: (SourceBean) -> Unit,
    onExit: () -> Unit,
) {
    val context = LocalContext.current
    val sorts by homeViewModel.sortList.collectAsStateWithLifecycle()
    val homeVideos by homeViewModel.homeVideos.collectAsStateWithLifecycle()
    val apiLines by homeViewModel.apiLines.collectAsStateWithLifecycle()
    // 多仓尚未选择线路：由配置解析得出，非空时首页自动弹出线路选择
    val pendingApiLines by homeViewModel.pendingApiLines.collectAsStateWithLifecycle()
    val configError by homeViewModel.configError.collectAsStateWithLifecycle()
    val sourceName by homeViewModel.sourceName.collectAsStateWithLifecycle()
    val categoryStates by categoryViewModel.states.collectAsStateWithLifecycle()
    val recommendState by recommendViewModel.state.collectAsStateWithLifecycle()
    // Hero 固定取豆瓣热播，避免与下方站点推荐列表重复
    val doubanItems by recommendViewModel.doubanItems.collectAsStateWithLifecycle()
    // 每次进入首页从豆瓣榜单随机挑 5 部，避免 Hero 永远固定为榜单前几名
    val heroVideos = remember(doubanItems) { doubanItems.shuffled().take(5) }

    var selectedId by rememberSaveable { mutableStateOf("my0") }
    var embeddedPage by rememberSaveable { mutableStateOf("") }
    // 设置页底部导航返回时切换内嵌页（时间戳变化保证重复点击也生效）
    LaunchedEffect(pageRequest) {
        if (pageRequest != null) embeddedPage = pageRequest.first
    }
    var showSourceDialog by remember { mutableStateOf(false) }
    // 多仓线路选择弹窗：由站点弹窗右上角「多仓」按钮触发
    var showApiLineDialog by remember { mutableStateOf(false) }
    var filterSort by remember { mutableStateOf<MovieSort.SortData?>(null) }
    var toastText by remember { mutableStateOf<String?>(null) }

    val selectedSort = sorts.firstOrNull { it.id == selectedId } ?: sorts.firstOrNull()
    // 多仓未选线路、无可用站点时没有分类数据：用占位「首页」分类继续渲染豆瓣热播，
    // 首页内容不因此变空白（多仓线路弹窗仍会按需自动弹出）
    val fallbackSort = remember { MovieSort.SortData().apply { id = "my0" } }
    val current: MovieSort.SortData = selectedSort ?: fallbackSort
    // 分类条同样回退「首页」项：多仓待选时仍显示豆瓣热播标签，排版与普通订阅一致
    val displaySorts = if (sorts.isEmpty()) listOf(fallbackSort) else sorts
    // 站点数据就绪前（冷启动配置加载、切换站点重载）显示加载动画，
    // 避免直接露出豆瓣占位内容让人以为没有在加载
    val homeLoading by homeViewModel.loading.collectAsStateWithLifecycle()
    val showHomeLoading = homeLoading && sorts.isEmpty()

    // 站点推荐数据到达后同步给聚合页
    LaunchedEffect(homeVideos) { recommendViewModel.onSiteVideos(homeVideos) }

    // 选中分类时加载，并预取相邻分类
    LaunchedEffect(selectedId, sorts) {
        val index = sorts.indexOfFirst { it.id == selectedId }
        if (index < 0) return@LaunchedEffect
        val sort = sorts[index]
        if (sort.id != "my0") categoryViewModel.ensureLoaded(sort)
        for (offset in 1..2) {
            sorts.getOrNull(index + offset)?.takeIf { it.id != "my0" }?.let(categoryViewModel::ensureLoaded)
            sorts.getOrNull(index - offset)?.takeIf { it.id != "my0" }?.let(categoryViewModel::ensureLoaded)
        }
    }

    LaunchedEffect(toastText) {
        val text = toastText ?: return@LaunchedEffect
        PolarisToast.makeText(context, text, Toast.LENGTH_SHORT).show()
        toastText = null
    }

    val windowSize = LocalWindowSize.current
    val showRail = windowSize != PolarisWindowSize.Compact
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    // 卡片网格状态提升到页面层：用于返回键回到顶部与切换分类时复位滚动位置
    val gridState = rememberLazyGridState()
    // 分类条与卡片网格的焦点入口：修复遥控上下移动时的焦点跳转错乱
    val categoryFocusRequester = remember { FocusRequester() }
    val gridFocusRequester = remember { FocusRequester() }
    // 导航栏「首页」的焦点入口：从内嵌页返回首页时把焦点同步过去
    val homeNavFocusRequester = remember { FocusRequester() }
    var cardAreaFocused by remember { mutableStateOf(false) }
    var pullRefreshing by remember { mutableStateOf(false) }

    // 内嵌页（文件/收藏/历史等）返回首页：高亮已切回首页，但焦点仍停在原按钮上，
    // 这里等一帧布局完成后把焦点交还导航栏「首页」，避免遥控从错误位置继续
    var lastEmbeddedPage by remember { mutableStateOf(embeddedPage) }
    LaunchedEffect(embeddedPage) {
        val fromEmbedded = lastEmbeddedPage.isNotEmpty()
        lastEmbeddedPage = embeddedPage
        if (fromEmbedded && embeddedPage.isEmpty()) {
            withFrameNanos { }
            runCatching { homeNavFocusRequester.requestFocus() }
        }
    }

    BackHandler {
        if (embeddedPage.isNotEmpty()) {
            embeddedPage = ""
            return@BackHandler
        }
        // 横屏：焦点在卡片区时，返回键先回到顶部，并把焦点交还分类菜单
        if (windowSize != PolarisWindowSize.Compact && cardAreaFocused) {
            scope.launch {
                if (gridState.canScrollBackward) gridState.animateScrollToItem(0)
                // 等首帧布局完成后再请求焦点，确保分类条已回到可见区域
                withFrameNanos { }
                runCatching { categoryFocusRequester.requestFocus() }
            }
            return@BackHandler
        }
        val sort = selectedSort
        when {
            sort != null && sort.id != "my0" && categoryViewModel.popFolder(sort) -> Unit
            sort != null && sort.id != "my0" -> selectedId = "my0"
            else -> onExit()
        }
    }

    // 切换分类时：横屏回顶部；竖屏保持当前滚动位置，避免打断浏览
    LaunchedEffect(selectedId) {
        if (windowSize != PolarisWindowSize.Compact) gridState.scrollToItem(0)
    }

    // 离开「我的」历史推荐或进入内嵌页时退出删除模式，避免横屏切走后返回仍处于删除态
    LaunchedEffect(selectedId, embeddedPage) {
        if (selectedId != "my0" || embeddedPage.isNotEmpty()) recommendViewModel.exitDeleteMode()
    }
    // 跳转详情/设置/播放等外部界面（宿主 Activity 进入后台）同样退出删除模式
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { recommendViewModel.exitDeleteMode() }

    // 横竖屏切换后回到顶部：竖屏首屏应展示 Hero，而不是继承横屏的滚动位置
    LaunchedEffect(windowSize) {
        gridState.scrollToItem(0)
    }

    // 竖屏沉浸背景取色：跟随 Hero 当前海报的主色（不模糊、不压暗）
    val heroPic = hdPicUrl(heroVideos.firstOrNull { !it.pic.isNullOrBlank() }?.pic)
        ?: hdPicUrl(recommendState.items.firstOrNull { !it.pic.isNullOrBlank() }?.pic)
    // Hero 按滑动进度实时算出的背景色：只在背景层读取，
    // 若在页面顶层读取会逐帧触发整页/列表重组，正是滑动掉帧的来源
    val heroProgressColorState = remember { mutableStateOf<Color?>(null) }
    // 稳定回调：避免每次重组新建 lambda 引起 Hero 所在的 LazyGrid 反复重组
    val onHeroColor: (Color) -> Unit = remember {
        { color: Color -> heroProgressColorState.value = color }
    }
    // Hero 无数据时的兜底取色（跟随首张海报）
    val heroFallbackColor = rememberPosterSurfaceColor(heroPic)
    // 预取全部 Hero 主题色：切换时有缓存直接命中，背景色不再滞后于海报，避免渐变割裂
    val darkBackdrop = MaterialTheme.colorScheme.background.luminance() < 0.5f
    LaunchedEffect(heroVideos, darkBackdrop) {
        heroVideos.forEach { video ->
            val url = video.pic?.takeIf { it.isNotBlank() }?.let { hdPicUrl(it) } ?: return@forEach
            samplePosterSurfaceColor(context, url, darkBackdrop)
        }
    }

    val onVideoClick: (Movie.Video, MovieSort.SortData) -> Unit = { video, sort ->
        val action = video.action
        if (action != null) {
            scope.launch {
                val json = withContext(kotlinx.coroutines.Dispatchers.IO) {
                    runCatching { apiConfig.action(video.sourceKey.orEmpty(), action) }.getOrDefault("")
                }
                val message = runCatching {
                    org.json.JSONObject(json).optString("msg")
                }.getOrDefault("")
                if (message.isNotEmpty()) toastText = message
                if (sort.id != "my0") categoryViewModel.refresh(sort)
            }
        } else if (sort.id != "my0" && (video.tag == "folder" || video.tag == "cover")) {
            categoryViewModel.openFolder(sort, video)
        } else {
            val id = video.id
            if (id.isNullOrBlank() || id.startsWith("msearch:")) {
                // 豆瓣条目靠站点搜索打开：没有订阅/站点时提示先添加，避免点了没反应或直接进空搜索页
                if (apiConfig.getSourceBeanList().none { it.isSearchable() }) {
                    toastText = context.getString(uiR.string.search_site)
                } else if (fastSearchMode) {
                    navigator.goFastSearch(context, video.name)
                } else {
                    navigator.goSearch(context, video.name)
                }
            } else {
                navigator.goDetail(
                    context,
                    id,
                    video.sourceKey ?: apiConfig.homeSourceBean.key,
                    Intent()
                        .putExtra("pic", video.pic)
                        .putExtra("name", video.name),
                )
            }
        }
    }

    // 订阅地址解析为多仓（接口合集）且尚未选择线路时，进入首页立即弹出线路选择
    LaunchedEffect(pendingApiLines) {
        if (pendingApiLines.isNotEmpty()) showApiLineDialog = true
    }

    // 站点弹窗与多仓弹窗共用同一份线路列表：待选状态优先，其余按当前订阅地址已保存的线路
    val lineDialogItems = if (pendingApiLines.isNotEmpty()) pendingApiLines else apiLines

    // 没有任何可用站点时不弹站点选择（避免弹出空列表），给出提示而不是静默无响应
    val openSourceDialog: () -> Unit = {
        if (apiConfig.getSourceBeanList().any { it.hide == 0 }) {
            // 每次弹出前按当前地址重新匹配多仓绑定关系，决定是否显示「多仓」入口
            homeViewModel.refreshApiLines()
            showSourceDialog = true
        } else if (lineDialogItems.isNotEmpty()) {
            // 多仓尚未选线路时没有可用站点：站点胶囊直接打开多仓线路列表
            showApiLineDialog = true
        } else {
            toastText = context.getString(uiR.string.toast_no_available_source)
        }
    }

    // 首页无输入框，进入后必须主动把焦点交给分类条，否则遥控方向键无法唤醒焦点系统
    var homeInitialFocusDone by remember { mutableStateOf(false) }
    LaunchedEffect(sorts.size, embeddedPage) {
        if (homeInitialFocusDone || embeddedPage.isNotEmpty() || sorts.isEmpty()) return@LaunchedEffect
        delay(120)
        homeInitialFocusDone = runCatching { categoryFocusRequester.requestFocus() }.isSuccess
    }

    PolarisScaffold(
        modifier = Modifier.onPreviewKeyEvent { event ->
            if (event.key == Key(android.view.KeyEvent.KEYCODE_MENU) &&
                event.type == KeyEventType.KeyDown
            ) {
                openSourceDialog()
                true
            } else {
                false
            }
        },
        topBar = {
            // 竖屏切到历史/收藏等内嵌页时隐藏顶栏，避免胶囊和按钮盖在页面标题上
            if (!(windowSize == PolarisWindowSize.Compact && embeddedPage.isNotEmpty())) {
                HomeTopBar(
                    sourceName = sourceName.ifBlank { stringResource(uiR.string.app_name) },
                    compact = windowSize == PolarisWindowSize.Compact,
                    showSource = showSourceCapsule,
                    // 横屏搜索入口移到左侧导航顶部，顶栏只保留站点选择
                    showSearch = windowSize == PolarisWindowSize.Compact,
                    // 站点选择入口移到右上角
                    onSource = openSourceDialog,
                    onSearch = { navigator.goSearch(context) },
                )
            }
        },
        sideRail = {
            if (showRail) {
                HomeSideRail(
                    selectedPage = embeddedPage,
                    historyChecking = historyChecking,
                    historyHasUpdate = historyHasUpdate,
                    homeFocusRequester = homeNavFocusRequester,
                    onSearch = { navigator.goSearch(context) },
                    onHome = {
                        if (embeddedPage.isNotEmpty()) embeddedPage = "" else selectedId = "my0"
                    },
                    onHistory = { embeddedPage = "history" },
                    onLive = { navigator.goLive(context) },
                    onCollect = { embeddedPage = "collect" },
                    onPush = { embeddedPage = "push" },
                    onDrive = { embeddedPage = "drive" },
                    onSetting = { navigator.goSetting(context) },
                )
            }
        },
        bottomBar = {
            if (!showRail) {
                PolarisBottomBar(
                    selectedPage = embeddedPage,
                    historyChecking = historyChecking,
                    historyHasUpdate = historyHasUpdate,
                    homeFocusRequester = homeNavFocusRequester,
                    onHome = {
                        if (embeddedPage.isNotEmpty()) embeddedPage = "" else selectedId = "my0"
                    },
                    onHistory = { embeddedPage = "history" },
                    onLive = { navigator.goLive(context) },
                    onCollect = { embeddedPage = "collect" },
                    onDrive = { embeddedPage = "drive" },
                    onSetting = { navigator.goSetting(context) },
                )
            }
        },
        backdrop = {
            if (windowSize != PolarisWindowSize.Compact) {
                // 横屏仅使用壁纸；未设置壁纸时回退 Box-Kotlin 默认背景
                // 同时把首页海报取色写入全局快照，避免横屏旋转到竖屏后独立页面背景为空显示为黑
                val landscapePic = recommendState.items.firstOrNull { !it.pic.isNullOrBlank() }?.pic
                    ?: homeVideos.firstOrNull { !it.pic.isNullOrBlank() }?.pic
                val landscapeColor = rememberPosterSurfaceColor(landscapePic)
                SideEffect {
                    PolarisBackdropState.picUrl = landscapePic
                    PolarisBackdropState.color = landscapeColor
                }
                PolarisWallpaperBackdrop(fallback = painterResource(uiR.drawable.app_bg))
            } else {
                val sort = selectedSort
                val catalog = when {
                    sort == null || sort.id == "my0" -> recommendState.items
                    else -> categoryStates[sort.id]?.items.orEmpty()
                }
                val pic = catalog.firstOrNull { !it.pic.isNullOrBlank() }?.pic
                    ?: homeVideos.firstOrNull { !it.pic.isNullOrBlank() }?.pic
                // 在这里读取滑动进度色：颜色每帧变化时只重组背景层，不影响列表与 Hero
                val heroColor = heroProgressColorState.value ?: heroFallbackColor
                // 同步给全局快照：设置页等独立页面复用同一份竖屏取色背景
                SideEffect {
                    PolarisBackdropState.picUrl = heroPic
                    PolarisBackdropState.color = heroColor
                }
                // 内嵌页（历史/收藏/文件/推送）沿用同一份取色，背景改为虚化海报
                if (embeddedPage.isEmpty()) {
                    PolarisImmersiveBackdrop(
                        pic = pic,
                        color = heroColor,
                        posterAlpha = 0f,
                        animateColor = false,
                    )
                } else {
                    PolarisBlurredPosterBackdrop(pic = heroPic, color = heroColor)
                }
            }
        },
        // 竖屏 Hero 贯穿状态栏，顶栏悬浮其上（竖屏沉浸式设计）
        edgeToEdgeTop = windowSize == PolarisWindowSize.Compact,
        // 与内嵌页保持同一条避让路径：横屏全额避让挖孔，不再按内容留白扣除，
        // 否则内容留白小于挖孔宽度时首页会压进安全区（内嵌页因不扣除而正常）
        landscapeSideTrim = 0.dp,
        // 竖屏底栏为液态玻璃胶囊，悬浮在内容之上，内容延伸到屏幕底部
        floatingBottomBar = windowSize == PolarisWindowSize.Compact,
    ) {
        // 旧系统 statusBars insets 为 0，补上状态栏高度兜底，避免内嵌页内容顶到状态栏
        val embeddedTopInsets = WindowInsets.statusBars.union(
            WindowInsets(0, legacyStatusBarHeightPx(), 0, 0)
        )
        Column(
            Modifier.fillMaxSize()
                .then(
                    // 竖屏内嵌页隐藏顶栏后，内容自行避开状态栏
                    if (windowSize == PolarisWindowSize.Compact && embeddedPage.isNotEmpty()) {
                        Modifier.windowInsetsPadding(embeddedTopInsets)
                    } else {
                        Modifier
                    }
                )
                .padding(
                    // 竖屏 Hero 需要全宽铺满，左右留白交给各内容区自行控制；顶部也不留白以贯穿状态栏
                    horizontal = if (embeddedPage.isEmpty() && windowSize != PolarisWindowSize.Compact) 20.dp else 0.dp,
                    vertical = if (embeddedPage.isEmpty() && windowSize != PolarisWindowSize.Compact) 8.dp else 0.dp,
                )
        ) {
            if (embeddedPage.isNotEmpty()) {
                when (embeddedPage) {
                    "history" -> EmbeddedHistoryContent(
                        navigator = navigator,
                        context = context,
                    )
                    "collect" -> EmbeddedCollectContent(
                        navigator = navigator,
                        context = context,
                    )
                    "push" -> EmbeddedPushContent()
                    "drive" -> EmbeddedDriveContent(navigator)
                }
            } else {
            // 当前内容刷新：推荐页重载推荐，分类页重新拉取当前分类
            val refreshCurrent: () -> Unit = {
                if (current.id == "my0") recommendViewModel.load(force = true)
                else categoryViewModel.refresh(current)
            }
            // 下拉刷新：等待内容真正加载完成后收起指示器。
            // 不能只依赖 loading 变化（刷新命中缓存时 loading 可能不变），
            // 否则指示器会永远转圈；这里用轮询 + 超时兜底保证一定能收起。
            LaunchedEffect(pullRefreshing, current.id) {
                if (!pullRefreshing) return@LaunchedEffect
                val id = current.id
                // 给刷新一个真正开始的时间，避免加载尚未置位就误判为完成
                delay(400)
                var waited = 400L
                while (pullRefreshing && waited < 15_000L) {
                    val loading = if (id == "my0") {
                        recommendState.loading
                    } else {
                        categoryStates[id]?.loading == true
                    }
                    if (!loading) {
                        pullRefreshing = false
                        break
                    }
                    delay(200)
                    waited += 200
                }
                if (pullRefreshing) pullRefreshing = false
            }
            val onSelectSort: (MovieSort.SortData) -> Unit = { sort ->
                if (selectedSort?.id == sort.id && sort.filters.isNotEmpty()) {
                    filterSort = sort
                } else {
                    selectedId = sort.id ?: "my0"
                }
            }
            val onFocusSelectSort: (MovieSort.SortData) -> Unit = { sort ->
                // 遥控器焦点切换即刷新内容区（筛选弹窗仍由确认键触发）
                if (sort.id != selectedSort?.id) {
                    selectedId = sort.id ?: "my0"
                }
            }
            if (windowSize == PolarisWindowSize.Compact) {
                // 竖屏：Hero、分类条与卡片作为同一个网格整体滚动，下拉刷新从页面顶部触发
                if (showHomeLoading) {
                    Box(Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) {
                        PolarisLoading()
                    }
                } else HomeCompactContent(
                    sorts = displaySorts,
                    selectedId = current.id.orEmpty(),
                    current = current,
                    recommendState = recommendState,
                    categoryState = current.takeIf { it.id != "my0" }?.let { sort ->
                        categoryStates[sort.id] ?: CategoryState(
                            key = sort.id.orEmpty(),
                            browseId = sort.id.orEmpty(),
                            browseFlag = sort.flag,
                            loading = true,
                        )
                    },
                    heroVideos = heroVideos,
                    heroSort = current,
                    gridState = gridState,
                    gridFocusRequester = gridFocusRequester,
                    categoryFocusRequester = categoryFocusRequester,
                    pullRefreshing = pullRefreshing,
                    onRefresh = {
                        pullRefreshing = true
                        refreshCurrent()
                    },
                    onSelectSort = onSelectSort,
                    onFocusSelectSort = onFocusSelectSort,
                    onRefreshContent = { categoryViewModel.refresh(current) },
                    onLoadMore = { categoryViewModel.loadMore(current) },
                    onFolderBack = { categoryViewModel.popFolder(current) },
                    onVideoClick = onVideoClick,
                    onGridFocused = { cardAreaFocused = it },
                    onToggleDelete = { recommendViewModel.toggleDeleteMode() },
                    onDeleteHistory = { video -> recommendViewModel.deleteHistory(video) },
                    onRetryRecommend = { recommendViewModel.load(force = true) },
                    onHeroColor = onHeroColor,
                )
            } else {
            // 第一项为热门推荐，其余为站点分类；分类横排置于卡片列表顶部
            Box(Modifier.fillMaxWidth()) {
                CategoryStrip(
                    sorts = displaySorts,
                    selectedId = current.id.orEmpty(),
                    recommendMode = recommendState.mode,
                    hasRecommendItems = recommendState.items.isNotEmpty(),
                    gridFocusRequester = gridFocusRequester,
                    selectedFocusRequester = categoryFocusRequester,
                    onUpKey = refreshCurrent,
                    onSelect = onSelectSort,
                    onFocusSelect = onFocusSelectSort,
                )
            }
            // 分类条与首行卡片之间只留少量间距，同时保证首行放大不被裁切
            Spacer(Modifier.height(4.dp))
            val homeContent: @Composable () -> Unit = {
                when {
                    current.id == "my0" -> RecommendContent(
                        state = recommendState,
                        gridState = gridState,
                        gridFocusRequester = gridFocusRequester,
                        categoryFocusRequester = categoryFocusRequester,
                        onGridFocused = { cardAreaFocused = it },
                        onLoad = { recommendViewModel.load(force = true) },
                        onToggleDelete = { recommendViewModel.toggleDeleteMode() },
                        onClick = { video -> onVideoClick(video, current) },
                        onDelete = { video -> recommendViewModel.deleteHistory(video) },
                    )
                    else -> {
                        val state = categoryStates[current.id] ?: CategoryState(
                            key = current.id.orEmpty(),
                            browseId = current.id.orEmpty(),
                            browseFlag = current.flag,
                            loading = true,
                        )
                        CategoryContent(
                            state = state,
                            gridState = gridState,
                            gridFocusRequester = gridFocusRequester,
                            categoryFocusRequester = categoryFocusRequester,
                            onGridFocused = { cardAreaFocused = it },
                            onRefresh = { categoryViewModel.refresh(current) },
                            onLoadMore = { categoryViewModel.loadMore(current) },
                            onFolderBack = { categoryViewModel.popFolder(current) },
                            onClick = { video -> onVideoClick(video, current) },
                        )
                    }
                }
            }
            Box(Modifier.fillMaxWidth().weight(1f)) {
                if (showHomeLoading) {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        PolarisLoading()
                    }
                } else {
                    homeContent()
                }
            }
            }
            }
        }
    }

    if (showSourceDialog) {
        val dialog = remember {
            HomeSourceDialog(
                context = context,
                sources = apiConfig.getSourceBeanList().filter { it.hide == 0 },
                currentKey = apiConfig.homeSourceBean.key,
                hasMultiRepo = apiLines.isNotEmpty(),
                onMultiRepo = {
                    showSourceDialog = false
                    showApiLineDialog = true
                },
                onDismiss = { showSourceDialog = false },
                onSelect = { bean ->
                    showSourceDialog = false
                    onSourceSelected(bean)
                },
            )
        }
        DisposableEffect(dialog) {
            dialog.show()
            onDispose { runCatching { if (dialog.isShowing) dialog.dismiss() } }
        }
    }

    val activeFilterSort = filterSort
    if (activeFilterSort != null) {
        val dialog = remember(activeFilterSort) {
            HomeFilterDialog(
                context = context,
                sort = activeFilterSort,
                onDismiss = { filterSort = null },
                onSelect = { key, value ->
                    categoryViewModel.applyFilter(activeFilterSort, key, value)
                    filterSort = null
                },
                onClear = {
                    categoryViewModel.clearFilters(activeFilterSort)
                    filterSort = null
                },
            )
        }
        DisposableEffect(dialog) {
            dialog.show()
            onDispose { runCatching { if (dialog.isShowing) dialog.dismiss() } }
        }
    }

    if (showApiLineDialog && lineDialogItems.isNotEmpty()) {
        val dialog = remember(lineDialogItems) {
            HomeApiLineDialog(
                context = context,
                lines = lineDialogItems,
                onDismiss = { showApiLineDialog = false },
                onSelect = { url ->
                    showApiLineDialog = false
                    homeViewModel.chooseApiLine(url)
                },
            )
        }
        DisposableEffect(dialog) {
            dialog.show()
            onDispose { runCatching { if (dialog.isShowing) dialog.dismiss() } }
        }
    }

    // 无订阅地址提示：尺寸与文案同 TipDialog（vs_440 面板、vs_30 内边距，仅显示错误信息）
    if (configError != null) {
        val message = configError ?: ""
        val dialog = remember(message) {
            HomeConfigErrorDialog(
                context = context,
                message = message,
                onSetting = {
                    homeViewModel.consumeConfigError()
                    navigator.goSetting(context)
                },
                onDismiss = { homeViewModel.consumeConfigError() },
            )
        }
        DisposableEffect(dialog) {
            dialog.show()
            onDispose { runCatching { if (dialog.isShowing) dialog.dismiss() } }
        }
    }
}

/**
 * 竖屏首页内容：Hero、分类条与卡片放在同一个 LazyVerticalGrid 中整体滚动，
 * 下拉刷新从页面顶部（Hero 之上）开始触发。
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
private fun HomeCompactContent(
    sorts: List<MovieSort.SortData>,
    selectedId: String,
    current: MovieSort.SortData,
    recommendState: RecommendState,
    categoryState: CategoryState?,
    heroVideos: List<Movie.Video>,
    heroSort: MovieSort.SortData,
    gridState: LazyGridState,
    gridFocusRequester: FocusRequester,
    categoryFocusRequester: FocusRequester,
    pullRefreshing: Boolean,
    onRefresh: () -> Unit,
    onSelectSort: (MovieSort.SortData) -> Unit,
    onFocusSelectSort: (MovieSort.SortData) -> Unit,
    onRefreshContent: () -> Unit,
    onLoadMore: () -> Unit,
    onFolderBack: () -> Unit,
    onVideoClick: (Movie.Video, MovieSort.SortData) -> Unit,
    onGridFocused: (Boolean) -> Unit,
    onToggleDelete: () -> Unit,
    onDeleteHistory: (Movie.Video) -> Unit,
    onRetryRecommend: () -> Unit,
    onHeroColor: (Color) -> Unit,
) {
    // 列数与收藏/历史/详情统一：竖屏 3 列、手机横屏 5 列、平板/电视横屏 6 列；
    // 手机横屏画布收窄到 1024dp 后列数同步减一，保证卡片物理尺寸不被压小
    val span = when (LocalWindowSize.current) {
        PolarisWindowSize.Compact -> 3
        PolarisWindowSize.Medium -> 5
        PolarisWindowSize.Expanded -> 6
    }
    // 推荐标题需在 Composable 上下文中解析，LazyGridScope DSL 内不能直接调用 stringResource
    val recommendTitle = when (recommendState.mode) {
        RecommendMode.Douban -> stringResource(R.string.home_recommend_douban)
        RecommendMode.Site -> stringResource(R.string.home_recommend_site)
        RecommendMode.History -> stringResource(R.string.home_recommend_history)
    }
    // 整页滚动时仍需在接近底部时自动加载下一页
    LaunchedEffect(gridState, categoryState?.items?.size, categoryState?.ended) {
        snapshotFlow { gridState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: -1 }
            .collect { last ->
                val count = categoryState?.items?.size ?: 0
                if (count > 0 && last >= count - 4) onLoadMore()
            }
    }
    val heroItemCount = if (heroVideos.isNotEmpty()) 1 else 0
    val categoryIndex = heroItemCount
    // 悬浮分类条使用独立焦点入口，避免覆盖网格内分类条的焦点绑定
    val floatingCategoryRequester = remember { FocusRequester() }
    // 吸附线取顶栏（胶囊）底部：原位分类条顶部越过该线时，立即由同位置的悬浮条接管
    val density = LocalDensity.current
    val statusBarPx = WindowInsets.statusBars.getTop(density) + legacyStatusBarHeightPx()
    val absorbLinePx = statusBarPx + with(density) { 40.dp.toPx() }
    // 吸附状态用 snapshotFlow + 滞回判定：越过吸顶线立即吸附，完全退回线下才取消，
    // 避免在临界位置来回抖动/闪烁。
    var stickyCategories by remember { mutableStateOf(false) }
    // 小死区滞回：越过吸顶线立即吸附，回滚超过 8dp 才取消，避免临界处来回闪烁
    val stickyHysteresisPx = with(density) { 8.dp.toPx() }
    LaunchedEffect(absorbLinePx, stickyHysteresisPx, categoryIndex) {
        snapshotFlow {
            val info = gridState.layoutInfo
            val categoryItem = info.visibleItemsInfo.firstOrNull { it.index == categoryIndex }
            // 分类条已完全滚出视口上方：首可见项索引越过了它
            val scrolledPast = info.visibleItemsInfo.firstOrNull()?.index?.let { it > categoryIndex } == true
            // 列表停在最顶部（未滚动）：保持原位，避免启动瞬间误吸顶
            val atTop = gridState.firstVisibleItemIndex == 0 && gridState.firstVisibleItemScrollOffset == 0
            Triple(categoryItem?.offset?.y, scrolledPast, atTop)
        }.collect { (categoryTop, scrolledPast, atTop) ->
            val next = when {
                atTop -> false
                categoryTop != null -> if (stickyCategories) {
                    // 已吸附：完全退回吸附线以下才取消（8dp 滞回，防临界抖动）
                    categoryTop.toFloat() <= absorbLinePx + stickyHysteresisPx
                } else {
                    // 未吸附：原位分类条顶边滚到吸附线才吸顶
                    categoryTop.toFloat() <= absorbLinePx
                }
                // 分类条不在可见项里：只有确认它已被滚到视口上方才吸顶
                else -> scrolledPast
            }
            stickyCategories = next
        }
    }
    // 卡片区左右滑动切换分类：左滑下一分类、右滑上一分类；Hero 与分类条自身的横向滚动由子级优先消费
    val swipeThresholdPx = with(density) { 48.dp.toPx() }
    // 吸附条覆盖式悬浮（标准 sticky 行为）：原位条完全滑入顶栏下方后才接管，不会出现两条分类条
    Box(
        Modifier
            .fillMaxSize()
            .pointerInput(sorts, selectedId) {
                var dragTotalX = 0f
                detectHorizontalDragGestures(
                    onDragStart = { dragTotalX = 0f },
                    onDragCancel = { dragTotalX = 0f },
                    onDragEnd = {
                        val currentIndex = sorts.indexOfFirst { it.id == selectedId }
                        if (currentIndex >= 0 && abs(dragTotalX) >= swipeThresholdPx) {
                            val targetIndex = if (dragTotalX < 0f) currentIndex + 1 else currentIndex - 1
                            sorts.getOrNull(targetIndex)?.let(onFocusSelectSort)
                        }
                        dragTotalX = 0f
                    },
                ) { _, dragAmount ->
                    dragTotalX += dragAmount
                }
            }
    ) {
    androidx.compose.material3.pulltorefresh.PullToRefreshBox(
        isRefreshing = pullRefreshing,
        onRefresh = onRefresh,
        modifier = Modifier.fillMaxSize(),
    ) {
        CompositionLocalProvider(LocalBringIntoViewSpec provides CenterBringIntoViewSpec) {
        LazyVerticalGrid(
            columns = GridCells.Fixed(span),
            state = gridState,
            // 底部预留悬浮导航胶囊（58dp 高 + 上下留白 + 系统导航栏）的空间
            contentPadding = androidx.compose.foundation.layout.PaddingValues(bottom = 96.dp),
            // 卡片项自带 3dp 左右留白，横向 6dp 与之合计 12dp，与纵向间距一致
            horizontalArrangement = Arrangement.spacedBy(PosterGridSpacing),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier
                .fillMaxSize()
                .focusRequester(gridFocusRequester)
                .onFocusChanged { onGridFocused(it.hasFocus) },
        ) {
            if (heroVideos.isNotEmpty()) {
                item(span = { GridItemSpan(maxLineSpan) }) {
                    HomeHeroSpotlight(
                        videos = heroVideos,
                        onColor = onHeroColor,
                        onClick = { video -> onVideoClick(video, heroSort) },
                    )
                }
            } else {
                // Hero 无数据（如豆瓣接口异常）时保留占位高度，避免分类条与卡片直接顶到状态栏
                item(span = { GridItemSpan(maxLineSpan) }) {
                    HomeHeroPlaceholder(backdropColor = PolarisBackdropState.color)
                }
            }
            // 分类条原位 item：滚动时由外层悬浮条接管；接管期间原位条隐藏，避免出现两条
            item(span = { GridItemSpan(maxLineSpan) }) {
                Box(
                    Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 10.dp, vertical = 10.dp)
                        .graphicsLayer { alpha = if (stickyCategories) 0f else 1f },
                ) {
                    CategoryStrip(
                        sorts = sorts,
                        selectedId = selectedId,
                        recommendMode = recommendState.mode,
                        hasRecommendItems = recommendState.items.isNotEmpty(),
                        gridFocusRequester = gridFocusRequester,
                        selectedFocusRequester = categoryFocusRequester,
                        onSelect = onSelectSort,
                        onFocusSelect = onFocusSelectSort,
                    )
                }
            }
            if (current.id == "my0") {
                if (recommendState.mode == RecommendMode.History) {
                    item(span = { GridItemSpan(maxLineSpan) }) {
                        SectionHeader(
                            title = recommendTitle,
                            action = {
                                PolarisChip(
                                    text = if (recommendState.deleteMode) {
                                        stringResource(R.string.home_delete_done)
                                    } else stringResource(R.string.home_delete),
                                    selected = recommendState.deleteMode,
                                    onClick = onToggleDelete,
                                )
                            },
                        )
                    }
                }
                when {
                    recommendState.loading -> item(span = { GridItemSpan(maxLineSpan) }) { PolarisLoading() }
                    recommendState.items.isEmpty() -> item(span = { GridItemSpan(maxLineSpan) }) {
                        Column(
                            Modifier.fillMaxWidth().padding(24.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            PolarisEmpty(stringResource(R.string.home_empty))
                            Spacer(Modifier.height(12.dp))
                            PolarisChip(stringResource(uiR.string.hm_retry), selected = false, onClick = onRetryRecommend)
                        }
                    }
                    else -> itemsIndexed(
                        recommendState.items,
                        key = { index, video -> "${video.id ?: video.name ?: video.pic}_$index" },
                    ) { index, video ->
                        CompactPosterItem(index, span, categoryFocusRequester) {
                            PosterCard(
                                title = video.name ?: "",
                                imageUrl = video.pic,
                                subtitle = video.note ?: video.type,
                                badge = if (recommendState.mode == RecommendMode.History && recommendState.deleteMode) {
                                    stringResource(R.string.home_delete)
                                } else null,
                                onClick = {
                                    if (recommendState.mode == RecommendMode.History && recommendState.deleteMode) {
                                        onDeleteHistory(video)
                                    } else onVideoClick(video, current)
                                },
                                onLongClick = { onVideoClick(video, current) },
                            )
                        }
                    }
                }
            } else if (categoryState == null) {
                item(span = { GridItemSpan(maxLineSpan) }) { PolarisLoading() }
            } else {
                if (categoryState.stack.isNotEmpty()) {
                    item(span = { GridItemSpan(maxLineSpan) }) {
                        Box(Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 4.dp)) {
                            PolarisChip(stringResource(R.string.home_back), selected = false, onClick = onFolderBack)
                        }
                    }
                }
                when {
                    categoryState.loading && categoryState.items.isEmpty() ->
                        item(span = { GridItemSpan(maxLineSpan) }) { PolarisLoading() }
                    categoryState.error != null && categoryState.items.isEmpty() ->
                        item(span = { GridItemSpan(maxLineSpan) }) {
                            PolarisError(categoryState.error, onRetry = onRefreshContent)
                        }
                    categoryState.items.isEmpty() ->
                        item(span = { GridItemSpan(maxLineSpan) }) { PolarisEmpty(stringResource(R.string.home_empty)) }
                    else -> {
                        itemsIndexed(
                            categoryState.items,
                            key = { index, video -> "${video.id ?: video.name ?: video.pic}_$index" },
                        ) { index, video ->
                            CompactPosterItem(index, span, categoryFocusRequester) {
                                PosterCard(
                                    title = video.name ?: "",
                                    imageUrl = video.pic,
                                    subtitle = video.note ?: video.type,
                                    onClick = { onVideoClick(video, current) },
                                    onLongClick = { onVideoClick(video, current) },
                                )
                            }
                        }
                        if (categoryState.loadingMore) {
                            item(span = { GridItemSpan(maxLineSpan) }) {
                                Box(Modifier.fillMaxWidth().padding(16.dp), contentAlignment = Alignment.Center) {
                                    PolarisLoading(text = "", modifier = Modifier.height(40.dp))
                                }
                            }
                        } else if (categoryState.ended) {
                            item(span = { GridItemSpan(maxLineSpan) }) {
                                Box(Modifier.fillMaxWidth().padding(16.dp), contentAlignment = Alignment.Center) {
                                    Text(
                                        stringResource(R.string.home_no_more),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
    }
    // 吸顶分类条：固定在顶栏（站点胶囊/搜索按钮）下方，与原位条同高同边距；
    // 直接切换不做位移动画，避免临界处闪烁与回弹感
    if (stickyCategories) {
        Box(
            Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth()
                .windowInsetsPadding(
                    WindowInsets.statusBars.union(
                        WindowInsets(0, legacyStatusBarHeightPx(), 0, 0)
                    )
                )
                // 40dp（顶栏高度）+ 10dp（原位条上下留白），保证接管瞬间位置与原位条一致
                .padding(top = 50.dp)
                // 分类条本身不铺背景栏，滚到顶栏下方直接悬浮
                .padding(horizontal = 10.dp),
        ) {
            CategoryStrip(
                sorts = sorts,
                selectedId = selectedId,
                recommendMode = recommendState.mode,
                hasRecommendItems = recommendState.items.isNotEmpty(),
                gridFocusRequester = gridFocusRequester,
                selectedFocusRequester = floatingCategoryRequester,
                onSelect = onSelectSort,
                onFocusSelect = onFocusSelectSort,
            )
        }
    }
    }
}

/**
 * 居中 + 死区滚动：
 * 聚焦项中心位于视口中间 30%~70% 区域时完全不滚动（行内左右切换、中间行聚焦保持静止，不抖动）；
 * 落在上下边缘区域时才平滑滚动到视口中心，兼顾遥控观感与首尾行放大空间。
 */
private val CenterBringIntoViewSpec = object : BringIntoViewSpec {
    override fun calculateScrollDistance(offset: Float, size: Float, containerSize: Float): Float {
        if (containerSize <= 0f) return 0f
        val center = offset + size / 2f
        val deadStart = containerSize * 0.30f
        val deadEnd = containerSize * 0.70f
        if (center in deadStart..deadEnd) return 0f
        return center - containerSize / 2f
    }
}

/** 竖屏卡片项：负责左右留白，并在第一行按上键时把焦点交还分类条 */
@Composable
private fun CompactPosterItem(
    index: Int,
    span: Int,
    categoryFocusRequester: FocusRequester,
    content: @Composable () -> Unit,
) {
    Box(
        Modifier
            .padding(horizontal = PosterGridItemPadding)
            .onPreviewKeyEvent { event ->
                if (index < span && event.type == KeyEventType.KeyDown && event.key == Key.DirectionUp) {
                    runCatching { categoryFocusRequester.requestFocus() }
                    true
                } else false
            }
    ) {
        content()
    }
}

@Composable
private fun HomeTopBar(
    sourceName: String,
    compact: Boolean,
    showSource: Boolean,
    showSearch: Boolean,
    onSource: () -> Unit,
    onSearch: () -> Unit,
) {
    val datePattern = stringResource(uiR.string.hm_date1) + " | " + stringResource(uiR.string.hm_date2)
    val timeText by produceState(initialValue = "") {
        val format = SimpleDateFormat(datePattern, Locale.getDefault())
        while (true) {
            value = format.format(Date())
            delay(1_000)
        }
    }
    val online by rememberNetworkOnline()
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(
                // 横屏与左侧导航背景胶囊左边缘平齐（导航栏容器左边距 10dp）
                start = if (compact) 12.dp else 10.dp,
                end = if (compact) 12.dp else 14.dp,
                top = if (compact) 4.dp else 6.dp,
                bottom = if (compact) 4.dp else 6.dp,
            ),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // 左上角统一使用玻璃胶囊作为站点选择入口，横竖屏一致；可在设置页关闭显示
        Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
            if (showSource) {
                SourceCapsule(
                    name = sourceName,
                    compact = compact,
                    onClick = onSource,
                )
            }
        }
        // 右侧整组靠齐屏幕右边；竖屏隐藏 wifi 与时间，避免挤压按钮
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (!compact) {
                // 时间与网络用主题色胶囊承托，避免压在壁纸上看不清
                Row(
                    modifier = Modifier
                        .background(
                            MaterialTheme.colorScheme.surface.copy(alpha = 0.80f),
                            RoundedCornerShape(50),
                        )
                        .padding(horizontal = 12.dp, vertical = 5.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        PolarisIcons.Wifi,
                        contentDescription = null,
                        tint = if (online) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.error,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(Modifier.width(10.dp))
                    Text(
                        text = timeText,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                    )
                }
                Spacer(Modifier.width(12.dp))
            }
            if (showSearch) {
                PolarisIconButton(
                    PolarisIcons.Search,
                    stringResource(uiR.string.hm_search),
                    onSearch,
                    // 竖屏触摸场景图标按钮适当放大，提升点击热区
                    size = if (compact) 44.dp else 36.dp,
                )
            }
        }
    }
}

/**
 * 站点选择胶囊入口：左上角胶囊内显示当前站点名与下拉箭头，点击打开站点选择。
 * 横竖屏共用同一形态，仅尺寸略有差异。
 */
@Composable
private fun SourceCapsule(
    name: String,
    compact: Boolean,
    onClick: () -> Unit,
) {
    val shape = RoundedCornerShape(50)
    Row(
        modifier = Modifier
            .widthIn(max = if (compact) 264.dp else 260.dp)
            .heightIn(min = if (compact) 40.dp else 36.dp)
            // 胶囊底色跟随主题 surface + 玻璃高光，文字用 onSurface 保证各主题可读
            .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.80f), shape)
            .polarisGlass(shape, alpha = 0.08f, borderAlpha = 0.28f)
            .polarisFocus(shape = shape, scale = 1.04f, onClick = onClick)
            .clip(shape)
            .padding(
                horizontal = if (compact) 16.dp else 14.dp,
                vertical = if (compact) 8.dp else 6.dp,
            ),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = name,
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            // 站名超长时无论是否聚焦都持续滚动，避免省略号丢失站点信息
            modifier = Modifier
                .weight(1f, fill = false)
                .polarisMarquee(),
        )
        Spacer(Modifier.width(6.dp))
        Icon(
            PolarisIcons.ArrowDown,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(if (compact) 18.dp else 16.dp),
        )
    }
}

private val HERO_RATING_REGEX = Regex("评分[:：]?\\s*(\\d+(?:\\.\\d+)?)")
private val HERO_SCORE_SUFFIX_REGEX = Regex("^(\\d+(?:\\.\\d+)?)\\s*分$")

/** 从备注中提取评分文案，非评分备注（如“更新至12集”）原样返回 */
@Composable
private fun heroRatingText(note: String?): String? {
    val text = note?.trim().orEmpty()
    if (text.isEmpty()) return null
    val score = HERO_RATING_REGEX.find(text)?.groupValues?.getOrNull(1)
        ?: HERO_SCORE_SUFFIX_REGEX.find(text)?.groupValues?.getOrNull(1)
    val scoreValue = score?.toFloatOrNull()
    return when {
        scoreValue != null -> if (scoreValue != 0f) stringResource(R.string.home_hero_rating, score) else null
        else -> text
    }
}

/**
 * 竖屏首页 Hero：全宽海报轮播。
 * 海报铺满并向下渐隐到页面背景，底部居中显示片名、评分与轮播指示点，每 6 秒自动切换。
 */
@Composable
private fun HomeHeroSpotlight(
    videos: List<Movie.Video>,
    onColor: (Color) -> Unit,
    onClick: (Movie.Video) -> Unit,
) {
    if (videos.isEmpty()) return
    val count = videos.size
    val pagerState = rememberPagerState(
        initialPage = count * (HERO_PAGES_PER_SET / 2),
        pageCount = { count * HERO_PAGES_PER_SET },
    )
    val heroHeight = (LocalConfiguration.current.screenHeightDp * 0.58f)
        .dp.coerceIn(360.dp, 560.dp)
    val current = videos[pagerState.currentPage % count]

    // 背景色按 Pager 连续位置在两页取色之间插值：与海报滑动同步，
    // 不再等 settle 后瞬间跳变（那样会出现渐变层与海报不同步的撕裂感）
    val progress = pagerState.currentPage + pagerState.currentPageOffsetFraction
    val basePage = floor(progress).toInt()
    val fraction = (progress - basePage).coerceIn(0f, 1f)
    val fromPic = hdPicUrl(videos[((basePage % count) + count) % count].pic)
    val toPic = hdPicUrl(videos[(((basePage + 1) % count) + count) % count].pic)
    val fromColor = rememberPosterSurfaceColor(fromPic)
    val toColor = rememberPosterSurfaceColor(toPic)
    val backdropColor = lerp(fromColor, toColor, fraction)
    // 同步给页面背景（竖屏沉浸底色），保证海报滑动与背景变化完全一致
    SideEffect { onColor(backdropColor) }

    Box(Modifier.fillMaxWidth().height(heroHeight).clipToBounds()) {
        HorizontalPager(state = pagerState, modifier = Modifier.fillMaxSize()) { page ->
            val video = videos[page % count]
            Box(
                Modifier
                    .fillMaxSize()
                    // 取色底：图片加载完成前先铺主题色，避免白屏
                    .background(backdropColor)
                    .clickable { onClick(video) },
            ) {
                PolarisAsyncImage(
                    url = hdPicUrl(video.pic),
                    contentDescription = video.name,
                    // 铺满不留边；以顶部为基准优先保留人物与主视觉，裁掉海报最下方的演职员/版权区
                    contentScale = ContentScale.Crop,
                    alignment = Alignment.TopCenter,
                    modifier = Modifier.fillMaxSize(),
                )
                // 底部渐隐到取色背景，渐变区间同 HeroSpotlightFadeStops
                Box(
                    Modifier.fillMaxSize().background(
                        Brush.verticalGradient(
                            0.45f to Color.Transparent,
                            0.55f to backdropColor.copy(alpha = 0.22f),
                            0.65f to backdropColor.copy(alpha = 0.47f),
                            0.75f to backdropColor.copy(alpha = 0.70f),
                            0.85f to backdropColor.copy(alpha = 0.90f),
                            0.93f to backdropColor.copy(alpha = 0.975f),
                            1f to backdropColor,
                        )
                    )
                )
            }
        }
        Column(
            Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(bottom = 14.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(
                text = current.name ?: "",
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.ExtraBold,
                color = MaterialTheme.colorScheme.onSurface,
                textAlign = TextAlign.Center,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp),
            )
            heroRatingText(current.note)?.let { rating ->
                Text(
                    text = rating,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                    textAlign = TextAlign.Center,
                    maxLines = 1,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 4.dp, start = 24.dp, end = 24.dp),
                )
            }
            if (count > 1) {
                Row(
                    Modifier.fillMaxWidth().padding(top = 10.dp),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    repeat(count) { index ->
                        val active = index == pagerState.currentPage % count
                        Box(
                            Modifier
                                .padding(horizontal = 3.dp)
                                .size(width = if (active) 18.dp else 6.dp, height = 6.dp)
                                .clip(RoundedCornerShape(50))
                                .background(
                                    if (active) MaterialTheme.colorScheme.onSurface
                                    else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.24f)
                                ),
                        )
                    }
                }
            }
        }
    }
}

/** Hero 数据异常时的占位：保持与 Hero 相同高度，避免分类条与卡片顶到状态栏 */
@Composable
private fun HomeHeroPlaceholder(backdropColor: Color) {
    val heroHeight = (LocalConfiguration.current.screenHeightDp * 0.58f)
        .dp.coerceIn(360.dp, 560.dp)
    Box(
        Modifier
            .fillMaxWidth()
            .height(heroHeight)
            .background(
                Brush.verticalGradient(
                    listOf(backdropColor.copy(alpha = 0.9f), backdropColor)
                )
            )
    )
}

private const val HERO_PAGES_PER_SET = 10_000

/** 豆瓣海报改取大图，避免全宽 Hero 使用缩略图导致模糊 */
private fun hdPicUrl(raw: String?): String? = raw
    ?.replace("/s_ratio_poster/", "/l_ratio_poster/")
    ?.replace("/m_ratio_poster/", "/l_ratio_poster/")

@Composable
private fun HomeSideRail(
    selectedPage: String,
    historyChecking: Boolean,
    historyHasUpdate: Boolean,
    homeFocusRequester: FocusRequester,
    onSearch: () -> Unit,
    onHome: () -> Unit,
    onHistory: () -> Unit,
    onLive: () -> Unit,
    onCollect: () -> Unit,
    onPush: () -> Unit,
    onDrive: () -> Unit,
    onSetting: () -> Unit,
) {
    val railShape = RoundedCornerShape(26.dp)
    val searchShape = RoundedCornerShape(50)
    // 搜索区高度（顶部间距 + 胶囊高度）：导航栏以搜索按钮底部为基准垂直居中
    val searchAreaHeight = 9.dp + 38.dp
    Box(
        modifier = Modifier
            .fillMaxHeight()
            .padding(start = 10.dp, bottom = 10.dp),
    ) {
        // 搜索入口：独立于导航玻璃栏的胶囊按钮，顶部与内容区分类条水平平齐
        Box(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .padding(top = 9.dp)
                .width(76.dp * AppTextScale.scale)
                .height(38.dp)
                // 主题 surface 底：浅色/深色主题下都有稳定的文字对比度
                .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.78f), searchShape)
                .polarisGlass(searchShape, alpha = 0.08f, borderAlpha = 0.26f)
                .polarisFocus(shape = searchShape, scale = 1.06f, onClick = onSearch)
                .clip(searchShape),
            contentAlignment = Alignment.Center,
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    PolarisIcons.Search,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.size(17.dp),
                )
                Spacer(Modifier.width(6.dp))
                Text(
                    stringResource(uiR.string.hm_search),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                )
            }
        }
        // 悬浮胶囊 + 液态玻璃背景栏：以搜索按钮底部为基准整体垂直居中
        Column(
                modifier = Modifier
                    .align(Alignment.Center)
                    .offset(y = searchAreaHeight / 2)
                    .width(94.dp * AppTextScale.scale)
                    .clip(railShape)
                    // 导航栏同样使用主题 surface 底，避免透明度依赖壁纸颜色
                    .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.78f), railShape)
                    .polarisGlass(railShape, alpha = 0.06f, borderAlpha = 0.24f)
                    .padding(6.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
            RailItem(
                icon = PolarisIcons.Home,
                label = stringResource(uiR.string.act_home),
                // 分类页同样属于首页内容，只有进入历史/收藏等内嵌页时才取消首页高亮
                selected = selectedPage.isEmpty(),
                onClick = onHome,
                compact = true,
                focusRequester = homeFocusRequester,
            )
            // 启动检测更新时历史图标旋转，有更新时显示小红点
            val spin = rememberInfiniteTransition(label = "rail_history_check")
            val checkAngle by spin.animateFloat(
                initialValue = 0f,
                // 逆时针旋转，与 rotate_refresh_reverse 动画方向相同
                targetValue = -360f,
                animationSpec = infiniteRepeatable(tween(900, easing = LinearEasing)),
                label = "rail_history_angle",
            )
            RailItem(
                icon = PolarisIcons.History,
                label = stringResource(uiR.string.hm_hist),
                selected = selectedPage == "history",
                onClick = onHistory,
                compact = true,
                iconRotation = if (historyChecking) checkAngle else 0f,
                showDot = historyHasUpdate,
            )
            RailItem(
                icon = PolarisIcons.Live,
                label = stringResource(uiR.string.hm_live),
                selected = selectedPage == "live",
                onClick = onLive,
                compact = true,
            )
            RailItem(
                icon = PolarisIcons.Heart,
                label = stringResource(uiR.string.hm_fav),
                selected = selectedPage == "collect",
                onClick = onCollect,
                compact = true,
            )
            RailItem(
                icon = PolarisIcons.Push,
                label = stringResource(uiR.string.hm_push),
                selected = selectedPage == "push",
                onClick = onPush,
                compact = true,
            )
            RailItem(
                icon = PolarisIcons.Cloud,
                label = stringResource(uiR.string.hm_file),
                selected = selectedPage == "drive",
                onClick = onDrive,
                compact = true,
            )
            RailItem(
                icon = PolarisIcons.SettingsGear,
                label = stringResource(uiR.string.hm_setting),
                selected = false,
                onClick = onSetting,
                compact = true,
            )
        }
    }
}

@Composable
private fun CategoryStrip(
    sorts: List<MovieSort.SortData>,
    selectedId: String,
    recommendMode: RecommendMode,
    hasRecommendItems: Boolean,
    gridFocusRequester: FocusRequester,
    selectedFocusRequester: FocusRequester,
    onSelect: (MovieSort.SortData) -> Unit,
    onFocusSelect: (MovieSort.SortData) -> Unit,
    onUpKey: (() -> Unit)? = null,
) {
    // 首项文案跟随当前推荐来源：站点有推荐时显示“站点推荐”，其余情况显示“豆瓣热播”
    val firstLabel = when {
        recommendMode == RecommendMode.Site && hasRecommendItems -> stringResource(R.string.home_recommend_site)
        recommendMode == RecommendMode.History -> stringResource(R.string.home_recommend_history)
        else -> stringResource(R.string.home_recommend_douban)
    }
    val listState = rememberLazyListState()
    // 竖屏触摸左右切分类后把选中标签滚到偏中位置，与详情页线路条一致；横屏保留焦点驱动滚动
    val centerSelected = LocalWindowSize.current == PolarisWindowSize.Compact
    val selectedIndex = sorts.indexOfFirst { it.id == selectedId }
    LaunchedEffect(selectedId, sorts, centerSelected) {
        if (!centerSelected || selectedIndex < 0) return@LaunchedEffect
        withFrameNanos { }
        val viewport = listState.layoutInfo.let { it.viewportEndOffset - it.viewportStartOffset }
        val offset = if (viewport > 0) -viewport / 3 else 0
        runCatching { listState.animateScrollToItem(selectedIndex, offset) }
    }
    androidx.compose.foundation.lazy.LazyRow(
        state = listState,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        // 预留首尾焦点放大的空间，避免首个/末个标签的高亮边框被列表边界裁掉
        contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 6.dp, vertical = 2.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        items(sorts) { sort ->
            // 遥控焦点移动到分类即切换内容，无需再按确认键
            Box(
                Modifier
                    // 当前分类绑定焦点入口，卡片区第一行按上键时把焦点交还到这里
                    .then(
                        if (sort.id == selectedId) Modifier.focusRequester(selectedFocusRequester)
                        else Modifier
                    )
                    .onFocusChanged { state ->
                        if (state.isFocused) onFocusSelect(sort)
                    }
                    .onPreviewKeyEvent { event ->
                        when {
                            // 分类条向下：焦点进入卡片网格，恢复网格内部焦点
                            event.type == KeyEventType.KeyDown && event.key == Key.DirectionDown ->
                                runCatching {
                                    gridFocusRequester.requestFocus()
                                    true
                                }.getOrDefault(false)
                            // 横屏遥控：焦点在分类条上时按上键刷新当前分类
                            event.type == KeyEventType.KeyDown && event.key == Key.DirectionUp &&
                                onUpKey != null -> {
                                onUpKey()
                                true
                            }
                            else -> false
                        }
                    }
            ) {
                PolarisChip(
                    text = sort.name?.takeIf { it.isNotBlank() }
                        ?: if (sort.id == "my0") firstLabel else sort.id.orEmpty(),
                    selected = sort.id == selectedId,
                    // 可筛选分类在标题后加漏斗标志，筛选入口不再占用内容区顶部
                    trailingIcon = if (sort.filters.isNotEmpty()) PolarisIcons.Filter else null,
                    onClick = { onSelect(sort) },
                )
            }
        }
    }
}

@Composable
private fun RailItem(
    icon: ImageVector,
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    compact: Boolean = false,
    iconRotation: Float = 0f,
    showDot: Boolean = false,
    focusRequester: FocusRequester? = null,
) {
    // 竖排胶囊：整项圆角 20dp，选中使用品牌色底，未选中使用低透明玻璃底
    val shape = RoundedCornerShape(20.dp)
    // 外层不加裁剪，小红点可贴在按钮右上角而不被胶囊裁掉
    Box(Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(40.dp)
                .background(
                    if (selected) MaterialTheme.colorScheme.primary.copy(alpha = 0.18f)
                    else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.50f),
                    shape,
                )
                .then(if (focusRequester != null) Modifier.focusRequester(focusRequester) else Modifier)
                .polarisFocus(shape = shape, scale = 1.04f, onClick = onClick)
                .clip(shape)
                .padding(horizontal = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
        ) {
            Icon(
                icon,
                contentDescription = null,
                tint = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                modifier = Modifier
                    .size(17.dp)
                    .graphicsLayer { rotationZ = iconRotation },
            )
            Spacer(Modifier.width(8.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.titleSmall,
                color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (showDot) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .offset(x = (-6).dp, y = 3.dp)
                    .size(8.dp)
                    .background(MaterialTheme.colorScheme.primary, CircleShape),
            )
        }
    }
}

@Composable
private fun PolarisIconButton(
    icon: ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
    size: Dp = 36.dp,
) {
    val shape = CircleShape
    Box(
        modifier = Modifier
            .size(size)
            // 底色使用主题 surface：随明暗模式变化，图标用 onSurface 保证对比度
            .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.80f), shape)
            .polarisGlass(shape, alpha = 0.08f, borderAlpha = 0.28f)
            .polarisFocus(shape = shape, scale = 1.08f, onClick = onClick)
            .clip(shape),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            icon,
            contentDescription,
            tint = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.size(size * 0.45f),
        )
    }
}

@Composable
private fun RecommendContent(
    state: RecommendState,
    gridState: LazyGridState,
    gridFocusRequester: FocusRequester,
    categoryFocusRequester: FocusRequester,
    onGridFocused: (Boolean) -> Unit,
    onLoad: () -> Unit,
    onToggleDelete: () -> Unit,
    onClick: (Movie.Video) -> Unit,
    onDelete: (Movie.Video) -> Unit,
) {
    val title = when (state.mode) {
        RecommendMode.Douban -> stringResource(R.string.home_recommend_douban)
        RecommendMode.Site -> stringResource(R.string.home_recommend_site)
        RecommendMode.History -> stringResource(R.string.home_recommend_history)
    }
    Column(Modifier.fillMaxSize()) {
        // 竖屏：卡片区上方显示“推荐”标题；横屏保持紧凑布局
        if (LocalWindowSize.current == PolarisWindowSize.Compact &&
            state.mode != RecommendMode.History
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.padding(start = 14.dp, top = 12.dp),
            )
        }
        // 推荐内容直接铺卡片，不再重复显示"站点推荐"标题；仅历史模式保留操作栏
        if (state.mode == RecommendMode.History) {
            SectionHeader(
                title = title,
                action = {
                    PolarisChip(
                        text = if (state.deleteMode) {
                            stringResource(R.string.home_delete_done)
                        } else {
                            stringResource(R.string.home_delete)
                        },
                        selected = state.deleteMode,
                        onClick = onToggleDelete,
                    )
                },
            )
        }
        Box(Modifier.fillMaxSize()) {
            when {
                state.loading -> PolarisLoading()
                state.items.isEmpty() -> PolarisEmpty(stringResource(R.string.home_empty))
                else -> RecommendGrid(
                    state, gridState, gridFocusRequester, categoryFocusRequester, onGridFocused, onClick, onDelete
                )
            }
            if (!state.loading && state.items.isEmpty()) {
                // 空态提供重试入口
                Box(Modifier.align(Alignment.BottomCenter).padding(bottom = 24.dp)) {
                    PolarisChip(stringResource(uiR.string.hm_retry), selected = false, onClick = onLoad)
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun RecommendGrid(
    state: RecommendState,
    gridState: LazyGridState,
    gridFocusRequester: FocusRequester,
    categoryFocusRequester: FocusRequester,
    onGridFocused: (Boolean) -> Unit,
    onClick: (Movie.Video) -> Unit,
    onDelete: (Movie.Video) -> Unit,
) {
    val windowSize = LocalWindowSize.current
    val span = when (windowSize) {
        PolarisWindowSize.Compact -> 3
        PolarisWindowSize.Medium -> 5
        PolarisWindowSize.Expanded -> 6
    }
    val itemRequesters = remember { mutableMapOf<Int, FocusRequester>() }
    val scope = rememberCoroutineScope()
    // 用普通数组记录焦点索引：避免每次焦点变化触发整个网格重组，降低横向切换时的卡顿
    val focusIndex = remember { intArrayOf(-1) }

    fun requestItem(target: Int): Boolean {
        if (target < 0 || target >= state.items.size) return false
        // 只请求已组合并绑定好 requester 的 item，避免创建悬空 requester 导致焦点无法移动
        val requester = itemRequesters[target] ?: return false
        return runCatching { requester.requestFocus() }.isSuccess
    }

    // 目标项未组合时先滚动到该位置，等待组合完成后请求焦点
    fun moveTo(target: Int): Boolean {
        if (target < 0 || target >= state.items.size) return false
        if (requestItem(target)) return true
        scope.launch {
            gridState.animateScrollToItem(target)
            repeat(8) {
                withFrameNanos { }
                if (requestItem(target)) return@launch
            }
        }
        return true
    }

    CompositionLocalProvider(LocalBringIntoViewSpec provides CenterBringIntoViewSpec) {
    LazyVerticalGrid(
        columns = GridCells.Fixed(span),
        state = gridState,
        contentPadding = androidx.compose.foundation.layout.PaddingValues(start = 12.dp, top = 12.dp, end = 12.dp, bottom = 24.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier
            .fillMaxSize()
            .focusRequester(gridFocusRequester)
            .onFocusChanged { onGridFocused(it.hasFocus) }
            .onPreviewKeyEvent { event ->
                if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                val index = focusIndex[0]
                if (index < 0) return@onPreviewKeyEvent false
                when (event.key) {
                    // 按列上下移动，避免 Compose 默认焦点搜索跳错列
                    Key.DirectionUp -> {
                        val target = index - span
                        if (target >= 0) {
                            moveTo(target)
                        } else {
                            runCatching { categoryFocusRequester.requestFocus() }
                            true
                        }
                    }
                    Key.DirectionDown -> {
                        val target = index + span
                        if (target < state.items.size) moveTo(target) else false
                    }
                    else -> false
                }
            },
    ) {
        itemsIndexed(
            state.items,
            key = { index, video -> "${video.id ?: video.name ?: video.pic}_$index" },
        ) { index, video ->
            val requester = itemRequesters.getOrPut(index) { FocusRequester() }
            PosterCard(
                title = video.name ?: "",
                imageUrl = video.pic,
                subtitle = video.note ?: video.type,
                badge = if (state.mode == RecommendMode.History && state.deleteMode) {
                    stringResource(R.string.home_delete)
                } else null,
                focusRequester = requester,
                onFocusChanged = { focused -> if (focused) focusIndex[0] = index },
                onClick = {
                    if (state.mode == RecommendMode.History && state.deleteMode) onDelete(video) else onClick(video)
                },
                onLongClick = { onClick(video) },
            )
        }
    }
    }
}

@Composable
private fun CategoryContent(
    state: CategoryState,
    gridState: LazyGridState,
    gridFocusRequester: FocusRequester,
    categoryFocusRequester: FocusRequester,
    onGridFocused: (Boolean) -> Unit,
    onRefresh: () -> Unit,
    onLoadMore: () -> Unit,
    onFolderBack: () -> Unit,
    onClick: (Movie.Video) -> Unit,
) {
    Column(Modifier.fillMaxSize()) {
        // 分类标题与筛选按钮已合并到顶部分类条（重复信息不再展示），仅保留子分类返回入口
        if (state.stack.isNotEmpty()) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                PolarisChip(stringResource(R.string.home_back), selected = false, onClick = onFolderBack)
            }
        }
        Box(Modifier.fillMaxSize()) {
            when {
                state.loading && state.items.isEmpty() -> PolarisLoading()
                state.error != null && state.items.isEmpty() -> PolarisError(state.error, onRetry = onRefresh)
                state.items.isEmpty() -> PolarisEmpty(stringResource(R.string.home_empty))
                else -> CategoryGrid(
                    state, gridState, gridFocusRequester, categoryFocusRequester, onGridFocused, onLoadMore, onClick
                )
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun CategoryGrid(
    state: CategoryState,
    gridState: LazyGridState,
    gridFocusRequester: FocusRequester,
    categoryFocusRequester: FocusRequester,
    onGridFocused: (Boolean) -> Unit,
    onLoadMore: () -> Unit,
    onClick: (Movie.Video) -> Unit,
) {
    val windowSize = LocalWindowSize.current
    val span = when (windowSize) {
        PolarisWindowSize.Compact -> 3
        PolarisWindowSize.Medium -> 5
        PolarisWindowSize.Expanded -> 6
    }
    LaunchedEffect(gridState, state.items.size, state.ended) {
        snapshotFlow { gridState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: -1 }
            .collect { last ->
                if (last >= state.items.size - 4) onLoadMore()
            }
    }
    val itemRequesters = remember { mutableMapOf<Int, FocusRequester>() }
    val scope = rememberCoroutineScope()
    // 用普通数组记录焦点索引：避免每次焦点变化触发整个网格重组，降低横向切换时的卡顿
    val focusIndex = remember { intArrayOf(-1) }

    fun requestItem(target: Int): Boolean {
        if (target < 0 || target >= state.items.size) return false
        // 只请求已组合并绑定好 requester 的 item，避免悬空 requester 导致焦点无法移动
        val requester = itemRequesters[target] ?: return false
        return runCatching { requester.requestFocus() }.isSuccess
    }

    fun moveTo(target: Int): Boolean {
        if (target < 0 || target >= state.items.size) return false
        if (requestItem(target)) return true
        scope.launch {
            gridState.animateScrollToItem(target)
            repeat(8) {
                withFrameNanos { }
                if (requestItem(target)) return@launch
            }
        }
        return true
    }

    CompositionLocalProvider(LocalBringIntoViewSpec provides CenterBringIntoViewSpec) {
    LazyVerticalGrid(
        columns = GridCells.Fixed(span),
        state = gridState,
        contentPadding = androidx.compose.foundation.layout.PaddingValues(start = 12.dp, top = 12.dp, end = 12.dp, bottom = 24.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier
            .fillMaxSize()
            .focusRequester(gridFocusRequester)
            .onFocusChanged { onGridFocused(it.hasFocus) }
            .onPreviewKeyEvent { event ->
                if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                val index = focusIndex[0]
                if (index < 0) return@onPreviewKeyEvent false
                when (event.key) {
                    // 按列上下移动，避免默认焦点搜索跳错列
                    Key.DirectionUp -> {
                        val target = index - span
                        if (target >= 0) {
                            moveTo(target)
                        } else {
                            runCatching { categoryFocusRequester.requestFocus() }
                            true
                        }
                    }
                    Key.DirectionDown -> {
                        val target = index + span
                        if (target < state.items.size) moveTo(target) else false
                    }
                    else -> false
                }
            },
    ) {
        itemsIndexed(
            state.items,
            key = { index, video -> "${video.id ?: video.name ?: video.pic}_$index" },
        ) { index, video ->
            val requester = itemRequesters.getOrPut(index) { FocusRequester() }
            PosterCard(
                title = video.name ?: "",
                imageUrl = video.pic,
                subtitle = video.note ?: video.type,
                focusRequester = requester,
                onFocusChanged = { focused -> if (focused) focusIndex[0] = index },
                onClick = { onClick(video) },
                onLongClick = { onClick(video) },
            )
        }
        if (state.loadingMore) {
            item(span = { GridItemSpan(maxLineSpan) }) {
                Box(Modifier.fillMaxWidth().padding(16.dp), contentAlignment = Alignment.Center) {
                    PolarisLoading(text = "", modifier = Modifier.height(40.dp))
                }
            }
        } else if (state.ended && state.items.isNotEmpty()) {
            item(span = { GridItemSpan(maxLineSpan) }) {
                Box(Modifier.fillMaxWidth().padding(16.dp), contentAlignment = Alignment.Center) {
                    Text(
                        stringResource(R.string.home_no_more),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
    }
}

/**
 * 站点选择弹窗：与设置页站点弹窗同源，源越多列越多（1~3 列）、宽度同一条公式；
 * 竖屏列数由面板内部按最长站名自适应，不再单独强制单列，避免两处弹窗尺寸不一致。
 */
private class HomeSourceDialog(
    context: Context,
    private val sources: List<SourceBean>,
    private val currentKey: String?,
    private val hasMultiRepo: Boolean,
    private val onMultiRepo: () -> Unit,
    private val onDismiss: () -> Unit,
    private val onSelect: (SourceBean) -> Unit,
) : PolarisComposeDialog(context) {

    override fun onCancelDismiss() = onDismiss()

    init {
        val extraSpan = minOf(2, sources.size / 20)
        val span = extraSpan + 1
        setDialogContent { close ->
            PolarisGridSelectPanel(
                tip = stringResource(R.string.home_source_title),
                names = sources.map { it.name ?: it.key ?: "" },
                spanCount = span,
                onSelected = { index ->
                    close()
                    onSelect(sources[index])
                },
                onDismiss = {
                    close()
                    onDismiss()
                },
                selected = sources.indexOfFirst { it.key == currentKey },
                widthMm = 380 + 200 * extraSpan,
                footerText = if (hasMultiRepo) stringResource(R.string.home_multi_repo) else null,
                onFooterClick = onMultiRepo,
            )
        }
    }
}

/** 分类筛选弹窗：高度限制在屏幕 78% 内，筛选项在内部滚动，避免超出屏幕底部 */
@OptIn(ExperimentalLayoutApi::class)
private class HomeFilterDialog(
    context: Context,
    private val sort: MovieSort.SortData,
    private val onDismiss: () -> Unit,
    private val onSelect: (String, String) -> Unit,
    private val onClear: () -> Unit,
) : PolarisComposeDialog(context) {

    override fun onCancelDismiss() = onDismiss()

    init {
        setDialogContent { close ->
            val dialogHeight = (LocalConfiguration.current.screenHeightDp * 0.78f).dp
            // 默认焦点交给最上方筛选项的首个选项，避免进入弹窗即落在底部“清除筛选”上
            val initialFocus = remember { FocusRequester() }
            PolarisDialogInitialFocus(initialFocus)
            val firstFocusGroup = remember(sort) { sort.filters.indexOfFirst { !it.key.isNullOrEmpty() } }
            Surface(
                modifier = Modifier.polarisGlass(
                    shape = RoundedCornerShape(16.dp),
                    alpha = 0.05f,
                    borderAlpha = 0.55f,
                    tint = MaterialTheme.colorScheme.surface.copy(alpha = 0.95f),
                ),
                shape = RoundedCornerShape(16.dp),
                color = Color.Transparent,
            ) {
                Column(
                    Modifier
                        // 宽度与其它弹窗同一条 vs 基准（720 设计稿折算），横屏约 53% 屏宽，
                        // 不再使用独立的屏宽百分比，避免横屏下比其它弹窗大一号
                        .width(polarisVs(680))
                        .heightIn(max = dialogHeight)
                        .padding(20.dp)
                ) {
                    Text(
                        stringResource(R.string.home_filter),
                        style = MaterialTheme.typography.titleLarge,
                        // 弹窗根没有 Material 容器提供的默认内容色，必须显式取主题色，
                        // 否则深色模式下标题仍是黑色
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Spacer(Modifier.height(8.dp))
                    LazyColumn(modifier = Modifier.weight(1f, fill = false)) {
                        itemsIndexed(sort.filters) { index, filter ->
                            val filterKey = filter.key ?: return@itemsIndexed
                            Text(
                                filter.name ?: filterKey,
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(top = 10.dp, bottom = 6.dp),
                            )
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                PolarisChip(
                                    text = stringResource(R.string.home_all),
                                    selected = sort.filterSelect[filterKey].isNullOrEmpty(),
                                    modifier = if (index == firstFocusGroup) {
                                        Modifier.focusRequester(initialFocus)
                                    } else {
                                        Modifier
                                    },
                                    onClick = {
                                        close()
                                        onSelect(filterKey, "")
                                    },
                                )
                                filter.values?.forEach { (name, value) ->
                                    PolarisChip(
                                        text = name,
                                        selected = sort.filterSelect[filterKey] == value,
                                        onClick = {
                                            close()
                                            onSelect(filterKey, value)
                                        },
                                    )
                                }
                            }
                        }
                    }
                    Spacer(Modifier.height(12.dp))
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                        TextButton(onClick = {
                            close()
                            onClear()
                        }) { Text(stringResource(R.string.home_clear_filter)) }
                    }
                }
            }
        }
    }
}

/** 多仓线路选择弹窗：与设置页多仓弹窗共用同一面板，列数规则、面板宽度、选项高度完全一致 */
private class HomeApiLineDialog(
    context: Context,
    private val lines: List<Pair<String, String>>,
    private val onDismiss: () -> Unit,
    private val onSelect: (String) -> Unit,
) : PolarisComposeDialog(context) {

    override fun onCancelDismiss() = onDismiss()

    init {
        val span = minOf(3, (lines.size / 5.0).toInt().coerceAtLeast(2))
        setDialogContent { close ->
            PolarisGridSelectPanel(
                tip = stringResource(R.string.home_api_line),
                names = lines.map { it.first },
                spanCount = span,
                onSelected = { index ->
                    close()
                    onSelect(lines[index].second)
                },
                onDismiss = {
                    close()
                    onDismiss()
                },
                // 多仓尚未选择线路时没有“当前项”，不显示选中高亮
                selected = -1,
                widthMm = 380 + 150 * (span - 1),
            )
        }
    }
}

@Composable
private fun EmbeddedHistoryContent(
    navigator: AppNavigator,
    context: android.content.Context,
) {
    val viewModel: HistoryViewModel = hiltViewModel()
    val list by viewModel.historyList.collectAsStateWithLifecycle()
    val deleteMode by viewModel.deleteMode.collectAsStateWithLifecycle()
    val checking by viewModel.checking.collectAsStateWithLifecycle()
    var confirmClear by remember { mutableStateOf(false) }
    // 进入历史页主动刷新：HistoryViewModel 随首页常驻，仅靠事件可能漏刷新
    LaunchedEffect(Unit) { viewModel.loadHistory() }
    // 离开历史页时退出删除模式，避免切到其它页面再回来仍处于删除态
    DisposableEffect(Unit) { onDispose { viewModel.exitDeleteMode() } }
    // 跳转详情/设置等外部界面（宿主 Activity 进入后台）同样退出删除模式
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { viewModel.exitDeleteMode() }

    HistoryScreen(
        list = list,
        deleteMode = deleteMode,
        checking = checking,
        hasUpdate = viewModel::hasVideoUpdate,
        sourceNameOf = viewModel::sourceNameOf,
        onToggleDelete = { viewModel.toggleDeleteMode() },
        onClear = { confirmClear = true },
        onCheckUpdate = { viewModel.checkUpdate() },
        onClick = { item ->
            if (viewModel.deleteMode.value) {
                viewModel.deleteHistory(item, 0)
            } else {
                navigator.goDetail(
                    context,
                    item.id,
                    item.sourceKey,
                    Intent()
                        .putExtra("pic", item.pic)
                        .putExtra("name", item.name),
                )
            }
        },
    )

    if (confirmClear) {
        AlertDialog(
            onDismissRequest = { confirmClear = false },
            title = { Text(stringResource(uiR.string.confirm_clear_all_history)) },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.clearAll()
                    confirmClear = false
                }) { Text(stringResource(uiR.string.dialog_confirm)) }
            },
        )
    }
}

@Composable
private fun EmbeddedCollectContent(
    navigator: AppNavigator,
    context: android.content.Context,
) {
    val viewModel: CollectViewModel = hiltViewModel()
    val list by viewModel.collectList.collectAsStateWithLifecycle()
    val deleteMode by viewModel.deleteMode.collectAsStateWithLifecycle()
    var confirmClear by remember { mutableStateOf(false) }
    // 进入收藏页主动刷新：CollectViewModel 随首页常驻，仅靠事件可能漏刷新
    LaunchedEffect(Unit) { viewModel.loadCollects() }
    // 离开收藏页时退出删除模式，与历史页保持一致
    DisposableEffect(Unit) { onDispose { viewModel.exitDeleteMode() } }
    // 跳转详情/设置等外部界面（宿主 Activity 进入后台）同样退出删除模式
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { viewModel.exitDeleteMode() }

    CollectScreen(
        list = list,
        deleteMode = deleteMode,
        sourceNameOf = viewModel::sourceNameOf,
        onToggleDelete = { viewModel.toggleDeleteMode() },
        onClear = { confirmClear = true },
        onClick = { item ->
            if (viewModel.deleteMode.value) {
                viewModel.deleteCollect(item.id)
            } else {
                navigator.goDetail(
                    context,
                    item.vodId,
                    item.sourceKey,
                    Intent()
                        .putExtra("pic", item.pic)
                        .putExtra("name", item.name),
                )
            }
        },
    )

    if (confirmClear) {
        AlertDialog(
            onDismissRequest = { confirmClear = false },
            title = { Text(stringResource(uiR.string.confirm_clear_all_collect)) },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.clearAll()
                    confirmClear = false
                }) { Text(stringResource(uiR.string.dialog_confirm)) }
            },
        )
    }
}

@Composable
private fun EmbeddedPushContent() {
    val viewModel: PushViewModel = hiltViewModel()
    androidx.compose.runtime.LaunchedEffect(Unit) { viewModel.refresh() }
    PushScreen(viewModel = viewModel)
}

@Composable
private fun EmbeddedDriveContent(navigator: AppNavigator) {
    val viewModel: DriveViewModel = hiltViewModel()
    DriveScreenEmbedded(viewModel = viewModel, navigator = navigator)
}

@Composable
private fun rememberNetworkOnline(): androidx.compose.runtime.State<Boolean> {
    val context = LocalContext.current
    return produceState(initialValue = true) {
        val cm = context.getSystemService(android.content.Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
            ?: return@produceState
        fun update() {
            val caps = cm.getNetworkCapabilities(cm.activeNetwork)
            value = caps?.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) == true
        }
        update()
        val callback = object : ConnectivityManager.NetworkCallback() {
            override fun onCapabilitiesChanged(network: Network, capabilities: NetworkCapabilities) {
                value = capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
            }

            override fun onLost(network: Network) {
                value = false
            }
        }
        val request = NetworkRequest.Builder()
            .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
            .build()
        cm.registerNetworkCallback(request, callback)
        awaitDispose { runCatching { cm.unregisterNetworkCallback(callback) } }
    }
}

/**
 * 无订阅地址提示弹窗：尺寸与文案同 TipDialog。
 * 面板宽 vs_440、内边距 vs_30，仅展示错误信息，左右按钮依次为「设置」「取消」。
 */
private class HomeConfigErrorDialog(
    context: Context,
    private val message: String,
    private val onSetting: () -> Unit,
    private val onDismiss: () -> Unit,
) : PolarisComposeDialog(context) {

    override fun onCancelDismiss() = onDismiss()

    init {
        setDialogContent { close ->
            PolarisDialogCard(
                maxWidth = polarisVs(440),
                contentPadding = polarisVs(30),
            ) {
                Text(
                    text = message,
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(polarisVs(30)))
                PolarisDialogActions {
                    PolarisDialogButton(
                        text = stringResource(uiR.string.hm_setting),
                        primary = true,
                        onClick = { close(); onSetting() },
                    )
                }
            }
        }
    }
}
