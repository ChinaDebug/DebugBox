package com.tvbox.kotlin.feature.drive.ui

import android.app.Activity
import android.widget.Toast
import com.tvbox.kotlin.core.common.AppConstants
import com.tvbox.kotlin.core.common.util.AppPreferences
import com.tvbox.kotlin.core.common.util.StorageDriveType
import com.tvbox.kotlin.core.ui.toast.PolarisToast
import com.tvbox.kotlin.core.ui.dialog.LocalFilePickerDialog
import com.tvbox.kotlin.core.ui.dialog.SelectDialog
import com.tvbox.kotlin.core.ui.R as uiR
import com.tvbox.kotlin.core.ui.util.PolarisStoragePermission

/**
 * 添加网盘：类型选择 → 本地目录 / WebDAV / Alist 配置弹窗。
 * 首页内嵌网盘页直接调用，无需跳转到独立页面。
 */
internal fun showDriveAddDialog(activity: Activity, viewModel: DriveViewModel) {
    val types = StorageDriveType.TYPE.entries
    SelectDialog(
        activity,
        activity.getString(uiR.string.drive_select_type),
        types,
        { StorageDriveType.getTypeNames(activity)[it.ordinal] },
        spanCount = 1
    ) { type, _ ->
        when (type) {
            StorageDriveType.TYPE.LOCAL -> {
                // 本地目录依赖存储权限，未授权时选择器只能看到应用私有目录
                PolarisStoragePermission.ensure(activity) {
                    LocalFilePickerDialog(activity).apply {
                        onPathSelectedListener = object : LocalFilePickerDialog.OnPathSelectedListener {
                            override fun onPathSelected(path: String) {
                                // 本地目录以路径作为网盘名称
                                viewModel.addDrive(path, StorageDriveType.TYPE.LOCAL, path)
                                PolarisToast.makeText(
                                    activity,
                                    activity.getString(uiR.string.toast_added_local_dir),
                                    Toast.LENGTH_SHORT
                                ).show()
                            }
                        }
                    }.show()
                }
            }

            StorageDriveType.TYPE.WEBDAV -> WebdavDialog(activity)
                .onConfirm { name, type, configJson ->
                    viewModel.addDrive(name, type, configJson)
                    PolarisToast.makeText(
                        activity,
                        activity.getString(uiR.string.toast_added_drive, name),
                        Toast.LENGTH_SHORT
                    ).show()
                }
                .show()

            StorageDriveType.TYPE.ALISTWEB -> AlistDriveDialog(activity)
                .onConfirm { name, type, configJson ->
                    viewModel.addDrive(name, type, configJson)
                    PolarisToast.makeText(
                        activity,
                        activity.getString(uiR.string.toast_added_drive, name),
                        Toast.LENGTH_SHORT
                    ).show()
                }
                .show()
        }
    }.show()
}

/** 排序方式选择（按名字/修改时间升降序，持久化到偏好） */
internal fun showDriveSortDialog(activity: Activity, viewModel: DriveViewModel) {
    val options = listOf(
        activity.getString(uiR.string.drive_sort_name_asc),
        activity.getString(uiR.string.drive_sort_name_desc),
        activity.getString(uiR.string.drive_sort_time_asc),
        activity.getString(uiR.string.drive_sort_time_desc)
    )
    val prefs = AppPreferences.getShared(activity)
    val current = prefs.getInt(AppConstants.STORAGE_DRIVE_SORT, 0)
    SelectDialog(
        activity,
        activity.getString(uiR.string.drive_select_sort),
        options,
        { it },
        select = current
    ) { _, pos ->
        prefs.putSync(AppConstants.STORAGE_DRIVE_SORT, pos)
        viewModel.setSortType(pos)
    }.show()
}
