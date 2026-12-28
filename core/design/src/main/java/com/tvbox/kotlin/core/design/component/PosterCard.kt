package com.tvbox.kotlin.core.design.component

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.tvbox.kotlin.core.design.focus.polarisFocus

/**
 * 海报网格统一规格：首页、历史、收藏、搜索结果共用同一套参数。
 *
 * 卡片宽度由「列数、列间距、项内边距、网格横向 contentPadding」四者共同决定，
 * 任一页面单独调整都会让该页卡片比首页偏小，因此统一收敛到此处。
 */
val PosterGridSpacing: Dp = 6.dp
val PosterGridItemPadding: Dp = 3.dp
val PosterGridContentPadding: PaddingValues = PaddingValues(top = 16.dp, bottom = 20.dp)

/**
 * 影视封面卡片，同时服务遥控（焦点放大）与触摸（点击/长按）。
 *
 * 片名与集数直接压在封面左下角，卡片下不再额外占一行文字，
 * 这样在固定高度网格里能多显示一行封面。
 *
 * @param aspectRatio 214:280 竖版海报比例
 * @param badge 右上角角标（更新/删除），使用红色底突出提示
 * @param cornerTag 左上角来源标签（站点名），为空时不显示
 * @param subtitlePrefix 副标题前置标签（如历史的「看到」），仅在 [subtitle] 非空时显示
 */
@Composable
fun PosterCard(
    title: String,
    imageUrl: String?,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    subtitlePrefix: String? = null,
    badge: String? = null,
    cornerTag: String? = null,
    aspectRatio: Float = 214f / 280f,
    focusRequester: FocusRequester? = null,
    onFocusChanged: ((Boolean) -> Unit)? = null,
    onClick: () -> Unit,
    onLongClick: (() -> Unit)? = null,
) {
    val shape = RoundedCornerShape(12.dp)
    var focused by remember { mutableStateOf(false) }
    // 浅色主题下黑色半透明标题条会显得像突兀的黑边，改为白底黑字
    val lightTheme = MaterialTheme.colorScheme.background.luminance() >= 0.5f
    val cardSurfaceColor = if (lightTheme) Color.Black.copy(alpha = 0.08f) else Color.White.copy(alpha = 0.21f)
    val titleBarColor = if (lightTheme) Color.White.copy(alpha = 0.86f) else Color.Black.copy(alpha = 0.6f)
    val titleTextColor = if (lightTheme) Color.Black else Color.White
    // 默认保持原有卡片尺寸（占满 item），聚焦时轻微放大
    val visualScale by animateFloatAsState(
        targetValue = if (focused) 1.08f else 1f,
        animationSpec = tween(130),
        label = "posterFocusScale",
    )
    Box(
        modifier = modifier
            .fillMaxWidth()
            .aspectRatio(aspectRatio),
    ) {
        Box(
                modifier = Modifier
                    .fillMaxSize()
                    // 预留 1dp 抗锯齿空间
                    .padding(1.dp)
                    .graphicsLayer {
                        scaleX = visualScale
                        scaleY = visualScale
                    }
                    .then(if (focusRequester != null) Modifier.focusRequester(focusRequester) else Modifier)
                    .polarisFocus(
                        shape = shape,
                        scale = 1f,
                        focusRing = 2.dp,
                        onClick = onClick,
                        onLongClick = onLongClick,
                        onFocusChanged = {
                            focused = it
                            onFocusChanged?.invoke(it)
                        },
                    )
                    .clip(shape)
                    // 未聚焦时半透明卡片底，无图时呈现明显圆角边框
                    .background(cardSurfaceColor, shape),
            ) {
            PolarisAsyncImage(
                url = imageUrl,
                contentDescription = title,
                // 图片自身再裁剪一次圆角，保证海报四角圆角一致
                modifier = Modifier
                    .matchParentSize()
                    .padding(3.dp)
                    .clip(RoundedCornerShape(9.dp)),
            )
            // 左上角来源标签（站点名），限制宽度避免长站名挤压右上角角标
            if (!cornerTag.isNullOrBlank()) {
                Text(
                    text = cornerTag,
                    style = MaterialTheme.typography.labelSmall,
                    color = titleTextColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(6.dp)
                        .widthIn(max = 110.dp)
                        .background(titleBarColor, RoundedCornerShape(5.dp))
                        .padding(horizontal = 5.dp, vertical = 1.dp),
                )
            }
            // 右上角更新/删除角标用红底，替代普通半透明角标
            if (!badge.isNullOrBlank()) {
                Text(
                    text = badge,
                    style = MaterialTheme.typography.labelSmall,
                    color = Color.White,
                    maxLines = 1,
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(6.dp)
                        .background(MaterialTheme.colorScheme.primary, RoundedCornerShape(6.dp))
                        .padding(horizontal = 6.dp, vertical = 2.dp),
                )
            }
            // 备注/评分在片名上方左侧，片名条在底部通栏居中
            Column(modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth()) {
                if (!subtitle.isNullOrBlank()) {
                    // 副标题字号比标准 labelSmall 再缩一档，避免压住封面主体
                    val subtitleTextStyle = MaterialTheme.typography.labelSmall.copy(
                        fontSize = MaterialTheme.typography.labelSmall.fontSize * 0.88f,
                    )
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(2.dp),
                        // 左右都内缩，避免标签条贴到海报圆角边缘之外
                        modifier = Modifier.padding(horizontal = 4.dp),
                    ) {
                        if (!subtitlePrefix.isNullOrBlank()) {
                            Text(
                                text = subtitlePrefix,
                                style = subtitleTextStyle,
                                color = titleTextColor,
                                maxLines = 1,
                                modifier = Modifier
                                    .background(titleBarColor, RoundedCornerShape(5.dp))
                                    .padding(horizontal = 5.dp, vertical = 1.dp),
                            )
                        }
                        Text(
                            text = subtitle,
                            style = subtitleTextStyle,
                            color = titleTextColor,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier
                                .weight(1f, fill = false)
                                .background(titleBarColor, RoundedCornerShape(5.dp))
                                .padding(horizontal = 5.dp, vertical = 1.dp)
                                // 聚焦时超长集名滚动展示
                                .then(if (focused) Modifier.polarisMarquee() else Modifier),
                        )
                    }
                    // 评分与片名之间保留明显但不大的间距
                    Spacer(Modifier.height(2.dp))
                }
                Text(
                    text = title,
                    // 字号下调，避免长片名过早缩略
                    style = MaterialTheme.typography.labelMedium,
                    color = titleTextColor,
                    textAlign = TextAlign.Center,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    // 聚焦时超长片名滚动展示
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(titleBarColor)
                        .padding(horizontal = 5.dp, vertical = 3.dp)
                        .then(if (focused) Modifier.polarisMarquee() else Modifier),
                )
            }
        }
    }
}
