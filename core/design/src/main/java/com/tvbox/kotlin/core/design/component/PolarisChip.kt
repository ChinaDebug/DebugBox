package com.tvbox.kotlin.core.design.component

import androidx.compose.foundation.background
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.tvbox.kotlin.core.design.focus.polarisFocus

/**
 * 分类/筛选标签。
 * 选中态使用主色底，焦点态额外描边放大，保证遥控与触摸反馈一致。
 * 高度统一为 34dp，避免各页面标签高矮不齐。
 *
 * @param trailingIcon 文字后的可选图标，用于提示该分类支持筛选
 */
@Composable
fun PolarisChip(
    text: String,
    selected: Boolean,
    modifier: Modifier = Modifier,
    trailingIcon: ImageVector? = null,
    height: Dp = 34.dp,
    onClick: () -> Unit,
) {
    val shape = RoundedCornerShape(if (height < 32.dp) 8.dp else 10.dp)
    val background = if (selected) MaterialTheme.colorScheme.primary.copy(alpha = 0.9f)
    else MaterialTheme.colorScheme.surfaceVariant
    val contentColor = if (selected) MaterialTheme.colorScheme.onPrimary
    else MaterialTheme.colorScheme.onSurface
    val compact = height < 32.dp
    // 长文本聚焦时滚动显示（未聚焦保留单行，不额外占宽）
    var focused by remember { mutableStateOf(false) }
    Box(
        modifier = modifier
            .height(height)
            .background(background, shape)
            .onFocusChanged { focused = it.isFocused }
            // 不做放大，避免列表首尾的高亮描边被 LazyRow 边界裁切
            .polarisFocus(shape = shape, scale = 1f, onClick = onClick)
            .padding(horizontal = if (compact) 10.dp else 14.dp),
        contentAlignment = Alignment.Center,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = text,
                style = if (compact) MaterialTheme.typography.labelMedium
                else MaterialTheme.typography.labelLarge,
                color = contentColor,
                maxLines = 1,
                modifier = if (focused) Modifier.basicMarquee() else Modifier,
            )
            if (trailingIcon != null) {
                Spacer(Modifier.width(4.dp))
                Icon(
                    imageVector = trailingIcon,
                    contentDescription = null,
                    tint = contentColor,
                    modifier = Modifier.size(13.dp),
                )
            }
        }
    }
}
