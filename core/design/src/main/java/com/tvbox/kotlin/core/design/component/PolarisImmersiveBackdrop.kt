package com.tvbox.kotlin.core.design.component

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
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
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext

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
 * - [posterAlpha] > 0：海报铺满，底部按海报主色渐隐到同色底，与首页 Hero 的收边方式一致。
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
        // 海报铺满，底部按海报主色渐隐，与首页 Hero 的收边方式保持一致
        val surface = color ?: rememberPosterSurfaceColor(pic)
        val backdrop = if (animateColor) {
            animateColorAsState(
                targetValue = surface,
                animationSpec = tween(220, easing = FastOutSlowInEasing),
                label = "backdropFade",
            ).value
        } else {
            surface
        }
        Box(modifier.fillMaxSize().background(backdrop).clipToBounds()) {
            if (!pic.isNullOrBlank()) {
                PolarisAsyncImage(
                    url = immersivePicUrl(pic),
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer { alpha = posterAlpha },
                )
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.verticalGradient(
                                0.42f to Color.Transparent,
                                0.52f to backdrop.copy(alpha = 0.30f),
                                0.62f to backdrop.copy(alpha = 0.55f),
                                0.72f to backdrop.copy(alpha = 0.74f),
                                0.84f to backdrop.copy(alpha = 0.90f),
                                0.94f to backdrop.copy(alpha = 0.97f),
                                1f to backdrop,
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

/**
 * 竖屏快照页的虚化背景（历史/收藏/文件/直播/设置/搜索）：
 * 首页 Hero 海报一次性高斯模糊后铺满，叠加取色罩与底部收边，与首页背景同源取色。
 * 绘制的是静态位图，模糊只在解码时做一次，不产生逐帧开销。
 */
@Composable
fun PolarisBlurredPosterBackdrop(
    pic: String?,
    color: Color,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    var blurred by remember(pic) { mutableStateOf(peekBlurredPoster(pic)) }
    LaunchedEffect(pic) {
        if (pic.isNullOrBlank()) return@LaunchedEffect
        blurred = loadBlurredPoster(context, pic)
    }
    Box(modifier.fillMaxSize().background(color).clipToBounds()) {
        val image = blurred
        if (image != null) {
            Image(
                bitmap = image,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
            // 取色罩压平虚化图的明暗对比，保证页面文字与面板可读
            Box(Modifier.fillMaxSize().background(color.copy(alpha = 0.35f)))
            // 底部收边：与首页 Hero 一致的竖向渐隐，落到取色底
            Box(
                Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            0f to Color.Transparent,
                            0.55f to color.copy(alpha = 0.30f),
                            0.80f to color.copy(alpha = 0.70f),
                            1f to color,
                        )
                    ),
            )
        }
    }
}
