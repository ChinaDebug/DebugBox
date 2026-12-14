package com.tvbox.kotlin.feature.collect.ui.compose

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.tvbox.kotlin.core.data.entity.VodCollect
import com.tvbox.kotlin.core.design.component.PolarisChip
import com.tvbox.kotlin.core.design.component.PolarisEmpty
import com.tvbox.kotlin.core.design.focus.PolarisPageInitialFocus
import com.tvbox.kotlin.core.design.icon.PolarisIcons
import com.tvbox.kotlin.core.design.component.PosterCard
import com.tvbox.kotlin.core.design.scaffold.PolarisScaffold
import com.tvbox.kotlin.core.design.window.LocalWindowSize
import com.tvbox.kotlin.core.design.window.PolarisWindowSize
import com.tvbox.kotlin.feature.collect.R

/** 收藏页 Compose 界面：删除模式与清空操作由顶部操作区承担 */
@Composable
fun CollectScreen(
    list: List<VodCollect>,
    deleteMode: Boolean,
    onBack: () -> Unit,
    onToggleDelete: () -> Unit,
    onClear: () -> Unit,
    onClick: (VodCollect) -> Unit,
    embedded: Boolean = false,
) {
    val initialFocus = remember { FocusRequester() }
    if (!embedded) PolarisPageInitialFocus(initialFocus)
    val topBar: @Composable () -> Unit = {
        CollectTopBar(
            deleteMode = deleteMode,
            onToggleDelete = onToggleDelete,
            onClear = onClear,
            initialFocus = initialFocus,
        )
    }
    if (embedded) {
        Column(Modifier.fillMaxSize()) {
            topBar()
            CollectGrid(list, deleteMode, onToggleDelete, onClick, Modifier.weight(1f))
        }
    } else {
        PolarisScaffold(topBar = topBar) {
            CollectGrid(list, deleteMode, onToggleDelete, onClick, Modifier.fillMaxSize())
        }
    }
}

@Composable
private fun CollectTopBar(
    deleteMode: Boolean,
    onToggleDelete: () -> Unit,
    onClear: () -> Unit,
    initialFocus: FocusRequester,
) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .width(4.dp)
                .height(24.dp)
                .clip(RoundedCornerShape(2.dp))
                .background(MaterialTheme.colorScheme.primary),
        )
        Spacer(Modifier.width(10.dp))
        Text(
            text = stringResource(R.string.collect_title),
            style = MaterialTheme.typography.headlineMedium,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        if (deleteMode) {
            Spacer(Modifier.width(12.dp))
            Text(
                text = stringResource(R.string.collect_delete_tip),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.primary,
            )
        }
        Spacer(Modifier.weight(1f))
        PolarisChip(
            text = if (deleteMode) stringResource(R.string.collect_done) else stringResource(R.string.collect_delete),
            selected = deleteMode,
            modifier = Modifier.focusRequester(initialFocus),
            onClick = onToggleDelete,
        )
        Spacer(Modifier.width(8.dp))
        PolarisChip(stringResource(R.string.collect_clear), selected = false, onClick = onClear)
    }
}

@Composable
private fun CollectGrid(
    list: List<VodCollect>,
    deleteMode: Boolean,
    onToggleDelete: () -> Unit,
    onClick: (VodCollect) -> Unit,
    modifier: Modifier,
) {
    Box(modifier.padding(horizontal = 20.dp)) {
        if (list.isEmpty()) {
            PolarisEmpty(stringResource(R.string.collect_empty), icon = PolarisIcons.Heart)
        } else {
            // 与首页/历史保持同一断点列数，卡片尺寸一致
            val span = when (LocalWindowSize.current) {
                PolarisWindowSize.Compact -> 3
                PolarisWindowSize.Medium -> 5
                else -> 6
            }
            LazyVerticalGrid(
                columns = GridCells.Fixed(span),
                contentPadding = PaddingValues(start = 12.dp, top = 16.dp, end = 12.dp, bottom = 20.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.fillMaxSize(),
            ) {
                items(list) { item ->
                    PosterCard(
                        title = item.name ?: "",
                        imageUrl = item.pic,
                        badge = if (deleteMode) stringResource(R.string.collect_delete) else null,
                        onClick = { onClick(item) },
                        onLongClick = { if (!deleteMode) onToggleDelete() },
                    )
                }
            }
        }
    }
}
