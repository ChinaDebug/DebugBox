package com.tvbox.kotlin.core.design.component

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * 播放预览窗的圆角遮罩：背景铺满屏幕，只在 [bounds] 位置清出圆角洞；[bounds] 为空时只铺背景。
 *
 * SurfaceView 是独立合成层，View 裁剪对它无效且会破坏直出，圆角只能由上层让出像素；
 * 洞内露出下层画面，四角保留背景自身像素，因此本层需位于画面宿主之上、页面内容之下。
 */
@Composable
fun PolarisPreviewMask(
    bounds: Rect?,
    cornerRadius: Dp,
    backdrop: @Composable () -> Unit,
) {
    val density = LocalDensity.current
    // 圆角区向内收 1dp：背景盖住画面边界，外扩会在预览窗四周多露一圈宿主黑底
    val inset = with(density) { 1.dp.toPx() }
    val radius = (with(density) { cornerRadius.toPx() } - inset).coerceAtLeast(0f)
    Box(
        Modifier
            .fillMaxSize()
            // 清空需要独立图层，避免影响同层其它绘制
            .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
            .drawWithContent {
                drawContent()
                if (bounds != null) {
                    drawRoundRect(
                        color = Color.Transparent,
                        topLeft = Offset(bounds.left + inset, bounds.top + inset),
                        size = Size(bounds.width - inset * 2, bounds.height - inset * 2),
                        cornerRadius = CornerRadius(radius),
                        blendMode = BlendMode.Clear,
                    )
                }
            }
    ) {
        backdrop()
    }
}
