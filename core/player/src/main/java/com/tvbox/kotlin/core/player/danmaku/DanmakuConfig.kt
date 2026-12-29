package com.tvbox.kotlin.core.player.danmaku

/** 花式弹幕样式：与持久化配置共用整型值 */
object DanmakuFancyStyle {
    const val OFF = 0

    /** 简约：半透明底 + 单层圆角描边 */
    const val SIMPLE = 1

    /** 胶囊：半高圆角气泡 + 厚底 */
    const val CAPSULE = 2

    /** 霓虹：深底 + 外发光双层描边 */
    const val NEON = 3

    /** 徽章：切角底板 + 内嵌细线 */
    const val BADGE = 4

    /** 随机：按文本哈希在全部内置样式中随机取一种 */
    const val RANDOM = 5

    /** 灯牌：深色底 + 粗外描边 + 高亮内描边 */
    const val SIGN = 6

    /** 斜切：平行四边形切角 + 双色斜线 */
    const val ESPORT = 7

    /** 贴纸：白色底板 + 黑字 + 小阴影 */
    const val STICKER = 8

    /** 流光：渐变亮边（静态烘焙） */
    const val HOLO = 9

    /** 星饰：底板 + 星光与爱心角标装饰 */
    const val SPARKLE = 10

    /** 底线：仅底部色条 + 轻微底影 */
    const val UNDERLINE = 11

    /** 渐变：主色到深色的纵向渐变底 + 白色亮边 */
    const val GRADIENT = 12

    val MAX = GRADIENT

    fun sanitize(style: Int): Int = style.coerceIn(OFF, MAX)
}

/** 全屏氛围粒子特效：由弹幕文本关键词触发，持续时间结束后停止；类型值同时用作位掩码位号 */
object DanmakuParticleEffect {
    const val OFF = 0
    const val SNOW = 1
    const val FIREWORK = 2
    const val CONFETTI = 4
    const val PETALS = 5
    const val METEOR = 6
    const val STAR = 7
    const val HEART = 8
    const val BUBBLE = 9
    const val COIN = 10
    const val WARNING = 11

    const val MAX = WARNING

    fun sanitize(effect: Int): Int = effect.coerceIn(OFF, MAX)
}

/**
 * 弹幕渲染配置。
 *
 * 全部字段可在运行期变更（[DanmakuView.config]）：速度/透明度/字号/花式样式与主题即时生效，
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
    /** 是否叠加花式背景与边框（兼容旧配置；新配置以 [fancyStyle] 为准） */
    val fancy: Boolean = false,
    /** 文字描边宽度（设计像素，随字号缩放） */
    val strokeWidth: Float = 3f,
    /** 花式样式，取值见 [DanmakuFancyStyle] */
    val fancyStyle: Int = if (fancy) DanmakuFancyStyle.SIMPLE else DanmakuFancyStyle.OFF,
    /** 是否允许全屏粒子特效（按弹幕关键词触发），与花式样式独立 */
    val particleEnabled: Boolean = false,
    /** 弹幕自身动效开关（入场淡入、固定弹幕淡出、精华高亮呼吸、GIF 动画） */
    val motionEnabled: Boolean = true,
    /** 随机颜色开关：渲染期按文本哈希从中国传统色取色，切换无需重载弹幕 */
    val randomColor: Boolean = false
) {
    companion object {
        /** 顶部/底部固定弹幕停留时长（毫秒） */
        const val FIXED_DURATION_MS = 4500L
    }
}
