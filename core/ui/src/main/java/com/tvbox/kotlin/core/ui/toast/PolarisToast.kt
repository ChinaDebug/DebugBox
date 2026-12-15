package com.tvbox.kotlin.core.ui.toast

import android.app.Activity
import android.app.Dialog
import android.content.Context
import android.content.ContextWrapper
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.annotation.StringRes
import com.tvbox.kotlin.core.design.theme.PolarisThemeState
import com.tvbox.kotlin.core.ui.R
import com.tvbox.kotlin.core.ui.util.PolarisMetrics

/**
 * 全局提示气泡：替代系统 Toast。
 *
 * 系统 Toast 由 SystemUI 按物理密度渲染，不参与本应用 1280/720 设计宽基准折算，
 * 横屏（手机横屏、电视、平板）上会比页面元素明显偏大。这里改为在当前 Activity
 * 上覆盖一个不可聚焦、不可触摸的透明窗口，气泡尺寸全部取自 vs_xx / ts_xx
 * 虚拟毫米资源，与 View 层页面同一基准，保证提示与页面缩放一致。
 *
 * 拿不到前台 Activity（应用退到后台）时回退系统 Toast，避免后台无法添加窗口。
 */
class PolarisToast private constructor(
    private val context: Context,
    private val text: CharSequence,
    private val duration: Int,
) {

    companion object {
        /** 短提示展示时长，长提示沿用系统 Toast 的 3.5 秒 */
        private const val SHORT_DURATION_MS = 2000L
        private const val LONG_DURATION_MS = 3500L

        private val mainHandler = Handler(Looper.getMainLooper())

        /** 当前正在展示的气泡窗口，连续提示时先关旧的，避免多窗口叠加 */
        private var currentDialog: Dialog? = null

        @JvmStatic
        fun makeText(context: Context, text: CharSequence, duration: Int): PolarisToast =
            PolarisToast(context, text, duration)

        @JvmStatic
        fun makeText(context: Context, @StringRes resId: Int, duration: Int): PolarisToast =
            PolarisToast(context, context.getString(resId), duration)
    }

    fun show() {
        // View 操作必须在主线程；调用方可能来自协程或回调线程
        if (Looper.myLooper() != Looper.getMainLooper()) {
            mainHandler.post { show() }
            return
        }
        val activity = context.findActivity()
        if (activity == null || activity.isFinishing || activity.isDestroyed) {
            showSystemToast()
            return
        }
        if (runCatching { showBubble(activity) }.isFailure) {
            showSystemToast()
        }
    }

    private fun showSystemToast() {
        runCatching { Toast.makeText(context, text, duration).show() }
    }

    private fun showBubble(activity: Activity) {
        val resources = activity.resources
        val dialog = Dialog(activity, android.R.style.Theme_Translucent_NoTitleBar_Fullscreen)
        val root = FrameLayout(activity).apply {
            addView(
                buildBubble(activity),
                FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL,
                ),
            )
            // 底部留白：竖屏需避开悬浮底栏与系统导航栏，横屏贴底仅留少量呼吸空间
            val portrait = resources.displayMetrics.heightPixels > resources.displayMetrics.widthPixels
            setPadding(
                PolarisMetrics.px(resources, R.dimen.vs_40),
                0,
                PolarisMetrics.px(resources, R.dimen.vs_40),
                PolarisMetrics.px(
                    resources,
                    if (portrait) R.dimen.vs_150 else R.dimen.vs_50,
                ),
            )
        }
        dialog.setContentView(root)
        dialog.setCancelable(false)
        dialog.setCanceledOnTouchOutside(false)
        dialog.window?.let { window ->
            window.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
            window.setDimAmount(0f)
            window.clearFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND)
            // 不可聚焦、不可触摸：不抢遥控焦点，触摸事件穿透到下层窗口
            window.addFlags(
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                    WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                    WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL
            )
            window.setLayout(
                WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.MATCH_PARENT,
            )
            window.setGravity(Gravity.CENTER)
            window.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_NOTHING)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                window.attributes = window.attributes.apply {
                    layoutInDisplayCutoutMode =
                        WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
                }
            }
        }
        currentDialog?.let { runCatching { it.dismiss() } }
        dialog.show()
        currentDialog = dialog
        mainHandler.postDelayed({
            if (currentDialog === dialog) {
                runCatching { dialog.dismiss() }
                currentDialog = null
            }
        }, if (duration == Toast.LENGTH_LONG) LONG_DURATION_MS else SHORT_DURATION_MS)
    }

    /** 跟随主题明暗的气泡：深色主题深底浅字，浅色主题白底深字，左侧应用图标 + 单行提示文字 */
    private fun buildBubble(activity: Activity): LinearLayout {
        val resources = activity.resources
        fun mm(id: Int) = PolarisMetrics.px(resources, id)
        val dark = runCatching { PolarisThemeState.isDark(activity) }.getOrDefault(true)
        val bubble = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(mm(R.dimen.vs_20), mm(R.dimen.vs_12), mm(R.dimen.vs_25), mm(R.dimen.vs_12))
            background = GradientDrawable().apply {
                cornerRadius = mm(R.dimen.vs_10).toFloat()
                setColor(if (dark) 0xE61E1E1E.toInt() else 0xF2FFFFFF.toInt())
            }
        }
        val iconSize = mm(R.dimen.vs_30)
        val icon = ImageView(activity).apply {
            // 自适应图标直接缩放会出现硬边锯齿，先按目标尺寸离屏绘制再交给 ImageView
            setImageBitmap(renderIcon(activity, iconSize))
            layoutParams = LinearLayout.LayoutParams(iconSize, iconSize).apply {
                rightMargin = mm(R.dimen.vs_12)
            }
        }
        val maxTextWidth = resources.displayMetrics.widthPixels -
            mm(R.dimen.vs_40) * 2 - mm(R.dimen.vs_20) - mm(R.dimen.vs_25) - iconSize -
            mm(R.dimen.vs_12)
        val label = TextView(activity).apply {
            text = this@PolarisToast.text
            setTextColor(if (dark) 0xFFF2F2F2.toInt() else 0xFF1F1F1F.toInt())
            setTextSize(
                TypedValue.COMPLEX_UNIT_PX,
                PolarisMetrics.pxFloat(resources, R.dimen.ts_18),
            )
            maxLines = 2
            ellipsize = TextUtils.TruncateAt.END
            maxWidth = maxTextWidth.coerceAtLeast(iconSize * 4)
        }
        bubble.addView(icon)
        bubble.addView(label)
        return bubble
    }

    /** 按目标像素离屏绘制应用图标，避免自适应图标直接缩放产生硬边锯齿 */
    private fun renderIcon(activity: Activity, size: Int): Bitmap {
        val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val drawable = activity.applicationInfo.loadIcon(activity.packageManager)
        drawable.setBounds(0, 0, size, size)
        drawable.draw(Canvas(bitmap))
        return bitmap
    }

    private tailrec fun Context.findActivity(): Activity? = when (this) {
        is Activity -> this
        is ContextWrapper -> baseContext.findActivity()
        else -> null
    }
}
