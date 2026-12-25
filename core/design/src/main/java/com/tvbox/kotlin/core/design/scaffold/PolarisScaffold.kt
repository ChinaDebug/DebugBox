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
import androidx.compose.foundation.layout.displayCutout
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.core.view.ViewCompat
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
    // 横屏内容区自身的水平留白：避让挖孔时会先扣除这部分，避免安全区与页面留白叠加
    landscapeSideTrim: Dp = 0.dp,
    content: @Composable () -> Unit,
) {
    ApplySystemBars(isTv)
    val configuration = LocalConfiguration.current
    val landscape = configuration.screenWidthDp >= configuration.screenHeightDp
    // 横屏/TV 已隐藏系统栏，部分设备仍会返回隐藏前的 inset，继续避让会让内容整体下移
    val hideSystemBars = isTv || landscape
    // 旧系统会把全屏窗口的 systemBars insets 置零，这里补上状态栏高度兜底
    val statusBarFallback = WindowInsets(0, legacyStatusBarHeightPx(), 0, 0)
    // 移动端需要为挖孔预留空间：横屏挖孔在左右短边，竖屏在顶部状态栏附近；
    // TV 无挖孔，保持原有全屏设计不做任何避让
    val cutoutInsets = if (isTv) WindowInsets(0) else WindowInsets.displayCutout
    val density = LocalDensity.current
    val layoutDirection = LocalLayoutDirection.current
    // 横屏系统栏已隐藏，只避让左右挖孔；内容区自身已有水平留白，
    // 先扣除这部分再避让，避免安全区与留白叠加导致内容离屏幕边缘过远
    val landscapeSideInsets = if (isTv) {
        WindowInsets(0)
    } else {
        val trim = with(density) { landscapeSideTrim.roundToPx() }
        val horizontalCutout = cutoutInsets.only(WindowInsetsSides.Horizontal)
        WindowInsets(
            left = (horizontalCutout.getLeft(density, layoutDirection) - trim).coerceAtLeast(0),
            top = 0,
            right = (horizontalCutout.getRight(density, layoutDirection) - trim).coerceAtLeast(0),
            bottom = 0,
        )
    }
    val statusBarsInsets = if (hideSystemBars) {
        landscapeSideInsets
    } else {
        WindowInsets.statusBars.union(cutoutInsets).union(statusBarFallback)
    }
    val systemBarsInsets = if (hideSystemBars) {
        landscapeSideInsets
    } else {
        WindowInsets.systemBars.union(cutoutInsets).union(statusBarFallback)
    }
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
        // Android 9 及以下：系统恢复状态栏时会清掉 FULLSCREEN 标志，立即补回，避免看到状态栏
        var legacyListener: View.OnSystemUiVisibilityChangeListener? = null
        if (hide && Build.VERSION.SDK_INT <= Build.VERSION_CODES.P) {
            legacyListener = View.OnSystemUiVisibilityChangeListener { visibility ->
                if (visibility and View.SYSTEM_UI_FLAG_FULLSCREEN == 0) apply()
            }
            view.setOnSystemUiVisibilityChangeListener(legacyListener)
        }
        onDispose {
            runCatching { view.viewTreeObserver.removeOnWindowFocusChangeListener(listener) }
            if (legacyListener != null) {
                runCatching { view.setOnSystemUiVisibilityChangeListener(null) }
            }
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

/**
 * 状态栏高度的稳定值（px）：取「状态栏可见」的 insets，不随系统栏显隐动画逐帧变化。
 * 顶部吸附的布局（预览窗等）用它避让，退出全屏时位置可一次到位。
 */
@Composable
fun rememberStableStatusBarTopPx(): Int {
    val view = LocalView.current
    val configuration = LocalConfiguration.current
    val legacy = legacyStatusBarHeightPx()
    var top by remember { mutableIntStateOf(legacy) }
    LaunchedEffect(view, configuration) {
        // 取到非 0 后锁定：系统栏隐藏期间 insets 会读成 0（低版本没有「忽略可见性」），
        // 若每次都覆盖，退出全屏时预览窗会先贴顶一帧再落回原位
        if (top > 0) return@LaunchedEffect
        // 等一帧，保证窗口已挂载并能读到窗口 insets
        withFrameNanos { }
        val stable = ViewCompat.getRootWindowInsets(view)
            ?.getInsetsIgnoringVisibility(WindowInsetsCompat.Type.statusBars())?.top ?: 0
        if (stable > 0) top = stable
    }
    return top
}

@Suppress("DEPRECATION")
private fun resolveStatusBarHeightPx(context: Context, view: View): Int {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) return 0
    val window = context.findActivity()?.window
    val insets = view.rootWindowInsets
    val statusBarVisible = insets == null || WindowInsetsCompat
        .toWindowInsetsCompat(insets, view)
        .isVisible(WindowInsetsCompat.Type.statusBars())
    if (window == null || !statusBarVisible) return 0
    val stable = insets?.stableInsetTop ?: 0
    if (stable > 0) return stable
    val id = context.resources.getIdentifier("status_bar_height", "dimen", "android")
    return if (id > 0) context.resources.getDimensionPixelSize(id) else 0
}

/**
 * 统一系统栏策略：横屏/TV 隐藏状态栏与导航栏，竖屏保留透明沉浸式状态栏。
 *
 * 仅调用 WindowInsetsController.hide() 在部分系统（如 Android 14 平板）上会因窗口
 * 尚未获得焦点而被丢弃，表现为横屏状态栏仍然显示且为黑色背景；
 * 调用方需在窗口获得焦点后重新应用一次（见上方 OnWindowFocusChangeListener）。
 */
fun applyPolarisSystemBars(window: android.view.Window, hide: Boolean, lightIcons: Boolean) {
    val decor = window.decorView
    val controller = WindowCompat.getInsetsController(window, decor)
    controller.isAppearanceLightStatusBars = lightIcons
    controller.isAppearanceLightNavigationBars = lightIcons
    controller.systemBarsBehavior =
        WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
    if (hide) {
        // 关闭系统窗口适配，横屏内容才能延伸到刘海/挖孔区
        WindowCompat.setDecorFitsSystemWindows(window, false)
        controller.hide(WindowInsetsCompat.Type.statusBars())
        controller.hide(WindowInsetsCompat.Type.navigationBars())
        if (Build.VERSION.SDK_INT <= Build.VERSION_CODES.P) {
            // Android 9 及以下：弹窗关闭、Activity 重新获得焦点时系统会先恢复状态栏，
            // 仅靠 insets 控制器要等一次 relayout（实测约 300ms）才隐藏，表现为闪一下。
            // 这里同步补上窗口级全屏标志与 legacy 标志，让隐藏随焦点切换立即生效。
            window.addFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN)
            @Suppress("DEPRECATION")
            decor.systemUiVisibility = decor.systemUiVisibility or
                View.SYSTEM_UI_FLAG_LAYOUT_STABLE or
                View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION or
                View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN or
                View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or
                View.SYSTEM_UI_FLAG_FULLSCREEN or
                View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
        }
    } else {
        // 竖屏沉浸式：保留透明状态栏与底部导航栏，内容由 insets 避让
        if (Build.VERSION.SDK_INT <= Build.VERSION_CODES.P) {
            // 同一窗口从横屏转回竖屏时清除全屏标志，否则状态栏无法恢复
            window.clearFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN)
        }
        controller.show(WindowInsetsCompat.Type.statusBars())
        controller.show(WindowInsetsCompat.Type.navigationBars())
    }
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}
