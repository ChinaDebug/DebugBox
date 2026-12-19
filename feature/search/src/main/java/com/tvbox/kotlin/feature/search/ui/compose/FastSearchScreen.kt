package com.tvbox.kotlin.feature.search.ui.compose

import android.content.Context
import android.content.Intent
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tvbox.kotlin.core.common.bean.Movie
import com.tvbox.kotlin.core.design.component.PolarisChip
import com.tvbox.kotlin.core.design.component.PolarisEmpty
import com.tvbox.kotlin.core.design.component.PolarisLoading
import com.tvbox.kotlin.core.design.component.PolarisBackdropState
import com.tvbox.kotlin.core.design.component.PolarisImmersiveBackdrop
import com.tvbox.kotlin.core.design.component.PolarisWallpaperBackdrop
import com.tvbox.kotlin.core.design.component.PosterCard
import com.tvbox.kotlin.core.design.component.PosterGridContentPadding
import com.tvbox.kotlin.core.design.component.PosterGridItemPadding
import com.tvbox.kotlin.core.design.component.PosterGridSpacing
import com.tvbox.kotlin.core.design.component.polarisGlass
import com.tvbox.kotlin.core.design.focus.PolarisPageInitialFocus
import com.tvbox.kotlin.core.design.focus.polarisFocus
import com.tvbox.kotlin.core.design.icon.PolarisIcons
import com.tvbox.kotlin.core.design.scaffold.PolarisScaffold
import com.tvbox.kotlin.core.design.window.LocalWindowSize
import com.tvbox.kotlin.core.design.window.PolarisWindowSize
import com.tvbox.kotlin.core.spider.ApiConfig
import com.tvbox.kotlin.core.ui.AppNavigator
import com.tvbox.kotlin.core.ui.R as uiR
import com.tvbox.kotlin.core.ui.dialog.compose.PolarisComposeDialog
import com.tvbox.kotlin.core.ui.dialog.compose.polarisVs
import com.tvbox.kotlin.feature.search.ui.SearchProgress
import com.tvbox.kotlin.feature.search.ui.SearchState
import com.tvbox.kotlin.feature.search.ui.SearchViewModel

/** 聚合搜索的源过滤条目 */
private data class SiteEntry(val key: String?, val name: String, val count: Int)

/**
 * 聚合搜索页 Compose 入口。
 *
 * 多源并发结果按影片名聚合；左侧按源过滤（含"全部"），顶部实时展示搜索进度与分词建议。
 */
@Composable
fun FastSearchScreen(
    viewModel: SearchViewModel,
    navigator: AppNavigator,
    apiConfig: ApiConfig,
    initialWord: String?,
    onBack: () -> Unit,
) {
    val context = LocalContext.current

    val results by viewModel.fastResults.collectAsStateWithLifecycle()
    val splitWords by viewModel.splitWords.collectAsStateWithLifecycle()
    val progress by viewModel.progress.collectAsStateWithLifecycle()
    val searchState by viewModel.searchState.collectAsStateWithLifecycle()

    val sourceNames = remember {
        LinkedHashMap<String, String>().apply {
            apiConfig.getSourceBeanList().forEach { bean ->
                bean.key?.let { put(it, bean.name ?: it) }
            }
        }
    }

    var currentWord by remember { mutableStateOf(initialWord.orEmpty()) }
    var selectedKey by remember { mutableStateOf<String?>(null) }
    // 搜索展示方式：0=文字列表 1=缩略图，聚搜结果同样遵循该设置
    val listMode = viewModel.getSearchViewType() == 0

    val siteEntries = remember(results) {
        val grouped = results.groupBy { it.sourceKey.orEmpty() }
        buildList {
            add(SiteEntry(null, "", results.size))
            sourceNames.forEach { (key, name) ->
                val list = grouped[key]
                if (!list.isNullOrEmpty()) add(SiteEntry(key, name, list.size))
            }
        }
    }
    val shownResults = remember(results, selectedKey) {
        if (selectedKey == null) results else results.filter { it.sourceKey == selectedKey }
    }

    LaunchedEffect(Unit) {
        if (!initialWord.isNullOrBlank()) {
            currentWord = initialWord
            viewModel.search(initialWord, fast = true)
        }
    }

    // 换词后源集合可能收缩，选中源消失时回到"全部"
    LaunchedEffect(siteEntries) {
        if (selectedKey != null && siteEntries.none { it.key == selectedKey }) {
            selectedKey = null
        }
    }

    BackHandler {
        viewModel.cancelSearch()
        onBack()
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

    val compact = LocalWindowSize.current == PolarisWindowSize.Compact
    var showSiteDialog by remember { mutableStateOf(false) }
    // 聚搜页无输入框，必须主动建立初始焦点，否则遥控方向键无法进入页面
    val initialFocus = remember { FocusRequester() }
    PolarisPageInitialFocus(initialFocus)
    val onWordClick: (String) -> Unit = { word ->
        currentWord = word
        selectedKey = null
        viewModel.search(word, fast = true)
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
        Column(
            Modifier
                .fillMaxSize()
                // 竖屏网格不再额外缩进（与竖屏首页一致），缩进交给顶部信息区；横屏取首页内容区留白
                .padding(horizontal = if (compact) 0.dp else 20.dp, vertical = 12.dp),
        ) {
            if (compact) {
                // 竖屏：搜索完成后隐藏状态卡；当前词 + 推荐分词 + 站点筛选弹窗
                Column(Modifier.fillMaxWidth().padding(horizontal = 10.dp)) {
                    val isFinished = progress.total > 0 &&
                        progress.finished >= progress.total && !progress.sorting
                    if (!isFinished) {
                        StatusCard(
                            progress,
                            Modifier.width(190.dp).align(Alignment.CenterHorizontally),
                        )
                        Spacer(Modifier.height(8.dp))
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = stringResource(uiR.string.search_current_word),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = currentWord,
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                        Spacer(Modifier.width(6.dp))
                        // 与下方推荐分词共用同一 chip 规格，保证背景、圆角、字号一致
                        PolarisChip(
                            text = "${stringResource(uiR.string.fs_show_all)} ${results.size}",
                            selected = false,
                            modifier = Modifier.focusRequester(initialFocus),
                            trailingIcon = PolarisIcons.Filter,
                            height = 28.dp,
                            onClick = { showSiteDialog = true },
                        )
                    }
                    if (splitWords.isNotEmpty()) {
                        Spacer(Modifier.height(6.dp))
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                text = stringResource(uiR.string.search_recommend_words),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Spacer(Modifier.width(6.dp))
                            LazyRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.weight(1f),
                            ) {
                                items(splitWords) { word ->
                                    PolarisChip(
                                        text = word,
                                        selected = word == currentWord,
                                        // 竖屏压缩推荐词高度，避免顶部占用过多空间
                                        height = 28.dp,
                                        onClick = { onWordClick(word) },
                                    )
                                }
                            }
                        }
                    }
                }
                Spacer(Modifier.height(10.dp))
                FastResultGrid(
                    modifier = Modifier.weight(1f),
                    results = shownResults,
                    searchState = searchState,
                    sourceNames = sourceNames,
                    listMode = listMode,
                    onDetail = onDetail,
                )
            } else {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    // 与下方站点列（180dp）等宽，视觉上对齐
                    StatusCard(progress, Modifier.width(180.dp))
                    Spacer(Modifier.width(18.dp))
                    Text(
                        text = stringResource(uiR.string.search_current_word),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = currentWord,
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.widthIn(max = 220.dp),
                    )
                    if (splitWords.isNotEmpty()) {
                        Spacer(Modifier.width(18.dp))
                        Text(
                            text = stringResource(uiR.string.search_recommend_words),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Spacer(Modifier.width(8.dp))
                        LazyRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.weight(1f),
                        ) {
                            items(splitWords) { word ->
                                PolarisChip(
                                    text = word,
                                    selected = word == currentWord,
                                    onClick = { onWordClick(word) },
                                )
                            }
                        }
                    }
                }
                Spacer(Modifier.height(12.dp))
                Row(Modifier.weight(1f)) {
                    LazyColumn(
                        modifier = Modifier.width(180.dp).fillMaxHeight(),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        contentPadding = PaddingValues(bottom = 12.dp),
                    ) {
                        itemsIndexed(siteEntries) { index, entry ->
                            SiteRow(
                                name = if (entry.key == null) stringResource(uiR.string.fs_show_all)
                                else entry.name,
                                count = entry.count,
                                selected = entry.key == selectedKey,
                                modifier = if (index == 0) {
                                    Modifier.focusRequester(initialFocus)
                                } else {
                                    Modifier
                                },
                                onClick = { selectedKey = entry.key },
                            )
                        }
                    }
                    Spacer(Modifier.width(16.dp))
                    FastResultGrid(
                        modifier = Modifier.weight(1f).fillMaxHeight(),
                        results = shownResults,
                        searchState = searchState,
                        sourceNames = sourceNames,
                        listMode = listMode,
                        onDetail = onDetail,
                    )
                }
            }
        }
    }

    // 竖屏站点选择：竖排弹窗，避免顶部横向标签挤压
    if (showSiteDialog) {
        val dialog = remember {
            FastSearchSiteDialog(
                context = context,
                entries = siteEntries,
                initialKey = selectedKey,
                onSelected = { key ->
                    selectedKey = key
                    showSiteDialog = false
                },
                onDismiss = { showSiteDialog = false },
            )
        }
        DisposableEffect(dialog) {
            dialog.show()
            onDispose { runCatching { if (dialog.isShowing) dialog.dismiss() } }
        }
    }
}

/** 聚合搜索站点筛选弹窗：站点名较长，竖排列表避免横向标签被挤压 */
private class FastSearchSiteDialog(
    context: Context,
    private val entries: List<SiteEntry>,
    initialKey: String?,
    private val onSelected: (String?) -> Unit,
    private val onDismiss: () -> Unit,
) : PolarisComposeDialog(context) {

    override fun onCancelDismiss() = onDismiss()

    init {
        setDialogContent { close ->
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = Color.Transparent,
                modifier = Modifier.polarisGlass(
                    shape = RoundedCornerShape(18.dp),
                    alpha = 0.05f,
                    borderAlpha = 0.55f,
                    tint = MaterialTheme.colorScheme.surface.copy(alpha = 0.9f),
                ),
            ) {
                Column(
                    Modifier
                        // 宽度与其它弹窗同一条 vs 基准（720 设计稿折算），横屏约 44% 屏宽
                        .width(polarisVs(560))
                        .padding(16.dp),
                ) {
                    Text(
                        text = stringResource(uiR.string.fs_show_all),
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Spacer(Modifier.height(10.dp))
                    LazyColumn(
                        modifier = Modifier.heightIn(
                            max = (LocalConfiguration.current.screenHeightDp * 0.6f).dp,
                        ),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        items(entries) { entry ->
                            SiteRow(
                                name = if (entry.key == null) stringResource(uiR.string.fs_show_all)
                                else entry.name,
                                count = entry.count,
                                selected = entry.key == initialKey,
                                onClick = {
                                    close()
                                    onSelected(entry.key)
                                },
                            )
                        }
                    }
                }
            }
        }
    }
}

/** 聚合结果网格：文字列表单列，缩略图按断点分列 */
@Composable
private fun FastResultGrid(
    modifier: Modifier,
    results: List<Movie.Video>,
    searchState: SearchState,
    sourceNames: Map<String, String>,
    listMode: Boolean,
    onDetail: (Movie.Video) -> Unit,
) {
    // 与首页/收藏/历史同一断点规则：竖屏 3 列、横屏 5 列（搜索卡片偏小，横屏比首页少一列）
    val span = if (listMode) {
        1
    } else {
        when (LocalWindowSize.current) {
            PolarisWindowSize.Compact -> 3
            else -> 5
        }
    }
    Box(modifier) {
        when {
            results.isNotEmpty() -> LazyVerticalGrid(
                columns = GridCells.Fixed(span),
                // 与首页/历史/收藏共用同一套网格规格，卡片宽度完全一致
                contentPadding = PosterGridContentPadding,
                horizontalArrangement = Arrangement.spacedBy(PosterGridSpacing),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.fillMaxSize(),
            ) {
                // key 附带下标，避免排序后重复项触发重复 key 异常
                itemsIndexed(results, key = { index, video ->
                    "$index:${video.sourceKey}:${video.id}:${video.name}"
                }) { _, video ->
                    val siteName = sourceNames[video.sourceKey.orEmpty()].orEmpty()
                    if (listMode) {
                        FastListRow(
                            video = video,
                            siteName = siteName,
                            onClick = { onDetail(video) },
                        )
                    } else {
                        Box(Modifier.padding(horizontal = PosterGridItemPadding)) {
                            PosterCard(
                                title = video.name.orEmpty(),
                                imageUrl = video.pic,
                                subtitle = video.note,
                                badge = siteName.ifBlank { null },
                                onClick = { onDetail(video) },
                                onLongClick = { onDetail(video) },
                            )
                        }
                    }
                }
            }
            searchState is SearchState.Loading -> PolarisLoading()
            searchState is SearchState.Empty -> PolarisEmpty(stringResource(uiR.string.toast_no_result))
            else -> Box(Modifier.fillMaxSize())
        }
    }
}

/** 文字列表结果行：站点名弱化前置，片名为主 */
@Composable
private fun FastListRow(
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
        video.note?.takeIf { it.isNotBlank() }?.let { note ->
            Spacer(Modifier.width(12.dp))
            Text(
                text = note,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.widthIn(max = 140.dp),
            )
        }
    }
}

@Composable
private fun StatusCard(progress: SearchProgress, modifier: Modifier = Modifier) {
    val firstLine = when {
        progress.sorting -> stringResource(uiR.string.fast_search_sorting)
        progress.total == 0 -> stringResource(uiR.string.fast_search_ready)
        progress.finished < progress.total ->
            stringResource(uiR.string.fast_search_searching, progress.finished, progress.total)
        else -> stringResource(uiR.string.fast_search_done, progress.resultCount)
    }
    val secondLine = when {
        progress.sorting -> stringResource(uiR.string.fast_search_results, progress.resultCount)
        progress.total == 0 -> stringResource(uiR.string.fast_search_result_zero)
        progress.finished < progress.total -> stringResource(uiR.string.fast_search_results, progress.resultCount)
        else -> stringResource(uiR.string.fast_search_sources, progress.total)
    }
    Column(
        modifier = modifier
            .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.16f), RoundedCornerShape(10.dp))
            .padding(horizontal = 14.dp, vertical = 7.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text = firstLine,
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            text = secondLine,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun SiteRow(
    name: String,
    count: Int,
    selected: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val shape = RoundedCornerShape(10.dp)
    Row(
        modifier = modifier
            .fillMaxWidth()
            .background(
                if (selected) MaterialTheme.colorScheme.primary.copy(alpha = 0.2f)
                else MaterialTheme.colorScheme.surface.copy(alpha = 0.65f),
                shape,
            )
            .polarisFocus(shape = shape, scale = 1.03f, onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = name,
            style = MaterialTheme.typography.titleSmall,
            color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        Spacer(Modifier.width(6.dp))
        Text(
            text = count.toString(),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

