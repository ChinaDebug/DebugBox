package com.tvbox.kotlin.feature.home.ui

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import android.util.TypedValue
import android.view.WindowManager
import android.widget.Toast
import com.tvbox.kotlin.core.ui.toast.PolarisToast
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.WindowCompat
import androidx.compose.ui.graphics.Color
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.github.catvod.crawler.pyLoader
import com.tvbox.kotlin.core.common.AppConstants
import com.tvbox.kotlin.core.common.EventHub
import com.tvbox.kotlin.core.common.LOG
import com.tvbox.kotlin.core.common.TypedEvent
import com.tvbox.kotlin.core.common.bean.SourceBean
import com.tvbox.kotlin.core.common.event.RefreshEvent
import com.tvbox.kotlin.core.common.util.AppPreferences
import com.tvbox.kotlin.core.common.util.LocaleHelper
import androidx.compose.runtime.mutableStateOf
import androidx.lifecycle.lifecycleScope
import com.tvbox.kotlin.core.data.VideoUpdateChecker
import com.tvbox.kotlin.core.data.VideoUpdateListener
import com.tvbox.kotlin.core.design.theme.PolarisAccent
import com.tvbox.kotlin.core.design.theme.PolarisTheme
import com.tvbox.kotlin.core.design.scaffold.applyPolarisSystemBars
import com.tvbox.kotlin.core.design.window.ProvideWindowSize
import com.tvbox.kotlin.core.server.ControlManager
import com.tvbox.kotlin.core.server.PlayService
import com.tvbox.kotlin.core.spider.ApiConfig
import com.tvbox.kotlin.core.ui.AppNavigator
import com.tvbox.kotlin.core.ui.R as uiR
import com.tvbox.kotlin.core.ui.util.PolarisStoragePermission
import com.tvbox.kotlin.feature.home.ui.compose.HomeCategoryViewModel
import com.tvbox.kotlin.feature.home.ui.compose.HomeRecommendViewModel
import com.tvbox.kotlin.feature.home.ui.compose.HomeScreen
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * 首页入口（Compose）。
 * 负责主题/语言、配置加载、全局事件与退出流程；界面全部由 [HomeScreen] 承载。
 */
@AndroidEntryPoint
class HomeActivity : AppCompatActivity() {

    @Inject
    lateinit var appNavigator: AppNavigator

    @Inject
    lateinit var apiConfig: ApiConfig

    @Inject
    lateinit var appPreferences: AppPreferences

    @Inject
    lateinit var videoUpdateChecker: VideoUpdateChecker

    @Inject
    lateinit var controlManager: ControlManager

    private val homeViewModel: HomeViewModel by viewModels()
    private val categoryViewModel: HomeCategoryViewModel by viewModels()
    private val recommendViewModel: HomeRecommendViewModel by viewModels()

    /** 退出二次确认时间戳 */
    private var exitTime = 0L

    /** 记录上次推荐类型，用于检测设置中的切换 */
    private var lastHomeRec = -1

    /** 启动更新检测是否已触发，避免首页配置多次刷新时重复检测 */
    private var startupCheckTriggered = false

    /** 上次记录的存储权限状态，用于从系统设置授权返回后恢复本地配置加载 */
    private var lastStorageGranted = true

    /** 存储权限提示节流时间戳 */
    private var storagePermTipTime = 0L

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
        // 与 BaseBindingActivity 一致：允许窗口延伸到系统栏/刘海区域，
        // 横屏隐藏状态栏时不因窗口 fit insets 而残留黑条
        applyCutoutMode()
        enableEdgeToEdge()
        val accent = resolveAccentColor()
        showSourceCapsule.value = appPreferences.getBoolean(AppConstants.HOME_SHOW_SOURCE, true)
        setContent {
            ProvideWindowSize {
                PolarisTheme(accent = accent) {
                    HomeScreen(
                        homeViewModel = homeViewModel,
                        categoryViewModel = categoryViewModel,
                        recommendViewModel = recommendViewModel,
                        navigator = appNavigator,
                        apiConfig = apiConfig,
                        fastSearchMode = appPreferences.getBoolean(AppConstants.FAST_SEARCH_MODE, false),
                        showSourceCapsule = showSourceCapsule.value,
                        historyChecking = historyChecking.value,
                        historyHasUpdate = historyHasUpdate.value,
                        pageRequest = embeddedPageRequest.value,
                        onSourceSelected = ::onSourceSelected,
                        onExit = ::requestExit,
                    )
                }
            }
        }

        // 从设置页底部导航返回时，直接打开指定的内嵌页
        intent?.getStringExtra(AppNavigator.EXTRA_EMBEDDED_PAGE)?.let { page ->
            embeddedPageRequest.value = page to System.currentTimeMillis()
        }

        val useCache = intent?.getBooleanExtra(EXTRA_USE_CACHE, false) ?: false
        homeViewModel.loadHome(useCache)
        // 启动更新检测：导航栏“历史”图标转圈，检测完成后有更新显示小红点
        historyChecking.value = videoUpdateChecker.isCheckingNow()
        historyHasUpdate.value = videoUpdateChecker.hasUpdate()
        videoUpdateChecker.addListener(updateListener)
        if (!useCache) {
            videoUpdateChecker.startScheduledCheck()
            // 必须等首页配置/jar 加载完成后再检测：配置未就绪时 getSource/getCSP 返回空，
            // 详情抓取必然失败，表现为图标转圈但永远检测不到更新
            lifecycleScope.launch {
                homeViewModel.loading.collect { loading ->
                    if (startupCheckTriggered) return@collect
                    if (!loading && homeViewModel.isHomeReady) {
                        startupCheckTriggered = true
                        if (videoUpdateChecker.isStartupCheck() && videoUpdateChecker.canCheck()) {
                            historyCheckStartedAt = System.currentTimeMillis()
                            historyChecking.value = true
                            videoUpdateChecker.startCheck(force = true, highConcurrency = true)
                        }
                    }
                }
            }
        }
        // 主界面常驻本地服务（推送/投屏/代理），引用计数由 ControlManager 维护
        controlManager.startServer()
        observeEvents()
        lastStorageGranted = PolarisStoragePermission.isGranted(this)
        requestNotificationPermissionOnce()
    }

    override fun onResume() {
        super.onResume()
        // 横屏隐藏系统栏、竖屏保留透明沉浸式状态栏（Compose 侧也会按主题再应用一次）
        applyHomeSystemBars()
        // 设置页可能变更推荐类型/样式，回到首页时重新读取
        recommendViewModel.load()
        // 「站点显示」开关：从设置页返回时同步顶栏站点胶囊显隐
        showSourceCapsule.value = appPreferences.getBoolean(AppConstants.HOME_SHOW_SOURCE, true)
        // 从播放/详情/历史页返回时重新计算历史入口的更新红点
        historyHasUpdate.value = videoUpdateChecker.hasUpdate()
        if (!historyChecking.value && videoUpdateChecker.isCheckingNow()) {
            historyChecking.value = true
        }
        val currentHomeRec = appPreferences.getInt(AppConstants.HOME_REC, 0)
        if (lastHomeRec != -1 && lastHomeRec != currentHomeRec) {
            EventHub.post(RefreshEvent(RefreshEvent.TYPE_HOME_REC_CHANGE))
        }
        lastHomeRec = currentHomeRec
        if (appPreferences.getBoolean(AppConstants.RELOAD_PENDING, false)) {
            handleSubmitAll()
        }
        // 从系统设置授权返回：此前读不到的本地 clan 配置需要重新加载
        val storageGranted = PolarisStoragePermission.isGranted(this)
        if (!lastStorageGranted && storageGranted) homeViewModel.refreshHomeContent()
        lastStorageGranted = storageGranted
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        intent.getStringExtra(AppNavigator.EXTRA_EMBEDDED_PAGE)?.let { page ->
            embeddedPageRequest.value = page to System.currentTimeMillis()
        }
    }

    /** 旋转不重建 Activity，需在配置变化后重新应用系统栏策略 */
    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        applyHomeSystemBars()
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        // 窗口未获得焦点时下发的系统栏请求会被系统丢弃，获焦后重新应用
        if (hasFocus) applyHomeSystemBars()
    }

    /** 允许窗口延伸到系统栏/刘海区域（横屏隐藏状态栏时内容仍铺满全屏） */
    private fun applyCutoutMode() {
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                val lp = window.attributes
                lp.layoutInDisplayCutoutMode =
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                        // 横屏挖孔在左右短边，ALWAYS 才能让背景/内容铺满，不留黑色安全区
                        WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
                    } else {
                        WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
                    }
                // 仅允许越界绘制到系统栏区域；不要使用 FLAG_LAYOUT_NO_LIMITS，
                // 该标记会让窗口尺寸固定在首次方向，旋转后仍按横屏排布
                lp.flags = lp.flags or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
                window.attributes = lp
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                WindowCompat.setDecorFitsSystemWindows(window, false)
            }
        } catch (_: Throwable) {
        }
    }

    /** 横屏隐藏系统栏；竖屏保留透明沉浸式状态栏，图标颜色跟随主题明暗 */
    private fun applyHomeSystemBars() {
        val landscape = resources.configuration.orientation ==
            Configuration.ORIENTATION_LANDSCAPE
        val mode = runCatching {
            appPreferences.getInt(KEY_THEME_MODE, MODE_DARK)
        }.getOrDefault(MODE_DARK)
        val lightIcons = when (mode) {
            MODE_LIGHT -> true
            MODE_DARK -> false
            else -> (resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) !=
                Configuration.UI_MODE_NIGHT_YES
        }
        applyPolarisSystemBars(window, hide = landscape, lightIcons = lightIcons)
    }

    /** 历史导航项的更新检测状态：检测中转圈、有更新显示小红点 */
    private val historyChecking = mutableStateOf(false)
    private val historyHasUpdate = mutableStateOf(false)

    /** 顶栏站点胶囊显隐，对应设置页「站点显示」开关 */
    private val showSourceCapsule = mutableStateOf(true)

    /** 外部（设置页底部导航）请求进入的内嵌页，时间戳保证重复点击也能生效 */
    private val embeddedPageRequest = mutableStateOf<Pair<String, Long>?>(null)

    /** 本轮检测开始时间，保证图标至少旋转 2 秒，避免检测瞬时完成看不到动画 */
    private var historyCheckStartedAt = 0L

    private val updateListener = object : VideoUpdateListener {
        override fun onCheckProgress(current: Int, total: Int) {
            historyChecking.value = true
        }

        override fun onCheckComplete(hasUpdate: Boolean, updates: Map<String, Boolean>) {
            historyHasUpdate.value = hasUpdate
            finishHistoryChecking()
        }

        override fun onCheckError(message: String) {
            finishHistoryChecking()
        }
    }

    private fun finishHistoryChecking() {
        val remain = 2_000L - (System.currentTimeMillis() - historyCheckStartedAt)
        if (remain <= 0L) {
            historyChecking.value = false
        } else {
            lifecycleScope.launch {
                kotlinx.coroutines.delay(remain)
                historyChecking.value = false
            }
        }
    }

    override fun onDestroy() {
        videoUpdateChecker.removeListener(updateListener)
        controlManager.stopServer()
        super.onDestroy()
    }

    private fun onSourceSelected(bean: SourceBean) {
        apiConfig.setSourceBean(bean)
        reloadHome()
    }

    /** 换源后重启首页并使用缓存配置 */
    private fun reloadHome() {
        startActivity(
            Intent(this, HomeActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_CLEAR_TASK or Intent.FLAG_ACTIVITY_NEW_TASK
                putExtra(EXTRA_USE_CACHE, true)
            }
        )
        finish()
    }

    /** 全局事件：配置/订阅/推荐变化时驱动 ViewModel 重载 */
    private fun observeEvents() {
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                EventHub.events.collect { event ->
                    when (event) {
                        is TypedEvent -> when (event.type) {
                            ControlManager.TYPE_SUBMIT_ALL -> handleSubmitAll()
                            pyLoader.TYPE_PY_LOADER_READY -> homeViewModel.refreshHomeContent()
                            pyLoader.TYPE_PY_LOADER_ERROR ->
                                PolarisToast.makeText(this@HomeActivity, "Python 引擎初始化失败", Toast.LENGTH_SHORT).show()
                            ApiConfig.STORAGE_PERMISSION_DENIED -> showStoragePermissionTip()
                        }
                        is RefreshEvent -> when (event.type) {
                            RefreshEvent.TYPE_SETTING -> {
                                homeViewModel.resetAndReload(true)
                                recommendViewModel.load()
                            }
                            RefreshEvent.TYPE_HOME -> homeViewModel.refreshHomeContent()
                            RefreshEvent.TYPE_HOME_REC_CHANGE -> {
                                homeViewModel.resetAndReload(true)
                                recommendViewModel.load()
                            }
                        }
                        else -> Unit
                    }
                }
            }
        }
    }

    /** 本地 clan 路径因缺少存储权限不可读时引导一次，批量读取会连续触发故做节流 */
    private fun showStoragePermissionTip() {
        // 用开机计时，避免用户改系统时间导致节流失效
        val now = SystemClock.elapsedRealtime()
        if (now - storagePermTipTime < STORAGE_PERM_TIP_INTERVAL_MS) return
        storagePermTipTime = now
        PolarisStoragePermission.prompt(this)
    }

    /** Android 13+ 首次进入首页申请通知权限，拒绝不影响任何功能 */
    private fun requestNotificationPermissionOnce() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return
        if (checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) ==
            PackageManager.PERMISSION_GRANTED
        ) {
            return
        }
        if (appPreferences.getBoolean(AppConstants.NOTIFICATION_PERMISSION_ASKED, false)) return
        runCatching {
            requestPermissions(arrayOf(android.Manifest.permission.POST_NOTIFICATIONS), REQ_NOTIFICATION)
        }
    }

    /** 拿到结果后再记录，避免固件吞掉弹窗却标记为已申请，导致之后不再提示 */
    override fun onRequestPermissionsResult(
        requestCode: Int,
        permissions: Array<out String>,
        grantResults: IntArray,
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == REQ_NOTIFICATION) {
            appPreferences.putSync(AppConstants.NOTIFICATION_PERMISSION_ASKED, true)
        }
    }

    /** web 订阅设置"提交全部并重载" */
    private fun handleSubmitAll() {
        appPreferences.putSync(AppConstants.RELOAD_PENDING, false)
        if (!lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) {
            startActivity(
                Intent(this, HomeActivity::class.java)
                    .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP)
                    .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
        }
        PolarisToast.makeText(this, "正在应用全部配置并重载", Toast.LENGTH_SHORT).show()
        homeViewModel.resetAndReload(false)
    }

    /** 二次确认退出并彻底停止后台播放 */
    private fun requestExit() {
        if (System.currentTimeMillis() - exitTime < EXIT_INTERVAL) {
            videoUpdateChecker.shutdown()
            PlayService.stopBackgroundAudio(this)
            PlayService.stop(this)
            finishAffinity()
        } else {
            exitTime = System.currentTimeMillis()
            PolarisToast.makeText(this, uiR.string.hm_exit, Toast.LENGTH_SHORT).show()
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

    companion object {
        private const val EXTRA_USE_CACHE = "useCache"
        private const val EXIT_INTERVAL = 2_000L
        /** 存储权限提示节流：本地配置批量读取会连续触发同一事件 */
        private const val STORAGE_PERM_TIP_INTERVAL_MS = 10_000L
        private const val REQ_NOTIFICATION = 0x51
        // 与 PolarisThemeStore 的存储键保持一致：1=浅色 2=深色 其他=跟随系统
        private const val KEY_THEME_MODE = "polaris_theme_mode"
        private const val MODE_LIGHT = 1
        private const val MODE_DARK = 2
    }
}
