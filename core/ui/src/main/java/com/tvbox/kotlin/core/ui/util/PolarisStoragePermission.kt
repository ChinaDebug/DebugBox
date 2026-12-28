package com.tvbox.kotlin.core.ui.util

import android.app.Activity
import android.app.Dialog
import android.content.Context
import android.content.ContextWrapper
import android.widget.Toast
import com.tvbox.kotlin.core.common.util.StoragePermissionUtils
import com.tvbox.kotlin.core.ui.R as uiR
import com.tvbox.kotlin.core.ui.dialog.TipDialog
import com.tvbox.kotlin.core.ui.toast.PolarisToast
import java.lang.ref.WeakReference

/**
 * 存储权限统一入口。
 * 本地配置、壁纸、字幕、备份、本地网盘等所有访问外部存储的功能在打开前调用 [ensure]，
 * 避免未授权时只看到空目录却没有任何引导，也避免各入口各自实现弹窗与跳转逻辑。
 */
object PolarisStoragePermission {

    /** 当前引导弹窗：批量触发时避免叠加出多个窗口，Activity 销毁后自动失效 */
    private var activeDialog: WeakReference<Dialog>? = null

    /** 外部存储是否可访问，判定口径与 [StoragePermissionUtils] 保持一致 */
    fun isGranted(context: Context): Boolean =
        StoragePermissionUtils.hasManageExternalStorage(context)

    /**
     * 已授权时立即执行 [onGranted]；
     * 未授权时只弹一次引导窗（主按钮去设置，返回键或点空白取消），本次操作由调用方放弃。
     */
    fun ensure(context: Context, onGranted: () -> Unit) {
        if (isGranted(context)) {
            onGranted()
            return
        }
        prompt(context)
    }

    /** 主动弹出存储权限引导窗，用于后台功能因缺权限静默失败时的提示 */
    fun prompt(context: Context) {
        val activity = context.findActivity() ?: return
        if (activeDialog?.get()?.isShowing == true) return
        val dialog = TipDialog(
            activity,
            "${activity.getString(uiR.string.perm_title)}\n\n${activity.getString(uiR.string.perm_ask_msg)}",
            primaryText = activity.getString(uiR.string.perm_go_settings),
            onPrimary = {
                val opened = StoragePermissionUtils.openPermissionSettings(activity)
                if (!opened) {
                    PolarisToast.makeText(
                        activity,
                        activity.getString(uiR.string.set_permission_fail2),
                        Toast.LENGTH_LONG,
                    ).show()
                }
            },
        )
        dialog.setOnDismissListener { activeDialog = null }
        activeDialog = WeakReference(dialog)
        dialog.show()
    }

    private tailrec fun Context.findActivity(): Activity? = when (this) {
        is Activity -> this
        is ContextWrapper -> baseContext.findActivity()
        else -> null
    }
}
