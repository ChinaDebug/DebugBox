package com.tvbox.kotlin.feature.play.ui

import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.tvbox.kotlin.core.ui.PlayResolver
import com.tvbox.kotlin.core.ui.R as uiR
import com.tvbox.kotlin.core.ui.dialog.compose.PolarisComposeDialog
import com.tvbox.kotlin.core.ui.dialog.compose.PolarisDialogButton
import com.tvbox.kotlin.core.ui.dialog.compose.PolarisDialogCard
import com.tvbox.kotlin.core.ui.dialog.compose.PolarisDialogOption
import com.tvbox.kotlin.core.ui.dialog.compose.polarisVs
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/**
 * 在线弹幕搜索对话框（Compose 版）：按番剧名查询内置弹幕库，选择剧集后回调弹幕 XML。
 * 尺寸同 dialog_danmu_search（vs_960 x vs_600）。
 */
class DanmuSearchDialog(
    context: Context,
    private val viewModel: PlayViewModel,
    private val initialKeyword: String,
    private val onSelected: (String) -> Unit,
) : PolarisComposeDialog(context) {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val results = mutableStateListOf<PlayResolver.OnlineDanmuItem>()
    private var inputValue by mutableStateOf(
        TextFieldValue(initialKeyword, selection = TextRange(initialKeyword.length))
    )
    private var loadingTip by mutableStateOf<Int?>(null)
    private var showEmpty by mutableStateOf(false)
    private var showResults by mutableStateOf(true)
    private var searchJob: Job? = null
    private var loadJob: Job? = null

    init {
        setDialogContent { close ->
            val inputRequester = remember { FocusRequester() }
            val searchRequester = remember { FocusRequester() }
            LaunchedEffect(Unit) {
                if (initialKeyword.isBlank()) {
                    runCatching { inputRequester.requestFocus() }
                } else {
                    search()
                }
            }
            PolarisDialogCard(maxWidth = polarisVs(960), contentPadding = polarisVs(20)) {
                Column(Modifier.fillMaxWidth().height(polarisVs(600))) {
                    Box(
                        modifier = Modifier.fillMaxWidth().height(polarisVs(45)),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = stringResource(uiR.string.danmu_search_title),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.fillMaxWidth(),
                        )
                        PolarisDialogButton(
                            text = "✕",
                            modifier = Modifier
                                .align(Alignment.CenterEnd)
                                .width(polarisVs(40))
                                .height(polarisVs(40)),
                        ) { close() }
                    }
                    Spacer(Modifier.height(polarisVs(10)))
                    Row(
                        modifier = Modifier.fillMaxWidth().height(polarisVs(60)),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        SearchInput(
                            value = inputValue,
                            onValueChange = { inputValue = it },
                            modifier = Modifier.weight(1f),
                            focusRequester = inputRequester,
                            onSearch = { search() },
                            onMoveRight = {
                                runCatching { searchRequester.requestFocus() }
                            },
                        )
                        Spacer(Modifier.width(polarisVs(20)))
                        PolarisDialogButton(
                            text = stringResource(uiR.string.danmu_search_action),
                            modifier = Modifier.width(polarisVs(120)).height(polarisVs(60)).then(
                                Modifier.focusRequester(searchRequester)
                            ),
                        ) { search() }
                    }
                    Spacer(Modifier.height(polarisVs(10)))
                    Box(Modifier.weight(1f).fillMaxWidth()) {
                        if (showResults) {
                            LazyColumn(
                                modifier = Modifier.fillMaxWidth(),
                                verticalArrangement = Arrangement.spacedBy(polarisVs(10)),
                            ) {
                                items(results) { item ->
                                    PolarisDialogOption(text = item.name, selected = false) {
                                        choose(item, close)
                                    }
                                }
                            }
                        }
                        if (showEmpty) {
                            Text(
                                text = stringResource(uiR.string.danmu_search_empty),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                textAlign = TextAlign.Center,
                                modifier = Modifier.align(Alignment.Center),
                            )
                        }
                        loadingTip?.let { tip ->
                            Row(
                                modifier = Modifier.align(Alignment.Center),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                CircularProgressIndicator(
                                    color = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.height(polarisVs(50)),
                                )
                                Spacer(Modifier.width(polarisVs(15)))
                                Text(
                                    text = stringResource(tip),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurface,
                                )
                            }
                        }
                    }
                }
            }
        }
        setOnDismissListener {
            scope.cancel()
        }
    }

    /** 按输入关键字搜索候选弹幕 */
    private fun search() {
        val keyword = inputValue.text.trim()
        if (keyword.isEmpty()) {
            Toast.makeText(context, uiR.string.danmu_search_empty_input, Toast.LENGTH_SHORT).show()
            return
        }
        searchJob?.cancel()
        loadJob?.cancel()
        results.clear()
        showEmpty = false
        showResults = false
        loadingTip = uiR.string.danmu_search_searching
        searchJob = scope.launch {
            val list = viewModel.searchOnlineDanmuList(keyword)
            results.clear()
            results.addAll(list)
            loadingTip = null
            showResults = true
            showEmpty = list.isEmpty()
        }
    }

    /** 选择候选：显示下载状态，拉取并转换弹幕后回调宿主加载 */
    private fun choose(item: PlayResolver.OnlineDanmuItem, close: () -> Unit) {
        loadJob?.cancel()
        showResults = false
        loadingTip = uiR.string.danmu_search_loading
        loadJob = scope.launch {
            val content = viewModel.loadOnlineDanmuContent(item.url)
            when {
                content == null -> {
                    Toast.makeText(context, uiR.string.danmu_load_failed, Toast.LENGTH_SHORT).show()
                    restoreResultList()
                }
                content.isEmpty() -> {
                    Toast.makeText(
                        context,
                        uiR.string.danmu_empty_for_episode,
                        Toast.LENGTH_SHORT,
                    ).show()
                    restoreResultList()
                }
                else -> {
                    onSelected(content)
                    close()
                }
            }
        }
    }

    /** 失败后恢复结果列表 */
    private fun restoreResultList() {
        loadingTip = null
        showResults = true
    }

    @androidx.compose.runtime.Composable
    private fun SearchInput(
        value: TextFieldValue,
        onValueChange: (TextFieldValue) -> Unit,
        modifier: Modifier = Modifier,
        focusRequester: FocusRequester,
        onSearch: () -> Unit,
        onMoveRight: () -> Unit,
    ) {
        val shape = RoundedCornerShape(10.dp)
        Box(
            modifier = modifier
                .height(polarisVs(60))
                .clip(shape)
                .background(MaterialTheme.colorScheme.surfaceVariant)
                .border(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.4f), shape)
                .padding(horizontal = polarisVs(20)),
            contentAlignment = Alignment.CenterStart,
        ) {
            if (value.text.isEmpty()) {
                Text(
                    text = stringResource(uiR.string.danmu_search_hint),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            BasicTextField(
                value = value,
                onValueChange = onValueChange,
                singleLine = true,
                textStyle = MaterialTheme.typography.bodyMedium.copy(
                    color = MaterialTheme.colorScheme.onSurface,
                ),
                cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                modifier = Modifier
                    .fillMaxWidth()
                    .focusRequester(focusRequester)
                    .onPreviewKeyEvent { event ->
                        if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                        when (event.key) {
                            Key.Enter, Key.DirectionCenter -> {
                                onSearch()
                                true
                            }
                            Key.DirectionRight -> {
                                val selection = value.selection
                                if (value.text.isEmpty() ||
                                    (selection.collapsed && selection.end == value.text.length)
                                ) {
                                    onMoveRight()
                                    true
                                } else {
                                    false
                                }
                            }
                            else -> false
                        }
                    },
            )
        }
    }
}
