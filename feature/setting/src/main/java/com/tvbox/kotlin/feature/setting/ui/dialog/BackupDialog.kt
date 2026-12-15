package com.tvbox.kotlin.feature.setting.ui.dialog

import android.content.Context
import android.content.Intent
import android.os.Environment
import android.os.Process
import android.widget.Toast
import com.tvbox.kotlin.core.ui.toast.PolarisToast
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import com.tvbox.kotlin.core.common.util.AppPreferences
import com.tvbox.kotlin.core.common.util.FileUtils
import com.tvbox.kotlin.core.data.db.AppDataManager
import com.tvbox.kotlin.core.design.focus.polarisFocus
import com.tvbox.kotlin.core.ui.R as uiR
import com.tvbox.kotlin.core.ui.dialog.compose.PolarisComposeDialog
import com.tvbox.kotlin.core.ui.dialog.compose.PolarisDialogButton
import com.tvbox.kotlin.core.ui.dialog.compose.PolarisDialogCard
import com.tvbox.kotlin.core.ui.dialog.compose.PolarisDialogOption
import com.tvbox.kotlin.core.ui.dialog.compose.PolarisDialogTitle
import com.tvbox.kotlin.core.ui.dialog.compose.polarisVs
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * 数据备份还原对话框（Compose 版）。
 * 备份目录 /sdcard/tvbox_backup/，保留最近 10 个备份；恢复后自动重启。
 * 尺寸同 dialog_backup（vs_480 宽，列表高 vs_200）。
 */
class BackupDialog(
    context: Context,
    private val appDataManager: AppDataManager,
    private val appPreferences: AppPreferences,
) : PolarisComposeDialog(context) {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val backupDir = File(
        Environment.getExternalStorageDirectory().absolutePath + "/tvbox_backup"
    )
    private val backups = mutableStateListOf<File>()

    init {
        loadBackups()
        setDialogContent {
            PolarisDialogCard(maxWidth = polarisVs(480), contentPadding = polarisVs(20)) {
                PolarisDialogTitle(context.getString(uiR.string.dia_bkres))
                PolarisDialogButton(
                    text = context.getString(uiR.string.btn_backup_now),
                    modifier = Modifier.fillMaxWidth(),
                ) { backup() }
                Spacer(Modifier.height(polarisVs(10)))
                PolarisDialogTitle(context.getString(uiR.string.dia_bkpkg))
                Spacer(Modifier.height(polarisVs(10)))
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(polarisVs(200))
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(polarisVs(10)),
                ) {
                    backups.forEach { dir ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            PolarisDialogOption(
                                text = dir.name,
                                selected = false,
                                modifier = Modifier.weight(1f),
                                onClick = { restore(dir) },
                            )
                            Spacer(Modifier.width(polarisVs(5)))
                            BackupDeleteButton { delete(dir) }
                        }
                    }
                }
            }
        }
    }

    /** 扫描备份目录，名称倒序，仅保留最近 10 个 */
    private fun loadBackups() {
        backups.clear()
        if (backupDir.exists()) {
            val dirs = backupDir.listFiles()
                ?.filter { it.isDirectory }
                ?.sortedByDescending { it.name }
                ?.toMutableList()
                ?: mutableListOf()
            while (dirs.size > 10) {
                dirs.removeAt(dirs.lastIndex).deleteRecursively()
            }
            backups.addAll(dirs)
        }
    }

    /** 立即备份：数据库 + 偏好数据 */
    private fun backup() {
        scope.launch {
            val time = SimpleDateFormat("yyyy-MM-dd-HHmmss", Locale.getDefault()).format(Date())
            val dir = File(backupDir, time)
            val ok = withContext(Dispatchers.IO) {
                try {
                    // 先同步 MMKV 落盘，确保偏好备份到最新数据
                    appPreferences.flush()
                    dir.mkdirs()
                    val dbOk = appDataManager.backup(File(dir, "sqlite"))
                    val prefsOk = backupPrefs(File(dir, "prefs"))
                    if (!dbOk || !prefsOk) {
                        dir.deleteRecursively()
                    }
                    dbOk && prefsOk
                } catch (t: Throwable) {
                    dir.deleteRecursively()
                    false
                }
            }
            if (ok) {
                toast(uiR.string.toast_backup_ok)
                loadBackups()
                restartApp()
            } else {
                toast(uiR.string.toast_backup_fail)
            }
        }
    }

    /** 复制 MMKV 偏好文件到备份目录（保留原文件名，含 crc 校验文件） */
    private fun backupPrefs(targetDir: File): Boolean {
        val prefsDir = File(context.filesDir, "mmkv")
        if (!prefsDir.exists()) return true
        var copied = false
        prefsDir.listFiles()?.forEach { file ->
            targetDir.mkdirs()
            FileUtils.copyFile(file, File(targetDir, file.name))
            copied = true
        }
        return copied
    }

    /** 恢复备份并重启 */
    private fun restore(dir: File) {
        scope.launch {
            val dbFile = File(dir, "sqlite")
            val result = withContext(Dispatchers.IO) {
                if (!appDataManager.isBackupCompatible(dbFile)) {
                    return@withContext RESULT_VERSION_MISMATCH
                }
                try {
                    val prefsDir = File(dir, "prefs")
                    var ok = dbFile.exists() && appDataManager.restore(dbFile)
                    if (prefsDir.exists()) {
                        ok = ok && restorePrefs(prefsDir)
                    }
                    if (ok) RESULT_OK else RESULT_FAIL
                } catch (t: Throwable) {
                    RESULT_FAIL
                }
            }
            when (result) {
                RESULT_OK -> {
                    toast(uiR.string.toast_restore_ok)
                    restartApp()
                }
                RESULT_VERSION_MISMATCH -> toast(uiR.string.toast_restore_version_mismatch)
                else -> toast(uiR.string.toast_restore_fail)
            }
        }
    }

    /** 将备份目录下的偏好文件写回 MMKV 目录（先写临时文件再原子替换） */
    private fun restorePrefs(sourceDir: File): Boolean {
        val prefsDir = File(context.filesDir, "mmkv")
        prefsDir.mkdirs()
        val files = sourceDir.listFiles() ?: return true
        var restored = false
        files.forEach { src ->
            val target = File(prefsDir, src.name)
            val tmp = File(prefsDir, "${src.name}.tmp")
            FileUtils.copyFile(src, tmp)
            if (target.exists()) target.delete()
            tmp.renameTo(target)
            restored = true
        }
        return restored
    }

    private fun delete(dir: File) {
        dir.deleteRecursively()
        loadBackups()
    }

    private fun restartApp() {
        val intent = context.packageManager.getLaunchIntentForPackage(context.packageName)
        intent?.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_NEW_TASK)
        if (intent != null) context.startActivity(intent)
        Process.killProcess(Process.myPid())
    }

    private fun toast(resId: Int) {
        PolarisToast.makeText(context, context.getString(resId), Toast.LENGTH_SHORT).show()
    }

    companion object {
        private const val RESULT_OK = 1
        private const val RESULT_FAIL = 0
        private const val RESULT_VERSION_MISMATCH = -1
    }
}

@androidx.compose.runtime.Composable
private fun BackupDeleteButton(onClick: () -> Unit) {
    val shape = RoundedCornerShape(10.dp)
    Box(
        modifier = Modifier
            .size(polarisVs(50))
            .background(MaterialTheme.colorScheme.surfaceVariant, shape)
            .polarisFocus(shape = shape, scale = 1.04f, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            painter = painterResource(uiR.drawable.icon_delete),
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(polarisVs(30)),
        )
    }
}
