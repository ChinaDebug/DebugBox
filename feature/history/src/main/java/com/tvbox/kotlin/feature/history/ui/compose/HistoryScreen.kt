package com.tvbox.kotlin.feature.history.ui.compose

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.tvbox.kotlin.core.common.bean.VodInfo
import com.tvbox.kotlin.core.design.component.PolarisChip
import com.tvbox.kotlin.core.design.component.PolarisEmpty
import com.tvbox.kotlin.core.design.component.PosterCard
import com.tvbox.kotlin.core.design.component.PosterGridContentPadding
import com.tvbox.kotlin.core.design.component.PosterGridItemPadding
import com.tvbox.kotlin.core.design.component.PosterGridSpacing
import com.tvbox.kotlin.core.design.focus.polarisFocus
import com.tvbox.kotlin.core.design.icon.PolarisIcons
import com.tvbox.kotlin.core.design.window.LocalWindowSize
import com.tvbox.kotlin.core.design.window.PolarisWindowSize
import com.tvbox.kotlin.core.ui.R as uiR
import com.tvbox.kotlin.feature.history.R

/** 历史页 Compose 界面（首页内嵌）：删除模式、清空与更新检测入口 */
@Composable
fun HistoryScreen(
    list: List<VodInfo>,
    deleteMode: Boolean,
    checking: Boolean,
    hasUpdate: (VodInfo) -> Boolean,
    sourceNameOf: (String?) -> String,
    onToggleDelete: () -> Unit,
    onClear: () -> Unit,
    onCheckUpdate: () -> Unit,
    onClick: (VodInfo) -> Unit,
) {
    val initialFocus = remember { FocusRequester() }
    // 横屏补 20dp 与首页内容区一致，竖屏首页内容本身无额外缩进
    val sidePadding = if (LocalWindowSize.current == PolarisWindowSize.Compact) 0.dp else 20.dp
    Column(
        Modifier
            .fillMaxSize()
            // 删除模式下点击空白区域退出，卡片与按钮已消费点击不会误触发
            .pointerInput(deleteMode) {
                detectTapGestures { if (deleteMode) onToggleDelete() }
            },
    ) {
        HistoryTopBar(
            deleteMode = deleteMode,
            checking = checking,
            onToggleDelete = onToggleDelete,
            onClear = onClear,
            onCheckUpdate = onCheckUpdate,
            initialFocus = initialFocus,
        )
        HistoryGrid(
            list,
            deleteMode,
            hasUpdate,
            sourceNameOf,
            onToggleDelete,
            onClick,
            Modifier.weight(1f).padding(horizontal = sidePadding),
        )
    }
}

@Composable
private fun HistoryTopBar(
    deleteMode: Boolean,
    checking: Boolean,
    onToggleDelete: () -> Unit,
    onClear: () -> Unit,
    onCheckUpdate: () -> Unit,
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
            text = stringResource(R.string.history_title),
            style = MaterialTheme.typography.headlineMedium,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        if (deleteMode) {
            Spacer(Modifier.width(12.dp))
            Text(
                text = stringResource(R.string.history_delete_tip),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.primary,
            )
        }
        Spacer(Modifier.weight(1f))
        // 删除模式下隐藏检测更新，避免与"完成/清空"一起挤占标题行导致清空按钮被压缩
        if (!deleteMode) {
            // 检测更新：检测中刷新图标持续旋转（同 rotate_refresh 动画）
            val spin = rememberInfiniteTransition(label = "history_check")
            val angle by spin.animateFloat(
                initialValue = 0f,
                targetValue = 360f,
                animationSpec = infiniteRepeatable(tween(900, easing = LinearEasing)),
                label = "history_check_angle",
            )
            val checkShape = RoundedCornerShape(50)
            Row(
                modifier = Modifier
                    .height(34.dp)
                    .focusRequester(initialFocus)
                    .background(
                        if (checking) MaterialTheme.colorScheme.primary.copy(alpha = 0.2f)
                        else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                        checkShape,
                    )
                    .polarisFocus(shape = checkShape, scale = 1.02f, onClick = { if (!checking) onCheckUpdate() })
                    .clip(checkShape)
                    .padding(horizontal = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    PolarisIcons.Refresh,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier
                        .size(15.dp)
                        .graphicsLayer { rotationZ = if (checking) angle else 0f },
                )
                Spacer(Modifier.width(6.dp))
                Text(
                    text = if (checking) stringResource(uiR.string.update_checking_start)
                    else stringResource(uiR.string.update_check_btn),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
            Spacer(Modifier.width(8.dp))
        }
        PolarisChip(
            text = if (deleteMode) stringResource(R.string.history_done) else stringResource(R.string.history_delete),
            selected = deleteMode,
            onClick = onToggleDelete,
        )
        Spacer(Modifier.width(8.dp))
        PolarisChip(stringResource(R.string.history_clear), selected = false, onClick = onClear)
    }
}

@Composable
private fun HistoryGrid(
    list: List<VodInfo>,
    deleteMode: Boolean,
    hasUpdate: (VodInfo) -> Boolean,
    sourceNameOf: (String?) -> String,
    onToggleDelete: () -> Unit,
    onClick: (VodInfo) -> Unit,
    modifier: Modifier,
) {
    Box(modifier) {
        if (list.isEmpty()) {
            PolarisEmpty(stringResource(R.string.history_empty), icon = PolarisIcons.History)
        } else {
            // 与首页网格保持同一断点列数与间距，卡片尺寸完全一致
            val span = when (LocalWindowSize.current) {
                PolarisWindowSize.Compact -> 3
                PolarisWindowSize.Medium -> 5
                PolarisWindowSize.Expanded -> 6
            }
            LazyVerticalGrid(
                columns = GridCells.Fixed(span),
                contentPadding = PosterGridContentPadding,
                horizontalArrangement = Arrangement.spacedBy(PosterGridSpacing),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.fillMaxSize(),
            ) {
                // 稳定 key：删除某项后焦点按 key 恢复到相邻卡片，避免按索引错位；
                // 历史记录无自增主键，用站点+片 id+片名+海报组合保证唯一
                items(list, key = { "${it.sourceKey}:${it.id}:${it.name}:${it.pic}" }) { item ->
                    val note = item.note?.takeIf { it.isNotBlank() }
                    Box(Modifier.padding(horizontal = PosterGridItemPadding)) {
                        PosterCard(
                            title = item.name ?: "",
                            imageUrl = item.pic,
                            // 「看到」与集名是两个独立小标签，集名超长时聚焦滚动
                            subtitle = note,
                            subtitlePrefix = note?.let {
                                stringResource(uiR.string.history_watched_prefix)
                            },
                            cornerTag = sourceNameOf(item.sourceKey).ifBlank { null },
                            badge = when {
                                deleteMode -> stringResource(R.string.history_delete)
                                hasUpdate(item) -> stringResource(uiR.string.update_badge_text)
                                else -> null
                            },
                            onClick = { onClick(item) },
                            onLongClick = { if (!deleteMode) onToggleDelete() },
                        )
                    }
                }
            }
        }
    }
}
