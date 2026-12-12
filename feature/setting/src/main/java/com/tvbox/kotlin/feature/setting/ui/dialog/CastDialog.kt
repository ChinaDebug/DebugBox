package com.tvbox.kotlin.feature.setting.ui.dialog

import android.content.Context
import android.os.Build
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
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
        setDialogContent { close ->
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
                    BasicTextField(
                        value = nameInput.value,
                        onValueChange = { nameInput.value = it },
                        singleLine = true,
                        textStyle = MaterialTheme.typography.bodyMedium.copy(
                            color = MaterialTheme.colorScheme.onSurface,
                        ),
                        cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                        modifier = Modifier
                            .fillMaxWidth()
                            .focusRequester(nameFocus)
                            .background(
                                MaterialTheme.colorScheme.surfaceVariant,
                                RoundedCornerShape(10.dp),
                            )
                            .padding(horizontal = polarisVs(14), vertical = polarisVs(12)),
                    )
                    LaunchedEffect(Unit) { runCatching { nameFocus.requestFocus() } }
                    Spacer(Modifier.height(polarisVs(12)))
                    PolarisDialogActions {
                        PolarisDialogButton(context.getString(uiR.string.dialog_cancel)) {
                            editingName.value = false
                        }
                        PolarisDialogButton(
                            context.getString(uiR.string.dialog_confirm),
                            primary = true,
                        ) {
                            val name = nameInput.value.trim()
                            if (name.isEmpty()) {
                                Toast.makeText(
                                    context,
                                    context.getString(uiR.string.cast_device_name),
                                    Toast.LENGTH_SHORT,
                                ).show()
                            } else {
                                scope.launch { appPreferences.put(AppConstants.CAST_DEVICE_NAME, name) }
                                nameState.value = name
                                editingName.value = false
                                Toast.makeText(
                                    context,
                                    context.getString(uiR.string.toast_cast_name_saved),
                                    Toast.LENGTH_SHORT,
                                ).show()
                            }
                        }
                    }
                }
                Spacer(Modifier.height(polarisVs(16)))
                PolarisDialogActions {
                    PolarisDialogButton(context.getString(uiR.string.dialog_confirm), primary = true) {
                        close()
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
        scope.launch {
            appPreferences.put(AppConstants.CAST_ENABLE, enable)
            try {
                val bridge = CastBridge.getInstance(context)
                if (enable) bridge.startCastServer() else bridge.stopCastServer()
            } catch (_: Throwable) {
            }
        }
        enableState.value = enable
        onStateChanged?.invoke()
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
