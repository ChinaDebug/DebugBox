package com.tvbox.kotlin.core.ui.dialog

import android.app.Dialog
import android.content.Context
import android.content.res.Configuration
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.StateListDrawable
import android.os.Build
import android.os.Bundle
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.EditText
import android.widget.TextView
import androidx.core.view.WindowCompat
import com.tvbox.kotlin.core.common.util.AppPreferences
import com.tvbox.kotlin.core.design.scaffold.applyPolarisSystemBars
import com.tvbox.kotlin.core.ui.R as uiR

/**
 * 弹窗基类：
 * 使用 [uiR.style.CustomDialogStyle]（透明背景、无系统变暗），
 * 展示时隐藏系统栏并允许内容延伸到刘海/挖孔区域。
 * 各模块自定义弹窗应继承本类（而非直接继承 Dialog），
 * 否则弹出时会显现状态栏/刘海区域，无法全屏沉浸。
 */
open class BaseDialog(context: Context, style: Int) : Dialog(context, style) {

    constructor(context: Context) : this(context, uiR.style.CustomDialogStyle)

    init {
        // 父类初始化先于子类 setContentView，保证弹窗布局 inflate 时 mm 基准已正确
        applyMmScale()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        adaptCutout()
    }

    override fun show() {
        try {
            // 注意：不能在 addView 前设置 FLAG_NOT_FOCUSABLE 再清除，
            // 部分设备/系统版本不会重新分配窗口焦点，导致弹窗无法接收遥控按键。
            applyMmScale()
            super.show()
            hideSystemBar()
            // 部分弹窗为横屏横排布局，竖屏下宽度会超出屏幕，等比缩小保证完整可见
            window?.decorView?.post {
                // 浅色主题下把 XML 弹窗统一成主题浅色底 + 深色文字
                applyLightTheme()
                fitPortraitContent()
            }
        } catch (_: Throwable) {
            super.show()
        }
    }

    /**
     * 浅色主题下统一 XML 弹窗外观：卡片背景改为主题浅色，白色文字改为深色，
     * 与 Compose 页面保持一致；深色主题保持原样。
     */
    private fun applyLightTheme() {
        if (!isLightTheme()) return
        val content = window?.decorView?.findViewById<ViewGroup>(android.R.id.content) ?: return
        val root = content.getChildAt(0) ?: return
        val density = context.resources.displayMetrics.density
        tintBackgrounds(root, density)
        tintTexts(root)
    }

    private fun isLightTheme(): Boolean {
        val mode = try {
            AppPreferences.getShared(context).getInt(KEY_THEME_MODE, MODE_DARK)
        } catch (_: Throwable) {
            MODE_DARK
        }
        return when (mode) {
            MODE_LIGHT -> true
            MODE_DARK -> false
            // 跟随系统
            else -> (context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) !=
                Configuration.UI_MODE_NIGHT_YES
        }
    }

    /** 把弹窗内的圆角实底背景替换为浅色主题底 */
    private fun tintBackgrounds(view: View, density: Float) {
        val background = view.background
        if (background is GradientDrawable) {
            val radius = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) background.cornerRadius else 0f
            view.background = GradientDrawable().apply {
                cornerRadius = if (radius > 0f) radius else 12f * density
                setColor(0xF7FFFFFF.toInt())
                setStroke((1f * density).toInt(), 0x221A1A1A)
            }
        }
        if (view is ViewGroup) {
            for (i in 0 until view.childCount) tintBackgrounds(view.getChildAt(i), density)
        }
    }

    /** 白色系文字改为深色；主题色按钮（StateListDrawable 背景）保持白字 */
    private fun tintTexts(view: View, insideThemedButton: Boolean = false) {
        val background = view.background
        val isThemedButton = insideThemedButton || background is StateListDrawable
        when (view) {
            is ViewGroup -> {
                for (i in 0 until view.childCount) tintTexts(view.getChildAt(i), isThemedButton)
            }
            is TextView -> {
                if (!isThemedButton) {
                    val color = view.currentTextColor
                    if (android.graphics.Color.red(color) > 200 &&
                        android.graphics.Color.green(color) > 200 &&
                        android.graphics.Color.blue(color) > 200
                    ) {
                        // 半透明白字（如 60% 白）在浅底上会发灰，统一提升到足够对比度
                        val alpha = maxOf(android.graphics.Color.alpha(color), 200)
                        view.setTextColor(android.graphics.Color.argb(alpha, 0x1A, 0x1A, 0x1A))
                    }
                }
                if (view is EditText) {
                    view.setHintTextColor(0x991A1A1A.toInt())
                }
            }
        }
    }

    /** 竖屏兜底：内容宽度超过屏幕可用宽度时等比缩放并保持居中 */
    private fun fitPortraitContent() {        if (!isPortrait()) return
        val content = window?.decorView?.findViewById<ViewGroup>(android.R.id.content) ?: return
        val root = content.getChildAt(0) ?: return
        val dm = context.resources.displayMetrics
        val maxWidth = dm.widthPixels - (24 * dm.density).toInt()
        val width = root.width
        if (width <= 0 || width <= maxWidth) return
        val scale = maxWidth.toFloat() / width
        root.pivotX = width / 2f
        root.pivotY = root.height / 2f
        root.scaleX = scale
        root.scaleY = scale
    }

    /**
     * 归一化 mm 资源基准：竖屏以 720mm、横屏以 1280mm 为设计宽，
     * 与 AutoSize MM 换算保持一致。宿主的 Compose 页面不走 AutoSize 时，
     * 弹窗/面板的 mm 尺寸会因系统 xdpi 被重置而变小或巨大化，
     * 因此每次构造与显示弹窗前都按当前窗口宽度重新校准。
     */
    private fun applyMmScale() {
        try {
            val dm = context.resources.displayMetrics
            val width = dm.widthPixels
            val height = dm.heightPixels
            if (width <= 0 || height <= 0) return
            val designWidth = if (width >= height) 1280f else 720f
            val target = 25.4f * width / designWidth
            dm.xdpi = target
            dm.ydpi = target
        } catch (_: Throwable) {
        }
    }

    private fun adaptCutout() {
        // 内容延伸到刘海/挖孔区域，避免黑边遮挡
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                val lp = window?.attributes ?: return
                lp.layoutInDisplayCutoutMode =
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                        // 横屏挖孔在左右短边：ALWAYS 可彻底消除左右黑边
                        WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
                    } else {
                        WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
                    }
                window?.attributes = lp
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && !isPortrait()) {
                window?.let { WindowCompat.setDecorFitsSystemWindows(it, false) }
            }
        } catch (_: Throwable) {
        }
    }

    /** 竖屏下弹窗需保留系统状态栏，仅横屏全屏（播放）场景隐藏系统栏 */
    private fun isPortrait(): Boolean {
        return context.resources.configuration.orientation ==
            android.content.res.Configuration.ORIENTATION_PORTRAIT
    }

    private fun hideSystemBar() {
        val window = window ?: return
        if (isPortrait()) {
            // 竖屏：与 Compose 弹窗一致，保留透明状态栏；窗口背景必须透明，否则状态栏显示黑底
            WindowCompat.setDecorFitsSystemWindows(window, false)
            window.setBackgroundDrawable(
                android.graphics.drawable.ColorDrawable(android.graphics.Color.TRANSPARENT)
            )
            applyPolarisSystemBars(window, hide = false, lightIcons = isLightTheme())
            return
        }
        // 横屏：隐藏系统栏保持沉浸，并在视图 attach 后重新应用一次，
        // 避免首次请求因窗口未获得焦点被系统丢弃
        applyPolarisSystemBars(window, hide = true, lightIcons = isLightTheme())
        window.decorView.post {
            runCatching { applyPolarisSystemBars(window, hide = true, lightIcons = isLightTheme()) }
        }
    }

    private companion object {
        // 与 PolarisThemeStore 的存储键保持一致：1=浅色 2=深色 其他=跟随系统
        const val KEY_THEME_MODE = "polaris_theme_mode"
        const val MODE_LIGHT = 1
        const val MODE_DARK = 2
    }
}
