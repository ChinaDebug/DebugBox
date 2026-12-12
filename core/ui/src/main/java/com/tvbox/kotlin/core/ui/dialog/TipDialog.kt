package com.tvbox.kotlin.core.ui.dialog

import android.content.Context
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.tvbox.kotlin.core.ui.dialog.compose.PolarisComposeDialog
import com.tvbox.kotlin.core.ui.dialog.compose.PolarisDialogActions
import com.tvbox.kotlin.core.ui.dialog.compose.PolarisDialogButton
import com.tvbox.kotlin.core.ui.dialog.compose.PolarisDialogCard
import com.tvbox.kotlin.core.ui.dialog.compose.PolarisDialogMessage
import com.tvbox.kotlin.core.ui.dialog.compose.polarisVs

/**
 * 通用提示弹窗：提示文案 + 左右按钮，用于配置缺失等需用户确认的场景。
 * 已迁移到 Compose，自动跟随主题的明暗与主色。
 */
class TipDialog(
    context: Context,
    private val tip: String,
    private val left: String,
    private val right: String,
    private val listener: OnListener,
) : PolarisComposeDialog(context, dismissOnTouchOutside = false) {

    init {
        setOnCancelListener { listener.cancel() }
        setDialogContent { close ->
            PolarisDialogCard(maxWidth = polarisVs(440), contentPadding = polarisVs(30)) {
                PolarisDialogMessage(tip)
                Spacer(Modifier.height(polarisVs(30)))
                PolarisDialogActions {
                    PolarisDialogButton(text = left) {
                        close()
                        listener.left()
                    }
                    PolarisDialogButton(text = right, primary = true) {
                        close()
                        listener.right()
                    }
                }
            }
        }
    }

    interface OnListener {
        fun left()
        fun right()
        fun cancel()
    }
}
