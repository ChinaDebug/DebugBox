package com.tvbox.kotlin.core.design.scaffold

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.os.Build
import android.view.View
import android.view.ViewTreeObserver
import android.view.WindowManager
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import com.tvbox.kotlin.core.common.util.DeviceUtils
import com.tvbox.kotlin.core.design.component.PolarisBackground

/**
 * 应用壳：背景 + 顶栏 + 侧栏/底栏 + 内容区。
 *
 * 系统栏策略：
 * - 横屏/TV：隐藏状态栏与导航栏，保持全屏观感；
 * - 竖屏：保留沉浸式状态栏（透明、内容避让），同时保留底部导航栏。
 *
 * 页面禁止自行操作 WindowInsetsController，统一由本组件负责。
 */
@Composable
fun PolarisScaffold(
    modifier: Modifier = Modifier,
    isTv: Boolean = DeviceUtils.isTvDevice(LocalContext.current),
    topBar: @Composable () -> Unit = {},
    sideRail: @Composable () -> Unit = {},
    bottomBar: @Composable () -> Unit = {},
    // 底部导航悬浮在内容之上（液态玻璃胶囊），内容延伸至屏幕底部
    floatingBottomBar: Boolean = false,
    backdrop: (@Composable androidx.compose.foundation.layout.BoxScope.() -> Unit)? = null,
    // 顶栏悬浮在内容之上且内容延伸至状态栏：用于竖屏沉浸式 Hero 背景
    edgeToEdgeTop: Boolean = false,
    content: @Composable () -> Unit,
) {
    ApplySystemBars(isTv)
    // 旧系统会把全屏窗口的 systemBars insets 置零，这里补上状态栏高度兜底
    val statusBarFallback = WindowInsets(0, legacyStatusBarHeightPx(), 0, 0)
    val statusBarsInsets = WindowInsets.statusBars.union(statusBarFallback)
    val systemBarsInsets = WindowInsets.systemBars.union(statusBarFallback)
    PolarisBackground(modifier = modifier, backdrop = backdrop) {
        if (edgeToEdgeTop) {
            Box(modifier = Modifier.fillMaxSize()) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .windowInsetsPadding(
                            // 悬浮底栏时内容延伸至屏幕底部（胶囊浮在内容之上），否则避让底部系统栏
                            if (floatingBottomBar) {
                                systemBarsInsets.only(WindowInsetsSides.Horizontal)
                            } else {
                                systemBarsInsets.only(
                                    WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom
                                )
                            }
                        ),
                ) {
                    Row(modifier = Modifier.weight(1f)) {
                        sideRail()
                        Box(modifier = Modifier.weight(1f)) {
                            content()
                        }
                    }
                    if (!floatingBottomBar) bottomBar()
                }
                if (floatingBottomBar) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .fillMaxWidth()
                            .windowInsetsPadding(
                                systemBarsInsets.only(WindowInsetsSides.Bottom)
                            ),
                    ) {
                        bottomBar()
                    }
                }
                // 顶栏悬浮，状态栏区域由 Hero 背景贯穿
                Box(
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .fillMaxWidth()
                        .windowInsetsPadding(statusBarsInsets),
                ) {
                    topBar()
                }
            }
        } else {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .windowInsetsPadding(systemBarsInsets),
            ) {
                topBar()
                Row(modifier = Modifier.weight(1f)) {
                    sideRail()
                    Box(modifier = Modifier.weight(1f)) {
                        content()
                    }
                }
                bottomBar()
            }
        }
    }
}

@Composable
private fun ApplySystemBars(isTv: Boolean) {
    val view = LocalView.current
    val context = LocalContext.current
    val configuration = LocalConfiguration.current
    val landscape = configuration.screenWidthDp >= configuration.screenHeightDp
    // 浅色主题下状态栏/导航栏图标改为深色，保证可见
    val lightIcons = MaterialTheme.colorScheme.onBackground.luminance() < 0.5f
    DisposableEffect(isTv, landscape, lightIcons) {
        if (view.isInEditMode) return@DisposableEffect onDispose { }
        val activity = context.findActivity() ?: return@DisposableEffect onDispose { }
        val window = activity.window
        val hide = isTv || landscape
        val apply = { applyPolarisSystemBars(window, hide, lightIcons) }
        apply()
        // 窗口尚未获得焦点时下发的系统栏请求会被系统丢弃（横屏状态栏仍显示且是黑底），
        // 在窗口获得焦点后重新应用一次，保证真正隐藏
        val listener = ViewTreeObserver.OnWindowFocusChangeListener { hasFocus ->
            if (hasFocus) apply()
        }
        view.viewTreeObserver.addOnWindowFocusChangeListener(listener)
        onDispose {
            runCatching { view.viewTreeObserver.removeOnWindowFocusChangeListener(listener) }
        }
    }
}

/**
 * 旧系统状态栏高度兜底（px）。
 *
 * Android 10 及以下窗口声明了 FLAG_LAYOUT_IN_SCREEN 时，系统会把 systemBars insets 置零，
 * Compose 的 statusBars/systemBars 因此无法避让状态栏；此时回退到 stable inset 与系统资源高度。
 * 仅在竖屏且状态栏可见时返回非零值，横屏/TV 全屏不需要避让。
 */
@Composable
fun legacyStatusBarHeightPx(): Int {
    val view = LocalView.current
    val context = LocalContext.current
    val configuration = LocalConfiguration.current
    val density = LocalDensity.current
    if (view.isInEditMode) return 0
    if (configuration.screenWidthDp >= configuration.screenHeightDp) return 0
    if (WindowInsets.statusBars.getTop(density) > 0) return 0
    return remember(context, view, configuration) { resolveStatusBarHeightPx(context, view) }
}

@Suppress("DEPRECATION")
private fun resolveStatusBarHeightPx(context: Context, view: View): Int {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) return 0
    val window = context.findActivity()?.window
    val fullscreen = window != null &&
        ((window.attributes.flags and WindowManager.LayoutParams.FLAG_FULLSCREEN) != 0 ||
            (window.decorView.systemUiVisibility and View.SYSTEM_UI_FLAG_FULLSCREEN) != 0)
    if (fullscreen) return 0
    val stable = view.rootWindowInsets?.stableInsetTop ?: 0
    if (stable > 0) return stable
    val id = context.resources.getIdentifier("status_bar_height", "dimen", "android")
    return if (id > 0) context.resources.getDimensionPixelSize(id) else 0
}

/**
 * 统一系统栏策略：横屏/TV 隐藏状态栏与导航栏，竖屏保留透明沉浸式状态栏。
 *
 * 仅调用 WindowInsetsController.hide() 在部分系统（如 Android 14 平板）上会因窗口
 * 尚未获得焦点而被丢弃，表现为横屏状态栏仍然显示且为黑色背景；
 * 这里同时写入 DecorView 的 systemUiVisibility（窗口级持久请求）作为兜底。
 */
fun applyPolarisSystemBars(window: android.view.Window, hide: Boolean, lightIcons: Boolean) {
    val decor = window.decorView
    val controller = WindowCompat.getInsetsController(window, decor)
    controller.isAppearanceLightStatusBars = lightIcons
    controller.isAppearanceLightNavigationBars = lightIcons
    controller.systemBarsBehavior =
        WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
    @Suppress("DEPRECATION")
    val current = decor.systemUiVisibility
    if (hide) {
        window.addFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN)
        controller.hide(WindowInsetsCompat.Type.statusBars())
        controller.hide(WindowInsetsCompat.Type.navigationBars())
        @Suppress("DEPRECATION")
        decor.systemUiVisibility = current or
            android.view.View.SYSTEM_UI_FLAG_LAYOUT_STABLE or
            android.view.View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN or
            android.view.View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION or
            android.view.View.SYSTEM_UI_FLAG_FULLSCREEN or
            android.view.View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or
            android.view.View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
    } else {
        // 竖屏沉浸式：保留透明状态栏与底部导航栏，内容由 insets 避让
        window.clearFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN)
        controller.show(WindowInsetsCompat.Type.statusBars())
        controller.show(WindowInsetsCompat.Type.navigationBars())
        @Suppress("DEPRECATION")
        decor.systemUiVisibility = current and
            (android.view.View.SYSTEM_UI_FLAG_FULLSCREEN or
                android.view.View.SYSTEM_UI_FLAG_HIDE_NAVIGATION).inv()
    }
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}
