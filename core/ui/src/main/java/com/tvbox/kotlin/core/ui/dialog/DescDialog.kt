package com.tvbox.kotlin.core.ui.dialog

import android.content.Context
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.unit.dp
import com.tvbox.kotlin.core.ui.dialog.compose.PolarisComposeDialog
import com.tvbox.kotlin.core.ui.dialog.compose.PolarisDialogCard
import com.tvbox.kotlin.core.ui.dialog.compose.polarisVs
import kotlinx.coroutines.launch

/**
 * 简介弹窗（Compose 版）：点击详情页简介弹出完整内容，内容过长时可滚动。
 * [setDescribe] 可能在 show() 之前调用，因此使用 Compose 状态承载文本。
 */
class DescDialog(context: Context) : PolarisComposeDialog(context) {

    private val describeState = mutableStateOf("")

    init {
        setDialogContent {
            val scrollState = rememberScrollState()
            val scope = rememberCoroutineScope()
            val focusRequester = remember { FocusRequester() }
            LaunchedEffect(Unit) { runCatching { focusRequester.requestFocus() } }
            PolarisDialogCard(maxWidth = polarisVs(600), contentPadding = polarisVs(20)) {
                Column(
                    modifier = Modifier
                        // 固定高度 vs_400
                        .height(polarisVs(400))
                        .verticalScroll(scrollState)
                        .focusRequester(focusRequester)
                        .focusable()
                        .onPreviewKeyEvent { event ->
                            if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                            when (event.key) {
                                Key.DirectionDown -> {
                                    scope.launch { scrollState.animateScrollBy(140f) }
                                    true
                                }
                                Key.DirectionUp -> {
                                    scope.launch { scrollState.animateScrollBy(-140f) }
                                    true
                                }
                                else -> false
                            }
                        },
                ) {
                    Text(
                        text = describeState.value,
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                }
            }
        }
    }

    fun setDescribe(describe: String): DescDialog {
        describeState.value = describe
        return this
    }
}
