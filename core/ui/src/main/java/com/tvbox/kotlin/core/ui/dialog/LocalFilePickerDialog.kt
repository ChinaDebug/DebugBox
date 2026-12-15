package com.tvbox.kotlin.core.ui.dialog

import android.content.Context
import android.os.Environment
import android.widget.Toast
import com.tvbox.kotlin.core.ui.toast.PolarisToast
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.tvbox.kotlin.core.design.focus.polarisFocus
import com.tvbox.kotlin.core.ui.R as uiR
import com.tvbox.kotlin.core.ui.dialog.compose.PolarisComposeDialog
import com.tvbox.kotlin.core.ui.dialog.compose.PolarisDialogButton
import com.tvbox.kotlin.core.ui.dialog.compose.PolarisDialogCard
import com.tvbox.kotlin.core.ui.dialog.compose.polarisVs
import java.io.File

/**
 * 本地文件/文件夹选择对话框（Compose 版）。
 * 支持文件夹选择（本地盘）和文件选择（字幕/壁纸等），兼容 TV 遥控器焦点与手机触摸。
 * 文件选择模式按扩展名过滤（[extensions]），点击文件即回调路径。
 * 尺寸为 vs_600 宽，列表 vs_200~340 高。
 */
class LocalFilePickerDialog(context: Context) : PolarisComposeDialog(context) {

    /** 选择模式：FOLDER 选择文件夹；FILE 选择文件 */
    enum class PickMode {
        FOLDER, FILE
    }

    interface OnPathSelectedListener {
        fun onPathSelected(path: String)
    }

    var onPathSelectedListener: OnPathSelectedListener? = null

    var mode: PickMode = PickMode.FOLDER
    var startPath: String? = null

    /** 文件模式下的扩展名白名单（不带点），为空时不过滤 */
    var extensions: List<String> = emptyList()

    private val currentDirState = mutableStateOf<File?>(null)
    private val filesState = mutableStateListOf<File>()

    init {
        initStartDir()
        refreshFiles()
        setDialogContent { close ->
            PolarisDialogCard(maxWidth = polarisVs(600), contentPadding = polarisVs(20)) {
                Text(
                    text = currentDirState.value?.absolutePath
                        ?: stringResource(uiR.string.local_file_picker_title),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface,
                    textAlign = TextAlign.Center,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(polarisVs(10)))
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = polarisVs(200), max = polarisVs(340)),
                    verticalArrangement = Arrangement.spacedBy(polarisVs(10)),
                ) {
                    items(filesState) { file ->
                        FileRow(file) {
                            if (file.isDirectory) {
                                currentDirState.value = file
                                refreshFiles()
                            } else if (mode == PickMode.FILE) {
                                onPathSelectedListener?.onPathSelected(file.absolutePath)
                                close()
                            }
                        }
                    }
                }
                Spacer(Modifier.height(polarisVs(20)))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(polarisVs(20)),
                ) {
                    // 文件选择模式下不显示"选择当前文件夹"
                    if (mode == PickMode.FOLDER) {
                        PolarisDialogButton(
                            text = stringResource(uiR.string.local_file_picker_select_current),
                            modifier = Modifier.weight(1f),
                        ) {
                            currentDirState.value?.let {
                                onPathSelectedListener?.onPathSelected(it.absolutePath)
                            }
                            close()
                        }
                    }
                    PolarisDialogButton(
                        text = stringResource(uiR.string.local_file_picker_parent),
                        modifier = Modifier.weight(1f),
                    ) { navigateToParent() }
                }
            }
        }
    }

    private fun initStartDir() {
        startPath?.let {
            val startFile = File(it)
            if (startFile.exists()) {
                currentDirState.value = if (startFile.isDirectory) startFile else startFile.parentFile
            }
        }
        if (currentDirState.value == null) {
            currentDirState.value = Environment.getExternalStorageDirectory()
        }
        val dir = currentDirState.value
        if (dir == null || !dir.canRead()) {
            currentDirState.value = context.filesDir
        }
    }

    private fun navigateToParent() {
        val parent = currentDirState.value?.parentFile
        if (parent != null && parent.canRead()) {
            currentDirState.value = parent
            refreshFiles()
        } else {
            PolarisToast.makeText(
                context,
                context.getString(uiR.string.local_file_picker_parent),
                Toast.LENGTH_SHORT,
            ).show()
        }
    }

    private fun refreshFiles() {
        val dir = currentDirState.value ?: return
        val files = dir.listFiles { file ->
            when {
                file.isDirectory -> true
                mode == PickMode.FOLDER -> false
                extensions.isEmpty() -> true
                else -> {
                    val name = file.name.lowercase()
                    extensions.any { name.endsWith("." + it.lowercase()) }
                }
            }
        }?.toMutableList() ?: mutableListOf()
        // 文件夹排在前面，文件排在后面，同类型按名称排序
        files.sortWith { o1, o2 ->
            when {
                o1.isDirectory && !o2.isDirectory -> -1
                !o1.isDirectory && o2.isDirectory -> 1
                else -> o1.name.compareTo(o2.name, ignoreCase = true)
            }
        }
        filesState.clear()
        filesState.addAll(files)
    }

    @androidx.compose.runtime.Composable
    private fun FileRow(file: File, onClick: () -> Unit) {
        val shape = RoundedCornerShape(10.dp)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = polarisVs(50))
                .clip(shape)
                .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f), shape)
                .polarisFocus(shape = shape, scale = 1.01f, onClick = onClick)
                .padding(horizontal = polarisVs(15), vertical = polarisVs(10)),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (file.isDirectory) {
                Image(
                    painter = painterResource(uiR.drawable.icon_folder),
                    contentDescription = null,
                    modifier = Modifier.size(polarisVs(40)),
                )
                Spacer(Modifier.width(polarisVs(10)))
            }
            Text(
                text = file.name,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}
