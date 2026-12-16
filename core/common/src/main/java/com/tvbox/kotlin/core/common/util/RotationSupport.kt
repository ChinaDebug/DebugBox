package com.tvbox.kotlin.core.common.util

import android.app.Activity
import android.content.Context
import android.content.pm.ActivityInfo
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.hardware.Sensor
import android.hardware.SensorManager

/**
 * 设备旋转能力判断。
 *
 * 电视、盒子与固定横屏设备请求竖屏后屏幕不会真正旋转，界面会按竖屏布局塞进
 * 横向画面（"横向的竖屏"），因此这类设备只允许保持横屏。
 */
object RotationSupport {

    /** 是否具备真实旋转能力：排除电视/盒子，以及没有重力感应（无法感知方向）的设备 */
    fun isRotatable(context: Context): Boolean {
        val pm = context.packageManager
        if (pm.hasSystemFeature(PackageManager.FEATURE_TELEVISION) ||
            pm.hasSystemFeature(PackageManager.FEATURE_LEANBACK)
        ) {
            return false
        }
        val sensorManager = context.getSystemService(Context.SENSOR_SERVICE) as? SensorManager
            ?: return false
        return sensorManager.getDefaultSensor(Sensor.TYPE_ACCELEROMETER) != null
    }

    /**
     * 请求竖屏并校验是否真正生效：部分设备（电视一体机、系统锁定横屏、无传感器的固定屏）
     * 仍会被判定为可旋转，请求后实际方向却还是横向，表现为"横向画面里的竖屏布局"。
     * 超时未旋转则回退横屏并回调，保证界面与物理方向一致。
     */
    fun requestPortraitOrFallback(activity: Activity, onFallback: () -> Unit = {}) {
        activity.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_PORTRAIT
        activity.window?.decorView?.postDelayed({
            if (activity.resources.configuration.orientation != Configuration.ORIENTATION_PORTRAIT) {
                activity.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
                onFallback()
            }
        }, 350)
    }
}

