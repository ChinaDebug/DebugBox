package com.tvbox.kotlin.core.ui.util

import android.content.res.Resources
import android.util.TypedValue
import androidx.annotation.DimenRes
import com.tvbox.kotlin.core.design.window.DRAFT_LANDSCAPE_HEIGHT_DP
import com.tvbox.kotlin.core.design.window.DRAFT_PORTRAIT_WIDTH_DP
import com.tvbox.kotlin.core.design.window.PolarisDevice
import com.tvbox.kotlin.core.design.window.PolarisLayout
import com.tvbox.kotlin.core.design.window.PolarisLayoutMath
import com.tvbox.kotlin.core.design.window.landscapeDesignWidth
import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * View 层设计基准换算。
 *
 * 设计稿数值统一保存在 vs_xx / ts_xx 资源里，换算时映射到当前档位的画布输出像素；
 * 不使用 mm 物理单位，因此不依赖 xdpi/ydpi（厂商上报值普遍不准确，
 * 未校准的窗口会按真实物理 PPI 渲染而整体放大）。
 *
 * 与 Compose 侧 polarisVs / ProvideWindowSize 共用 [PolarisLayoutMath]，
 * 方向、档位与字号系数全部来自同一份计算结果，横竖屏切换时不会出现两套口径。
 */
object PolarisMetrics {

    /** 当前屏幕的换算结果：方向只认系统配置，像素宽高按长短边取用 */
    private fun resolveLayout(resources: Resources): PolarisLayout {
        val dm = resources.displayMetrics
        return PolarisLayoutMath.resolve(
            resources.configuration,
            dm.density,
            dm.widthPixels,
            dm.heightPixels,
            PolarisDevice.isTelevision,
        )
    }

    /**
     * 1 个设计单位对应的像素数。
     *
     * 横屏按当前档位画布宽与设计稿高取几何平均，与 polarisVs 完全一致，
     * 4:3 / 21:9 等非 16:9 设备不会纵向偏大；竖屏按 720 宽设计稿折算。
     *
     * 取值基于 [android.util.DisplayMetrics]，即整屏尺寸；分屏/多窗口下播放器可能按整屏而非窗口换算，
     * View 层拿不到可靠的窗口尺寸，此处保持整屏口径，与播放器全屏使用的实际场景一致。
     */
    fun scale(resources: Resources): Float {
        val dm = resources.displayMetrics
        if (dm.widthPixels <= 0 || dm.heightPixels <= 0 || dm.density <= 0f) return 1f
        val layout = resolveLayout(resources)
        val width = if (layout.portrait) {
            minOf(dm.widthPixels, dm.heightPixels).toFloat()
        } else {
            maxOf(dm.widthPixels, dm.heightPixels).toFloat()
        }
        val height = if (layout.portrait) {
            maxOf(dm.widthPixels, dm.heightPixels).toFloat()
        } else {
            minOf(dm.widthPixels, dm.heightPixels).toFloat()
        }
        return if (layout.portrait) {
            width / DRAFT_PORTRAIT_WIDTH_DP
        } else {
            sqrt(width / layout.size.landscapeDesignWidth() * height / DRAFT_LANDSCAPE_HEIGHT_DP)
        }
    }

    /** 读取 vs_xx / ts_xx 中的设计稿数值 */
    private fun value(resources: Resources, @DimenRes id: Int): Float {
        val typed = TypedValue()
        resources.getValue(id, typed, true)
        return TypedValue.complexToFloat(typed.data)
    }

    /** 设计稿数值换算为像素 */
    fun px(resources: Resources, @DimenRes id: Int): Int =
        (value(resources, id) * scale(resources)).roundToInt()

    /**
     * 设计稿字号换算为像素：叠加系统字体缩放与应用内字号档位，
     * 字号系数直接取 [PolarisLayout] 的计算结果，与 Compose 侧 LocalDensity.fontScale 完全一致
     * （竖屏同样只取半档，窄横屏窗口同样有下限补偿）。
     */
    fun pxFloat(resources: Resources, @DimenRes id: Int): Float =
        value(resources, id) * scale(resources) * resources.configuration.fontScale *
            resolveLayout(resources).textScale
}
