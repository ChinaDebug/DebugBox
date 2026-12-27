package com.tvbox.kotlin.core.player.danmaku

/**
 * 弹幕渲染配置。
 *
 * 全部字段可在运行期变更（[DanmakuView.config]）：速度/透明度/字号/花式背景即时生效，
 * 行数变化即时重建轨道，无需重新解析弹幕内容。
 */
class DanmakuConfig(
    /**
     * 滚动弹幕行数：顶部固定、底部固定弹幕各额外占用 1 行，不计入该值
     */
    val maxLines: Int = 3,
    /** 滚动时长倍率：越大越慢（与设置项"超慢/慢/正常/快"的顺序一致） */
    val durationFactor: Float = 1.5f,
    /** 整体不透明度 0~1 */
    val alpha: Float = 0.9f,
    /** 字号缩放 */
    var fontScale: Float = 1f,
    /** 是否叠加花式背景与边框 */
    val fancy: Boolean = false,
    /** 文字描边宽度（设计像素，随字号缩放） */
    val strokeWidth: Float = 3f
) {
    companion object {
        /** 顶部/底部固定弹幕停留时长（毫秒） */
        const val FIXED_DURATION_MS = 4500L
    }
}
