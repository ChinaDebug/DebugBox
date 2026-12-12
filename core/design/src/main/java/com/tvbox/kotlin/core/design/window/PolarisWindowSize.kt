package com.tvbox.kotlin.core.design.window

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.platform.LocalConfiguration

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
 * 按当前窗口宽度提供断点。
 * 使用 LocalConfiguration 而非 Display.width，保证分屏/自由窗口下取值正确。
 */
@Composable
fun ProvideWindowSize(content: @Composable () -> Unit) {
    val widthDp = LocalConfiguration.current.screenWidthDp
    val size = when {
        widthDp < 600 -> PolarisWindowSize.Compact
        widthDp < 840 -> PolarisWindowSize.Medium
        else -> PolarisWindowSize.Expanded
    }
    CompositionLocalProvider(LocalWindowSize provides size, content = content)
}

/** 是否适合展示侧边导航（电视/横屏平板） */
val isSideNavigation: Boolean
    @Composable get() = LocalWindowSize.current != PolarisWindowSize.Compact
