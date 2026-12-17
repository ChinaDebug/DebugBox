package com.tvbox.kotlin.feature.drive.ui

import android.content.Context
import android.widget.Toast
import com.tvbox.kotlin.core.ui.toast.PolarisToast
import androidx.compose.runtime.mutableStateOf
import com.tvbox.kotlin.core.common.util.StorageDriveType
import com.tvbox.kotlin.core.ui.R as uiR
import com.tvbox.kotlin.core.ui.dialog.compose.PolarisComposeDialog
import org.json.JSONObject

/**
 * Alist 网页网盘配置弹窗（Compose 版）。
 *
 * 字段：空间名称 / Alist 地址 / 初始路径 / 用户名 / 密码。
 * 确认后回调 [onConfirm]，参数为 (name, type, configJson)，configJson 为
 * {"url":"...","initPath":"...","username":"...","password":"..."}。
 */
class AlistDriveDialog(context: Context) : PolarisComposeDialog(context) {

    private var onConfirm: ((name: String, type: StorageDriveType.TYPE, configJson: String) -> Unit)? = null

    private val nameState = mutableStateOf("")
    private val urlState = mutableStateOf("")
    private val initPathState = mutableStateOf("")
    // Alist 登录默认管理员账号，私用部署无需修改
    private val usernameState = mutableStateOf("admin")
    private val passwordState = mutableStateOf("")

    fun onConfirm(listener: (name: String, type: StorageDriveType.TYPE, configJson: String) -> Unit): AlistDriveDialog {
        onConfirm = listener
        return this
    }

    init {
        setDialogContent { close ->
            DriveFormContent(
                fields = listOf(
                    context.getString(uiR.string.drive_space_name) to
                        context.getString(uiR.string.drive_space_name),
                    context.getString(uiR.string.drive_alist_addr) to
                        context.getString(uiR.string.drive_alist_addr_hint),
                    context.getString(uiR.string.drive_init_path) to
                        context.getString(uiR.string.drive_init_path),
                    context.getString(uiR.string.drive_username) to
                        context.getString(uiR.string.drive_username),
                    context.getString(uiR.string.drive_password) to
                        context.getString(uiR.string.drive_password),
                ),
                values = listOf(
                    nameState.value,
                    urlState.value,
                    initPathState.value,
                    usernameState.value,
                    passwordState.value,
                ),
                onValueChange = { index, value ->
                    when (index) {
                        0 -> nameState.value = value
                        1 -> urlState.value = value
                        2 -> initPathState.value = value
                        3 -> usernameState.value = value
                        4 -> passwordState.value = value
                    }
                },
                onConfirm = { submit(close) },
            )
        }
    }

    private fun submit(close: () -> Unit) {
        val name = nameState.value.trim()
        if (name.isEmpty()) {
            PolarisToast.makeText(
                context,
                context.getString(uiR.string.toast_drive_name_required),
                Toast.LENGTH_SHORT,
            ).show()
            return
        }
        var url = urlState.value.trim()
        if (url.isEmpty()) {
            PolarisToast.makeText(
                context,
                context.getString(uiR.string.toast_alist_addr_required),
                Toast.LENGTH_SHORT,
            ).show()
            return
        }
        if (!url.endsWith("/")) url += "/"
        val config = JSONObject()
        config.put("url", url)
        config.put("initPath", normalizeInitPath(initPathState.value.trim()))
        config.put("username", usernameState.value.trim().ifEmpty { "admin" })
        config.put("password", passwordState.value.trim())
        onConfirm?.invoke(name, StorageDriveType.TYPE.ALISTWEB, config.toString())
        close()
    }

    private fun normalizeInitPath(path: String): String {
        var result = path
        if (result.startsWith("/")) result = result.substring(1)
        if (result.endsWith("/")) result = result.substring(0, result.length - 1)
        return result
    }
}
