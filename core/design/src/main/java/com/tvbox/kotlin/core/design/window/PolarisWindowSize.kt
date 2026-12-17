package com.tvbox.kotlin.core.design.window

import android.content.pm.PackageManager
import android.content.res.Configuration
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.unit.Density
import com.tvbox.kotlin.core.design.theme.AppTextScale
import kotlin.math.abs
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * 宽度断点：按窗口最短边（dp）与输入方式划分，决定设计基准宽与网格列数。
 */
enum class PolarisWindowSize {
    /** 竖屏 / 分屏窄窗 */
    Compact,

    /** 手机横屏：短边不足 600dp，用更窄画布让元素相对放大 */
    Medium,

    /** 平板横屏与电视：大屏或远距离观看，保持 1280 画布 */
    Expanded,
}

/**
 * 竖屏设计基准宽：设计稿按 720×1280 绘制，但手机竖屏的逻辑宽度普遍在 360–430dp，
 * 直接沿用 720 会让字号、间距、卡片在整屏中的占比偏小，故折算为 420dp 作为竖屏基准。
 */
const val PORTRAIT_DESIGN_WIDTH_DP = 420f

/**
 * 手机横屏设计基准宽：6.x 寸手机横屏逻辑宽约 780–950dp，
 * 沿用 1280 画布会让正文只有 1.5mm 左近而难以辨认，故单独收窄到 1024dp。
 */
const val MEDIUM_DESIGN_WIDTH_DP = 1024f

/** 横屏设计基准宽：平板与电视按 1280 逻辑宽的设计稿排版 */
const val LANDSCAPE_DESIGN_WIDTH_DP = 1280f

/** 设计稿标注竖屏宽：vs_xx / ts_xx 与 polarisVs 数值按 720 宽竖屏、1280×720 横屏标注 */
const val DRAFT_PORTRAIT_WIDTH_DP = 720f

/** 设计稿标注横屏高：1280×720 的 16:9 参考高，非 16:9 屏按宽高几何平均缩放 */
const val DRAFT_LANDSCAPE_HEIGHT_DP = 720f

/** 手机与平板的短边分界：低于该值视为手机横屏 */
private const val PHONE_SHORT_SIDE_DP = 600f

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
 * 横屏最大放大倍数：逻辑宽超过设计基准的设备允许等比放大，
 * 保证画布始终等于设计基准，元素占屏比例与设计稿一致。
 */
private const val LANDSCAPE_MAX_ZOOM = 1.5f

/** 横屏画布的最小可用高度：窗口过扁（分屏、超宽比例）时回退缩放，避免一屏只剩半行内容 */
private const val MIN_LANDSCAPE_CANVAS_HEIGHT_DP = 400f

/**
 * 横屏字号兜底下限：缩放后字号仍低于该等效倍率时补齐差额，
 * 保证窄窗口里正文不低于可读尺寸；上限避免与用户档位叠加后撑破固定行高。
 */
private const val LANDSCAPE_TEXT_FLOOR_ZOOM = 0.85f
private const val TEXT_SCALE_MAX = 1.3f

val LocalWindowSize = staticCompositionLocalOf { PolarisWindowSize.Expanded }

/** 当前档位的横屏设计基准宽 */
fun PolarisWindowSize.landscapeDesignWidth(): Float =
    if (this == PolarisWindowSize.Medium) MEDIUM_DESIGN_WIDTH_DP else LANDSCAPE_DESIGN_WIDTH_DP

/**
 * View 层读取的设计基准快照：Compose 侧 [ProvideWindowSize] 写入，
 * View 层（播放器控制层、Toast）按同一档位换算像素。
 *
 * 仅全屏窗口的 [ProvideWindowSize] 可写入；非全屏弹窗窗口若也写入会污染页面档位。
 */
object PolarisDesignSpec {

    @Volatile
    var windowSize: PolarisWindowSize = PolarisWindowSize.Expanded
        private set

    fun update(size: PolarisWindowSize) {
        windowSize = size
    }

    /** 当前横屏画布宽（竖屏仍按 720 设计稿宽折算） */
    fun landscapeDesignWidth(): Float = windowSize.landscapeDesignWidth()
}

/**
 * 按设备真实形态提供断点，并统一折算设计基准密度。
 *
 * 方向判断直接使用窗口真实像素尺寸（[LocalWindowInfo.containerSize]，不受 density 影响），
 * 竖屏走紧凑布局；横屏再按输入方式与最短边区分手机与平板/电视。
 *
 * 竖屏密度折算：Compose 使用系统原始密度，相同的 dp 值在逻辑宽不等于设计基准时会整体偏小或偏大。
 * 这里按 [PORTRAIT_DESIGN_WIDTH_DP] 反算密度并同步缩放 [Configuration] 的逻辑宽高，
 * 让字号/间距与屏宽的比例在不同分辨率、不同密度设备上保持一致，同时避免基于 screenHeightDp
 * 的比例尺寸被密度二次缩放（640dpi 等非标准密度设备因此不再偏大）。
 *
 * 横屏同理会折算到当前档位的画布宽：[PolarisWindowSize.Medium]（手机横屏）用 1024dp，
 * [PolarisWindowSize.Expanded]（平板/电视）用 1280dp。手机横屏若沿用 1280 画布，
 * 6.x 寸屏上正文仅约 1.5mm，故单独收窄基准放大元素。
 */
@Composable
fun ProvideWindowSize(content: @Composable () -> Unit) {
    val context = LocalContext.current
    // 字号档位首次从偏好读取，避免首帧按标准档位渲染后再跳变
    remember { AppTextScale.ensureLoaded(context) }
    val containerSize = LocalWindowInfo.current.containerSize
    val configuration = LocalConfiguration.current
    val density = LocalDensity.current
    val hasContainer = containerSize.width > 0 && containerSize.height > 0
    val hasConfig = configuration.screenWidthDp > 0 && configuration.screenHeightDp > 0
    // 方向切换瞬间（如播放器退出全屏）窗口容器尺寸仍停在旧方向且不会立即刷新，
    // 此处与系统配置的方向矛盾时以配置为准，否则整页会继续按横屏排版
    val directionConflict = hasContainer && hasConfig &&
        (containerSize.width < containerSize.height) !=
        (configuration.screenWidthDp < configuration.screenHeightDp)
    // 电视与触摸屏共存的双端判定：uiMode 为电视、具备 Leanback（电视/盒子标配）或无触摸能力，
    // 都按大屏处理，避免 1080p 电视 960×540dp 的短边被误判为手机横屏
    val isTelevision = remember(context) {
        val uiType = context.resources.configuration.uiMode and Configuration.UI_MODE_TYPE_MASK
        uiType == Configuration.UI_MODE_TYPE_TELEVISION ||
            context.packageManager.hasSystemFeature(PackageManager.FEATURE_LEANBACK) ||
            !context.packageManager.hasSystemFeature(PackageManager.FEATURE_TOUCHSCREEN)
    }
    val size = remember(
        containerSize,
        configuration.screenWidthDp,
        configuration.screenHeightDp,
        density.density,
        isTelevision,
    ) {
        val useContainer = hasContainer && !directionConflict
        val portrait = if (useContainer) {
            containerSize.width < containerSize.height
        } else {
            configuration.screenWidthDp < configuration.screenHeightDp
        }
        if (portrait) {
            PolarisWindowSize.Compact
        } else {
            val widthPx = if (useContainer) {
                containerSize.width.toFloat()
            } else {
                configuration.screenWidthDp * density.density
            }
            val heightPx = if (useContainer) {
                containerSize.height.toFloat()
            } else {
                configuration.screenHeightDp * density.density
            }
            val shortSideDp = if (density.density > 0f) {
                min(widthPx, heightPx) / density.density
            } else {
                0f
            }
            when {
                isTelevision || shortSideDp >= PHONE_SHORT_SIDE_DP -> PolarisWindowSize.Expanded
                else -> PolarisWindowSize.Medium
            }
        }
    }
    val zoom = remember(
        size,
        hasContainer,
        containerSize,
        configuration.screenWidthDp,
        configuration.screenHeightDp,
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
            val heightPx = if (hasContainer && !directionConflict) {
                containerSize.height.toFloat()
            } else {
                configuration.screenHeightDp * density.density
            }
            // 逻辑宽 = 像素宽 / 应用密度；各档分别折算到自己的设计基准，
            // 否则手机横屏会停留在物理 dp（如 640dp）而按大画布渲染，元素被整体缩小
            val logicalWidthDp = widthPx / density.density
            val logicalHeightDp = heightPx / density.density
            if (size == PolarisWindowSize.Compact) {
                (logicalWidthDp / PORTRAIT_DESIGN_WIDTH_DP)
                    .coerceIn(PORTRAIT_MIN_ZOOM, PORTRAIT_MAX_ZOOM)
            } else {
                val baseZoom = logicalWidthDp / size.landscapeDesignWidth()
                // 超扁窗口（分屏、超宽比例）按宽度折算会把纵向内容挤到一屏只剩半行，
                // 此处用画布最小高度反推上限兜底
                val heightCap = if (logicalHeightDp > 0f) {
                    logicalHeightDp / MIN_LANDSCAPE_CANVAS_HEIGHT_DP
                } else {
                    LANDSCAPE_MAX_ZOOM
                }
                min(baseZoom, heightCap)
                    .coerceIn(LANDSCAPE_MIN_ZOOM, LANDSCAPE_MAX_ZOOM)
            }
        }
    }
    // 字号系数独立于布局缩放：只影响 sp 换算，不改变 dp 排布；
    // 竖屏只取半档增强（单排按钮等固定布局宽度紧），横屏全量生效
    val textScale = AppTextScale.effectiveScale(size == PolarisWindowSize.Compact)
    val effectiveTextScale = remember(textScale, zoom, size) {
        if (size == PolarisWindowSize.Compact || zoom >= LANDSCAPE_TEXT_FLOOR_ZOOM) {
            textScale
        } else {
            (textScale * LANDSCAPE_TEXT_FLOOR_ZOOM / zoom).coerceAtMost(TEXT_SCALE_MAX)
        }
    }
    // 始终保持同一组 CompositionLocal 槽位：竖屏缩放与横屏不缩放若走不同代码分支，
    // 旋转时 Compose 会判定内容调用点变化而重建整棵子树（AndroidView 宿主被重建，
    // 详情页预览 Fragment 仍挂在旧容器上，表现为全屏黑屏、返回后小窗消失）。
    val scaled = abs(zoom - 1f) >= 0.001f
    val textScaled = abs(effectiveTextScale - 1f) >= 0.001f
    val effectiveDensity = remember(density, zoom, effectiveTextScale) {
        if (!scaled && !textScaled) {
            density
        } else {
            // fontScale 保留系统字体缩放，再叠加应用内字号档位，实现"字号可独立调整"
            Density(density.density * zoom, density.fontScale * effectiveTextScale)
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
    // View 层（播放器控制层、Toast）不含 Compose 上下文，需要同步档位快照才能用同一画布宽换算
    SideEffect { PolarisDesignSpec.update(size) }
    CompositionLocalProvider(
        LocalWindowSize provides size,
        LocalDensity provides effectiveDensity,
        LocalConfiguration provides effectiveConfiguration,
        content = content,
    )
}

/** 是否适合展示侧边导航（电视/横屏平板/手机横屏） */
val isSideNavigation: Boolean
    @Composable get() = LocalWindowSize.current != PolarisWindowSize.Compact
