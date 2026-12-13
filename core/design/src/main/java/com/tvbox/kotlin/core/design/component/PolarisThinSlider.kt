package com.tvbox.kotlin.core.design.component

import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/**
 * 细轨道滑块：2dp 轨道 + 小圆点拇指，聚焦/拖动时加粗轨道并放大拇指。
 *
 * 播放器面板、画面调节与倍速弹窗共用同一观感，避免出现 Material Slider 那种
 * 远大于项目其他控件的粗轨道与大拇指。
 *
 * @param steps 中间档位数，0 表示连续取值；大于 0 时拖动与方向键都吸附到档位
 * @param onDragStateChanged 拖动开始/结束回调，宿主可据此暂停控制栏自动隐藏
 * @param onActiveChanged 聚焦或拖动状态变化回调，宿主可据此高亮当前调节项
 */
@Composable
fun PolarisThinSlider(
    value: Float,
    valueRange: ClosedFloatingPointRange<Float>,
    onValueChange: (Float) -> Unit,
    modifier: Modifier = Modifier,
    steps: Int = 0,
    height: Dp = 30.dp,
    onDragStateChanged: ((Boolean) -> Unit)? = null,
    onActiveChanged: ((Boolean) -> Unit)? = null,
) {
    val accent = MaterialTheme.colorScheme.primary
    var focused by remember { mutableStateOf(false) }
    var dragging by remember { mutableStateOf(false) }
    // 单击轨道不会进入拖动，也不一定获得焦点，短暂保持活动态让宿主高亮该调节项
    var tapped by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    // 触摸拖动不会让控件获得焦点，宿主需要同时感知聚焦与拖动两种活动状态
    LaunchedEffect(focused, dragging, tapped) {
        onActiveChanged?.invoke(focused || dragging || tapped)
    }
    val start = valueRange.start
    val span = (valueRange.endInclusive - start).takeIf { it > 0f } ?: 1f
    val segments = steps + 1
    val fraction = ((value - start) / span).coerceIn(0f, 1f)

    fun snap(raw: Float): Float {
        if (steps <= 0) return raw.coerceIn(start, start + span)
        val step = span / segments
        val index = ((raw - start) / step).roundToInt().coerceIn(0, segments)
        return (start + index * step).coerceIn(start, start + span)
    }

    fun commit(x: Float, width: Int) {
        if (width <= 0) return
        onValueChange(snap(start + (x / width).coerceIn(0f, 1f) * span))
    }

    BoxWithConstraints(
        modifier = modifier
            .height(height)
            .onFocusChanged { focused = it.isFocused }
            .focusable()
            .onPreviewKeyEvent { event ->
                if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                // 有档位时按档步进，连续取值时按量程 1/50 步进，兼顾精度与按键次数
                val delta = if (steps > 0) span / segments else span / 50f
                when (event.key) {
                    Key.DirectionLeft -> {
                        onValueChange(snap(value - delta))
                        true
                    }
                    Key.DirectionRight -> {
                        onValueChange(snap(value + delta))
                        true
                    }
                    else -> false
                }
            }
            .pointerInput(start, span, steps) {
                detectTapGestures { offset ->
                    commit(offset.x, size.width)
                    tapped = true
                    scope.launch {
                        delay(700)
                        tapped = false
                    }
                }
            }
            .pointerInput(start, span, steps) {
                detectHorizontalDragGestures(
                    onDragStart = { offset ->
                        dragging = true
                        onDragStateChanged?.invoke(true)
                        commit(offset.x, size.width)
                    },
                    onDragEnd = {
                        dragging = false
                        onDragStateChanged?.invoke(false)
                    },
                    onDragCancel = {
                        dragging = false
                        onDragStateChanged?.invoke(false)
                    },
                ) { change, _ ->
                    change.consume()
                    commit(change.position.x, size.width)
                }
            },
        contentAlignment = Alignment.CenterStart,
    ) {
        val active = focused || dragging
        val trackHeight = if (active) 3.dp else 2.dp
        Box(
            Modifier
                .fillMaxWidth()
                .height(trackHeight)
                .clip(CircleShape)
                // 轨道底色跟随主题，浅色主题下固定白色几乎不可见
                .background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.22f)),
        )
        Box(
            Modifier
                .fillMaxWidth(fraction)
                .height(trackHeight)
                .clip(CircleShape)
                .background(accent),
        )
        val thumbSize = if (active) 10.dp else 7.dp
        Box(
            Modifier
                .offset(x = (maxWidth - thumbSize) * fraction)
                .size(thumbSize)
                .background(MaterialTheme.colorScheme.onSurface, CircleShape),
        )
    }
}
