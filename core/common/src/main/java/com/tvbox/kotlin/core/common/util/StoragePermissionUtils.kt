package com.tvbox.kotlin.core.common.util

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.Settings

/** 存储权限判断工具 */
object StoragePermissionUtils {

    /** Android 11+ 且 targetSdk>=30 时检查 MANAGE_EXTERNAL_STORAGE，否则检查传统写权限 */
    @JvmStatic
    fun hasManageExternalStorage(context: Context): Boolean {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R &&
            context.applicationInfo.targetSdkVersion >= Build.VERSION_CODES.R
        ) {
            return Environment.isExternalStorageManager()
        }
        return context.checkSelfPermission(android.Manifest.permission.WRITE_EXTERNAL_STORAGE) ==
            PackageManager.PERMISSION_GRANTED
    }

    /**
     * 打开本应用的权限设置页，返回是否成功启动。
     * 部分电视固件没有「所有文件访问权限」页面，直接跳会静默失败，因此按
     * 全文件访问页 → 应用详情页 的顺序回退，两者都不可用时返回 false 由调用方决定后续行为。
     */
    @JvmStatic
    fun openPermissionSettings(context: Context): Boolean {
        val packageUri = Uri.fromParts("package", context.packageName, null)
        val candidates = buildList {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                add(Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION, packageUri))
            }
            add(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, packageUri))
        }
        val target = candidates.firstOrNull {
            it.resolveActivity(context.packageManager) != null
        } ?: return false
        return runCatching { context.startActivity(target) }.isSuccess
    }
}
