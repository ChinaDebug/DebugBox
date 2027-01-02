@file:OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)

package com.tvbox.kotlin.feature.play.ui

import android.app.Activity
import android.content.BroadcastReceiver
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ActivityInfo
import android.graphics.Typeface
import android.media.AudioManager
import android.os.BatteryManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.AttributeSet
import android.util.TypedValue
import android.view.Gravity
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitLongPressOrCancellation
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.platform.LocalViewConfiguration
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.tvbox.kotlin.core.common.AppConstants
import com.tvbox.kotlin.core.common.bean.ParseBean
import com.tvbox.kotlin.core.common.util.AppPreferences
import com.tvbox.kotlin.core.common.util.SubtitleHelper
import com.tvbox.kotlin.core.design.component.polarisMarquee
import com.tvbox.kotlin.core.design.focus.polarisFocus
import com.tvbox.kotlin.core.design.scaffold.legacyStatusBarHeightPx
import com.tvbox.kotlin.core.design.theme.AppTextScale
import com.tvbox.kotlin.core.design.theme.PolarisAccent
import com.tvbox.kotlin.core.design.theme.PolarisTheme
import com.tvbox.kotlin.core.design.window.ProvideWindowSize
import com.tvbox.kotlin.core.player.PlayerConstants
import com.tvbox.kotlin.core.player.subtitle.widget.SimpleSubtitleView
import com.tvbox.kotlin.core.ui.dialog.compose.polarisVs
import com.tvbox.kotlin.core.ui.util.PolarisMetrics
import com.tvbox.kotlin.core.ui.R as CoreUiR
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

/** 控制栏按钮聚焦时的主题色背景，未聚焦保持透明 */
@Composable
private fun focusedControlBg(): Color = MaterialTheme.colorScheme.primary.copy(alpha = 0.40f)

/**
 * 播放控制视图（Compose 版）。
 *
 * 保留原有 [VodControlListener] 公开 API 与类名/构造签名，内部 UI 全部由 Compose 渲染：
 * 顶部标题与屏显、加载/缓冲顶栏、暂停条、快进快退浮层、底部控制栏、解析栏、
 * 片头片尾跳过与横竖屏切换按钮均由 [PlayerControlContent] 组合实现。
 * 手势（单击/双击/拖动/长按）与遥控按键仍由本类统一处理，按钮点击全部回调宿主。
 */
class PlayerVodControlView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : FrameLayout(context, attrs, defStyleAttr) {

    companion object {
        private const val MSG_REFRESH_TIME = 1000
        private const val TIME_REFRESH_INTERVAL = 1000L

        /** 网速平滑保持时长（毫秒）：下载分片间隙的短瞬保持上次速率，避免闪动归 0（保持实时性） */
        private const val NET_SPEED_HOLD_MS = 1000L

        /** 卡顿缓冲检测阈值（毫秒）：播放中进度停滞超过该时长且存在下载速率时判定缓冲 */
        private const val STALL_DETECT_MS = 1000L

        /** 缓冲已满阈值（百分比）：低于该值视为缓冲数据不足，可判定真实缓冲 */
        private const val BUFFER_FULL_THRESHOLD = 100

        /** 控制栏显示消息 */
        private const val MSG_SHOW_MENU = 1002
        /** 控制栏隐藏消息 */
        private const val MSG_HIDE_MENU = 1003

        /** 手势调音量的系统 IPC 提交间隔（毫秒）：限频避免频繁 setStreamVolume 掉帧 */
        private const val VOLUME_COMMIT_INTERVAL = 80L
        /** 控制栏无操作自动隐藏时长（毫秒） */
        private const val CONTROL_BAR_SHOW_DURATION = 8000L
        /** 锁屏按钮自动隐藏时长（毫秒） */
        private const val LOCK_BTN_SHOW_DURATION = 3000L
        /** 遥控左右键快进/快退步长（毫秒） */
        private const val SEEK_STEP = 10_000L
        /** 方向键长按快进：首按基础跳转（毫秒） */
        private const val SLIDE_BASE_STEP = 10_000L
        /**
         * 方向键长按快进：按住期间起始推进速度（毫秒/秒）。
         * 松手时长按总跨度为 基础步进 + 按住秒数 × 当时速度，约为 10s + 40t + 80t²：
         * 0.5 秒≈50 秒、1 秒≈2 分、2 秒≈7 分、3 秒≈14 分、5 秒≈37 分、6.5 秒≈1 小时。
         */
        private const val SLIDE_SPEED_PER_SEC = 40_000L
        /** 方向键长按快进：推进速度加速率（毫秒/秒/秒），按住越久推进越快 */
        private const val SLIDE_SPEED_ACCEL_PER_SEC_SQ = 80_000L
        /** 方向键长按快进：推进定时器间隔（毫秒），长按期间按该周期刷新跳转进度 */
        private const val SLIDE_TICK_INTERVAL = 100L
        /** 方向键松手后延迟提交（毫秒）：连续 DOWN/UP 序列视为同一次长按 */
        private const val SLIDE_COMMIT_DELAY = 150L
        /** 片头/片尾跳过时间上限（秒），超过回绕为 0（600 = 10 分钟） */
        private const val MAX_SKIP_SECONDS = 600

        /** 横屏手势模式：尚未判定方向 */
        private const val GESTURE_NONE = 0
        private const val GESTURE_SEEK = 1
        private const val GESTURE_BRIGHTNESS = 2
        private const val GESTURE_VOLUME = 3
        private const val GESTURE_IGNORE = 4
        /** 横屏左右区域宽度占比：左 1/4 内上下滑动调亮度、右 1/4 内调音量，中间 1/2 垂直滑动不响应 */
        private const val GESTURE_SIDE_RATIO = 0.25f
        /** 水平滑动进度范围（毫秒） */
        private const val SEEK_GESTURE_RANGE = 120_000L
        /** 屏幕边沿忽略手势的宽度（dp），避免顶部下拉通知栏/底部导航手势区误触亮度音量 */
        private const val GESTURE_EDGE_DP = 40

        /** 滑动浮层：无 */
        private const val SLIDE_NONE = 0
        private const val SLIDE_VOLUME = 1
        private const val SLIDE_BRIGHTNESS = 2

        /** 控制栏焦点目标 */
        private const val FOCUS_PLAY_PAUSE = 0
        private const val FOCUS_SKIP_START = 1
        private const val FOCUS_SKIP_END = 2
    }

    /** 控制事件回调，由宿主 Activity/Fragment 实现 */
    interface VodControlListener {
        fun onPlayPause()
        fun onSeekTo(position: Long)
        fun onPlayNext()
        fun onPlayPrevious()
        fun onSpeedClick()
        fun onScreenLongPressSpeed(): Boolean
        fun onScreenLongPressSpeedRelease()
        fun onPlayerClick()
        fun onSubtitleClick()
        fun onDanmuClick()
        fun onSettingsClick()
        fun onAudioClick()
        fun onVideoClick()
        fun onCastClick()
        fun onOrientationClick()
        fun onRetryClick()
        /** 打开选集面板，返回 false 表示当前无剧集可展示 */
        fun onSelectEpisode(): Boolean
        fun onParseChanged(parse: ParseBean)
        fun onBackPressed(): Boolean
        fun onPrepared()
        fun onPlaying()
        fun onError(message: String)
        fun onCompletion()
    }

    private var listener: VodControlListener? = null

    /** 控制栏显示时的信息刷新回调（宿主用于补刷分辨率等尺寸信息） */
    var onInfoRefresh: (() -> Unit)? = null

    /** 字幕视图：由 Compose 字幕层承载，宿主直接操作同一实例 */
    var subtitleView: SimpleSubtitleView? = null
        private set

    // ------------------------------------------------------------------
    // Compose 状态
    // ------------------------------------------------------------------

    private var barsVisible by mutableStateOf(false)
    private var lockedUi by mutableStateOf(false)
    private var lockBtnVisible by mutableStateOf(false)

    private var titleText by mutableStateOf("")
    private var resolutionText by mutableStateOf<String?>(null)
    private var sysTimeText by mutableStateOf("")
    private var netSpeedValue by mutableStateOf("")
    private var netSpeedUnit by mutableStateOf("KB/s")
    private var seekTimeText by mutableStateOf("00:00 | 00:00")

    private var playStateUi by mutableIntStateOf(PlayerConstants.STATE_IDLE)
    private var pauseBarVisible by mutableStateOf(false)
    private var seekOverlayVisible by mutableStateOf(false)
    private var seekOverlayForward by mutableStateOf(true)
    private var seekOverlayText by mutableStateOf("")
    private var pauseProgressText by mutableStateOf("")
    private var pausePercent by mutableIntStateOf(0)

    private var slideType by mutableIntStateOf(SLIDE_NONE)
    private var slideText by mutableStateOf("")
    private var slidePercent by mutableIntStateOf(0)
    private var longPressTipVisible by mutableStateOf(false)

    private var positionUi by mutableStateOf(0L)
    private var durationUi by mutableStateOf(0L)
    private var bufferedUi by mutableIntStateOf(0)
    private var seekPreviewMs by mutableStateOf(-1L)

    private var speedText by mutableStateOf("x1.00")
    private var playerTextState by mutableStateOf("")

    private var screenNetSpeed by mutableStateOf(false)
    private var screenSeekTime by mutableStateOf(false)
    private var screenSysTime by mutableStateOf(false)
    private var screenBattery by mutableStateOf(false)

    private var previewModeState by mutableStateOf(false)
    private var castModeUi by mutableStateOf(false)
    private var audioModeUi by mutableStateOf(false)
    private var portraitBottomUi by mutableStateOf(false)
    private var portraitVideoUi by mutableStateOf(false)
    private var orientationBtnVisible by mutableStateOf(false)
    private var orientationToPortrait by mutableStateOf(false)

    private var parseVisible by mutableStateOf(false)
    private var parseListState by mutableStateOf<List<ParseBean>>(emptyList())

    private var skipStartUi by mutableIntStateOf(0)
    private var skipEndUi by mutableIntStateOf(0)
    private var skipStepUi by mutableIntStateOf(5)

    private var batteryLevel by mutableIntStateOf(100)
    private var batteryCharging by mutableStateOf(false)

    private var focusTarget by mutableIntStateOf(FOCUS_PLAY_PAUSE)
    private var focusNonce by mutableIntStateOf(0)
    private var episodePanelRequest by mutableIntStateOf(0)
    private var focusedSkip by mutableIntStateOf(0)

    private var stalling by mutableStateOf(false)

    /** 屏显层实测高度（像素）：控制层迷你顶栏据此避让，保持屏显在上的原有顺序 */
    private var screenDisplayHeightPx by mutableIntStateOf(0)

    private val playPauseFocus = FocusRequester()
    private val skipStartFocus = FocusRequester()
    private val skipEndFocus = FocusRequester()
    private val speedFocus = FocusRequester()

    private val composeView: ComposeView

    /**
     * 屏显独立渲染层：由宿主交给播放器插入到弹幕之下。
     *
     * 屏显属于画面信息，主流播放器的弹幕会覆盖屏显；而片名/分辨率/迷你暂停条
     * 必须保持可读，因此屏显不能与控制层共用同一层。
     */
    val screenDisplayView: View

    // ------------------------------------------------------------------
    // 非 Compose 状态
    // ------------------------------------------------------------------

    /** 上次非 0 网速（KB/s）与时间戳：用于平滑下载暂停的短瞬归 0 */
    private var lastNetSpeedKb = 0L
    private var lastNetSpeedTime = 0L

    /** 片头片尾步长（秒），点击循环 5→30，长按重置 5，持久化 PLAY_TIME_STEP */
    private var skipStepSec = 5

    /** 音轨是否多于 1 条（控制音轨按钮显隐，竖屏/投屏时始终隐藏） */
    private var audioTrackVisible = false
    /** 视轨是否多于 1 条（控制视轨按钮显隐，竖屏/投屏时始终隐藏） */
    private var videoTrackVisible = false

    /** 投屏接收模式标记：横屏恢复按钮时不覆盖 setCastMode 的隐藏 */
    private var isCastMode = false

    /** 当前视频是否为竖屏画面（宽<高），决定横竖屏按钮显隐与上下滑动换集 */
    private var isPortraitVideo = false

    /** 是否强制显示横竖屏切换按钮（详情页全屏等宿主场景） */
    private var orientationBtnForced = false

    /** 竖屏换集累计滑动距离（像素） */
    private var episodeSlideDistance = 0f
    /** 本次滑动是否已换集，避免阈值内重复触发 */
    private var episodeChanged = false

    /** 横屏手势是否有效（播放态、非锁屏、非屏幕边沿按下） */
    private var gestureActive = false
    /** 本次触摸判定的手势模式 */
    private var gestureMode = GESTURE_NONE
    /** 手势按下位置（判定左右区域与位移基准） */
    private var gestureStartX = 0f
    private var gestureStartY = 0f
    /** 手势累计位移，用于判定方向 */
    private var gestureTotalX = 0f
    private var gestureTotalY = 0f
    /** 按下时的音量基准 */
    private var gestureVolumeBase = 0
    /** 按下时的亮度基准 */
    private var gestureBrightnessBase = 0.5f
    /** 手势期间最近一次计算的音量档位：松手时补提交 */
    private var lastVolumeTarget = -1
    /** 最近一次提交系统音量的时间戳（毫秒） */
    private var lastVolumeCommitTime = 0L
    /** 水平滑动 seek 的目标位置（毫秒），-1 表示未在滑动 */
    private var seekPosition = -1L

    /** 遥控方向键长按快进/快退状态 */
    private var simSlideStart = false
    private var simSeekPosition = 0L
    private var simSlideOffset = 0L
    private var simSlideStartTime = 0L
    private var simSlideLastTickAt = 0L
    private var slideDir = 1

    /** 画面右侧长按倍速是否已激活 */
    private var screenLongPressActive = false

    /** 返回键唤出控制栏时的键来源标记：UP 唤出后聚焦片头按钮 */
    private var isKeyUp = false

    // SeekBar 用户拖拽标记，避免播放进度回调覆盖用户操作
    private var isUserSeeking = false

    // 片头片尾跳过配置（秒）
    private var skipStartSec = 0
    private var skipEndSec = 0
    private var skipStartApplied = false
    private var skipEndApplied = false
    /** 本次装配恢复的起始进度（毫秒） */
    private var restoredStartPosition = 0L
    /** 片头片尾记忆键（源key|影片id） */
    private var skipTimeKey = ""

    private var curPlayState = PlayerConstants.STATE_IDLE
    private var currentPosition = 0L
    private var duration = 0L

    /** 卡顿缓冲检测 */
    private var stallPos = -1L
    private var stallTime = 0L
    /** 最近一次缓冲进度百分比（-1 表示未知） */
    private var lastBufferedPercent = -1

    /** 电量广播接收 */
    private var batteryReceiver: BroadcastReceiver? = null

    // 时间刷新 Handler
    private val timeHandler: Handler = Handler(Looper.getMainLooper()) { msg ->
        if (msg.what == MSG_REFRESH_TIME) {
            refreshSystemTime()
            timeHandler.sendEmptyMessageDelayed(MSG_REFRESH_TIME, TIME_REFRESH_INTERVAL)
            true
        } else {
            false
        }
    }

    // 控制栏显隐 Handler，消息排队避免连续操作时动画互相打断
    private val controlHandler = Handler(Looper.getMainLooper()) { msg ->
        when (msg.what) {
            MSG_SHOW_MENU -> showTopBottom(true)
            MSG_HIDE_MENU -> showTopBottom(false)
        }
        false
    }

    /** 控制栏自动隐藏任务 */
    private val hideBottomRunnable = Runnable { hideBottom() }

    /** 锁屏按钮自动隐藏任务 */
    private val lockRunnable = Runnable { lockBtnVisible = false }

    /** 方向键长按推进定时任务 */
    private val slideTickRunnable = object : Runnable {
        override fun run() {
            if (!simSlideStart) return
            updateSlideUi()
            controlHandler.postDelayed(this, SLIDE_TICK_INTERVAL)
        }
    }

    /** 松手后延迟提交，兼容长按由连续 DOWN/UP 对构成的遥控器 */
    private val slideCommitRunnable = Runnable { commitSlide() }

    /** 进度浮层自动隐藏任务 */
    private val hideSeekRunnable = Runnable { hideSeekProgress() }

    /** 音量/亮度滑动浮层自动隐藏任务 */
    private val hideSlideRunnable = Runnable { hideSlideInfo() }

    init {
        val accent = resolveAccentColor()

        // 字幕视图先创建，宿主构造后即可直接读取
        subtitleView = SimpleSubtitleView(context).also { configureSubtitleView(it) }

        composeView = ComposeView(context)
        addView(composeView, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        composeView.setViewCompositionStrategy(
            ViewCompositionStrategy.DisposeOnDetachedFromWindowOrReleasedFromPool
        )
        // 控制层是嵌套在播放器内的 ComposeView，必须让内部 Compose 宿主获得 Android 焦点，
        // 否则遥控方向键/确认键只会落到宿主 View，无法进入 Compose 焦点系统。
        composeView.isFocusable = true
        composeView.isFocusableInTouchMode = true
        composeView.descendantFocusability = ViewGroup.FOCUS_AFTER_DESCENDANTS
        composeView.post { requestComposeHostFocus() }
        composeView.setContent {
            // 控制层与其他页面的 Compose 界面使用同一设计基准（横屏 1280dp / 竖屏 420dp），
            // 固定 dp/sp（字号、内边距、聚焦描边）随之等比缩放；vs_xx 由 polarisVs 单独折算
            ProvideWindowSize {
                PolarisTheme(accent = accent) {
                    PlayerControlContent()
                }
            }
        }

        // 屏显层与控制层分离：两者由播放器分配到不同层级，弹幕只能盖住屏显
        val screenDisplayCompose = ComposeView(context).apply {
            setViewCompositionStrategy(
                ViewCompositionStrategy.DisposeOnDetachedFromWindowOrReleasedFromPool
            )
            setContent {
                ProvideWindowSize {
                    PolarisTheme(accent = accent) {
                        ScreenDisplayLayer()
                    }
                }
            }
        }
        screenDisplayView = ScreenDisplayHost(context).apply {
            addView(
                screenDisplayCompose,
                LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT)
            )
            addOnLayoutChangeListener { view, _, _, _, _, _, _, _, _ ->
                if (view.height != screenDisplayHeightPx) screenDisplayHeightPx = view.height
            }
        }

        // 初始化片头片尾步长（默认 5s，范围 5~30）
        skipStepSec = AppPreferences.getShared(context)
            .getInt(AppConstants.PLAY_TIME_STEP, 5).coerceIn(5, 30)
        skipStepUi = skipStepSec
        updateSkipViews()
        updateBottomButtonsForOrientation()
    }

    private fun configureSubtitleView(view: SimpleSubtitleView) {
        view.gravity = Gravity.CENTER
        view.setTextColor(SubtitleHelper.getTextColor())
        view.setBackGroundTextColor(SubtitleHelper.getStrokeColor())
        view.setShadowLayer(0f, 0f, 0f, 0)
        view.typeface = if (SubtitleHelper.getTextBold() == Typeface.BOLD) {
            Typeface.DEFAULT_BOLD
        } else {
            Typeface.DEFAULT
        }
        view.setTextSize(SubtitleHelper.getTextSize(context).toFloat())
        val h = PolarisMetrics.px(resources, CoreUiR.dimen.vs_20)
        val v = PolarisMetrics.px(resources, CoreUiR.dimen.vs_15)
        view.setPadding(h, v, h, v)
    }

    // ------------------------------------------------------------------
    // 对外 API（签名保持稳定）
    // ------------------------------------------------------------------

    /** 设置预览模式，隐藏迷你顶栏（详情页小窗预览播放器使用，保持画面干净） */
    fun setPreviewMode(enabled: Boolean) {
        previewModeState = enabled
    }

    /** 设置回调监听 */
    fun setListener(l: VodControlListener) {
        listener = l
    }

    /** 清空回调监听，宿主销毁时调用 */
    fun clearListener() {
        listener = null
    }

    /** 控制栏当前是否可见 */
    fun isBottomBarVisible(): Boolean = barsVisible

    /** 显示控制栏并启动 8 秒自动隐藏 */
    fun showBottom() {
        if (lockedUi) return
        // 触摸/菜单唤出时聚焦暂停按钮；UP 键唤出由 dispatchKeyEvent 提前置位 isKeyUp
        if (!isKeyUp) focusTarget = FOCUS_PLAY_PAUSE
        controlHandler.removeMessages(MSG_HIDE_MENU)
        controlHandler.sendEmptyMessage(MSG_SHOW_MENU)
        restartAutoHide()
        showLockView()
    }

    /** 隐藏控制栏并取消自动隐藏计时 */
    fun hideBottom() {
        controlHandler.removeMessages(MSG_SHOW_MENU)
        controlHandler.sendEmptyMessage(MSG_HIDE_MENU)
        controlHandler.removeCallbacks(hideBottomRunnable)
        controlHandler.removeCallbacks(lockRunnable)
        lockBtnVisible = false
    }

    /** 暂停控制栏自动隐藏（弹出 PopupWindow 菜单期间调用） */
    fun pauseAutoHide() {
        controlHandler.removeCallbacks(hideBottomRunnable)
    }

    /** 恢复控制栏自动隐藏（菜单关闭时调用，重启 8 秒倒计时） */
    fun resumeAutoHide() {
        controlHandler.postDelayed(hideBottomRunnable, CONTROL_BAR_SHOW_DURATION)
    }

    /** 设置播放状态，由宿主转发 MyVideoView 的播放状态 */
    fun setPlayState(playState: Int) {
        curPlayState = playState
        playStateUi = playState
        hidePauseBarOnRestart(playState)
        when (playState) {
            PlayerConstants.STATE_PAUSED -> {
                resetStall()
                showPauseBarInternal()
            }
            PlayerConstants.STATE_PLAYING, PlayerConstants.STATE_PLAYBACK_COMPLETED -> {
                resetStall()
                pauseBarVisible = false
            }
            else -> Unit
        }
    }

    /** 主动显示右上角暂停条（暂停后由宿主调用） */
    fun showPauseBar() {
        showPauseBarInternal()
    }

    /** 播放状态变化回调，由宿主转发 MyVideoView 的播放状态 */
    fun onPlayStateChanged(playState: Int) {
        curPlayState = playState
        playStateUi = playState
        hidePauseBarOnRestart(playState)
        when (playState) {
            PlayerConstants.STATE_IDLE -> {
                skipStartApplied = false
                skipEndApplied = false
            }
            PlayerConstants.STATE_PLAYING -> {
                pauseBarVisible = false
                // 片头自动跳过（每集仅首次进入播放状态时生效）
                if (skipStartSec > 0 && !skipStartApplied) {
                    skipStartApplied = true
                    val skipStartMs = skipStartSec * 1000L
                    if (restoredStartPosition <= 0 || restoredStartPosition < skipStartMs) {
                        listener?.onSeekTo(skipStartMs)
                    }
                }
                restoredStartPosition = 0
                listener?.onPlaying()
            }
            PlayerConstants.STATE_PAUSED -> {
                showPauseBarInternal()
            }
            PlayerConstants.STATE_PREPARED -> {
                listener?.onPrepared()
            }
            PlayerConstants.STATE_ERROR -> {
                listener?.onError(context.getString(CoreUiR.string.play_err_video_error))
            }
            PlayerConstants.STATE_PLAYBACK_COMPLETED -> {
                pauseBarVisible = false
                listener?.onCompletion()
            }
            else -> Unit
        }
    }

    /** 更新播放进度，由宿主转发 MyVideoView 的进度回调 */
    fun setProgress(duration: Int, position: Int) {
        this.duration = duration.toLong()
        this.currentPosition = position.toLong()
        durationUi = this.duration
        positionUi = this.currentPosition
        detectStall(position)
        // 片尾自动跳过：接近片尾点时触发下一集（每集仅一次）
        if (skipEndSec > 0 && !skipEndApplied && duration > 0 && position > 0 &&
            position + skipEndSec * 1000 >= duration
        ) {
            skipEndApplied = true
            listener?.onPlayNext()
        }
        if (!isUserSeeking) {
            seekPreviewMs = -1L
            // 影片结束时间：播放中显示"结束于 HH:mm:ss"，暂停时附加剩余时长
            val remainingMs = (duration - position).toLong()
            val endTime = SimpleDateFormat("HH:mm:ss", Locale.getDefault())
                .format(Date(System.currentTimeMillis() + remainingMs))
            seekTimeText = stringForTime(position.toLong()) + " / " + stringForTime(duration.toLong())
            pauseProgressText = stringForTime(position.toLong()) + " / " + stringForTime(duration.toLong())
            val percent = if (duration > 0) position * 100 / duration else 0
            // 长按快进期间进度条跟随预览位置，避免被真实播放进度回写造成跳变
            if (!simSlideStart) pausePercent = percent
            // 兜底：暂停状态确保右上角暂停条显示
            if (curPlayState == PlayerConstants.STATE_PAUSED && !seekOverlayVisible) {
                showPauseBarInternal()
            }
        }
    }

    /** 更新缓冲进度（百分比 0-100） */
    fun setBufferedProgress(percent: Int) {
        lastBufferedPercent = percent
        bufferedUi = if (percent in 1..100) percent else 0
    }

    /** 设置标题（片名 : 集名） */
    fun setTitle(title: String?) {
        titleText = title ?: ""
    }

    /** 设置分辨率文本 */
    fun setResolution(text: String?) {
        resolutionText = text?.takeIf { it.isNotBlank() }
    }

    /** 应用屏显配置：控制右上角容器各子项显隐 */
    fun applyScreenDisplay(
        showNetSpeed: Boolean,
        showSeekTime: Boolean,
        showSysTime: Boolean,
        showBattery: Boolean
    ) {
        screenNetSpeed = showNetSpeed
        screenSeekTime = showSeekTime
        screenSysTime = showSysTime
        screenBattery = showBattery
    }

    /** 视频尺寸变化后更新横竖屏切换按钮 */
    fun updateOrientationButton(videoWidth: Int, videoHeight: Int) {
        isPortraitVideo = videoWidth > 0 && videoHeight > 0 && videoWidth < videoHeight
        portraitVideoUi = isPortraitVideo
        orientationBtnVisible = orientationBtnForced || isPortraitVideo
    }

    /** 强制显示横竖屏切换按钮（详情页全屏等宿主需要手动切换方向的场景） */
    fun setOrientationButtonForced(force: Boolean) {
        orientationBtnForced = force
        orientationBtnVisible = force || isPortraitVideo
    }

    /** 横竖屏方向切换后更新按钮图标 */
    fun updateOrientationIcon(toPortrait: Boolean) {
        orientationToPortrait = toPortrait
    }

    /** 根据当前横竖屏方向更新底部控制栏按钮显隐 */
    fun updateBottomButtonsForOrientation() {
        updateBottomButtonsForOrientation(isPortraitMode())
    }

    /** 根据横竖屏方向更新底部控制栏按钮显隐 */
    fun updateBottomButtonsForOrientation(portrait: Boolean) {
        portraitBottomUi = portrait
    }

    /** 设置倍速显示 */
    fun setSpeedText(speed: Float) {
        speedText = String.format(Locale.getDefault(), "x%.2f", speed)
    }

    /** 设置解码器角标 */
    fun setPlayerText(text: String) {
        playerTextState = text
    }

    /** 音轨是否多于 1 条 */
    fun isAudioTrackAvailable(): Boolean = audioTrackVisible

    /** 视轨是否多于 1 条 */
    fun isVideoTrackAvailable(): Boolean = videoTrackVisible

    /** 当前视频是否为竖屏画面 */
    fun isPortraitVideoAvailable(): Boolean = isPortraitVideo

    /** 投屏接收模式 */
    fun setCastMode(castMode: Boolean) {
        isCastMode = castMode
        castModeUi = castMode
    }

    /** 音频模式：底部控制栏精简为上一集/播放暂停/下一集/选集/重播 */
    fun setAudioMode(audio: Boolean) {
        audioModeUi = audio
    }

    /** 设置音轨数量是否大于 1 */
    fun setAudioTrackVisible(show: Boolean) {
        audioTrackVisible = show
    }

    /** 设置视轨数量是否大于 1 */
    fun setVideoTrackVisible(show: Boolean) {
        videoTrackVisible = show
    }

    /** 重置本集片头/片尾跳过标记 */
    fun resetSkipApplied() {
        skipStartApplied = false
        skipEndApplied = false
    }

    /** 通知本次装配的起始位置（断点续播恢复的进度，毫秒） */
    fun setStartPosition(positionMs: Long) {
        restoredStartPosition = positionMs
    }

    /**
     * 绑定当前影片的片头片尾记忆键并恢复已保存的跳过时间。
     * 独立存储优先（跨集共享，重置为 0 也会落盘覆盖）；该影片从未手动设置时
     * 才回退使用源解析配置返回的片头片尾秒数 [defaultStartSec] / [defaultEndSec]。
     */
    fun setSkipTimeKey(key: String, defaultStartSec: Int = 0, defaultEndSec: Int = 0) {
        skipTimeKey = key
        val sp = AppPreferences.getShared(context)
        val startKey = AppConstants.PLAY_TIME_START + key
        val endKey = AppConstants.PLAY_TIME_END + key
        skipStartSec = if (key.isNotEmpty() && sp.contains(startKey)) {
            sp.getInt(startKey, 0)
        } else {
            defaultStartSec.coerceAtLeast(0)
        }
        skipEndSec = if (key.isNotEmpty() && sp.contains(endKey)) {
            sp.getInt(endKey, 0)
        } else {
            defaultEndSec.coerceAtLeast(0)
        }
        skipStartApplied = false
        skipEndApplied = false
        updateSkipViews()
    }

    /**
     * 更新网速显示，同步刷新屏显与迷你顶栏两处数值与单位。
     * 下载暂停的短瞬（小于 [NET_SPEED_HOLD_MS]）保持上次速率，避免数值闪动归 0。
     */
    fun setNetSpeed(tcpKbPerSec: Long) {
        val now = System.currentTimeMillis()
        var kb = tcpKbPerSec.coerceAtLeast(0)
        if (kb > 0) {
            lastNetSpeedKb = kb
            lastNetSpeedTime = now
        } else if (now - lastNetSpeedTime < NET_SPEED_HOLD_MS) {
            kb = lastNetSpeedKb
        }
        if (kb < 1024) {
            netSpeedValue = String.format(Locale.getDefault(), "%.1f", kb.toDouble())
            netSpeedUnit = "KB/s"
        } else {
            netSpeedValue = String.format(Locale.getDefault(), "%.2f", kb / 1024.0)
            netSpeedUnit = "MB/s"
        }
    }

    /** 设置解析器列表数据并刷新展示 */
    fun setParseList(list: List<ParseBean>) {
        parseListState = list.toList()
    }

    /** 显示/隐藏解析栏 */
    fun showParse(show: Boolean) {
        parseVisible = show
    }

    /** 显示快进/快退进度浮层 */
    fun showSeekProgress(isForward: Boolean, currentPosition: Long, duration: Long) {
        seekOverlayVisible = true
        seekOverlayForward = isForward
        pauseBarVisible = false
        seekOverlayText = stringForTime(currentPosition) + " / " + stringForTime(duration)
    }

    /** 隐藏快进/快退进度浮层 */
    fun hideSeekProgress() {
        seekOverlayVisible = false
        if (curPlayState == PlayerConstants.STATE_PAUSED) {
            showPauseBarInternal()
        }
    }

    /** 处理返回键，返回 true 表示控制器已消费 */
    fun handleBackPressed(): Boolean {
        if (lockedUi) {
            lockedUi = false
            showBottom()
            return true
        }
        if (isBottomBarVisible()) {
            hideBottom()
            return true
        }
        // 当前为竖屏方向时返回，先切回横屏再放行退出
        if (isPortraitMode()) {
            findActivity(context)?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
        }
        return listener?.onBackPressed() ?: false
    }

    // ------------------------------------------------------------------
    // 遥控按键
    // ------------------------------------------------------------------

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (lockedUi) return super.dispatchKeyEvent(event)
        val keyCode = event.keyCode
        val action = event.action
        // 遥控方向键快进/快退松手：结束累积快进，执行最终跳转
        if (action == KeyEvent.ACTION_UP &&
            (keyCode == KeyEvent.KEYCODE_DPAD_LEFT || keyCode == KeyEvent.KEYCODE_DPAD_RIGHT)
        ) {
            // 已开始长按累积时无条件收尾，避免中途播放状态变化导致会话与浮层残留
            if (simSlideStart) {
                tvSlideStop()
                return true
            }
            return super.dispatchKeyEvent(event)
        }
        if (action != KeyEvent.ACTION_DOWN) {
            return super.dispatchKeyEvent(event)
        }
        // 媒体键始终响应，与控制栏显隐无关
        when (keyCode) {
            KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE,
            KeyEvent.KEYCODE_MEDIA_PLAY,
            KeyEvent.KEYCODE_MEDIA_PAUSE,
            KeyEvent.KEYCODE_MEDIA_NEXT,
            KeyEvent.KEYCODE_MEDIA_PREVIOUS -> {
                when (keyCode) {
                    KeyEvent.KEYCODE_MEDIA_NEXT -> listener?.onPlayNext()
                    KeyEvent.KEYCODE_MEDIA_PREVIOUS -> listener?.onPlayPrevious()
                    else -> if (isInPlaybackState()) listener?.onPlayPause()
                }
                return true
            }
            // 菜单键：有剧集直接弹选集，投屏/无剧集回退控制栏显隐
            KeyEvent.KEYCODE_MENU -> {
                handleMenuKeyForEpisodes()
                return true
            }
        }
        if (isBottomBarVisible()) {
            restartAutoHide()
            // 片头/片尾跳过按钮聚焦时 UP/DOWN 调节跳过时间
            val skip = focusedSkip
            if ((skip == FOCUS_SKIP_START || skip == FOCUS_SKIP_END) &&
                (keyCode == KeyEvent.KEYCODE_DPAD_UP || keyCode == KeyEvent.KEYCODE_DPAD_DOWN)
            ) {
                adjustSkipTime(skip == FOCUS_SKIP_START, keyCode == KeyEvent.KEYCODE_DPAD_UP)
                return true
            }
            return super.dispatchKeyEvent(event)
        }
        when (keyCode) {
            KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_DPAD_DOWN -> {
                isKeyUp = keyCode == KeyEvent.KEYCODE_DPAD_UP
                focusTarget = if (isKeyUp) FOCUS_SKIP_START else FOCUS_PLAY_PAUSE
                showBottom()
                return true
            }
            KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_SPACE -> {
                if (isInPlaybackState()) listener?.onPlayPause()
                return true
            }
            KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_DPAD_RIGHT -> {
                if (isInPlaybackState()) {
                    tvSlideStart(if (keyCode == KeyEvent.KEYCODE_DPAD_RIGHT) 1 else -1)
                    return true
                }
                return super.dispatchKeyEvent(event)
            }
        }
        return super.dispatchKeyEvent(event)
    }

    // ------------------------------------------------------------------
    // 控制栏显隐
    // ------------------------------------------------------------------

    private fun showTopBottom(show: Boolean) {
        if (show) {
            barsVisible = true
            updateBottomButtonsForOrientation()
            onInfoRefresh?.invoke()
            focusNonce++
            // 控制栏出现后把 Android 焦点交给 Compose 宿主，保证遥控按键能进入焦点系统
            composeView.post { requestComposeHostFocus() }
        } else {
            barsVisible = false
        }
    }

    /** 将 Android 焦点交给 ComposeView 内部的 Compose 宿主（AndroidComposeView） */
    private fun requestComposeHostFocus() {
        composeView.descendantFocusability = ViewGroup.FOCUS_AFTER_DESCENDANTS
        val host = if (composeView.childCount > 0) composeView.getChildAt(0) else composeView
        host.isFocusable = true
        host.isFocusableInTouchMode = true
        if (!host.hasFocus()) host.requestFocus()
    }

    private fun showLockView() {
        lockBtnVisible = true
        controlHandler.removeCallbacks(lockRunnable)
        controlHandler.postDelayed(lockRunnable, LOCK_BTN_SHOW_DURATION)
    }

    /** 重启控制栏自动隐藏计时（用户操作时调用） */
    private fun restartAutoHide() {
        controlHandler.removeCallbacks(hideBottomRunnable)
        controlHandler.postDelayed(hideBottomRunnable, CONTROL_BAR_SHOW_DURATION)
    }

    /** 单击切换控制栏显隐 */
    private fun toggleControlBar() {
        if (isBottomBarVisible()) hideBottom() else showBottom()
    }

    /** 切换锁屏状态 */
    private fun toggleLock() {
        lockedUi = !lockedUi
        if (lockedUi) {
            hideBottom()
        } else {
            showBottom()
        }
    }

    /** 锁屏态点击画面：切换锁屏按钮显隐 */
    private fun onLockedTap() {
        if (lockBtnVisible) {
            lockBtnVisible = false
        } else {
            showLockView()
        }
    }

    /**
     * 菜单键打开选集面板：有剧集直接弹出，无剧集或投屏接收回退控制栏显隐。
     * 控制栏可见时经 Compose 侧先清焦点再弹窗，避免持焦节点被移除后遥控落点异常。
     */
    private fun handleMenuKeyForEpisodes() {
        if (isCastMode) {
            toggleControlBar()
            return
        }
        if (isBottomBarVisible()) {
            episodePanelRequest++
            return
        }
        if (listener?.onSelectEpisode() == true) return
        isKeyUp = false
        focusTarget = FOCUS_PLAY_PAUSE
        showBottom()
    }

    /** 显示暂停条 */
    private fun showPauseBarInternal() {
        pauseBarVisible = true
    }

    /**
     * 重新准备/停止/出错/播完代表重新起播（换集或换源），隐藏暂停条；
     * 单纯缓冲不隐藏，避免暂停期间缓冲导致暂停条消失。
     */
    private fun hidePauseBarOnRestart(playState: Int) {
        if (playState == PlayerConstants.STATE_PREPARING ||
            playState == PlayerConstants.STATE_IDLE ||
            playState == PlayerConstants.STATE_ERROR ||
            playState == PlayerConstants.STATE_PLAYBACK_COMPLETED
        ) {
            pauseBarVisible = false
        }
    }

    // ------------------------------------------------------------------
    // 片头片尾
    // ------------------------------------------------------------------

    /** 片头/片尾跳过按钮聚焦时按 UP/DOWN 调节跳过时间 */
    private fun adjustSkipTime(isStart: Boolean, increase: Boolean) {
        val step = skipStepSec
        if (isStart) {
            skipStartSec += if (increase) step else -step
            if (skipStartSec > MAX_SKIP_SECONDS) skipStartSec = 0
            if (skipStartSec < 0) skipStartSec = MAX_SKIP_SECONDS
            skipStartApplied = false
        } else {
            skipEndSec += if (increase) step else -step
            if (skipEndSec > MAX_SKIP_SECONDS) skipEndSec = 0
            if (skipEndSec < 0) skipEndSec = MAX_SKIP_SECONDS
            skipEndApplied = false
        }
        saveSkipTimes()
        updateSkipViews()
        restartAutoHide()
    }

    /** 持久化当前影片的片头片尾跳过时间 */
    private fun saveSkipTimes() {
        if (skipTimeKey.isEmpty()) return
        val sp = AppPreferences.getShared(context)
        sp.putSync(AppConstants.PLAY_TIME_START + skipTimeKey, skipStartSec)
        sp.putSync(AppConstants.PLAY_TIME_END + skipTimeKey, skipEndSec)
    }

    /** 刷新片头片尾按钮文本 */
    private fun updateSkipViews() {
        skipStartUi = skipStartSec
        skipEndUi = skipEndSec
        skipStepUi = skipStepSec
    }

    // ------------------------------------------------------------------
    // 遥控方向键长按快进/快退
    // ------------------------------------------------------------------

    private fun updateSlideUi() {
        if (duration <= 0) return
        val holdMs = System.currentTimeMillis() - simSlideStartTime
        simSlideOffset = slideOffsetFor(holdMs)
        val position = (currentPosition + simSlideOffset).coerceIn(0L, duration)
        simSeekPosition = position
        // 右上角进度浮层随长按累积同步线性推进，松手后才真正跳转
        pausePercent = (position * 100 / duration).toInt().coerceIn(0, 100)
        simSlideLastTickAt = System.currentTimeMillis()
        showSeekProgress(position >= currentPosition, position, duration)
        controlHandler.removeCallbacks(hideSeekRunnable)
        controlHandler.postDelayed(hideSeekRunnable, 1000)
    }

    /** 长按累积偏移：基础步进 + 按住时长线性加速（毫秒） */
    private fun slideOffsetFor(holdMs: Long): Long {
        val speed = SLIDE_SPEED_PER_SEC + holdMs * SLIDE_SPEED_ACCEL_PER_SEC_SQ / 1000L
        return SLIDE_BASE_STEP * slideDir + holdMs * speed * slideDir / 1000L
    }

    private fun tvSlideStart(dir: Int) {
        if (duration <= 0) return
        if (!simSlideStart) {
            simSlideStart = true
            simSlideStartTime = System.currentTimeMillis()
            slideDir = dir
            simSlideOffset = SLIDE_BASE_STEP * dir
            updateSlideUi()
            controlHandler.removeCallbacks(slideTickRunnable)
            controlHandler.postDelayed(slideTickRunnable, SLIDE_TICK_INTERVAL)
        } else {
            // 长按可能是连续 DOWN/UP 序列：取消待提交，继续沿用同一起点累积
            controlHandler.removeCallbacks(slideCommitRunnable)
            slideDir = dir
            // 长按重复事件兜底：进度刷新中断超过三个周期时重新投递推进任务
            if (System.currentTimeMillis() - simSlideLastTickAt > SLIDE_TICK_INTERVAL * 3) {
                controlHandler.removeCallbacks(slideTickRunnable)
                controlHandler.postDelayed(slideTickRunnable, SLIDE_TICK_INTERVAL)
            }
        }
    }

    private fun tvSlideStop() {
        if (!simSlideStart) return
        controlHandler.removeCallbacks(slideTickRunnable)
        controlHandler.removeCallbacks(slideCommitRunnable)
        controlHandler.postDelayed(slideCommitRunnable, SLIDE_COMMIT_DELAY)
    }

    /** 按累计按住时长提交最终跳转，避免定时刷新或连续松手只落在基础步进 */
    private fun commitSlide() {
        if (!simSlideStart) return
        val holdMs = System.currentTimeMillis() - simSlideStartTime
        val target = if (duration > 0) {
            (currentPosition + slideOffsetFor(holdMs)).coerceIn(0L, duration)
        } else {
            currentPosition
        }
        listener?.onSeekTo(target)
        if (curPlayState == PlayerConstants.STATE_PAUSED) {
            listener?.onPlayPause()
        }
        simSlideStart = false
        simSeekPosition = 0L
        simSlideOffset = 0L
        simSlideStartTime = 0L
        simSlideLastTickAt = 0L
    }

    /** 相对当前位置快进/快退，并显示进度浮层 */
    private fun seekBy(delta: Long) {
        if (duration <= 0) return
        var target = currentPosition + delta
        if (target < 0) target = 0
        if (target > duration) target = duration
        listener?.onSeekTo(target)
        showSeekProgress(delta > 0, target, duration)
        controlHandler.removeCallbacks(hideSeekRunnable)
        controlHandler.postDelayed(hideSeekRunnable, 1000)
    }

    // ------------------------------------------------------------------
    // 手势
    // ------------------------------------------------------------------

    /** 竖屏换集滑动阈值：屏幕高度的 1/4 */
    private fun episodeSlideThreshold(): Int = resources.displayMetrics.heightPixels / 4

    /** 屏幕边沿判断（使用视图内坐标） */
    private fun isTouchEdge(x: Float, y: Float): Boolean {
        val edge = (GESTURE_EDGE_DP * resources.displayMetrics.density).toInt()
        return x < edge || x > width - edge || y < edge || y > height - edge
    }

    private fun startPlayerGesture(x: Float, y: Float) {
        episodeSlideDistance = 0f
        episodeChanged = false
        gestureMode = GESTURE_NONE
        gestureTotalX = 0f
        gestureTotalY = 0f
        seekPosition = -1L
        gestureActive = !lockedUi && isInPlaybackState() && !isTouchEdge(x, y)
        if (gestureActive) {
            gestureStartX = x
            gestureStartY = y
            gestureVolumeBase = (context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager)
                ?.getStreamVolume(AudioManager.STREAM_MUSIC) ?: 0
            gestureBrightnessBase = findActivity(context)?.window?.attributes?.screenBrightness ?: 0.5f
            if (gestureBrightnessBase < 0f) gestureBrightnessBase = 0.5f
        }
    }

    private fun handlePlayerDrag(deltaX: Float, deltaY: Float, x: Float, y: Float) {
        // 竖屏画面上下滑动换集：上滑切下一集、下滑切上一集
        if (isPortraitVideo && !lockedUi) {
            episodeSlideDistance += deltaY
            if (abs(episodeSlideDistance) >= episodeSlideThreshold() && !episodeChanged) {
                if (episodeSlideDistance > 0) {
                    listener?.onPlayNext()
                } else {
                    listener?.onPlayPrevious()
                }
                episodeChanged = true
                hideBottom()
            }
            return
        }
        if (!gestureActive) return
        gestureTotalX += deltaX
        gestureTotalY += deltaY
        if (gestureMode == GESTURE_NONE) {
            if (abs(gestureTotalX) < 4f && abs(gestureTotalY) < 4f) return
            gestureMode = if (abs(gestureTotalX) >= abs(gestureTotalY)) {
                GESTURE_SEEK
            } else {
                when {
                    gestureStartX < width * GESTURE_SIDE_RATIO -> GESTURE_BRIGHTNESS
                    gestureStartX > width * (1f - GESTURE_SIDE_RATIO) -> GESTURE_VOLUME
                    else -> GESTURE_IGNORE
                }
            }
        }
        val dx = x - gestureStartX
        val dy = gestureStartY - y
        when (gestureMode) {
            GESTURE_SEEK -> slideToChangePosition(dx)
            GESTURE_BRIGHTNESS -> adjustBrightness(dy)
            GESTURE_VOLUME -> adjustVolume(dy)
            else -> Unit
        }
    }

    private fun finishPlayerGesture() {
        finishGesture()
    }

    /** 水平滑动调节进度：右滑快进、左滑快退 */
    private fun slideToChangePosition(deltaX: Float) {
        if (width <= 0 || duration <= 0) return
        val current = currentPosition
        val target = (current + deltaX / width * SEEK_GESTURE_RANGE.toFloat())
            .toLong()
            .coerceIn(0L, duration)
        seekPosition = target
        showSeekProgress(target >= current, target, duration)
        controlHandler.removeCallbacks(hideSeekRunnable)
        controlHandler.postDelayed(hideSeekRunnable, 1000)
    }

    /** 手势结束：提交水平滑动 seek 与最终音量 */
    private fun finishGesture() {
        if (seekPosition >= 0) {
            val target = seekPosition
            seekPosition = -1L
            if (duration > 0 && isInPlaybackState()) {
                listener?.onSeekTo(target)
            }
        }
        commitVolume()
        gestureMode = GESTURE_NONE
    }

    /** 调节亮度（左侧 1/4 区域上下滑动） */
    private fun adjustBrightness(deltaY: Float) {
        val activity = findActivity(context) ?: return
        if (height <= 0) return
        val window = activity.window
        val attrs = window.attributes
        val brightness = (gestureBrightnessBase + deltaY / height).coerceIn(0.01f, 1f)
        attrs.screenBrightness = brightness
        window.attributes = attrs
        slideType = SLIDE_BRIGHTNESS
        slidePercent = (brightness * 100).toInt()
        slideText = context.getString(CoreUiR.string.play_tip_brightness, (brightness * 100).toInt())
        showSlideInfo()
    }

    /** 调节音量（右侧 1/4 区域上下滑动） */
    private fun adjustVolume(deltaY: Float) {
        val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return
        val max = audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
        if (max <= 0 || height <= 0) return
        val target = (gestureVolumeBase + deltaY * 2 / height * max)
            .coerceIn(0f, max.toFloat())
            .toInt()
        lastVolumeTarget = target
        slideType = SLIDE_VOLUME
        slidePercent = target * 100 / max
        slideText = context.getString(CoreUiR.string.play_tip_volume, target, max)
        showSlideInfo()
        val now = SystemClock.uptimeMillis()
        if (now - lastVolumeCommitTime >= VOLUME_COMMIT_INTERVAL) {
            lastVolumeCommitTime = now
            audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, target, 0)
        }
    }

    /** 手势结束补提交最终音量 */
    private fun commitVolume() {
        if (lastVolumeTarget < 0) return
        val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return
        audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, lastVolumeTarget, 0)
        lastVolumeTarget = -1
    }

    private fun showSlideInfo() {
        controlHandler.removeCallbacks(hideSlideRunnable)
        controlHandler.postDelayed(hideSlideRunnable, 1000)
    }

    private fun hideSlideInfo() {
        slideType = SLIDE_NONE
        slideText = ""
    }

    private fun handleDoubleTap(x: Float, w: Float) {
        if (lockedUi) return
        val third = w / 3f
        when {
            x < third -> if (isInPlaybackState()) seekBy(-SEEK_STEP)
            x > third * 2 -> if (isInPlaybackState()) seekBy(SEEK_STEP)
            else -> listener?.onPlayPause()
        }
    }

    // ------------------------------------------------------------------
    // 播放状态与进度辅助
    // ------------------------------------------------------------------

    private fun isInPlaybackState(): Boolean =
        curPlayState != PlayerConstants.STATE_ERROR &&
            curPlayState != PlayerConstants.STATE_IDLE &&
            curPlayState != PlayerConstants.STATE_PREPARING &&
            curPlayState != PlayerConstants.STATE_PREPARED &&
            curPlayState != PlayerConstants.STATE_PLAYBACK_COMPLETED

    /**
     * 缓冲检测：播放中进度停滞超过阈值、存在下载流量且缓冲未满时判定真实缓冲。
     */
    private fun detectStall(position: Int) {
        if (curPlayState != PlayerConstants.STATE_PLAYING) {
            resetStall()
            return
        }
        val pos = position.toLong()
        if (pos != stallPos) {
            stallPos = pos
            stallTime = System.currentTimeMillis()
            if (stalling) {
                stalling = false
            }
        } else if (!stalling &&
            System.currentTimeMillis() - stallTime >= STALL_DETECT_MS &&
            lastNetSpeedKb > 0 &&
            lastBufferedPercent in 0 until BUFFER_FULL_THRESHOLD
        ) {
            stalling = true
        }
    }

    private fun resetStall() {
        stallPos = -1
        stallTime = 0L
        stalling = false
    }

    private fun isPortraitMode(): Boolean {
        // 以控制层自身真实像素方向为准：配置宽高可能受密度折算影响，
        // 详情页预览等宿主也未固定 requestedOrientation，按配置判断会在旋转后误判
        if (width > 0 && height > 0) return height > width
        val cfg = resources.configuration
        if (cfg.screenWidthDp > 0 && cfg.screenHeightDp > 0) {
            return cfg.screenWidthDp < cfg.screenHeightDp
        }
        val activity = findActivity(context) ?: return false
        val orientation = activity.requestedOrientation
        return orientation == ActivityInfo.SCREEN_ORIENTATION_PORTRAIT ||
            orientation == ActivityInfo.SCREEN_ORIENTATION_SENSOR_PORTRAIT ||
            orientation == ActivityInfo.SCREEN_ORIENTATION_REVERSE_PORTRAIT
    }

    private fun findActivity(context: Context): Activity? {
        var ctx = context
        while (ctx is ContextWrapper) {
            if (ctx is Activity) return ctx
            ctx = ctx.baseContext
        }
        return null
    }

    private fun refreshSystemTime() {
        sysTimeText = SimpleDateFormat("HH:mm:ss", Locale.getDefault()).format(Date())
    }

    /** 格式化播放时长（毫秒 → mm:ss 或 h:mm:ss） */
    private fun stringForTime(timeMs: Long): String {
        val totalSeconds = timeMs / 1000
        val seconds = totalSeconds % 60
        val minutes = (totalSeconds / 60) % 60
        val hours = totalSeconds / 3600
        return if (hours > 0) {
            String.format(Locale.getDefault(), "%d:%02d:%02d", hours, minutes, seconds)
        } else {
            String.format(Locale.getDefault(), "%02d:%02d", minutes, seconds)
        }
    }

    // ------------------------------------------------------------------
    // 电量与生命周期
    // ------------------------------------------------------------------

    private fun registerBatteryReceiver() {
        if (batteryReceiver != null) return
        batteryReceiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context?, intent: Intent?) {
                val level = intent?.getIntExtra(BatteryManager.EXTRA_LEVEL, 0) ?: 0
                val scale = intent?.getIntExtra(BatteryManager.EXTRA_SCALE, 100) ?: 100
                val status = intent?.getIntExtra(
                    BatteryManager.EXTRA_STATUS, BatteryManager.BATTERY_STATUS_UNKNOWN
                )
                batteryLevel = if (scale > 0) level * 100 / scale else 0
                batteryCharging = status == BatteryManager.BATTERY_STATUS_CHARGING ||
                    status == BatteryManager.BATTERY_STATUS_FULL
            }
        }
        val filter = IntentFilter(Intent.ACTION_BATTERY_CHANGED)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            context.registerReceiver(batteryReceiver, filter, Context.RECEIVER_NOT_EXPORTED)
        } else {
            @Suppress("UnspecifiedRegisterReceiverFlag")
            context.registerReceiver(batteryReceiver, filter)
        }
    }

    private fun unregisterBatteryReceiver() {
        batteryReceiver?.let {
            runCatching { context.unregisterReceiver(it) }
        }
        batteryReceiver = null
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        refreshSystemTime()
        timeHandler.sendEmptyMessageDelayed(MSG_REFRESH_TIME, TIME_REFRESH_INTERVAL)
        registerBatteryReceiver()
        updateBottomButtonsForOrientation()
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        // 旋转或分屏引起尺寸变化时立即切换控制栏布局
        updateBottomButtonsForOrientation()
    }

    override fun onDetachedFromWindow() {
        super.onDetachedFromWindow()
        timeHandler.removeCallbacksAndMessages(null)
        controlHandler.removeCallbacksAndMessages(null)
        unregisterBatteryReceiver()
    }

    // ------------------------------------------------------------------
    // 尺寸与颜色工具
    // ------------------------------------------------------------------

    private fun resolveAccentColor(): Color {
        val typedValue = TypedValue()
        context.theme.resolveAttribute(CoreUiR.attr.color_theme, typedValue, true)
        return if (typedValue.type in TypedValue.TYPE_FIRST_COLOR_INT..TypedValue.TYPE_LAST_COLOR_INT) {
            Color(typedValue.data)
        } else {
            PolarisAccent
        }
    }

    /**
     * vs_xxx 虚拟毫米换算：统一走 [polarisVs]，与页面/弹窗同一设计基准。
     * 控制层已参与 [ProvideWindowSize] 的密度折算，不能再按物理宽度手算毫米，
     * 否则同一尺寸会被缩放两次（图标、字号反而变小）。
     */
    /** 控制层局部缩放：预览窗内按窗口宽度比例缩小，全屏为 1 */
    private val LocalControlUiScale = compositionLocalOf { 1f }

    @Composable
    private fun vs(id: Int): Dp = polarisVs(readMm(id)) * LocalControlUiScale.current

    /** 字号同样按设计基准换算，保证与 XML 的 ts_xxx 观感一致 */
    @Composable
    private fun ts(id: Int): TextUnit =
        (polarisVs(readMm(id)).value * LocalControlUiScale.current)
            .coerceAtLeast(9f * LocalControlUiScale.current).sp

    /** 固定 dp 也跟随控制层缩放，保证预览窗与全屏样式等比一致 */
    @Composable
    private fun sc(value: Float): Dp = value.dp * LocalControlUiScale.current

    /** 读取 vs_xx / ts_xx 资源里的虚拟毫米值 */
    private fun readMm(id: Int): Int {
        val value = TypedValue()
        resources.getValue(id, value, true)
        return TypedValue.complexToFloat(value.data).roundToInt()
    }

    // ------------------------------------------------------------------
    // Compose UI
    // ------------------------------------------------------------------

    @Composable
    private fun PlayerControlContent() {
        val miniTopVisible = isMiniTopVisible()
        val focusManager = LocalFocusManager.current

        BoxWithConstraints(Modifier.fillMaxSize()) {
            // 预览窗远小于全屏画布，控件按窗口宽度比例同步缩小；
            // 缩放下限保证预览窗内字号与暂停条仍然清晰可读
            val windowWidthDp = with(LocalDensity.current) {
                LocalWindowInfo.current.containerSize.width.toDp().value
            }
            val uiScale = if (previewModeState && windowWidthDp > 0f) {
                (maxWidth.value / windowWidthDp).coerceIn(0.72f, 1f)
            } else {
                1f
            }
            CompositionLocalProvider(LocalControlUiScale provides uiScale) {
                Box(Modifier.fillMaxSize()) {
                    // 预览窗只有画面与信息层：控制栏、手势、锁屏属于全屏操作
                    if (!previewModeState) GestureLayer(Modifier.fillMaxSize())

                    AnimatedVisibility(
                        visible = barsVisible && !previewModeState,
                        enter = fadeIn(tween(250)) + slideInVertically(tween(250)) { -it / 2 },
                        exit = fadeOut(tween(250)) + slideOutVertically(tween(250)) { -it / 2 },
                        modifier = Modifier.align(Alignment.TopCenter)
                    ) {
                        TopBar()
                    }

                    // 屏显已独立成层（位于弹幕之下），控制层只保留迷你顶栏；
                    // 顶部间距按屏显层实测高度避让，缓冲时仍排在屏显正下方
                    if (miniTopVisible) {
                        val topPadding = if (screenDisplayHeightPx > 0) {
                            with(LocalDensity.current) { screenDisplayHeightPx.toDp() } +
                                vs(CoreUiR.dimen.vs_5)
                        } else {
                            vs(CoreUiR.dimen.vs_20)
                        }
                        MiniTopBar(Modifier.align(Alignment.TopEnd), topPadding)
                    }

                    // 暂停条由播放状态驱动显隐：换集/停止时状态层已清除，
                    // 缓冲期间保持显示，不与网速转圈互斥
                    if (pauseBarVisible) {
                        PauseBar(Modifier.align(Alignment.TopEnd))
                    }
                    if (seekOverlayVisible) {
                        SeekOverlay(Modifier.align(Alignment.TopEnd))
                    }

                    if (lockBtnVisible && !previewModeState) {
                        LockButton(Modifier.align(Alignment.CenterStart))
                    }

                    if (slideType != SLIDE_NONE && !previewModeState) {
                        SlideOverlay()
                    }
                    if (longPressTipVisible && !previewModeState) {
                        LongPressTip(Modifier.align(Alignment.TopCenter))
                    }

                    // 字幕层位于控制浮层之上、底部控制栏之下
                    SubtitleLayer(Modifier.fillMaxSize())

                    AnimatedVisibility(
                        visible = barsVisible && !previewModeState,
                        enter = fadeIn(tween(250)) + slideInVertically(tween(250)) { it / 2 },
                        exit = fadeOut(tween(250)) + slideOutVertically(tween(250)) { it / 2 },
                        modifier = Modifier.align(Alignment.BottomCenter)
                    ) {
                        BottomBar()
                    }
                }

                // 控制栏可见时菜单键打开选集：先释放 Compose 焦点再隐藏控制栏，避免持焦节点被移除后落点异常
                LaunchedEffect(episodePanelRequest) {
                    if (episodePanelRequest == 0) return@LaunchedEffect
                    focusManager.clearFocus(force = true)
                    hideBottom()
                    listener?.onSelectEpisode()
                }

                // 控制栏显示后设置初始焦点：UP 键唤出聚焦片头按钮，其余聚焦暂停按钮
                LaunchedEffect(barsVisible, focusNonce) {
                    if (!barsVisible || previewModeState) return@LaunchedEffect
                    val target = if (isKeyUp) FOCUS_SKIP_START else focusTarget
                    isKeyUp = false
                    // 入场动画/宿主焦点建立存在时序差，FocusRequester 未挂载时 requestFocus 会抛异常，
                    // 逐帧重试直到成功，避免控制栏出现后没有任何可聚焦按钮导致遥控失效。
                    repeat(20) {
                        delay(40)
                        val requester = when {
                            target == FOCUS_SKIP_START && !portraitBottomUi -> skipStartFocus
                            target == FOCUS_SKIP_END && !portraitBottomUi -> skipEndFocus
                            !portraitBottomUi -> playPauseFocus
                            else -> speedFocus
                        }
                        if (runCatching { requester.requestFocus() }.isSuccess) {
                            return@LaunchedEffect
                        }
                    }
                }
            }
        }
    }

    @Composable
    private fun GestureLayer(modifier: Modifier) {
        val viewConfiguration = LocalViewConfiguration.current
        Box(
            modifier
                .pointerInput(Unit) {
                    detectTapGestures(
                        onTap = {
                            if (lockedUi) onLockedTap() else toggleControlBar()
                        },
                        onDoubleTap = { offset ->
                            handleDoubleTap(offset.x, size.width.toFloat())
                        }
                    )
                }
                .pointerInput(Unit) {
                    detectDragGestures(
                        onDragStart = { offset ->
                            startPlayerGesture(offset.x, offset.y)
                        },
                        onDragEnd = { finishPlayerGesture() },
                        onDragCancel = { finishPlayerGesture() },
                        onDrag = { change, dragAmount ->
                            handlePlayerDrag(
                                dragAmount.x,
                                dragAmount.y,
                                change.position.x,
                                change.position.y
                            )
                            change.consume()
                        }
                    )
                }
                .pointerInput(Unit) {
                    // 画面右侧长按临时倍速：与单击/拖动共存，长按期间消费事件避免误触发其它手势
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        if (lockedUi || !isInPlaybackState()) return@awaitEachGesture
                        if (down.position.x < size.width * 0.6f ||
                            down.position.y > size.height * 0.85f
                        ) {
                            return@awaitEachGesture
                        }
                        val longPress = awaitLongPressOrCancellation(down.id)
                            ?: return@awaitEachGesture
                        if (abs(longPress.position.x - down.position.x) >
                            viewConfiguration.touchSlop * 3 ||
                            abs(longPress.position.y - down.position.y) >
                            viewConfiguration.touchSlop * 3
                        ) {
                            return@awaitEachGesture
                        }
                        screenLongPressActive = listener?.onScreenLongPressSpeed() == true
                        longPressTipVisible = screenLongPressActive
                        while (true) {
                            val event = awaitPointerEvent()
                            event.changes.forEach { it.consume() }
                            if (event.changes.none { it.pressed }) break
                        }
                        if (screenLongPressActive) {
                            screenLongPressActive = false
                            longPressTipVisible = false
                            listener?.onScreenLongPressSpeedRelease()
                        }
                    }
                }
        )
    }

    @Composable
    private fun SubtitleLayer(modifier: Modifier) {
        Box(modifier, contentAlignment = Alignment.BottomCenter) {
            AndroidView(
                factory = {
                    val view = subtitleView ?: SimpleSubtitleView(context).also {
                        configureSubtitleView(it)
                        subtitleView = it
                    }
                    (view.parent as? ViewGroup)?.removeView(view)
                    view
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .safeHorizontalPadding(vs(CoreUiR.dimen.vs_20))
                    .padding(vertical = vs(CoreUiR.dimen.vs_15))
            )
        }
    }

    /**
     * 水平安全区留白：取挖孔安全区与设计内边距的较大值，
     * 避免两者叠加后内容离屏幕边缘过远；无挖孔时等同于普通水平内边距。
     */
    @Composable
    private fun Modifier.safeHorizontalPadding(design: Dp): Modifier {
        val density = LocalDensity.current
        val layoutDirection = LocalLayoutDirection.current
        val cutout = WindowInsets.displayCutout
        val start = maxOf(with(density) { cutout.getLeft(density, layoutDirection).toDp() }, design)
        val end = maxOf(with(density) { cutout.getRight(density, layoutDirection).toDp() }, design)
        return padding(start = start, end = end)
    }

    @Composable
    private fun TopBar() {
        val accent = MaterialTheme.colorScheme.primary
        Column(
            Modifier
                .fillMaxWidth()
                // 渐变背景铺满整宽：挖孔安全区与状态栏区域也要有底色，避免安全区露出一条视频
                .background(
                    Brush.verticalGradient(
                        listOf(Color(0xCC000000), Color(0x00000000))
                    )
                )
                // 顶部避让：状态栏、挖孔与旧系统状态栏高度取并集，竖屏全屏时状态栏 insets 为 0 也能避开挖孔
                .windowInsetsPadding(
                    WindowInsets.statusBars
                        .union(WindowInsets.displayCutout.only(WindowInsetsSides.Top))
                        .union(WindowInsets(0, legacyStatusBarHeightPx(), 0, 0))
                )
                // 内容贴合安全区：挖孔安全区与设计内边距取较大值，不再叠加
                .safeHorizontalPadding(vs(CoreUiR.dimen.vs_20))
                .padding(vertical = vs(CoreUiR.dimen.vs_20))
        ) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(start = vs(CoreUiR.dimen.vs_30)),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    Modifier
                        .width(vs(CoreUiR.dimen.vs_5))
                        .height(vs(CoreUiR.dimen.vs_30))
                        .background(accent)
                )
                Spacer(Modifier.width(vs(CoreUiR.dimen.vs_10)))
                Text(
                    text = titleText,
                    color = Color.White,
                    fontSize = ts(CoreUiR.dimen.ts_26),
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .weight(1f)
                        .polarisMarquee()
                )
            }
            val resolution = resolutionText
            if (!resolution.isNullOrEmpty()) {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .padding(start = vs(CoreUiR.dimen.vs_50), top = vs(CoreUiR.dimen.vs_5))
                ) {
                    Text(
                        text = resolution,
                        color = Color.White,
                        fontSize = ts(CoreUiR.dimen.ts_20),
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.polarisMarquee()
                    )
                }
            }
        }
    }

    /** 缓冲/准备中且控制栏隐藏时显示迷你顶栏（网速 + 转圈），投屏模式不显示 */
    private fun isMiniTopVisible(): Boolean {
        val spinning = stalling ||
            playStateUi == PlayerConstants.STATE_BUFFERING ||
            playStateUi == PlayerConstants.STATE_PREPARING
        return spinning && !castModeUi && !barsVisible &&
            playStateUi != PlayerConstants.STATE_PAUSED
    }

    /**
     * 迷你顶栏：缓冲/准备时显示实时网速与转圈，位于屏显下方，不与屏显争位。
     */
    @Composable
    private fun MiniTopBar(modifier: Modifier, topPadding: Dp) {
        Row(
            modifier
                .safeHorizontalPadding(vs(CoreUiR.dimen.vs_20))
                .padding(top = topPadding),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (netSpeedValue.isNotEmpty()) {
                Text(
                    netSpeedValue,
                    color = Color.White,
                    fontSize = ts(CoreUiR.dimen.ts_22),
                    fontWeight = FontWeight.Bold
                )
                Text(
                    netSpeedUnit,
                    color = Color.White,
                    fontSize = ts(CoreUiR.dimen.ts_16),
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(start = vs(CoreUiR.dimen.vs_5))
                )
            }
            Spacer(Modifier.width(vs(CoreUiR.dimen.vs_15)))
            CircularProgressIndicator(
                modifier = Modifier.size(vs(CoreUiR.dimen.vs_30)),
                color = Color.White,
                strokeWidth = sc(2f)
            )
        }
    }

    /**
     * 屏显层内容：与播放器画面同层级的独立 Compose 内容，缩放规则与控制层一致
     * （预览窗按窗口宽度比例缩小），因此不依赖控制层的组合环境。
     */
    @Composable
    private fun ScreenDisplayLayer() {
        val screenDisplayOn = screenNetSpeed || screenSeekTime || screenSysTime || screenBattery
        BoxWithConstraints(
            Modifier
                .fillMaxWidth()
                .wrapContentHeight()
        ) {
            val windowWidthDp = with(LocalDensity.current) {
                LocalWindowInfo.current.containerSize.width.toDp().value
            }
            val uiScale = if (previewModeState && windowWidthDp > 0f) {
                (maxWidth.value / windowWidthDp).coerceIn(0.72f, 1f)
            } else {
                1f
            }
            CompositionLocalProvider(LocalControlUiScale provides uiScale) {
                Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.TopEnd) {
                    if (screenDisplayOn) ScreenDisplayPill(Modifier)
                }
            }
        }
    }

    /**
     * 屏显：网速与播放进度为主信息（纯白加粗），系统时间为辅助信息（次级色、小字号、时钟图标），
     * 分组之间用细竖线分隔，避免多个时间格式连读成一串数字。
     */
    @Composable
    private fun ScreenDisplayPill(modifier: Modifier) {
        val primaryStyle = TextStyle(
            color = Color.White,
            fontSize = ts(CoreUiR.dimen.ts_18),
            fontWeight = FontWeight.Bold,
            shadow = Shadow(Color(0xAA000000), Offset(0f, 2f), 4f)
        )
        val secondaryStyle = TextStyle(
            color = Color(0xB3FFFFFF),
            fontSize = ts(CoreUiR.dimen.ts_16),
            fontWeight = FontWeight.Normal,
            shadow = Shadow(Color(0xAA000000), Offset(0f, 2f), 4f)
        )
        Row(
            modifier
                // 屏显不使用胶囊底色，直接叠加在画面之上
                .safeHorizontalPadding(vs(CoreUiR.dimen.vs_35))
                .padding(top = vs(CoreUiR.dimen.vs_8))
                .padding(vertical = vs(CoreUiR.dimen.vs_5)),
            verticalAlignment = Alignment.CenterVertically
        ) {
            var hasGroup = false
            // 迷你顶栏接管网速时避免同屏重复
            if (screenNetSpeed && !isMiniTopVisible() && netSpeedValue.isNotEmpty()) {
                Text(netSpeedValue, style = primaryStyle)
                Text(
                    netSpeedUnit,
                    style = primaryStyle,
                    modifier = Modifier.padding(start = vs(CoreUiR.dimen.vs_5))
                )
                hasGroup = true
            }
            if (screenSeekTime) {
                if (hasGroup) ScreenDisplayDivider()
                Text(seekTimeText, style = primaryStyle)
                hasGroup = true
            }
            if (screenSysTime) {
                if (hasGroup) ScreenDisplayDivider()
                Icon(
                    painter = painterResource(CoreUiR.drawable.v_clock),
                    contentDescription = null,
                    tint = Color(0xB3FFFFFF),
                    modifier = Modifier.size(vs(CoreUiR.dimen.vs_20))
                )
                Text(
                    sysTimeText,
                    style = secondaryStyle,
                    modifier = Modifier.padding(start = vs(CoreUiR.dimen.vs_6))
                )
                hasGroup = true
            }
            if (screenBattery) {
                if (hasGroup) ScreenDisplayDivider()
                BatteryIndicator()
            }
        }
    }

    /** 屏显分组竖线：分隔网速、进度、系统时间与电量 */
    @Composable
    private fun ScreenDisplayDivider() {
        Box(
            Modifier
                .padding(horizontal = vs(CoreUiR.dimen.vs_10))
                .width(sc(1f))
                .height(vs(CoreUiR.dimen.vs_14))
                .background(Color(0x40FFFFFF))
        )
    }

    /**
     * 电池指示：沿用 BatteryView 的绘制方式，
     * 包含电池外框、电量填充与居中电量数字（白色数字 + 黑色描边）。
     */
    @Composable
    private fun BatteryIndicator() {
        val level = batteryLevel
        val charging = batteryCharging
        val textPaint = remember {
            android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
                isFakeBoldText = true
                textAlign = android.graphics.Paint.Align.CENTER
            }
        }
        Canvas(
            // 文本行高中心与字体视觉中心存在偏差，电池再上移一点与文字基线齐平
            Modifier.size(sc(32f), sc(16f)).offset(y = sc(-1.5f))
        ) {
            val w = size.width
            val h = size.height
            if (w == 0f || h == 0f) return@Canvas

            val padding = minOf(w, h) * 0.04f
            val stroke = maxOf(1.5f, minOf(w, h) * 0.055f)
            val corner = minOf(w, h) * 0.1f
            val tipWidth = w * 0.12f
            val tipHeight = h * 0.28f

            val bodyLeft = padding
            val bodyTop = padding + tipHeight * 0.1f
            val bodyRight = w - padding - tipWidth
            val bodyBottom = h - padding - tipHeight * 0.1f

            // 电池底
            drawRoundRect(
                color = Color(0x66000000),
                topLeft = Offset(bodyLeft, bodyTop),
                size = Size(bodyRight - bodyLeft, bodyBottom - bodyTop),
                cornerRadius = androidx.compose.ui.geometry.CornerRadius(corner, corner)
            )

            // 电量填充：充电绿 / 低电橙 / 常规灰
            val fillColor = when {
                charging -> Color(0xFF4CAF50)
                level <= 20 -> Color(0xFFFF5722)
                else -> Color(0xB3D0D0D0)
            }
            val fillPadding = stroke + padding * 0.5f
            val fillLeft = bodyLeft + fillPadding
            val fillTop = bodyTop + fillPadding
            val fillRight = bodyRight - fillPadding
            val fillBottom = bodyBottom - fillPadding
            val currentFillRight = fillLeft + (fillRight - fillLeft) * level / 100f
            if (currentFillRight > fillLeft) {
                drawRoundRect(
                    color = fillColor,
                    topLeft = Offset(fillLeft, fillTop),
                    size = Size(currentFillRight - fillLeft, fillBottom - fillTop),
                    cornerRadius = androidx.compose.ui.geometry.CornerRadius(corner * 0.6f, corner * 0.6f)
                )
            }

            // 白色外框
            drawRoundRect(
                color = Color.White,
                topLeft = Offset(bodyLeft, bodyTop),
                size = Size(bodyRight - bodyLeft, bodyBottom - bodyTop),
                cornerRadius = androidx.compose.ui.geometry.CornerRadius(corner, corner),
                style = androidx.compose.ui.graphics.drawscope.Stroke(width = stroke)
            )
            // 正极
            val tipLeft = bodyRight + stroke * 0.5f
            val tipTop = h / 2f - tipHeight / 2f
            drawRoundRect(
                color = Color.White,
                topLeft = Offset(tipLeft, tipTop),
                size = Size(tipWidth - stroke, tipHeight),
                cornerRadius = androidx.compose.ui.geometry.CornerRadius(corner * 0.5f, corner * 0.5f),
                style = androidx.compose.ui.graphics.drawscope.Stroke(width = stroke)
            )

            // 电量数字：白色填充 + 黑色描边
            val text = level.toString()
            val textSize = (bodyBottom - bodyTop) * 0.72f
            textPaint.textSize = textSize
            val textX = (bodyLeft + bodyRight) / 2f
            val textY = (bodyTop + bodyBottom) / 2f - (textPaint.descent() + textPaint.ascent()) / 2f
            val native = drawContext.canvas.nativeCanvas

            textPaint.style = android.graphics.Paint.Style.STROKE
            textPaint.strokeWidth = maxOf(2f, textSize * 0.15f)
            textPaint.color = android.graphics.Color.BLACK
            native.drawText(text, textX, textY, textPaint)

            textPaint.style = android.graphics.Paint.Style.FILL
            textPaint.color = android.graphics.Color.WHITE
            native.drawText(text, textX, textY, textPaint)
        }
    }

    @Composable
    private fun PauseBar(modifier: Modifier) {
        val isPlaying = playStateUi == PlayerConstants.STATE_PLAYING ||
            playStateUi == PlayerConstants.STATE_BUFFERING
        Row(
            modifier
                .safeHorizontalPadding(vs(CoreUiR.dimen.vs_35))
                .padding(top = vs(CoreUiR.dimen.vs_70))
                .heightIn(min = vs(CoreUiR.dimen.vs_60))
                .background(Color(0x99000000), RoundedCornerShape(sc(8f)))
                .padding(
                    start = vs(CoreUiR.dimen.vs_20),
                    end = vs(CoreUiR.dimen.vs_8),
                    top = vs(CoreUiR.dimen.vs_6),
                    bottom = vs(CoreUiR.dimen.vs_6)
                ),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // 最小列宽而非固定列宽：字号档位放大后时间文本按内容撑开，避免被裁掉末尾；
            // 宽度取最大内在宽度，否则内部 fillMaxWidth 的进度条会把整列撑到父级全宽
            Column(
                modifier = Modifier
                    .width(IntrinsicSize.Max)
                    .widthIn(min = vs(CoreUiR.dimen.vs_160) * AppTextScale.scale),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    pauseProgressText,
                    color = Color.White,
                    fontSize = ts(CoreUiR.dimen.ts_20),
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    softWrap = false
                )
                Spacer(Modifier.height(sc(2f)))
                ThinProgress(percent = pausePercent, modifier = Modifier.fillMaxWidth())
            }
            Spacer(Modifier.width(vs(CoreUiR.dimen.vs_10)))
            ControlIconButton(
                iconRes = if (isPlaying) CoreUiR.drawable.v_pause else CoreUiR.drawable.v_play,
                size = vs(CoreUiR.dimen.vs_45),
                onClick = { if (!lockedUi) listener?.onPlayPause() }
            )
        }
    }

    @Composable
    private fun SeekOverlay(modifier: Modifier) {
        Row(
            modifier
                .safeHorizontalPadding(vs(CoreUiR.dimen.vs_35))
                .padding(top = vs(CoreUiR.dimen.vs_70))
                .heightIn(min = vs(CoreUiR.dimen.vs_60))
                .background(Color(0x99000000), RoundedCornerShape(sc(8f)))
                .padding(
                    start = vs(CoreUiR.dimen.vs_20),
                    end = vs(CoreUiR.dimen.vs_10),
                    top = vs(CoreUiR.dimen.vs_6),
                    bottom = vs(CoreUiR.dimen.vs_6)
                ),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // 最小列宽而非固定列宽：字号档位放大后时间文本按内容撑开，避免被裁掉末尾；
            // 宽度取最大内在宽度，否则内部 fillMaxWidth 的进度条会把整列撑到父级全宽
            Column(
                modifier = Modifier
                    .width(IntrinsicSize.Max)
                    .widthIn(min = vs(CoreUiR.dimen.vs_160) * AppTextScale.scale),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    seekOverlayText,
                    color = Color.White,
                    fontSize = ts(CoreUiR.dimen.ts_20),
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    softWrap = false
                )
                Spacer(Modifier.height(sc(2f)))
                ThinProgress(percent = pausePercent, modifier = Modifier.fillMaxWidth())
            }
            Spacer(Modifier.width(vs(CoreUiR.dimen.vs_10)))
            Icon(
                painter = painterResource(
                    if (seekOverlayForward) CoreUiR.drawable.play_ffwd else CoreUiR.drawable.play_rewind
                ),
                contentDescription = null,
                tint = Color.White,
                modifier = Modifier.size(vs(CoreUiR.dimen.vs_45))
            )
        }
    }

    @Composable
    private fun ThinProgress(percent: Int, modifier: Modifier) {
        val accent = MaterialTheme.colorScheme.primary
        // 缩到预览窗后仍保证至少 2dp 可见
        val barHeight = sc(3f).value.coerceAtLeast(2f).dp
        Box(
            modifier
                .height(barHeight)
                .background(Color(0x66FFFFFF), RoundedCornerShape(sc(2f)))
        ) {
            Box(
                Modifier
                    .fillMaxWidth((percent.coerceIn(0, 100)) / 100f)
                    .height(barHeight)
                    .background(accent, RoundedCornerShape(sc(2f)))
            )
        }
    }

    @Composable
    private fun LockButton(modifier: Modifier) {
        Box(
            modifier
                .safeHorizontalPadding(vs(CoreUiR.dimen.vs_50))
                .size(vs(CoreUiR.dimen.vs_50))
                .background(Color(0x66000000), CircleShape)
                // 控制层叠在视频画面上，聚焦描边固定白色，不随 App 明暗主题变成深色
                .polarisFocus(shape = CircleShape, accent = Color.White, onClick = { toggleLock() }),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                painter = painterResource(
                    if (lockedUi) CoreUiR.drawable.icon_lock else CoreUiR.drawable.icon_unlock
                ),
                contentDescription = null,
                tint = Color.White,
                modifier = Modifier.size(vs(CoreUiR.dimen.vs_30))
            )
        }
    }

    @Composable
    private fun SlideOverlay() {
        val accent = MaterialTheme.colorScheme.primary
        Box(Modifier.fillMaxSize()) {
            if (slideType == SLIDE_VOLUME) {
                SlideBar(
                    iconRes = CoreUiR.drawable.play_volume,
                    percent = slidePercent,
                    accent = accent,
                    modifier = Modifier
                        .align(Alignment.CenterStart)
                        .padding(start = vs(CoreUiR.dimen.vs_50))
                )
            }
            if (slideType == SLIDE_BRIGHTNESS) {
                SlideBar(
                    iconRes = CoreUiR.drawable.play_brightness,
                    percent = slidePercent,
                    accent = accent,
                    modifier = Modifier
                        .align(Alignment.CenterEnd)
                        .padding(end = vs(CoreUiR.dimen.vs_50))
                )
            }
            Box(
                Modifier
                    .align(Alignment.Center)
                    .size(vs(CoreUiR.dimen.vs_200), vs(CoreUiR.dimen.vs_100))
                    .background(Color(0x99000000), RoundedCornerShape(10.dp)),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    slideText,
                    color = Color.White,
                    fontSize = ts(CoreUiR.dimen.ts_26),
                    fontWeight = FontWeight.Bold
                )
            }
        }
    }

    @Composable
    private fun SlideBar(iconRes: Int, percent: Int, accent: Color, modifier: Modifier) {
        Column(
            modifier
                .width(vs(CoreUiR.dimen.vs_40))
                .background(Color(0x99000000), RoundedCornerShape(10.dp))
                .padding(vertical = vs(CoreUiR.dimen.vs_20)),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Box(
                Modifier
                    .width(5.dp)
                    .height(vs(CoreUiR.dimen.vs_100))
                    .background(Color(0x66FFFFFF), RoundedCornerShape(3.dp)),
                contentAlignment = Alignment.BottomCenter
            ) {
                Box(
                    Modifier
                        .fillMaxWidth()
                        .height(vs(CoreUiR.dimen.vs_100) * (percent.coerceIn(0, 100) / 100f))
                        .background(accent, RoundedCornerShape(3.dp))
                )
            }
            Spacer(Modifier.height(vs(CoreUiR.dimen.vs_15)))
            Icon(
                painter = painterResource(iconRes),
                contentDescription = null,
                tint = Color.White,
                modifier = Modifier.size(vs(CoreUiR.dimen.vs_30))
            )
        }
    }

    @Composable
    private fun LongPressTip(modifier: Modifier) {
        Box(
            modifier
                .padding(top = vs(CoreUiR.dimen.vs_110))
                .background(Color(0x99000000), RoundedCornerShape(8.dp))
                .padding(
                    horizontal = vs(CoreUiR.dimen.vs_30),
                    vertical = vs(CoreUiR.dimen.vs_10)
                )
        ) {
            Text(
                stringResource(CoreUiR.string.player_long_press_speed_tip),
                color = Color.White,
                fontSize = ts(CoreUiR.dimen.ts_24),
                fontWeight = FontWeight.Bold
            )
        }
    }

    @Composable
    private fun BottomBar() {
        val focusManager = LocalFocusManager.current
        Column(
            Modifier
                .fillMaxWidth()
                // 渐变背景铺满整宽并覆盖导航栏与挖孔安全区，避免安全区露出一条视频
                .background(
                    Brush.verticalGradient(
                        listOf(Color(0x00000000), Color(0xE6000000))
                    )
                )
                .navigationBarsPadding()
                // 内容贴合安全区：挖孔安全区与设计内边距取较大值，不再叠加
                .safeHorizontalPadding(20.dp)
                .padding(
                    top = 8.dp,
                    bottom = 10.dp
                )
        ) {
            // 竖屏空间有限：隐藏系统时间/结束时间行，避免把进度与按钮挤出屏幕；音频模式同样精简
            if (!portraitBottomUi && !audioModeUi) {
                // 系统时间（靠右，字号收敛，避免低分辨率设备挤压按钮行）
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    Text(
                        sysTimeText,
                        color = Color.White,
                        fontSize = 22.sp,
                        modifier = Modifier.padding(end = 24.dp)
                    )
                }
                // 结束时间
                Row(
                    Modifier
                        .fillMaxWidth()
                        .padding(bottom = 2.dp),
                    horizontalArrangement = Arrangement.End
                ) {
                    Text(
                        endTimeText(),
                        color = Color.White,
                        fontSize = 12.sp,
                        modifier = Modifier.padding(end = 24.dp)
                    )
                }
            }
            // 进度行：左右时长与进度条两端对称留白，进度条两侧等量内缩后仍居中；
            // 总时长宽度与位置保持不变，已播放时长靠右贴近进度条左端。
            // 时长区域宽度随字号档位同比放大，避免文字放大后被固定宽度挤成两行
            val timeScale = AppTextScale.effectiveScale(portraitBottomUi)
            val timeWidth = (if (portraitBottomUi) 48.dp else 58.dp) * timeScale
            val timeGap = if (portraitBottomUi) 6.dp else 10.dp
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    currentTimeText(),
                    color = Color.White,
                    fontSize = 13.sp,
                    textAlign = TextAlign.End,
                    maxLines = 1,
                    softWrap = false,
                    modifier = Modifier.width(timeWidth)
                )
                Spacer(Modifier.width(timeGap))
                PlayerSeekBar(
                    progress = seekProgressFraction(),
                    buffered = (bufferedUi.coerceIn(0, 100)) / 100f,
                    enabled = durationUi > 0,
                    modifier = Modifier
                        .weight(1f)
                        .height(20.dp)
                )
                Spacer(Modifier.width(timeGap))
                Text(
                    stringForTime(durationUi),
                    color = Color.White,
                    fontSize = 13.sp,
                    textAlign = TextAlign.Start,
                    maxLines = 1,
                    softWrap = false,
                    modifier = Modifier.width(timeWidth)
                )
            }

            // 按钮行
            // 音频模式精简为 5 个按钮，横竖屏都保留切歌按钮
            val showTransport = audioModeUi || (!portraitBottomUi && !castModeUi)
            // 播放/暂停在任何方向都应保留，竖屏下是主操作
            val showPlayPause = true
            val buttonScroll = rememberScrollState()
            Row(
                Modifier
                    .fillMaxWidth()
                    .then(
                        if (portraitBottomUi) Modifier
                        else Modifier.horizontalScroll(buttonScroll)
                    )
                    .padding(bottom = 4.dp),
                horizontalArrangement = if (portraitBottomUi) Arrangement.SpaceEvenly else Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (showTransport) {
                    ControlIconButton(
                        iconRes = CoreUiR.drawable.v_prev,
                        size = vs(CoreUiR.dimen.vs_40),
                        iconSize = vs(CoreUiR.dimen.vs_25),
                        onClick = {
                            if (!lockedUi) {
                                listener?.onPlayPrevious()
                                hideBottom()
                            }
                        }
                    )
                    Spacer(Modifier.width(4.dp))
                }
                if (showPlayPause) {
                    ControlIconButton(
                        iconRes = if (playStateUi == PlayerConstants.STATE_PAUSED) {
                            CoreUiR.drawable.v_play
                        } else {
                            CoreUiR.drawable.v_pause
                        },
                        size = vs(CoreUiR.dimen.vs_40),
                        iconSize = vs(CoreUiR.dimen.vs_25),
                        focusRequester = playPauseFocus,
                        onClick = {
                            if (!lockedUi) {
                                listener?.onPlayPause()
                                hideBottom()
                            }
                        }
                    )
                    Spacer(Modifier.width(4.dp))
                }
                if (showTransport) {
                    ControlIconButton(
                        iconRes = CoreUiR.drawable.v_next,
                        size = vs(CoreUiR.dimen.vs_40),
                        iconSize = vs(CoreUiR.dimen.vs_25),
                        onClick = {
                            if (!lockedUi) {
                                listener?.onPlayNext()
                                hideBottom()
                            }
                        }
                    )
                    Spacer(Modifier.width(4.dp))
                }

                // 快捷选集：弹出右侧选集面板，无需回到详情页切集
                if (!castModeUi) {
                    ControlIconButton(
                        iconRes = CoreUiR.drawable.v_episodes,
                        size = vs(CoreUiR.dimen.vs_40),
                        iconSize = vs(CoreUiR.dimen.vs_25),
                        onClick = {
                            if (!lockedUi) {
                                // 控制栏随即隐藏，先释放焦点避免持焦节点被移除后遥控落点异常
                                focusManager.clearFocus(force = true)
                                hideBottom()
                                listener?.onSelectEpisode()
                            }
                        }
                    )
                    Spacer(Modifier.width(4.dp))
                }

                if (!audioModeUi) SpeedButton()

                if (!castModeUi) {
                    ControlIconButton(
                        iconRes = CoreUiR.drawable.v_replay,
                        size = vs(CoreUiR.dimen.vs_40),
                        iconSize = vs(CoreUiR.dimen.vs_25),
                        onClick = {
                            // 重播属于重新起播，暂停条需同步清除
                            pauseBarVisible = false
                            listener?.onRetryClick()
                            hideBottom()
                        }
                    )
                    Spacer(Modifier.width(4.dp))
                }

                if (showTransport && !audioModeUi) {
                    Box(
                        Modifier
                            .padding(horizontal = 6.dp)
                            .width(1.dp)
                            .height(18.dp)
                            .background(Color(0x80FFFFFF))
                    )
                    // 重置片头片尾标记
                    ControlIconButton(
                        // vod_skip 是 layer-list，Compose 无法用 painterResource 加载，改用等价矢量图
                        iconRes = CoreUiR.drawable.play_skip,
                        size = vs(CoreUiR.dimen.vs_40),
                        iconSize = vs(CoreUiR.dimen.vs_25),
                        onClick = {
                            if (!lockedUi) {
                                skipStartSec = 0
                                skipEndSec = 0
                                skipStartApplied = false
                                skipEndApplied = false
                                saveSkipTimes()
                                updateSkipViews()
                                restartAutoHide()
                            }
                        }
                    )
                    Spacer(Modifier.width(4.dp))
                    ControlTextButton(
                        text = stringForTime(skipStartUi * 1000L),
                        width = vs(CoreUiR.dimen.vs_45),
                        height = vs(CoreUiR.dimen.vs_40),
                        focusRequester = skipStartFocus,
                        onFocusChanged = { focused ->
                            focusedSkip = when {
                                focused -> FOCUS_SKIP_START
                                focusedSkip == FOCUS_SKIP_START -> 0
                                else -> focusedSkip
                            }
                        },
                        onClick = {
                            if (!lockedUi) {
                                val current = currentPosition
                                if (duration > 0 && current <= duration / 2) {
                                    skipStartSec = (current / 1000).toInt()
                                    skipStartApplied = false
                                    saveSkipTimes()
                                    updateSkipViews()
                                    restartAutoHide()
                                }
                            }
                        },
                        onLongClick = {
                            skipStartSec = 0
                            skipStartApplied = false
                            saveSkipTimes()
                            updateSkipViews()
                            restartAutoHide()
                        }
                    )
                    Spacer(Modifier.width(4.dp))
                    ControlTextButton(
                        text = stringForTime(skipEndUi * 1000L),
                        width = vs(CoreUiR.dimen.vs_45),
                        height = vs(CoreUiR.dimen.vs_40),
                        focusRequester = skipEndFocus,
                        onFocusChanged = { focused ->
                            focusedSkip = when {
                                focused -> FOCUS_SKIP_END
                                focusedSkip == FOCUS_SKIP_END -> 0
                                else -> focusedSkip
                            }
                        },
                        onClick = {
                            if (!lockedUi) {
                                val current = currentPosition
                                if (duration > 0 && current >= duration / 2) {
                                    skipEndSec = ((duration - current) / 1000).toInt()
                                    skipEndApplied = false
                                    saveSkipTimes()
                                    updateSkipViews()
                                    restartAutoHide()
                                }
                            }
                        },
                        onLongClick = {
                            skipEndSec = 0
                            skipEndApplied = false
                            saveSkipTimes()
                            updateSkipViews()
                            restartAutoHide()
                        }
                    )
                    Spacer(Modifier.width(12.dp))
                }

                // 打开右侧设置栏：使用侧栏图标（齿轮图标已交给首页设置入口）
                if (!portraitBottomUi && !audioModeUi) {
                    ControlIconButton(
                        iconRes = CoreUiR.drawable.v_sidebar,
                        size = vs(CoreUiR.dimen.vs_40),
                        iconSize = vs(CoreUiR.dimen.vs_25),
                        onClick = { if (!lockedUi) listener?.onSettingsClick() }
                    )
                }

                if (orientationBtnVisible && !castModeUi && !audioModeUi) {
                    ControlIconButton(
                        iconRes = if (orientationToPortrait) CoreUiR.drawable.vtoh else CoreUiR.drawable.htov,
                        size = vs(CoreUiR.dimen.vs_40),
                        iconSize = vs(CoreUiR.dimen.vs_25),
                        onClick = {
                            if (!lockedUi) {
                                listener?.onOrientationClick()
                                hideBottom()
                            }
                        }
                    )
                }
            }

            // 解析栏
            if (parseVisible && !castModeUi && !audioModeUi) {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .height(34.dp)
                        .padding(bottom = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        context.getString(CoreUiR.string.play_parse),
                        color = Color.White,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(
                            start = 12.dp,
                            end = 8.dp
                        )
                    )
                    LazyRow(
                        Modifier.weight(1f),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        itemsIndexed(parseListState) { _, bean ->
                            val isDefault = bean.isDefault()
                            var focused by remember { mutableStateOf(false) }
                            Box(
                                Modifier
                                    // 统一高度与内边距，避免不同解析器名称导致按钮尺寸不一
                                    .height(26.dp)
                                    .background(
                                        when {
                                            focused -> focusedControlBg()
                                            isDefault -> MaterialTheme.colorScheme.primary.copy(alpha = 0.18f)
                                            else -> Color(0x1AFFFFFF)
                                        },
                                        RoundedCornerShape(4.dp)
                                    )
                                    .polarisFocus(
                                        shape = RoundedCornerShape(4.dp),
                                        accent = Color.White,
                                        onClick = {
                                            if (!lockedUi) {
                                                parseListState.forEach { it.setDefault(it === bean) }
                                                parseListState = parseListState.toList()
                                                listener?.onParseChanged(bean)
                                                hideBottom()
                                            }
                                        },
                                        onFocusChanged = { focused = it },
                                    )
                                    .padding(horizontal = 10.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    bean.name ?: "",
                                    color = if (isDefault) MaterialTheme.colorScheme.primary else Color.White,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    /** 倍速按钮：点击打开倍速菜单 */
    @Composable
    private fun SpeedButton() {
        var focused by remember { mutableStateOf(false) }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier
                    .size(vs(CoreUiR.dimen.vs_40))
                    // 默认无底，仅聚焦时显示主题色背景
                    .then(if (focused) Modifier.background(focusedControlBg(), CircleShape) else Modifier)
                    .focusRequester(speedFocus)
                    .polarisFocus(
                        shape = CircleShape,
                        accent = Color.White,
                        onClick = { if (!lockedUi) listener?.onSpeedClick() },
                        onFocusChanged = { focused = it },
                    ),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    // 快进图标尺寸与相邻控制按钮一致，避免图标显得过大
                    painter = painterResource(CoreUiR.drawable.v_ffwd),
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier.size(vs(CoreUiR.dimen.vs_35))
                )
            }
            // 倍速文字位于图标右侧、与图标中心平行并略微偏下，不再压住图标
            if (speedText.isNotBlank()) {
                Text(
                    speedText,
                    color = Color.White,
                    fontSize = ts(CoreUiR.dimen.ts_12),
                    lineHeight = ts(CoreUiR.dimen.ts_12),
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    modifier = Modifier
                        .offset(x = (-3).dp, y = 4.dp)
                )
            }
        }
    }

    @Composable
    private fun ControlIconButton(
        iconRes: Int,
        size: Dp,
        modifier: Modifier = Modifier,
        iconSize: Dp? = null,
        focusRequester: FocusRequester? = null,
        onClick: () -> Unit
    ) {
        var focused by remember { mutableStateOf(false) }
        Box(
            modifier
                .size(size)
                // 默认无底，仅聚焦时显示背景与描边
                .then(if (focused) Modifier.background(focusedControlBg(), CircleShape) else Modifier)
                .then(if (focusRequester != null) Modifier.focusRequester(focusRequester) else Modifier)
                .polarisFocus(
                    shape = CircleShape,
                    accent = Color.White,
                    onClick = onClick,
                    onFocusChanged = { focused = it },
                ),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                painter = painterResource(iconRes),
                contentDescription = null,
                tint = Color.White,
                modifier = Modifier.size(iconSize ?: (size * 0.45f))
            )
        }
    }

    @Composable
    private fun ControlTextButton(
        text: String,
        width: Dp,
        height: Dp,
        focusRequester: FocusRequester? = null,
        onFocusChanged: ((Boolean) -> Unit)? = null,
        onClick: () -> Unit,
        onLongClick: (() -> Unit)? = null
    ) {
        var focused by remember { mutableStateOf(false) }
        Box(
            Modifier
                .width(width)
                .height(height)
                // 默认无底，仅聚焦时显示背景与描边
                .then(if (focused) Modifier.background(focusedControlBg(), RoundedCornerShape(6.dp)) else Modifier)
                .then(if (focusRequester != null) Modifier.focusRequester(focusRequester) else Modifier)
                .polarisFocus(
                    shape = RoundedCornerShape(6.dp),
                    accent = Color.White,
                    // 片头/片尾按钮不放大，保证聚焦框高度与其他圆形按钮完全一致
                    scale = 1f,
                    onClick = onClick,
                    onLongClick = onLongClick,
                    onFocusChanged = { focused = it; onFocusChanged?.invoke(it) }
                ),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text,
                color = Color.White,
                // 片头/片尾时间与倍速文字同字号：16sp 会撑出 vs_45 按钮边界，聚焦框包不住
                fontSize = ts(CoreUiR.dimen.ts_12),
                fontWeight = FontWeight.Bold,
                maxLines = 1
            )
        }
    }

    /** 底部进度条：支持点击跳转与水平拖动，拖动期间仅预览时间、松手才提交 */
    @Composable
    private fun PlayerSeekBar(
        progress: Float,
        buffered: Float,
        enabled: Boolean,
        modifier: Modifier
    ) {
        val accent = MaterialTheme.colorScheme.primary
        var dragging by remember { mutableStateOf(false) }
        var dragFraction by remember { mutableFloatStateOf(0f) }
        val shown = if (dragging) dragFraction else progress
        Canvas(
            modifier
                .pointerInput(enabled) {
                    if (!enabled) return@pointerInput
                    detectTapGestures { offset ->
                        val fraction = (offset.x / size.width).coerceIn(0f, 1f)
                        onSeekCommit(fraction)
                    }
                }
                .pointerInput(enabled) {
                    if (!enabled) return@pointerInput
                    detectDragGestures(
                        onDragStart = { offset ->
                            dragging = true
                            dragFraction = (offset.x / size.width).coerceIn(0f, 1f)
                            onSeekStart()
                            onSeekPreview(dragFraction)
                        },
                        onDragEnd = {
                            dragging = false
                            onSeekCommit(dragFraction)
                        },
                        onDragCancel = {
                            dragging = false
                            onSeekCommit(dragFraction)
                        },
                        onDrag = { change, _ ->
                            dragFraction = (change.position.x / size.width).coerceIn(0f, 1f)
                            onSeekPreview(dragFraction)
                            change.consume()
                        }
                    )
                }
        ) {
            val cy = size.height / 2f
            val barH = 3.dp.toPx()
            val radius = androidx.compose.ui.geometry.CornerRadius(barH, barH)
            drawRoundRect(
                color = Color(0x66FFFFFF),
                topLeft = Offset(0f, cy - barH / 2f),
                size = Size(size.width, barH),
                cornerRadius = radius
            )
            drawRoundRect(
                color = Color(0x99FFFFFF),
                topLeft = Offset(0f, cy - barH / 2f),
                size = Size(size.width * buffered.coerceIn(0f, 1f), barH),
                cornerRadius = radius
            )
            drawRoundRect(
                color = accent,
                topLeft = Offset(0f, cy - barH / 2f),
                size = Size(size.width * shown.coerceIn(0f, 1f), barH),
                cornerRadius = radius
            )
            drawCircle(
                color = Color.White,
                radius = 6.dp.toPx(),
                center = Offset(size.width * shown.coerceIn(0f, 1f), cy)
            )
        }
    }

    private fun seekProgressFraction(): Float {
        val preview = seekPreviewMs
        if (preview >= 0 && durationUi > 0) {
            return (preview.toFloat() / durationUi).coerceIn(0f, 1f)
        }
        if (durationUi <= 0) return 0f
        return (positionUi.toFloat() / durationUi).coerceIn(0f, 1f)
    }

    private fun currentTimeText(): String {
        val preview = seekPreviewMs
        return stringForTime(if (preview >= 0) preview else positionUi)
    }

    private fun endTimeText(): String {
        val preview = seekPreviewMs
        val pos = if (preview >= 0) preview else positionUi
        val remainingMs = (durationUi - pos).coerceAtLeast(0L)
        val endTime = SimpleDateFormat("HH:mm:ss", Locale.getDefault())
            .format(Date(System.currentTimeMillis() + remainingMs))
        return if (playStateUi == PlayerConstants.STATE_PAUSED) {
            context.getString(CoreUiR.string.play_remaining_end, stringForTime(remainingMs), endTime)
        } else {
            context.getString(CoreUiR.string.play_ends_at, endTime)
        }
    }

    private fun onSeekStart() {
        isUserSeeking = true
        controlHandler.removeCallbacks(hideBottomRunnable)
    }

    private fun onSeekPreview(fraction: Float) {
        if (durationUi <= 0) return
        seekPreviewMs = (durationUi * fraction).toLong()
    }

    private fun onSeekCommit(fraction: Float) {
        isUserSeeking = false
        seekPreviewMs = -1L
        if (durationUi > 0) {
            val target = (durationUi * fraction.coerceIn(0f, 1f)).toLong()
            listener?.onSeekTo(target)
        }
        restartAutoHide()
    }
}

/**
 * 屏显层宿主。
 *
 * 该层与播放器弹幕同处一个父容器、只负责展示，不参与触摸：
 * 若事件被它消费，画面顶部区域将无法唤出控制栏。
 */
private class ScreenDisplayHost(context: Context) : FrameLayout(context) {
    override fun dispatchTouchEvent(ev: MotionEvent): Boolean = false

    override fun onTouchEvent(ev: MotionEvent): Boolean = false
}
