package com.tvbox.kotlin.feature.search.ui.compose

import android.widget.Toast
import com.tvbox.kotlin.core.ui.toast.PolarisToast
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.tvbox.kotlin.core.common.AppConstants
import com.tvbox.kotlin.core.common.util.AppPreferences
import com.tvbox.kotlin.core.design.component.PolarisChip
import com.tvbox.kotlin.core.design.component.polarisGlass
import com.tvbox.kotlin.core.design.focus.polarisFocus
import com.tvbox.kotlin.core.design.icon.PolarisIcons
import com.tvbox.kotlin.core.design.window.LocalWindowSize
import com.tvbox.kotlin.core.design.window.PolarisWindowSize
import com.tvbox.kotlin.core.design.window.ProvideWindowSize
import com.tvbox.kotlin.core.spider.ApiConfig
import com.tvbox.kotlin.core.spider.SearchHelper
import com.tvbox.kotlin.core.ui.R as uiR
import com.tvbox.kotlin.core.ui.dialog.compose.PolarisDialogBars
import com.tvbox.kotlin.core.ui.dialog.compose.polarisDialogBorder
import com.tvbox.kotlin.core.ui.dialog.compose.polarisVs

/**
 * 搜索源筛选弹窗（Compose 版）。
 *
 * - 顶部切换普通 / 聚合搜索模式；
 * - 全选 / 仅首页 / 全不选快捷操作；
 * - 网格勾选参与搜索的站点，勾选即时持久化。
 */
@Composable
fun SearchSourceDialog(
    apiConfig: ApiConfig,
    searchHelper: SearchHelper,
    appPreferences: AppPreferences,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val sources = remember { apiConfig.getSourceBeanList().filter { it.isSearchable() } }
    // 竖屏窄屏减少列数（3→2→1）：站点名多为长文本，三列在竖屏会被大面积省略
    val columns = when (LocalWindowSize.current) {
        PolarisWindowSize.Compact -> 1
        else -> 3
    }
    // 列表高度按屏幕高度取比例，竖屏小屏不会超出屏幕
    val listHeight = (LocalConfiguration.current.screenHeightDp * 0.5f)
        .dp.coerceIn(180.dp, 380.dp)
    val checked = remember {
        mutableStateMapOf<String, String>().apply {
            searchHelper.getSourcesForSearch()?.forEach { (key, value) -> put(key, value) }
        }
    }
    var fastMode by remember {
        mutableStateOf(appPreferences.getBoolean(AppConstants.FAST_SEARCH_MODE, false))
    }

    fun persist() = searchHelper.putCheckedSources(HashMap(checked))

    fun setMode(fast: Boolean) {
        fastMode = fast
        appPreferences.putSync(AppConstants.FAST_SEARCH_MODE, fast)
    }

    fun selectHome() {
        val home = apiConfig.homeSourceBean
        if (!home.isSearchable()) {
            PolarisToast.makeText(context, uiR.string.search_home_not_searchable, Toast.LENGTH_SHORT).show()
            return
        }
        checked.clear()
        sources.forEach { bean -> bean.key?.let { checked[it] = "0" } }
        home.key?.let { checked[it] = "1" }
        persist()
        PolarisToast.makeText(
            context,
            String.format(context.getString(uiR.string.search_selected_home), home.name),
            Toast.LENGTH_SHORT,
        ).show()
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        PolarisDialogBars()
        // Dialog 是独立窗口，需包一层 ProvideWindowSize 才会继承页面的设计基准
        ProvideWindowSize {
        Box(
            // 根布局铺满整个弹窗窗口，必须自行处理空白点击关闭：
            // 内容占满全屏时系统的"外部点击"判定失效，只能靠遮罩手势兜底
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(Unit) { detectTapGestures { onDismiss() } }
                .padding(28.dp),
            contentAlignment = Alignment.Center,
        ) {
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = Color.Transparent,
                modifier = Modifier
                    .polarisGlass(
                        shape = RoundedCornerShape(18.dp),
                        alpha = 0.05f,
                        borderAlpha = 0.55f,
                        tint = MaterialTheme.colorScheme.surface.copy(alpha = 0.9f),
                    )
                    // 宽度与其它弹窗同一条 vs 基准（720 设计稿折算），横屏约 59% 屏宽
                    .width(polarisVs(760)),
            ) {
                Column(Modifier.padding(20.dp)) {
                    // 标题居中（同 dialog_checkbox_search）
                    Text(
                        text = stringResource(uiR.string.search_filter),
                        style = MaterialTheme.typography.titleLarge,
                        color = MaterialTheme.colorScheme.onSurface,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Spacer(Modifier.height(14.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = stringResource(uiR.string.search_current_mode),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Spacer(Modifier.width(10.dp))
                        PolarisChip(
                            text = stringResource(uiR.string.search_mode_normal),
                            selected = !fastMode,
                            onClick = { setMode(false) },
                        )
                        Spacer(Modifier.width(8.dp))
                        PolarisChip(
                            text = stringResource(uiR.string.search_mode_fast),
                            selected = fastMode,
                            onClick = { setMode(true) },
                        )
                    }
                    Spacer(Modifier.height(12.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.Center,
                    ) {
                        PolarisChip(
                            text = stringResource(uiR.string.search_checkAll),
                            selected = false,
                            onClick = {
                                if (fastMode) return@PolarisChip
                                sources.forEach { bean -> bean.key?.let { checked[it] = "1" } }
                                persist()
                            },
                        )
                        Spacer(Modifier.width(8.dp))
                        PolarisChip(
                            text = stringResource(uiR.string.search_select_home),
                            selected = false,
                            onClick = { if (!fastMode) selectHome() },
                        )
                        Spacer(Modifier.width(8.dp))
                        PolarisChip(
                            text = stringResource(uiR.string.search_clearAll),
                            selected = false,
                            onClick = {
                                if (fastMode) return@PolarisChip
                                checked.clear()
                                // 显式写入 "0" 表示用户主动不选，避免新增站点自动勾选时把清空结果覆盖
                                sources.forEach { bean -> bean.key?.let { checked[it] = "0" } }
                                persist()
                            },
                        )
                    }
                    Spacer(Modifier.height(14.dp))
                    LazyVerticalGrid(
                        columns = GridCells.Fixed(columns),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxWidth().height(listHeight),
                    ) {
                        items(sources) { bean ->
                            val key = bean.key.orEmpty()
                            val isChecked = checked[key] == "1"
                            SourceCheckItem(
                                name = bean.name ?: key,
                                checked = isChecked,
                                enabled = !fastMode,
                                onToggle = {
                                    checked[key] = if (isChecked) "0" else "1"
                                    persist()
                                },
                            )
                        }
                    }
                }
            }
        }
        }
    }
}

@Composable
private fun SourceCheckItem(
    name: String,
    checked: Boolean,
    enabled: Boolean,
    onToggle: () -> Unit,
) {
    val shape = RoundedCornerShape(8.dp)
    // 站点项统一中性面板底（同 button_dialog_main）：勾选态只体现在勾选框与文字色，
    // 不再整块铺主题色，避免整列站点看起来都是主题色
    val background = MaterialTheme.colorScheme.surface.copy(alpha = 0.5f)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .then(if (enabled) Modifier.polarisFocus(shape = shape, scale = 1.02f, onClick = onToggle) else Modifier)
            .background(background, shape)
            .padding(horizontal = 10.dp, vertical = 10.dp)
            .alpha(if (enabled) 1f else 0.45f),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(16.dp)
                .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(3.dp)),
            contentAlignment = Alignment.Center,
        ) {
            if (checked) {
                Icon(
                    PolarisIcons.Check,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(12.dp),
                )
            }
        }
        Spacer(Modifier.width(8.dp))
        Text(
            text = name,
            style = MaterialTheme.typography.bodyMedium,
            // 名称统一常规色，勾选态仅由勾选框体现，避免整列站点看起来都是主题色
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
    }
}
