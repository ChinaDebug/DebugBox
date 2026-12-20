package com.tvbox.kotlin.feature.play.ui.subtitle

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.text.TextUtils
import android.view.KeyEvent
import android.widget.Toast
import com.tvbox.kotlin.core.ui.toast.PolarisToast
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.tvbox.kotlin.core.design.component.polarisGlass
import com.tvbox.kotlin.core.design.focus.polarisFocus
import com.tvbox.kotlin.core.ui.R as uiR
import com.tvbox.kotlin.core.ui.dialog.compose.PolarisComposeDialog
import com.tvbox.kotlin.core.ui.dialog.compose.polarisDialogBorder
import com.tvbox.kotlin.core.ui.dialog.compose.polarisGlassSurfaceColor
import com.tvbox.kotlin.core.ui.dialog.compose.polarisVs
import com.tvbox.kotlin.core.ui.input.PolarisTextFieldEditing
import com.tvbox.kotlin.core.ui.input.rememberPolarisEditableText
import com.tvbox.kotlin.core.ui.input.polarisClearInputFocusOnBlankTap
import com.tvbox.kotlin.core.ui.input.polarisTextFieldBorder
import com.tvbox.kotlin.core.ui.input.rememberPolarisTextFieldEditing
import kotlinx.coroutines.delay

/** 压缩包搜索最大分页数 */
private const val MAX_PAGE = 5

/**
 * 在线搜索字幕弹窗（Compose 版）。
 *
 * 搜索框支持遥控器焦点导航与回车搜索；结果列表支持分页加载；
 * 压缩包结果进入详情页展开内部字幕文件，返回键回到搜索结果。
 * 尺寸同 dialog_search_subtitle：卡片 vs_960 × vs_480、内边距 vs_30。
 * 字幕加载结果通过 [SubtitleLoader] 回调宿主，宿主调用 [notifyLoadResult] 反馈加载结果。
 */
class SearchSubtitleDialog(context: Context) : PolarisComposeDialog(context) {

    /** 字幕加载回调，由宿主实现 */
    interface SubtitleLoader {
        fun loadSubtitle(subtitle: SubtitleBean)
        fun onLoadSuccess()
        fun onLoadError(error: String)
    }

    private val mainHandler = Handler(Looper.getMainLooper())

    private var subtitleLoader: SubtitleLoader? = null

    /** 字幕搜索仓库，由宿主通过 [setSubtitleRepository] 注入 */
    private var subtitleRepository: SubtitleRepository? = null

    // ---------------- 界面状态 ----------------
    private var searchText by mutableStateOf("")
    private var results by mutableStateOf<List<SubtitleBean>>(emptyList())
    private var loading by mutableStateOf(false)
    private var loadingTip by mutableStateOf("")
    /** 结果区空态提示：搜索完成但没有匹配结果时直接显示在列表区域 */
    private var emptyTip by mutableStateOf("")
    private var enableLoadMore by mutableStateOf(false)

    /** 当前是否停留在搜索结果页（false 表示压缩包详情页） */
    private var searchPage by mutableStateOf(true)
    private var searchFieldEditing by mutableStateOf(false)

    // ---------------- 搜索分页状态 ----------------
    private var page = 1
    private var searchWord = ""
    private var loadingMore = false
    private val zipSubtitles = mutableListOf<SubtitleBean>()

    /** 待应用的搜索词：弹窗构造时内容尚未组合，先缓存，首次组合后生效 */
    private var pendingSearchWord: String? = null

    // 由 Compose 注入的键盘/焦点控制，供返回键处理使用
    private var hideKeyboard: (() -> Unit)? = null
    private var focusSearchButton: (() -> Unit)? = null

    init {
        setOnKeyListener { _, keyCode, event ->
            if (keyCode == KeyEvent.KEYCODE_BACK && event.action == KeyEvent.ACTION_UP) {
                // 输入框处于编辑态时，返回键先收起输入法并移出焦点；再次返回才关闭弹窗
                if (searchFieldEditing) {
                    hideKeyboard?.invoke()
                    // 收起输入法后焦点交给搜索按钮，避免返回键反复只收键盘
                    focusSearchButton?.invoke()
                    return@setOnKeyListener true
                }
                // 压缩包详情页按返回键回到搜索结果
                if (!searchPage) {
                    backToSearchList()
                    return@setOnKeyListener true
                }
                dismiss()
                return@setOnKeyListener true
            }
            false
        }
        setDialogContent { CardContent() }
    }

    // ==================== 界面 ====================

    @Composable
    private fun CardContent() {
        val keyboard = LocalSoftwareKeyboardController.current
        val searchRequester = remember { FocusRequester() }
        val searchButtonRequester = remember { FocusRequester() }
        val firstResultRequester = remember { FocusRequester() }
        val view = LocalView.current
        val shape = RoundedCornerShape(18.dp)
        // 打开弹窗即为输入场景：自动进入编辑态并弹输入法，移焦或返回键退出编辑
        val editor = rememberPolarisTextFieldEditing(autoEditing = true)

        SideEffect {
            hideKeyboard = { keyboard?.hide() }
            focusSearchButton = { runCatching { searchButtonRequester.requestFocus() } }
            searchFieldEditing = editor.editing
        }

        // 首次显示：填入搜索词并聚焦输入框（等待弹窗窗口真正获得焦点后再请求）
        LaunchedEffect(Unit) {
            pendingSearchWord?.let {
                searchText = it
                pendingSearchWord = null
            }
            repeat(40) {
                delay(50)
                if (view.hasWindowFocus()) {
                    if (runCatching { searchRequester.requestFocus() }.isSuccess) {
                        // 进入编辑态即触发输入法弹出，无需再单独 show
                        editor.startEditing()
                        return@LaunchedEffect
                    }
                }
            }
        }
        // 结果就绪后聚焦首项，便于遥控直接操作
        LaunchedEffect(results) {
            if (results.isNotEmpty() && !loading) {
                delay(60)
                runCatching { firstResultRequester.requestFocus() }
            }
        }

        Surface(
            modifier = Modifier
                .widthIn(max = polarisVs(960))
                .fillMaxWidth()
                .height(polarisVs(480))
                // 光效玻璃：主题底 + 顶部高光 + 方向光边
                .polarisGlass(
                    shape = shape,
                    alpha = 0.05f,
                    borderAlpha = 0.55f,
                    tint = polarisGlassSurfaceColor(),
                )
                // 吞掉卡片点击但自身不获取焦点，避免抢占输入框初始焦点；
                // 点卡片内空白同时释放输入框焦点并收起输入法
                .polarisClearInputFocusOnBlankTap(),
            shape = shape,
            color = Color.Transparent,
        ) {
            Column(Modifier.fillMaxSize().padding(polarisVs(30))) {
                SearchRow(
                    searchRequester = searchRequester,
                    searchButtonRequester = searchButtonRequester,
                    editor = editor,
                )
                Spacer(Modifier.height(polarisVs(10)))
                Box(Modifier.fillMaxWidth().weight(1f)) {
                    if (loading) {
                        LoadingView()
                    } else if (results.isEmpty() && emptyTip.isNotEmpty()) {
                        EmptyView(emptyTip)
                    } else {
                        LazyColumn(
                            modifier = Modifier.fillMaxSize(),
                            verticalArrangement = Arrangement.spacedBy(polarisVs(10)),
                        ) {
                            itemsIndexed(results) { index, bean ->
                                ResultRow(
                                    bean = bean,
                                    modifier = if (index == 0) {
                                        Modifier.focusRequester(firstResultRequester)
                                    } else {
                                        Modifier
                                    },
                                    onClick = { openResult(bean) },
                                )
                            }
                            if (enableLoadMore && results.isNotEmpty()) {
                                item {
                                    // 滚到末项时触发加载更多
                                    LaunchedEffect(results.size) { loadMore() }
                                    Spacer(Modifier.height(polarisVs(20)))
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    @Composable
    private fun SearchRow(
        searchRequester: FocusRequester,
        searchButtonRequester: FocusRequester,
        editor: PolarisTextFieldEditing,
    ) {
        val shape = RoundedCornerShape(10.dp)
        // 进入编辑时光标统一落在文本末尾，避免追加输入时先跑到开头
        val field = rememberPolarisEditableText(
            editor = editor,
            text = searchText,
            onTextChange = { searchText = it },
        )
        Row(
            modifier = Modifier.fillMaxWidth().height(polarisVs(50)),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(polarisVs(20)),
        ) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxSize()
                    .clip(shape)
                    .background(MaterialTheme.colorScheme.surfaceVariant)
                    .polarisTextFieldBorder(editor, shape)
                    .padding(horizontal = polarisVs(20)),
                contentAlignment = Alignment.CenterStart,
            ) {
                if (searchText.isEmpty()) {
                    Text(
                        text = stringResource(uiR.string.subtitle_search_hint),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
                        maxLines = 1,
                    )
                }
                BasicTextField(
                    value = field.value,
                    onValueChange = field::onValueChange,
                    singleLine = true,
                    readOnly = editor.readOnly,
                    textStyle = MaterialTheme.typography.bodyMedium.copy(
                        color = MaterialTheme.colorScheme.onSurface,
                    ),
                    cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = { search(searchText.trim()) }),
                    modifier = Modifier
                        .fillMaxWidth()
                        .then(
                            editor.inputModifier(
                                focusRequester = searchRequester,
                                onConfirm = { search(searchText.trim()) },
                            )
                        ),
                )
            }
            Box(
                modifier = Modifier
                    .width(polarisVs(120))
                    .height(polarisVs(50))
                    .clip(shape)
                    .background(MaterialTheme.colorScheme.primary)
                    .focusRequester(searchButtonRequester)
                    .polarisFocus(
                        shape = shape,
                        scale = 1f,
                        onClick = { search(searchText.trim()) },
                    ),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = stringResource(uiR.string.vod_sub_search),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onPrimary,
                )
            }
        }
    }

    @Composable
    private fun ResultRow(
        bean: SubtitleBean,
        modifier: Modifier = Modifier,
        onClick: () -> Unit,
    ) {
        val shape = RoundedCornerShape(8.dp)
        Row(
            modifier = modifier
                .fillMaxWidth()
                .height(polarisVs(50))
                .clip(shape)
                .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f), shape)
                .polarisFocus(shape = shape, scale = 1f, onClick = onClick)
                .padding(horizontal = polarisVs(20)),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = bean.name,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            Text(
                text = stringResource(
                    if (bean.isZip) uiR.string.subtitle_archive else uiR.string.subtitle_file
                ),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                textAlign = TextAlign.End,
                modifier = Modifier.width(polarisVs(80)),
            )
        }
    }

    @Composable
    private fun LoadingView() {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(polarisVs(15)),
            ) {
                CircularProgressIndicator(
                    modifier = Modifier.size(polarisVs(50)),
                    color = MaterialTheme.colorScheme.primary,
                    strokeWidth = 3.dp,
                )
                Text(
                    text = loadingTip,
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                )
            }
        }
    }

    @Composable
    private fun EmptyView(tip: String) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text(
                text = tip,
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
        }
    }

    // ==================== 搜索逻辑 ====================

    /** 设置搜索词（移除常见视频扩展名后填入搜索框） */
    fun setSearchWord(wd: String?) {
        var word = wd ?: ""
        word = word.replace(Regex("(?i)\\.(mp4|mkv|avi|mov|wmv|flv|ts)$"), "")
        word = word.trim()
        pendingSearchWord = word
    }

    /** 发起搜索 */
    fun search(wd: String) {
        if (TextUtils.isEmpty(wd)) {
            PolarisToast.makeText(context, context.getString(uiR.string.subtitle_search_empty_input), Toast.LENGTH_SHORT).show()
            return
        }
        searchPage = true
        loadingTip = context.getString(uiR.string.subtitle_search_searching)
        loading = true
        emptyTip = ""
        searchWord = wd
        page = 1
        loadingMore = false
        enableLoadMore = false
        results = emptyList()
        zipSubtitles.clear()
        repository()?.searchResult(wd, page) { data -> onSearchResult(data) }
    }

    /** 搜索结果回调 */
    private fun onSearchResult(subtitleData: SubtitleData?) {
        loading = false
        if (subtitleData == null) {
            PolarisToast.makeText(context, context.getString(uiR.string.subtitle_search_error), Toast.LENGTH_SHORT).show()
            return
        }
        val data = subtitleData.subtitleList
        if (data == null) {
            PolarisToast.makeText(context, context.getString(uiR.string.subtitle_search_no_result), Toast.LENGTH_SHORT).show()
            return
        }
        if (data.isNotEmpty()) {
            emptyTip = ""
            if (subtitleData.isZip) {
                if (subtitleData.isNew) {
                    results = data
                    zipSubtitles.clear()
                    zipSubtitles.addAll(data)
                } else {
                    results = results + data
                    zipSubtitles.addAll(data)
                }
                page++
                enableLoadMore = page <= MAX_PAGE
            } else {
                results = data
                enableLoadMore = false
            }
        } else {
            enableLoadMore = false
            // 首屏无匹配时在结果区显示状态，而不是弹出一条气泡提示
            if (subtitleData.isNew) {
                emptyTip = context.getString(uiR.string.subtitle_search_no_result)
            }
        }
    }

    /** 加载更多（仅压缩包分页） */
    private fun loadMore() {
        if (loadingMore || !enableLoadMore || results.isEmpty()) return
        loadingMore = true
        repository()?.searchResult(searchWord, page) { data ->
            loadingMore = false
            onSearchResult(data)
        }
    }

    /** 点击结果：压缩包进入详情页，普通字幕文件直接加载 */
    private fun openResult(bean: SubtitleBean) {
        if (bean.isZip) {
            searchPage = false
            loadingTip = context.getString(uiR.string.subtitle_search_loading_list)
            loading = true
            repository()?.getSearchResultSubtitleUrls(bean) { data -> onDetailLoaded(data) }
        } else {
            loadingTip = context.getString(uiR.string.subtitle_search_loading)
            loading = true
            loadSubtitle(bean)
        }
    }

    /** 压缩包详情页加载结果回调 */
    private fun onDetailLoaded(subtitleData: SubtitleData?) {
        loading = false
        val data = subtitleData?.subtitleList
        if (data.isNullOrEmpty()) {
            // 详情页无可用字幕时回到搜索列表
            backToSearchList()
            PolarisToast.makeText(context, context.getString(uiR.string.subtitle_search_no_result), Toast.LENGTH_SHORT).show()
            return
        }
        results = data
        enableLoadMore = false
    }

    /** 返回搜索结果列表（压缩包详情页返回） */
    private fun backToSearchList() {
        searchPage = true
        loading = false
        results = zipSubtitles.toList()
        enableLoadMore = page < MAX_PAGE
    }

    private fun loadSubtitle(subtitle: SubtitleBean) {
        repository()?.getSubtitleUrl(subtitle, subtitleLoader ?: return)
    }

    fun setSubtitleLoader(loader: SubtitleLoader) {
        subtitleLoader = loader
    }

    fun setSubtitleRepository(repository: SubtitleRepository) {
        subtitleRepository = repository
    }

    private fun repository(): SubtitleRepository? {
        return subtitleRepository ?: run {
            PolarisToast.makeText(context, context.getString(uiR.string.subtitle_search_error), Toast.LENGTH_SHORT).show()
            null
        }
    }

    /** 通知字幕加载结果：成功关闭弹窗，失败恢复列表显示。可能从子线程回调 */
    fun notifyLoadResult(success: Boolean, message: String?) {
        mainHandler.post {
            if (!TextUtils.isEmpty(message)) {
                PolarisToast.makeText(context, message.orEmpty(), Toast.LENGTH_SHORT).show()
            }
            if (success) {
                dismiss()
            } else {
                loading = false
            }
        }
    }

    override fun dismiss() {
        // 关闭弹窗时清空上次搜索结果，避免下次打开仍显示旧数据
        results = emptyList()
        zipSubtitles.clear()
        emptyTip = ""
        page = 1
        super.dismiss()
    }
}
