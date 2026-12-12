package com.tvbox.kotlin.core.design.component

import androidx.compose.foundation.background
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.tvbox.kotlin.core.design.focus.polarisFocus

/** 统一按钮语义：主操作、次操作、选中态 */
enum class PolarisButtonVariant { Primary, Secondary, Selected }

/**
 * 全局统一操作按钮。
 *
 * 所有页面（详情、搜索、弹窗底部）必须使用本组件，统一圆角 10dp、
 * 文案样式 titleSmall 与高度规范，避免各页面按钮高矮、圆角、字重不一致。
 *
 * @param width 固定宽度；为空时按内容包裹
 * @param height 统一高度，默认 38dp
 */
@Composable
fun PolarisActionButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    variant: PolarisButtonVariant = PolarisButtonVariant.Secondary,
    width: Dp? = null,
    height: Dp = 38.dp,
    trailingIcon: ImageVector? = null,
    contentPadding: PaddingValues = PaddingValues(horizontal = 14.dp),
) {
    val shape = RoundedCornerShape(10.dp)
    val background = when (variant) {
        PolarisButtonVariant.Primary -> MaterialTheme.colorScheme.primary
        PolarisButtonVariant.Selected -> MaterialTheme.colorScheme.primary.copy(alpha = 0.85f)
        PolarisButtonVariant.Secondary -> MaterialTheme.colorScheme.surfaceVariant
    }
    val contentColor = if (variant == PolarisButtonVariant.Secondary) {
        MaterialTheme.colorScheme.onSurfaceVariant
    } else {
        MaterialTheme.colorScheme.onPrimary
    }
    // 文案过长时聚焦滚动显示，保证完整可读
    var focused by remember { mutableStateOf(false) }
    Box(
        modifier = modifier
            .height(height)
            .then(if (width != null) Modifier.width(width) else Modifier)
            .background(background, shape)
            .onFocusChanged { focused = it.isFocused }
            .polarisFocus(shape = shape, scale = 1.04f, onClick = onClick)
            .clip(shape)
            .padding(contentPadding),
        contentAlignment = Alignment.Center,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            // 左侧留出与右侧图标等宽的占位，保证带图标的按钮文字仍在按钮正中
            if (trailingIcon != null) Spacer(Modifier.width(17.dp))
            Text(
                text = text,
                style = MaterialTheme.typography.titleSmall,
                color = contentColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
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
