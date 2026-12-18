package com.tvbox.kotlin.feature.search.ui.compose

import android.content.Intent
import android.widget.Toast
import com.tvbox.kotlin.core.ui.toast.PolarisToast
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.withFrameNanos
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tvbox.kotlin.core.common.AppConstants
import com.tvbox.kotlin.core.common.bean.Movie
import com.tvbox.kotlin.core.common.util.AppPreferences
import com.tvbox.kotlin.core.design.component.PolarisActionButton
import com.tvbox.kotlin.core.design.component.PolarisButtonVariant
import com.tvbox.kotlin.core.design.component.PolarisChip
import com.tvbox.kotlin.core.design.component.PolarisEmpty
import com.tvbox.kotlin.core.design.component.PolarisError
import com.tvbox.kotlin.core.design.component.PolarisLoading
import com.tvbox.kotlin.core.design.component.PolarisBackdropState
import com.tvbox.kotlin.core.design.component.PolarisImmersiveBackdrop
import com.tvbox.kotlin.core.design.component.PolarisWallpaperBackdrop
import com.tvbox.kotlin.core.design.component.PosterCard
import com.tvbox.kotlin.core.design.component.PosterGridContentPadding
import com.tvbox.kotlin.core.design.component.PosterGridItemPadding
import com.tvbox.kotlin.core.design.component.PosterGridSpacing
import com.tvbox.kotlin.core.design.component.SectionHeader
import com.tvbox.kotlin.core.design.component.polarisGlass
import com.tvbox.kotlin.core.design.focus.polarisFocus
import com.tvbox.kotlin.core.design.icon.PolarisIcons
import com.tvbox.kotlin.core.design.scaffold.PolarisScaffold
import com.tvbox.kotlin.core.design.window.LocalWindowSize
import com.tvbox.kotlin.core.design.window.PolarisWindowSize
import com.tvbox.kotlin.core.ui.dialog.compose.polarisVs
import com.tvbox.kotlin.core.server.ControlManager
import com.tvbox.kotlin.core.spider.ApiConfig
import com.tvbox.kotlin.core.spider.SearchHelper
import com.tvbox.kotlin.core.ui.AppNavigator
import com.tvbox.kotlin.core.ui.R as uiR
import com.tvbox.kotlin.feature.search.ui.RemoteDialog
import com.tvbox.kotlin.feature.search.ui.SearchProgress
import com.tvbox.kotlin.feature.search.ui.SearchState
import com.tvbox.kotlin.feature.search.ui.SearchViewModel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * 搜索页 Compose 入口。
 *
 * 布局：左侧输入区（输入框 + 内置键盘），中间热门/联想词，右侧历史与结果。
 * Compact 断点（手机竖屏）改为单列，隐藏内置键盘走系统输入法。
 */
@Composable
fun SearchScreen(
    viewModel: SearchViewModel,
    navigator: AppNavigator,
    apiConfig: ApiConfig,
    searchHelper: SearchHelper,
    appPreferences: AppPreferences,
    controlManager: ControlManager,
    initialWord: String?,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val windowSize = LocalWindowSize.current
    val compact = windowSize == PolarisWindowSize.Compact
    val focusManager = LocalFocusManager.current
    val keyboardController = LocalSoftwareKeyboardController.current
    val scope = rememberCoroutineScope()

    val searchState by viewModel.searchState.collectAsStateWithLifecycle()
    val results by viewModel.searchResults.collectAsStateWithLifecycle()
    val history by viewModel.searchHistory.collectAsStateWithLifecycle()
    val hotWords by viewModel.hotWords.collectAsStateWithLifecycle()
    val isRecMode by viewModel.isRecMode.collectAsStateWithLifecycle()
    val progress by viewModel.progress.collectAsStateWithLifecycle()

    var input by remember { mutableStateOf(TextFieldValue("")) }
    var showSourceDialog by remember { mutableStateOf(false) }
    var returnFromFast by remember { mutableStateOf(false) }
    var statusVisible by remember { mutableStateOf(false) }
    // 猜你想搜/历史提示区是否显示：发起搜索时立即隐藏（不等结果返回），
    // 输入清空、修改关键字或搜索异常时再恢复
    var tipsVisible by remember { mutableStateOf(true) }
    // 最近一次发起搜索的关键字：输入与之不同即为正在改写关键词，需重新展示联想提示
    var searchedWord by remember { mutableStateOf("") }
    val editing = input.text.trim() != searchedWord

    // 发起搜索后立即收起热词列；输入为空、改写关键词或搜索异常时恢复
    val showHotColumn = windowSize != PolarisWindowSize.Compact && (tipsVisible || editing)

    val listMode = viewModel.getSearchViewType() == 0
    val sourceNames = remember {
        LinkedHashMap<String, String>().apply {
            apiConfig.getSourceBeanList().forEach { bean ->
                bean.key?.let { put(it, bean.name ?: it) }
            }
        }
    }

    // 收起系统输入法并释放输入框焦点：发起搜索时不应与输入法并存
    fun dismissInput() {
        focusManager.clearFocus()
        keyboardController?.hide()
    }

    fun executeSearch(raw: String) {
        dismissInput()
        val word = raw.trim()
        if (word.isEmpty()) {
            PolarisToast.makeText(context, uiR.string.search_input, Toast.LENGTH_SHORT).show()
            return
        }
        // 没有订阅/站点（无可用搜索源）时提示先添加，避免静默变成“暂无搜索结果”
        if (apiConfig.getSourceBeanList().none { it.isSearchable() }) {
            PolarisToast.makeText(context, uiR.string.search_site, Toast.LENGTH_SHORT).show()
            return
        }
        if (viewModel.isFastSearchMode()) {
            viewModel.cancelSearch()
            returnFromFast = true
            navigator.goFastSearch(context, word)
        } else {
            // 发起搜索立即收起中间的猜你想搜/历史提示区，避免搜索结果出现前仍占位
            tipsVisible = false
            searchedWord = word
            viewModel.search(word, fast = false)
        }
    }

    val onWordClick: (String) -> Unit = { raw ->
        // 热门词带 emoji 前缀，取最后一段作为关键字
        val word = raw.split("\uFEFF").lastOrNull()?.trim().orEmpty()
        if (word.isNotEmpty()) {
            // 点击后提示区会被隐藏，被点条目随之移出组合；TV 端直接移除持有焦点的节点
            // 会导致焦点状态异常并退出，先强制清焦点、等一帧释放后再回写并发起搜索
            focusManager.clearFocus(force = true)
            scope.launch {
                withFrameNanos { }
                input = TextFieldValue(word, TextRange(word.length))
                executeSearch(word)
            }
        }
    }

    val onDetail: (Movie.Video) -> Unit = { video ->
        navigator.goDetail(
            context,
            video.id,
            video.sourceKey,
            Intent()
                .putExtra("pic", video.pic)
                .putExtra("name", video.name),
        )
    }

    val onKeyboardKey: (Int, String) -> Unit = { pos, key ->
        // 点按内置键盘说明即将输入，系统输入法与内置键盘不同时参与，先收起系统输入法
        keyboardController?.hide()
        when (pos) {
            // 远程搜索：拉起本地服务并展示二维码/地址
            0 -> {
                if (!controlManager.isServerRunning()) controlManager.startServer()
                RemoteDialog(context, controlManager).show()
            }
            // 退格
            1 -> {
                val text = input.text
                if (text.isNotEmpty()) {
                    input = TextFieldValue(text.dropLast(1), TextRange(text.length - 1))
                }
            }
            else -> {
                val text = input.text + key
                input = TextFieldValue(text, TextRange(text.length))
            }
        }
    }

    LaunchedEffect(Unit) {
        viewModel.loadHistory()
        viewModel.loadHotWords()
    }

    LaunchedEffect(initialWord) {
        if (!initialWord.isNullOrBlank() && input.text.isBlank()) {
            input = TextFieldValue(initialWord, TextRange(initialWord.length))
            executeSearch(initialWord)
        }
    }

    // 输入变化驱动联想；清空输入或改写已搜索的关键字时恢复提示区
    LaunchedEffect(input.text) {
        if (input.text.isBlank()) {
            tipsVisible = true
            viewModel.restoreHotWords()
        } else {
            if (input.text.trim() != searchedWord) tipsVisible = true
            viewModel.loadRec(input.text.trim())
        }
    }

    // 从聚合搜索页返回时恢复默认搜索界面
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME && returnFromFast) {
                returnFromFast = false
                input = TextFieldValue("")
                viewModel.cancelSearch()
                viewModel.restoreHotWords()
                viewModel.loadHistory()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    // 状态标签：搜索完成后停留 2 秒自动隐藏
    LaunchedEffect(progress) {
        if (progress.total == 0) {
            statusVisible = false
        } else {
            statusVisible = true
            if (!progress.sorting && progress.finished >= progress.total) {
                delay(STATUS_HIDE_DELAY_MS)
                statusVisible = false
            }
        }
    }

    LaunchedEffect(Unit) {
        viewModel.error.collect { msg ->
            PolarisToast.makeText(context, msg, Toast.LENGTH_SHORT).show()
            // 搜索异常时恢复提示区，避免界面空白
            tipsVisible = true
        }
    }

    BackHandler {
        viewModel.cancelSearch()
        onBack()
    }

    PolarisScaffold(
        backdrop = {
            if (compact) {
                // 竖屏：复用首页/历史/收藏的同一份取色沉浸背景，不随搜索结果变化
                PolarisImmersiveBackdrop(
                    pic = PolarisBackdropState.picUrl,
                    color = PolarisBackdropState.color,
                    posterAlpha = 0f,
                )
            } else {
                PolarisWallpaperBackdrop(fallback = painterResource(uiR.drawable.app_bg))
            }
        },
    ) {
        if (compact) {
            // 横向不再整体内缩：结果网格与首页共用同一套列宽规格，卡片尺寸才能完全一致；
            // 输入框与操作按钮各自补 16dp 横向留白，保持原有视觉边距
            Column(
                Modifier
                    .fillMaxSize()
                    .padding(vertical = 8.dp)
                    // 点击输入框以外的空白区域时释放焦点并收起输入法
                    .pointerInput(Unit) { detectTapGestures { dismissInput() } },
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(horizontal = 16.dp),
                ) {
                    SearchInputRow(
                        input = input,
                        onInputChange = { input = it },
                        onSearch = { executeSearch(input.text) },
                        onFilter = {
                            // 打开站点筛选弹窗时输入意图已中断，收起输入法
                            dismissInput()
                            showSourceDialog = true
                        },
                        modifier = Modifier.weight(1f),
                    )
                }
                Spacer(Modifier.height(8.dp))
                Box(Modifier.padding(horizontal = 16.dp)) {
                    SearchActionRow(
                        onSearch = { executeSearch(input.text) },
                        onClear = {
                            input = TextFieldValue("")
                            viewModel.cancelSearch()
                            viewModel.restoreHotWords()
                        },
                        compact = true,
                    )
                }
                Spacer(Modifier.height(10.dp))
                ResultPanel(
                    state = searchState,
                    results = results,
                    history = history,
                    hotWords = hotWords,
                    hotTitle = if (isRecMode) stringResource(uiR.string.guess_you_want)
                    else stringResource(uiR.string.act_search_trend),
                    progress = progress,
                    statusVisible = statusVisible,
                    queryEmpty = input.text.isBlank(),
                    tipsVisible = tipsVisible,
                    editing = editing,
                    listMode = listMode,
                    compact = true,
                    sourceNameOf = { key -> if (key == null) "" else sourceNames[key].orEmpty() },
                    onHistoryClick = onWordClick,
                    onHotClick = onWordClick,
                    onClearHistory = { viewModel.clearHistory() },
                    onVideoClick = onDetail,
                    modifier = Modifier.weight(1f),
                )
            }
        } else {
            Row(
                Modifier
                    .fillMaxSize()
                    .padding(horizontal = 20.dp, vertical = 12.dp)
                    // 点击输入框以外的空白区域时释放焦点并收起输入法
                    .pointerInput(Unit) { detectTapGestures { dismissInput() } },
            ) {
                // 左列固定宽度随屏幕等比换算：键盘与输入区在高分辨率电视上不再缩小
                Column(Modifier.width(polarisVs(340)).fillMaxHeight()) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = stringResource(uiR.string.hm_search),
                            style = MaterialTheme.typography.titleLarge,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                    }
                    Spacer(Modifier.height(12.dp))
                    SearchInputRow(
                        input = input,
                        onInputChange = { input = it },
                        onSearch = { executeSearch(input.text) },
                        onFilter = {
                            // 打开站点筛选弹窗时输入意图已中断，收起输入法
                            dismissInput()
                            showSourceDialog = true
                        },
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Spacer(Modifier.height(10.dp))
                    SearchActionRow(
                        onSearch = { executeSearch(input.text) },
                        onClear = {
                            input = TextFieldValue("")
                            viewModel.cancelSearch()
                            viewModel.restoreHotWords()
                        },
                    )
                    Spacer(Modifier.height(14.dp))
                    // 键盘按剩余高度自适应：手机横屏可用高度仅约 450dp，固定键帽会让 7 行超出被裁；
                    // 压缩到下限仍放不下时键盘区自身可滚动，保证末行可达
                    BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
                        val keyGap = polarisVs(6)
                        val fitHeight = (maxHeight - keyGap * (KEY_ROWS - 1)) / KEY_ROWS
                        val keyHeight = fitHeight.coerceIn(polarisVs(30), polarisVs(54))
                        Column(
                            Modifier
                                .fillMaxSize()
                                .verticalScroll(rememberScrollState()),
                        ) {
                            SearchKeyboardPanel(
                                onKey = onKeyboardKey,
                                keyHeight = keyHeight,
                                gap = keyGap,
                            )
                        }
                    }
                }
                Spacer(Modifier.width(16.dp))
                if (showHotColumn) {
                    // 尚无结果时适度加宽热词列，兼顾长词展示与右侧历史区
                    val hotWeight = if (results.isEmpty()) 1.2f else 0.75f
                    Column(Modifier.weight(hotWeight).fillMaxHeight()) {
                        HotWordPanel(
                            title = if (isRecMode) stringResource(uiR.string.guess_you_want)
                            else stringResource(uiR.string.act_search_trend),
                            words = hotWords,
                            onWordClick = onWordClick,
                            modifier = Modifier.fillMaxSize(),
                        )
                    }
                    Spacer(Modifier.width(16.dp))
                }
                ResultPanel(
                    state = searchState,
                    results = results,
                    history = history,
                    hotWords = if (showHotColumn) emptyList() else hotWords,
                    hotTitle = if (isRecMode) stringResource(uiR.string.guess_you_want)
                    else stringResource(uiR.string.act_search_trend),
                    progress = progress,
                    statusVisible = statusVisible,
                    queryEmpty = input.text.isBlank(),
                    tipsVisible = tipsVisible,
                    editing = editing,
                    listMode = listMode,
                    compact = false,
                    sourceNameOf = { key -> if (key == null) "" else sourceNames[key].orEmpty() },
                    onHistoryClick = onWordClick,
                    onHotClick = onWordClick,
                    onClearHistory = { viewModel.clearHistory() },
                    onVideoClick = onDetail,
                    // 无结果时结果区缩小，把空间留给左侧热词列
                    modifier = Modifier
                        .weight(if (showHotColumn && results.isEmpty()) 1.8f else 2.2f)
                        .fillMaxHeight(),
                )
            }
        }
    }

    if (showSourceDialog) {
        SearchSourceDialog(
            apiConfig = apiConfig,
            searchHelper = searchHelper,
            appPreferences = appPreferences,
            onDismiss = { showSourceDialog = false },
        )
    }
}

/**
 * 内置搜索键盘：改为 Compose 原生键帽，
 * 与全局主题（玻璃底 + 白色焦点描边）保持一致，避免 View 控件配色割裂。
 * 键帽高度由调用方按可用空间折算，保证不同画布高度下都能完整显示。
 */
@Composable
private fun SearchKeyboardPanel(
    onKey: (Int, String) -> Unit,
    keyHeight: Dp,
    gap: Dp,
) {
    val remoteText = stringResource(uiR.string.act_search_rem)
    val deleteText = stringResource(uiR.string.act_search_del)
    val letters = remember { ('A'..'Z').map(Char::toString) + ('0'..'9').map(Char::toString) }
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(gap),
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(gap), modifier = Modifier.fillMaxWidth()) {
            KeyboardKey(remoteText, keyHeight, Modifier.weight(1f)) { onKey(0, remoteText) }
            KeyboardKey(deleteText, keyHeight, Modifier.weight(1f)) { onKey(1, deleteText) }
        }
        letters.chunked(KEY_COLUMNS).forEach { rowKeys ->
            Row(horizontalArrangement = Arrangement.spacedBy(gap), modifier = Modifier.fillMaxWidth()) {
                rowKeys.forEach { key ->
                    KeyboardKey(key, keyHeight, Modifier.weight(1f)) { onKey(letters.indexOf(key) + 2, key) }
                }
                repeat(KEY_COLUMNS - rowKeys.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}

@Composable
private fun KeyboardKey(
    text: String,
    height: Dp,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val shape = RoundedCornerShape(8.dp)
    Box(
        modifier = modifier
            .height(height)
            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f), shape)
            .polarisFocus(shape = shape, scale = 1.02f, onClick = onClick)
            .clip(shape),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/** 输入框 + 筛选按钮 */
@Composable
private fun SearchInputRow(
    input: TextFieldValue,
    onInputChange: (TextFieldValue) -> Unit,
    onSearch: () -> Unit,
    onFilter: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val focusManager = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current
    val shape = RoundedCornerShape(10.dp)

    val compact = LocalWindowSize.current == PolarisWindowSize.Compact
    val fieldHeight = if (compact) 40.dp else 46.dp
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        BasicTextField(
            value = input,
            onValueChange = onInputChange,
            singleLine = true,
            textStyle = MaterialTheme.typography.bodyLarge.copy(
                color = MaterialTheme.colorScheme.onSurface,
            ),
            cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(onSearch = { onSearch() }),
            modifier = Modifier
                .weight(1f)
                .height(fieldHeight)
                .background(MaterialTheme.colorScheme.surfaceVariant, shape)
                .padding(horizontal = 12.dp)
                .onFocusChanged { if (!it.isFocused) keyboard?.hide() }
                .onPreviewKeyEvent { event -> handleInputKey(event, input, onSearch, focusManager) },
            decorationBox = { inner ->
                Box(contentAlignment = Alignment.CenterStart) {
                    if (input.text.isEmpty()) {
                        Text(
                            text = stringResource(uiR.string.act_search_txt),
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    inner()
                }
            },
        )
        Spacer(Modifier.width(8.dp))
        Box(
            modifier = Modifier
                .size(fieldHeight)
                .background(MaterialTheme.colorScheme.surfaceVariant, shape)
                .polarisFocus(shape = shape, scale = 1.06f, onClick = onFilter),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                PolarisIcons.More,
                contentDescription = stringResource(uiR.string.search_filter),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(18.dp),
            )
        }
    }
}

private fun handleInputKey(
    event: KeyEvent,
    input: TextFieldValue,
    onSearch: () -> Unit,
    focusManager: androidx.compose.ui.focus.FocusManager,
): Boolean {
    if (event.type != KeyEventType.KeyUp) return false
    return when (event.key) {
        Key.Enter, Key.NumPadEnter -> {
            onSearch()
            true
        }
        Key.DirectionDown -> {
            focusManager.moveFocus(androidx.compose.ui.focus.FocusDirection.Down)
            true
        }
        // 光标在末尾时向右移出输入框，文本中间保留光标右移
        Key.DirectionRight -> {
            if (input.selection.end >= input.text.length) {
                focusManager.moveFocus(androidx.compose.ui.focus.FocusDirection.Right)
                true
            } else {
                false
            }
        }
        else -> false
    }
}

/** 搜索 / 清除按钮：搜索为主操作（更大、主色底），清空为次要操作 */
@Composable
private fun SearchActionRow(
    onSearch: () -> Unit,
    onClear: () -> Unit,
    compact: Boolean = false,
) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        modifier = if (compact) Modifier else Modifier.fillMaxWidth(),
    ) {
        // 搜索与清空按钮尺寸保持一致，仅颜色区分主次
        ActionButton(
            text = stringResource(uiR.string.act_search),
            onClick = onSearch,
            primary = true,
            compact = compact,
            modifier = if (compact) Modifier.widthIn(min = 96.dp) else Modifier.weight(1f),
        )
        ActionButton(
            text = stringResource(uiR.string.act_search_clr),
            onClick = onClear,
            primary = false,
            compact = compact,
            modifier = if (compact) Modifier.widthIn(min = 96.dp) else Modifier.weight(1f),
        )
    }
}

@Composable
private fun ActionButton(
    text: String,
    onClick: () -> Unit,
    primary: Boolean,
    modifier: Modifier = Modifier,
    compact: Boolean = false,
) {
    // 两个按钮统一高度：竖屏 32dp、横屏 42dp
    val height = if (compact) 32.dp else 42.dp
    // 复用全局统一按钮，保证圆角、文字与焦点反馈一致
    PolarisActionButton(
        text = text,
        onClick = onClick,
        modifier = modifier,
        variant = if (primary) PolarisButtonVariant.Primary else PolarisButtonVariant.Secondary,
        height = height,
        contentPadding = PaddingValues(horizontal = 18.dp),
    )
}

/** 热门 / 联想词竖向列表 */
@Composable
private fun HotWordPanel(
    title: String,
    words: List<String>,
    onWordClick: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier) {
        SectionHeader(title = title)
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            verticalArrangement = Arrangement.spacedBy(6.dp),
            contentPadding = PaddingValues(bottom = 12.dp),
        ) {
            items(words) { word ->
                HotWordRow(word, onClick = { onWordClick(word) })
            }
        }
    }
}

@Composable
private fun HotWordRow(word: String, onClick: () -> Unit) {
    val shape = RoundedCornerShape(8.dp)
    val compact = LocalWindowSize.current == PolarisWindowSize.Compact
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.7f), shape)
            .polarisFocus(shape = shape, scale = 1.02f, onClick = onClick)
            .padding(
                horizontal = if (compact) 12.dp else polarisVs(18),
                vertical = if (compact) 8.dp else polarisVs(12),
            ),
    ) {
        Text(
            text = word,
            style = if (compact) {
                MaterialTheme.typography.titleSmall
            } else {
                MaterialTheme.typography.titleMedium
            },
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/** 结果区：状态条 + 历史提示或结果网格 */
@Composable
private fun ResultPanel(
    state: SearchState,
    results: List<Movie.Video>,
    history: List<String>,
    hotWords: List<String>,
    hotTitle: String,
    progress: SearchProgress,
    statusVisible: Boolean,
    queryEmpty: Boolean,
    tipsVisible: Boolean,
    editing: Boolean,
    listMode: Boolean,
    compact: Boolean,
    sourceNameOf: (String?) -> String,
    onHistoryClick: (String) -> Unit,
    onHotClick: (String) -> Unit,
    onClearHistory: () -> Unit,
    onVideoClick: (Movie.Video) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier) {
        SearchStatusBar(progress, statusVisible)
        // 改写已搜索的关键字时总是展示联想提示；其余情况仅在尚未发起搜索或输入为空时展示
        val showTips = editing || (tipsVisible &&
            (queryEmpty || (results.isEmpty() && state is SearchState.Idle)))
        if (showTips) {
            HistoryTips(
                history = history,
                hotWords = hotWords,
                hotTitle = hotTitle,
                compact = compact,
                onHistoryClick = onHistoryClick,
                onHotClick = onHotClick,
                onClearHistory = onClearHistory,
            )
        } else {
            when {
                results.isNotEmpty() -> ResultGrid(results, listMode, sourceNameOf, onVideoClick)
                state is SearchState.Loading -> PolarisLoading()
                state is SearchState.Empty -> PolarisEmpty(stringResource(uiR.string.toast_no_result))
                state is SearchState.Error -> PolarisError(state.msg)
                else -> Box(Modifier.fillMaxSize())
            }
        }
    }
}

/** 搜索进度标签 */
@Composable
private fun SearchStatusBar(progress: SearchProgress, visible: Boolean) {
    AnimatedVisibility(visible = visible) {
        val text = when {
            progress.sorting -> stringResource(uiR.string.fast_search_sorting)
            progress.finished < progress.total ->
                stringResource(uiR.string.fast_search_searching, progress.finished, progress.total) +
                    "  " + stringResource(uiR.string.fast_search_results, progress.resultCount)
            else -> stringResource(uiR.string.fast_search_done, progress.resultCount)
        }
        // 搜索状态居中显示，不随结果区靠左
        Box(
            modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
            contentAlignment = Alignment.Center,
        ) {
            Row(
                modifier = Modifier
                    .background(
                        MaterialTheme.colorScheme.primary.copy(alpha = 0.16f),
                        RoundedCornerShape(10.dp),
                    )
                    .padding(horizontal = 14.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = text,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
            }
        }
    }
}

/** 历史 + 热门词提示区 */
@Composable
private fun HistoryTips(
    history: List<String>,
    hotWords: List<String>,
    hotTitle: String,
    compact: Boolean,
    onHistoryClick: (String) -> Unit,
    onHotClick: (String) -> Unit,
    onClearHistory: () -> Unit,
) {
    // 竖屏结果网格已改为整宽铺排，提示区自行补回左右留白；横屏外层已有 20dp 边距
    Column(Modifier.fillMaxSize().padding(horizontal = if (compact) 10.dp else 0.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = stringResource(uiR.string.search_history),
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Spacer(Modifier.weight(1f))
            // 清除历史：次要操作，缩小并靠右
            val clearShape = CircleShape
            Box(
                modifier = Modifier
                    .size(26.dp)
                    .polarisGlass(clearShape, alpha = 0.07f)
                    .polarisFocus(shape = clearShape, scale = 1.06f, onClick = onClearHistory)
                    .clip(clearShape),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    PolarisIcons.Close,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(14.dp),
                )
            }
        }
        if (history.isEmpty()) {
            Text(
                text = stringResource(uiR.string.toast_no_result),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(vertical = 8.dp),
            )
        } else {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                history.forEach { word ->
                    PolarisChip(
                        text = word,
                        selected = false,
                        onClick = { onHistoryClick(word) },
                    )
                }
            }
        }
        if (hotWords.isNotEmpty()) {
            Spacer(Modifier.height(16.dp))
            SectionHeader(title = hotTitle)
            Spacer(Modifier.height(6.dp))
            // 竖排整行词条，保证长词完整展示（不再因横向标签宽度不足而省略）
            LazyColumn(
                modifier = Modifier.fillMaxWidth().weight(1f),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                items(hotWords.size, key = { it }) { index ->
                    val word = hotWords[index]
                    // 保留热门词序号前缀（emoji + \uFEFF），与横屏热词展示一致
                    HotWordRow(
                        word = word,
                        onClick = { onHotClick(word) },
                    )
                }
            }
        }
    }
}

/** 结果网格：文字列表单列，缩略图按断点分列 */
@Composable
private fun ResultGrid(
    results: List<Movie.Video>,
    listMode: Boolean,
    sourceNameOf: (String?) -> String,
    onClick: (Movie.Video) -> Unit,
) {
    val compact = LocalWindowSize.current == PolarisWindowSize.Compact
    // 卡片保持固定尺寸：横屏 4 列、竖屏 3 列；不做按宽度增列，否则卡片会被压小
    // 与首页/收藏/历史同一断点规则：竖屏 3 列、横屏 5 列（搜索卡片偏小，横屏比首页少一列）
    val span = if (listMode) 1 else when (LocalWindowSize.current) {
        PolarisWindowSize.Compact -> 3
        else -> 5
    }
    LazyVerticalGrid(
        columns = GridCells.Fixed(span),
        // 与首页/历史/收藏共用同一套网格规格，卡片宽度完全一致
        contentPadding = PosterGridContentPadding,
        horizontalArrangement = Arrangement.spacedBy(PosterGridSpacing),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier.fillMaxSize(),
    ) {
        // key 附带下标：排序后即使同源同片重复也不会触发重复 key 异常
        itemsIndexed(results, key = { index, video ->
            "$index:${video.sourceKey}:${video.id}:${video.name}"
        }) { _, video ->
            val siteName = sourceNameOf(video.sourceKey)
            if (listMode) {
                SearchListRow(video, siteName, onClick = { onClick(video) })
            } else {
                Box(Modifier.padding(horizontal = PosterGridItemPadding)) {
                    PosterCard(
                        title = video.name.orEmpty(),
                        imageUrl = video.pic,
                        subtitle = video.note,
                        badge = siteName.ifBlank { null },
                        onClick = { onClick(video) },
                        onLongClick = { onClick(video) },
                    )
                }
            }
        }
    }
}

/** 文字列表结果行：站点名弱化前置，片名为主 */
@Composable
private fun SearchListRow(
    video: Movie.Video,
    siteName: String,
    onClick: () -> Unit,
) {
    val shape = RoundedCornerShape(10.dp)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.65f), shape)
            .polarisFocus(shape = shape, scale = 1.0f, onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (siteName.isNotEmpty()) {
            Text(
                text = siteName,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.widthIn(max = 150.dp),
            )
            Spacer(Modifier.width(12.dp))
        }
        Text(
            text = video.name.orEmpty(),
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
    }
}

private const val STATUS_HIDE_DELAY_MS = 2_000L

/** 键盘列数与总行数：REM/DEL 一行 + 36 个字母数字按列排布，两者需与实际排版保持同源 */
private const val KEY_COLUMNS = 6
private const val KEY_ROWS = 1 + (36 + KEY_COLUMNS - 1) / KEY_COLUMNS

