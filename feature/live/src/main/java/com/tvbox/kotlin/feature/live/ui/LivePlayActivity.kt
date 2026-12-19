package com.tvbox.kotlin.feature.live.ui

import android.annotation.TargetApi
import android.app.PictureInPictureParams
import android.content.Context
import android.content.pm.ActivityInfo
import android.content.res.Configuration
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.util.TypedValue
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.WindowInsets
import android.view.WindowManager
import android.widget.Toast
import com.tvbox.kotlin.core.ui.toast.PolarisToast
import androidx.activity.OnBackPressedCallback
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.tvbox.kotlin.core.common.AppConstants
import com.tvbox.kotlin.core.common.LOG
import com.tvbox.kotlin.core.common.bean.Epginfo
import com.tvbox.kotlin.core.common.bean.LiveChannelItem
import com.tvbox.kotlin.core.common.util.AppPreferences
import com.tvbox.kotlin.core.common.util.HawkListHelper
import com.tvbox.kotlin.core.common.util.LocaleHelper
import com.tvbox.kotlin.core.design.theme.PolarisAccent
import com.tvbox.kotlin.core.design.theme.PolarisTheme
import com.tvbox.kotlin.core.design.window.ProvideWindowSize
import com.tvbox.kotlin.core.player.MyVideoView
import com.tvbox.kotlin.core.player.PlayerConstants
import com.tvbox.kotlin.core.player.PlayerHelper
import com.tvbox.kotlin.core.player.PictureScaleMode
import com.tvbox.kotlin.core.player.PictureScaleSettings
import com.tvbox.kotlin.core.ui.CoilUtils
import com.tvbox.kotlin.core.ui.dialog.SelectDialog
import com.tvbox.kotlin.core.ui.R as uiR
import com.tvbox.kotlin.feature.live.ui.compose.LiveActions
import com.tvbox.kotlin.feature.live.ui.compose.LiveEpgDate
import com.tvbox.kotlin.feature.live.ui.compose.LiveScreen
import com.tvbox.kotlin.feature.live.ui.compose.LiveSettingGroup
import com.tvbox.kotlin.feature.live.ui.compose.LiveSettingItem
import com.tvbox.kotlin.feature.live.ui.compose.LiveUiState
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import javax.inject.Inject

/**
 * 直播页（Compose 壳 + 原有播放内核）。
 *
 * 播放视图 [MyVideoView] 与手势控制器 [LiveControlView] 保持原有实现，
 * 频道组/频道/EPG/设置面板、频道信息条与时间网速浮层由 Compose 承载。
 *
 * 交互保持不变：
 * - 上下方向键切台，左右方向键显隐底部信息/切换播放源，确认键弹频道列表
 * - 数字键输入频道号，2 秒无输入自动跳转
 * - 菜单键弹出设置面板，屏幕三区点击分别对应频道列表/信息/设置
 */
@AndroidEntryPoint
class LivePlayActivity : AppCompatActivity() {

    @Inject
    lateinit var appPreferences: AppPreferences

    @Inject
    lateinit var playerHelper: PlayerHelper

    private val viewModel: LiveViewModel by viewModels()

    private lateinit var controller: LiveControlView

    private lateinit var videoView: MyVideoView

    /** Compose 页面状态 */
    private var uiState by mutableStateOf(LiveUiState())

    /** 设置面板数据源（Compsoe 只展示当前分组选项） */
    private val settingGroups = ArrayList<LiveSettingGroup>()

    private val handler = Handler(Looper.getMainLooper())

    /** 双击退出计时 */
    private var exitTime = 0L

    /** 超时换源累计次数（当前频道内） */
    private var changeSourceTimes = 0

    /** 当前线路原地重播次数：先重试一次再换源，排除瞬时抖动误判 */
    private var replayTimes = 0

    /** 当前频道所有线路已试完仍失败：停止自动切源并提示一次，等待用户手动操作 */
    private var allSourcesFailed = false

    /** EPG 日期初始化标记 */
    private var epgDateInited = false

    /** 是否由竖屏直播进入的横屏全屏（返回时回到竖屏布局而不是退出直播） */
    private var fullscreenFromPortrait = false

    /** 右上角时钟复用格式化器：每秒刷新时不再重复创建对象，降低低端设备的 GC 抖动 */
    private val clockFormat = SimpleDateFormat("HH:mm:ss", Locale.getDefault())
    private val dateFormat = SimpleDateFormat("yyyy年MM月dd日", Locale.CHINA)
    private val weekFormat = SimpleDateFormat("EEEE", Locale.CHINA)

    /** 台标异步加载任务 */
    private var logoJob: Job? = null

    // ------------------------------------------------------------------
    // 生命周期
    // ------------------------------------------------------------------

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
        applySystemUi()
        setupBackPress()
        initVideoView()
        initSettingGroupList()
        checkAndUpdateEpgDate()
        observeFlows()

        // Intent 初始频道
        intent?.extras?.let { b ->
            val g = b.getInt("groupIndex", -1)
            val c = b.getInt("channelIndex", -1)
            if (g >= 0 && c >= 0) viewModel.setInitialChannel(g, c)
        }

        // 竖屏：下方节目单常驻，不使用浮层/自动隐藏
        if (isPortraitLayout()) {
            uiState = uiState.copy(channelListVisible = true)
        }

        val accent = resolveAccentColor()
        val actions = buildActions()
        setContent {
            ProvideWindowSize {
                PolarisTheme(accent = accent) {
                    LiveScreen(state = uiState, actions = actions, videoView = videoView)
                }
            }
        }

        viewModel.loadChannels()
        // 按偏好恢复右上角时间/网速显示
        showTime()
        showNetSpeed()
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        applySystemUi()
        if (isPortraitLayout()) {
            // 退出全屏回到竖屏：恢复常驻节目单
            fullscreenFromPortrait = false
            uiState = uiState.copy(
                channelListVisible = true,
                channelInfoVisible = false,
                settingVisible = false,
                epgMode = false,
                // 默认展开当前播放分组
                channelGroupExpanded = true,
                focusedGroup = -1,
                focusedChannel = -1,
                focusedEpgDate = -1,
                focusedEpg = -1,
                focusedSettingGroup = -1,
                focusedSettingItem = -1,
            )
        } else {
            // 进入横屏全屏：面板收起，回到浮层交互
            uiState = uiState.copy(
                channelListVisible = false,
                channelInfoVisible = false,
                settingVisible = false,
                focusedGroup = -1,
                focusedChannel = -1,
                focusedSettingGroup = -1,
                focusedSettingItem = -1,
            )
        }
    }

    override fun onResume() {
        super.onResume()
        if (::controller.isInitialized && !videoView.isPlaying) {
            videoView.resume()
        }
        checkAndUpdateEpgDate()
        handler.post(updateTimeRun)
    }

    override fun onPause() {
        super.onPause()
        if (::videoView.isInitialized) videoView.pause()
        handler.removeCallbacks(updateTimeRun)
        handler.removeCallbacks(updateNetSpeedRun)
        handler.removeCallbacks(updateBufferNetSpeedRun)
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        // 窗口未获得焦点时下发的系统栏请求会被系统丢弃，获焦后按方向重新应用
        if (hasFocus && !isInPictureInPictureMode) applySystemUi()
    }

    /** 后台播放类型为 2（画中画）且系统支持时，离开页面进入画中画 */
    @TargetApi(Build.VERSION_CODES.O)
    override fun onUserLeaveHint() {
        super.onUserLeaveHint()
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        if (appPreferences.getInt(AppConstants.BACKGROUND_PLAY_TYPE, 0) != 2) return
        if (!packageManager.hasSystemFeature(android.content.pm.PackageManager.FEATURE_PICTURE_IN_PICTURE)) return
        try {
            enterPictureInPictureMode(PictureInPictureParams.Builder().build())
        } catch (_: Throwable) {
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        handler.removeCallbacksAndMessages(null)
        logoJob?.cancel()
        if (::videoView.isInitialized) videoView.release()
    }

    // ------------------------------------------------------------------
    // 系统与返回
    // ------------------------------------------------------------------

    /** 当前是否为竖屏直播布局（播放窗在上、节目单常驻在下） */
    private fun isPortraitLayout(): Boolean {
        val cfg = resources.configuration
        return cfg.screenWidthDp > 0 && cfg.screenHeightDp > 0 &&
            cfg.screenWidthDp < cfg.screenHeightDp
    }

    /** 进入横屏全屏 */
    private fun enterFullscreen() {
        if (!isPortraitLayout()) return
        fullscreenFromPortrait = true
        requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
    }

    /** 退出全屏回到竖屏直播布局 */
    private fun exitFullscreenToPortrait() {
        requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_PORTRAIT
    }

    /** 按当前方向切换系统栏：竖屏保留状态栏与导航栏，横屏全屏沉浸式隐藏 */
    private fun applySystemUi() {
        if (isPortraitLayout()) {
            showSystemUI()
        } else {
            hideSystemUI()
        }
    }

    private fun showSystemUI() {
        try {
            val controller = WindowCompat.getInsetsController(window, window.decorView)
            controller.show(
                WindowInsetsCompat.Type.statusBars() or WindowInsetsCompat.Type.navigationBars()
            )
            controller.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_DEFAULT
            // 深色沉浸背景上使用白色系统栏图标
            controller.isAppearanceLightStatusBars = false
            controller.isAppearanceLightNavigationBars = false
        } catch (_: Throwable) {
        }
    }

    /** 全屏沉浸式：隐藏系统栏并让内容延伸到刘海/挖孔区域。 */
    private fun hideSystemUI() {
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                val lp = window.attributes
                lp.layoutInDisplayCutoutMode =
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                        WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
                    } else {
                        WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
                    }
                window.attributes = lp
            }
            WindowCompat.setDecorFitsSystemWindows(window, false)
            val controller = WindowCompat.getInsetsController(window, window.decorView)
            controller.hide(
                WindowInsetsCompat.Type.statusBars() or WindowInsetsCompat.Type.navigationBars()
            )
            controller.systemBarsBehavior =
                WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        } catch (_: Throwable) {
        }
    }

    private fun setupBackPress() {
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                when {
                    // 竖屏：设置面板优先关闭，节目单常驻不拦截返回
                    isPortraitLayout() && uiState.settingVisible -> hideSettingLayout()
                    isPortraitLayout() -> exitLive()
                    uiState.channelListVisible -> hideChannelList()
                    uiState.settingVisible -> hideSettingLayout()
                    uiState.channelInfoVisible -> hideChannelInfo()
                    // 从竖屏进入的横屏全屏：返回时回到竖屏布局
                    fullscreenFromPortrait -> {
                        fullscreenFromPortrait = false
                        exitFullscreenToPortrait()
                    }
                    else -> exitLive()
                }
            }
        })
    }

    private fun exitLive() {
        if (System.currentTimeMillis() - exitTime < 2000) {
            finish()
        } else {
            exitTime = System.currentTimeMillis()
            PolarisToast.makeText(this, getString(uiR.string.hm_exit_live), Toast.LENGTH_SHORT).show()
        }
    }

    // ------------------------------------------------------------------
    // 播放器
    // ------------------------------------------------------------------

    private fun initVideoView() {
        videoView = MyVideoView(this)
        // 直播流使用低延迟缓冲策略，避免点播式大缓冲造成换台停顿与高延迟
        videoView.isLiveStream = true
        controller = LiveControlView(this)
        controller.setListener(object : LiveControlView.Listener {
            override fun singleTap(e: MotionEvent): Boolean {
                // 竖屏：点击播放窗进入横屏全屏
                if (isPortraitLayout()) {
                    enterFullscreen()
                    return true
                }
                val fiveScreen = resources.displayMetrics.widthPixels / 5
                when {
                    e.x < fiveScreen * 2 -> showChannelList()
                    e.x < fiveScreen * 3 -> toggleChannelInfo()
                    else -> showSettingGroup()
                }
                return true
            }

            override fun longPress() = showSettingGroup()

            override fun playStateChanged(playState: Int) = handlePlayState(playState)

            override fun changeSource(direction: Int) {
                if (direction > 0) viewModel.playNextSource() else viewModel.playPreSource()
            }

            override fun togglePlay() {
                if (videoView.isPlaying) {
                    videoView.pause()
                } else {
                    videoView.start()
                }
            }
        })
        controller.setDoubleTapTogglePlayEnabled(false)
        videoView.setVideoController(controller)
        videoView.onPlayStateChange = { state ->
            controller.onPlayStateChanged(state)
            updateTopRightNetSpeed(state)
        }
        // 视频尺寸回调：直播流解码出画面后立即更新信息条分辨率标签
        videoView.onVideoSizeChangedListener = { width, height ->
            if (width > 0 && height > 0) {
                val text = "$width x $height"
                if (uiState.videoSizeText != text) {
                    uiState = uiState.copy(videoSizeText = text)
                }
            }
        }
        updatePlayerCfg()
    }

    /** 装配 Media3 内核与渲染；直播内核恒定 Media3 */
    private fun updatePlayerCfg(forcePlayerType: Int = PlayerConstants.PLAYER_TYPE_MEDIA3) {
        playerHelper.updateCfg(videoView, null, forcePlayerType, enableAnime4k = true)
    }

    /** 已有一个待执行的线路异常任务；BUFFERING 抖动时不可反复重置，否则超时换源永远不触发 */
    private var connectTimeoutPending = false

    private fun handlePlayState(playState: Int) {
        viewModel.updatePlayState(playState)
        when (playState) {
            PlayerConstants.STATE_PREPARING -> {
                scheduleConnectTimeout(timeoutDelayMs())
            }
            PlayerConstants.STATE_BUFFERING -> {
                // 已开始计时则保持原计时，避免每次缓冲状态回调都把超时重置
                scheduleConnectTimeout(timeoutDelayMs())
            }
            PlayerConstants.STATE_PLAYING, PlayerConstants.STATE_BUFFERED, PlayerConstants.STATE_PREPARED -> {
                // 播放成功：取消计时并归零线路计数，下次异常重新从首个备用线路判定
                cancelConnectTimeout()
                changeSourceTimes = 0
                replayTimes = 0
                allSourcesFailed = false
                // 播放就绪立即刷新分辨率标签，不必等待每秒轮询
                updateVideoSizeNow()
            }
            PlayerConstants.STATE_ERROR, PlayerConstants.STATE_PLAYBACK_COMPLETED -> {
                // 错误回调不立即换源（瞬时错误会毫秒级遍历全部线路），
                // 先短延迟原地重播，仍失败再按用户阈值换下一线路
                scheduleConnectTimeout(MIN_SWITCH_DELAY_MS)
            }
        }
    }

    /** 用户配置的超时换源阈值：档位 × 5 秒，最短 3 秒；0 表示关闭自动换源 */
    private fun timeoutDelayMs(): Long {
        val timeout = appPreferences.getInt(AppConstants.LIVE_CONNECT_TIMEOUT, 2)
        return if (timeout == 0) {
            REPLAY_ONLY_DELAY_MS
        } else {
            (timeout * 5000L).coerceAtLeast(MIN_SWITCH_DELAY_MS)
        }
    }

    /**
     * 调度线路异常处理：关闭自动换源时仅重播；开启时执行
     * “原地重播一次 → 切换下一线路 → 全部失败提示”的流程。
     */
    private fun scheduleConnectTimeout(delayMs: Long) {
        if (allSourcesFailed || connectTimeoutPending) return
        connectTimeoutPending = true
        if (appPreferences.getInt(AppConstants.LIVE_CONNECT_TIMEOUT, 2) == 0) {
            handler.postDelayed(connectTimeoutReplayRun, delayMs)
        } else {
            handler.postDelayed(connectTimeoutChangeSourceRun, delayMs)
        }
    }

    private fun cancelConnectTimeout() {
        connectTimeoutPending = false
        handler.removeCallbacks(connectTimeoutChangeSourceRun)
        handler.removeCallbacks(connectTimeoutReplayRun)
    }

    private val connectTimeoutChangeSourceRun = Runnable {
        connectTimeoutPending = false
        if (allSourcesFailed) return@Runnable
        // 每个线路先原地重播一次，排除网络抖动导致的误判，避免快速遍历全部线路
        if (replayTimes < MAX_REPLAY_PER_SOURCE) {
            replayTimes++
            replayCurrentChannel()
            return@Runnable
        }
        val channel = viewModel.currentChannel.value ?: return@Runnable
        changeSourceTimes++
        if (changeSourceTimes < channel.sourceNum) {
            replayTimes = 0
            viewModel.playNextSource()
        } else {
            changeSourceTimes = 0
            replayTimes = 0
            allSourcesFailed = true
            PolarisToast.makeText(
                this,
                getString(uiR.string.toast_live_all_sources_failed),
                Toast.LENGTH_SHORT
            ).show()
        }
    }

    private val connectTimeoutReplayRun = Runnable {
        connectTimeoutPending = false
        replayCurrentChannel()
    }

    /** 用户手动换台/换源：解除"频道所有线路失败"停止态，允许新一轮自动切源 */
    private fun resetAutoSkip() {
        allSourcesFailed = false
        changeSourceTimes = 0
        replayTimes = 0
        cancelConnectTimeout()
    }

    private fun replayCurrentChannel() {
        val url = viewModel.currentUrl.value
        if (url.isNotEmpty()) {
            videoView.release()
            videoView.setUrl(url, viewModel.currentHeaders.value)
            videoView.start()
        }
    }

    // ------------------------------------------------------------------
    // 频道组 / 频道列表
    // ------------------------------------------------------------------

    private fun buildActions() = LiveActions(
        selectGroup = { selectChannelGroup(it) },
        toggleGroup = { position ->
            // 竖屏：点当前展开分组折叠（允许全部折叠），点其他分组则切换并展开
            if (position == uiState.selectedGroup && uiState.channelGroupExpanded) {
                uiState = uiState.copy(channelGroupExpanded = false)
            } else {
                selectChannelGroup(position)
                uiState = uiState.copy(
                    channelGroupExpanded = uiState.selectedGroup == position,
                )
            }
        },
        focusGroup = { position ->
            uiState = uiState.copy(focusedGroup = position)
            selectChannelGroup(position)
        },
        selectChannel = { clickLiveChannel(it) },
        focusChannel = { position ->
            uiState = uiState.copy(focusedChannel = position, focusedGroup = -1)
            resetHideChannelList()
        },
        openEpgPanel = { divLoadEpgR() },
        closeEpgPanel = { divLoadEpgL() },
        selectEpgDate = { position ->
            uiState = uiState.copy(selectedEpgDate = position)
            viewModel.loadEpg(
                viewModel.currentChannel.value?.channelName,
                uiState.epgDates.getOrNull(position)?.dateParamVal ?: Date()
            )
            resetHideChannelList()
        },
        focusEpgDate = { position ->
            uiState = uiState.copy(focusedEpgDate = position)
            resetHideChannelList()
        },
        selectEpg = { position ->
            val epg = uiState.epgItems.getOrNull(position)
            if (epg != null) {
                uiState = uiState.copy(selectedEpg = position)
                viewModel.playEpg(epg)
                resetHideChannelList()
            }
        },
        focusEpg = { position ->
            uiState = uiState.copy(focusedEpg = position)
            resetHideChannelList()
        },
        selectSettingGroup = { selectSettingGroup(it) },
        focusSettingGroup = { position ->
            uiState = uiState.copy(focusedSettingGroup = position)
            resetHideSettingLayout()
        },
        selectSettingItem = { clickSettingItem(it) },
        focusSettingItem = { position ->
            uiState = uiState.copy(focusedSettingItem = position, focusedSettingGroup = -1)
            resetHideSettingLayout()
        },
        toggleSetting = { showSettingGroup() },
        enterFullscreen = { enterFullscreen() },
    )

    private fun selectChannelGroup(position: Int) {
        val groups = uiState.groups
        if (position !in groups.indices) return
        if (viewModel.isNeedPassword(position)) {
            PolarisToast.makeText(this, getString(uiR.string.toast_group_need_password), Toast.LENGTH_SHORT).show()
            return
        }
        // 分组未变化则不重载数据，避免打断频道列表焦点
        val needLoad = position != uiState.selectedGroup
        viewModel.selectChannelGroup(position)
        uiState = uiState.copy(selectedGroup = position, focusedChannel = -1)
        if (needLoad) {
            val channels = groups.getOrNull(position)?.getLiveChannels() ?: emptyList()
            val selected = if (position == viewModel.getPlayingGroupIndex()) {
                viewModel.currentChannel.value?.channelIndex ?: -1
            } else {
                -1
            }
            uiState = uiState.copy(channels = channels, selectedChannel = selected)
        }
        resetHideChannelList()
    }

    private fun clickLiveChannel(position: Int) {
        if (position !in uiState.channels.indices) return
        // 手动换台解除“全部线路失败”停止态，否则新频道异常时不会自动换源
        resetAutoSkip()
        uiState = uiState.copy(selectedChannel = position, selectedEpgDate = 0)
        // 竖屏节目单常驻，切台不收起列表
        if (!isPortraitLayout()) hideChannelList()
        viewModel.playChannel(viewModel.currentGroupIndex.value, position, false)
    }

    // ------------------------------------------------------------------
    // 设置面板
    // ------------------------------------------------------------------

    private fun initSettingGroupList() {
        val groupNames = listOf(
            getString(uiR.string.live_menu_line),
            getString(uiR.string.live_menu_timeout),
            getString(uiR.string.live_menu_pref),
            getString(uiR.string.picture_scale_group),
            getString(uiR.string.live_menu_addr),
            getString(uiR.string.live_menu_exit)
        )
        val timeoutItems = listOf(
            getString(uiR.string.live_timeout_off), "5s", "10s", "15s", "20s", "25s", "30s"
        )
        val personalItems = listOf(
            getString(uiR.string.live_pref_show_time),
            getString(uiR.string.live_pref_show_speed),
            getString(uiR.string.live_pref_reverse_zap),
            getString(uiR.string.live_pref_cross_select),
            getString(uiR.string.live_pref_disable_pwd),
            getString(uiR.string.live_pref_fav_channel)
        )
        val liveAddrItems = listOf(getString(uiR.string.live_addr_history))
        // 直播与点播一致走 GL 常驻链，四种比例都由链尾采样变换实现
        val scaleItems = listOf(
            getString(uiR.string.picture_scale_fit),
            getString(uiR.string.picture_scale_crop),
            getString(uiR.string.picture_scale_stretch),
            getString(uiR.string.picture_scale_original)
        )
        val allItems = listOf(
            emptyList(),        // 线路选择，运行时动态填充
            timeoutItems,
            personalItems,
            scaleItems,
            liveAddrItems,
            emptyList()         // 退出直播：点击分组即直接退出
        )
        settingGroups.clear()
        for (i in groupNames.indices) {
            val group = LiveSettingGroup(i, groupNames[i])
            allItems[i].forEachIndexed { idx, name ->
                group.items.add(LiveSettingItem(idx, name))
            }
            settingGroups.add(group)
        }
        // 恢复偏好选中状态
        val timeoutIdx = appPreferences.getInt(AppConstants.LIVE_CONNECT_TIMEOUT, 2)
        setSettingItemSelected(1, timeoutIdx, true)
        setSettingItemSelected(2, 0, appPreferences.getBoolean(AppConstants.LIVE_SHOW_TIME, false))
        setSettingItemSelected(2, 1, appPreferences.getBoolean(AppConstants.LIVE_SHOW_NET_SPEED, false))
        setSettingItemSelected(2, 2, appPreferences.getBoolean(AppConstants.LIVE_CHANNEL_REVERSE, false))
        setSettingItemSelected(2, 3, appPreferences.getBoolean(AppConstants.LIVE_CROSS_GROUP, false))
        setSettingItemSelected(2, 4, appPreferences.getBoolean(AppConstants.LIVE_SKIP_PASSWORD, false))
        // 画面比例沿用全局偏好，与点播播放器共用
        setSettingItemSelected(3, PictureScaleSettings.current().ordinal, true)
    }

    private fun setSettingItemSelected(groupIndex: Int, itemIndex: Int, selected: Boolean) {
        val group = settingGroups.getOrNull(groupIndex) ?: return
        if (itemIndex in group.items.indices) {
            group.items[itemIndex] = group.items[itemIndex].copy(selected = selected)
        }
    }

    private fun selectSettingGroup(position: Int) {
        if (position !in settingGroups.indices) return
        when (position) {
            0 -> {
                // 线路选择：用当前频道源名动态填充
                val channel = viewModel.currentChannel.value
                val sourceNames = channel?.channelSourceNames ?: arrayListOf()
                val items = sourceNames.mapIndexed { idx, name -> LiveSettingItem(idx, name) }.toMutableList()
                settingGroups[0].items.clear()
                settingGroups[0].items.addAll(items)
                val selectedIndex = channel?.sourceIndex ?: 0
                uiState = uiState.copy(
                    selectedSettingGroup = 0,
                    settingItems = items.mapIndexed { idx, item ->
                        item.copy(selected = idx == selectedIndex)
                    },
                    selectedSettingItem = selectedIndex.takeIf { it in items.indices } ?: -1,
                )
            }
            1 -> showSettingItems(1, appPreferences.getInt(AppConstants.LIVE_CONNECT_TIMEOUT, 2))
            2 -> showSettingItems(2, -1)
            3 -> showSettingItems(3, PictureScaleSettings.current().ordinal)
            4 -> showSettingItems(4, -1)
            5 -> {
                // 退出直播：点击分组即直接退出
                finish()
                return
            }
        }
        resetHideSettingLayout()
    }

    /** 展示指定分组的设置项；[selectedIndex] >= 0 时按单选刷新选中态 */
    private fun showSettingItems(groupIndex: Int, selectedIndex: Int) {
        val group = settingGroups.getOrNull(groupIndex) ?: return
        val items = if (selectedIndex >= 0) {
            group.items.mapIndexed { idx, item -> item.copy(selected = idx == selectedIndex) }
        } else {
            group.items.toList()
        }
        if (selectedIndex >= 0) {
            group.items.clear()
            group.items.addAll(items)
        }
        uiState = uiState.copy(
            selectedSettingGroup = groupIndex,
            settingItems = items,
            selectedSettingItem = if (selectedIndex in items.indices) selectedIndex else -1,
        )
    }

    private fun clickSettingItem(position: Int) {
        val groupIndex = uiState.selectedSettingGroup
        if (groupIndex !in settingGroups.indices) return
        when (groupIndex) {
            0 -> {
                resetAutoSkip()
                markSingleSelected(groupIndex, position)
                viewModel.setSourceIndex(position)
            }
            1 -> {
                markSingleSelected(groupIndex, position)
                savePref(AppConstants.LIVE_CONNECT_TIMEOUT, position)
            }
            2 -> handlePersonalSetting(position)
            3 -> {
                markSingleSelected(groupIndex, position)
                val mode = PictureScaleMode.entries.getOrNull(position) ?: PictureScaleMode.Fit
                videoView.setPictureScaleMode(mode)
            }
            4 -> showLiveHistoryDialog()
            5 -> finish()
        }
        resetHideSettingLayout()
    }

    /** 单选刷新：仅 [position] 选中 */
    private fun markSingleSelected(groupIndex: Int, position: Int) {
        val group = settingGroups.getOrNull(groupIndex) ?: return
        if (position !in group.items.indices) return
        val items = group.items.mapIndexed { idx, item -> item.copy(selected = idx == position) }
        group.items.clear()
        group.items.addAll(items)
        uiState = uiState.copy(settingItems = items, selectedSettingItem = position)
    }

    private fun handlePersonalSetting(position: Int) {
        when (position) {
            0 -> togglePref(AppConstants.LIVE_SHOW_TIME, position) { showTime() }
            1 -> togglePref(AppConstants.LIVE_SHOW_NET_SPEED, position) { showNetSpeed() }
            2 -> togglePref(AppConstants.LIVE_CHANNEL_REVERSE, position) {}
            3 -> togglePref(AppConstants.LIVE_CROSS_GROUP, position) {}
            4 -> togglePref(AppConstants.LIVE_SKIP_PASSWORD, position) {}
            5 -> viewModel.toggleCollectCurrentChannel()
        }
    }

    /** 直播地址：弹出历史地址列表选择切换，当前地址置顶 */
    private fun showLiveHistoryDialog() {
        val history = HawkListHelper.getList(AppConstants.LIVE_HISTORY)
        if (history.isEmpty()) {
            PolarisToast.makeText(this, getString(uiR.string.toast_no_live_addr), Toast.LENGTH_SHORT).show()
            return
        }
        val current = appPreferences.getString(AppConstants.LIVE_URL, "")
        val items = ArrayList<String>()
        if (current.isNotEmpty() && history.contains(current)) {
            items.add(current)
            history.filter { it != current }.forEach { items.add(it) }
        } else {
            items.addAll(history)
        }
        SelectDialog(
            this,
            getString(uiR.string.dia_history_live),
            items,
            { it },
            widthPx = (resources.displayMetrics.widthPixels * 0.65f).toInt()
        ) { url, _ ->
            viewModel.loadLiveFromUrl(url)
        }.show()
    }

    private fun togglePref(key: String, position: Int, afterToggle: (Boolean) -> Unit) {
        val newVal = !appPreferences.getBoolean(key, false)
        savePref(key, newVal)
        val group = settingGroups.getOrNull(uiState.selectedSettingGroup) ?: return
        if (position in group.items.indices) {
            group.items[position] = group.items[position].copy(selected = newVal)
            uiState = uiState.copy(settingItems = group.items.toList())
        }
        afterToggle(newVal)
    }

    private fun loadCurrentSourceList() {
        val channel = viewModel.currentChannel.value ?: return
        val sourceNames = channel.channelSourceNames ?: arrayListOf()
        val items = sourceNames.mapIndexed { idx, name -> LiveSettingItem(idx, name) }.toMutableList()
        settingGroups[0].items.clear()
        settingGroups[0].items.addAll(items)
    }

    // ------------------------------------------------------------------
    // EPG
    // ------------------------------------------------------------------

    /** 频道列表右侧"节目"分隔条：切换到 EPG 面板模式 */
    private fun divLoadEpgR() {
        // 立即同步一次 EPG 显示：StateFlow 空→空不发射时也能刷新面板
        updateEpgDisplay(viewModel.epgList.value)
        viewModel.currentChannel.value?.let { viewModel.loadEpg(it.channelName) }
        if (isPortraitLayout()) {
            // 竖屏：节目单常驻，下方区域直接切到 EPG（同时收起设置面板）
            uiState = uiState.copy(
                channelListVisible = true,
                epgMode = true,
                settingVisible = false,
            )
            return
        }
        uiState = uiState.copy(channelListVisible = false, epgMode = true)
        showChannelList()
    }

    /** 频道列表左侧"节目"分隔条：退出 EPG 面板恢复分组列表 */
    private fun divLoadEpgL() {
        if (isPortraitLayout()) {
            uiState = uiState.copy(channelListVisible = true, epgMode = false)
            return
        }
        uiState = uiState.copy(channelListVisible = false, epgMode = false)
        showChannelList()
    }

    private fun checkAndUpdateEpgDate() {
        if (epgDateInited) return
        val dates = ArrayList<LiveEpgDate>()
        val calendar = Calendar.getInstance()
        for (i in 0 until 2) {
            dates.add(
                LiveEpgDate(
                    i,
                    if (i == 0) getString(uiR.string.live_today) else getString(uiR.string.live_tomorrow),
                    calendar.time
                )
            )
            calendar.add(Calendar.DAY_OF_MONTH, 1)
        }
        uiState = uiState.copy(epgDates = dates, selectedEpgDate = 0)
        epgDateInited = true
    }

    private fun updateEpgDisplay(list: List<Epginfo>) {
        // 当前频道是否支持回看，控制 EPG 列表"回看/预约"标记
        val includeBack = viewModel.currentChannel.value?.include_back ?: false
        if (list.isEmpty()) {
            // index = -1 标记占位项，列表不显示直播/回看状态
            val placeholder = Epginfo(Date(), getString(uiR.string.live_no_program), Date(), "00:00", "23:59", -1)
            uiState = uiState.copy(
                epgItems = listOf(placeholder),
                selectedEpg = 0,
                epgIncludeBack = includeBack,
                currentProgramTime = "00:00 - 23:59",
                currentProgramName = getString(uiR.string.live_no_program),
                nextProgramTime = "00:00 - 23:59",
                nextProgramName = getString(uiR.string.live_no_program),
            )
            return
        }
        val now = Date()
        var currentIdx = -1
        for (i in list.indices.reversed()) {
            val e = list[i]
            if (e.startdateTime != null && e.enddateTime != null &&
                now.after(e.startdateTime) && now.before(e.enddateTime)
            ) {
                currentIdx = i
                break
            }
        }
        if (currentIdx >= 0) {
            val cur = list[currentIdx]
            val next = list.getOrNull(currentIdx + 1)
            uiState = uiState.copy(
                epgItems = list,
                epgIncludeBack = includeBack,
                selectedEpg = currentIdx,
                currentProgramTime = "${cur.start} - ${cur.end}",
                currentProgramName = cur.title ?: "",
                nextProgramTime = next?.let { "${it.start} - ${it.end}" } ?: "00:00 - 23:59",
                nextProgramName = next?.title ?: getString(uiR.string.live_no_program),
            )
        } else {
            val first = list[0]
            uiState = uiState.copy(
                epgItems = list,
                epgIncludeBack = includeBack,
                currentProgramTime = "00:00 - 23:59",
                currentProgramName = getString(uiR.string.live_current_no_program),
                nextProgramTime = "${first.start} - ${first.end}",
                nextProgramName = first.title ?: "",
            )
        }
    }

    // ------------------------------------------------------------------
    // 面板显隐
    // ------------------------------------------------------------------

    private fun showChannelList() {
        if (isPortraitLayout()) {
            // 竖屏下方节目单常驻，仅关闭设置面板回到列表
            if (uiState.settingVisible) hideSettingLayout()
            if (!uiState.channelListVisible) {
                uiState = uiState.copy(channelListVisible = true)
            }
            return
        }
        when {
            uiState.channelInfoVisible -> hideChannelInfo()
            uiState.settingVisible -> hideSettingLayout()
            !uiState.channelListVisible -> {
                // 每次呼出都回到当前播放分组，并定位/选中当前播放频道
                val playingGroup = viewModel.getPlayingGroupIndex()
                val groupIndex = playingGroup.takeIf { it in uiState.groups.indices }
                    ?: uiState.selectedGroup
                val channels = uiState.groups.getOrNull(groupIndex)?.getLiveChannels() ?: emptyList()
                val selected = if (groupIndex == playingGroup) {
                    viewModel.currentChannel.value?.channelIndex ?: -1
                } else {
                    -1
                }
                uiState = uiState.copy(
                    channelListVisible = true,
                    selectedGroup = groupIndex,
                    channels = channels,
                    selectedChannel = selected,
                )
                resetHideChannelList()
            }
            else -> hideChannelList()
        }
    }

    private fun hideChannelList() {
        if (!uiState.channelListVisible) return
        if (isPortraitLayout()) {
            // 竖屏节目单常驻，仅清理焦点
            uiState = uiState.copy(focusedChannel = -1, focusedGroup = -1)
            return
        }
        uiState = uiState.copy(channelListVisible = false, focusedChannel = -1, focusedGroup = -1)
    }

    private fun showSettingGroup() {
        if (isPortraitLayout()) {
            // 竖屏：设置面板与节目单在下方区域互相切换
            if (uiState.settingVisible) {
                hideSettingLayout()
                return
            }
            loadCurrentSourceList()
            uiState = uiState.copy(
                settingVisible = true,
                settingGroups = settingGroups.toList(),
            )
            selectSettingGroup(0)
            return
        }
        when {
            uiState.channelListVisible -> hideChannelList()
            uiState.channelInfoVisible -> hideChannelInfo()
            !uiState.settingVisible -> {
                loadCurrentSourceList()
                uiState = uiState.copy(
                    settingVisible = true,
                    settingGroups = settingGroups.toList(),
                )
                selectSettingGroup(0)
                resetHideSettingLayout()
            }
            else -> hideSettingLayout()
        }
    }

    private fun hideSettingLayout() {
        if (!uiState.settingVisible) return
        uiState = uiState.copy(
            settingVisible = false,
            selectedSettingGroup = -1,
            focusedSettingGroup = -1,
            focusedSettingItem = -1,
        )
    }

    private fun showChannelInfo() {
        // 竖屏隐藏底部节目信息条，频道信息展示在下方节目单顶部
        if (isPortraitLayout()) return
        if (!uiState.channelInfoVisible) {
            uiState = uiState.copy(channelInfoVisible = true)
        }
        resetHideChannelInfo()
    }

    private fun hideChannelInfo() {
        if (!uiState.channelInfoVisible) return
        uiState = uiState.copy(channelInfoVisible = false)
    }

    private fun toggleChannelInfo() {
        if (isPortraitLayout()) return
        when {
            uiState.channelListVisible -> hideChannelList()
            uiState.settingVisible -> hideSettingLayout()
            !uiState.channelInfoVisible -> showChannelInfo()
            else -> hideChannelInfo()
        }
    }

    private fun resetHideChannelList() {
        handler.removeCallbacks(hideChannelListRun)
        if (isPortraitLayout()) return
        handler.postDelayed(hideChannelListRun, 6000)
    }

    private fun resetHideSettingLayout() {
        handler.removeCallbacks(hideSettingLayoutRun)
        if (isPortraitLayout()) return
        handler.postDelayed(hideSettingLayoutRun, 6000)
    }

    private fun resetHideChannelInfo() {
        handler.removeCallbacks(hideChannelInfoRun)
        if (isPortraitLayout()) return
        handler.postDelayed(hideChannelInfoRun, 6000)
    }

    private val hideChannelListRun = Runnable { hideChannelList() }
    private val hideSettingLayoutRun = Runnable { hideSettingLayout() }
    private val hideChannelInfoRun = Runnable { hideChannelInfo() }

    // ------------------------------------------------------------------
    // 频道号输入
    // ------------------------------------------------------------------

    private fun numericKeyDown(digit: Int) {
        viewModel.inputChannelDigit(digit)
        handler.removeCallbacks(playSelectedChannelRun)
        handler.postDelayed(playSelectedChannelRun, 2000)
    }

    private val playSelectedChannelRun = Runnable { viewModel.confirmChannelNumber() }

    // ------------------------------------------------------------------
    // 按键分发
    // ------------------------------------------------------------------

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (event.action == KeyEvent.ACTION_DOWN) {
            val keyCode = event.keyCode
            if (keyCode == KeyEvent.KEYCODE_MENU) {
                showSettingGroup()
                return true
            }
            if (!isListOrSettingVisible()) {
                when (keyCode) {
                    KeyEvent.KEYCODE_DPAD_UP -> {
                        resetAutoSkip()
                        if (appPreferences.getBoolean(AppConstants.LIVE_CHANNEL_REVERSE, false))
                            viewModel.playNext() else viewModel.playPrevious()
                        return true
                    }
                    KeyEvent.KEYCODE_DPAD_DOWN -> {
                        resetAutoSkip()
                        if (appPreferences.getBoolean(AppConstants.LIVE_CHANNEL_REVERSE, false))
                            viewModel.playPrevious() else viewModel.playNext()
                        return true
                    }
                    KeyEvent.KEYCODE_DPAD_LEFT -> {
                        toggleChannelInfo()
                        return true
                    }
                    KeyEvent.KEYCODE_DPAD_RIGHT -> {
                        resetAutoSkip()
                        viewModel.playNextSource()
                        return true
                    }
                    KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER,
                    KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE -> {
                        showChannelList()
                        return true
                    }
                    else -> {
                        val digit = digitFromKeyCode(keyCode)
                        if (digit >= 0) {
                            numericKeyDown(digit)
                            return true
                        }
                    }
                }
            }
        }
        return super.dispatchKeyEvent(event)
    }

    private fun isListOrSettingVisible(): Boolean =
        uiState.channelListVisible || uiState.settingVisible

    private fun digitFromKeyCode(keyCode: Int): Int = when (keyCode) {
        in KeyEvent.KEYCODE_0..KeyEvent.KEYCODE_9 -> keyCode - KeyEvent.KEYCODE_0
        in KeyEvent.KEYCODE_NUMPAD_0..KeyEvent.KEYCODE_NUMPAD_9 -> keyCode - KeyEvent.KEYCODE_NUMPAD_0
        else -> -1
    }

    // ------------------------------------------------------------------
    // 触摸手势（滑动换台）
    // ------------------------------------------------------------------

    /** 滑动换台触发阈值（像素，约 140dp） */
    private val slideThreshold by lazy { (140 * resources.displayMetrics.density).toInt() }
    private var touchStartY = 0f
    private var touchTracking = false

    /** 竖屏播放窗底部 y 坐标（状态栏 + 16:9 画面） */
    private fun portraitPlayAreaBottom(): Float {
        val statusBar = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            window.decorView.rootWindowInsets?.getInsets(WindowInsets.Type.statusBars())?.top ?: 0
        } else {
            0
        }
        return resources.displayMetrics.widthPixels * 9f / 16f + statusBar
    }

    override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
        // 竖屏节目单常驻：仅播放窗区域仍支持上下滑动换台，避免影响下方列表滚动
        val slideEnabled = !isListOrSettingVisible() ||
            (isPortraitLayout() && ev.rawY < portraitPlayAreaBottom())
        if (slideEnabled) {
            when (ev.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    touchStartY = ev.rawY
                    touchTracking = true
                }
                MotionEvent.ACTION_MOVE -> {
                    if (touchTracking) {
                        val dy = ev.rawY - touchStartY
                        if (kotlin.math.abs(dy) > slideThreshold) {
                            touchTracking = false
                            val reverse =
                                appPreferences.getBoolean(AppConstants.LIVE_CHANNEL_REVERSE, false)
                            if (dy < 0) {
                                if (reverse) viewModel.playNext() else viewModel.playPrevious()
                            } else {
                                if (reverse) viewModel.playPrevious() else viewModel.playNext()
                            }
                            return true
                        }
                    }
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> touchTracking = false
            }
        }
        return super.dispatchTouchEvent(ev)
    }

    // ------------------------------------------------------------------
    // 时间 / 网速
    // ------------------------------------------------------------------

    /** 读取当前视频分辨率并更新信息条标签 */
    private fun updateVideoSizeNow() {
        if (!::videoView.isInitialized) return
        val size = videoView.videoSize ?: return
        if (size.size < 2 || size[0] <= 0 || size[1] <= 0) return
        val text = "${size[0]} x ${size[1]}"
        if (uiState.videoSizeText != text) {
            uiState = uiState.copy(videoSizeText = text)
        }
    }

    private val updateTimeRun = object : Runnable {
        override fun run() {
            val now = Date()
            uiState = uiState.copy(
                clockText = clockFormat.format(now),
                weekText = weekFormat.format(now),
                dateText = dateFormat.format(now),
            )
            updateVideoSizeNow()
            handler.postDelayed(this, 1000)
        }
    }

    /** 上次非 0 网速（KB/s）与时间戳：用于平滑下载暂停的短瞬归 0 */
    private var lastNetSpeedKb = 0L
    private var lastNetSpeedTime = 0L

    /** 网速平滑保持时长（毫秒） */
    private val netSpeedHoldMs = 1000L

    private fun currentNetSpeedKb(): Long {
        val now = System.currentTimeMillis()
        val speed = videoView.tcpSpeed.coerceAtLeast(0)
        if (speed > 0) {
            lastNetSpeedKb = speed
            lastNetSpeedTime = now
            return speed
        }
        return if (now - lastNetSpeedTime < netSpeedHoldMs) lastNetSpeedKb else 0L
    }

    private val updateNetSpeedRun = object : Runnable {
        override fun run() {
            val speed = currentNetSpeedKb()
            uiState = uiState.copy(
                netSpeedText = String.format(Locale.getDefault(), "%.2fMB/s", speed / 1024.0)
            )
            handler.postDelayed(this, 1000)
        }
    }

    private val updateBufferNetSpeedRun = object : Runnable {
        override fun run() {
            val speed = currentNetSpeedKb()
            uiState = uiState.copy(
                bufferSpeedText = String.format(Locale.getDefault(), "%.2fMB/s", speed / 1024.0),
                bufferSpeedVisible = true,
            )
            handler.postDelayed(this, 1000)
        }
    }

    /** 按播放状态更新右上角网速：加载/缓冲时显示并刷新，其余状态立即隐藏 */
    private fun updateTopRightNetSpeed(playState: Int) {
        val buffering = playState == PlayerConstants.STATE_PREPARING ||
            playState == PlayerConstants.STATE_BUFFERING
        if (buffering) {
            handler.removeCallbacks(updateBufferNetSpeedRun)
            handler.post(updateBufferNetSpeedRun)
        } else {
            handler.removeCallbacks(updateBufferNetSpeedRun)
            uiState = uiState.copy(bufferSpeedVisible = false)
        }
    }

    private fun showTime() {
        uiState = uiState.copy(
            showTime = appPreferences.getBoolean(AppConstants.LIVE_SHOW_TIME, false)
        )
    }

    /** 网速开关：偏好开启时右下角常驻显示并刷新，关闭时恒隐藏 */
    private fun showNetSpeed() {
        val show = appPreferences.getBoolean(AppConstants.LIVE_SHOW_NET_SPEED, false)
        uiState = uiState.copy(showNetSpeed = show)
        handler.removeCallbacks(updateNetSpeedRun)
        if (show) {
            handler.post(updateNetSpeedRun)
        } else {
            uiState = uiState.copy(netSpeedText = "0.00MB/s")
        }
    }

    // ------------------------------------------------------------------
    // 偏好封装
    // ------------------------------------------------------------------

    private fun savePref(key: String, value: Any) {
        appPreferences.putSync(key, value)
    }

    // ------------------------------------------------------------------
    // Flow 订阅
    // ------------------------------------------------------------------

    private fun <U> collectStarted(flow: Flow<U>, action: suspend (U) -> Unit) {
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) { flow.collect(action) }
        }
    }

    private fun observeFlows() {
        collectStarted(viewModel.channelGroups) { list ->
            val groups = ArrayList(list)
            uiState = uiState.copy(groups = groups)
            if (groups.isNotEmpty()) {
                val groupIndex = viewModel.currentGroupIndex.value
                if (groupIndex >= 0) {
                    uiState = uiState.copy(
                        selectedGroup = groupIndex,
                        playingGroup = viewModel.getPlayingGroupIndex(),
                        channels = groups.getOrNull(groupIndex)?.getLiveChannels() ?: emptyList(),
                    )
                }
            }
            // 频道列表加载完成后预加载所有频道 logo
            viewModel.preloadAllChannelLogos()
        }
        collectStarted(viewModel.currentGroupIndex) { index ->
            if (index >= 0) {
                // 同步分组内频道，保证竖屏默认展开当前播放分组时列表有内容；
                // playingGroup 只跟随真正在播放的分组，浏览其它分组时保持原高亮
                val channels = uiState.groups.getOrNull(index)?.getLiveChannels()
                uiState = if (channels != null) {
                    uiState.copy(selectedGroup = index, channels = channels)
                } else {
                    uiState.copy(selectedGroup = index)
                }
            }
        }
        collectStarted(viewModel.currentChannel) { channel ->
            if (channel != null) {
                updateChannelInfo(channel)
                showChannelLogo()
                // 播放频道变化时同步播放分组，供分组列持续高亮
                val playingGroup = viewModel.getPlayingGroupIndex()
                if (playingGroup >= 0) {
                    uiState = uiState.copy(playingGroup = playingGroup)
                }
                // 同步频道列表选中态：仅当本地列表对应播放分组时高亮，避免跨分组选中错误项
                val idx = channel.channelIndex
                if (idx >= 0 && uiState.selectedGroup == viewModel.getPlayingGroupIndex()) {
                    uiState = uiState.copy(selectedChannel = idx)
                }
            }
        }
        collectStarted(viewModel.currentUrl) { url ->
            if (url.isNotEmpty()) {
                videoView.release()
                videoView.setUrl(url, viewModel.currentHeaders.value)
                videoView.start()
                showChannelInfo()
            }
        }
        collectStarted(viewModel.epgList) { list ->
            updateEpgDisplay(list)
        }
        collectStarted(viewModel.channelNumberInput) { input ->
            uiState = uiState.copy(channelNumberInput = input)
        }
        collectStarted(viewModel.loadState) { loadState ->
            if (loadState == LiveLoadState.EMPTY) {
                PolarisToast.makeText(this, getString(uiR.string.toast_no_live_channel), Toast.LENGTH_SHORT).show()
                finish()
            }
        }
        collectStarted(viewModel.toast) { msg ->
            PolarisToast.makeText(this, msg, Toast.LENGTH_SHORT).show()
        }
        collectStarted(viewModel.error) { msg ->
            PolarisToast.makeText(this, msg, Toast.LENGTH_SHORT).show()
        }
    }

    private fun updateChannelInfo(channel: LiveChannelItem) {
        val sourceNum = channel.sourceNum
        val sourceIdx = channel.sourceIndex
        val sourceText = if (sourceNum <= 0) "1/1" else {
            getString(uiR.string.live_line_fmt, sourceIdx + 1, sourceNum)
        }
        uiState = uiState.copy(
            channelName = channel.channelName ?: "",
            channelNumber = channel.channelNum,
            sourceText = sourceText,
            // 切台后清空上一频道的分辨率与台标，避免新流就绪前显示残留信息
            videoSizeText = "",
            logoDrawable = null,
        )
    }

    /**
     * 展示频道 logo：
     * 内存缓存 → 本地文件缓存（未过期）→ 失败标记 → 网络 primary/fallback → 成功写缓存/失败标记。
     */
    private fun showChannelLogo() {
        val channel = viewModel.currentChannel.value ?: return
        val channelName = channel.channelName ?: return
        val (logoUrl, fallback) = viewModel.computeChannelLogo(channelName)
        val epgid = com.tvbox.kotlin.core.common.util.EpgUtil.getEpgid(channelName)
            ?.ifEmpty { channelName } ?: channelName
        viewModel.getCachedLogo(epgid)?.let {
            uiState = uiState.copy(logoDrawable = it)
            return
        }
        logoJob?.cancel()
        logoJob = lifecycleScope.launch {
            val cacheFile = viewModel.getLogoCacheFile(epgid)
            val fromFile = if (cacheFile.exists() &&
                System.currentTimeMillis() - cacheFile.lastModified() < 24 * 60 * 60 * 1000L
            ) {
                CoilUtils.loadDrawable(this@LivePlayActivity, Uri.fromFile(cacheFile).toString(), 512)
            } else {
                null
            }
            if (fromFile != null) {
                // 文件缓存只回填内存，避免每次切台都重写一遍磁盘
                viewModel.cacheLogo(epgid, fromFile, persist = false)
                if (isCurrentEpgid(epgid)) uiState = uiState.copy(logoDrawable = fromFile)
                return@launch
            }
            if (viewModel.isLogoFailed(epgid)) {
                if (isCurrentEpgid(epgid)) uiState = uiState.copy(logoDrawable = null)
                return@launch
            }
            var drawable = CoilUtils.loadDrawable(this@LivePlayActivity, logoUrl, 512)
            if (drawable == null && fallback != null) {
                drawable = CoilUtils.loadDrawable(this@LivePlayActivity, fallback, 512)
            }
            if (!isCurrentEpgid(epgid)) return@launch
            if (drawable != null) {
                viewModel.cacheLogo(epgid, drawable)
                uiState = uiState.copy(logoDrawable = drawable)
            } else {
                viewModel.markLogoFailed(epgid)
                uiState = uiState.copy(logoDrawable = null)
            }
        }
    }

    /** 指定 epgid 是否仍对应当前播放频道（切台后旧加载请求的结果应被忽略） */
    private fun isCurrentEpgid(epgid: String): Boolean {
        val channel = viewModel.currentChannel.value ?: return false
        val name = channel.channelName ?: return false
        return (com.tvbox.kotlin.core.common.util.EpgUtil.getEpgid(name)?.ifEmpty { name } ?: name) == epgid
    }

    // ------------------------------------------------------------------
    // 主题
    // ------------------------------------------------------------------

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
        /** 每个线路在换源前的原地重播次数上限 */
        private const val MAX_REPLAY_PER_SOURCE = 1

        /** 自动换源最短延迟：避免播放器错误回调导致毫秒级连续切源 */
        private const val MIN_SWITCH_DELAY_MS = 3_000L

        /** 关闭自动换源时，卡加载/出错后的重播延迟 */
        private const val REPLAY_ONLY_DELAY_MS = 30_000L
    }
}
