package com.tvbox.kotlin.feature.play.ui

import android.util.TypedValue
import android.view.View
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import com.tvbox.kotlin.core.ui.util.PolarisMetrics
import com.tvbox.kotlin.feature.play.R
import com.tvbox.kotlin.core.ui.R as CoreUiR

/**
 * 播放器固定尺寸按设计基准设置。
 *
 * 布局不再直接引用 vs_xx / ts_xx（mm 依赖 xdpi，未校准的窗口会按物理 PPI 放大），
 * 统一在 inflate 后按窗口宽度换算成像素；配置变化不重建 Activity 时需重新调用。
 */
internal object PlayerDesignSizer {

    /**
     * @param fullscreen 全屏播放（Activity）为 true；竖屏小窗（Fragment）为 false，
     * 小窗的波形、标题、歌词留白按更紧凑的数值设置
     */
    fun apply(root: View, fullscreen: Boolean) {
        val res = root.resources
        fun px(id: Int) = PolarisMetrics.px(res, id)
        fun textPx(id: Int) = PolarisMetrics.pxFloat(res, id)

        val loadingSize = px(CoreUiR.dimen.vs_40)
        listOf(R.id.play_loading, R.id.play_load_error).forEach { id ->
            root.findViewById<View>(id)?.let { view ->
                (view.layoutParams as? FrameLayout.LayoutParams)?.let { params ->
                    params.width = loadingSize
                    params.height = loadingSize
                    view.layoutParams = params
                }
            }
        }
        root.findViewById<TextView>(R.id.play_load_tip)?.let { tip ->
            (tip.layoutParams as? FrameLayout.LayoutParams)?.let { params ->
                params.topMargin = px(CoreUiR.dimen.vs_40)
                tip.layoutParams = params
            }
            tip.setTextSize(TypedValue.COMPLEX_UNIT_PX, textPx(CoreUiR.dimen.ts_18))
        }
        root.findViewById<TextView>(R.id.audio_title)?.let { title ->
            val horizontal = px(CoreUiR.dimen.vs_40)
            title.setPadding(horizontal, 0, horizontal, 0)
            title.setTextSize(
                TypedValue.COMPLEX_UNIT_PX,
                textPx(if (fullscreen) CoreUiR.dimen.ts_28 else CoreUiR.dimen.ts_24),
            )
        }
        root.findViewById<TextView>(R.id.audio_subtitle)?.let { subtitle ->
            val horizontal = px(CoreUiR.dimen.vs_40)
            subtitle.setPadding(horizontal, 0, horizontal, 0)
            (subtitle.layoutParams as? LinearLayout.LayoutParams)?.let { params ->
                params.topMargin = px(CoreUiR.dimen.vs_8)
                subtitle.layoutParams = params
            }
            subtitle.setTextSize(
                TypedValue.COMPLEX_UNIT_PX,
                textPx(if (fullscreen) CoreUiR.dimen.ts_18 else CoreUiR.dimen.ts_16),
            )
        }
        root.findViewById<View>(R.id.audio_wave)?.let { wave ->
            (wave.layoutParams as? LinearLayout.LayoutParams)?.let { params ->
                params.width = px(if (fullscreen) CoreUiR.dimen.vs_200 else CoreUiR.dimen.vs_100)
                params.height = px(if (fullscreen) CoreUiR.dimen.vs_50 else CoreUiR.dimen.vs_25)
                params.topMargin = px(if (fullscreen) CoreUiR.dimen.vs_20 else CoreUiR.dimen.vs_8)
                wave.layoutParams = params
            }
        }
        root.findViewById<View>(R.id.lrc_view)?.let { lrc ->
            (lrc.layoutParams as? LinearLayout.LayoutParams)?.let { params ->
                params.topMargin = px(if (fullscreen) CoreUiR.dimen.vs_12 else CoreUiR.dimen.vs_8)
                params.bottomMargin = px(CoreUiR.dimen.vs_20)
                lrc.layoutParams = params
            }
        }
    }
}
