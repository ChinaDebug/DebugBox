package com.tvbox.kotlin.feature.drive.ui.compose

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.widget.Toast
import com.tvbox.kotlin.core.ui.toast.PolarisToast
import androidx.activity.compose.BackHandler
import androidx.annotation.DrawableRes
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tvbox.kotlin.core.common.bean.DriveFolderFile
import com.tvbox.kotlin.core.common.util.PlayExtras
import com.tvbox.kotlin.core.common.util.StorageDriveType
import com.tvbox.kotlin.feature.drive.ui.DrivePlaylistBuilder
import com.tvbox.kotlin.core.design.component.PolarisEmpty
import com.tvbox.kotlin.core.design.icon.PolarisIcons
import com.tvbox.kotlin.core.design.focus.polarisFocus
import com.tvbox.kotlin.core.ui.R as uiR
import com.tvbox.kotlin.feature.drive.ui.DriveViewModel
import com.tvbox.kotlin.feature.drive.ui.showDriveAddDialog
import com.tvbox.kotlin.feature.drive.ui.showDriveSortDialog

/** 取宿主 Activity：View 弹窗（类型选择/配置面板）需要 Activity 上下文 */
private tailrec fun Context.findHostActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findHostActivity()
    else -> null
}

/**
 * 网盘页 Compose 入口。
 *
 * 顶栏：返回上级由系统返回键触发；文件浏览态显示排序，添加与删除常驻。
 * 列表：驱动器/文件夹/文件统一行式布局，删除模式下驱动器显示删除图标。
 */
@Composable
fun DriveScreen(
    viewModel: DriveViewModel,
    onOpenSort: () -> Unit,
    onOpenAdd: () -> Unit,
    onItemClick: (DriveFolderFile) -> Unit,
) {
    val context = LocalContext.current
    val items by viewModel.items.collectAsStateWithLifecycle()
    val deleteMode by viewModel.deleteMode.collectAsStateWithLifecycle()
    val currentFolder by viewModel.currentFolder.collectAsStateWithLifecycle()

    // 仅删除模式与子目录浏览时接管返回，根目录的返回交给首页处理
    BackHandler(enabled = deleteMode || viewModel.canGoBack()) {
        if (deleteMode) viewModel.toggleDeleteMode() else viewModel.goBack()
    }

    Column(Modifier.fillMaxSize().padding(horizontal = 24.dp, vertical = 8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier
                    .width(4.dp)
                    .height(24.dp)
                    .clip(RoundedCornerShape(2.dp))
                    .background(MaterialTheme.colorScheme.primary),
            )
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    text = currentFolder?.name?.takeIf { it.isNotBlank() }
                        ?: stringResource(uiR.string.act_drive),
                    style = MaterialTheme.typography.headlineMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                // 进入子目录后给出完整路径：网盘名 / 上级目录 / 当前目录，避免只看到孤立目录名
                val breadcrumb = remember(currentFolder) { buildBreadcrumb(currentFolder) }
                if (breadcrumb.isNotEmpty()) {
                    Text(
                        text = breadcrumb,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            if (currentFolder != null) {
                HeaderIcon(iconRes = uiR.drawable.icon_sort, onClick = onOpenSort)
                Spacer(Modifier.width(8.dp))
            }
            HeaderIcon(iconRes = uiR.drawable.icon_circle_plus, onClick = onOpenAdd)
            Spacer(Modifier.width(8.dp))
            HeaderIcon(
                iconRes = uiR.drawable.icon_trash_solid,
                tint = if (deleteMode) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                onClick = {
                    if (items.isEmpty()) {
                        PolarisToast.makeText(context, uiR.string.toast_no_drive, Toast.LENGTH_SHORT).show()
                    } else {
                        viewModel.toggleDeleteMode()
                    }
                },
            )
        }
        Spacer(Modifier.height(10.dp))
        if (items.isEmpty()) {
            PolarisEmpty(
                title = stringResource(
                    if (currentFolder == null) uiR.string.toast_no_drive else uiR.string.toast_no_result
                ),
                modifier = Modifier.weight(1f),
                icon = PolarisIcons.Folder,
            )
        } else {
            LazyColumn(
                modifier = Modifier.weight(1f).fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                contentPadding = PaddingValues(vertical = 6.dp),
            ) {
                itemsIndexed(items) { _, item ->
                    DriveRow(
                        item = item,
                        deleteMode = deleteMode,
                        onClick = { onItemClick(item) },
                        onLongClick = { viewModel.toggleDeleteMode() },
                    )
                }
            }
        }
    }
}

/**
 * 首页内嵌网盘：浏览、进入目录与播放均留在首页右侧；
 * 添加/排序仍需完整弹窗能力，跳转到独立网盘页处理。
 */
@Composable
fun DriveScreenEmbedded(
    viewModel: DriveViewModel,
    navigator: com.tvbox.kotlin.core.ui.AppNavigator,
) {
    val context = LocalContext.current
    val toast: String? by viewModel.toast.collectAsStateWithLifecycle(initialValue = null as String?)
    androidx.compose.runtime.LaunchedEffect(toast) {
        toast?.let { PolarisToast.makeText(context, it, Toast.LENGTH_SHORT).show() }
    }
    DriveScreen(
        viewModel = viewModel,
        // 添加与排序在首页内直接弹窗，不再跳到独立网盘页
        onOpenSort = { context.findHostActivity()?.let { showDriveSortDialog(it, viewModel) } },
        onOpenAdd = { context.findHostActivity()?.let { showDriveAddDialog(it, viewModel) } },
        onItemClick = { item ->
            if (viewModel.deleteMode.value) {
                if (item.isDrive()) {
                    item.getDriveData()?.let { drive ->
                        viewModel.removeDrive(drive.id)
                        PolarisToast.makeText(
                            context,
                            context.getString(uiR.string.toast_drive_deleted, item.name),
                            Toast.LENGTH_SHORT,
                        ).show()
                    }
                }
            } else if (item.isDrive() || !item.isFile) {
                viewModel.browseFolder(item)
            } else if (StorageDriveType.isPlayableType(item.fileType)) {
                // 点击时快照当前目录列表，异步解析直链期间目录可能被切换
                val dirFiles = viewModel.items.value
                val folderName = viewModel.currentFolder.value?.name
                // Alist 需按文件路径换取直链，统一走异步解析；音频由播放器自动进入纯音频模式
                viewModel.resolvePlayUrl(item) { url ->
                    if (url.isNullOrEmpty()) {
                        PolarisToast.makeText(context, uiR.string.toast_file_addr_failed, Toast.LENGTH_SHORT).show()
                    } else {
                        navigator.goPlay(context, url, item.name, extras = drivePlayExtras(item, dirFiles, folderName))
                    }
                }
            } else {
                PolarisToast.makeText(context, uiR.string.toast_preview_unsupported, Toast.LENGTH_SHORT).show()
            }
        },
    )
}

/** 组装网盘播放扩展：剧集/字幕会话、WebDAV 认证头与 ISO 标记，会话只存文件标识 */
private fun drivePlayExtras(
    file: DriveFolderFile,
    dirFiles: List<DriveFolderFile>,
    folderName: String?,
): android.content.Intent? {
    val root = findDriveRoot(file)
    val headers = org.json.JSONArray()
    if (root?.getDriveType() == StorageDriveType.TYPE.WEBDAV) {
        root.getWebDAVBase64Credential()?.let { credential ->
            headers.put(org.json.JSONObject().apply {
                put("name", "authorization")
                put("value", "Basic $credential")
            })
        }
    }
    if (file.fileType.equals("ISO", ignoreCase = true)) {
        headers.put(org.json.JSONObject().apply {
            put("name", "TVBox-Iso")
            put("value", "1")
        })
    }
    val extras = android.content.Intent()
    if (root != null) {
        DrivePlaylistBuilder.buildPlayData(file, folderName, dirFiles, root)?.let { data ->
            extras.putExtra(PlayExtras.VOD_INFO, data.vodInfo)
            extras.putExtra(PlayExtras.PLAY_MODE, PlayExtras.MODE_DRIVE)
            extras.putExtra(PlayExtras.DRIVE_SESSION, data.session.encode())
        }
    }
    if (headers.length() > 0) {
        extras.putExtra(
            PlayExtras.PLAYER_CFG,
            org.json.JSONObject().put("headers", headers).toString(),
        )
    }
    return extras.extras?.takeIf { !it.isEmpty }?.let { extras }
}

private fun findDriveRoot(file: DriveFolderFile): DriveFolderFile? {
    var node: DriveFolderFile? = file
    while (node != null && !node.isDrive()) node = node.parentFolder
    return node
}

@Composable
private fun DriveRow(
    item: DriveFolderFile,
    deleteMode: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
) {
    val shape = RoundedCornerShape(12.dp)
    var focused by remember { mutableStateOf(false) }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            // 双行列表项基准 52dp；用最小高度而非固定值，字号档位放大时随内容增高避免副标题被截断
            .heightIn(min = 52.dp)
            .clip(shape)
            // 与全站统一：常态玻璃底，聚焦时主题色高亮
            .background(
                if (focused) MaterialTheme.colorScheme.primary.copy(alpha = 0.30f)
                else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                shape,
            )
            .onFocusChanged { focused = it.isFocused }
            .polarisFocus(
                shape = shape,
                scale = 1.01f,
                // 聚焦底色由本组件自行绘制，关闭统一底色避免双层提亮
                focusBackground = Color.Transparent,
                onClick = onClick,
                onLongClick = onLongClick,
            )
            .padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            painter = painterResource(iconRes(item)),
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(24.dp),
        )
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                text = item.name.orEmpty(),
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            val subtitle = buildList {
                if (item.isFile) item.fileType?.takeIf { it.isNotEmpty() }?.let { add(it) }
                val date = item.getFormattedLastModified()
                if (date.isNotEmpty()) add(date)
            }.joinToString("  ")
            if (subtitle.isNotEmpty()) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        if (deleteMode && item.isDrive()) {
            Spacer(Modifier.width(8.dp))
            Icon(
                painter = painterResource(uiR.drawable.icon_trash_solid),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.error,
                modifier = Modifier.size(20.dp),
            )
        }
    }
}

@Composable
private fun HeaderIcon(
    @DrawableRes iconRes: Int,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    tint: Color = MaterialTheme.colorScheme.onSurface,
) {
    val shape = RoundedCornerShape(10.dp)
    var focused by remember { mutableStateOf(false) }
    Box(
        modifier = modifier
            // 34dp 与历史/收藏页顶部操作按钮等高，避免切页时标题上下跳变
            .size(34.dp)
            .clip(shape)
            .background(
                if (focused) MaterialTheme.colorScheme.primary.copy(alpha = 0.30f)
                else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                shape,
            )
            .onFocusChanged { focused = it.isFocused }
            .polarisFocus(
                shape = shape,
                scale = 1.04f,
                // 聚焦底色由本组件自行绘制，关闭统一底色避免双层提亮
                focusBackground = Color.Transparent,
                onClick = onClick,
            ),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            painter = painterResource(iconRes),
            contentDescription = null,
            tint = tint,
            modifier = Modifier.size(17.dp),
        )
    }
}

@DrawableRes
private fun iconRes(item: DriveFolderFile): Int = when {
    item.isDrive() -> when (item.getDriveType()) {
        StorageDriveType.TYPE.WEBDAV -> uiR.drawable.icon_circle_node
        StorageDriveType.TYPE.ALISTWEB -> uiR.drawable.icon_alist
        else -> uiR.drawable.icon_sdcard
    }

    item.isFile -> if (StorageDriveType.isVideoType(item.fileType)) {
        uiR.drawable.icon_film
    } else {
        uiR.drawable.icon_file
    }

    else -> uiR.drawable.icon_folder
}

/**
 * 目录面包屑：网盘名 / 上级目录 / 当前目录。
 * 仅一段（当前目录即网盘根）时不显示，避免与标题重复；路径过长时保留末尾两级。
 */
private fun buildBreadcrumb(folder: DriveFolderFile?): String {
    if (folder == null) return ""
    val names = ArrayList<String>()
    var node: DriveFolderFile? = folder
    while (node != null) {
        node.name?.takeIf { it.isNotBlank() }?.let { names.add(0, it) }
        if (node.isDrive()) break
        node = node.parentFolder
    }
    if (names.size <= 1) return ""
    val full = names.joinToString(" / ")
    return if (full.length > BREADCRUMB_MAX_LENGTH) {
        "… / " + names.takeLast(2).joinToString(" / ")
    } else {
        full
    }
}

/** 面包屑最大展示长度（字符）：超出后只显示末尾两级目录 */
private const val BREADCRUMB_MAX_LENGTH = 48
