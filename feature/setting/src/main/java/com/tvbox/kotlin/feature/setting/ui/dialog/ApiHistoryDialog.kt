package com.tvbox.kotlin.feature.setting.ui.dialog

import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import com.tvbox.kotlin.core.common.AppConstants
import com.tvbox.kotlin.core.common.util.ApiLineStore
import com.tvbox.kotlin.core.common.util.AppPreferences
import com.tvbox.kotlin.core.common.util.HawkListHelper
import com.tvbox.kotlin.core.design.focus.polarisFocus
import com.tvbox.kotlin.core.ui.R as uiR
import com.tvbox.kotlin.core.ui.dialog.TipDialog
import com.tvbox.kotlin.core.ui.dialog.compose.PolarisComposeDialog
import com.tvbox.kotlin.core.ui.dialog.compose.PolarisDialogCard
import com.tvbox.kotlin.core.ui.dialog.compose.PolarisDialogOption
import com.tvbox.kotlin.core.ui.dialog.compose.PolarisDialogTitle
import com.tvbox.kotlin.core.ui.dialog.compose.polarisVs
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * 接口地址历史对话框（Compose 版）。
 * 展示 [key] 下保存的历史地址，点击选中、垃圾桶图标删除。
 * - 配置源历史（API_HISTORY）：当前使用的源地址置顶并高亮选中，且禁止删除；
 * - 删除多仓来源订阅地址时二次确认，确认后同步清除其线路列表（API_LINE_MAP 对应项）。
 */
class ApiHistoryDialog(
    context: Context,
    private val key: String,
    private val title: String,
    private val onSelect: (String) -> Unit,
) : PolarisComposeDialog(context) {

    private val appPreferences = AppPreferences.getShared(context)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

    /** 当前使用的实际地址（点播/直播/EPG 各自取当前值，用于删除保护与绑定联动判断） */
    private val actualUrl: String? = when (key) {
        AppConstants.API_HISTORY -> appPreferences.getString(AppConstants.API_URL)
        AppConstants.LIVE_HISTORY -> appPreferences.getString(AppConstants.LIVE_URL)
        AppConstants.EPG_HISTORY -> appPreferences.getString(AppConstants.EPG_URL)
        else -> null
    }

    /**
     * 历史列表高亮项：当前地址为多仓线路之一时，高亮其绑定来源（多仓源地址）；
     * 否则高亮当前使用的地址本身。
     */
    private val highlightUrl: String? =
        if (key == AppConstants.API_HISTORY) {
            ApiLineStore.findSourceOfLine(appPreferences, actualUrl ?: "") ?: actualUrl
        } else {
            actualUrl
        }

    private val items = mutableStateListOf<String>()

    init {
        val data = HawkListHelper.getList(key)
        // 将高亮项（当前使用的地址或其绑定多仓来源）置顶
        if (highlightUrl != null) {
            val index = data.indexOf(highlightUrl)
            if (index > 0) {
                data.removeAt(index)
                data.add(0, highlightUrl)
            }
        }
        items.addAll(data)

        setDialogContent { close ->
            val maxHeight = polarisVs(480)
            val initialRequester = remember { FocusRequester() }
            LaunchedEffect(Unit) {
                runCatching { initialRequester.requestFocus() }
            }
            PolarisDialogCard(maxWidth = polarisVs(720), contentPadding = polarisVs(20)) {
                PolarisDialogTitle(title)
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = maxHeight)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    items.forEach { value ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            PolarisDialogOption(
                                text = value,
                                selected = value == highlightUrl,
                                modifier = Modifier.weight(1f),
                                focusRequester = if (value == highlightUrl) initialRequester else null,
                                onClick = {
                                    onSelect(value)
                                    close()
                                },
                            )
                            if (!isProtected(value)) {
                                Spacer(Modifier.width(6.dp))
                                HistoryDeleteButton { handleDelete(value) }
                            }
                        }
                    }
                }
            }
        }
    }

    private fun isProtected(value: String): Boolean =
        actualUrl != null && (value == actualUrl || value == highlightUrl)

    /** 删除入口：在用地址禁止删除；多仓源先二次确认；其余直接删除 */
    private fun handleDelete(value: String) {
        if (isProtected(value)) {
            Toast.makeText(
                context,
                context.getString(uiR.string.toast_cannot_delete_current_source),
                Toast.LENGTH_SHORT,
            ).show()
            return
        }
        if (key == AppConstants.API_HISTORY && ApiLineStore.containsSource(appPreferences, value)) {
            TipDialog(
                context,
                context.getString(uiR.string.confirm_delete_api_line),
                context.getString(uiR.string.dialog_confirm),
                context.getString(uiR.string.dialog_cancel),
                object : TipDialog.OnListener {
                    override fun left() = doDelete(value)
                    override fun right() = Unit
                    override fun cancel() = Unit
                },
            ).show()
        } else {
            doDelete(value)
        }
    }

    /** 执行删除：移除历史记录；多仓源同步清除其线路列表 */
    private fun doDelete(value: String) {
        HawkListHelper.removeFromList(key, value)
        items.remove(value)
        if (key == AppConstants.API_HISTORY) {
            scope.launch { ApiLineStore.removeSource(appPreferences, value) }
        }
    }
}

@androidx.compose.runtime.Composable
private fun HistoryDeleteButton(onClick: () -> Unit) {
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
            modifier = Modifier.size(20.dp),
        )
    }
}
