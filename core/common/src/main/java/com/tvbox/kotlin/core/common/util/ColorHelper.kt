package com.tvbox.kotlin.core.common.util

import android.graphics.Color

/** 颜色工具 */
object ColorHelper {

    private val PALETTE_CN = arrayOf(
        "#ff4e20", "#f35336", "#dc3023", "#ff3300", "#cb3a56",
        "#a98175", "#b36d61", "#ef7a82", "#ff0097", "#ff461f",
        "#ff2d51", "#f36838", "#ed5736", "#f00056", "#ffb3a7",
        "#f47983", "#db5a6b", "#00e079", "#00e09e", "#3de1ad",
        "#2add9c", "#2edfa3", "#7fecad", "#a4e2c6", "#7bcfa6",
        "#1bd1a5", "#bce672", "#c9dd22", "#bddd22", "#afdd22",
        "#a3d900", "#9ed900", "#9ed048", "#96ce54", "#00bc12",
        "#ffffff", "#e9e7ef", "#f0f0f4", "#e9f1f6", "#f0fcff",
        "#e3f9fd", "#d6ecf0", "#fffbf0", "#f2ecde", "#70f3ff",
        "#44cef6", "#3eede7", "#1685a9", "#177cb0", "#4b5cc4",
        "#a1afc9", "#801dae", "#4c8dae", "#b0a4e3", "#cca4e3",
        "#edd1d8", "#e4c6d0", "#eaff56", "#fff143", "#faff72",
        "#ffa631", "#ffa400", "#fa8c35", "#ff8c31", "#ff8936",
        "#ff7500", "#d3b17d", "#e29c45", "#a78e44", "#c89b40",
        "#ae7000", "#ca6924", "#b25d25", "#b35c44"
    )

    private val COLORS_CN by lazy {
        IntArray(PALETTE_CN.size) { Color.parseColor(PALETTE_CN[it]) }
    }

    /** 随机返回一个中国传统色 */
    fun getCN(): Int = COLORS_CN[(Math.random() * COLORS_CN.size).toInt()]

    /** 按索引返回中国传统色（取模归正）：用于按文本哈希稳定取色 */
    fun getCN(index: Int): Int {
        val size = COLORS_CN.size
        return COLORS_CN[((index % size) + size) % size]
    }
}
