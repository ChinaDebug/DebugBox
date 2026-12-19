package com.tvbox.kotlin.core.design.focus

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import kotlinx.coroutines.delay

/**
 * 遥控与触摸双输入的统一焦点修饰符。
 *
 * 约束：
 * - 焦点态必须同时具备可见描边、焦点底色与轻微放大，避免"只有边框没有背景"的割裂感；
 * - 放大由 graphicsLayer 完成，不参与布局，父容器需预留 padding 防止裁切；
 * - 传入 onClick 时同时具备点击与长按能力（DPAD_CENTER 长按映射为长按）。
 *
 * @param focusBackground 焦点底色。默认取主题主色（深色主题更浓、浅色主题更淡）；
 * 传 [Color.Transparent] 可关闭，自带焦点配色的控件用它避免叠加。
 */
@OptIn(ExperimentalFoundationApi::class)
fun Modifier.polarisFocus(
    shape: Shape = RoundedCornerShape(12.dp),
    accent: Color = Color.Unspecified,
    scale: Float = 1.05f,
    focusRing: Dp = 1.5.dp,
    focusBackground: Color = Color.Unspecified,
    onClick: (() -> Unit)? = null,
    onLongClick: (() -> Unit)? = null,
    onFocusChanged: ((Boolean) -> Unit)? = null,
): Modifier = composed {
    var focused by remember { mutableStateOf(false) }
    val interactionSource = remember { MutableInteractionSource() }
    // 描边颜色随主题明暗切换：深色用白色，浅色用深色，避免浅色主题下白框不可见
    val lightTheme = MaterialTheme.colorScheme.background.luminance() >= 0.5f
    val primary = when {
        accent != Color.Unspecified -> accent
        lightTheme -> MaterialTheme.colorScheme.onSurface
        else -> Color.White
    }
    val scaleValue by animateFloatAsState(if (focused) scale else 1f, tween(120), label = "polarisFocusScale")
    // 描边不做宽度动画：避免聚焦时每帧重绘整张卡片造成横向切换卡顿
    val ringWidth = if (focused) focusRing else 0.dp
    // 焦点底色统一取主题主色：深色主题更浓、浅色主题更淡，保证聚焦项一眼可辨
    val background = when {
        focusBackground != Color.Unspecified -> if (focused) focusBackground else Color.Transparent
        !focused -> Color.Transparent
        lightTheme -> MaterialTheme.colorScheme.primary.copy(alpha = 0.16f)
        else -> MaterialTheme.colorScheme.primary.copy(alpha = 0.24f)
    }

    val input = if (onClick != null) {
        Modifier.combinedClickable(
            interactionSource = interactionSource,
            indication = null,
            onClick = onClick,
            onLongClick = onLongClick,
        )
    } else {
        Modifier.focusable(interactionSource = interactionSource)
    }

    // 只有聚焦时才绘制描边：0dp 宽度在部分实现上仍会画出一条 hairline，导致所有控件看起来都带边框
    val ringModifier = if (focused && ringWidth > 0.dp) {
        Modifier.border(ringWidth, primary, shape)
    } else {
        Modifier
    }

    this
        .onFocusChanged {
            focused = it.isFocused
            onFocusChanged?.invoke(it.isFocused)
        }
        .then(input)
        // 焦点项绘制在最上层，避免放大后的边缘被相邻卡片覆盖，看起来像被剪裁
        .zIndex(if (focused) 1f else 0f)
        // 焦点底色画在调用方底色之上、描边之下，且与调用方底色一样不参与缩放
        .background(background, shape)
        // 描边必须画在缩放之外：调用方的 .background() 位于本修饰符更外层（不参与缩放），
        // 若把描边放进 graphicsLayer 内，放大后的描边会与未缩放的底色错位，
        // 中间露出一圈父容器背景，就是各页面看到的“聚焦边框镂空”
        .then(ringModifier)
        .graphicsLayer {
            scaleX = scaleValue
            scaleY = scaleValue
        }
}

/**
 * 页面级初始焦点：等待窗口获得焦点后再请求，避免页面刚创建时请求被根节点复位。
 *
 * 无初始焦点的页面在遥控下按方向键不会触发焦点搜索，表现为“遥控器完全无法控制”。
 */
@Composable
fun PolarisPageInitialFocus(focusRequester: FocusRequester) {
    val view = LocalView.current
    LaunchedEffect(focusRequester) {
        repeat(30) {
            delay(50)
            if (view.hasWindowFocus() &&
                runCatching { focusRequester.requestFocus() }.isSuccess
            ) {
                return@LaunchedEffect
            }
        }
    }
}
