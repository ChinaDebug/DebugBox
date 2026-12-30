package com.tvbox.kotlin.core.common.util

import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import com.tvbox.kotlin.core.common.AppConstants
import com.tvbox.kotlin.core.common.R

/** 字幕偏好与样式常量 */
object SubtitleHelper {

    /** 默认字幕字号（sp）：屏幕宽度无法判断或取不到 Context 时使用 */
    const val DEFAULT_TEXT_SIZE = 18

    @JvmField
    val TEXT_COLORS = intArrayOf(
        Color.WHITE,
        Color.YELLOW,
        Color.GREEN,
        Color.CYAN,
        Color.MAGENTA,
        Color.RED,
        Color.parseColor("#FF9800"),
        Color.parseColor("#E5E5E5"),
        Color.parseColor("#FFEB3B"),
        Color.parseColor("#FFB6C1")
    )

    @JvmField
    val STROKE_COLORS = intArrayOf(
        Color.BLACK,
        Color.WHITE,
        Color.YELLOW,
        Color.GREEN,
        Color.CYAN,
        Color.RED,
        Color.parseColor("#FF9800"),
        Color.TRANSPARENT
    )

    /** 根据屏幕宽度自适应字幕字号 */
    fun getSubtitleTextAutoSize(context: Context): Int {
        val cfg = context.resources.configuration
        val smallestScreenWidthDp = cfg.smallestScreenWidthDp
        return when {
            smallestScreenWidthDp >= 960 -> 28
            smallestScreenWidthDp >= 600 -> 22
            else -> DEFAULT_TEXT_SIZE
        }
    }

    /**
     * 读取字幕字号。
     * 入参用 Context 而非 Activity：播放器换集/重播时宿主可能只有包装过的 Context，
     * 依赖 Activity 会取不到值而回落到默认字号，表现为设置保存后仍变回 18。
     */
    fun getTextSize(context: Context): Int =
        AppPreferencesHolder.getInt(AppConstants.SUBTITLE_TEXT_SIZE, getSubtitleTextAutoSize(context))

    // 写入统一走同步缓存更新（putSync），保证写入后立即 get 读到新值，
    // 否则异步写盘竞态会导致字幕设置界面预览显示上一次的颜色/描边/粗细
    fun setTextSize(size: Int) {
        AppPreferencesHolder.putIntSync(AppConstants.SUBTITLE_TEXT_SIZE, size)
    }

    fun getTimeDelay(): Int = AppPreferencesHolder.getInt(AppConstants.SUBTITLE_TIME_DELAY, 0)

    fun setTimeDelay(delay: Int) {
        AppPreferencesHolder.putIntSync(AppConstants.SUBTITLE_TIME_DELAY, delay)
    }

    fun getTextColor(): Int = AppPreferencesHolder.getInt(AppConstants.SUBTITLE_TEXT_COLOR, Color.WHITE)

    fun setTextColor(color: Int) {
        AppPreferencesHolder.putIntSync(AppConstants.SUBTITLE_TEXT_COLOR, color)
    }

    fun getTextColorIndex(): Int {
        val currentColor = getTextColor()
        for (i in TEXT_COLORS.indices) {
            if (TEXT_COLORS[i] == currentColor) return i
        }
        return 0
    }

    fun getStrokeColor(): Int = AppPreferencesHolder.getInt(AppConstants.SUBTITLE_STROKE_COLOR, Color.BLACK)

    fun setStrokeColor(color: Int) {
        AppPreferencesHolder.putIntSync(AppConstants.SUBTITLE_STROKE_COLOR, color)
    }

    fun getStrokeColorIndex(): Int {
        val currentColor = getStrokeColor()
        for (i in STROKE_COLORS.indices) {
            if (STROKE_COLORS[i] == currentColor) return i
        }
        return 0
    }

    fun getTextBold(): Int = AppPreferencesHolder.getInt(AppConstants.SUBTITLE_TEXT_BOLD, Typeface.NORMAL)

    fun setTextBold(bold: Int) {
        AppPreferencesHolder.putIntSync(AppConstants.SUBTITLE_TEXT_BOLD, bold)
    }

    /** 重置所有字幕设置（同步更新缓存，保证重置后立即读取生效）。
     * 字号按屏幕宽度自适应；无 Context 时回退到 [DEFAULT_TEXT_SIZE]。 */
    fun resetSettings(context: Context?) {
        val defaultSize = context?.let { getSubtitleTextAutoSize(it) } ?: DEFAULT_TEXT_SIZE
        AppPreferencesHolder.putIntSync(AppConstants.SUBTITLE_TEXT_SIZE, defaultSize)
        AppPreferencesHolder.putIntSync(AppConstants.SUBTITLE_TEXT_COLOR, Color.WHITE)
        AppPreferencesHolder.putIntSync(AppConstants.SUBTITLE_STROKE_COLOR, Color.BLACK)
        AppPreferencesHolder.putIntSync(AppConstants.SUBTITLE_TEXT_BOLD, Typeface.NORMAL)
        AppPreferencesHolder.putIntSync(AppConstants.SUBTITLE_TIME_DELAY, 0)
    }

    fun getTextColorNames(context: Context): Array<String> = arrayOf(
        context.getString(R.string.sub_color_white),
        context.getString(R.string.sub_color_yellow),
        context.getString(R.string.sub_color_green),
        context.getString(R.string.sub_color_cyan),
        context.getString(R.string.sub_color_purple),
        context.getString(R.string.sub_color_red),
        context.getString(R.string.sub_color_orange),
        context.getString(R.string.sub_color_gray),
        context.getString(R.string.sub_color_light_yellow),
        context.getString(R.string.sub_color_pink),
    )

    fun getStrokeColorNames(context: Context): Array<String> = arrayOf(
        context.getString(R.string.sub_stroke_black),
        context.getString(R.string.sub_stroke_white),
        context.getString(R.string.sub_stroke_yellow),
        context.getString(R.string.sub_stroke_green),
        context.getString(R.string.sub_stroke_cyan),
        context.getString(R.string.sub_stroke_red),
        context.getString(R.string.sub_stroke_orange),
        context.getString(R.string.sub_stroke_none),
    )

    /** 样式预览文本 */
    fun getStylePreviewText(context: Context): String =
        getTextColorNames(context)[getTextColorIndex()] +
            getStrokeColorNames(context)[getStrokeColorIndex()]
}
