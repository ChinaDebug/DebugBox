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
 * 通用提示弹窗：提示文案 + 业务按钮（最多两个），用于权限引导等需用户决策的场景。
 * 不提供取消按钮：返回键与触摸空白区关闭，关闭时回调 [onDismiss]。
 */
class TipDialog(
    context: Context,
    private val tip: String,
    private val primaryText: String,
    private val onPrimary: () -> Unit,
    private val secondaryText: String? = null,
    private val onSecondary: (() -> Unit)? = null,
    private val onDismiss: () -> Unit = {},
) : PolarisComposeDialog(context) {

    override fun onCancelDismiss() = onDismiss()

    init {
        setDialogContent { close ->
            PolarisDialogCard(maxWidth = polarisVs(440), contentPadding = polarisVs(30)) {
                PolarisDialogMessage(tip)
                Spacer(Modifier.height(polarisVs(30)))
                PolarisDialogActions {
                    if (secondaryText != null) {
                        PolarisDialogButton(text = secondaryText) {
                            close()
                            onSecondary?.invoke()
                        }
                    }
                    PolarisDialogButton(text = primaryText, primary = true) {
                        close()
                        onPrimary()
                    }
                }
            }
        }
    }
}
