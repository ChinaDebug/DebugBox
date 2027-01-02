package com.tvbox.kotlin.feature.play.ui

import android.annotation.TargetApi
import android.app.Activity
import android.app.PendingIntent
import android.app.PictureInPictureParams
import android.app.RemoteAction
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.res.Configuration
import android.graphics.drawable.Icon
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.util.Rational
import android.view.KeyEvent
import android.view.View
import android.view.WindowManager
import android.widget.ImageView
import android.widget.ProgressBar
import android.widget.TextView
import android.widget.Toast
import com.tvbox.kotlin.core.ui.toast.PolarisToast
import androidx.activity.OnBackPressedCallback
import androidx.activity.viewModels
import androidx.core.content.IntentCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.lifecycleScope
import com.tvbox.kotlin.core.common.AppConstants
import com.tvbox.kotlin.core.common.EventHub
import com.tvbox.kotlin.core.common.TypedEvent
import com.tvbox.kotlin.core.common.bean.DrivePlayFile
import com.tvbox.kotlin.core.common.bean.DrivePlaySession
import com.tvbox.kotlin.core.common.bean.ParseBean
import com.tvbox.kotlin.core.common.bean.VodInfo
import com.tvbox.kotlin.core.common.util.PlayExtras
import com.tvbox.kotlin.core.server.ControlManager
import com.tvbox.kotlin.core.network.OkHttpHelper
import com.tvbox.kotlin.core.ui.DriveBrowser
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import com.tvbox.kotlin.core.player.MyVideoView
import com.tvbox.kotlin.core.player.PlayerConstants
import com.tvbox.kotlin.core.player.danmaku.DanmakuView
import com.tvbox.kotlin.core.player.subtitle.widget.SimpleSubtitleView
import com.tvbox.kotlin.core.ui.BaseBindingActivity
import com.tvbox.kotlin.core.ui.CoilUtils
import com.tvbox.kotlin.core.ui.R as uiR
import com.tvbox.kotlin.feature.play.databinding.ActivityPlayBinding
import com.tvbox.kotlin.feature.play.ui.widget.LrcParser
import com.tvbox.kotlin.feature.play.ui.widget.LrcView
import com.tvbox.kotlin.feature.play.ui.widget.LyricLoader
import org.json.JSONArray
import com.tvbox.kotlin.feature.play.ui.subtitle.SubtitleRepository
import dagger.hilt.android.AndroidEntryPoint
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import javax.inject.Inject

/**
 * 播放页 Activity。
 *
 * 全屏播放 [MyVideoView]，集成自定义控制器 [PlayerVodControlView]、弹幕 [DanmakuView]、
 * 字幕 [SimpleSubtitleView]，通过 [PlayViewModel] 管理播放状态、剧集、解码器、缩放、倍速，
 * 实现进度记忆、错误重试、画中画与后台播放。
 *
 * 播放/弹幕/字幕/菜单逻辑抽入 [PlaySession]、[DanmuController]、
 * [SubtitleController]、[PlayerMenuController]、[ControllerListenerDelegate]，
 * 本类保留广告净化、进度保存、画中画、通知栏/PlayService、选集弹窗等宿主专属能力与控制器装配。
 */
@AndroidEntryPoint
class PlayActivity : BaseBindingActivity<ActivityPlayBinding>() {

    @Inject
    lateinit var subtitleRepository: SubtitleRepository

    @Inject
    lateinit var m3u8Purifier: M3u8Purifier

    @Inject
    lateinit var okHttpHelper: OkHttpHelper

    @Inject
    lateinit var driveBrowser: DriveBrowser

    companion object {
        // Intent extras 键名
        const val EXTRA_URL = "url"
        const val EXTRA_TITLE = "title"
        const val EXTRA_POSITION = "position"
        const val EXTRA_VOD_ID = "vodId"
        const val EXTRA_SOURCE_KEY = "sourceKey"
        const val EXTRA_VOD_INFO = PlayExtras.VOD_INFO
        const val EXTRA_PLAYER_CFG = PlayExtras.PLAYER_CFG
        const val EXTRA_PLAY_MODE = PlayExtras.PLAY_MODE
        const val EXTRA_DRIVE_SESSION = PlayExtras.DRIVE_SESSION
        const val EXTRA_DANMU = "danmu"
        const val EXTRA_DANMU_FILE = "danmakuFilePath"
        const val EXTRA_PARSE_LIST = "parseList"

        // 画中画广播
        private const val BROADCAST_ACTION = "VOD_CONTROL"
        const val BROADCAST_ACTION_PREV = 0
        const val BROADCAST_ACTION_PLAYPAUSE = 1
        const val BROADCAST_ACTION_NEXT = 2

        /** 画中画按钮 PendingIntent 请求码基数（避免与通知栏按钮请求码冲突） */
        private const val PIP_REQUEST_CODE_BASE = 1000

        /** 进度保存间隔（毫秒） */
        private const val PROGRESS_SAVE_INTERVAL = 10_000L
    }

    override val layoutId = com.tvbox.kotlin.feature.play.R.layout.activity_play

    private val viewModel: PlayViewModel by viewModels()

    private lateinit var mVideoView: MyVideoView
    private lateinit var mController: PlayerVodControlView
    private var danmakuView: DanmakuView? = null
    private var subtitleView: SimpleSubtitleView? = null

    private var playLoading: ProgressBar? = null
    private var playLoadError: ImageView? = null
    private var playLoadTip: TextView? = null

    /** 已处理的解析器实例：collectStarted 重订阅会重新发射当前值，同一实例跳过避免重播 */
    private var handledParse: ParseBean? = null

    private val mainHandler = Handler(Looper.getMainLooper())

    /** 进度定时保存任务 */
    private val progressSaveRunnable = object : Runnable {
        override fun run() {
            saveCurrentProgress()
            mainHandler.postDelayed(this, PROGRESS_SAVE_INTERVAL)
        }
    }

    /** 画中画广播接收 */
    private var pipActionReceiver: BroadcastReceiver? = null

    /** 后台播放通知控制广播接收 */
    private var notificationControlReceiver: BroadcastReceiver? = null

    /** PlayService 是否已启动，避免重复启动 */
    private var playServiceStarted = false

    /** 是否已保存历史 */
    private var historySaved = false

    /** 投屏接收模式：由投屏请求直接携带播放地址进入，不记历史/进度，控制栏精简 */
    private var isCastMode = false

    /** 网盘临时播放模式：保留选集/自动连播，切集与字幕按需解析直链，不写任何记录 */
    private var isDriveMode = false
    private var driveSession: DrivePlaySession? = null
    private var driveEpisodeJob: Job? = null
    private var driveSubtitleJob: Job? = null
    private val driveSubtitleDir: File by lazy { File(cacheDir, "drive_subtitle") }

    /** 网盘切集/重试接管：切集前先按文件标识解析当前有效直链 */
    private val driveEpisodeDelegate = object : ControllerListenerDelegate.EpisodeDelegate {
        override fun onPlayNext(): Boolean = switchDriveByStep(forward = true)

        override fun onPlayPrevious(): Boolean = switchDriveByStep(forward = false)

        override fun onAutoNext(): Boolean = switchDriveByStep(forward = true)

        override fun onRetry(): Boolean {
            if (!isDriveMode || driveSession == null) return false
            replayCurrentDriveEpisode()
            return true
        }
    }

    /** 纯音频模式是否生效：自动检测到纯音频源后进入（隐藏弹幕/字幕，显示波形+歌词面板） */
    private var audioModeActive = false

    /** 纯音频模式歌词控件 */
    private lateinit var lrcView: LrcView

    /** 歌词加载任务（切集时取消，避免旧集歌词覆盖新集） */
    private var lyricJob: Job? = null

    /** 用户手动暂停标志：手动暂停后切后台不自动恢复播放；后台自动暂停/音频焦点丢失暂停则回前台自动恢复 */
    private var userPaused = false

    /** 画面右侧长按 2 倍速前的原速 */
    private var screenSpeedBeforeLongPress = 1.0f
    /** 是否处于画面右侧长按 2 倍速中 */
    private var isScreenLongPressSpeeding = false

    // ------------------------------------------------------------------
    // 能力控制器装配
    // ------------------------------------------------------------------

    /** 播放宿主实现：屏蔽 Fragment/Activity 差异 */
    private val host = object : PlayHost {
        override val context: Context get() = this@PlayActivity
        override val activity: Activity? get() = this@PlayActivity
        override val videoView: MyVideoView get() = mVideoView
        override val controller: PlayerVodControlView get() = mController
        override val viewModel: PlayViewModel get() = this@PlayActivity.viewModel
        override val mainHandler: Handler get() = this@PlayActivity.mainHandler
        override val scope: CoroutineScope get() = lifecycleScope
        override val danmakuView: DanmakuView? get() = this@PlayActivity.danmakuView
        override val subtitleView: SimpleSubtitleView? get() = this@PlayActivity.subtitleView

        override var userPaused: Boolean
            get() = this@PlayActivity.userPaused
            set(value) {
                this@PlayActivity.userPaused = value
            }

        override fun isAlive(): Boolean = !isFinishing && !isDestroyed

        override fun showTip(message: String, loading: Boolean, error: Boolean) {
            this@PlayActivity.showTip(message, loading, error)
        }

        override fun hideTip() {
            this@PlayActivity.hideTip()
        }

        override fun postOnUi(runnable: () -> Unit) {
            runOnUiThread { runnable() }
        }
    }

    private lateinit var danmuController: DanmuController
    private lateinit var subtitleController: SubtitleController
    private lateinit var menuController: PlayerMenuController
    private lateinit var session: PlaySession
    private lateinit var controllerDelegate: ControllerListenerDelegate

    // ------------------------------------------------------------------
    // 生命周期
    // ------------------------------------------------------------------

    /** 横竖屏切换不重建页面，固定尺寸需按新的窗口宽度重新换算 */
    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        PlayerDesignSizer.apply(binding.root, true)
    }

    override fun initView(savedInstanceState: Bundle?) {        // 全屏沉浸式；默认横屏由 Manifest screenOrientation=sensorLandscape 保证，
        // 此处不再强制 LANDSCAPE，否则点击横竖屏切换按钮进入竖屏后 Activity 重建会被拉回横屏
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        hideSystemUI()

        mVideoView = binding.mVideoView
        danmakuView = binding.danmaku
        // 弹幕覆盖全屏时不拦截触摸，保证点击画面能唤出控制栏（触摸唤出）
        danmakuView?.isClickable = false
        playLoading = binding.playLoading
        playLoadError = binding.playLoadError
        playLoadTip = binding.playLoadTip
        // 加载提示、音频面板等固定尺寸按设计基准换算（XML 不再引用 mm 资源）
        PlayerDesignSizer.apply(binding.root, true)

        mController = PlayerVodControlView(this)
        mVideoView.setVideoController(mController)
        danmakuView?.let { mVideoView.setDanmuView(it) }
        mVideoView.setScreenDisplay(mController.screenDisplayView)
        subtitleView = mController.subtitleView

        // 纯音频模式：面板注入播放器内部（渲染层与控制层之间），自动检测纯音频源后切换
        lrcView = binding.lrcView
        mVideoView.setAudioPanel(binding.audioPanel)
        mVideoView.onAudioModeChanged = { audio -> onAudioModeChange(audio) }
        // 进入全屏播放页：停止可能残留的服务内后台音频播放，避免与页面播放器叠加
        com.tvbox.kotlin.core.server.PlayService.stopBackgroundAudio(this)

        // 装配能力控制器
        danmuController = DanmuController(host)
        subtitleController = SubtitleController(host, subtitleRepository).apply {
            // 保留差异：全屏播放器关闭字幕带「字幕已关闭」提示
            showCloseSubtitleToast = true
        }
        menuController = PlayerMenuController(host)
        session = PlaySession(host, danmuController).apply {
            // 保留差异：解析成功后走广告净化再播放
            playWithPurify = this@PlayActivity::playWithPurify
        }
        menuController.onRestartPlay = {
            if (isDriveMode) {
                replayCurrentDriveEpisode()
            } else {
                session.startPlayUrl(session.currentPlayUrl, session.currentHeaders)
            }
        }
        controllerDelegate = ControllerListenerDelegate(
            host, danmuController, subtitleController, menuController, session
        ).apply {
            // 暂停时主动显示右上角暂停条（绕过部分内核状态回调时序导致不显示的问题）
            onPauseBarShow = { mController.showPauseBar() }
            // 选集弹窗
            onSelectEpisodeAction = { showEpisodeDialog() }
            // 画面右侧长按：恒定 2 倍速播放，松手恢复原速
            onScreenLongPressSpeed = {
                if (isScreenLongPressSpeeding) {
                    false
                } else {
                    screenSpeedBeforeLongPress = viewModel.speed.value
                    isScreenLongPressSpeeding = true
                    viewModel.switchSpeed(2.0f)
                    true
                }
            }
            onScreenLongPressSpeedRelease = {
                if (isScreenLongPressSpeeding) {
                    isScreenLongPressSpeeding = false
                    val restore = if (screenSpeedBeforeLongPress > 0) screenSpeedBeforeLongPress else 1.0f
                    viewModel.switchSpeed(restore)
                }
            }
        }
        mController.setListener(controllerDelegate)

        // 控制器由宿主转发 MyVideoView 的播放状态与进度回调
        mVideoView.onPlayStateChange = { state ->
            mController.setPlayState(state)
            mController.onPlayStateChanged(state)
            // 视频尺寸可能在 PREPARED/PLAYING 时才就绪，此时更新分辨率与横竖屏切换按钮
            // （onPlayStateChanged，避免 onVideoSizeChanged 偶发不触发导致竖屏按钮不显示）
            if (state == PlayerConstants.STATE_PREPARED || state == PlayerConstants.STATE_PLAYING) {
                menuController.updateResolution()
            }
            if (state == PlayerConstants.STATE_PLAYING) {
                // 播放即启动媒体服务：通知栏/锁屏媒体卡片全程可用（onStop 仍兜底启动，幂等）
                ensurePlayServiceRunning()
                // 纯音频模式：进入播放态后按当前播放地址尝试加载歌词
                // （爬虫 playerContent 直接返回 lrc 时已由 currentLrc 观察显示，仅源未提供时降级同名 .lrc）
                if (audioModeActive && viewModel.currentLrc.value.isEmpty()) {
                    loadLyric(session.currentPlayUrl)
                }
            }
            // 画中画模式下播放/暂停状态变化：刷新控制按钮图标，并立即同步媒体会话/通知
            // （避免通知栏与锁屏卡片状态滞后，系统按过期状态发送相反控制导致"莫名停止/恢复"）
            if (state == PlayerConstants.STATE_PLAYING || state == PlayerConstants.STATE_PAUSED) {
                updatePipActions()
                syncMediaSessionNow()
            }
        }
        mVideoView.onProgressChange = { duration, position ->
            mController.setProgress(duration.toInt(), position.toInt())
            // 同步总时长，进度保存依赖其判断（未获取到时长前不落盘）
            viewModel.updateDuration(duration)
            // 歌词跟随播放进度高亮当前行
            if (audioModeActive) lrcView.updateProgress(position)
            // 媒体锁屏卡片：同步播放状态/进度（仅媒体服务运行中）
            if (playServiceStarted) {
                com.tvbox.kotlin.core.server.PlayService.syncPlayback(
                    this,
                    viewModel.title.value.ifEmpty { "TVBox" },
                    viewModel.currentEpisode.value?.name.orEmpty(),
                    duration,
                    position,
                    mVideoView.isPlaying
                )
            }
        }
        // 实时更新网速显示（独立于进度刷新，加载/缓冲阶段也持续更新）
        mVideoView.onNetSpeedChange = { speed ->
            mController.setNetSpeed(speed)
        }
        // 缓冲进度同步到进度条缓冲层
        mVideoView.onBufferedChange = { percent ->
            mController.setBufferedProgress(percent)
        }
        // 视频尺寸就绪后更新分辨率显示与横竖屏切换按钮
        mVideoView.onVideoSizeChangedListener = { _, _ -> menuController.updateResolution() }
        // 控制栏显示时补刷分辨率，覆盖尺寸在控制栏隐藏期间才就绪的情况
        mController.onInfoRefresh = { menuController.updateResolution() }

        // 返回键处理
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                if (mController.handleBackPressed()) return
                saveCurrentProgress()
                // 切集解析中跳过，避免旧播放器位置错写入新集历史
                if (!session.progressSaveLocked) {
                    viewModel.saveVodRecord(mVideoView.currentPosition)
                }
                isEnabled = false
                onBackPressedDispatcher.onBackPressed()
            }
        })
    }

    override fun initData() {
        // 解析 Intent extras
        val url = intent.getStringExtra(EXTRA_URL).orEmpty()
        val title = intent.getStringExtra(EXTRA_TITLE)
        val position = intent.getLongExtra(EXTRA_POSITION, 0L)
        val vodId = intent.getStringExtra(EXTRA_VOD_ID)
        val sourceKey = intent.getStringExtra(EXTRA_SOURCE_KEY)
        val vodInfo = IntentCompat.getSerializableExtra(intent, EXTRA_VOD_INFO, VodInfo::class.java)
        val playerCfg = intent.getStringExtra(EXTRA_PLAYER_CFG)
        val danmu = intent.getStringExtra(EXTRA_DANMU)?.takeIf { it.isNotEmpty() }
            ?: intent.getStringExtra(EXTRA_DANMU_FILE)?.let { path ->
                // 投屏弹幕经临时文件传递（避免 Intent/Binder 大小限制），读后删除
                try {
                    java.io.File(path).takeIf { it.exists() }?.let { f ->
                        val content = f.readText(Charsets.UTF_8)
                        f.delete()
                        content
                    }
                } catch (_: Throwable) {
                    null
                }
            }
        val parseListJson = intent.getStringExtra(EXTRA_PARSE_LIST)

        // 加载解析器列表（由 :app 通过 Intent 注入），使用 JSONArray 解析避免引入 gson 依赖
        if (!parseListJson.isNullOrEmpty()) {
            try {
                val array = JSONArray(parseListJson)
                val list = ArrayList<ParseBean>(array.length())
                for (i in 0 until array.length()) {
                    val obj = array.optJSONObject(i) ?: continue
                    val bean = ParseBean()
                    bean.name = obj.optString("name")
                    bean.setUrl(obj.optString("url"))
                    bean.ext = obj.optString("ext", "")
                    bean.type = obj.optInt("type", 0)
                    bean.setDefault(obj.optBoolean("isDefault", false))
                    list.add(bean)
                }
                viewModel.setParseBeans(list)
            } catch (_: Throwable) {
                // 解析器列表解析失败忽略
            }
        }

        // 播放模式判定：网盘模式显式传入剧集会话；投屏/直链推送仍按无影片信息判定
        val playMode = intent.getStringExtra(EXTRA_PLAY_MODE)
        isDriveMode = playMode == PlayExtras.MODE_DRIVE && vodInfo != null
        driveSession = if (isDriveMode) DrivePlaySession.decode(intent.getStringExtra(EXTRA_DRIVE_SESSION)) else null
        if (driveSession == null) isDriveMode = false
        val castProvider: (suspend () -> String?)? = if (isDriveMode) {
            { resolveCurrentDriveForCast() }
        } else {
            null
        }
        viewModel.setCastUrlProvider(castProvider)
        isCastMode = !isDriveMode && vodInfo == null && url.isNotEmpty()
        // 投屏、直链推送、网盘均为临时播放：不写历史与进度，也不读写各集记忆
        viewModel.setTempPlayback(isCastMode || isDriveMode)

        viewModel.loadPlayInfo(
            url,
            title,
            position,
            vodId,
            sourceKey,
            vodInfo,
            playerCfg
        )
        // 绑定片头片尾记忆键，恢复该影片上次设置的跳过时间；未设置时使用源配置默认值
        mController.setSkipTimeKey(
            viewModel.skipTimeKey(),
            viewModel.sourceSkipStartSec(),
            viewModel.sourceSkipEndSec(),
        )
        if (danmu != null) {
            viewModel.setDanmu(danmu)
            danmuController.checkDanmu()
        }

        // 标题
        mController.setTitle(title)

        // 投屏接收模式精简控制栏（隐藏投屏/上下集/播放器切换/解析栏/片头片尾等）
        if (isCastMode) {
            mController.setCastMode(true)
        }

        // 收集 ViewModel 状态
        observeViewModel()

        // 应用屏显配置（右上角网速/进度时间/系统时间/电量显隐）
        menuController.applyScreenDisplay()

        // 启动播放
        if (isDriveMode) {
            controllerDelegate.episodeDelegate = driveEpisodeDelegate
            if (url.isNotEmpty()) {
                // 网盘首集直链已由列表页解析，直接装配播放，跳过净化与爬虫解析
                session.startPlayUrl(url, viewModel.getPlayerCfgHeaders())
                scheduleDriveSubtitleAutoMatch()
            } else {
                showTip(getString(uiR.string.play_err_no_video_addr), false, true)
            }
            danmuController.checkDanmu()
        } else if (url.isNotEmpty()) {
            if (isCastMode) {
                // 投屏接收：直接播放发送端给出的直链，不做广告净化（净化属发送端本地处理，
                // 对投屏直链再净化会因下载/本地服务链路导致播放失败）
                session.startPlayUrl(url, viewModel.getPlayerCfgHeaders())
            } else {
                // 直链播放携带 playerCfg 中的请求头（如网盘 WebDAV 认证）
                playWithPurify(url, viewModel.getPlayerCfgHeaders())
            }
            // 直链播放时若有弹幕来源则按播放状态检查
            danmuController.checkDanmu()
        } else if (vodInfo != null) {
            val episodeUrl = viewModel.currentEpisode.value?.url
            if (!episodeUrl.isNullOrEmpty()) {
                session.loadAndPlay(episodeUrl)
            } else {
                showTip(getString(uiR.string.play_err_no_video_addr), false, true)
            }
        } else {
            showTip(getString(uiR.string.play_err_no_play_addr), false, true)
        }
    }

    /**
     * 播放入口：净化 m3u8（移除 404 坏分片 + 广告）后播放，逻辑抽入 [M3u8Purifier]（详情页预览共用）。
     */
    private fun playWithPurify(url: String, headers: Map<String, String>?) {
        // 记录净化前的原始地址：净化成功走本地代理后 currentPlayUrl 为 127.0.0.1/m3u8，
        // 复制/投屏/推送需用此原始地址，外部设备才能访问
        session.originalPlayUrl = url
        session.originalHeaders = headers
        showTip(getString(uiR.string.play_tip_filtering_ads), true, false)
        lifecycleScope.launch {
            m3u8Purifier.onAdRemoved = { count ->
                if (count > 0) {
                    PolarisToast.makeText(
                        this@PlayActivity,
                        getString(uiR.string.play_toast_ads_removed, count),
                        Toast.LENGTH_SHORT
                    ).show()
                }
            }
            m3u8Purifier.purify(url, headers) { playUrl, playHeaders ->
                hideTip()
                session.startPlayUrl(playUrl, playHeaders)
            }
        }
    }

    /** 处理解析器切换 */
    private fun handleParseChange(parse: ParseBean) {
        val currentEpisodeUrl = viewModel.currentEpisode.value?.url
        if (!currentEpisodeUrl.isNullOrEmpty()) {
            session.loadAndPlay(currentEpisodeUrl)
        }
    }

    override fun onStart() {
        super.onStart()
        registerPipReceiver()
        registerNotificationControlReceiver()
    }

    override fun onResume() {
        super.onResume()
        mainHandler.postDelayed(progressSaveRunnable, PROGRESS_SAVE_INTERVAL)
        // 回前台恢复播放：非用户手动暂停且播放器处于暂停态（后台暂停/音频焦点被抢占自动暂停）时自动恢复，
        // 避免切后台回前台画面黑屏、需手动操作或误判为重新加载（onResume resume）
        if (!userPaused && mVideoView.playState == PlayerConstants.STATE_PAUSED) {
            mVideoView.resume()
        }
        // 回前台隐藏控制栏，避免控制栏按钮焦点框残留
        mController.hideBottom()
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        // 播放器横竖屏都保持全屏沉浸，覆盖基类竖屏恢复状态栏的策略
        if (hasFocus && !isInPictureInPictureMode) hideSystemUI()
    }

    override fun onPause() {
        super.onPause()
        mainHandler.removeCallbacks(progressSaveRunnable)
        saveCurrentProgress()
        // 切后台前隐藏控制栏并清空按钮焦点，回前台时不会残留白色焦点边框
        mController.hideBottom()
        // 后台播放类型为 0（关闭）时切后台暂停播放，回前台自动恢复
        if (viewModel.backgroundPlayType() == 0 && mVideoView.isPlaying) {
            mVideoView.pause()
        }
        // 画中画类型兜底：正常应经 onUserLeaveHint 进入 PiP（画面由系统保留）；
        // 若设备/系统未进入 PiP（如模拟器异常），延迟暂停，避免误表现为"只有音频无画面"
        if (viewModel.backgroundPlayType() == 2) {
            mainHandler.post {
                if (!isFinishing && !isDestroyed && mVideoView.isPlaying && !isInPictureInPictureMode) {
                    mVideoView.pause()
                }
            }
        }
    }

    override fun onStop() {
        super.onStop()
        // 后台播放类型为 0（关闭）时不出后台：不启动播放服务
        if (viewModel.backgroundPlayType() == 0) return
        // 后台播放：不主动暂停，由系统决定是否进入 PiP
        // 启动 PlayService 维持进程存活并显示通知
        ensurePlayServiceRunning()
    }

    override fun onDestroy() {
        super.onDestroy()
        mainHandler.removeCallbacksAndMessages(null)
        unregisterPipReceiver()
        unregisterNotificationControlReceiver()
        stopPlayService()
        lyricJob?.cancel()
        driveEpisodeJob?.cancel()
        driveSubtitleJob?.cancel()
        if (isDriveMode) runCatching { driveSubtitleDir.deleteRecursively() }
        mController.clearListener()
        // 退出界面：强制取消弹幕加载（阻塞网络任务结束后凭代际丢弃结果，不操作已销毁的视图）
        danmuController.exitAudioMode(reload = false)
        danmuController.cancelLoad()
        viewModel.stopProtocolTasks()
        try {
            mVideoView.release()
        } catch (_: Throwable) {
            // 释放异常忽略，避免影响退出流程
        }
    }

    // ------------------------------------------------------------------
    // 状态收集
    // ------------------------------------------------------------------

    private fun observeViewModel() {
        lifecycleScope.launch {
            // 爬虫异步生成弹幕后经 GET /action?do=refresh 回传弹幕地址，收到后立即加载
            EventHub.events.collect { event ->
                if (event is TypedEvent && event.type == ControlManager.TYPE_DANMU_REFRESH) {
                    val url = event.payload as? String ?: return@collect
                    if (url.isEmpty()) return@collect
                    viewModel.setDanmu(url)
                    // 弹幕地址可能与首次解析相同（内容后到），必须强制重取
                    danmuController.onSourceDanmuReady()
                }
            }
        }
        collectStarted(viewModel.playerType) { type ->
            session.applyPlayerConfig(forcePlayerType = type)
        }
        collectStarted(viewModel.speed) { speed ->
            session.applySpeed(speed)
            mController.setSpeedText(speed)
        }
        collectStarted(viewModel.playState) { state ->
            when (state) {
                PlayState.PLAYING -> {
                    hideTip()
                    // 投屏接收模式：播放成功后再次应用控制栏精简，防止被其他逻辑覆盖
                    if (isCastMode) mController.setCastMode(true)
                    // 首次进入播放状态时尝试记录（内部有 position>0 守卫，
                    // 刚开播时可能为 0 而不记录，后续由 saveCurrentProgress/退出时补记）。
                    // 临时播放模式不写历史
                    if (!historySaved && !viewModel.isTempPlayback()) {
                        historySaved = true
                        viewModel.saveVodRecord(mVideoView.currentPosition)
                    }
                }
                // 错误提示由 handlePlayError 展示具体原因
                else -> Unit
            }
        }
        collectStarted(viewModel.currentEpisode) { episode ->
            episode?.name?.let { mController.setTitle("${viewModel.title.value} : $it") }
            // 剧集切换后更新通知显示
            updatePlayServiceInfo()
            if (audioModeActive) updateAudioTitle()
        }
        // 爬虫 playerContent 直接返回的 LRC 歌词：解析成功后即时显示（含视频/音频模式）
        collectStarted(viewModel.currentLrc) { lrc ->
            if (lrc.isNotEmpty() && !isFinishing && !isDestroyed) {
                lrcView.setLyric(LrcParser.parse(lrc))
            }
        }
        collectStarted(viewModel.title) { title ->
            if (title.isNotEmpty()) mController.setTitle(title)
            if (audioModeActive) updateAudioTitle()
        }
        collectStarted(viewModel.parseBeans) { list ->
            mController.setParseList(list)
        }
        collectStarted(viewModel.currentParse) { parse ->
            // 解析器切换后重新播放（仅在解析器实例实际变化时触发。
            // collectStarted 基于 repeatOnLifecycle(STARTED)，切后台回前台重订阅
            // 会重新发射当前值，同一解析器重复触发会 loadAndPlay 从头重播）
            if (parse != null && parse !== handledParse) {
                handledParse = parse
                handleParseChange(parse)
            }
        }
        collectStarted(viewModel.error) { msg ->
            if (msg.isNotEmpty()) PolarisToast.makeText(this, msg, Toast.LENGTH_SHORT).show()
        }
        // 解析阶段提示：常规解析 / 嗅探 / 超级解析
        collectStarted(viewModel.resolveStage) { stage ->
            when (stage) {
                PlayViewModel.RESOLVE_STAGE_PARSE -> showTip(getString(uiR.string.play_tip_resolving), true, false)
                PlayViewModel.RESOLVE_STAGE_SNIFF -> showTip(getString(uiR.string.play_tip_sniffing), true, false)
                PlayViewModel.RESOLVE_STAGE_SUPER -> showTip(getString(uiR.string.play_tip_super_resolving), true, false)
            }
        }
    }

    // ------------------------------------------------------------------
    // 进度保存
    // ------------------------------------------------------------------

    /** 保存当前播放进度（投屏/直链推送/网盘临时播放不保存进度与历史） */
    private fun saveCurrentProgress() {
        if (viewModel.isTempPlayback()) return
        // 切集解析中跳过保存，避免旧播放器位置错写入新集进度键
        if (session.progressSaveLocked) return
        val url = session.currentPlayUrl
        if (url.isEmpty()) return
        val position = mVideoView.currentPosition
        if (position > 0) {
            viewModel.saveProgress(url, position)
            // 同步 ViewModel 进度并写入历史（内部有 position>0 守卫）
            viewModel.updatePosition(position)
            viewModel.saveVodRecord(position)
        }
    }

    // ------------------------------------------------------------------
    // 提示显示
    // ------------------------------------------------------------------

    /** 显示加载/错误提示 */
    private fun showTip(message: String, loading: Boolean, error: Boolean) {
        runOnUiThread {
            if (isFinishing || isDestroyed) return@runOnUiThread
            playLoadTip?.text = message
            playLoadTip?.visibility = if (message.isEmpty()) View.GONE else View.VISIBLE
            playLoading?.visibility = if (loading) View.VISIBLE else View.GONE
            playLoadError?.visibility = if (error) View.VISIBLE else View.GONE
        }
    }

    /** 隐藏提示 */
    private fun hideTip() {
        runOnUiThread {
            playLoadTip?.visibility = View.GONE
            playLoading?.visibility = View.GONE
            playLoadError?.visibility = View.GONE
        }
    }

    // ------------------------------------------------------------------
    // 系统UI
    // ------------------------------------------------------------------

    /**
     * 全屏沉浸式：隐藏状态栏与导航栏，并让内容延伸到刘海/挖孔区域。
     * 统一走 WindowCompat + WindowInsetsController，低版本由其内部转换系统标志；
     * Android 9/10 需将 layoutInDisplayCutoutMode 置为 SHORT_EDGES 才允许内容进刘海。
     */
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
            // 必须关闭系统窗口适配，否则全屏内容无法延伸到刘海/挖孔区域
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

    // ------------------------------------------------------------------
    // 画中画
    // ------------------------------------------------------------------

    @TargetApi(Build.VERSION_CODES.O)
    override fun onUserLeaveHint() {
        super.onUserLeaveHint()
        if (shouldEnterPip()) {
            enterPipMode()
        }
    }

    /** 是否应进入画中画 */
    private fun shouldEnterPip(): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return false
        if (isFinishing || isDestroyed) return false
        // 通过 ViewModel 读取画中画偏好，避免直接持有 AppPreferences
        if (!viewModel.isPipEnabled()) return false
        return mVideoView.isPlaying
    }

    /** 进入画中画模式 */
    @TargetApi(Build.VERSION_CODES.O)
    private fun enterPipMode() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val params = PictureInPictureParams.Builder().apply {
            val videoSize = mVideoView.videoSize
            if (videoSize != null && videoSize[0] > 0 && videoSize[1] > 0) {
                setAspectRatio(Rational(videoSize[0], videoSize[1]))
            } else {
                setAspectRatio(Rational(16, 9))
            }
            // 画中画控制按钮：上一首/播放暂停/下一首，点击经 BROADCAST_ACTION 广播分发到本页
            setActions(buildPipActions())
        }.build()
        try {
            enterPictureInPictureMode(params)
        } catch (_: Throwable) {
            // 进入画中画失败忽略
        }
    }

    /** 构造画中画控制按钮（上一首/播放暂停/下一首），播放暂停图标随播放状态切换 */
    @TargetApi(Build.VERSION_CODES.O)
    private fun buildPipActions(): List<RemoteAction> {
        val playing = mVideoView.isPlaying
        return listOf(
            RemoteAction(
                Icon.createWithResource(this, android.R.drawable.ic_media_previous),
                getString(uiR.string.play_control_prev), getString(uiR.string.play_control_prev),
                pipActionPendingIntent(BROADCAST_ACTION_PREV)
            ),
            RemoteAction(
                Icon.createWithResource(this, if (playing) android.R.drawable.ic_media_pause else android.R.drawable.ic_media_play),
                getString(uiR.string.play_control_play_pause), getString(uiR.string.play_control_play_pause),
                pipActionPendingIntent(BROADCAST_ACTION_PLAYPAUSE)
            ),
            RemoteAction(
                Icon.createWithResource(this, android.R.drawable.ic_media_next),
                getString(uiR.string.play_control_next), getString(uiR.string.play_control_next),
                pipActionPendingIntent(BROADCAST_ACTION_NEXT)
            )
        )
    }

    /** 画中画按钮广播 PendingIntent（复用 [BROADCAST_ACTION] 与 pipActionReceiver 分发） */
    private fun pipActionPendingIntent(actionCode: Int): PendingIntent {
        val intent = Intent(BROADCAST_ACTION).apply {
            setPackage(packageName)
            putExtra("action", actionCode)
        }
        val flags = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        return PendingIntent.getBroadcast(this, PIP_REQUEST_CODE_BASE + actionCode, intent, flags)
    }

    /** 播放状态变化时刷新画中画按钮（播放/暂停图标切换），仅画中画模式下生效 */
    @TargetApi(Build.VERSION_CODES.O)
    private fun updatePipActions() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        if (!isInPictureInPictureMode) return
        try {
            setPictureInPictureParams(
                PictureInPictureParams.Builder().apply {
                    val videoSize = mVideoView.videoSize
                    if (videoSize != null && videoSize[0] > 0 && videoSize[1] > 0) {
                        setAspectRatio(Rational(videoSize[0], videoSize[1]))
                    } else {
                        setAspectRatio(Rational(16, 9))
                    }
                    setActions(buildPipActions())
                }.build()
            )
        } catch (_: Throwable) {
            // 更新失败忽略
        }
    }

    /** 注册画中画广播接收 */
    private fun registerPipReceiver() {
        if (pipActionReceiver != null) return
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        pipActionReceiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context?, intent: Intent?) {
                if (intent == null || intent.action != BROADCAST_ACTION) return
                when (intent.getIntExtra("action", -1)) {
                    BROADCAST_ACTION_PREV -> controllerDelegate.onPlayPrevious()
                    BROADCAST_ACTION_PLAYPAUSE -> controllerDelegate.onPlayPause()
                    BROADCAST_ACTION_NEXT -> controllerDelegate.onPlayNext()
                }
            }
        }
        val filter = IntentFilter(BROADCAST_ACTION)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            registerReceiver(pipActionReceiver, filter, Context.RECEIVER_NOT_EXPORTED)
        } else {
            @Suppress("UnspecifiedRegisterReceiverFlag")
            registerReceiver(pipActionReceiver, filter)
        }
    }

    /** 注销画中画广播接收 */
    private fun unregisterPipReceiver() {
        pipActionReceiver?.let {
            runCatching { unregisterReceiver(it) }
        }
        pipActionReceiver = null
    }

    // ------------------------------------------------------------------
    // 纯音频模式与歌词
    // ------------------------------------------------------------------

    /** 纯音频模式切换：隐藏/恢复视频元素（弹幕/字幕），并加载同名歌词 */
    private fun onAudioModeChange(audio: Boolean) {
        audioModeActive = audio
        mController.setAudioMode(audio)
        if (audio) {
            // 纯音频无画面：隐藏弹幕/字幕并临时关闭弹幕开关，避免空画面上的悬浮元素
            danmakuView?.visibility = View.GONE
            subtitleView?.visibility = View.GONE
            danmuController.enterAudioMode()
            updateAudioTitle()
            loadAudioPoster()
            // 爬虫 playerContent 未直接提供歌词时，降级尝试同名 .lrc
            if (viewModel.currentLrc.value.isEmpty()) loadLyric(session.currentPlayUrl)
        } else {
            danmakuView?.visibility = View.VISIBLE
            subtitleView?.visibility = View.VISIBLE
            // 退出音频模式恢复进入前的弹幕开关并补一次加载：进入时已取消加载且视频未重播，
            // onPlaying 不会再触发加载，不补会导致弹幕一直不显示；
            // 同源走已下载内容缓存解析，不产生额外网络请求
            danmuController.exitAudioMode()
        }
    }

    /** 加载当前歌曲海报作为纯音频背景（无图/加载失败时保留黑色兜底） */
    private fun loadAudioPoster() {
        val pic = viewModel.vodInfo.value?.pic
        if (pic.isNullOrBlank()) return
        CoilUtils.load(this, binding.audioPoster, pic, placeholder = 0, error = 0)
    }

    /** 刷新音频模式标题：曲目名主标题 + 专辑/片名副标题 */
    private fun updateAudioTitle() {
        val audioTitle = AudioTitleBuilder.build(
            vodTitle = viewModel.title.value,
            episodeName = viewModel.currentEpisode.value?.name,
            fallback = getString(uiR.string.play_now_playing),
        )
        binding.audioTitle.text = audioTitle.title
        val subtitle = audioTitle.subtitle
        binding.audioSubtitle.text = subtitle.orEmpty()
        binding.audioSubtitle.visibility = if (subtitle != null) View.VISIBLE else View.GONE
    }

    /**
     * 按播放地址加载同名 LRC 歌词（路径扩展名替换为 .lrc），
     * 失败静默（多数源不提供歌词，不打扰播放）。
     */
    private fun loadLyric(url: String) {
        if (url.isBlank()) return
        lyricJob?.cancel()
        lyricJob = LyricLoader.load(lifecycleScope, okHttpHelper, session.currentHeaders, url) { parsed ->
            if (!isFinishing && !isDestroyed) lrcView.setLyric(parsed)
        }
    }

    // ------------------------------------------------------------------
    // 后台播放通知
    // ------------------------------------------------------------------

    /** 启动 PlayService 显示播放通知，保持进程存活 */
    private fun ensurePlayServiceRunning() {
        if (playServiceStarted) {
            updatePlayServiceInfo()
            return
        }
        try {
            com.tvbox.kotlin.core.server.PlayService.start(this, buildVideoInfo())
            playServiceStarted = true
        } catch (_: Throwable) {
            // 启动失败忽略，不影响播放
        }
    }

    /** 更新通知显示的视频信息（如切换剧集后） */
    private fun updatePlayServiceInfo() {
        if (!playServiceStarted) return
        try {
            com.tvbox.kotlin.core.server.PlayService.start(this, buildVideoInfo())
        } catch (_: Throwable) {
            // 通知更新失败忽略
        }
    }

    /** 播放/暂停状态切换时立即同步媒体会话与通知（进度回调每秒才同步，暂停瞬间不等待） */
    private fun syncMediaSessionNow() {
        if (!playServiceStarted) return
        com.tvbox.kotlin.core.server.PlayService.syncPlayback(
            this,
            viewModel.title.value.ifEmpty { "TVBox" },
            viewModel.currentEpisode.value?.name.orEmpty(),
            mVideoView.duration.toLong().coerceAtLeast(0),
            mVideoView.currentPosition.coerceAtLeast(0),
            mVideoView.isPlaying
        )
    }

    /** 停止 PlayService */
    private fun stopPlayService() {
        if (!playServiceStarted) return
        try {
            com.tvbox.kotlin.core.server.PlayService.stop(this)
        } catch (_: Throwable) {
            // 停止失败忽略
        }
        playServiceStarted = false
    }

    /** 构造 PlayService 所需的视频信息字符串 `title&&subtitle` */
    private fun buildVideoInfo(): String {
        val title = viewModel.title.value.ifEmpty { "TVBox" }
        val episode = viewModel.currentEpisode.value?.name ?: ""
        return "$title&&$episode"
    }

    /** 注册通知栏控制广播接收 */
    private fun registerNotificationControlReceiver() {
        if (notificationControlReceiver != null) return
        notificationControlReceiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context?, intent: Intent?) {
                if (intent == null) return
                if (intent.action == com.tvbox.kotlin.core.server.PlayService.ACTION_PAUSE_LOCAL_PLAYBACK) {
                    userPaused = true
                    mVideoView.pause()
                    stopPlayService()
                    return
                }
                if (intent.action != com.tvbox.kotlin.core.server.PlayService.ACTION_PLAY_CONTROL) return
                when (intent.getIntExtra(
                    com.tvbox.kotlin.core.server.PlayService.EXTRA_CONTROL_ACTION, -1
                )) {
                    com.tvbox.kotlin.core.server.PlayService.ACTION_PREV -> controllerDelegate.onPlayPrevious()
                    com.tvbox.kotlin.core.server.PlayService.ACTION_PLAY_PAUSE -> controllerDelegate.onPlayPause()
                    com.tvbox.kotlin.core.server.PlayService.ACTION_NEXT -> controllerDelegate.onPlayNext()
                    // 媒体会话 seek 回调：锁屏/系统媒体中心拖动进度条
                    com.tvbox.kotlin.core.server.PlayService.ACTION_SEEK -> {
                        val pos = intent.getLongExtra(
                            com.tvbox.kotlin.core.server.PlayService.EXTRA_SEEK_POSITION, 0L
                        )
                        if (pos > 0) mVideoView.seekTo(pos)
                    }
                }
            }
        }
        val filter = IntentFilter().apply {
            addAction(com.tvbox.kotlin.core.server.PlayService.ACTION_PLAY_CONTROL)
            addAction(com.tvbox.kotlin.core.server.PlayService.ACTION_PAUSE_LOCAL_PLAYBACK)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            registerReceiver(notificationControlReceiver, filter, Context.RECEIVER_NOT_EXPORTED)
        } else {
            @Suppress("UnspecifiedRegisterReceiverFlag")
            registerReceiver(notificationControlReceiver, filter)
        }
    }

    /** 注销通知栏控制广播接收 */
    private fun unregisterNotificationControlReceiver() {
        notificationControlReceiver?.let {
            runCatching { unregisterReceiver(it) }
        }
        notificationControlReceiver = null
    }

    // ------------------------------------------------------------------
    // 按键事件
    // ------------------------------------------------------------------

    /** 遥控按键优先交给播放控制器处理（唤出/隐藏控制栏、播放暂停、快进快退等） */
    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (mController.dispatchKeyEvent(event)) return true
        return super.dispatchKeyEvent(event)
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent?): Boolean {
        when (keyCode) {
            KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE,
            KeyEvent.KEYCODE_SPACE -> {
                controllerDelegate.onPlayPause()
                return true
            }
            KeyEvent.KEYCODE_MEDIA_NEXT -> {
                controllerDelegate.onPlayNext()
                return true
            }
            KeyEvent.KEYCODE_MEDIA_PREVIOUS -> {
                controllerDelegate.onPlayPrevious()
                return true
            }
        }
        return super.onKeyDown(keyCode, event)
    }

    // ------------------------------------------------------------------
    // 选集弹窗
    // ------------------------------------------------------------------

    /** 显示选集弹窗，选择剧集后切换并播放；无剧集返回 false */
    private fun showEpisodeDialog(): Boolean {
        val info = viewModel.vodInfo.value
        if (info == null || info.isSeriesEmpty()) {
            PolarisToast.makeText(this, getString(uiR.string.play_no_episodes), Toast.LENGTH_SHORT).show()
            return false
        }
        val currentFlag = info.playFlag ?: ""
        val currentIdx = info.playEpisodeIndex
        // 直接使用播放数据：面板的正倒序、选集必须与详情页及续播共用同一份剧集顺序
        PlayEpisodeDialog(this, info, currentFlag, currentIdx)
            .setThemeColor(getThemeColor())
            .onEpisodeSelected { flag, episodeIndex ->
                if (isDriveMode) {
                    switchDriveEpisode(flag, episodeIndex)
                } else {
                    // 先保存当前集进度（此刻集索引仍是旧集，进度键对应正确）
                    saveCurrentProgress()
                    val url = viewModel.selectEpisodeInFlag(flag, episodeIndex)
                    if (!url.isNullOrEmpty()) {
                        // 换集恢复目标集真实进度（进度键随实际播放集，各集独立）
                        session.loadAndPlay(url)
                    } else {
                        PolarisToast.makeText(this, getString(uiR.string.play_err_no_video_addr), Toast.LENGTH_SHORT).show()
                    }
                }
            }
            .onReverse {
                viewModel.reverseSeries()
            }
            .show()
        return true
    }

    // ------------------------------------------------------------------
    // 网盘临时播放（切集按需解析、字幕自动匹配）
    // ------------------------------------------------------------------

    /** 按播放方向切换网盘剧集：边界返回 false 交给默认逻辑提示 */
    private fun switchDriveByStep(forward: Boolean): Boolean {
        if (!isDriveMode) return false
        val info = viewModel.vodInfo.value ?: return false
        val flag = info.playFlag ?: return false
        val seriesList = info.seriesMap?.get(flag) ?: return false
        val direction = if (forward) 1 else -1
        val delta = if (info.reverseSort) -direction else direction
        val target = info.playEpisodeIndex + delta
        if (target !in seriesList.indices) return false
        switchDriveEpisode(flag, target)
        return true
    }

    /** 网盘切集：先解析目标集有效直链，成功后再更新索引，失败时保持当前集继续播放 */
    private fun switchDriveEpisode(flag: String, episodeIndex: Int) {
        val info = viewModel.vodInfo.value ?: return
        val seriesList = info.seriesMap?.get(flag) ?: return
        if (episodeIndex !in seriesList.indices) return
        val fileName = seriesList[episodeIndex].url ?: return
        val file = driveSession?.episodes?.firstOrNull { it.name == fileName } ?: return
        launchDriveEpisode(file) { url ->
            viewModel.selectEpisodeInFlag(flag, episodeIndex)
            resetDriveSubtitleForSwitch()
            session.startPlayUrl(url, viewModel.getPlayerCfgHeaders())
            scheduleDriveSubtitleAutoMatch()
        }
    }

    /** 网盘重试/重播/切换内核：重新解析当前集直链后装配播放 */
    private fun replayCurrentDriveEpisode() {
        val info = viewModel.vodInfo.value ?: return
        val flag = info.playFlag ?: return
        val fileName = info.getVodSeries(flag, info.playEpisodeIndex)?.url ?: return
        val file = driveSession?.episodes?.firstOrNull { it.name == fileName } ?: return
        launchDriveEpisode(file) { url ->
            session.startPlayUrl(url, viewModel.getPlayerCfgHeaders())
            scheduleDriveSubtitleAutoMatch()
        }
    }

    /** 解析直链成功后回调播放；解析失败提示并保留当前状态，取消旧任务时不误报 */
    private fun launchDriveEpisode(file: DrivePlayFile, onResolved: (String) -> Unit) {
        val sessionData = driveSession ?: return
        driveEpisodeJob?.cancel()
        driveEpisodeJob = lifecycleScope.launch {
            val url = resolveDriveFileUrl(sessionData, file)
            if (isFinishing || isDestroyed) return@launch
            if (url.isNullOrEmpty()) {
                PolarisToast.makeText(
                    this@PlayActivity,
                    getString(uiR.string.toast_file_addr_failed),
                    Toast.LENGTH_SHORT,
                ).show()
                return@launch
            }
            onResolved(url)
        }
    }

    /** 解析网盘文件当前有效直链：WebDAV/本地取列表地址，Alist 按路径换取 */
    private suspend fun resolveDriveFileUrl(sessionData: DrivePlaySession, file: DrivePlayFile): String? =
        withContext(Dispatchers.IO) {
            val root = sessionData.createDriveNode()
            val node = sessionData.createFileNode(file, root)
            try {
                driveBrowser.resolveFileUrl(root, node)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Throwable) {
                null
            }
        }

    /** 网盘投屏前按当前集文件标识重新解析最新直链，避免 Alist 临时链接过期 */
    private suspend fun resolveCurrentDriveForCast(): String? {
        val sessionData = driveSession ?: return null
        val info = viewModel.vodInfo.value ?: return null
        val flag = info.playFlag ?: return null
        val fileName = info.getVodSeries(flag, info.playEpisodeIndex)?.url ?: return null
        val file = sessionData.episodes.firstOrNull { it.name == fileName } ?: return null
        return resolveDriveFileUrl(sessionData, file)
    }

    /** 换集时清空上一集字幕并取消未完成的匹配任务 */
    private fun resetDriveSubtitleForSwitch() {
        driveSubtitleJob?.cancel()
        viewModel.setSubtitle("")
        subtitleController.clearSubtitleForSwitch()
    }

    /** 当前集开始播放后自动匹配同目录字幕，失败静默不影响视频 */
    private fun scheduleDriveSubtitleAutoMatch() {
        val sessionData = driveSession ?: return
        if (sessionData.subtitles.isEmpty()) return
        val info = viewModel.vodInfo.value ?: return
        val flag = info.playFlag ?: return
        val currentFileName = info.getVodSeries(flag, info.playEpisodeIndex)?.url ?: return
        val subtitle = DriveSubtitleMatcher.match(currentFileName, sessionData.subtitles) ?: return
        driveSubtitleJob?.cancel()
        driveSubtitleJob = lifecycleScope.launch {
            val path = loadDriveSubtitle(sessionData, subtitle) ?: return@launch
            if (isFinishing || isDestroyed) return@launch
            val liveInfo = viewModel.vodInfo.value ?: return@launch
            val liveName = liveInfo.getVodSeries(liveInfo.playFlag ?: return@launch, liveInfo.playEpisodeIndex)?.url
            if (liveName != currentFileName) return@launch
            subtitleController.setSubtitle(path, silent = true)
            viewModel.setSubtitle(path)
        }
    }

    /** 准备字幕路径：Alist 先换取直链，远程文件带认证头下载到临时目录，本地文件直接加载 */
    private suspend fun loadDriveSubtitle(sessionData: DrivePlaySession, subtitle: DrivePlayFile): String? {
        val url = resolveDriveFileUrl(sessionData, subtitle) ?: return null
        if (!url.startsWith("http://", ignoreCase = true) && !url.startsWith("https://", ignoreCase = true)) {
            return url
        }
        return withContext(Dispatchers.IO) {
            var connection: HttpURLConnection? = null
            try {
                val dir = driveSubtitleDir
                if (!dir.exists()) dir.mkdirs()
                dir.listFiles()?.forEach { it.delete() }
                val ext = subtitle.name.substringAfterLast('.', "srt").lowercase()
                val out = File(dir, "sub_${subtitle.name.hashCode()}.$ext")
                val conn = (URL(url).openConnection() as HttpURLConnection).apply {
                    connectTimeout = 15_000
                    readTimeout = 15_000
                    instanceFollowRedirects = true
                    setRequestProperty("User-Agent", AppConstants.UA_DEFAULT)
                    viewModel.getPlayerCfgHeaders()?.forEach { (key, value) ->
                        if (!key.equals("TVBox-Iso", ignoreCase = true)) {
                            setRequestProperty(key, value)
                        }
                    }
                }
                connection = conn
                if (conn.responseCode !in 200..299) return@withContext null
                conn.inputStream.use { input ->
                    out.outputStream().use { output -> input.copyTo(output) }
                }
                if (out.exists() && out.length() > 0) out.absolutePath else null
            } catch (e: CancellationException) {
                throw e
            } catch (_: Throwable) {
                null
            } finally {
                runCatching { connection?.disconnect() }
            }
        }
    }

    /** 读取当前主题色 */
    private fun getThemeColor(): Int {
        val ta = obtainStyledAttributes(intArrayOf(android.R.attr.colorAccent))
        return try {
            ta.getColor(0, 0xFFFFFFFF.toInt())
        } finally {
            ta.recycle()
        }
    }
}
