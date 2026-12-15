package com.tvbox.kotlin.feature.setting.ui

import android.os.Build
import android.os.Bundle
import android.util.TypedValue
import android.widget.Toast
import com.tvbox.kotlin.core.ui.toast.PolarisToast
import androidx.activity.OnBackPressedCallback
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.ui.graphics.Color
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.tvbox.kotlin.core.common.AppConstants
import com.tvbox.kotlin.core.common.EventHub
import com.tvbox.kotlin.core.common.LOG
import com.tvbox.kotlin.core.common.event.RefreshEvent
import com.tvbox.kotlin.core.common.util.AppPreferences
import com.tvbox.kotlin.core.common.util.FileUtils
import com.tvbox.kotlin.core.common.util.HawkListHelper
import com.tvbox.kotlin.core.common.util.HistoryHelper
import com.tvbox.kotlin.core.data.VideoUpdateChecker
import com.tvbox.kotlin.core.data.db.AppDataManager
import com.tvbox.kotlin.core.data.repo.CacheManager
import com.tvbox.kotlin.core.data.repo.RoomDataManger
import com.tvbox.kotlin.core.design.theme.PolarisAccent
import com.tvbox.kotlin.core.design.theme.PolarisTheme
import com.tvbox.kotlin.core.design.window.ProvideWindowSize
import com.tvbox.kotlin.core.network.OkHttpHelper
import com.tvbox.kotlin.core.server.ControlManager
import com.tvbox.kotlin.core.spider.ApiConfig
import com.tvbox.kotlin.core.ui.AppNavigator
import com.tvbox.kotlin.core.ui.ImageLoaderFactory
import com.tvbox.kotlin.core.ui.dialog.DanmuSettingDialog
import com.tvbox.kotlin.core.ui.dialog.SelectDialog
import com.tvbox.kotlin.core.ui.R as uiR
import com.tvbox.kotlin.feature.setting.ui.compose.SettingActions
import com.tvbox.kotlin.feature.setting.ui.compose.SettingScreen
import com.tvbox.kotlin.feature.setting.ui.dialog.AboutDialog
import com.tvbox.kotlin.feature.setting.ui.dialog.ApiDialog
import com.tvbox.kotlin.feature.setting.ui.dialog.ApiHistoryDialog
import com.tvbox.kotlin.feature.setting.ui.dialog.BackupDialog
import com.tvbox.kotlin.feature.setting.ui.dialog.CastDialog
import com.tvbox.kotlin.feature.setting.ui.dialog.CleanResetDialog
import com.tvbox.kotlin.feature.setting.ui.dialog.MediaSettingDialog
import com.tvbox.kotlin.feature.setting.ui.dialog.WallpaperDialog
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import javax.inject.Inject

/**
 * 设置页入口（Compose）。
 *
 * 负责主题/语言、配置快照与返回时的重载判定，以及各设置弹窗；
 * 界面由 [SettingScreen] 承载，配置项与原有键值保持一致。
 */
@AndroidEntryPoint
class SettingActivity : AppCompatActivity() {

    private val viewModel: SettingViewModel by viewModels()

    @Inject lateinit var apiConfig: ApiConfig
    @Inject lateinit var controlManager: ControlManager
    @Inject lateinit var okHttpHelper: OkHttpHelper
    @Inject lateinit var cacheManager: CacheManager
    @Inject lateinit var videoUpdateChecker: VideoUpdateChecker
    @Inject lateinit var roomDataManger: RoomDataManger
    @Inject lateinit var appDataManager: AppDataManager
    @Inject lateinit var navigator: AppNavigator

    private val preferences: AppPreferences by lazy { AppPreferences.getShared(this) }

    private val updateIntervalNames: Array<String> by lazy {
        arrayOf(
            getString(uiR.string.interval_off), getString(uiR.string.interval_30),
            getString(uiR.string.interval_1h), getString(uiR.string.interval_2h)
        )
    }
    private val updateIntervalValues = intArrayOf(
        VideoUpdateChecker.INTERVAL_OFF,
        VideoUpdateChecker.INTERVAL_30MIN,
        VideoUpdateChecker.INTERVAL_1HOUR,
        VideoUpdateChecker.INTERVAL_2HOURS
    )

    // 返回时变更检测快照
    private var homeSourceKey: String? = null
    private var currentApi: String = ""
    private var currentLive: String = ""
    private var currentEpg: String = ""
    private var dnsOpt: Int = 0
    private var cacheCleared = false

    override fun onCreate(savedInstanceState: Bundle?) {
        applyThemePreference()
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        initSnapshots()
        bindBackPress()
        observeEvents()

        val accent = resolveAccentColor()
        val actions = SettingActions(
            openApi = ::showApiDialog,
            openApiHistory = ::showApiHistoryDialog,
            openApiLine = ::showApiLineDialog,
            pickHomeApi = ::showHomeApiDialog,
            toggleHomeShowSource = {
                lifecycleScope.launch { viewModel.saveHomeShowSource(!viewModel.homeShowSource.value) }
            },
            pickHomeRec = ::showHomeRecDialog,
            pickSearchView = ::showSearchViewDialog,
            toggleFastSearch = {
                lifecycleScope.launch { viewModel.saveFastSearch(!viewModel.fastSearch.value) }
            },
            pickDetailMode = ::showDetailModeDialog,
            toggleHomeDefaultShow = {
                lifecycleScope.launch { viewModel.saveHomeDefaultShow(!viewModel.homeDefaultShow.value) }
            },
            pickBackgroundPlay = ::showBackgroundPlayDialog,
            openDanmu = { DanmuSettingDialog(this, { _, _ -> }).show() },
            toggleVideoPurify = {
                lifecycleScope.launch { viewModel.saveVideoPurify(!viewModel.videoPurify.value) }
            },
            openMedia = { MediaSettingDialog(this).show() },
            pickHistoryNum = ::showHistoryNumDialog,
            pickUpdateEnable = ::showUpdateEnableDialog,
            pickUpdateStartup = ::showUpdateStartupDialog,
            pickUpdateInterval = ::showUpdateIntervalDialog,
            pickUpdateWifiOnly = ::showUpdateWifiOnlyDialog,
            pickLocale = ::showLocaleDialog,
            pickTheme = ::showThemeDialog,
            openWallpaper = { WallpaperDialog(this, apiConfig, okHttpHelper).show() },
            openCast = ::showCastDialog,
            pickDns = ::showDnsDialog,
            openBackup = { BackupDialog(this, appDataManager, preferences).show() },
            openCleanCache = { onDone ->
                lifecycleScope.launch {
                    withContext(Dispatchers.IO) {
                        runCatching { apiConfig.clearAllCache() }
                        runCatching { FileUtils.recursiveDelete(cacheDir) }
                        runCatching { FileUtils.recursiveDelete(externalCacheDir) }
                        runCatching { ImageLoaderFactory.clearMemoryCache() }
                        runCatching { videoUpdateChecker.clearCache() }
                        videoUpdateChecker.resetCheckState()
                    }
                    PolarisToast.makeText(
                        this@SettingActivity,
                        getString(uiR.string.toast_all_cleared),
                        Toast.LENGTH_SHORT,
                    ).show()
                    onDone()
                    // 清理缓存后 ApiConfig/jar 单例仍持有旧状态，仅刷新首页会拿到空配置；
                    // 按项目既有做法拉起启动页并重启进程，等效用户手动重启
                    val restart = packageManager.getLaunchIntentForPackage(packageName)
                    restart?.addFlags(android.content.Intent.FLAG_ACTIVITY_CLEAR_TOP or android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
                    if (restart != null) startActivity(restart)
                    android.os.Process.killProcess(android.os.Process.myPid())
                }
            },
            openReset = {
                CleanResetDialog(this, apiConfig, cacheManager, videoUpdateChecker, roomDataManger).show()
            },
            openAbout = { AboutDialog(this).show() },
        )

        setContent {
            ProvideWindowSize {
                PolarisTheme(accent = accent) {
                    SettingScreen(
                        viewModel = viewModel,
                        apiConfig = apiConfig,
                        preferences = preferences,
                        actions = actions,
                        navigator = navigator,
                    )
                }
            }
        }
    }

    private fun initSnapshots() {
        viewModel.loadConfig()
        homeSourceKey = apiConfig.homeSourceBean.key
        currentApi = preferences.getString(AppConstants.API_URL, "")
        currentLive = preferences.getString(AppConstants.LIVE_URL, "")
        currentEpg = preferences.getString(AppConstants.EPG_URL, "")
        dnsOpt = preferences.getInt(AppConstants.DOH_URL, 0)
    }

    /** 全局事件：缓存清理完成后返回直接重启加载 */
    private fun observeEvents() {
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                EventHub.events.collect { event ->
                    if (event is RefreshEvent && event.type == RefreshEvent.TYPE_APP_REFRESH) {
                        cacheCleared = true
                    }
                }
            }
        }
    }

    private fun bindBackPress() {
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                if (isFinishing) return
                if (cacheCleared) {
                    // 缓存已清空且 jar 无法卸载，只重启页面会沿用旧单例状态（首页拿到空配置），
                    // 必须直接重启进程，等同于用户手动重启
                    navigator.goSplash(this@SettingActivity, false)
                    finish()
                    android.os.Process.killProcess(android.os.Process.myPid())
                    return
                }
                val homeApiChanged = homeSourceKey != preferences.getString(AppConstants.HOME_API, "")
                val apiChanged = currentApi != preferences.getString(AppConstants.API_URL, "")
                val liveChanged = currentLive != preferences.getString(AppConstants.LIVE_URL, "")
                val epgChanged = currentEpg != preferences.getString(AppConstants.EPG_URL, "")
                val dnsChanged = dnsOpt != preferences.getInt(AppConstants.DOH_URL, 0)
                if (homeApiChanged || apiChanged || liveChanged || epgChanged || dnsChanged) {
                    // 仅接口地址全未变化时使用缓存，否则清理缓存后重新加载
                    val useCache = !apiChanged && !liveChanged && !epgChanged
                    if (!useCache) {
                        lifecycleScope.launch {
                            apiConfig.clearAllCache()
                            videoUpdateChecker.clearCache()
                            videoUpdateChecker.resetCheckState()
                        }
                    }
                    if (apiChanged || liveChanged || epgChanged) {
                        // 接口/直播/EPG 地址变更：清缓存后杀进程重启。
                        // Android 无法卸载已加载的 jar 类，仅跳转启动页（不杀进程）时
                        // 旧 jar 的静态状态与全局功能（如弹幕搜索等）仍会残留，
                        // 只有重启进程才能彻底卸载旧 jar。
                        navigator.goSplash(this@SettingActivity, useCache)
                        finish()
                        android.os.Process.killProcess(android.os.Process.myPid())
                    } else {
                        navigator.goSplash(this@SettingActivity, useCache)
                        finish()
                    }
                } else {
                    isEnabled = false
                    onBackPressedDispatcher.onBackPressed()
                }
            }
        })
    }

    // ==================== 订阅相关 ====================

    private fun showApiDialog() {
        controlManager.startServer()
        // 配置重载后偏好中的直播/EPG 地址可能已更新，先刷新内存值再展示
        viewModel.refreshUrlFlows()
        ApiDialog(this, viewModel, controlManager).show()
    }

    private fun showApiHistoryDialog() {
        val history = HawkListHelper.getList(AppConstants.API_HISTORY)
        if (history.isEmpty()) {
            PolarisToast.makeText(this, getString(uiR.string.toast_no_api_history), Toast.LENGTH_SHORT).show()
            return
        }
        val current = preferences.getString(AppConstants.API_URL, "")
        if (history.contains(current)) {
            history.remove(current)
            history.add(0, current)
        }
        ApiHistoryDialog(this, AppConstants.API_HISTORY, getString(uiR.string.dia_history_list)) { api ->
            if (api != preferences.getString(AppConstants.API_URL, "")) {
                lifecycleScope.launch {
                    viewModel.saveApiUrl(api)
                    PolarisToast.makeText(
                        this@SettingActivity,
                        getString(uiR.string.toast_cache_cleared),
                        Toast.LENGTH_SHORT
                    ).show()
                }
            }
        }.show()
    }

    /** 多仓（接口合集）线路选择：读取已保存线路列表弹窗切换点播接口 */
    private fun showApiLineDialog() {
        val lines = viewModel.readApiLines()
        if (lines.isEmpty()) {
            PolarisToast.makeText(this, getString(uiR.string.toast_no_api_line), Toast.LENGTH_SHORT).show()
            return
        }
        val current = preferences.getString(AppConstants.API_URL, "")
        // 网格排列：线路少时 2 列，多于 14 条时 3 列，避免单竖排
        val spanCount = minOf(3, (lines.size / 5.0).toInt().coerceAtLeast(2))
        SelectDialog(
            this,
            getString(uiR.string.dia_api_line),
            lines,
            { it.first },
            select = lines.indexOfFirst { it.second == current }.coerceAtLeast(0),
            spanCount = spanCount,
            widthMm = 380 + 150 * (spanCount - 1)
        ) { line, _ ->
            if (line.second != current) {
                lifecycleScope.launch {
                    viewModel.saveApiUrl(line.second)
                    PolarisToast.makeText(
                        this@SettingActivity,
                        getString(uiR.string.toast_cache_cleared),
                        Toast.LENGTH_SHORT
                    ).show()
                }
            }
        }.show()
    }

    /** 首页站点：复用首页 MENU 键的源切换弹窗（多列网格 + 动态宽度） */
    private fun showHomeApiDialog(onSelected: (String) -> Unit) {
        val sites = apiConfig.getSourceBeanList().filter { it.hide == 0 }
        if (sites.isEmpty()) {
            PolarisToast.makeText(this, getString(uiR.string.toast_no_available_source), Toast.LENGTH_SHORT).show()
            return
        }
        val current = apiConfig.homeSourceBean
        // 源数/20 决定额外列数与弹窗宽度（spanCount 0~2，列数 1~3，宽度 380+200*spanCount mm）
        val extraSpan = minOf(2, (sites.size / 20.0).toInt())
        SelectDialog(
            this,
            getString(uiR.string.dia_source),
            sites,
            { it.name ?: it.key ?: "" },
            extraSpan + 1,
            sites.indexOfFirst { it.key == current.key }.coerceAtLeast(0),
            380 + 200 * extraSpan
        ) { bean, _ ->
            apiConfig.setSourceBean(bean)
            onSelected(apiConfig.homeSourceBean.name.orEmpty())
        }.show()
    }

    // ==================== 偏好设置 ====================

    private fun showHomeRecDialog() {
        val old = viewModel.homeRec.value
        val dialog = SelectDialog(
            this,
            getString(uiR.string.dia_hm_type),
            listOf(
                getString(uiR.string.rec_douban),
                getString(uiR.string.rec_site),
                getString(uiR.string.rec_history)
            ),
            { it },
            1,
            old.coerceIn(0, 2)
        ) { _, pos ->
            lifecycleScope.launch { viewModel.saveHomeRec(pos) }
        }
        dialog.setOnDismissListener {
            if (old != viewModel.homeRec.value) {
                EventHub.post(RefreshEvent(RefreshEvent.TYPE_HOME_REC_CHANGE))
            }
        }
        dialog.show()
    }

    private fun showSearchViewDialog() {
        SelectDialog(
            this,
            getString(uiR.string.dia_search),
            listOf(getString(uiR.string.search_view_text), getString(uiR.string.search_view_thumb)),
            { it },
            1,
            viewModel.searchView.value.coerceIn(0, 1)
        ) { _, pos ->
            lifecycleScope.launch { viewModel.saveSearchView(pos) }
        }.show()
    }

    private fun showDetailModeDialog() {
        val current = viewModel.showPreview.value
        SelectDialog(
            this,
            getString(uiR.string.dia_detail_page),
            listOf(getString(uiR.string.detail_page_preview), getString(uiR.string.detail_page_poster)),
            { it },
            1,
            if (current) 0 else 1
        ) { _, pos ->
            lifecycleScope.launch { viewModel.saveShowPreview(pos == 0) }
        }.show()
    }

    // ==================== 播放设置 ====================

    private fun showBackgroundPlayDialog() {
        val names = listOf(
            getString(uiR.string.bgplay_off),
            getString(uiR.string.bgplay_on),
            getString(uiR.string.bgplay_pip)
        )
        SelectDialog(
            this,
            getString(uiR.string.dia_select),
            names,
            { it },
            1,
            viewModel.backgroundPlayType.value.coerceIn(0, names.lastIndex)
        ) { _, pos ->
            lifecycleScope.launch { viewModel.saveBackgroundPlayType(pos) }
        }.show()
    }

    // ==================== 历史管理 ====================

    private fun showHistoryNumDialog() {
        val names = (0..4).map { HistoryHelper.getHomeRecName(this, it) }
        SelectDialog(
            this,
            getString(uiR.string.dia_history),
            names,
            { it },
            1,
            viewModel.historyNum.value.coerceIn(0, 4)
        ) { _, pos ->
            lifecycleScope.launch { viewModel.saveHistoryNum(pos) }
        }.show()
    }

    private fun showUpdateEnableDialog() {
        SelectDialog(
            this,
            getString(uiR.string.update_check_enable),
            listOf(getString(uiR.string.state_on), getString(uiR.string.state_off)),
            { it },
            1,
            if (viewModel.updateCheckEnable.value) 0 else 1
        ) { _, pos ->
            lifecycleScope.launch { viewModel.saveUpdateCheckEnable(pos == 0) }
        }.show()
    }

    private fun showUpdateStartupDialog() {
        SelectDialog(
            this,
            getString(uiR.string.update_check_startup),
            listOf(getString(uiR.string.state_on), getString(uiR.string.state_off)),
            { it },
            1,
            if (viewModel.updateCheckStartup.value) 0 else 1
        ) { _, pos ->
            lifecycleScope.launch { viewModel.saveUpdateCheckStartup(pos == 0) }
        }.show()
    }

    private fun showUpdateIntervalDialog() {
        val currentIdx = updateIntervalValues
            .indexOfFirst { it == viewModel.updateCheckInterval.value }
            .coerceAtLeast(0)
        SelectDialog(
            this,
            getString(uiR.string.update_check_interval),
            updateIntervalNames.toList(),
            { it },
            1,
            currentIdx
        ) { _, pos ->
            lifecycleScope.launch { viewModel.saveUpdateCheckInterval(updateIntervalValues[pos]) }
        }.show()
    }

    private fun showUpdateWifiOnlyDialog() {
        SelectDialog(
            this,
            getString(uiR.string.update_check_wifi_only),
            listOf(getString(uiR.string.state_on), getString(uiR.string.state_off)),
            { it },
            1,
            if (viewModel.updateCheckWifiOnly.value) 0 else 1
        ) { _, pos ->
            lifecycleScope.launch { viewModel.saveUpdateCheckWifiOnly(pos == 0) }
        }.show()
    }

    // ==================== 系统设置 ====================

    private fun showLocaleDialog() {
        val chkLang = viewModel.locale.value
        val dialog = SelectDialog(
            this,
            getString(uiR.string.dia_locale),
            listOf(getString(uiR.string.lang_zh), getString(uiR.string.lang_en)),
            { it },
            1,
            chkLang.coerceIn(0, 1)
        ) { _, pos ->
            lifecycleScope.launch { viewModel.saveLocale(pos) }
        }
        dialog.setOnDismissListener {
            if (chkLang != viewModel.locale.value) reloadActivity()
        }
        dialog.show()
    }

    private fun showThemeDialog() {
        val themeNames = listOf(
            getString(uiR.string.theme_0), getString(uiR.string.theme_1),
            getString(uiR.string.theme_2), getString(uiR.string.theme_3),
            getString(uiR.string.theme_4), getString(uiR.string.theme_5),
            getString(uiR.string.theme_6)
        )
        val chkTheme = viewModel.themeIndex.value
        val dialog = SelectDialog(
            this,
            getString(uiR.string.dia_theme),
            themeNames,
            { it },
            1,
            chkTheme.coerceIn(0, themeNames.lastIndex)
        ) { _, pos ->
            lifecycleScope.launch { viewModel.saveTheme(pos) }
        }
        dialog.setOnDismissListener {
            if (chkTheme != viewModel.themeIndex.value) reloadActivity()
        }
        dialog.show()
    }

    private fun showCastDialog(onChanged: () -> Unit) {
        CastDialog(this) { onChanged() }.show()
    }

    private fun showDnsDialog() {
        val names = listOf(
            getString(uiR.string.doh_system), getString(uiR.string.doh_tencent),
            getString(uiR.string.doh_ali), getString(uiR.string.doh_360),
            getString(uiR.string.doh_google), getString(uiR.string.doh_adguard),
            getString(uiR.string.doh_quad9)
        )
        SelectDialog(
            this,
            getString(uiR.string.dia_dns),
            names,
            { it },
            1,
            viewModel.dohIndex.value.coerceIn(0, names.lastIndex)
        ) { _, pos ->
            lifecycleScope.launch { viewModel.saveDohIndex(pos) }
        }.show()
    }

    // ==================== 语言/主题变更后重建 ====================

    private fun reloadActivity() {
        if (isFinishing || isDestroyed) return
        navigator.goSplash(this, true)
        finish()
        // API 34 起 overridePendingTransition 弃用，改在关闭方向上声明过渡
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            overrideActivityTransition(OVERRIDE_TRANSITION_CLOSE, 0, 0)
        } else {
            @Suppress("DEPRECATION")
            overridePendingTransition(0, 0)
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
