package com.tvbox.kotlin.core.design.window

import android.content.res.Resources
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import com.tvbox.kotlin.core.common.util.DeviceUtils

/** 宽度断点，所有页面布局决策统一依赖该枚举 */
enum class PolarisWindowSize {
    /** < 600dp：手机竖屏 / 分屏窄窗 */
    Compact,

    /** 600–839dp：竖屏平板 */
    Medium,

    /** >= 840dp：电视、横屏平板 */
    Expanded,
}

val LocalWindowSize = staticCompositionLocalOf { PolarisWindowSize.Expanded }

/**
 * 按设备真实形态提供断点。
 *
 * 关键约束：竖屏必须返回 Compact。
 * AutoSize 会改写应用 density，使 configuration.screenWidthDp 恒为设计宽（1280dp），
 * 仅按配置宽度判断会把手机/平板竖屏误判为 Expanded，旋转后仍渲染横屏布局。
 * 因此方向判断直接使用窗口真实像素尺寸（[LocalWindowInfo.containerSize]，不受 density 影响），
 * 竖屏直接走紧凑布局；横屏再用「像素宽 / 系统原始 density」区分手机横屏与电视/大屏。
 */
@Composable
fun ProvideWindowSize(content: @Composable () -> Unit) {
    val containerSize = LocalWindowInfo.current.containerSize
    val configuration = LocalConfiguration.current
    val density = LocalDensity.current.density
    val isTv = DeviceUtils.isTvDevice(LocalContext.current)
    val size = remember(containerSize, configuration.screenWidthDp, configuration.screenHeightDp, density, isTv) {
        // 优先使用窗口真实像素：配置宽高可能已被 AutoSize 改写，像素尺寸始终代表物理方向
        val hasContainer = containerSize.width > 0 && containerSize.height > 0
        val portrait = if (hasContainer) {
            containerSize.width < containerSize.height
        } else {
            configuration.screenWidthDp < configuration.screenHeightDp
        }
        if (!isTv && portrait) {
            PolarisWindowSize.Compact
        } else {
            val physicalWidthPx = if (hasContainer) {
                containerSize.width.toFloat()
            } else {
                configuration.screenWidthDp * density
            }
            val systemDensity = Resources.getSystem().displayMetrics.density
            val realWidthDp = if (systemDensity > 0f) {
                physicalWidthPx / systemDensity
            } else {
                configuration.screenWidthDp.toFloat()
            }
            when {
                realWidthDp < 600f -> PolarisWindowSize.Compact
                realWidthDp < 840f -> PolarisWindowSize.Medium
                else -> PolarisWindowSize.Expanded
            }
        }
    }
    CompositionLocalProvider(LocalWindowSize provides size, content = content)
}

/** 是否适合展示侧边导航（电视/横屏平板） */
val isSideNavigation: Boolean
    @Composable get() = LocalWindowSize.current != PolarisWindowSize.Compact
