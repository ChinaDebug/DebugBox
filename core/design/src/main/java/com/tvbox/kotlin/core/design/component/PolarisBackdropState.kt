package com.tvbox.kotlin.core.design.component

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color

/**
 * 首页竖屏沉浸背景的全局快照。
 * 首页计算完 Hero 海报取色后写入，历史/收藏内嵌页直接复用首页背景；
 * 独立页面（如设置）读取同一份数据，保证竖屏取色背景完全一致。
 */
object PolarisBackdropState {
    var picUrl by mutableStateOf<String?>(null)
    var color by mutableStateOf(Color(0xFF1A1A1A))
}
