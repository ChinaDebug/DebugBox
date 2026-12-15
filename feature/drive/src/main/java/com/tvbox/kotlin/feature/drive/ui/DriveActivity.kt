package com.tvbox.kotlin.feature.drive.ui

import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.os.Bundle
import android.util.TypedValue
import android.widget.Toast
import com.tvbox.kotlin.core.ui.toast.PolarisToast
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.ui.graphics.Color
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.tvbox.kotlin.core.common.AppConstants
import com.tvbox.kotlin.core.common.LOG
import com.tvbox.kotlin.core.common.bean.DriveFolderFile
import com.tvbox.kotlin.core.common.util.AppPreferences
import com.tvbox.kotlin.core.common.util.LocaleHelper
import com.tvbox.kotlin.core.common.util.StorageDriveType
import com.tvbox.kotlin.core.design.scaffold.applyPolarisSystemBars
import com.tvbox.kotlin.core.design.theme.PolarisAccent
import com.tvbox.kotlin.core.design.theme.PolarisTheme
import com.tvbox.kotlin.core.design.window.ProvideWindowSize
import com.tvbox.kotlin.core.ui.AppNavigator
import com.tvbox.kotlin.core.ui.R as uiR
import com.tvbox.kotlin.core.ui.dialog.LocalFilePickerDialog
import com.tvbox.kotlin.core.ui.dialog.SelectDialog
import com.tvbox.kotlin.feature.drive.ui.compose.DriveScreen
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import javax.inject.Inject

/**
 * 网盘页入口（Compose）。
 *
 * 负责主题/语言、播放器参数、添加与排序弹窗；界面由 [DriveScreen] 承载，
 * 返回键的层级回退在 Compose 侧处理。
 */
@AndroidEntryPoint
class DriveActivity : AppCompatActivity() {

    private val viewModel: DriveViewModel by viewModels()

    @Inject
    lateinit var appNavigator: AppNavigator

    @Inject
    lateinit var appPreferences: AppPreferences

    override fun attachBaseContext(newBase: Context) {
        val lang = try {
            if (AppPreferences.getShared(newBase).getInt(AppConstants.HOME_LOCALE, 0) == 0) "zh" else "en"
        } catch (_: Throwable) {
            "zh"
        }
        super.attachBaseContext(LocaleHelper.onAttach(newBase, lang))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        applyThemePreference()
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        applySystemBars()
        val accent = resolveAccentColor()
        setContent {
            ProvideWindowSize {
                PolarisTheme(accent = accent) {
                    DriveScreen(
                        viewModel = viewModel,
                        onBack = { finish() },
                        onOpenSort = ::showSortDialog,
                        onOpenAdd = ::showAddDialog,
                        onItemClick = ::onItemClick,
                    )
                }
            }
        }
        observeToast()
    }

    private fun observeToast() {
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                viewModel.toast.collect { PolarisToast.makeText(this@DriveActivity, it, Toast.LENGTH_SHORT).show() }
            }
        }
    }

    /** 列表点击：删除模式下删除驱动器；否则进入目录或播放视频 */
    private fun onItemClick(item: DriveFolderFile) {
        if (viewModel.deleteMode.value) {
            if (item.isDrive()) {
                val driveData = item.getDriveData() ?: return
                viewModel.removeDrive(driveData.id)
                PolarisToast.makeText(this, getString(uiR.string.toast_drive_deleted, item.name), Toast.LENGTH_SHORT).show()
            }
            return
        }

        if (item.isDrive()) {
            viewModel.browseFolder(item)
        } else if (!item.isFile) {
            viewModel.browseFolder(item)
        } else {
            if (StorageDriveType.isVideoType(item.fileType)) {
                playVideoFile(item)
            } else {
                PolarisToast.makeText(this, getString(uiR.string.toast_preview_unsupported), Toast.LENGTH_SHORT).show()
            }
        }
    }

    /** 播放网盘视频文件，WebDAV 网盘携带 Basic 认证头 */
    private fun playVideoFile(file: DriveFolderFile) {
        val url = file.fileUrl
        if (url.isNullOrEmpty()) {
            PolarisToast.makeText(this, getString(uiR.string.toast_file_addr_failed), Toast.LENGTH_SHORT).show()
            return
        }
        val extras = buildPlayExtras(file)
        appNavigator.goPlay(this, url, file.name, extras = extras)
    }

    /** 向上追溯文件所属的网盘根节点 */
    private fun resolveDrive(file: DriveFolderFile): DriveFolderFile? {
        var node: DriveFolderFile? = file
        while (node != null && !node.isDrive()) {
            node = node.parentFolder
        }
        return node
    }

    /** 按网盘类型构造播放器配置：WebDAV 附带 Basic 认证请求头，ISO 镜像附带类型标记 */
    private fun buildPlayExtras(file: DriveFolderFile): Intent? {
        val headers = JSONArray()
        val drive = resolveDrive(file)
        if (drive?.getDriveType() == StorageDriveType.TYPE.WEBDAV) {
            drive.getWebDAVBase64Credential()?.let { credential ->
                headers.put(JSONObject().apply {
                    put("name", "authorization")
                    put("value", "Basic $credential")
                })
            }
        }
        // 网盘签名直链常不含 .iso 后缀，显式标记避免被当作普通流处理
        if (file.fileType.equals("ISO", ignoreCase = true)) {
            headers.put(JSONObject().apply {
                put("name", "TVBox-Iso")
                put("value", "1")
            })
        }
        if (headers.length() == 0) return null
        return try {
            val cfg = JSONObject().apply { put("headers", headers) }
            Intent().putExtra("playerCfg", cfg.toString())
        } catch (_: Throwable) {
            null
        }
    }

    /**
     * 添加网盘：先弹出存盘类型选择，再按类型打开对应配置弹窗：
     * - 本地目录 → 本地文件夹选择器，选中后直接添加；
     * - WebDAV / Alist 网页 → 对应配置弹窗，确认后添加。
     */
    private fun showAddDialog() {
        val types = StorageDriveType.TYPE.entries
        SelectDialog(
            this,
            getString(uiR.string.drive_select_type),
            types,
            { StorageDriveType.getTypeNames()[it.ordinal] },
            spanCount = 1
        ) { type, _ ->
            when (type) {
                StorageDriveType.TYPE.LOCAL -> {
                    LocalFilePickerDialog(this).apply {
                        onPathSelectedListener = object : LocalFilePickerDialog.OnPathSelectedListener {
                            override fun onPathSelected(path: String) {
                                // 本地目录以路径作为网盘名称
                                viewModel.addDrive(path, StorageDriveType.TYPE.LOCAL, path)
                                PolarisToast.makeText(
                                    this@DriveActivity,
                                    getString(uiR.string.toast_added_local_dir),
                                    Toast.LENGTH_SHORT
                                ).show()
                            }
                        }
                    }.show()
                }

                StorageDriveType.TYPE.WEBDAV -> WebdavDialog(this)
                    .onConfirm { name, type, configJson ->
                        viewModel.addDrive(name, type, configJson)
                        PolarisToast.makeText(this, getString(uiR.string.toast_added_drive, name), Toast.LENGTH_SHORT).show()
                    }
                    .show()

                StorageDriveType.TYPE.ALISTWEB -> AlistDriveDialog(this)
                    .onConfirm { name, type, configJson ->
                        viewModel.addDrive(name, type, configJson)
                        PolarisToast.makeText(this, getString(uiR.string.toast_added_drive, name), Toast.LENGTH_SHORT).show()
                    }
                    .show()
            }
        }.show()
    }

    /** 显示排序方式选择对话框（按名字/修改时间升降序，持久化） */
    private fun showSortDialog() {
        val options = listOf(
            getString(uiR.string.drive_sort_name_asc),
            getString(uiR.string.drive_sort_name_desc),
            getString(uiR.string.drive_sort_time_asc),
            getString(uiR.string.drive_sort_time_desc)
        )
        val current = appPreferences.getInt(AppConstants.STORAGE_DRIVE_SORT, 0)
        SelectDialog(
            this,
            getString(uiR.string.drive_select_sort),
            options,
            { it },
            select = current
        ) { _, pos ->
            appPreferences.putSync(AppConstants.STORAGE_DRIVE_SORT, pos)
            viewModel.setSortType(pos)
        }
    }

    private fun resolveAccentColor(): Color {
        val typedValue = TypedValue()
        theme.resolveAttribute(uiR.attr.color_theme, typedValue, true)
        return if (typedValue.type in TypedValue.TYPE_FIRST_COLOR_INT..TypedValue.TYPE_LAST_COLOR_INT) {
            Color(typedValue.data)
        } else {
            PolarisAccent
        }
    }

    /** 横屏隐藏系统栏，竖屏保留透明沉浸式状态栏 */
    private fun applySystemBars() {
        val landscape = resources.configuration.orientation ==
            Configuration.ORIENTATION_LANDSCAPE
        val lightIcons = (resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) !=
            Configuration.UI_MODE_NIGHT_YES
        applyPolarisSystemBars(window, hide = landscape, lightIcons = lightIcons)
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        // 窗口未获得焦点时下发的系统栏请求会被系统丢弃，获焦后重新应用
        if (hasFocus) applySystemBars()
    }

    /** 按用户主题偏好应用主题，必须在 super.onCreate 之前调用 */
    private fun applyThemePreference() {
        try {
            // 主题样式固定为液态玻璃，不再按多主题偏好切换
            setTheme(uiR.style.NetfxTheme)
        } catch (e: Throwable) {
            LOG.e("applyThemePreference", e)
        }
    }
}
