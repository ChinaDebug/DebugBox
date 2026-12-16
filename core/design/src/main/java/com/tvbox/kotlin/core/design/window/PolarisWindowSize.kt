package com.tvbox.kotlin.core.design.window

import android.content.res.Configuration
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.unit.Density
import com.tvbox.kotlin.core.design.theme.AppTextScale
import kotlin.math.abs
import kotlin.math.roundToInt

/** 宽度断点，所有页面布局决策统一依赖该枚举（电视与手机横屏共用） */
enum class PolarisWindowSize {
    /** 竖屏 / 分屏窄窗 */
    Compact,

    /** 横屏手机、平板与电视 */
    Expanded,
}

/**
 * 竖屏设计基准宽：设计稿按 720×1280 绘制，但手机竖屏的逻辑宽度普遍在 360–430dp，
 * 直接沿用 720 会让字号、间距、卡片在整屏中的占比偏小，故折算为 420dp 作为竖屏基准。
 */
const val PORTRAIT_DESIGN_WIDTH_DP = 420f

/** 横屏设计基准宽：横屏界面按 1280 逻辑宽的设计稿排版 */
const val LANDSCAPE_DESIGN_WIDTH_DP = 1280f

/**
 * 竖屏最小缩放：逻辑宽小于设计基准（高 DPI 小屏，如 640dpi 的 360dp 宽）时同步缩小，
 * 否则固定 dp 会按设计稿铺满半屏，元素反而偏大。
 */
private const val PORTRAIT_MIN_ZOOM = 0.75f

/** 竖屏最大放大倍数：超宽竖屏（平板/折叠屏展开）封顶，避免元素过度膨胀 */
private const val PORTRAIT_MAX_ZOOM = 1.7f

/** 横屏最小缩小倍数：仅收敛，不放大，避免布局被二次拉伸 */
private const val LANDSCAPE_MIN_ZOOM = 0.3f

/**
 * 横屏最大放大倍数：逻辑宽超过 1280dp 的设备（4K 电视、超宽屏手机）允许等比放大，
 * 保证画布始终是 1280dp，元素占屏比例与设计稿一致。
 */
private const val LANDSCAPE_MAX_ZOOM = 1.5f

val LocalWindowSize = staticCompositionLocalOf { PolarisWindowSize.Expanded }

/**
 * 按设备真实形态提供断点，并统一折算设计基准密度（手机与电视同一套）。
 *
 * 方向判断直接使用窗口真实像素尺寸（[LocalWindowInfo.containerSize]，不受 density 影响），
 * 竖屏走紧凑布局，横屏（含电视）走扩展布局，不再按物理 dp 区分电视与大屏。
 *
 * 竖屏密度折算：Compose 使用系统原始密度，相同的 dp 值在逻辑宽不等于设计基准时会整体偏小或偏大。
 * 这里按 [PORTRAIT_DESIGN_WIDTH_DP] 反算密度并同步缩放 [Configuration] 的逻辑宽高，
 * 让字号/间距与屏宽的比例在不同分辨率、不同密度设备上保持一致，同时避免基于 screenHeightDp
 * 的比例尺寸被密度二次缩放（640dpi 等非标准密度设备因此不再偏大）。
 *
 * 横屏同理会折算到 [LANDSCAPE_DESIGN_WIDTH_DP]：电视（1080p 逻辑宽约 960dp）与手机横屏
 * （约 640dp）都折算到同一 1280dp 画布，元素占屏比例一致；电视同时支持遥控与触摸，
 * 布局断点与手机横屏保持一致即可，无需第二套基准。
 */
@Composable
fun ProvideWindowSize(content: @Composable () -> Unit) {
    val context = LocalContext.current
    // 字号档位首次从偏好读取，避免首帧按标准档位渲染后再跳变
    remember { AppTextScale.ensureLoaded(context) }
    val containerSize = LocalWindowInfo.current.containerSize
    val configuration = LocalConfiguration.current
    // 字号系数独立于布局缩放：只影响 sp 换算，不改变 dp 排布；
    // 竖屏只取半档增强（单排按钮等固定布局宽度紧），横屏全量生效
    val textScale = AppTextScale.effectiveScale(AppTextScale.isPortrait(configuration))
    val density = LocalDensity.current
    val hasContainer = containerSize.width > 0 && containerSize.height > 0
    val hasConfig = configuration.screenWidthDp > 0 && configuration.screenHeightDp > 0
    // 方向切换瞬间（如播放器退出全屏）窗口容器尺寸仍停在旧方向且不会立即刷新，
    // 此处与系统配置的方向矛盾时以配置为准，否则整页会继续按横屏排版
    val directionConflict = hasContainer && hasConfig &&
        (containerSize.width < containerSize.height) !=
        (configuration.screenWidthDp < configuration.screenHeightDp)
    val size = remember(
        containerSize,
        configuration.screenWidthDp,
        configuration.screenHeightDp,
        density.density,
    ) {
        // 优先使用窗口真实像素：像素尺寸始终代表物理方向，配置宽高可能被密度折算影响
        val portrait = if (hasContainer && !directionConflict) {
            containerSize.width < containerSize.height
        } else {
            configuration.screenWidthDp < configuration.screenHeightDp
        }
        // 电视与手机横屏共用一套判断：竖屏紧凑、横屏扩展。
        // 双端 UI 同源且同时支持遥控与触摸，不再为电视单独按物理 dp 划断点，避免两套基准。
        if (portrait) PolarisWindowSize.Compact else PolarisWindowSize.Expanded
    }
    val zoom = remember(
        size,
        hasContainer,
        containerSize,
        configuration.screenWidthDp,
        density.density,
    ) {
        if (density.density <= 0f) {
            1f
        } else {
            val widthPx = if (hasContainer && !directionConflict) {
                containerSize.width.toFloat()
            } else {
                configuration.screenWidthDp * density.density
            }
            // 逻辑宽 = 像素宽 / 应用密度；两个方向分别折算到各自设计基准，
            // 否则高 DPI 手机的横屏会停留在物理 dp（如 640dp）而按 1280 设计稿渲染，元素被整体放大
            val logicalWidthDp = widthPx / density.density
            if (size == PolarisWindowSize.Compact) {
                (logicalWidthDp / PORTRAIT_DESIGN_WIDTH_DP).coerceIn(PORTRAIT_MIN_ZOOM, PORTRAIT_MAX_ZOOM)
            } else {
                // 横屏（含电视）统一折算到 1280 设计宽：1080p 电视逻辑宽约 960dp → 0.75，
                // 手机横屏约 640dp → 0.5，画布都是 1280dp，元素占屏比例一致
                (logicalWidthDp / LANDSCAPE_DESIGN_WIDTH_DP).coerceIn(LANDSCAPE_MIN_ZOOM, LANDSCAPE_MAX_ZOOM)
            }
        }
    }
    // 始终保持同一组 CompositionLocal 槽位：竖屏缩放与横屏不缩放若走不同代码分支，
    // 旋转时 Compose 会判定内容调用点变化而重建整棵子树（AndroidView 宿主被重建，
    // 详情页预览 Fragment 仍挂在旧容器上，表现为全屏黑屏、返回后小窗消失）。
    val scaled = abs(zoom - 1f) >= 0.001f
    val textScaled = abs(textScale - 1f) >= 0.001f
    val effectiveDensity = remember(density, zoom, textScale) {
        if (!scaled && !textScaled) {
            density
        } else {
            // fontScale 保留系统字体缩放，再叠加应用内字号档位，实现"字号可独立调整"
            Density(density.density * zoom, density.fontScale * textScale)
        }
    }
    val effectiveConfiguration = remember(configuration, zoom) {
        if (!scaled) {
            configuration
        } else {
            Configuration(configuration).apply {
                screenWidthDp = (configuration.screenWidthDp / zoom).roundToInt()
                screenHeightDp = (configuration.screenHeightDp / zoom).roundToInt()
                smallestScreenWidthDp = (configuration.smallestScreenWidthDp / zoom).roundToInt()
                densityDpi = (configuration.densityDpi * zoom).roundToInt()
            }
        }
    }
    CompositionLocalProvider(
        LocalWindowSize provides size,
        LocalDensity provides effectiveDensity,
        LocalConfiguration provides effectiveConfiguration,
        content = content,
    )
}

/** 是否适合展示侧边导航（电视/横屏平板） */
val isSideNavigation: Boolean
    @Composable get() = LocalWindowSize.current != PolarisWindowSize.Compact
