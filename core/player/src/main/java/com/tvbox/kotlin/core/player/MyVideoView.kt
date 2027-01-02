package com.tvbox.kotlin.core.player

import android.app.ActivityManager
import android.content.Context
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.Point
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.util.AttributeSet
import android.view.Gravity
import android.view.PixelCopy
import android.view.SurfaceHolder
import android.view.SurfaceView
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.ImageView
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.Effect
import androidx.media3.common.Format
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.Tracks
import androidx.media3.common.VideoSize
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.trackselection.DefaultTrackSelector
import com.tvbox.kotlin.core.common.util.StorageDriveType
import com.tvbox.kotlin.core.player.danmaku.DanmakuView
import com.tvbox.kotlin.core.player.effect.anime4k.Anime4kEffects
import com.tvbox.kotlin.core.player.effect.anime4k.Anime4kSettings
import com.tvbox.kotlin.core.player.effect.anime4k.Anime4kStatus
import com.tvbox.kotlin.core.player.effect.anime4k.EffectCanvas
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Media3 直控播放视图。
 *
 * 内部持有 [ExoPlayer]，自绘 Surface/Texture 渲染层，生命周期回调统一映射为
 * [PlayerConstants.STATE_*] 状态机并对外暴露监听；控制层与音频面板由宿主注入。
 * 对外 API 保持原有封装形式，业务层无需感知内核实现。
 */
class MyVideoView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : FrameLayout(context, attrs, defStyleAttr) {

    /** 当前播放状态（沿用 [PlayerConstants.STATE_*] 常量语义） */
    var playState: Int = PlayerConstants.STATE_IDLE
        private set

    //region 事件监听（播放器生命周期回调，由业务层转发给控制器）
    /** 播放状态变化回调 */
    var onPlayStateChange: ((Int) -> Unit)? = null
    /** 进度回调 (duration, position) */
    var onProgressChange: ((Long, Long) -> Unit)? = null
    /** 缓冲进度回调（百分比 0-100，-1 表示内核不支持） */
    var onBufferedChange: ((Int) -> Unit)? = null
    /** 实时网速回调（KB/s） */
    var onNetSpeedChange: ((Long) -> Unit)? = null
    /** 准备完成回调 */
    var onPreparedListener: (() -> Unit)? = null
    /** 播放完成回调 */
    var onCompletionListener: (() -> Unit)? = null
    /** 播放出错回调 (code, extra) */
    var onErrorListener: ((Int, Int) -> Unit)? = null
    /** 视频尺寸变化回调 (width, height) */
    var onVideoSizeChangedListener: ((Int, Int) -> Unit)? = null
    //endregion

    /** 是否纯音频播放（音频文件或媒体流无视频轨），宿主据此切换音频模式 UI */
    var audioOnly = false
        private set

    /** 纯音频模式变化回调（检测到/手动切换时触发） */
    var onAudioModeChanged: ((Boolean) -> Unit)? = null

    /** 暂停位置（毫秒）：恢复播放时位置失效的兜底来源 */
    private var pausedPosition = 0L

    /** 当前播放请求头 */
    var headers: Map<String, String> = emptyMap()
        private set

    //region 内核与渲染层
    /** 直控 ExoPlayer（未创建时为 null） */
    var exoPlayer: ExoPlayer? = null
        private set

    /** 轨道选择器：业务层做音轨/视轨/字幕切换 */
    var trackSelector: DefaultTrackSelector? = null
        private set

    /**
     * 画面增强效果链（如 Anime4K）。
     * Media3 在 prepare 时构建效果管线，须在每次开始播放前设置，播放中变更不生效。
     */
    var videoEffects: List<Effect> = emptyList()
        set(value) {
            field = value
            // 画面比例依赖 GL 链，直出时同步关闭设置入口
            PictureScaleAvailability.available = value.isNotEmpty()
        }

    /** 当前媒体视频轨是否为 10bit HDR（轨道变化时更新） */
    private var tenBitHdrTracks = false

    /** 效果链是否因 10bit HDR 被主动摘除：仅在已摘链时放行开关才需要重新装配 */
    private var effectsSuppressedByHdr = false

    private var currentUrl: String? = null
    private var overrideExtension: String? = null

    /** 当前是否为直播流：直播与点播使用不同的缓冲目标，直播偏低延迟、点播偏高容错 */
    var isLiveStream: Boolean = false

    /** 渲染宿主：承载画面层与过渡快照 */
    private val renderHost: FrameLayout

    /** 画面层容器：布局尺寸即显示矩形，缓冲内容由合成器缩放到该矩形 */
    private val ratioLayout: FrameLayout

    /**
     * 画面比例模式：适应时画面层取片源比例，其余模式铺满宿主，
     * 由效果链末端完成裁切或拉伸。
     */
    var pictureScaleMode: PictureScaleMode = PictureScaleMode.Fit
        private set

    private var surfaceView: SurfaceView? = null

    /**
     * 固定渲染分辨率（效果画布与 Surface 缓冲尺寸）：只随片源、比例模式或物理屏幕变化，
     * 宿主尺寸变化只改显示矩形，不重分配 Surface、不重建效果链。
     */
    private var renderWidth = 0
    private var renderHeight = 0

    /** 最近一次有效视频尺寸：内核与轨道信息尚未刷新时的兜底来源 */
    private var lastVideoWidth = 0
    private var lastVideoHeight = 0

    /** 物理显示区域长短边缓存：尺寸只随屏幕配置变化，避免每次测量都查窗口服务 */
    private var realDisplayLongSide = 0
    private var realDisplayShortSide = 0

    /**
     * 从轨道信息与内核同步片源尺寸：部分管线路径不会触发 onVideoSizeChanged，
     * 尺寸缺失会让画面比例退回铺满宿主，旋转后出现非等比拉伸。
     */
    private fun syncVideoMetrics(tracks: Tracks? = null): Boolean {
        var width = 0
        var height = 0
        var par = 1f
        val format = (tracks ?: exoPlayer?.currentTracks)?.groups
            ?.asSequence()
            ?.filter { it.type == C.TRACK_TYPE_VIDEO }
            ?.flatMap { group -> (0 until group.length).asSequence().map { group.getTrackFormat(it) } }
            ?.firstOrNull { it.width > 0 && it.height > 0 }
        val size = exoPlayer?.videoSize
        if (format != null) {
            width = format.width
            height = format.height
            par = format.pixelWidthHeightRatio.takeIf { it > 0f } ?: 1f
        } else if (size != null && size.width > 0 && size.height > 0) {
            width = size.width
            height = size.height
            par = size.pixelWidthHeightRatio.takeIf { it > 0f } ?: 1f
        }
        if (width <= 0 || height <= 0) return false
        lastVideoWidth = width
        lastVideoHeight = height
        if (PictureScaleSettings.videoWidth() == width &&
            PictureScaleSettings.videoHeight() == height &&
            PictureScaleSettings.pixelWidthHeightRatio() == par
        ) {
            return false
        }
        PictureScaleSettings.updateVideo(width, height, par)
        return true
    }

    /** 过渡快照：重建渲染目标期间顶替显示，遮住黑场或局部残缺 */
    private var snapshotView: ImageView? = null
    private var snapshotBitmap: Bitmap? = null

    private val speedMeter = NetworkSpeedMeter()
    private var mSpeed: Float = 1f
    //endregion

    /** 弹幕视图（手动同步 seek/pause/resume/release） */
    private var danmuView: DanmakuView? = null

    /** 外部挂载的控制层 */
    private var mController: View? = null

    /** 屏显层：位于弹幕之下、画面之上 */
    private var screenDisplay: View? = null

    /** 音频模式面板（宿主注入：波形/歌词层），仅在纯音频模式显示 */
    private var audioPanel: View? = null

    /** 音频模式兜底检测任务：准备完成后延迟确认无视频轨 */
    private var audioCheckRunnable: Runnable? = null

    /** 首次 READY 是否已通知（区分首帧准备与后续重新缓冲） */
    private var preparedNotified = false

    /** seek 目标（毫秒）：异步跳转/重新缓冲期间进度上报用目标值修正 */
    private var lastSeekTarget = -1L
    private var seekPending = false

    private val mainHandler = Handler(Looper.getMainLooper())

    /** 效果链重配窗口：期间没有画面输出，由快照顶替 */
    private var effectsRebuilding = false

    /** 快照兜底撤下任务 */
    private val snapshotDismissRunnable = Runnable { hideSnapshot() }

    /** 上一次进度采样的播放位置与连续未推进次数：缓冲抑制下内核 isPlaying 为 false 但画面仍在推进 */
    private var lastProgressSamplePos = -1L
    private var progressStalledSamples = 0

    private val progressRunnable = object : Runnable {
        override fun run() {
            // 网速独立于播放进度刷新：加载/缓冲阶段也能拿到实时速率
            onNetSpeedChange?.invoke(speedMeter.sample())
            if (playState != PlayerConstants.STATE_IDLE &&
                playState != PlayerConstants.STATE_ERROR &&
                playState != PlayerConstants.STATE_PREPARING
            ) {
                val dur = duration.toLong()
                val rawPos = currentPosition
                // seek 未完成（重新缓冲）时用目标值覆盖，内核追上或目标超时长后解除
                val pos = if (seekPending && rawPos < lastSeekTarget && lastSeekTarget <= dur) {
                    lastSeekTarget
                } else {
                    rawPos
                }
                if (rawPos >= lastSeekTarget || lastSeekTarget > dur) {
                    seekPending = false
                }
                // 位置是否仍在变化（含回退 seek）+ 内核自报在播共同判定：
                // 低端设备进度上报颗粒度粗时连续多次采样可能读到同一位置，不能据此认定画面停住
                if (rawPos != lastProgressSamplePos || isPlaying) {
                    progressStalledSamples = 0
                } else {
                    progressStalledSamples = (progressStalledSamples + 1).coerceAtMost(3)
                }
                lastProgressSamplePos = rawPos
                val advance = shouldAdvanceDanmuClock()
                // 持续播放时保持时钟连续，仅基准未建立、推进状态变化或偏差超阈值时重设
                val needRefreshClock = danmuClockBaseUptimeNanos == 0L ||
                    danmuClockPlaying != advance ||
                    abs(danmuClockPosition() - pos.toDouble()) > DANMU_CLOCK_DRIFT_TOLERANCE_MS
                if (needRefreshClock) refreshDanmuClock(pos, advance)
                onProgressChange?.invoke(dur, pos)
                onBufferedChange?.invoke(bufferedPercent())
            }
            mainHandler.postDelayed(this, PROGRESS_REFRESH_INTERVAL)
        }
    }

    init {
        // 播放视图无需焦点，按键完全由外部控制层处理
        isFocusable = false
        isFocusableInTouchMode = false

        renderHost = FrameLayout(context).apply {
            layoutParams = LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT)
            // 未出画面/切台重建期间保持黑底，避免透出宿主背景或残留上一路画面
            setBackgroundColor(android.graphics.Color.BLACK)
        }
        // 画面层按显示矩形居中于宿主
        ratioLayout = FrameLayout(context).apply {
            layoutParams = LayoutParams(
                LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT, Gravity.CENTER
            )
        }
        renderHost.addView(ratioLayout)
        addView(renderHost)
        buildRenderView()
        PictureScaleSettings.load(context)
        pictureScaleMode = PictureScaleSettings.current()
        applyPictureScaleLayout(refreshEffects = false)
    }

    //region 内核创建与渲染层装配
    private fun ensurePlayer(): ExoPlayer {
        exoPlayer?.let { return it }
        // 轨道选择参数：能力保守时仍允许超限选择（避免全片无轨被拒），
        // 关闭多路自适应（电视端单路自适应更稳，且避免跨渲染器切轨失败）
        val selector = DefaultTrackSelector(context).apply {
            setParameters(
                buildUponParameters()
                    .setExceedVideoConstraintsIfNecessary(true)
                    .setExceedAudioConstraintsIfNecessary(true)
                    .setAllowMultipleAdaptiveSelections(false)
            )
        }
        val player = ExoPlayer.Builder(context, EngineRenderersFactory(context))
            .setTrackSelector(selector)
            .setLoadControl(buildLoadControl(isLiveStream))
            .build()
        // 音频焦点交由内核处理；耳机拔出自动暂停
        player.setAudioAttributes(AudioAttributes.DEFAULT, true)
        player.setHandleAudioBecomingNoisy(true)
        player.addListener(playerListener)
        exoPlayer = player
        trackSelector = selector
        bindRenderView(player)
        player.setPlaybackSpeed(mSpeed)
        return player
    }

    private fun bindRenderView(player: ExoPlayer) {
        surfaceView?.let { player.setVideoSurfaceView(it) }
    }

    /**
     * 缓冲策略：
     * - 点播：预读目标 50 秒吸收带宽抖动，同时用字节上限约束真实内存占用；
     *   回退缓冲需覆盖单步快退步长并保留关键帧，回拖后可直接解码；
     * - 直播：压低缓冲目标（5~20 秒）保证实时性，不保留回退缓冲。
     */
    private fun buildLoadControl(live: Boolean): DefaultLoadControl {
        val builder = DefaultLoadControl.Builder()
            .setPrioritizeTimeOverSizeThresholds(true)
        if (live) {
            return builder.setBufferDurationsMs(5_000, 20_000, 1_000, 3_000)
                .setBackBuffer(0, false)
                .build()
        }
        // 时间优先下字节上限只在预读时长填满后才生效，低配设备必须同步缩短预读目标，
        // 否则 160MB 上限挡不住 50 秒 4K 高码率数据
        val lowRam = isLowRamDevice()
        val bufferTargetMs = if (lowRam) 30_000 else 50_000
        val targetBufferBytes = (if (lowRam) 160 else 256) * 1024 * 1024
        // 回退缓冲须大于 10 秒单步快退并保留关键帧，回拖后可立即解码
        return builder.setBufferDurationsMs(bufferTargetMs, bufferTargetMs, 2_500, 5_000)
            .setTargetBufferBytes(targetBufferBytes)
            .setBackBuffer(15_000, true)
            .build()
    }

    /**
     * 低内存设备判定：系统低内存标记或物理内存不足 1.5GB。
     * 电视内存分布以 2GB 与 4GB 为主，仅 1GB 设备算低配；
     * 2GB 设备可用内存约 1.8GB，必须走普通档，否则预读与回退缓冲会一起缩水。
     */
    private fun isLowRamDevice(): Boolean {
        val manager = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager ?: return false
        if (manager.isLowRamDevice) return true
        val info = ActivityManager.MemoryInfo()
        manager.getMemoryInfo(info)
        return info.totalMem in 1L..(1536L * 1024 * 1024)
    }

    private fun buildRenderView() {
        ratioLayout.removeAllViews()
        // 快照层随画面层一并移除，引用同步置空（位图保留供下次冻结复用）
        snapshotView = null
        surfaceView = null
        val view = SurfaceView(context)
        view.holder.addCallback(object : SurfaceHolder.Callback {
            override fun surfaceCreated(holder: SurfaceHolder) {
                fixSurfaceSize(holder)
            }

            override fun surfaceChanged(holder: SurfaceHolder, format: Int, width: Int, height: Int) = Unit

            override fun surfaceDestroyed(holder: SurfaceHolder) = Unit
        })
        ratioLayout.addView(view, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        surfaceView = view
        exoPlayer?.let { bindRenderView(it) }
        ratioLayout.requestLayout()
        // 新建的画面层需要一次完整的 layout/draw 才会真正上屏；
        // 若宿主尺寸同时在变化，可能停留在黑屏直到用户操作触发重绘
        renderHost.post {
            renderHost.requestLayout()
            ratioLayout.requestLayout()
            renderHost.invalidate()
        }
    }

    /**
     * 固定 Surface 缓冲尺寸为渲染分辨率：窗口尺寸变化时缓冲不重分配，
     * 由系统合成器把缓冲缩放到画面层显示矩形。
     */
    private fun fixSurfaceSize(holder: SurfaceHolder) {
        if (renderWidth <= 0 || renderHeight <= 0) return
        runCatching { holder.setFixedSize(renderWidth, renderHeight) }
    }

    private fun applySurfaceFixedSize() {
        surfaceView?.holder?.takeIf { it.surface?.isValid == true }?.let { fixSurfaceSize(it) }
    }

    //region 画面比例
    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val hostWidth = if (MeasureSpec.getMode(widthMeasureSpec) == MeasureSpec.EXACTLY) {
            MeasureSpec.getSize(widthMeasureSpec)
        } else {
            width
        }
        val hostHeight = if (MeasureSpec.getMode(heightMeasureSpec) == MeasureSpec.EXACTLY) {
            MeasureSpec.getSize(heightMeasureSpec)
        } else {
            height
        }
        // 宿主尺寸变化当帧即更新显示矩形，避免先按上一帧几何绘制一帧
        applyPictureScaleLayout(hostWidth, hostHeight)
        super.onMeasure(widthMeasureSpec, heightMeasureSpec)
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        applyPictureScaleLayout(w, h)
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        // 分辨率切换/显示大小调整会改变物理显示区域，需重算固定渲染画布
        realDisplayLongSide = 0
        realDisplayShortSide = 0
        applyPictureScaleLayout()
    }

    /**
     * 渲染分辨率与显示矩形分别由物理屏幕、宿主尺寸决定：
     * 渲染分辨率播放期间保持恒定，宿主尺寸变化只更新显示矩形与逐帧几何参数。
     */
    private fun applyPictureScaleLayout(
        hostWidth: Int = width,
        hostHeight: Int = height,
        refreshEffects: Boolean = true,
    ) {
        val (rw, rh) = resolveRenderSize()
        val renderSizeChanged = rw != renderWidth || rh != renderHeight
        if (renderSizeChanged) {
            // 渲染分辨率变化会重建效果链，先抓帧顶替重建窗口；直出与换源无需抓帧
            if (refreshEffects && renderWidth > 0 && videoEffects.isNotEmpty()) captureSnapshot()
            renderWidth = rw
            renderHeight = rh
            EffectCanvas.set(rw, rh)
            applySurfaceFixedSize()
        }
        val (displayWidth, displayHeight) = resolveDisplayRect(hostWidth, hostHeight)
        if (PictureScaleSettings.displayWidth() != displayWidth ||
            PictureScaleSettings.displayHeight() != displayHeight
        ) {
            PictureScaleSettings.updateDisplaySize(displayWidth, displayHeight)
        }
        val lp = ratioLayout.layoutParams as? LayoutParams
        if (lp != null) {
            val targetWidth = if (displayWidth > 0 && displayHeight > 0) displayWidth else LayoutParams.MATCH_PARENT
            val targetHeight = if (displayWidth > 0 && displayHeight > 0) displayHeight else LayoutParams.MATCH_PARENT
            if (lp.width != targetWidth || lp.height != targetHeight) {
                lp.width = targetWidth
                lp.height = targetHeight
                ratioLayout.layoutParams = lp
            }
        }
        if (renderSizeChanged && refreshEffects) {
            scheduleEffectsRefresh(force = true, pausedRedraw = true)
        }
    }

    /**
     * 渲染分辨率：取物理显示区域的长边与短边，横竖屏保持一致。
     * 适应模式按片源比例内接该尺寸，其余模式取整块显示区域作为恒定画布。
     */
    private fun resolveRenderSize(): Pair<Int, Int> {
        val (longSide, shortSide) = realDisplaySize()
        val ratio = fitAspectRatio()
        if (ratio <= 0f) return longSide to shortSide
        return if (ratio >= longSide.toFloat() / shortSide) {
            longSide to (longSide / ratio).roundToInt().coerceAtLeast(1)
        } else {
            (shortSide * ratio).roundToInt().coerceAtLeast(1) to shortSide
        }
    }

    /** 物理显示区域长短边：真实屏幕分辨率，不受系统栏、沉浸式状态与窗口尺寸影响 */
    private fun realDisplaySize(): Pair<Int, Int> {
        if (realDisplayLongSide > 0 && realDisplayShortSide > 0) {
            return realDisplayLongSide to realDisplayShortSide
        }
        val point = Point()
        runCatching {
            val windowManager = context.getSystemService(Context.WINDOW_SERVICE) as? WindowManager
            if (windowManager != null) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    val bounds = windowManager.maximumWindowMetrics.bounds
                    if (!bounds.isEmpty) point.set(bounds.width(), bounds.height())
                } else {
                    @Suppress("DEPRECATION")
                    windowManager.defaultDisplay?.getRealSize(point)
                }
            }
        }
        var widthPx = point.x
        var heightPx = point.y
        if (widthPx <= 0 || heightPx <= 0) {
            val metrics = context.resources.displayMetrics
            widthPx = metrics.widthPixels
            heightPx = metrics.heightPixels
        }
        realDisplayLongSide = maxOf(widthPx, heightPx).coerceAtLeast(1)
        realDisplayShortSide = minOf(widthPx, heightPx).coerceAtLeast(1)
        return realDisplayLongSide to realDisplayShortSide
    }

    /** 适应模式下的片源显示比例（含非方形像素修正）；其他模式或尺寸未知返回 0 */
    private fun fitAspectRatio(): Float {
        if (pictureScaleMode != PictureScaleMode.Fit) return 0f
        val videoWidth = PictureScaleSettings.videoWidth()
        val videoHeight = PictureScaleSettings.videoHeight()
        if (videoWidth <= 0 || videoHeight <= 0) return 0f
        return videoWidth * PictureScaleSettings.pixelWidthHeightRatio() / videoHeight
    }

    /** 画面层显示矩形：适应模式按渲染缓冲比例内接宿主，其余模式铺满宿主 */
    private fun resolveDisplayRect(hostWidth: Int, hostHeight: Int): Pair<Int, Int> {
        if (hostWidth <= 0 || hostHeight <= 0) return 0 to 0
        val ratio = fitAspectRatio()
        if (ratio <= 0f) return hostWidth to hostHeight
        // 使用渲染缓冲的实际比例，避免独立取整造成显示矩形与缓冲比例微小偏差
        val displayRatio = if (renderWidth > 0 && renderHeight > 0) {
            renderWidth.toFloat() / renderHeight
        } else {
            ratio
        }
        return if (displayRatio >= hostWidth.toFloat() / hostHeight) {
            hostWidth to (hostWidth / displayRatio).roundToInt().coerceAtLeast(1)
        } else {
            (hostHeight * displayRatio).roundToInt().coerceAtLeast(1) to hostHeight
        }
    }

    /**
     * 抓一帧当前画面用于过渡遮盖。
     *
     * 重配效果链期间没有画面输出，播放态会黑一两帧；抓帧必须在画面仍正常时发起，
     * 故与尺寸变化、比例切换同时触发，而不是等到开始重建。
     */
    private fun captureSnapshot() {
        val view = surfaceView ?: return
        if (snapshotBitmap != null) return
        // 尚未出画面时抓帧只会拿到黑图，反会盖住重建后的正常画面
        if (playState == PlayerConstants.STATE_IDLE || playState == PlayerConstants.STATE_PREPARING) return
        // 按 Surface 实际缓冲尺寸抓帧，保证 PixelCopy 与缓冲一一对应
        val frame = view.holder.surfaceFrame
        val w = if (frame.width() > 0) frame.width() else view.width
        val h = if (frame.height() > 0) frame.height() else view.height
        if (w <= 0 || h <= 0) return
        val bitmap = runCatching { Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888) }.getOrNull() ?: return
        runCatching {
            PixelCopy.request(
                view.holder.surface,
                bitmap,
                { result ->
                    if (result == PixelCopy.SUCCESS) {
                        snapshotBitmap = bitmap
                        if (effectsRebuilding) showSnapshot()
                    } else {
                        bitmap.recycle()
                    }
                },
                mainHandler,
            )
        }.onFailure { bitmap.recycle() }
    }

    /** 显示快照：与画面层同一几何与缩放，视觉上完全贴合最后一帧 */
    private fun showSnapshot() {
        val bitmap = snapshotBitmap?.takeIf { !it.isRecycled } ?: return
        if (snapshotView != null) return
        val view = ImageView(context).apply {
            scaleType = ImageView.ScaleType.FIT_XY
            setImageBitmap(bitmap)
            layoutParams = LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT)
        }
        ratioLayout.addView(view)
        snapshotView = view
        // 兜底：个别机型不出首帧回调时，避免快照长期盖住画面
        mainHandler.removeCallbacks(snapshotDismissRunnable)
        mainHandler.postDelayed(snapshotDismissRunnable, SNAPSHOT_HOLD_MS)
    }

    /** 撤下快照并回收位图：新帧已出，或该帧已失去使用场景 */
    private fun hideSnapshot() {
        mainHandler.removeCallbacks(snapshotDismissRunnable)
        effectsRebuilding = false
        snapshotView?.let { ratioLayout.removeView(it) }
        snapshotView = null
        snapshotBitmap?.takeIf { !it.isRecycled }?.recycle()
        snapshotBitmap = null
    }

    /** 彻底释放快照位图（换源、释放视图时调用，避免残留旧片源画面与内存占用） */
    private fun releaseSnapshot() = hideSnapshot()

    /**
     * 切换画面比例：重排画面层后重建效果管线。
     * 画面比例依赖 GL 链，直出时入口由可用状态控制，不做降级处理。
     */
    fun setPictureScaleMode(mode: PictureScaleMode) {
        if (pictureScaleMode == mode) return
        val previous = pictureScaleMode
        pictureScaleMode = mode
        PictureScaleSettings.set(context, mode)
        // 比例模式决定渲染分辨率与显示目标，需重排后按新几何处理
        syncVideoMetrics()
        applyPictureScaleLayout(refreshEffects = false)
        if (previous == PictureScaleMode.Fit || mode == PictureScaleMode.Fit) {
            // 适应模式不插入比例 pass、输出尺寸也不同，进出适应必须重建链
            scheduleEffectsRefresh(force = true, pausedRedraw = true)
        } else {
            // 填充/拉伸/原始之间只差逐帧 uv，链结构不变，暂停态补一帧即可
            redrawPausedFrame()
        }
    }

    /**
     * 暂停态补一帧：链内容或画布变化后没有新帧进管线，按原位置重解当前帧触发重绘。
     *
     * 重配效果链会让内核短暂离开 READY，此时无法补帧，改为记下标记，
     * 等内核重新就绪后再补，否则画面会停在旧尺寸的缓冲上（只显示一块）。
     * 目标位置必须前移 1ms：同位置 seek 会被内核判定为位置未变而直接跳过，补帧等于空操作；
     * 1ms 不足一帧间隔，取到的仍是当前帧。
     */
    private fun redrawPausedFrame() {
        val player = exoPlayer ?: return
        if (videoEffects.isEmpty()) return
        if (player.isPlaying) return
        if (player.playbackState != Player.STATE_READY) {
            awaitingPausedRedraw = true
            return
        }
        awaitingPausedRedraw = false
        val position = player.currentPosition
        val duration = player.duration
        // 片尾前移会越界，此时画面本就停在最后一帧，无需补
        if (duration > 0 && position + 1 >= duration) return
        runCatching { player.seekTo(position + 1) }
    }

    /** 暂停态待补帧：重配效果链期间内核不就绪时置位 */
    private var awaitingPausedRedraw = false

    private var pendingPausedRedraw = false

    private val scaleEffectsRunnable = Runnable {
        val redraw = pendingPausedRedraw
        pendingPausedRedraw = false
        reapplyPictureScale(redraw)
    }

    /**
     * 重新下发效果链。
     *
     * 比例切换必然需要重发，否则旧链会继续按上一个模式裁切或拉伸；
     * 窗口尺寸变化同样需要重发：画布尺寸决定链输出尺寸与增强放大倍率。
     *
     * [pausedRedraw] 置 true 时暂停态补一帧，让当前画面按新链重绘（原位置 seek，不换帧）。
     */
    private fun scheduleEffectsRefresh(force: Boolean, pausedRedraw: Boolean = false) {
        if (videoEffects.isEmpty() || exoPlayer == null) return
        if (!force && pictureScaleMode == PictureScaleMode.Fit) return
        if (playState == PlayerConstants.STATE_IDLE || playState == PlayerConstants.STATE_PREPARING) {
            // 链在 prepare 前按上一轮画布装配，此时画布已变，就绪后补一次
            if (force) effectsRefreshPending = true
            return
        }
        mainHandler.removeCallbacks(scaleEffectsRunnable)
        if (pausedRedraw) pendingPausedRedraw = true
        // 重配期间没有画面输出，先用手上的快照顶住，避免播放中黑闪
        effectsRebuilding = true
        captureSnapshot()
        showSnapshot()
        mainHandler.postDelayed(scaleEffectsRunnable, SCALE_REBUILD_DELAY)
    }

    /** 内核未就绪时的待重建标记：就绪后按当时的渲染分辨率补一次 */
    private var effectsRefreshPending = false

    /**
     * 把重建后的效果链下发给渲染器。
     *
     * 效果链输出尺寸在 VideoFrameProcessor 配置阶段确定，比例或画布变化只需重建效果管线，
     * 不重载媒体源；[pausedRedraw] 为 true 时暂停态补一帧，让当前画面按新链重绘。
     */
    private fun reapplyPictureScale(pausedRedraw: Boolean = false) {
        val player = exoPlayer ?: return
        if (videoEffects.isEmpty()) return
        val effects = Anime4kEffects.build(context)
        videoEffects = effects
        if (runCatching { player.setVideoEffects(effects) }.isFailure) {
            // 下发失败不会再有新帧，立即撤下快照，避免长期挂一张静态图
            effectsRebuilding = false
            hideSnapshot()
            return
        }
        if (pausedRedraw) redrawPausedFrame()
    }

    /**
     * 重建内核：摘链等切换直出的变更无法用效果管线回退，
     * 只能重建内核实例并恢复到原播放位置。
     */
    private fun rebuildPlayer() {
        val player = exoPlayer ?: return
        val position = player.currentPosition
        val wasPlaying = player.playWhenReady
        player.removeListener(playerListener)
        player.release()
        exoPlayer = null
        startPlayLogic()
        exoPlayer?.let {
            if (position > 0) it.seekTo(position)
            if (!wasPlaying) it.pause()
        }
    }
    //endregion

    //region 播放器监听
    private val playerListener = object : Player.Listener {

        override fun onPlaybackStateChanged(playbackState: Int) {
            when (playbackState) {
                Player.STATE_BUFFERING -> {
                    if (playState == PlayerConstants.STATE_PAUSED) return
                    if (!preparedNotified) {
                        setPlayState(PlayerConstants.STATE_PREPARING)
                    } else {
                        setPlayState(PlayerConstants.STATE_BUFFERING)
                    }
                }
                Player.STATE_READY -> {
                    if (syncVideoMetrics()) applyPictureScaleLayout()
                    // 暂停态重配效果链后内核才回到就绪，此时补帧让当前画面按新画布重绘
                    if (awaitingPausedRedraw && exoPlayer?.isPlaying != true) redrawPausedFrame()
                    if (!preparedNotified) {
                        preparedNotified = true
                        onPreparedInternal()
                        if (effectsRefreshPending) {
                            effectsRefreshPending = false
                            // 首帧已出，按片源比例补一次重建，同时抓帧遮住重建窗口
                            captureSnapshot()
                            scheduleEffectsRefresh(force = true)
                        }
                    } else if (playState != PlayerConstants.STATE_PAUSED &&
                        playState != PlayerConstants.STATE_PLAYBACK_COMPLETED
                    ) {
                        setPlayState(PlayerConstants.STATE_PLAYING)
                    }
                }
                Player.STATE_ENDED -> {
                    pausedPosition = 0
                    setPlayState(PlayerConstants.STATE_PLAYBACK_COMPLETED)
                    onCompletionListener?.invoke()
                    danmuView?.release()
                }
            }
        }

        override fun onIsPlayingChanged(isPlaying: Boolean) {
            if (!preparedNotified) return
            if (isPlaying) {
                if (playState != PlayerConstants.STATE_PLAYING) {
                    setPlayState(PlayerConstants.STATE_PLAYING)
                }
            } else if (playState == PlayerConstants.STATE_PLAYING && exoPlayer?.playWhenReady == false) {
                setPlayState(PlayerConstants.STATE_PAUSED)
            }
            // 投屏等外部直接控制内核时不会走 pause()/resume()，这里按内核播放状态同步弹幕时钟与渲染，
            // 恢复时按视频位置重新同步，避免弹幕停在暂停点或持续走钟导致错位
            // 判定取"内核在播或画面仍在推进"：缓冲/音频焦点抑制下内核 isPlaying 为 false，
            // 若直接按 isPlaying 暂停渲染，弹幕会一直停到下一次状态变化（偶发卡住的主要来源）
            val advance = shouldAdvanceDanmuClock()
            refreshDanmuClock(playing = advance)
            if (haveDanmu()) {
                if (advance) {
                    danmuView?.resume()
                    // 仅校准时间基准：保留同屏弹幕，避免恢复播放时整屏弹幕重新入场
                    danmuView?.syncClock(currentPosition)
                    refreshDanmuClock(playing = true)
                } else {
                    danmuView?.pause()
                }
            }
        }

        override fun onRenderedFirstFrame() {
            // 内核已出画面：重建窗口结束，快照使命结束（含 Surface 重建后的首帧与暂停态补帧）
            effectsRebuilding = false
            hideSnapshot()
            if (playState != PlayerConstants.STATE_PAUSED) {
                setPlayState(PlayerConstants.STATE_PLAYING)
            }
            if (syncVideoMetrics()) applyPictureScaleLayout()
        }

        override fun onTracksChanged(tracks: Tracks) {
            if (syncVideoMetrics(tracks)) applyPictureScaleLayout()
            val hdr = isTenBitHdrTracks(tracks)
            val wasHdr = tenBitHdrTracks
            tenBitHdrTracks = hdr
            // HLS 自适应码率从 HDR 变体切回 SDR 时恢复被摘掉的效果链，避免增强长期失效；
            // 仅在确实存在视频轨时处理，防止轨道短暂为空导致的来回重建
            val hasVideo = tracks.groups.any { it.type == C.TRACK_TYPE_VIDEO }
            if (wasHdr && !hdr && effectsSuppressedByHdr && hasVideo) {
                // 从 HDR 变体切回 SDR：按「放行」恢复效果链
                applyHdrEffectPolicy(allow = true)
                return
            }
            // 10bit HDR 经 GL 处理时中间纹理为 16F，4K 下显存带宽翻倍，弱 GPU 直接掉帧；
            // 8bit HDR 带宽可接受，保留效果链；摘链后重建内核恢复解码器零拷贝直出。
            // 用户在画面页显式放行时保留效果链，GPU 负载由用户自行承担
            if (videoEffects.isEmpty() || !hdr || Anime4kSettings.hdrAllowed()) return
            videoEffects = emptyList()
            effectsSuppressedByHdr = true
            Anime4kStatus.onHdrSource()
            this@MyVideoView.post { rebuildPlayer() }
        }

        override fun onVideoSizeChanged(videoSize: VideoSize) {
            if (videoSize.width > 0 && videoSize.height > 0 && audioOnly) {
                setAudioMode(false)
            }
            // 回调参数代表新片源尺寸，优先于内核与轨道缓存
            val effective = this@MyVideoView.videoSize
            val width = videoSize.width.takeIf { it > 0 }
                ?: effective?.getOrNull(0)?.takeIf { it > 0 } ?: 0
            val height = videoSize.height.takeIf { it > 0 }
                ?: effective?.getOrNull(1)?.takeIf { it > 0 } ?: 0
            if (width > 0 && height > 0) {
                lastVideoWidth = width
                lastVideoHeight = height
                PictureScaleSettings.updateVideo(width, height, videoSize.pixelWidthHeightRatio)
                applyPictureScaleLayout()
            }
            onVideoSizeChangedListener?.invoke(width, height)
        }

        override fun onPlayerError(error: PlaybackException) {
            setPlayState(PlayerConstants.STATE_ERROR)
            onErrorListener?.invoke(error.errorCode, 0)
        }
    }

    /** 首次就绪：断点跳转、纯音频兜底检测 */
    private fun onPreparedInternal() {
        setPlayState(PlayerConstants.STATE_PREPARED)
        val player = exoPlayer
        if (player != null && player.playWhenReady && player.isPlaying) {
            setPlayState(PlayerConstants.STATE_PLAYING)
        }
        if (pendingStartPosition > 0) {
            seekTo(pendingStartPosition)
        }
        scheduleAudioModeCheck()
        onPreparedListener?.invoke()
    }
    //endregion

    //region 播放控制与兼容 API
    /** 设置播放地址与请求头，随后调用 [start] 开始播放 */
    fun setUrl(url: String, headers: Map<String, String>?) {
        // 切换播放目标时清除上一周期的断点/暂停位置残留
        pendingStartPosition = 0
        pausedPosition = 0
        lastSeekTarget = -1
        seekPending = false
        preparedNotified = false
        speedMeter.reset()
        setAudioMode(isAudioFileUrl(url))
        // 新片源重置弹幕时钟与推进采样，避免上一部片源的基准把弹幕时间轴拉到旧位置
        danmuClockBaseMs = 0L
        danmuClockBaseUptimeNanos = 0L
        danmuClockPlaying = false
        lastProgressSamplePos = -1L
        progressStalledSamples = 0
        // 新片源重新判定 HDR，避免沿用上一部片源的摘链状态
        tenBitHdrTracks = false
        effectsSuppressedByHdr = false
        effectsRefreshPending = false
        Anime4kStatus.resetHdrSource()
        // 换源到尺寸上报前先回退铺满，避免短暂沿用上一部的画面层比例
        lastVideoWidth = 0
        lastVideoHeight = 0
        PictureScaleSettings.updateVideo(0, 0, 1f)
        releaseSnapshot()
        applyPictureScaleLayout(refreshEffects = false)
        // 丢弃空值请求头（空头会被部分 CDN 拒绝）
        val filtered = headers
            ?.filter { !it.value.isNullOrBlank() }
            ?.takeIf { it.isNotEmpty() }
        this.headers = filtered ?: emptyMap()
        currentUrl = url
        overrideExtension = MediaSources.inferExtension(url, null)
        // 复用的播放器需停止并清空旧媒体源，避免下次 prepare 残留上一集
        exoPlayer?.apply {
            stop()
            clearMediaItems()
        }
        playState = PlayerConstants.STATE_IDLE
        // 重建渲染层：SurfaceView 会保留上一路最后一帧，
        // 切台时若只换媒体源会导致旧频道画面残留到新流首帧
        buildRenderView()
    }

    fun setUrl(url: String) = setUrl(url, null)

    /**
     * 设置播放地址并在准备完成后跳转到指定位置（断点续播）。
     * prepare 前 seekTo 会被内核丢弃，故记录待跳转位置到首次就绪时执行。
     */
    fun setUrl(url: String, headers: Map<String, String>?, startPosition: Long) {
        setUrl(url, headers)
        if (startPosition > 0) pendingStartPosition = startPosition
    }

    /** 准备完成后待跳转的起始位置（毫秒），仅本次播放有效 */
    private var pendingStartPosition = 0L

    /** 开始/继续播放 */
    fun start() {
        val player = exoPlayer
        if (player == null || playState == PlayerConstants.STATE_IDLE ||
            playState == PlayerConstants.STATE_ERROR ||
            playState == PlayerConstants.STATE_PLAYBACK_COMPLETED
        ) {
            if (pausedPosition > 0) pendingStartPosition = pausedPosition
            startPlayLogic()
        } else {
            player.play()
            setPlayState(PlayerConstants.STATE_PLAYING)
        }
    }

    /** 装配媒体源并开始准备（内部流程） */
    private fun startPlayLogic() {
        val url = currentUrl ?: return
        val player = ensurePlayer()
        preparedNotified = false
        setPlayState(PlayerConstants.STATE_PREPARING)
        player.setMediaSource(MediaSources.create(context, url, headers, overrideExtension))
        // 空列表不装配效果链，避免创建 GL 管线，保持解码器零拷贝直出
        if (videoEffects.isNotEmpty()) player.setVideoEffects(videoEffects)
        player.prepare()
        player.play()
    }

    /**
     * 视频轨是否需要直出（10bit 或 HDR）。
     *
     * 10bit 经 GL 处理时中间纹理为 16F，4K 下显存带宽翻倍，弱 GPU 直接掉帧。
     * 判定不再按 isTrackSupported 过滤：开启超限选择后，4K 10bit HDR 轨常被判不支持，
     * 过滤会让这类片源漏摘链，继续走 GL 管线掉帧。
     */
    private fun isTenBitHdrTracks(tracks: Tracks): Boolean {
        for (group in tracks.groups) {
            if (group.type != C.TRACK_TYPE_VIDEO) continue
            for (i in 0 until group.length) {
                if (isTenBitCodecFormat(group.getTrackFormat(i))) return true
            }
        }
        return false
    }

    /**
     * 单轨是否按 10bit HDR 处理：位深可解析时以位深为准，
     * 不可解析时按 HDR 传输函数、静态元数据与杜比视界兜底。
     */
    private fun isTenBitCodecFormat(format: Format): Boolean =
        parseTenBitDepth(format.codecs) ?: isHdrFormat(format)

    /**
     * HDR 识别：传输函数优先，其次静态元数据 + BT.2020 色域，最后杜比视界。
     * 部分容器（MKV/TS/HLS）只给到 hdrStaticInfo 或 DV 轨完全没有 colorInfo，
     * 只认 ST2084/HLG 会漏掉这类 4K HDR 片源。
     */
    private fun isHdrFormat(format: Format): Boolean {
        if (isDolbyVisionFormat(format)) return true
        val colorInfo = format.colorInfo ?: return false
        if (colorInfo.colorTransfer == C.COLOR_TRANSFER_ST2084 ||
            colorInfo.colorTransfer == C.COLOR_TRANSFER_HLG
        ) {
            return true
        }
        return colorInfo.hdrStaticInfo != null && colorInfo.colorSpace == C.COLOR_SPACE_BT2020
    }

    /** 杜比视界：以 MIME 判断；dvhe/dvh1 编码串已由位深解析直接判为 10bit */
    private fun isDolbyVisionFormat(format: Format): Boolean {
        val mime = format.sampleMimeType?.lowercase().orEmpty()
        return mime.contains("dovi") || mime.contains("dolby-vision")
    }

    /** 解析编解码串位深：true=10bit，false=8bit，null=无法判断（缺失或不可确定） */
    private fun parseTenBitDepth(codecs: String?): Boolean? {
        if (codecs.isNullOrEmpty()) return null
        val parts = codecs.split('.')
        return when {
            // RFC 6381：第二段为 profile_space(可省字母) + profile_idc，直接取首字符会误判为 8bit
            codecs.startsWith("hvc1", true) || codecs.startsWith("hev1", true) -> {
                val profile = parts.getOrNull(1)
                    ?.dropWhile { it.isLetter() }
                    ?.takeWhile { it.isDigit() }
                    ?.toIntOrNull()
                when (profile) {
                    2 -> true      // Main 10
                    1, 3 -> false  // Main / Main Still Picture
                    else -> null   // RExt 等位深不固定，交给 HDR 兜底
                }
            }
            codecs.startsWith("dvh1", true) || codecs.startsWith("dvhe", true) -> true
            codecs.startsWith("av01", true) ->
                parts.getOrNull(3)?.toIntOrNull()?.let { it >= 10 }
            // vp09.<profile>.<level>.<bitDepth>：位深在第四段，此前误取 level 恒判 10bit
            codecs.startsWith("vp09", true) ->
                parts.getOrNull(3)?.toIntOrNull()?.let { it >= 10 }
            else -> null
        }
    }

    /**
     * 应用「10bit HDR 画面增强」策略：摘链与恢复效果链都必须重建内核，
     * 已创建的 GL 管线无法在运行中切换直出，反之亦然。
     */
    private fun applyHdrEffectPolicy(allow: Boolean) {
        if (allow) {
            effectsSuppressedByHdr = false
            Anime4kStatus.resetHdrSource()
            videoEffects = Anime4kEffects.build(context)
        } else {
            effectsSuppressedByHdr = true
            videoEffects = emptyList()
            Anime4kStatus.onHdrSource()
        }
        post { rebuildPlayer() }
    }

    /** 用户切换「10bit HDR 画面增强」放行开关时，按偏好同步当前片源的效果链 */
    fun syncHdrEffectSetting() {
        if (!tenBitHdrTracks) return
        val allow = Anime4kSettings.hdrAllowed()
        // 已与偏好一致（未摘链且放行，或已摘链且未放行）时无需重建
        if (allow == !effectsSuppressedByHdr) return
        applyHdrEffectPolicy(allow)
    }

    fun pause() {
        val player = exoPlayer ?: return
        val position = player.currentPosition
        if (position > 0) pausedPosition = position
        player.pause()
        if (playState != PlayerConstants.STATE_IDLE && playState != PlayerConstants.STATE_ERROR) {
            setPlayState(PlayerConstants.STATE_PAUSED)
        }
        refreshDanmuClock(playing = false)
        if (haveDanmu()) danmuView?.pause()
    }

    fun resume() {
        val player = exoPlayer ?: return
        if (player.currentPosition <= 0 && pausedPosition > 0) {
            player.seekTo(pausedPosition)
        }
        player.play()
        setPlayState(PlayerConstants.STATE_PLAYING)
        refreshDanmuClock(playing = true)
        if (haveDanmu()) {
            // 暂停期间弹幕时钟已停走，恢复时校准基准即可，同屏弹幕继续按原轨迹播放
            danmuView?.resume()
            danmuView?.syncClock(currentPosition)
            refreshDanmuClock(playing = true)
        }
    }

    /** 跳转到指定位置并同步弹幕时钟 */
    fun seekTo(pos: Long) {
        val player = exoPlayer ?: return
        player.seekTo(pos)
        lastSeekTarget = pos
        seekPending = true
        if (playState == PlayerConstants.STATE_PAUSED) {
            pausedPosition = pos
        }
        // 手动 seek 到其他位置时断点目标失效（onPrepared 的断点 seek 除外）
        if (pendingStartPosition > 0 && pos != pendingStartPosition) {
            pendingStartPosition = 0
        }
        refreshDanmuClock(pos, shouldAdvanceDanmuClock())
        if (haveDanmu()) {
            danmuView?.seekTo(pos)
        }
    }

    /** 弹幕起始位置（毫秒）：断点 seek 异步完成前 currentPosition 仍是旧值，按断点目标启动 */
    fun danmuStartPosition(): Long {
        val current = currentPosition
        return if (pendingStartPosition > 0 && current < pendingStartPosition) {
            pendingStartPosition
        } else {
            current
        }
    }

    /** 当前播放位置（毫秒） */
    val currentPosition: Long get() = exoPlayer?.currentPosition?.coerceAtLeast(0) ?: 0

    /** 视频总时长（毫秒），未知返回 0 */
    val duration: Int
        get() {
            val d = exoPlayer?.duration ?: 0L
            return if (d == C.TIME_UNSET || d < 0) 0 else d.toInt()
        }

    /** 是否正在播放 */
    val isPlaying: Boolean get() = exoPlayer?.isPlaying ?: false

    /**
     * 视频尺寸 [宽, 高]，未就绪返回 null。
     * 部分设备解码器上报的 VideoSize 宽高为 0，此时回退到视频轨 Format 的宽高。
     */
    val videoSize: IntArray?
        get() {
            val size = exoPlayer?.videoSize
            if (size != null && size.width > 0 && size.height > 0) {
                return intArrayOf(size.width, size.height)
            }
            val format = exoPlayer?.currentTracks?.groups
                ?.firstOrNull { it.type == C.TRACK_TYPE_VIDEO && it.length > 0 }
                ?.getTrackFormat(0)
            return if (format != null && format.width > 0 && format.height > 0) {
                intArrayOf(format.width, format.height)
            } else if (lastVideoWidth > 0 && lastVideoHeight > 0) {
                intArrayOf(lastVideoWidth, lastVideoHeight)
            } else {
                null
            }
        }

    /** 实时网速（KB/s） */
    val tcpSpeed: Long get() = speedMeter.sample()

    /** 设置播放倍速 */
    fun setSpeed(speed: Float) {
        mSpeed = speed
        exoPlayer?.setPlaybackSpeed(speed)
        // 倍速变更：按当前真实位置重建弹幕时钟基准
        refreshDanmuClock(playing = shouldAdvanceDanmuClock())
    }

    fun getSpeed(): Float = mSpeed

    /** 挂载外部控制层（覆盖在渲染层之上，占满全屏） */
    fun setVideoController(controller: View?) {
        if (mController === controller) return
        mController?.let { removeView(it) }
        mController = controller
        if (controller != null) {
            addView(
                controller,
                LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT)
            )
        }
    }

    /**
     * 设置/切换纯音频模式（自动检测或用户手动切换）。
     * 切换时同步音频面板显隐并回调，供宿主收起弹幕/字幕等视频元素。
     */
    fun setAudioMode(mode: Boolean) {
        if (audioOnly == mode) return
        audioOnly = mode
        audioPanel?.visibility = if (mode) View.VISIBLE else View.GONE
        onAudioModeChanged?.invoke(mode)
    }

    /** 挂载音频模式面板（波形/歌名/歌词层）：插到渲染层与控制层之间，不遮挡控制栏 */
    fun setAudioPanel(panel: View?) {
        if (audioPanel === panel) return
        audioPanel?.let { removeView(it) }
        audioPanel = panel
        if (panel != null) {
            // 面板来自宿主布局根，先脱离原父容器再挂载，避免 "already has a parent"
            (panel.parent as? ViewGroup)?.removeView(panel)
            val lp = LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT)
            val controller = mController
            if (controller != null && indexOfChild(controller) > 0) {
                addView(panel, indexOfChild(controller).coerceAtLeast(0), lp)
            } else {
                addView(panel, lp)
            }
            panel.visibility = if (audioOnly) View.VISIBLE else View.GONE
        }
    }

    /** 释放播放器与弹幕资源，状态复位为 IDLE */
    fun release() {
        stopProgressLoop()
        mainHandler.removeCallbacks(scaleEffectsRunnable)
        releaseSnapshot()
        danmuView?.release()
        danmuClockBaseMs = 0L
        danmuClockBaseUptimeNanos = 0L
        danmuClockPlaying = false
        audioCheckRunnable?.let { mainHandler.removeCallbacks(it) }
        audioCheckRunnable = null
        audioOnly = false
        audioPanel?.visibility = View.GONE
        pausedPosition = 0
        pendingStartPosition = 0
        preparedNotified = false
        speedMeter.reset()
        exoPlayer?.let {
            it.removeListener(playerListener)
            it.release()
        }
        exoPlayer = null
        trackSelector = null
        playState = PlayerConstants.STATE_IDLE
        keepScreenOn = false
        setScreenOnWakeLock(false)
    }
    //endregion

    //region 屏幕常亮
    /** 播放期间的屏幕常亮锁（部分电视/盒子厂商屏保不识别窗口常亮标志，需电源锁兜底） */
    private var screenOnWakeLock: PowerManager.WakeLock? = null

    /**
     * 根据播放状态与窗口可见性刷新常亮：仅在前台可见且处于准备/缓冲/播放时保持屏幕常亮，
     * 暂停、出错、后台播放时释放，避免错误地阻止息屏。
     */
    private fun updateScreenOn() {
        val active = isShown && isAttachedToWindow && when (playState) {
            PlayerConstants.STATE_PREPARING,
            PlayerConstants.STATE_PREPARED,
            PlayerConstants.STATE_BUFFERING,
            PlayerConstants.STATE_PLAYING -> true
            else -> false
        }
        keepScreenOn = active
        setScreenOnWakeLock(active)
    }

    @Suppress("DEPRECATION")
    private fun setScreenOnWakeLock(hold: Boolean) {
        if (hold) {
            if (screenOnWakeLock?.isHeld == true) return
            val powerManager = context.getSystemService(Context.POWER_SERVICE) as? PowerManager ?: return
            runCatching {
                screenOnWakeLock = powerManager
                    .newWakeLock(PowerManager.SCREEN_BRIGHT_WAKE_LOCK, "TVBox:playback")
                    .apply { setReferenceCounted(false) }
                    .also { it.acquire() }
            }
        } else {
            runCatching { screenOnWakeLock?.takeIf { it.isHeld }?.release() }
            screenOnWakeLock = null
        }
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        updateScreenOn()
    }

    override fun onDetachedFromWindow() {
        super.onDetachedFromWindow()
        updateScreenOn()
    }

    override fun onWindowVisibilityChanged(visibility: Int) {
        super.onWindowVisibilityChanged(visibility)
        updateScreenOn()
    }
    //endregion

    //region 缓冲与音频模式检测
    /** 当前缓冲百分比（0-100），时长未知返回 -1 */
    private fun bufferedPercent(): Int {
        val player = exoPlayer ?: return -1
        val dur = player.duration
        if (dur <= 0 || dur == C.TIME_UNSET) return -1
        val buffered = (player.bufferedPosition * 100 / dur).toInt()
        return buffered.coerceIn(0, 100)
    }

    private fun scheduleAudioModeCheck() {
        audioCheckRunnable?.let { mainHandler.removeCallbacks(it) }
        if (audioOnly) return
        val r = Runnable {
            audioCheckRunnable = null
            if (!audioOnly &&
                (playState == PlayerConstants.STATE_PLAYING ||
                    playState == PlayerConstants.STATE_PREPARED)
            ) {
                if (hasNoVideoTrack()) setAudioMode(true)
            }
        }
        audioCheckRunnable = r
        mainHandler.postDelayed(r, AUDIO_MODE_CHECK_DELAY_MS)
    }

    /** 是否无视频轨道：有音频轨且无视频轨判定为纯音频 */
    private fun hasNoVideoTrack(): Boolean {
        val player = exoPlayer ?: return false
        var hasVideo = false
        var hasAudio = false
        for (group in player.currentTracks.groups) {
            when (group.type) {
                C.TRACK_TYPE_VIDEO -> hasVideo = true
                C.TRACK_TYPE_AUDIO -> hasAudio = true
            }
        }
        return hasAudio && !hasVideo
    }
    //endregion

    //region 弹幕集成（手动同步，DanmuView 由业务层创建）
    fun setDanmuView(view: DanmakuView) {
        danmuView = view
    }

    fun getDanmuView(): DanmakuView? = danmuView

    /**
     * 挂载屏显层。
     *
     * 屏显属于画面信息：主流播放器的弹幕会覆盖它，因此必须插在弹幕层之前；
     * 片名/分辨率/迷你暂停条仍留在控制层，弹幕不会遮挡。
     */
    fun setScreenDisplay(view: View?) {
        if (screenDisplay === view) return
        screenDisplay?.let { removeView(it) }
        screenDisplay = view
        if (view == null) return
        (view.parent as? ViewGroup)?.removeView(view)
        val anchor = danmuView?.let { indexOfChild(it) }?.takeIf { it >= 0 }
            ?: mController?.let { indexOfChild(it) }?.takeIf { it >= 0 }
            ?: childCount
        addView(
            view,
            anchor,
            LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT, Gravity.TOP)
        )
    }

    private fun haveDanmu(): Boolean = danmuView?.isPrepared == true

    /** 弹幕时钟基准：主线程采样，弹幕线程据此推算位置（Media3 禁止跨线程访问内核） */
    @Volatile
    private var danmuClockBaseMs = 0L

    @Volatile
    private var danmuClockBaseUptimeNanos = 0L

    @Volatile
    private var danmuClockPlaying = false

    /**
     * 播放位置推算（浮点毫秒），线程安全：以主线程最近一次采样为基准按倍速推进，未采样返回 0。
     * 使用纳秒时钟差分，避免高刷新率下逐帧推进被毫秒量化。
     */
    fun danmuClockPosition(): Double {
        if (danmuClockBaseUptimeNanos == 0L) return 0.0
        if (!danmuClockPlaying) return danmuClockBaseMs.toDouble()
        val elapsedMs = (System.nanoTime() - danmuClockBaseUptimeNanos) / 1_000_000.0
        return danmuClockBaseMs + elapsedMs * mSpeed
    }

    /**
     * 弹幕时钟是否应推进。
     *
     * 不能只看内核 isPlaying：网络抖动/音频焦点抑制时内核处于 BUFFERING，isPlaying 为 false，
     * 但画面与播放位置仍在推进，此时若冻结弹幕时钟并暂停渲染，弹幕会一直停在原处
     * （自愈虽能唤醒渲染，但时钟基准仍是冻结值，下一帧又被拉回，表现为偶发卡住）。
     * 因此以"内核在播，或未暂停且位置仍在推进"作为推进判据。
     */
    private fun shouldAdvanceDanmuClock(): Boolean =
        isPlaying || (playState != PlayerConstants.STATE_PAUSED && progressStalledSamples < DANMU_STALL_TOLERANCE)

    /** 弹幕时钟当前是否推进中（供加载时判定画面是否在推进） */
    val isDanmuClockRunning: Boolean get() = danmuClockPlaying

    /** 刷新弹幕时钟基准（需主线程） */
    private fun refreshDanmuClock(position: Long? = null, playing: Boolean) {
        if (Looper.myLooper() != Looper.getMainLooper()) return
        // 显式传入位置说明是 seek/恢复，基准必须无条件更新：
        // 若此处被状态判断拦下，弹幕时钟会停在旧位置，把时间轴反复拉回，游标被推到未来导致弹幕消失
        if (position == null &&
            (playState == PlayerConstants.STATE_IDLE || playState == PlayerConstants.STATE_PREPARING)
        ) {
            return
        }
        danmuClockBaseMs = position ?: currentPosition
        danmuClockBaseUptimeNanos = System.nanoTime()
        danmuClockPlaying = playing
    }
    //endregion

    //region 进度刷新
    fun startProgressLoop() {
        mainHandler.removeCallbacks(progressRunnable)
        mainHandler.post(progressRunnable)
    }

    fun stopProgressLoop() {
        mainHandler.removeCallbacks(progressRunnable)
    }
    //endregion

    private fun setPlayState(state: Int) {
        if (playState != state) {
            playState = state
            updateScreenOn()
            onPlayStateChange?.invoke(state)
        }
    }

    companion object {
        private const val PROGRESS_REFRESH_INTERVAL = 300L
        private const val AUDIO_MODE_CHECK_DELAY_MS = 500L

        /** 连续未推进的进度采样次数（每次 300ms）：达到即认定画面停住，不再推进弹幕时钟 */
        private const val DANMU_STALL_TOLERANCE = 2

        /** 弹幕时钟与播放器位置允许偏差（毫秒），超出才重设基准 */
        private const val DANMU_CLOCK_DRIFT_TOLERANCE_MS = 200L

        /** 过渡快照最长滞留时间：兜底避免个别机型不出首帧回调时快照常驻 */
        private const val SNAPSHOT_HOLD_MS = 800L

        /** 画面层尺寸变化后重建效果链的防抖延迟 */
        private const val SCALE_REBUILD_DELAY = 64L

        /** 判断 URL 是否为纯音频文件（按路径扩展名），query 与 fragment 参数不影响判定 */
        fun isAudioFileUrl(url: String): Boolean {
            val path = runCatching { Uri.parse(url).path }.getOrNull()
                ?: url.substringBefore('?').substringBefore('#')
            val fileName = path.substringAfterLast('/')
            return StorageDriveType.isAudioType(fileName.substringAfterLast('.', ""))
        }
    }
}
