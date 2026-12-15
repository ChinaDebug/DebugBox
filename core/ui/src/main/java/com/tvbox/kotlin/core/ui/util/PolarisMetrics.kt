package com.tvbox.kotlin.core.ui.util

import android.content.res.Resources
import android.util.TypedValue
import androidx.annotation.DimenRes
import kotlin.math.roundToInt

/**
 * View 层设计基准换算。
 *
 * 设计稿数值统一保存在 vs_xx / ts_xx 资源里，换算时按窗口宽度映射到 1280（横屏）/ 720（竖屏）
 * 设计宽输出像素；不使用 mm 物理单位，因此不依赖 xdpi/ydpi（厂商上报值普遍不准确，
 * 未校准的窗口会按真实物理 PPI 渲染而整体放大）。
 *
 * 与 Compose 侧 polarisVs / ProvideWindowSize 使用同一套设计基准数值。
 */
object PolarisMetrics {

    /** 设计稿宽度：横屏 1280、竖屏 720 */
    fun designWidth(resources: Resources): Float {
        val dm = resources.displayMetrics
        return if (dm.widthPixels >= dm.heightPixels) 1280f else 720f
    }

    /** 1 个设计单位对应的像素数 */
    fun scale(resources: Resources): Float {
        val dm = resources.displayMetrics
        return dm.widthPixels / designWidth(resources)
    }

    /** 读取 vs_xx / ts_xx 中的设计稿数值 */
    fun value(resources: Resources, @DimenRes id: Int): Float {
        val typed = TypedValue()
        resources.getValue(id, typed, true)
        return TypedValue.complexToFloat(typed.data)
    }

    /** 设计稿数值换算为像素 */
    fun px(resources: Resources, @DimenRes id: Int): Int =
        (value(resources, id) * scale(resources)).roundToInt()

    /** 设计稿数值换算为像素（浮点，用于字号） */
    fun pxFloat(resources: Resources, @DimenRes id: Int): Float =
        value(resources, id) * scale(resources)
}
