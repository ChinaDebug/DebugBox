package com.tvbox.kotlin.core.design.component

import androidx.compose.foundation.basicMarquee
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * 长文本跑马灯：无限循环滚动。
 *
 * Compose 1.12 起 basicMarquee 默认只滚 3 圈，长文本读不完，这里统一改为无限循环；
 * 起播延迟取 0，聚焦后立即滚动，每圈之间仍停 1.2s。
 */
fun Modifier.polarisMarquee(
    velocity: Dp = 30.dp,
    initialDelayMillis: Int = 0,
    repeatDelayMillis: Int = 1_200,
): Modifier = basicMarquee(
    iterations = Int.MAX_VALUE,
    initialDelayMillis = initialDelayMillis,
    repeatDelayMillis = repeatDelayMillis,
    velocity = velocity,
)
