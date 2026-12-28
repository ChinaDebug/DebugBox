package com.tvbox.kotlin.feature.setting.ui.dialog

import android.content.Context
import android.widget.Toast
import com.tvbox.kotlin.core.ui.toast.PolarisToast
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import com.tvbox.kotlin.core.common.AppConstants
import com.tvbox.kotlin.core.common.util.AppPreferences
import com.tvbox.kotlin.core.common.util.FileUtils
import com.tvbox.kotlin.core.common.util.WallpaperManager
import com.tvbox.kotlin.core.network.OkHttpHelper
import com.tvbox.kotlin.core.spider.ApiConfig
import com.tvbox.kotlin.core.ui.R as uiR
import com.tvbox.kotlin.core.ui.dialog.LocalFilePickerDialog
import com.tvbox.kotlin.core.ui.dialog.compose.PolarisComposeDialog
import com.tvbox.kotlin.core.ui.dialog.compose.PolarisDialogCard
import com.tvbox.kotlin.core.ui.dialog.compose.PolarisDialogSettingRow
import com.tvbox.kotlin.core.ui.dialog.compose.PolarisDialogTitle
import com.tvbox.kotlin.core.ui.dialog.compose.polarisVs
import com.tvbox.kotlin.core.ui.util.PolarisStoragePermission
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/**
 * 壁纸设置对话框（Compose 版）。
 * 更换壁纸：下载站点配置的 wallpaper 到 filesDir/wp；本地文件：SAF 文件管理器选择本地图片；
 * 壁纸虚化开关；重置壁纸。尺寸同 dialog_wallpaper（vs_320 宽，行高 vs_50）。
 */
class WallpaperDialog(
    context: Context,
    private val apiConfig: ApiConfig,
    private val okHttpHelper: OkHttpHelper,
    private val onWallpaperChanged: (() -> Unit)? = null,
) : PolarisComposeDialog(context) {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val appPreferences = AppPreferences.getShared(context)
    private val blurState = mutableStateOf(true)

    init {
        refreshBlur()
        setDialogContent { close ->
            PolarisDialogCard(maxWidth = polarisVs(320), contentPadding = polarisVs(30)) {
                PolarisDialogTitle(context.getString(uiR.string.dia_wallpaper))
                PolarisDialogSettingRow(
                    label = context.getString(uiR.string.mn_wall_change),
                    showArrow = true,
                ) { changeWallpaper() }
                Spacer(Modifier.height(polarisVs(10)))
                PolarisDialogSettingRow(
                    label = context.getString(uiR.string.mn_wall_blur),
                    value = context.getString(
                        if (blurState.value) uiR.string.state_on else uiR.string.state_off
                    ),
                ) { toggleBlur() }
                Spacer(Modifier.height(polarisVs(10)))
                PolarisDialogSettingRow(
                    label = context.getString(uiR.string.mn_wall_local),
                    showArrow = true,
                ) { pickLocal(close) }
                Spacer(Modifier.height(polarisVs(10)))
                PolarisDialogSettingRow(
                    label = context.getString(uiR.string.mn_wall_reset),
                    showArrow = true,
                ) { resetWallpaper(close) }
            }
        }
    }

    private fun refreshBlur() {
        blurState.value = appPreferences.getBoolean(AppConstants.WALLPAPER_BLUR, true)
    }

    private fun changeWallpaper() {
        val url = apiConfig.wallpaper
        if (url.isBlank()) {
            toast(uiR.string.toast_wallpaper_not_configured)
            return
        }
        toast(uiR.string.toast_wallpaper_changing)
        scope.launch {
            val target = File(context.filesDir, "wp")
            val temp = File(context.filesDir, "wp.tmp")
            // 下载放 IO 线程，先写临时文件再替换，避免中途失败损坏原壁纸
            val ok = withContext(Dispatchers.IO) {
                try {
                    okHttpHelper.download(url, temp)
                } catch (t: Throwable) {
                    temp.delete()
                    return@withContext false
                }
                temp.renameTo(target).also { renamed -> if (!renamed) temp.delete() }
            }
            if (ok && target.exists()) {
                WallpaperManager.getInstance().invalidate()
                onWallpaperChanged?.invoke()
                toast(uiR.string.toast_wallpaper_ok)
            } else {
                toast(uiR.string.toast_wallpaper_fail)
            }
        }
    }

    private fun toggleBlur() {
        // 先同步落盘再刷新界面，避免异步写入导致读到旧值
        val blur = !appPreferences.getBoolean(AppConstants.WALLPAPER_BLUR, true)
        appPreferences.putSync(AppConstants.WALLPAPER_BLUR, blur)
        blurState.value = blur
        WallpaperManager.getInstance().invalidate()
        onWallpaperChanged?.invoke()
    }

    private fun pickLocal(close: () -> Unit) {
        // 未授权时本地目录读不到任何文件，先引导开启权限再打开选择器
        PolarisStoragePermission.ensure(context) {
            val dialog = LocalFilePickerDialog(context)
            dialog.mode = LocalFilePickerDialog.PickMode.FILE
            dialog.startPath = "/storage/emulated/0/Download"
            dialog.extensions = listOf("jpg", "jpeg", "png", "webp", "gif")
            dialog.onPathSelectedListener = object : LocalFilePickerDialog.OnPathSelectedListener {
                override fun onPathSelected(path: String) {
                    applyLocalWallpaper(File(path), close)
                }
            }
            dialog.show()
        }
    }

    private fun resetWallpaper(close: () -> Unit) {
        val wp = File(context.filesDir, "wp")
        if (wp.exists()) wp.delete()
        WallpaperManager.getInstance().invalidate()
        onWallpaperChanged?.invoke()
        close()
    }

    /** 将本地图片复制为壁纸文件并立即应用 */
    private fun applyLocalWallpaper(file: File, close: () -> Unit) {
        scope.launch {
            val target = File(context.filesDir, "wp")
            val temp = File(context.filesDir, "wp.tmp")
            val ok = withContext(Dispatchers.IO) {
                try {
                    FileUtils.copyFile(file, temp)
                } catch (t: Throwable) {
                    temp.delete()
                    return@withContext false
                }
                temp.renameTo(target).also { renamed -> if (!renamed) temp.delete() }
            }
            if (ok && target.exists()) {
                WallpaperManager.getInstance().invalidate()
                onWallpaperChanged?.invoke()
                toast(uiR.string.toast_wallpaper_ok)
                close()
            } else {
                toast(uiR.string.toast_wallpaper_fail)
            }
        }
    }

    private fun toast(resId: Int) {
        PolarisToast.makeText(context, context.getString(resId), Toast.LENGTH_SHORT).show()
    }
}
