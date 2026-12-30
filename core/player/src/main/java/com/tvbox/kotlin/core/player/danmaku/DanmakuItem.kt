package com.tvbox.kotlin.core.player.danmaku

import android.graphics.Bitmap
import android.graphics.Movie

/** 弹幕类型（沿用 B 站 XML mode 语义，便于解析层直接映射） */
object DanmakuType {
    /** 从右向左滚动 */
    const val SCROLL_RL = 1

    /** 从左向右滚动（逆向弹幕） */
    const val SCROLL_LR = 2

    /** 底部固定 */
    const val BOTTOM = 4

    /** 顶部固定 */
    const val TOP = 5

    /** 高级弹幕（BAS：绝对坐标 + 位移/旋转/透明度） */
    const val SPECIAL = 7
}

/** 图文混排片段：按顺序水平排列，图片已解码完成 */
sealed interface DanmakuSegment {
    class Text(val text: String) : DanmakuSegment

    class Image(val bitmap: Bitmap) : DanmakuSegment
}

/**
 * 高级弹幕关键帧。
 *
 * 每帧描述"从当前位置移动到 ([x], [y])、透明度过渡到 [alpha]"，
 * [durationMs] 只表示该段运动时长，不改变弹幕总存活时间。
 * 多帧串联即可表达"入场 → 停留 → 继续移动"这类复合轨迹。
 *
 * 坐标使用 B 站设计坐标系（[DanmakuMetrics.DESIGN_WIDTH] x [DanmakuMetrics.DESIGN_HEIGHT]）。
 */
class DanmakuKeyframe(
    val x: Float,
    val y: Float,
    val alpha: Float,
    val durationMs: Long
)

/**
 * 高级弹幕运动参数。
 *
 * 统一用关键帧表达轨迹：单段位移是两帧（起点停留 + 位移），
 * 多段路径是若干帧，停留用"目标点与当前位置相同"的帧表示。
 * 坐标使用该条 BAS 对应的设计坐标系（[designWidth] × [designHeight]），
 * 由渲染层按实际显示尺寸换算，避免解析层依赖视图尺寸。
 */
class DanmakuMotion(
    /** 起始坐标 */
    val startX: Float,
    val startY: Float,
    /** 起始不透明度（0~1） */
    val startAlpha: Float,
    /** 弹幕总显示时长（毫秒） */
    val showDurationMs: Long,
    /** 绕 Z 轴旋转角度（平面旋转） */
    val rotateZ: Float,
    /** 绕 Y 轴翻转角度：余弦为负时进入背面并水平镜像 */
    val rotateY: Float,
    /** 是否隐藏描边（部分弹幕由图片自行提供轮廓） */
    val noShadow: Boolean,
    /** 关键帧轨迹：为空表示原地停留，仅有透明度变化 */
    val keyframes: List<DanmakuKeyframe> = emptyList(),
    /** 该条高级弹幕的坐标设计画布宽度（不同来源可能使用不同基准分辨率） */
    val designWidth: Float = DanmakuMetrics.DESIGN_WIDTH,
    /** 该条高级弹幕的坐标设计画布高度 */
    val designHeight: Float = DanmakuMetrics.DESIGN_HEIGHT
)

/**
 * 单条弹幕。
 *
 * [textSize] 保留弹幕原始字号（B 站单位，通常 25），由渲染层按显示尺寸换算为像素，
 * 使屏幕尺寸变化、字号缩放设置变更都无需重新解析。
 * [segments] 仅在含图片（表情/外链图）时提供，纯文字弹幕直接使用 [text]。
 */
class DanmakuItem(
    val timeMs: Long,
    val type: Int,
    val text: String,
    val textSize: Float,
    val color: Int,
    val segments: List<DanmakuSegment>? = null,
    val motion: DanmakuMotion? = null,
    /** 跑火车分组编号：同一列车的成员共用，0 表示不属于任何列车 */
    val trainId: Int = 0,
    /**
     * 纯表情动图（GIF）：仅单张图片弹幕持有，绘制层按弹幕时间轴逐帧播放；为空时回退静态首帧。
     * Movie 已废弃但兼容 minSdk 24，无需高版本 ImageDecoder 分支。
     */
    @Suppress("DEPRECATION")
    val gif: Movie? = null,
    /** 弹幕文本触发的全屏特效类型，取值见 [DanmakuParticleEffect]，0 表示不触发 */
    val effect: Int = 0,
    /** 源侧已合并数量（文本后缀 xN），作为初始合并数与脉动判定依据 */
    val sourceMergeCount: Int = 1
)

/** 弹幕渲染尺寸基准（B 站播放器设计分辨率） */
object DanmakuMetrics {
    const val DESIGN_WIDTH = 672f
    const val DESIGN_HEIGHT = 438f

    /** 横屏设计宽度：字号按显示宽度/该值换算 */
    const val LANDSCAPE_BASE_WIDTH = 1280f

    /** 竖屏设计宽度 */
    const val PORTRAIT_BASE_WIDTH = 720f
}
