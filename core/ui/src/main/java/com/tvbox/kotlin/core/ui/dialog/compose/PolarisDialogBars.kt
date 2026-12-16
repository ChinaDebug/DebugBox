package com.tvbox.kotlin.core.ui.dialog.compose

import android.content.res.Configuration
import android.view.View
import android.view.ViewParent
import android.view.Window
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.window.DialogWindowProvider
import com.tvbox.kotlin.core.design.scaffold.applyPolarisSystemBars

/**
 * Compose Dialog 是独立窗口，不继承 Activity 的隐藏状态栏设置。
 * 横屏时在弹窗窗口上重新隐藏系统栏，并监听系统 UI 可见性变化：
 * Android 9 在弹窗显示/窗口 inset 变化后会把状态栏重新显示，只隐藏一次表现为闪一下。
 */
@Composable
fun PolarisDialogBars() {
    val view = LocalView.current
    val landscape = LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE
    DisposableEffect(view, landscape) {
        if (!landscape) return@DisposableEffect onDispose { }
        val window = view.findDialogWindow() ?: return@DisposableEffect onDispose { }
        val hide = { runCatching { applyPolarisSystemBars(window, hide = true, lightIcons = false) } }
        hide()
        window.decorView.post { hide() }
        val listener = View.OnSystemUiVisibilityChangeListener { visibility ->
            // 状态栏被系统重新显示时立即再次隐藏，消除安卓 9 上的闪现
            if (visibility and View.SYSTEM_UI_FLAG_FULLSCREEN == 0) hide()
        }
        window.decorView.setOnSystemUiVisibilityChangeListener(listener)
        onDispose {
            runCatching { window.decorView.setOnSystemUiVisibilityChangeListener(null) }
        }
    }
}

/**
 * Compose Dialog 内容宿主实现了 DialogWindowProvider，窗口可通过 View 父链取出。
 */
private fun View.findDialogWindow(): Window? {
    var parent: ViewParent? = this.parent
    while (parent != null) {
        if (parent is DialogWindowProvider) return parent.window
        parent = (parent as? View)?.parent
    }
    return null
}
