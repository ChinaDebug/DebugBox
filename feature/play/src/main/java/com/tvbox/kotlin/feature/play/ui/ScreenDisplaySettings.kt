package com.tvbox.kotlin.feature.play.ui

import android.content.Context
import com.tvbox.kotlin.core.common.AppConstants
import com.tvbox.kotlin.core.common.util.AppPreferences
import com.tvbox.kotlin.core.ui.R as CoreUiR

/**
 * 播放屏显项共享定义。
 *
 * 控制栏多选菜单与右侧设置面板复用同一份 key、默认值与文案，
 * 避免两处分别维护导致勾选状态与开关显示不一致。
 */
object ScreenDisplaySettings {

    /** 屏显项顺序与控制栏多选菜单下标一致 */
    class Item(val key: String, val labelRes: Int)

    /** 屏显默认全部开启 */
    private const val DEFAULT_ENABLED = true

    val items = listOf(
        Item(AppConstants.SCREEN_DISPLAY_NET_SPEED, CoreUiR.string.screen_display_net_speed),
        Item(AppConstants.SCREEN_DISPLAY_SEEK_TIME, CoreUiR.string.screen_display_seek_time),
        Item(AppConstants.SCREEN_DISPLAY_SYS_TIME, CoreUiR.string.screen_display_sys_time),
        Item(AppConstants.SCREEN_DISPLAY_BATTERY, CoreUiR.string.screen_display_battery)
    )

    fun isEnabled(prefs: AppPreferences, item: Item): Boolean =
        prefs.getBoolean(item.key, DEFAULT_ENABLED)

    fun setEnabled(prefs: AppPreferences, item: Item, enabled: Boolean) {
        prefs.putSync(item.key, enabled)
    }

    fun labels(context: Context): List<String> = items.map { context.getString(it.labelRes) }

    /** 从偏好读取屏显配置并应用到控制器右上角容器 */
    fun apply(context: Context, controller: PlayerVodControlView) {
        val prefs = AppPreferences.getShared(context)
        controller.applyScreenDisplay(
            isEnabled(prefs, items[0]),
            isEnabled(prefs, items[1]),
            isEnabled(prefs, items[2]),
            isEnabled(prefs, items[3])
        )
    }
}
