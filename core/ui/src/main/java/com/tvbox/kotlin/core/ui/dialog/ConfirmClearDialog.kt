package com.tvbox.kotlin.core.ui.dialog

import android.content.Context
import android.graphics.Color as AndroidColor
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.tvbox.kotlin.core.ui.R
import com.tvbox.kotlin.core.ui.dialog.compose.PolarisComposeDialog
import com.tvbox.kotlin.core.ui.dialog.compose.PolarisDialogActions
import com.tvbox.kotlin.core.ui.dialog.compose.PolarisDialogButton
import com.tvbox.kotlin.core.ui.dialog.compose.PolarisDialogCard
import com.tvbox.kotlin.core.ui.dialog.compose.polarisVs

/**
 * 通用确认对话框（Compose 版）。
 *
 * 用法保持不变：
 * ```
 * ConfirmClearDialog(context)
 *     .title("确定清除所有收藏吗？")
 *     .onConfirm { doClear() }
 *     .show()
 * ```
 */
class ConfirmClearDialog(context: Context) : PolarisComposeDialog(context) {

    private val titleState = mutableStateOf(context.getString(R.string.confirm_clear_all_data))
    private val titleColorState = mutableStateOf(AndroidColor.WHITE)
    private val confirmState = mutableStateOf(context.getString(R.string.dialog_confirm))
    private val cancelState = mutableStateOf(context.getString(R.string.dialog_cancel))
    private var onConfirm: (() -> Unit)? = null
    private var onCancel: (() -> Unit)? = null

    init {
        setDialogContent { close ->
            PolarisDialogCard(maxWidth = polarisVs(400), contentPadding = polarisVs(30)) {
                val titleColor = titleColorState.value
                Text(
                    text = titleState.value,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = if (titleColor == AndroidColor.WHITE) {
                        MaterialTheme.colorScheme.onSurface
                    } else {
                        Color(titleColor)
                    },
                    // 标题居中
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(polarisVs(10)))
                PolarisDialogActions {
                    PolarisDialogButton(text = cancelState.value) {
                        close()
                        onCancel?.invoke()
                    }
                    PolarisDialogButton(text = confirmState.value, primary = true) {
                        close()
                        onConfirm?.invoke()
                    }
                }
            }
        }
    }

    fun title(text: String, color: Int = AndroidColor.WHITE): ConfirmClearDialog {
        titleState.value = text
        titleColorState.value = color
        return this
    }

    fun confirmText(text: String): ConfirmClearDialog {
        confirmState.value = text
        return this
    }

    fun cancelText(text: String): ConfirmClearDialog {
        cancelState.value = text
        return this
    }

    fun onConfirm(block: () -> Unit): ConfirmClearDialog {
        onConfirm = block
        return this
    }

    fun onCancel(block: () -> Unit): ConfirmClearDialog {
        onCancel = block
        return this
    }
}
