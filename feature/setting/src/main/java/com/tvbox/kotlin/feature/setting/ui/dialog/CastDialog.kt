package com.tvbox.kotlin.feature.setting.ui.dialog

import android.content.Context
import android.os.Build
import android.widget.Toast
import com.tvbox.kotlin.core.ui.toast.PolarisToast
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.tvbox.kotlin.core.common.AppConstants
import com.tvbox.kotlin.core.common.util.AppPreferences
import com.tvbox.kotlin.core.design.focus.polarisFocus
import com.tvbox.kotlin.core.server.cast.CastBridge
import com.tvbox.kotlin.core.ui.R as uiR
import com.tvbox.kotlin.core.ui.dialog.compose.PolarisComposeDialog
import com.tvbox.kotlin.core.ui.dialog.compose.PolarisDialogActions
import com.tvbox.kotlin.core.ui.dialog.compose.PolarisDialogButton
import com.tvbox.kotlin.core.ui.dialog.compose.PolarisDialogCard
import com.tvbox.kotlin.core.ui.dialog.compose.PolarisDialogTitle
import com.tvbox.kotlin.core.ui.dialog.compose.polarisVs
import com.tvbox.kotlin.core.ui.input.polarisTextFieldBorder
import com.tvbox.kotlin.core.ui.input.rememberPolarisEditableText
import com.tvbox.kotlin.core.ui.input.rememberPolarisTextFieldEditing
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * 投屏设置对话框（Compose 版）。
 * - 允许接收投屏：切换时实际启动/停止投屏接收服务，并通知宿主刷新状态；
 * - 投屏设备名：点击后在弹窗内展开输入框，保存后立即生效。
 */
class CastDialog(
    context: Context,
    private val onStateChanged: (() -> Unit)? = null,
) : PolarisComposeDialog(context) {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val appPreferences = AppPreferences.getShared(context)

    private val enableState = mutableStateOf(true)
    private val nameState = mutableStateOf("")
    private val editingName = mutableStateOf(false)
    private val nameInput = mutableStateOf("")
    private val nameFocus = FocusRequester()

    init {
        refresh()
        setDialogContent {
            PolarisDialogCard(maxWidth = polarisVs(460), contentPadding = polarisVs(30)) {
                PolarisDialogTitle(context.getString(uiR.string.mn_cast_setting))
                CastSettingRow(
                    label = context.getString(uiR.string.cast_enable),
                    value = context.getString(
                        if (enableState.value) uiR.string.state_on else uiR.string.state_off
                    ),
                    onClick = { toggleCastEnable() },
                )
                Spacer(Modifier.height(polarisVs(10)))
                CastSettingRow(
                    label = context.getString(uiR.string.cast_device_name),
                    value = nameState.value,
                    showArrow = true,
                    onClick = {
                        nameInput.value = nameState.value
                        editingName.value = true
                    },
                )
                if (editingName.value) {
                    Spacer(Modifier.height(polarisVs(12)))
                    // 展开即为编辑场景：自动进入编辑态并弹输入法，返回键先收起输入法
                    val editor = rememberPolarisTextFieldEditing(autoEditing = true)
                    // 进入编辑时光标统一落在文本末尾，避免改名时先跑到开头
                    val field = rememberPolarisEditableText(
                        editor = editor,
                        text = nameInput.value,
                        onTextChange = { nameInput.value = it },
                    )
                    val inputShape = RoundedCornerShape(10.dp)
                    BasicTextField(
                        value = field.value,
                        onValueChange = field::onValueChange,
                        singleLine = true,
                        readOnly = editor.readOnly,
                        textStyle = MaterialTheme.typography.bodyMedium.copy(
                            color = MaterialTheme.colorScheme.onSurface,
                        ),
                        cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                        modifier = Modifier
                            .fillMaxWidth()
                            .then(editor.inputModifier(focusRequester = nameFocus))
                            .background(MaterialTheme.colorScheme.surfaceVariant, inputShape)
                            .polarisTextFieldBorder(editor, inputShape, idleColor = Color.Transparent)
                            .padding(horizontal = polarisVs(14), vertical = polarisVs(12)),
                    )
                    // 展开后把焦点交给输入框，autoEditing 随之进入编辑并弹输入法
                    LaunchedEffect(Unit) { runCatching { nameFocus.requestFocus() } }
                    Spacer(Modifier.height(polarisVs(12)))
                    PolarisDialogActions {
                        PolarisDialogButton(
                            context.getString(uiR.string.dialog_confirm),
                            primary = true,
                        ) {
                            val name = nameInput.value.trim()
                            if (name.isEmpty()) {
                                PolarisToast.makeText(
                                    context,
                                    context.getString(uiR.string.cast_device_name),
                                    Toast.LENGTH_SHORT,
                                ).show()
                            } else {
                                scope.launch { appPreferences.put(AppConstants.CAST_DEVICE_NAME, name) }
                                nameState.value = name
                                editingName.value = false
                                PolarisToast.makeText(
                                    context,
                                    context.getString(uiR.string.toast_cast_name_saved),
                                    Toast.LENGTH_SHORT,
                                ).show()
                            }
                        }
                    }
                }
            }
        }
    }

    private fun refresh() {
        enableState.value = appPreferences.getBoolean(AppConstants.CAST_ENABLE, true)
        nameState.value = appPreferences.getString(AppConstants.CAST_DEVICE_NAME, Build.MODEL)
            .takeIf { it.isNotBlank() } ?: Build.MODEL
    }

    private fun toggleCastEnable() {
        val enable = !enableState.value
        enableState.value = enable
        // 先同步落盘再通知宿主刷新，否则 SettingScreen 回调立即读取时仍是旧值
        appPreferences.putSync(AppConstants.CAST_ENABLE, enable)
        onStateChanged?.invoke()
        scope.launch {
            try {
                val bridge = CastBridge.getInstance(context)
                if (enable) bridge.startCastServer() else bridge.stopCastServer()
            } catch (_: Throwable) {
            }
        }
    }
}

/** 设置行：左标签 + 右值（可带箭头），整行可聚焦点击 */
@Composable
private fun CastSettingRow(
    label: String,
    value: String,
    showArrow: Boolean = false,
    onClick: () -> Unit,
) {
    val shape = RoundedCornerShape(12.dp)
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = polarisVs(50))
            .background(MaterialTheme.colorScheme.surfaceVariant, shape)
            .polarisFocus(shape = shape, scale = 1.01f, onClick = onClick)
            .padding(horizontal = polarisVs(20), vertical = polarisVs(10)),
        contentAlignment = Alignment.CenterStart,
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Spacer(Modifier.weight(1f))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = value,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
                if (showArrow) {
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = "›",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}
