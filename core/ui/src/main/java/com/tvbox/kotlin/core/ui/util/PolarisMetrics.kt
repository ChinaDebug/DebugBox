package com.tvbox.kotlin.core.ui.util

import android.content.res.Resources
import android.util.TypedValue
import androidx.annotation.DimenRes
import com.tvbox.kotlin.core.design.theme.AppTextScale
import com.tvbox.kotlin.core.design.window.DRAFT_LANDSCAPE_HEIGHT_DP
import com.tvbox.kotlin.core.design.window.DRAFT_PORTRAIT_WIDTH_DP
import com.tvbox.kotlin.core.design.window.PolarisDesignSpec
import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * View 层设计基准换算。
 *
 * 设计稿数值统一保存在 vs_xx / ts_xx 资源里，换算时映射到当前档位的画布输出像素；
 * 不使用 mm 物理单位，因此不依赖 xdpi/ydpi（厂商上报值普遍不准确，
 * 未校准的窗口会按真实物理 PPI 渲染而整体放大）。
 *
 * 与 Compose 侧 polarisVs / ProvideWindowSize 使用同一套设计基准与折算公式。
 */
object PolarisMetrics {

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
        if (dm.widthPixels <= 0 || dm.heightPixels <= 0) return 1f
        return if (dm.widthPixels >= dm.heightPixels) {
            sqrt(
                dm.widthPixels / PolarisDesignSpec.landscapeDesignWidth() *
                    dm.heightPixels / DRAFT_LANDSCAPE_HEIGHT_DP
            )
        } else {
            dm.widthPixels / DRAFT_PORTRAIT_WIDTH_DP
        }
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

    /**
     * 设计稿字号换算为像素：叠加系统字体缩放与应用内字号档位，
     * 与 Compose 侧 LocalDensity.fontScale 的处理保持一致（竖屏同样只取半档），
     * 避免播放器控制层字号不跟随。
     */
    fun pxFloat(resources: Resources, @DimenRes id: Int): Float =
        value(resources, id) * scale(resources) * resources.configuration.fontScale *
            AppTextScale.effectiveScale(AppTextScale.isPortrait(resources.configuration))
}
