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
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed as gridItemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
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
import androidx.compose.ui.text.style.TextAlign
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
import java.util.Locale

/** 取宿主 Activity：View 弹窗（类型选择/配置面板）需要 Activity 上下文 */
private tailrec fun Context.findHostActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findHostActivity()
    else -> null
}

/**
 * 网盘页 Compose 入口。
 *
 * 顶栏：返回上级由系统返回键触发；文件浏览态显示排序，视图切换/添加/删除常驻。
 * 内容：支持网格图标与列表两种显示模式，模式持久化；删除模式下驱动器显示删除标记。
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
    val viewMode by viewModel.viewMode.collectAsStateWithLifecycle()
    // 两种布局各自记住滚动位置，切换模式后回到原处
    val listState = rememberLazyListState()
    val gridState = rememberLazyGridState()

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
            // 图标表示点击后切换到的模式：网格态显示列表图标，列表态显示网格图标
            val isGrid = viewMode == DriveViewModel.VIEW_MODE_GRID
            HeaderIcon(
                iconRes = if (isGrid) uiR.drawable.icon_view_list else uiR.drawable.icon_view_grid,
                onClick = {
                    viewModel.setViewMode(
                        if (isGrid) DriveViewModel.VIEW_MODE_LIST else DriveViewModel.VIEW_MODE_GRID
                    )
                },
            )
            Spacer(Modifier.width(8.dp))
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
        } else if (viewMode == DriveViewModel.VIEW_MODE_GRID) {
            LazyVerticalGrid(
                columns = GridCells.Adaptive(minSize = 116.dp),
                state = gridState,
                modifier = Modifier.weight(1f).fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                contentPadding = PaddingValues(vertical = 6.dp),
            ) {
                gridItemsIndexed(items, key = { _, item -> itemKey(item) }) { _, item ->
                    DriveCard(
                        item = item,
                        deleteMode = deleteMode,
                        onClick = { onItemClick(item) },
                        onLongClick = { viewModel.toggleDeleteMode() },
                    )
                }
            }
        } else {
            LazyColumn(
                state = listState,
                modifier = Modifier.weight(1f).fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                contentPadding = PaddingValues(vertical = 6.dp),
            ) {
                itemsIndexed(items, key = { _, item -> itemKey(item) }) { _, item ->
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

/** 列表项稳定 key：驱动器用主键，其余用目录路径+名称，排序或切换模式时焦点不串位 */
private fun itemKey(item: DriveFolderFile): String =
    item.getDriveData()?.let { "drive:${it.id}" }
        ?: "${item.getAccessingPathStr()}${item.name.orEmpty()}"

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

/** 网格图标卡片：大图标 + 名称（最多两行）+ 类型/日期，删除模式下驱动器右上角显示删除标记 */
@Composable
private fun DriveCard(
    item: DriveFolderFile,
    deleteMode: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
) {
    val shape = RoundedCornerShape(12.dp)
    var focused by remember { mutableStateOf(false) }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 116.dp)
            .clip(shape)
            .background(
                if (focused) MaterialTheme.colorScheme.primary.copy(alpha = 0.30f)
                else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                shape,
            )
            .onFocusChanged { focused = it.isFocused }
            .polarisFocus(
                shape = shape,
                scale = 1.04f,
                focusBackground = Color.Transparent,
                onClick = onClick,
                onLongClick = onLongClick,
            )
            .padding(horizontal = 10.dp, vertical = 10.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Box(Modifier.size(44.dp), contentAlignment = Alignment.Center) {
            Icon(
                painter = painterResource(iconRes(item)),
                contentDescription = null,
                // 目录用主题色突出，与 Windows 文件夹图标的视觉分层一致
                tint = if (item.isDrive() || !item.isFile) MaterialTheme.colorScheme.primary
                else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(34.dp),
            )
            if (deleteMode && item.isDrive()) {
                Icon(
                    painter = painterResource(uiR.drawable.icon_trash_solid),
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.error,
                    modifier = Modifier.align(Alignment.TopEnd).size(16.dp),
                )
            }
        }
        Spacer(Modifier.height(6.dp))
        Text(
            text = item.name.orEmpty(),
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.onSurface,
            textAlign = TextAlign.Center,
            // 固定两行高度，让同行卡片高度一致
            minLines = 2,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.fillMaxWidth(),
        )
        // 空副标题用空格占位，保证同行卡片高度一致
        Text(
            text = gridSubtitle(item).ifEmpty { " " },
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

/** 网格卡片副标题：文件显示类型，目录显示修改日期（仅日期部分） */
private fun gridSubtitle(item: DriveFolderFile): String =
    if (item.isFile) item.fileType.orEmpty()
    else item.getFormattedLastModified().take(DATE_PREFIX_LENGTH)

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

    item.isFile -> fileIconRes(item.fileType)

    else -> uiR.drawable.icon_folder
}

/** 按扩展名匹配常见格式图标，未识别的格式归为通用文件 */
@DrawableRes
private fun fileIconRes(fileType: String?): Int {
    val ext = fileType?.trim()?.uppercase(Locale.ROOT).orEmpty()
    return when {
        StorageDriveType.isVideoType(ext) -> uiR.drawable.icon_film
        StorageDriveType.isAudioType(ext) -> uiR.drawable.icon_music
        ext in IMAGE_TYPES -> uiR.drawable.icon_image
        ext in SUBTITLE_TYPES -> uiR.drawable.icon_subtitle
        ext in ARCHIVE_TYPES -> uiR.drawable.icon_archive
        ext in DOCUMENT_TYPES -> uiR.drawable.icon_document
        else -> uiR.drawable.icon_file
    }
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

/** 修改日期字符串 MM/dd/yyyy HH:mm:ss 中日期部分的长度 */
private const val DATE_PREFIX_LENGTH = 10

/** 图片扩展名集合 */
private val IMAGE_TYPES = setOf(
    "JPG", "JPEG", "PNG", "GIF", "BMP", "WEBP", "SVG", "HEIC", "HEIF", "AVIF", "ICO", "TIFF", "TIF", "RAW"
)

/** 字幕扩展名集合 */
private val SUBTITLE_TYPES = setOf("SRT", "ASS", "SSA", "SUB", "VTT", "SMI", "SUP", "IDX", "PGS")

/** 压缩包扩展名集合 */
private val ARCHIVE_TYPES = setOf("ZIP", "RAR", "7Z", "TAR", "GZ", "BZ2", "XZ", "TGZ", "ZST")

/** 文档扩展名集合 */
private val DOCUMENT_TYPES = setOf(
    "TXT", "MD", "PDF", "DOC", "DOCX", "XLS", "XLSX", "PPT", "PPTX", "EPUB", "MOBI", "AZW3", "CSV", "JSON", "LOG", "NFO"
)
