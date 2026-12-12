package com.tvbox.kotlin.core.design.component

import androidx.compose.runtime.mutableIntStateOf
import java.util.Calendar
import kotlin.math.sin

/**
 * 太阳光源：按本地真实时间推算光源方位，让玻璃高光跟随日出日落。
 *
 * - 06:00 从屏幕左侧低角度升起；
 * - 12:00 到达顶部中央，光照最强；
 * - 18:00 从屏幕右侧落下；
 * - 夜间（18:00~06:00）改用右上方弱月光。
 *
 * 每分钟刷新一次，由 PolarisTheme 统一驱动。
 */
object PolarisSolarLight {

    /** 光源位置（屏幕归一化坐标）：x 越小越靠左，y 越小越靠上；intensity 为相对光照强度 0~1 */
    class Sun(val x: Float, val y: Float, val intensity: Float)

    // 分钟数作为状态：每分钟变化一次，驱动所有玻璃面板重新取光
    private val minuteState = mutableIntStateOf(currentMinute())

    val sun: Sun
        get() {
            // 读取状态以建立订阅，时间变化时面板自动重取光照
            minuteState.intValue
            return computeSun()
        }

    fun refresh() {
        minuteState.intValue = currentMinute()
    }

    private fun currentMinute(): Int {
        val c = Calendar.getInstance()
        return c.get(Calendar.HOUR_OF_DAY) * 60 + c.get(Calendar.MINUTE)
    }

    private fun computeSun(): Sun {
        val c = Calendar.getInstance()
        val hour = c.get(Calendar.HOUR_OF_DAY) + c.get(Calendar.MINUTE) / 60f
        return if (hour in 6f..18f) {
            // 白天：日出东（屏幕左）→ 正午顶 → 日落西（屏幕右），高度角按正弦变化
            val t = (hour - 6f) / 12f
            val elevation = sin(Math.PI.toFloat() * t)
            Sun(
                x = (t * 2f - 1f) * 0.9f,
                y = -(0.15f + 0.85f * elevation),
                intensity = 0.55f + 0.45f * elevation,
            )
        } else {
            // 夜间：月光固定在右上方，强度很低
            Sun(x = 0.35f, y = -0.75f, intensity = 0.16f)
        }
    }
}
