package com.tvbox.kotlin.feature.setting.ui.compose

import android.content.Context
import android.os.Build
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tvbox.kotlin.core.common.AppConstants
import com.tvbox.kotlin.core.common.util.AppPreferences
import com.tvbox.kotlin.core.common.util.FileUtils
import com.tvbox.kotlin.core.common.util.HistoryHelper
import com.tvbox.kotlin.core.data.VideoUpdateChecker
import com.tvbox.kotlin.core.design.component.PolarisActionButton
import com.tvbox.kotlin.core.ui.component.PolarisBottomBar
import com.tvbox.kotlin.core.design.component.PolarisButtonVariant
import com.tvbox.kotlin.core.design.component.PolarisChip
import com.tvbox.kotlin.core.design.focus.PolarisPageInitialFocus
import com.tvbox.kotlin.core.design.focus.polarisFocus
import com.tvbox.kotlin.core.design.icon.PolarisIcons
import com.tvbox.kotlin.core.design.component.PolarisBackdropState
import com.tvbox.kotlin.core.design.component.PolarisBlurredPosterBackdrop
import com.tvbox.kotlin.core.design.component.PolarisWallpaperBackdrop
import com.tvbox.kotlin.core.design.component.polarisGlass
import com.tvbox.kotlin.core.design.scaffold.PolarisScaffold
import com.tvbox.kotlin.core.design.theme.PolarisPresetSeeds
import com.tvbox.kotlin.core.design.theme.PolarisTheme
import com.tvbox.kotlin.core.design.theme.PolarisThemeConfig
import com.tvbox.kotlin.core.design.theme.PolarisThemeSource
import com.tvbox.kotlin.core.design.theme.PolarisThemeState
import com.tvbox.kotlin.core.design.theme.PolarisThemeStore
import com.tvbox.kotlin.core.design.window.LocalWindowSize
import com.tvbox.kotlin.core.design.window.PolarisWindowSize
import com.tvbox.kotlin.core.ui.R as uiR
import com.tvbox.kotlin.core.ui.dialog.compose.PolarisComposeDialog
import com.tvbox.kotlin.core.ui.dialog.compose.polarisVs
import com.tvbox.kotlin.core.ui.input.polarisClearInputFocusOnBlankTap
import com.tvbox.kotlin.core.ui.input.polarisTextFieldBorder
import com.tvbox.kotlin.core.ui.input.rememberPolarisEditableText
import com.tvbox.kotlin.core.ui.input.rememberPolarisTextFieldEditing
import com.tvbox.kotlin.feature.setting.ui.SettingViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import com.tvbox.kotlin.core.common.util.LocaleHelper
import java.util.Locale

/** 设置页四个分类，与右侧内容页一一对应 */
private enum class SettingCategory(val titleRes: Int) {
    Home(uiR.string.setting_cat_home),
    Play(uiR.string.setting_cat_play),
    Data(uiR.string.setting_cat_data),
    System(uiR.string.setting_cat_system),
}

/**
 * 设置项动作集合。
 * 弹窗与持久化逻辑仍由宿主 Activity 承载，Compose 只负责展示与派发。
 */
class SettingActions(
    val openApi: () -> Unit = {},
    val openApiHistory: () -> Unit = {},
    val openApiLine: () -> Unit = {},
    val toggleHomeShowSource: () -> Unit = {},
    val pickHomeRec: () -> Unit = {},
    val pickSearchView: () -> Unit = {},
    val toggleFastSearch: () -> Unit = {},
    val pickDetailMode: () -> Unit = {},
    val toggleHomeDefaultShow: () -> Unit = {},
    val pickBackgroundPlay: () -> Unit = {},
    val openDanmu: () -> Unit = {},
    val toggleVideoPurify: () -> Unit = {},
    val openMedia: () -> Unit = {},
    val pickHistoryNum: () -> Unit = {},
    val pickUpdateEnable: () -> Unit = {},
    val pickUpdateStartup: () -> Unit = {},
    val pickUpdateInterval: () -> Unit = {},
    val pickUpdateWifiOnly: () -> Unit = {},
    val pickLocale: () -> Unit = {},
    val pickTheme: () -> Unit = {},
    val openWallpaper: () -> Unit = {},
    val openCast: (onChanged: () -> Unit) -> Unit = {},
    val pickDns: () -> Unit = {},
    val openBackup: () -> Unit = {},
    val openCleanCache: (onDone: () -> Unit) -> Unit = {},
    val openReset: () -> Unit = {},
    val openAbout: () -> Unit = {},
)

/**
 * 设置页 Compose 入口。
 *
 * 顶部：标题 + 订阅地址/历史/多仓；
 * 主体：左侧分类（Compact 断点改为顶部标签），右侧对应设置项。
 * 焦点切换与点击都会切换分类，保持遥控与触摸体验一致。
 */
@Composable
fun SettingScreen(
    viewModel: SettingViewModel,
    preferences: AppPreferences,
    actions: SettingActions,
    navigator: com.tvbox.kotlin.core.ui.AppNavigator? = null,
) {
    val context = LocalContext.current
    val compact = LocalWindowSize.current == PolarisWindowSize.Compact

    val apiUrl by viewModel.apiUrl.collectAsStateWithLifecycle()
    val homeShowSource by viewModel.homeShowSource.collectAsStateWithLifecycle()
    val homeRec by viewModel.homeRec.collectAsStateWithLifecycle()
    val historyNum by viewModel.historyNum.collectAsStateWithLifecycle()
    val showPreview by viewModel.showPreview.collectAsStateWithLifecycle()
    val searchView by viewModel.searchView.collectAsStateWithLifecycle()
    val fastSearch by viewModel.fastSearch.collectAsStateWithLifecycle()
    val homeDefaultShow by viewModel.homeDefaultShow.collectAsStateWithLifecycle()
    val backgroundPlayType by viewModel.backgroundPlayType.collectAsStateWithLifecycle()
    val videoPurify by viewModel.videoPurify.collectAsStateWithLifecycle()
    val updateEnable by viewModel.updateCheckEnable.collectAsStateWithLifecycle()
    val updateStartup by viewModel.updateCheckStartup.collectAsStateWithLifecycle()
    val updateInterval by viewModel.updateCheckInterval.collectAsStateWithLifecycle()
    val updateWifiOnly by viewModel.updateCheckWifiOnly.collectAsStateWithLifecycle()
    val locale by viewModel.locale.collectAsStateWithLifecycle()
    val themeIndex by viewModel.themeIndex.collectAsStateWithLifecycle()
    val dohIndex by viewModel.dohIndex.collectAsStateWithLifecycle()

    var selectedName by rememberSaveable { mutableStateOf(SettingCategory.Home.name) }
    val selected = remember(selectedName) {
        SettingCategory.entries.firstOrNull { it.name == selectedName } ?: SettingCategory.Home
    }
    var themeConfig by remember { mutableStateOf(PolarisThemeStore.read(context)) }
    var showThemeDialog by remember { mutableStateOf(false) }
    var castEnabled by remember {
        mutableStateOf(preferences.getBoolean(AppConstants.CAST_ENABLE, true))
    }
    // 缓存占用体积：与清理动作保持同一批目录，进入页面异步统计，清理完成后重新统计
    val cacheDirs = remember(context) {
        listOfNotNull(
            context.cacheDir,
            context.externalCacheDir,
            File(context.filesDir, "csp"),
            File(context.filesDir, "jar"),
            File(context.filesDir, "py_plugins"),
        )
    }
    val cacheMeter: suspend () -> Long = {
        withContext(Dispatchers.IO) { cacheDirs.sumOf { FileUtils.sizeOf(it) } }
    }
    var cacheSizeBytes by remember { mutableLongStateOf(-1L) }
    val cacheScope = rememberCoroutineScope()
    LaunchedEffect(Unit) { cacheSizeBytes = cacheMeter() }

    val onValue = stringResource(uiR.string.state_on)
    val offValue = stringResource(uiR.string.state_off)
    val bgPlayNames = listOf(
        stringResource(uiR.string.bgplay_off),
        stringResource(uiR.string.bgplay_on),
        stringResource(uiR.string.bgplay_pip),
    )
    val intervalNames = listOf(
        stringResource(uiR.string.interval_off),
        stringResource(uiR.string.interval_30),
        stringResource(uiR.string.interval_1h),
        stringResource(uiR.string.interval_2h),
    )
    val recNames = listOf(
        stringResource(uiR.string.rec_douban),
        stringResource(uiR.string.rec_site),
        stringResource(uiR.string.rec_history),
    )
    val detailNames = listOf(
        stringResource(uiR.string.detail_page_preview),
        stringResource(uiR.string.detail_page_poster),
    )
    val searchViewNames = listOf(
        stringResource(uiR.string.search_view_text),
        stringResource(uiR.string.search_view_thumb),
    )
    val localeNames = listOf(
        stringResource(uiR.string.lang_zh),
        stringResource(uiR.string.lang_tw),
        stringResource(uiR.string.lang_en),
    )
    val dohNames = listOf(
        stringResource(uiR.string.doh_system),
        stringResource(uiR.string.doh_tencent),
        stringResource(uiR.string.doh_ali),
        stringResource(uiR.string.doh_360),
        stringResource(uiR.string.doh_google),
        stringResource(uiR.string.doh_adguard),
        stringResource(uiR.string.doh_quad9),
    )
    val intervalValue = when (updateInterval) {
        VideoUpdateChecker.INTERVAL_30MIN -> intervalNames[1]
        VideoUpdateChecker.INTERVAL_1HOUR -> intervalNames[2]
        VideoUpdateChecker.INTERVAL_2HOURS -> intervalNames[3]
        else -> intervalNames[0]
    }
    val historyNumName = HistoryHelper.getHomeRecName(context, historyNum)

    val apiFocus = remember { FocusRequester() }
    // 等待窗口获得焦点后再请求，避免设置页冷启动时初始焦点被根节点复位
    PolarisPageInitialFocus(apiFocus)

    PolarisScaffold(
        // 横屏设置项自带 14dp 水平留白，避让挖孔时扣除，避免与安全区叠加
        landscapeSideTrim = 14.dp,
        backdrop = {
            // 竖屏复用首页/历史/收藏的同一份取色沉浸背景（全局快照），不显示横屏默认壁纸
            if (compact) {
                // 竖屏复用首页/历史/收藏的同一份取色快照，背景叠加虚化海报
                PolarisBlurredPosterBackdrop(
                    pic = PolarisBackdropState.picUrl,
                    color = PolarisBackdropState.color,
                )
            } else {
                PolarisWallpaperBackdrop(fallback = painterResource(uiR.drawable.app_bg))
            }
        },
        bottomBar = {
            if (compact) {
                navigator?.let { nav ->
                    val context = LocalContext.current
                    // 接口配置变更后从底部导航直接跳转不会触发返回键逻辑，
                    // 这里统一检查：变更时清缓存并重启进程，避免旧 jar 残留导致新订阅不生效
                    val navigate: (() -> Unit) -> Unit = { action ->
                        if (viewModel.hasSourceChanged()) {
                            nav.goSplash(context, useCache = false)
                            (context as? android.app.Activity)?.finish()
                            android.os.Process.killProcess(android.os.Process.myPid())
                        } else {
                            action()
                        }
                    }
                    PolarisBottomBar(
                        selectedPage = "setting",
                        onHome = {
                            navigate {
                                nav.goHome(
                                    context,
                                    android.content.Intent().putExtra(
                                        com.tvbox.kotlin.core.ui.AppNavigator.EXTRA_EMBEDDED_PAGE,
                                        "",
                                    ),
                                )
                            }
                        },
                        onHistory = {
                            navigate {
                                nav.goHome(
                                    context,
                                    android.content.Intent().putExtra(
                                        com.tvbox.kotlin.core.ui.AppNavigator.EXTRA_EMBEDDED_PAGE,
                                        "history",
                                    ),
                                )
                            }
                        },
                        onLive = { navigate { nav.goLive(context) } },
                        onCollect = {
                            navigate {
                                nav.goHome(
                                    context,
                                    android.content.Intent().putExtra(
                                        com.tvbox.kotlin.core.ui.AppNavigator.EXTRA_EMBEDDED_PAGE,
                                        "collect",
                                    ),
                                )
                            }
                        },
                        onDrive = {
                            navigate {
                                nav.goHome(
                                    context,
                                    android.content.Intent().putExtra(
                                        com.tvbox.kotlin.core.ui.AppNavigator.EXTRA_EMBEDDED_PAGE,
                                        "drive",
                                    ),
                                )
                            }
                        },
                        onSetting = {},
                    )
                }
            }
        },
        floatingBottomBar = compact,
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 26.dp, vertical = 12.dp)
                // 悬浮底栏留出空间，避免设置项被底栏遮挡
                .padding(bottom = if (compact) 88.dp else 0.dp),
        ) {
            PageHeader()
            Spacer(Modifier.height(10.dp))
            SubscriptionBar(apiUrl = apiUrl, focusRequester = apiFocus, actions = actions)
            Spacer(Modifier.height(14.dp))
            if (compact) {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(SettingCategory.entries) { category ->
                        PolarisChip(
                            text = stringResource(category.titleRes),
                            selected = category == selected,
                            onClick = { selectedName = category.name },
                        )
                    }
                }
                Spacer(Modifier.height(10.dp))
            }
            Row(Modifier.weight(1f)) {
                if (!compact) {
                    CategoryPanel(
                        selected = selected,
                        onSelect = { selectedName = it.name },
                    )
                    Spacer(Modifier.width(16.dp))
                }
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    when (selected) {
                        SettingCategory.Home -> {
                            SettingRow(
                                label = stringResource(uiR.string.mn_home_show),
                                value = if (homeShowSource) onValue else offValue,
                                onClick = actions.toggleHomeShowSource,
                            )
                            SettingRow(
                                label = stringResource(uiR.string.mn_home_type),
                                value = recNames[homeRec.coerceIn(0, recNames.lastIndex)],
                                onClick = actions.pickHomeRec,
                            )
                            SettingRow(
                                label = stringResource(uiR.string.mn_search),
                                value = searchViewNames[searchView.coerceIn(0, 1)],
                                onClick = actions.pickSearchView,
                            )
                            SettingRow(
                                label = stringResource(uiR.string.mn_fastsearch),
                                value = stringResource(
                                    if (fastSearch) uiR.string.fast_search_on else uiR.string.fast_search_off
                                ),
                                onClick = actions.toggleFastSearch,
                            )
                            SettingRow(
                                label = stringResource(uiR.string.mn_preview),
                                value = detailNames[if (showPreview) 0 else 1],
                                onClick = actions.pickDetailMode,
                            )
                            SettingRow(
                                label = stringResource(uiR.string.mn_live_boot),
                                value = if (homeDefaultShow) onValue else offValue,
                                onClick = actions.toggleHomeDefaultShow,
                            )
                        }

                        SettingCategory.Play -> {
                            SettingRow(
                                label = stringResource(uiR.string.mn_bgplay),
                                value = bgPlayNames[backgroundPlayType.coerceIn(0, bgPlayNames.lastIndex)],
                                onClick = actions.pickBackgroundPlay,
                            )
                            SettingRow(
                                label = stringResource(uiR.string.danmu_setting),
                                onClick = actions.openDanmu,
                            )
                            SettingRow(
                                label = stringResource(uiR.string.mn_purify),
                                value = if (videoPurify) onValue else offValue,
                                onClick = actions.toggleVideoPurify,
                            )
                            SettingRow(
                                label = stringResource(uiR.string.dia_media_setting_title),
                                onClick = actions.openMedia,
                            )
                        }

                        SettingCategory.Data -> {
                            SettingRow(
                                label = stringResource(uiR.string.mn_history_num),
                                value = historyNumName,
                                onClick = actions.pickHistoryNum,
                            )
                            SettingRow(
                                label = stringResource(uiR.string.update_check_enable),
                                value = if (updateEnable) onValue else offValue,
                                onClick = actions.pickUpdateEnable,
                            )
                            SettingRow(
                                label = stringResource(uiR.string.update_check_startup),
                                value = if (updateStartup) onValue else offValue,
                                enabled = updateEnable,
                                onClick = actions.pickUpdateStartup,
                            )
                            SettingRow(
                                label = stringResource(uiR.string.update_check_interval),
                                value = intervalValue,
                                enabled = updateEnable,
                                onClick = actions.pickUpdateInterval,
                            )
                            SettingRow(
                                label = stringResource(uiR.string.update_check_wifi_only),
                                value = if (updateWifiOnly) onValue else offValue,
                                enabled = updateEnable,
                                onClick = actions.pickUpdateWifiOnly,
                            )
                        }

                        SettingCategory.System -> {
                            SettingRow(
                                label = stringResource(uiR.string.mn_theme),
                                value = themeConfig.summary(),
                                onClick = { showThemeDialog = true },
                            )
                            SettingRow(
                                label = stringResource(uiR.string.mn_locale),
                                value = localeNames[LocaleHelper.toOptionIndex(locale)],
                                onClick = actions.pickLocale,
                            )
                            // 壁纸仅横屏生效，竖屏不展示入口
                            if (!compact) {
                                SettingRow(
                                    label = stringResource(uiR.string.mn_wall_setting),
                                    onClick = actions.openWallpaper,
                                )
                            }
                            SettingRow(
                                label = stringResource(uiR.string.mn_cast_setting),
                                value = if (castEnabled) onValue else offValue,
                                onClick = {
                                    actions.openCast {
                                        castEnabled = preferences.getBoolean(AppConstants.CAST_ENABLE, true)
                                    }
                                },
                            )
                            SettingRow(
                                label = stringResource(uiR.string.mn_dns),
                                value = dohNames[dohIndex.coerceIn(0, dohNames.lastIndex)],
                                onClick = actions.pickDns,
                            )
                            SettingRow(
                                label = stringResource(uiR.string.mn_backup),
                                onClick = actions.openBackup,
                            )
                            SettingRow(
                                label = stringResource(uiR.string.mn_reset),
                                onClick = actions.openReset,
                            )
                            SettingRow(
                                label = stringResource(uiR.string.clean_cache),
                                value = formatCacheSize(cacheSizeBytes),
                                onClick = {
                                    actions.openCleanCache {
                                        cacheScope.launch { cacheSizeBytes = cacheMeter() }
                                    }
                                },
                            )
                            SettingRow(
                                label = stringResource(uiR.string.mn_about),
                                onClick = actions.openAbout,
                            )
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                }
            }
        }
    }

    if (showThemeDialog) {
        val dialog = remember {
            ThemeSettingsDialog(
                context = context,
                initial = themeConfig,
                onPreview = { PolarisThemeState.preview(it) },
                onDismiss = {
                    // 取消：恢复打开弹窗前的主题
                    PolarisThemeState.preview(themeConfig)
                    showThemeDialog = false
                },
                onApply = { config ->
                    // 共享状态同时更新持久化与所有已存在页面的 Compose 主题
                    PolarisThemeState.update(context, config)
                    themeConfig = config
                    showThemeDialog = false
                },
            )
        }
        DisposableEffect(dialog) {
            dialog.show()
            onDispose { runCatching { if (dialog.isShowing) dialog.dismiss() } }
        }
    }
}

@Composable
private fun PolarisThemeConfig.summary(): String {
    val sourceNames = listOf(
        stringResource(uiR.string.theme_source_default),
        stringResource(uiR.string.theme_source_custom),
        stringResource(uiR.string.theme_source_monet),
    )
    val modeNames = listOf(
        stringResource(uiR.string.theme_mode_follow_system),
        stringResource(uiR.string.theme_mode_light),
        stringResource(uiR.string.theme_mode_dark),
    )
    return "${sourceNames.getOrElse(source) { "" }} · ${modeNames.getOrElse(mode) { "" }}"
}

@Composable
private fun PageHeader() {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(
            modifier = Modifier
                .width(4.dp)
                .height(24.dp)
                .clip(RoundedCornerShape(2.dp))
                .background(MaterialTheme.colorScheme.primary),
        )
        Spacer(Modifier.width(10.dp))
        Text(
            text = stringResource(uiR.string.act_settings),
            style = MaterialTheme.typography.headlineMedium,
            color = MaterialTheme.colorScheme.onSurface,
        )
    }
}

@Composable
private fun SubscriptionBar(
    apiUrl: String,
    focusRequester: FocusRequester,
    actions: SettingActions,
) {
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        SettingRow(
            label = stringResource(uiR.string.mn_config),
            value = apiUrl,
            modifier = Modifier.weight(1f).focusRequester(focusRequester),
            onClick = actions.openApi,
        )
        ActionTile(onClick = actions.openApiHistory) {
            Icon(
                imageVector = PolarisIcons.History,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.size(22.dp),
            )
        }
        ActionTile(onClick = actions.openApiLine) {
            Text(
                text = stringResource(uiR.string.btn_api_line),
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface,
            )
        }
    }
}

@Composable
private fun ActionTile(
    onClick: () -> Unit,
    content: @Composable () -> Unit,
) {
    val shape = RoundedCornerShape(12.dp)
    Box(
        modifier = Modifier
            .height(42.dp)
            .background(
                MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                shape,
            )
            .polarisFocus(shape = shape, scale = 1.03f, onClick = onClick)
            .clip(shape)
            .padding(horizontal = 16.dp),
        contentAlignment = Alignment.Center,
    ) {
        content()
    }
}

@Composable
private fun CategoryPanel(
    selected: SettingCategory,
    onSelect: (SettingCategory) -> Unit,
) {
    val panelShape = RoundedCornerShape(16.dp)
    Column(
        modifier = Modifier
            .width(184.dp)
            .clip(panelShape)
            .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.78f))
            .border(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.45f), panelShape)
            .padding(8.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        SettingCategory.entries.forEach { category ->
            CategoryItem(
                text = stringResource(category.titleRes),
                selected = category == selected,
                onClick = { onSelect(category) },
            )
        }
    }
}

@Composable
private fun CategoryItem(
    text: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val shape = RoundedCornerShape(10.dp)
    val background by animateColorAsState(
        targetValue = if (selected) {
            MaterialTheme.colorScheme.primary.copy(alpha = 0.18f)
        } else {
            // 未选中项也给默认底色，避免无焦点时整块导航连成一片
            MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.42f)
        },
        label = "settingCategoryBg",
    )
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(42.dp)
            .background(background, shape)
            .polarisFocus(
                shape = shape,
                scale = 1f,
                onClick = onClick,
                onFocusChanged = { if (it) onClick() },
            )
            .clip(shape)
            .padding(horizontal = 14.dp),
        contentAlignment = Alignment.CenterStart,
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.titleSmall,
            color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
        )
    }
}

/** 缓存体积统一按 MB 显示，保留一位小数；尚未统计完成时显示占位符 */
private fun formatCacheSize(bytes: Long): String {
    if (bytes < 0) return "--"
    val mb = bytes / 1024f / 1024f
    return if (mb < 0.1f) "0 MB" else String.format(Locale.US, "%.1f MB", mb)
}

@Composable
private fun SettingRow(
    label: String,
    modifier: Modifier = Modifier,
    value: String? = null,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    val shape = RoundedCornerShape(12.dp)
    val contentAlpha = if (enabled) 1f else 0.45f
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(42.dp)
            .background(
                MaterialTheme.colorScheme.surfaceVariant.copy(alpha = if (enabled) 0.55f else 0.25f),
                shape,
            )
            .then(
                if (enabled) {
                    Modifier.polarisFocus(shape = shape, scale = 1.01f, onClick = onClick)
                } else {
                    Modifier
                }
            )
            .clip(shape)
            .padding(horizontal = 14.dp),
        contentAlignment = Alignment.CenterStart,
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = contentAlpha),
            )
            Spacer(Modifier.weight(1f))
            if (!value.isNullOrEmpty()) {
                Text(
                    text = value,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = contentAlpha),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.widthIn(max = 420.dp).padding(start = 12.dp),
                )
            }
            Text(
                text = "›",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = contentAlpha),
                modifier = Modifier.padding(start = 10.dp),
            )
        }
    }
}

/**
 * 主题设置弹窗：
 * 预览 + 明暗模式 + 纯黑 + 自定义主题 + 预设色 + 调色板风格。
 * 高度固定在屏幕 82% 以内，内容区独立滚动，避免超出屏幕底部。
 */
@OptIn(ExperimentalLayoutApi::class)
private class ThemeSettingsDialog(
    context: Context,
    initial: PolarisThemeConfig,
    private val onPreview: (PolarisThemeConfig) -> Unit,
    private val onDismiss: () -> Unit,
    private val onApply: (PolarisThemeConfig) -> Unit,
) : PolarisComposeDialog(context) {

    private var draft by mutableStateOf(initial)

    override fun onCancelDismiss() = onDismiss()

    init {
        setDialogContent { close ->
            val dialogHeight = (LocalConfiguration.current.screenHeightDp * 0.82f).dp
            // 任选项变化时立即把草稿主题应用到全局，实现整页实时预览；
            // 取消时由宿主恢复原主题，确定时再持久化。
            LaunchedEffect(draft) { onPreview(draft) }
            Surface(
                modifier = Modifier.polarisGlass(
                    shape = RoundedCornerShape(18.dp),
                    alpha = 0.05f,
                    borderAlpha = 0.55f,
                    tint = MaterialTheme.colorScheme.surface.copy(alpha = 0.93f),
                )
                    // 点面板空白释放 HEX 输入框焦点并收起输入法
                    .polarisClearInputFocusOnBlankTap(),
                shape = RoundedCornerShape(18.dp),
                color = Color.Transparent,
            ) {
            Column(
                modifier = Modifier
                    // 宽度与其它弹窗同一条 vs 基准（720 设计稿折算），横屏约 53% 屏宽
                    .width(polarisVs(680))
                    .heightIn(max = dialogHeight)
                    .padding(horizontal = 20.dp, vertical = 16.dp),
            ) {
                Text(
                    text = stringResource(uiR.string.theme_settings_title),
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(12.dp))
                Column(
                    modifier = Modifier
                        .weight(1f, fill = false)
                        .verticalScroll(rememberScrollState()),
                ) {
                    ThemePreviewCard(draft)
                    Spacer(Modifier.height(16.dp))
                    ThemeOptionLabel(stringResource(uiR.string.theme_text_scale))
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        listOf(
                            stringResource(uiR.string.theme_text_scale_small),
                            stringResource(uiR.string.theme_text_scale_standard),
                            stringResource(uiR.string.theme_text_scale_large),
                            stringResource(uiR.string.theme_text_scale_xlarge),
                        ).forEachIndexed { index, name ->
                            PolarisChip(
                                text = name,
                                selected = draft.textScale == index,
                                onClick = { draft = draft.copy(textScale = index) },
                            )
                        }
                    }
                    Spacer(Modifier.height(14.dp))
                    ThemeOptionLabel(stringResource(uiR.string.theme_text_weight))
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        listOf(
                            stringResource(uiR.string.theme_text_weight_normal),
                            stringResource(uiR.string.theme_text_weight_bold),
                        ).forEachIndexed { index, name ->
                            PolarisChip(
                                text = name,
                                selected = draft.textWeight == index,
                                onClick = { draft = draft.copy(textWeight = index) },
                            )
                        }
                    }
                    Spacer(Modifier.height(16.dp))
                    ThemeOptionLabel(stringResource(uiR.string.theme_mode))
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        listOf(
                            stringResource(uiR.string.theme_mode_follow_system),
                            stringResource(uiR.string.theme_mode_light),
                            stringResource(uiR.string.theme_mode_dark),
                        ).forEachIndexed { index, name ->
                            PolarisChip(
                                text = name,
                                selected = draft.mode == index,
                                onClick = { draft = draft.copy(mode = index) },
                            )
                        }
                    }
                    Spacer(Modifier.height(14.dp))
                    ThemeOptionLabel(stringResource(uiR.string.theme_source))
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        listOf(
                            stringResource(uiR.string.theme_source_default),
                            stringResource(uiR.string.theme_source_custom),
                            stringResource(uiR.string.theme_source_monet),
                        ).forEachIndexed { index, name ->
                            // 莫奈取色依赖 Android 12+ 的系统动态取色，低版本不展示该选项
                            if (index == PolarisThemeSource.MONET &&
                                Build.VERSION.SDK_INT < Build.VERSION_CODES.S
                            ) return@forEachIndexed
                            PolarisChip(
                                text = name,
                                selected = draft.source == index,
                                onClick = { draft = draft.copy(source = index) },
                            )
                        }
                    }
                    // 仅自定义主题需要种子色与调色板风格；默认/莫奈由系统或品牌色决定
                    if (draft.source == PolarisThemeSource.CUSTOM) {
                        Spacer(Modifier.height(14.dp))
                        ThemeOptionLabel(stringResource(uiR.string.theme_seed))
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            PolarisPresetSeeds.forEach { argb ->
                                val selected = draft.seedArgb == argb
                                // 焦点容器包在色块外层并留出内边距：描边与放大不会被色块的 clip 裁掉，
                                // 色块本身的不透明底色也盖不住焦点底色
                                Box(
                                    modifier = Modifier
                                        .polarisFocus(
                                            shape = CircleShape,
                                            scale = 1.14f,
                                            focusRing = 2.dp,
                                            onClick = { draft = draft.copy(seedArgb = argb) },
                                        )
                                        .padding(3.dp),
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(40.dp)
                                            .clip(CircleShape)
                                            .background(Color(argb))
                                            .border(
                                                width = if (selected) 3.dp else 1.dp,
                                                color = if (selected) MaterialTheme.colorScheme.primary
                                                else MaterialTheme.colorScheme.outline,
                                                shape = CircleShape,
                                            ),
                                    )
                                }
                            }
                        }
                        Spacer(Modifier.height(14.dp))
                        ThemeOptionLabel(stringResource(uiR.string.theme_custom_picker))
                        // 自定义取色板：遥控左右键在色相/饱和度/明度轨道上微调
                        ThemeColorPicker(draft.seedArgb) { argb ->
                            draft = draft.copy(seedArgb = argb)
                        }
                        Spacer(Modifier.height(10.dp))
                        // 也可直接填写 HEX 色值，输入完整 6 位时立即生效
                        ThemeHexField(draft.seedArgb) { argb ->
                            draft = draft.copy(seedArgb = argb)
                        }
                        Spacer(Modifier.height(14.dp))
                        ThemeOptionLabel(stringResource(uiR.string.theme_style))
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            listOf(
                                stringResource(uiR.string.theme_palette_default),
                                stringResource(uiR.string.theme_palette_vivid),
                                stringResource(uiR.string.theme_palette_soft),
                                stringResource(uiR.string.theme_palette_neutral),
                                stringResource(uiR.string.theme_palette_mono),
                            ).forEachIndexed { index, name ->
                                PolarisChip(
                                    text = name,
                                    selected = draft.style == index,
                                    onClick = { draft = draft.copy(style = index) },
                                )
                            }
                        }
                    }
                }
                Spacer(Modifier.height(12.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    TextButton(onClick = { draft = PolarisThemeConfig() }) {
                        Text(stringResource(uiR.string.theme_reset))
                    }
                    Spacer(Modifier.weight(1f))
                    PolarisActionButton(
                        text = stringResource(uiR.string.theme_apply),
                        onClick = {
                            close()
                            onApply(draft)
                        },
                        variant = PolarisButtonVariant.Primary,
                        height = 34.dp,
                    )
                }
            }
            }
        }
    }
}

@Composable
private fun ThemeOptionLabel(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(bottom = 8.dp),
    )
}

/**
 * 主题种子色 HEX 输入：支持 #RRGGBB 与 RRGGBB，
 * 输入满 6 位立即回写种子色；预设色块/取色板改色时同步刷新文本。
 */
@Composable
private fun ThemeHexField(seedArgb: Int, onPick: (Int) -> Unit) {
    fun formatColor(argb: Int) = "#%06X".format(argb and 0xFFFFFF)
    var text by remember { mutableStateOf(formatColor(seedArgb)) }
    // 聚焦只选中输入框，按 OK/点击才进入编辑并弹输入法；上下键移出焦点、返回键收起输入法
    val editor = rememberPolarisTextFieldEditing()
    // 进入编辑时光标统一落在文本末尾，避免追加输入时先跑到开头
    val field = rememberPolarisEditableText(editor, text) { text = it }
    // 外部改色时同步；输入框内容已等价则不覆盖，避免打断正在输入的用户
    LaunchedEffect(seedArgb) {
        val typed = text.removePrefix("#").toIntOrNull(16)
        if (typed != (seedArgb and 0xFFFFFF)) text = formatColor(seedArgb)
    }
    val shape = RoundedCornerShape(10.dp)
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(
            text = "HEX",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.width(10.dp))
        Box(
            modifier = Modifier
                .width(120.dp)
                .height(34.dp)
                .clip(shape)
                .background(MaterialTheme.colorScheme.surfaceVariant, shape)
                .polarisTextFieldBorder(editor, shape)
                .padding(horizontal = 10.dp),
            contentAlignment = Alignment.CenterStart,
        ) {
            BasicTextField(
                value = field.value,
                onValueChange = { raw ->
                    // 只保留 # 与十六进制字符，最多 #+6 位
                    val filtered = raw.text.filter { it == '#' || it.isLetterOrDigit() }.take(7)
                    // 只有字符被过滤掉时才重建选区并夹到文本范围内；正常输入保留用户光标位置
                    val selection = if (filtered.length == raw.text.length) {
                        raw.selection
                    } else {
                        TextRange(raw.selection.start.coerceIn(0, filtered.length))
                    }
                    field.onValueChange(TextFieldValue(filtered, selection))
                    val hex = filtered.removePrefix("#")
                    if (hex.length == 6) {
                        hex.toIntOrNull(16)?.let { onPick(0xFF000000.toInt() or it) }
                    }
                },
                singleLine = true,
                readOnly = editor.readOnly,
                textStyle = MaterialTheme.typography.bodyMedium.copy(
                    color = MaterialTheme.colorScheme.onSurface,
                ),
                cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                // 单行输入框内上下方向键无编辑含义，由编辑态统一转交焦点系统移出输入框
                modifier = Modifier
                    .fillMaxWidth()
                    .then(editor.inputModifier()),
            )
        }
        Spacer(Modifier.width(10.dp))
        // 当前种子色预览
        Box(
            modifier = Modifier
                .size(26.dp)
                .clip(CircleShape)
                .background(Color(0xFF000000.toInt() or (seedArgb and 0xFFFFFF)))
                .border(1.dp, MaterialTheme.colorScheme.outline, CircleShape),
        )
    }
}

/** 自定义取色板：色相/饱和度/明度三条轨道，使用遥控左右键调整并实时回写种子色 */
@Composable
private fun ThemeColorPicker(seedArgb: Int, onPick: (Int) -> Unit) {
    // HSV 以本地状态为准：不能每次回写后都用 ARGB 反解重置，
    // 否则饱和度调到 0 或明度调到 0/1 时色相信息丢失，再调回来色相就乱了
    var hue by remember { mutableFloatStateOf(hsvComponent(seedArgb, 0)) }
    var saturation by remember { mutableFloatStateOf(hsvComponent(seedArgb, 1)) }
    var brightness by remember { mutableFloatStateOf(hsvComponent(seedArgb, 2)) }

    // 外部换了种子色（例如点了预设色块）时同步一次；自身调节产生的回写与本值一致，不会重置
    LaunchedEffect(seedArgb) {
        val expected = android.graphics.Color.HSVToColor(
            floatArrayOf(hue, saturation, brightness)
        )
        if (expected != seedArgb) {
            hue = hsvComponent(seedArgb, 0)
            saturation = hsvComponent(seedArgb, 1)
            brightness = hsvComponent(seedArgb, 2)
        }
    }

    fun emit() {
        onPick(android.graphics.Color.HSVToColor(floatArrayOf(hue, saturation, brightness)))
    }

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        ColorSlider(
            label = stringResource(uiR.string.theme_hue),
            value = hue,
            max = 359f,
            brush = Brush.horizontalGradient(
                listOf(
                    Color.Red, Color.Yellow, Color.Green, Color.Cyan,
                    Color.Blue, Color.Magenta, Color.Red,
                )
            ),
        ) { hue = it; emit() }
        ColorSlider(
            label = stringResource(uiR.string.theme_saturation),
            value = saturation,
            max = 1f,
            brush = Brush.horizontalGradient(
                listOf(
                    Color(android.graphics.Color.HSVToColor(floatArrayOf(hue, 0f, brightness))),
                    Color(android.graphics.Color.HSVToColor(floatArrayOf(hue, 1f, brightness))),
                )
            ),
        ) { saturation = it; emit() }
        ColorSlider(
            label = stringResource(uiR.string.theme_brightness),
            value = brightness,
            max = 1f,
            brush = Brush.horizontalGradient(
                listOf(
                    Color.Black,
                    Color(android.graphics.Color.HSVToColor(floatArrayOf(hue, saturation, 1f))),
                )
            ),
        ) { brightness = it; emit() }
    }
}

private fun hsvComponent(argb: Int, index: Int): Float =
    FloatArray(3).also { android.graphics.Color.colorToHSV(argb, it) }[index]

@Composable
private fun ColorSlider(
    label: String,
    value: Float,
    max: Float,
    brush: Brush,
    onChange: (Float) -> Unit,
) {
    var focused by remember { mutableStateOf(false) }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.width(48.dp),
        )
        BoxWithConstraints(
            modifier = Modifier
                .weight(1f)
                .height(22.dp)
                // 与全站统一焦点样式：聚焦时补描边，轨道加粗与滑块放大继续作为附加反馈
                .polarisFocus(
                    shape = RoundedCornerShape(11.dp),
                    scale = 1f,
                    onFocusChanged = { focused = it },
                )
                // 触摸/鼠标：点击与横向拖动直接定位色值，遥控仍可用左右键微调
                .pointerInput(max) {
                    detectTapGestures { offset ->
                        onChange((offset.x / size.width * max).coerceIn(0f, max))
                    }
                }
                .pointerInput(max) {
                    detectHorizontalDragGestures(
                        onDragStart = { offset ->
                            onChange((offset.x / size.width * max).coerceIn(0f, max))
                        },
                    ) { change, _ ->
                        change.consume()
                        onChange((change.position.x / size.width * max).coerceIn(0f, max))
                    }
                }
                .onPreviewKeyEvent { event ->
                    if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                    val step = max / 40f
                    when (event.key) {
                        Key.DirectionLeft -> {
                            onChange((value - step).coerceIn(0f, max))
                            true
                        }
                        Key.DirectionRight -> {
                            onChange((value + step).coerceIn(0f, max))
                            true
                        }
                        else -> false
                    }
                },
        ) {
            val fraction = (value / max).coerceIn(0f, 1f)
            // 聚焦不画边框：仅加粗轨道并放大滑块作为焦点反馈
            val trackHeight = if (focused) 12.dp else 8.dp
            Box(
                Modifier
                    .align(Alignment.CenterStart)
                    .fillMaxWidth()
                    .height(trackHeight)
                    .clip(RoundedCornerShape(trackHeight / 2f))
                    .background(brush)
            )
            val thumbSize = if (focused) 20.dp else 16.dp
            // 浅色主题下白点与浅色轨道几乎重合，改用主题色滑块保证可见
            val thumbColor = if (MaterialTheme.colorScheme.background.luminance() >= 0.5f) {
                MaterialTheme.colorScheme.primary
            } else {
                Color.White
            }
            Box(
                Modifier
                    .align(Alignment.CenterStart)
                    .offset(x = (maxWidth - thumbSize) * fraction)
                    .size(thumbSize)
                    .border(2.dp, MaterialTheme.colorScheme.surface, CircleShape)
                    .background(thumbColor, CircleShape)
            )
        }
    }
}

/** 主题实时预览：按钮 / 文字 / 背景配色，与手机端预览卡等价 */
@Composable
private fun ThemePreviewCard(config: PolarisThemeConfig) {
    PolarisTheme(config = config) {
        Surface(
            shape = RoundedCornerShape(14.dp),
            color = MaterialTheme.colorScheme.background,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Row(
                modifier = Modifier.padding(14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .background(MaterialTheme.colorScheme.primary, RoundedCornerShape(10.dp)),
                )
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Box(
                        Modifier
                            .fillMaxWidth(0.7f)
                            .height(10.dp)
                            .background(MaterialTheme.colorScheme.onSurface, RoundedCornerShape(5.dp)),
                    )
                    Spacer(Modifier.height(6.dp))
                    Box(
                        Modifier
                            .fillMaxWidth(0.45f)
                            .height(8.dp)
                            .background(MaterialTheme.colorScheme.onSurfaceVariant, RoundedCornerShape(4.dp)),
                    )
                    Spacer(Modifier.height(10.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Box(
                            Modifier
                                .size(width = 54.dp, height = 20.dp)
                                .background(MaterialTheme.colorScheme.primary, RoundedCornerShape(6.dp)),
                        )
                        Box(
                            Modifier
                                .size(width = 54.dp, height = 20.dp)
                                .background(MaterialTheme.colorScheme.secondary, RoundedCornerShape(6.dp)),
                        )
                        Box(
                            Modifier
                                .size(width = 54.dp, height = 20.dp)
                                .background(MaterialTheme.colorScheme.tertiary, RoundedCornerShape(6.dp)),
                        )
                    }
                }
            }
        }
    }
}
