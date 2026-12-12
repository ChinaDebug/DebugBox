package com.tvbox.kotlin.core.design.component

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier

/**
 * 全局背景：纯深色底 + 可选沉浸式背景层。
 *
 * 背景必须是中性色，禁止铺大面积主色光晕，否则整屏会像蒙了一层色膜。
 * 需要沉浸式效果（如首页海报模糊背景）时通过 [backdrop] 传入，由页面自行控制明暗。
 */
@Composable
fun PolarisBackground(
    modifier: Modifier = Modifier,
    backdrop: (@Composable BoxScope.() -> Unit)? = null,
    content: @Composable BoxScope.() -> Unit,
) {
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
    ) {
        backdrop?.invoke(this)
        content()
    }
}
