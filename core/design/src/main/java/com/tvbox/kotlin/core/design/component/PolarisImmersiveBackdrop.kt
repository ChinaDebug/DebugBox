package com.tvbox.kotlin.core.design.component

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.draw.clipToBounds

/**
 * 依据海报主色得到沉浸背景色，适配竖屏详情页。
 * 不使用模糊与压暗蒙层，颜色按深色主题做低饱和处理，随海报切换平滑过渡。
 */
@Composable
fun rememberPosterSurfaceColor(pic: String?): Color {
    val context = LocalContext.current
    val fallback = MaterialTheme.colorScheme.background
    // 取色底跟随主题明暗：浅色主题下用浅色底，保证深色文字可读
    val darkTheme = fallback.luminance() < 0.5f
    // 同步读取缓存：命中时本帧直接就是最终色。
    // 之前用 produceState 的 initialValue，key 变化只会重启协程而不会重置已有值，
    // 切换海报时会先显示上一张的颜色再异步刷新，看起来就是一瞬闪烁渐变。
    var color by remember(pic, darkTheme) {
        mutableStateOf(peekPosterSurfaceColor(pic, darkTheme))
    }
    LaunchedEffect(pic, darkTheme) {
        val cached = peekPosterSurfaceColor(pic, darkTheme)
        if (cached != null) {
            color = cached
            return@LaunchedEffect
        }
        if (!pic.isNullOrBlank()) {
            color = samplePosterSurfaceColor(context, pic, darkTheme) ?: fallback
        }
    }
    return color ?: fallback
}

/** 豆瓣海报改取大图，沉浸背景不因缩略图发虚 */
private fun immersivePicUrl(raw: String?): String? = raw
    ?.replace("/s_ratio_poster/", "/l_ratio_poster/")
    ?.replace("/m_ratio_poster/", "/l_ratio_poster/")

/**
 * 沉浸式背景：
 * - [posterAlpha] <= 0：纯取色底（竖屏首页 Hero 下方使用）；
 * - [posterAlpha] > 0：直接展示当前影片海报，不再叠加取色层，
 *   仅在底部用黑色渐变保证文字可读。
 *
 * @param color 已知的取色结果时可传入，避免重复采样
 */
@Composable
fun PolarisImmersiveBackdrop(
    pic: String? = null,
    color: Color? = null,
    posterAlpha: Float = 0f,
    // 首页 Hero 切换要求瞬间同步，传 false 时直接使用目标色
    animateColor: Boolean = true,
    modifier: Modifier = Modifier,
) {
    if (posterAlpha > 0f) {
        // 详情页：清晰海报铺满，底部渐变提升文字可读性；
        // 渐变颜色跟随主题明暗，浅色主题用白色渐变，避免深色文字压在黑底上看不清。
        val darkTheme = MaterialTheme.colorScheme.background.luminance() < 0.5f
        val fade = if (darkTheme) Color.Black else Color.White
        Box(modifier.fillMaxSize().background(fade).clipToBounds()) {
            if (!pic.isNullOrBlank()) {
                PolarisAsyncImage(
                    url = immersivePicUrl(pic),
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize().graphicsLayer { alpha = posterAlpha },
                )
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.verticalGradient(
                                0f to Color.Transparent,
                                0.35f to fade.copy(alpha = 0.10f),
                                0.58f to fade.copy(alpha = 0.55f),
                                0.78f to fade.copy(alpha = 0.80f),
                                1f to fade.copy(alpha = 0.92f),
                            )
                        ),
                )
            }
        }
        return
    }

    // 已传入取色结果时不再重复采样（pic 变化也会触发额外解码，造成 Hero 切换掉帧）
    val sampled = rememberPosterSurfaceColor(if (color == null) pic else null)
    val target = color ?: sampled
    // 不需要过渡时直接使用目标色，避免逐帧启动颜色动画造成额外重组与掉帧
    val background = if (animateColor) {
        animateColorAsState(
            targetValue = target,
            animationSpec = tween(220, easing = FastOutSlowInEasing),
            label = "posterSurfaceColor",
        ).value
    } else {
        target
    }
    Box(modifier.fillMaxSize().background(background).clipToBounds())
}
