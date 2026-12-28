package com.tvbox.kotlin.feature.setting.ui.dialog

import android.content.Context
import androidx.compose.foundation.border
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.unit.dp
import com.tvbox.kotlin.core.ui.R as uiR
import com.tvbox.kotlin.core.ui.dialog.compose.PolarisComposeDialog
import com.tvbox.kotlin.core.ui.dialog.compose.PolarisDialogCard
import com.tvbox.kotlin.core.ui.dialog.compose.polarisVs
import kotlinx.coroutines.launch

/**
 * 关于弹窗（Compose 版）：免责声明滚动区 + 致谢 + 构建时间。
 */
class AboutDialog(context: Context) : PolarisComposeDialog(context) {

    init {
        setDialogContent {
            val maxHeight = polarisVs(300)
            val scrollState = rememberScrollState()
            val scope = rememberCoroutineScope()
            val focusRequester = remember { FocusRequester() }
            LaunchedEffect(Unit) { runCatching { focusRequester.requestFocus() } }
            PolarisDialogCard(maxWidth = polarisVs(600), contentPadding = polarisVs(30)) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = maxHeight)
                        .border(
                            1.dp,
                            MaterialTheme.colorScheme.outline,
                            RoundedCornerShape(12.dp),
                        )
                        .padding(12.dp)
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
                        text = context.getString(uiR.string.about_disclaimer),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                }
                Spacer(Modifier.height(polarisVs(15)))
                Text(
                    text = context.getString(uiR.string.about_credits),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(polarisVs(6)))
                Text(
                    text = context.getString(uiR.string.about_tg_feedback),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(polarisVs(6)))
                // 版本名含构建标识，只读一次系统记录
                val version = remember { versionName() }
                Text(
                    text = version,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.align(Alignment.End),
                )
            }
        }
    }

    /** 版本名由构建脚本写入构建标识（形如20261228-2003） */
    @Suppress("DEPRECATION")
    private fun versionName(): String = runCatching {
        context.packageManager.getPackageInfo(context.packageName, 0).versionName
    }.getOrNull().orEmpty()
}
