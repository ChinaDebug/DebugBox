package com.tvbox.kotlin.feature.setting.ui.dialog

import android.content.Context
import android.os.Environment
import android.widget.Toast
import com.tvbox.kotlin.core.ui.toast.PolarisToast
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.tvbox.kotlin.core.common.AppConstants
import com.tvbox.kotlin.core.common.EventHub
import com.tvbox.kotlin.core.common.TypedEvent
import com.tvbox.kotlin.core.common.util.HawkListHelper
import com.tvbox.kotlin.core.design.focus.polarisFocus
import com.tvbox.kotlin.core.server.ControlManager
import com.tvbox.kotlin.core.ui.QRCodeGen
import com.tvbox.kotlin.core.ui.R as uiR
import com.tvbox.kotlin.core.ui.dialog.LocalFilePickerDialog
import com.tvbox.kotlin.core.ui.dialog.compose.PolarisComposeDialog
import com.tvbox.kotlin.core.ui.dialog.compose.PolarisDialogButton
import com.tvbox.kotlin.core.ui.dialog.compose.PolarisDialogCard
import com.tvbox.kotlin.core.ui.dialog.compose.polarisVs
import com.tvbox.kotlin.core.ui.input.polarisTextFieldBorder
import com.tvbox.kotlin.core.ui.input.rememberPolarisEditableText
import com.tvbox.kotlin.core.ui.input.rememberPolarisTextFieldEditing
import com.tvbox.kotlin.core.ui.util.PolarisStoragePermission
import com.tvbox.kotlin.feature.setting.ui.SettingViewModel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * 订阅设置对话框（Compose 版）。
 * 展示本机二维码与访问地址，提供点播/直播/EPG 三个输入框；
 * 点播地址支持历史、清除、本地配置文件选择（file:// 与 ./ 归一化为 clan://localhost/，
 * 经本机 HTTP /file/ 服务读取本地文件）。
 */
class ApiDialog(
    context: Context,
    private val viewModel: SettingViewModel,
    private val controlManager: ControlManager,
) : PolarisComposeDialog(context) {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private val apiState = mutableStateOf(viewModel.apiUrl.value.orEmpty())
    private val liveState = mutableStateOf(viewModel.liveUrl.value.orEmpty())
    private val epgState = mutableStateOf(viewModel.epgUrl.value.orEmpty())

    init {
        setDialogContent { close ->
            // web 订阅设置"确定"推送：仅同步到对应输入框，不保存
            LaunchedEffect(Unit) {
                EventHub.events.collect { event ->
                    if (event is TypedEvent) {
                        when (event.type) {
                            ControlManager.TYPE_API_URL_CHANGE ->
                                (event.payload as? String)?.let { apiState.value = it }
                            ControlManager.TYPE_LIVE_URL_CHANGE ->
                                (event.payload as? String)?.let { liveState.value = it }
                            ControlManager.TYPE_EPG_URL_CHANGE ->
                                (event.payload as? String)?.let { epgState.value = it }
                        }
                    }
                }
            }
            val address = remember {
                runCatching { controlManager.startServer() }
                val base = runCatching { controlManager.getAddress(false) }.getOrDefault("")
                // 订阅二维码直达订阅面板，避免落到 Web 默认搜索页
                if (base.isEmpty()) "" else "${base}api.html"
            }
            val qrCode = remember(address) {
                runCatching { QRCodeGen.generateBitmap(address, 300, 300)?.asImageBitmap() }.getOrNull()
            }
            val landscape = LocalConfiguration.current.screenWidthDp >=
                LocalConfiguration.current.screenHeightDp

            PolarisDialogCard(maxWidth = polarisVs(1020), contentPadding = polarisVs(30)) {
                if (landscape) {
                    Row(Modifier.fillMaxWidth()) {
                        QrPanel(qrCode, Modifier.width(polarisVs(300)), polarisVs(300))
                        Spacer(Modifier.width(polarisVs(20)))
                        Column(Modifier.weight(1f)) {
                            // 说明文字：位于输入框上方居中显示
                            Text(
                                text = stringResource(uiR.string.api_scan_hint, address),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                textAlign = TextAlign.Center,
                                modifier = Modifier.fillMaxWidth(),
                            )
                            Spacer(Modifier.height(polarisVs(10)))
                            UrlFields(
                                    apiState = apiState,
                                    liveState = liveState,
                                    epgState = epgState,
                                    onApiHistory = { showApiHistory { apiState.value = it } },
                                    onLiveHistory = { showLiveHistory { liveState.value = it } },
                                    onEpgHistory = { showEpgHistory { epgState.value = it } },
                                    onApiLocal = {
                                        pickLocalConfigFile(listOf("json", "txt")) { clan ->
                                            apiState.value = clan
                                            if (clan != viewModel.apiUrl.value) {
                                                scope.launch {
                                                    viewModel.saveApiUrl(clan)
                                                    toast(uiR.string.toast_cache_cleared)
                                                }
                                            }
                                        }
                                    },
                                    onLiveLocal = {
                                        pickLocalConfigFile(listOf("txt", "json", "m3u")) { clan ->
                                            liveState.value = clan
                                            if (clan != viewModel.liveUrl.value) {
                                                scope.launch { viewModel.saveLiveUrl(clan) }
                                            }
                                        }
                                    },
                                    onEpgLocal = {
                                        pickLocalConfigFile(listOf("xml", "gz", "json")) { clan ->
                                            epgState.value = clan
                                            if (clan != viewModel.epgUrl.value) {
                                                scope.launch { viewModel.saveEpgUrl(clan) }
                                            }
                                        }
                                    },
                                    onApiClear = { apiState.value = "" },
                                    onLiveClear = { liveState.value = "" },
                                    onEpgClear = { epgState.value = "" },
                                )
                                Spacer(Modifier.height(polarisVs(10)))
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    // 说明文字靠左，确定按钮固定宽在右，不改变原有按钮交互
                                    Text(
                                        text = stringResource(uiR.string.api_url_switch_hint),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.weight(1f),
                                    )
                                    Spacer(Modifier.width(polarisVs(12)))
                                    PolarisDialogButton(
                                        text = context.getString(uiR.string.dialog_confirm),
                                        modifier = Modifier.width(polarisVs(120)),
                                        primary = true,
                                    ) {
                                        submit(close)
                                    }
                                }
                            }
                        }
                } else {
                    // 竖屏面向移动端：本机二维码/访问地址无使用场景，直接隐藏，只保留地址输入
                    Column(Modifier.fillMaxWidth()) {
                        UrlFields(
                            apiState = apiState,
                            liveState = liveState,
                            epgState = epgState,
                            onApiHistory = { showApiHistory { apiState.value = it } },
                            onLiveHistory = { showLiveHistory { liveState.value = it } },
                            onEpgHistory = { showEpgHistory { epgState.value = it } },
                            onApiLocal = {
                                pickLocalConfigFile(listOf("json", "txt")) { clan ->
                                    apiState.value = clan
                                    if (clan != viewModel.apiUrl.value) {
                                        scope.launch {
                                            viewModel.saveApiUrl(clan)
                                            toast(uiR.string.toast_cache_cleared)
                                        }
                                    }
                                }
                            },
                            onLiveLocal = {
                                pickLocalConfigFile(listOf("txt", "json", "m3u")) { clan ->
                                    liveState.value = clan
                                    if (clan != viewModel.liveUrl.value) {
                                        scope.launch { viewModel.saveLiveUrl(clan) }
                                    }
                                }
                            },
                            onEpgLocal = {
                                pickLocalConfigFile(listOf("xml", "gz", "json")) { clan ->
                                    epgState.value = clan
                                    if (clan != viewModel.epgUrl.value) {
                                        scope.launch { viewModel.saveEpgUrl(clan) }
                                    }
                                }
                            },
                            onApiClear = { apiState.value = "" },
                            onLiveClear = { liveState.value = "" },
                            onEpgClear = { epgState.value = "" },
                        )
                        Spacer(Modifier.height(polarisVs(10)))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            // 说明文字靠左，确定按钮固定宽在右，不改变原有按钮交互
                            Text(
                                text = stringResource(uiR.string.api_url_switch_hint),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.weight(1f),
                            )
                            Spacer(Modifier.width(polarisVs(12)))
                            PolarisDialogButton(
                                text = context.getString(uiR.string.dialog_confirm),
                                modifier = Modifier.width(polarisVs(120)),
                                primary = true,
                            ) {
                                submit(close)
                            }
                        }
                    }
                }
            }
        }
    }

    /** 确定：归一化地址并保存（点播/直播/EPG 统一将 file:// 与 ./ 转成本机 clan 地址） */
    private fun submit(close: () -> Unit) {
        val newApi = normalizeConfigAddress(apiState.value.trim())
        val newLive = normalizeConfigAddress(liveState.value.trim())
        val newEpg = normalizeConfigAddress(epgState.value.trim())
        if (newApi.isNotEmpty()) {
            HawkListHelper.addToList(AppConstants.API_HISTORY, newApi, 20)
            scope.launch {
                if (newApi != viewModel.apiUrl.value) {
                    viewModel.saveApiUrl(newApi)
                    toast(uiR.string.toast_cache_cleared)
                }
            }
        }
        if (newLive.isNotEmpty()) {
            HawkListHelper.addToList(AppConstants.LIVE_HISTORY, newLive, 20)
        }
        if (newEpg.isNotEmpty()) {
            HawkListHelper.addToList(AppConstants.EPG_HISTORY, newEpg, 20)
        }
        scope.launch {
            viewModel.saveLiveUrl(newLive)
            viewModel.saveEpgUrl(newEpg)
        }
        close()
    }

    private fun showApiHistory(onPick: (String) -> Unit) {
        val history = HawkListHelper.getList(AppConstants.API_HISTORY)
        if (history.isEmpty()) {
            toast(uiR.string.toast_no_api_history)
            return
        }
        ApiHistoryDialog(
            context,
            AppConstants.API_HISTORY,
            context.getString(uiR.string.dia_history_list),
        ) { value ->
            onPick(value)
            if (value != viewModel.apiUrl.value) {
                scope.launch {
                    viewModel.saveApiUrl(value)
                    toast(uiR.string.toast_cache_cleared)
                }
            }
        }.show()
    }

    private fun showLiveHistory(onPick: (String) -> Unit) {
        val history = HawkListHelper.getList(AppConstants.LIVE_HISTORY)
        if (history.isEmpty()) {
            toast(uiR.string.toast_no_live_history)
            return
        }
        ApiHistoryDialog(
            context,
            AppConstants.LIVE_HISTORY,
            context.getString(uiR.string.dia_history_live),
        ) { value ->
            onPick(value)
            scope.launch { viewModel.saveLiveUrl(value) }
        }.show()
    }

    private fun showEpgHistory(onPick: (String) -> Unit) {
        val history = HawkListHelper.getList(AppConstants.EPG_HISTORY)
        if (history.isEmpty()) {
            toast(uiR.string.toast_no_epg_history)
            return
        }
        ApiHistoryDialog(
            context,
            AppConstants.EPG_HISTORY,
            context.getString(uiR.string.dia_history_epg),
        ) { value ->
            onPick(value)
            scope.launch { viewModel.saveEpgUrl(value) }
        }.show()
    }

    private fun toast(resId: Int) {
        PolarisToast.makeText(context, context.getString(resId), Toast.LENGTH_SHORT).show()
    }

    /**
     * 归一化配置地址：file:// 与相对路径 ./ 统一转成本机 clan 地址，
     * 经 App 内置 HTTP /file/ 读取本地文件（点播/直播/EPG 共用）。
     */
    private fun normalizeConfigAddress(input: String): String {
        var result = input
        if (result.startsWith("file://")) {
            result = result.replace("file://", "clan://localhost/")
        } else if (result.startsWith("./")) {
            result = result.replace("./", "clan://localhost/")
        }
        return result
    }

    /** 打开本地配置文件选择：选主存储文件转成本机 clan 地址，非主存储路径提示 */
    private fun pickLocalConfigFile(extensions: List<String>, onPicked: (clanUrl: String) -> Unit) {
        val storageRoot = Environment.getExternalStorageDirectory().absolutePath
        // 未授权时选择器只能看到应用私有目录，先引导开启存储权限
        PolarisStoragePermission.ensure(context) {
            LocalFilePickerDialog(context).apply {
                mode = LocalFilePickerDialog.PickMode.FILE
                this.extensions = extensions
                onPathSelectedListener = object : LocalFilePickerDialog.OnPathSelectedListener {
                    override fun onPathSelected(path: String) {
                        val clan = if (path.startsWith(storageRoot)) {
                            "clan://localhost/" + path.removePrefix(storageRoot).trimStart('/')
                        } else {
                            null
                        }
                        if (clan == null) {
                            toast(uiR.string.toast_local_config_unsupported)
                            return
                        }
                        onPicked(clan)
                    }
                }
            }.show()
        }
    }
}

/** 本机访问二维码 */
@Composable
private fun QrPanel(
    qrCode: ImageBitmap?,
    modifier: Modifier,
    qrSize: Dp,
) {
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        if (qrCode != null) {
            Image(
                bitmap = qrCode,
                contentDescription = null,
                modifier = Modifier.size(qrSize),
            )
        }
    }
}

/** 三组订阅地址输入行 */
@Composable
private fun UrlFields(
    apiState: androidx.compose.runtime.MutableState<String>,
    liveState: androidx.compose.runtime.MutableState<String>,
    epgState: androidx.compose.runtime.MutableState<String>,
    onApiHistory: () -> Unit,
    onLiveHistory: () -> Unit,
    onEpgHistory: () -> Unit,
    onApiLocal: () -> Unit,
    onLiveLocal: () -> Unit,
    onEpgLocal: () -> Unit,
    onApiClear: () -> Unit,
    onLiveClear: () -> Unit,
    onEpgClear: () -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(polarisVs(8))) {
        UrlField(
            value = apiState.value,
            hint = stringResource(uiR.string.hint_api_url),
            onValueChange = { apiState.value = it },
            onHistory = onApiHistory,
            onLocal = onApiLocal,
            onClear = onApiClear,
        )
        UrlField(
            value = liveState.value,
            hint = stringResource(uiR.string.hint_live_url),
            onValueChange = { liveState.value = it },
            onHistory = onLiveHistory,
            onLocal = onLiveLocal,
            onClear = onLiveClear,
        )
        UrlField(
            value = epgState.value,
            hint = stringResource(uiR.string.hint_epg_url),
            onValueChange = { epgState.value = it },
            onHistory = onEpgHistory,
            onLocal = onEpgLocal,
            onClear = onEpgClear,
        )
    }
}

/** 单行地址输入 + 历史/本地/清除按钮 */
@Composable
private fun UrlField(
    value: String,
    hint: String,
    onValueChange: (String) -> Unit,
    onHistory: () -> Unit,
    onLocal: () -> Unit,
    onClear: () -> Unit,
) {
    // 聚焦只选中输入框，按 OK/点击才进入编辑并弹输入法；返回键与移出焦点都会收起输入法
    val editor = rememberPolarisTextFieldEditing()
    // 进入编辑时光标统一落在文本末尾，避免追加输入时先跑到开头
    val field = rememberPolarisEditableText(editor, value, onValueChange)
    val shape = RoundedCornerShape(10.dp)
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .weight(1f)
                .heightIn(min = polarisVs(50))
                .background(MaterialTheme.colorScheme.surfaceVariant, shape)
                .polarisTextFieldBorder(editor, shape, idleColor = Color.Transparent)
                .padding(horizontal = polarisVs(8), vertical = polarisVs(10)),
            contentAlignment = Alignment.CenterStart,
        ) {
            if (value.isEmpty()) {
                Text(
                    text = hint,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
                    maxLines = 1,
                )
            }
            BasicTextField(
                value = field.value,
                onValueChange = field::onValueChange,
                singleLine = true,
                readOnly = editor.readOnly,
                textStyle = MaterialTheme.typography.bodySmall.copy(
                    color = MaterialTheme.colorScheme.onSurface,
                ),
                cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                modifier = Modifier
                    .fillMaxWidth()
                    .then(editor.inputModifier()),
            )
        }
        Spacer(Modifier.width(polarisVs(5)))
        ApiRowButton(uiR.drawable.hm_history, onHistory)
        Spacer(Modifier.width(polarisVs(5)))
        ApiRowButton(uiR.drawable.icon_sdcard, onLocal)
        Spacer(Modifier.width(polarisVs(5)))
        ApiRowButton(uiR.drawable.icon_clear, onClear)
    }
}

@Composable
private fun ApiRowButton(iconRes: Int, onClick: () -> Unit) {
    val shape = RoundedCornerShape(10.dp)
    Box(
        modifier = Modifier
            .size(polarisVs(50))
            .background(MaterialTheme.colorScheme.surfaceVariant, shape)
            .polarisFocus(shape = shape, scale = 1.04f, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            painter = painterResource(iconRes),
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(20.dp),
        )
    }
}
