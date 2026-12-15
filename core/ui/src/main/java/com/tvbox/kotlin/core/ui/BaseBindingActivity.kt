package com.tvbox.kotlin.core.ui

import android.annotation.TargetApi
import android.content.Context
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.Point
import android.graphics.drawable.BitmapDrawable
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import android.view.WindowManager
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.databinding.DataBindingUtil
import androidx.databinding.ViewDataBinding
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.tvbox.kotlin.core.common.AppConstants
import com.tvbox.kotlin.core.common.LOG
import com.tvbox.kotlin.core.common.util.AppPreferences
import com.tvbox.kotlin.core.common.util.LocaleHelper
import com.tvbox.kotlin.core.common.util.WallpaperManager
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.launch
import kotlin.math.max
import kotlin.math.min

/**
 * DataBinding Activity 基类，封装视图绑定与生命周期协程管理。
 * 负责把 mm 资源基准归一化到 1280×720 设计稿（与 Compose 侧折算一致）。
 */
abstract class BaseBindingActivity<T : ViewDataBinding> : AppCompatActivity() {

    protected lateinit var binding: T
        private set

    protected abstract val layoutId: Int

    companion object {
        /** 已确认有效的屏幕宽高比，<0 表示尚未就绪/异常（冷启动方向协商中） */
        @Volatile
        private var screenRatio = -100.0f

        /** 屏幕比例合法范围：1.0~4.0，超宽带鱼屏（>=4.0）改按高度基准 */
        private const val MIN_SCREEN_RATIO = 1.0f
        private const val MAX_SCREEN_RATIO = 4.0f

        /** recreate 最小间隔（毫秒）：方向/分辨率协商期间窗口尺寸反复抖动时，防抖避免重建循环 */
        private const val RECREATE_DEBOUNCE_MS = 1000L

        /** PiP 过渡期保护时长（毫秒）：进入/退出 PiP 后窗口尺寸过渡期内不触发重建 */
        private const val PIP_TRANSITION_GUARD_MS = 1500L

        /** 进程内 recreate 次数上限：超限后放弃重建，防止协商异常设备卡在启动页无法进入 */
        private const val RECREATE_MAX_TIMES = 4

        /** 上次重建时间（跨实例共享，recreate 后新实例沿用防抖窗口） */
        private var lastRecreateAt = 0L

        /** 进程内累计重建次数（跨实例共享，用于上限兜底） */
        private var recreateCount = 0
    }

    /**
     * 重建防抖与上限保护。
     * 部分设备冷启动方向协商/HDMI 分辨率抖动会导致 onConfigurationChanged 与
     * onWindowFocusChanged 反复触发 recreate，若不加约束会陷入重建死循环，
     * 表现为"卡启动无法进入界面"。
     */
    private fun requestRecreate() {
        if (isFinishing || isDestroyed) return
        if (recreateCount >= RECREATE_MAX_TIMES) return
        val now = SystemClock.uptimeMillis()
        if (now - lastRecreateAt < RECREATE_DEBOUNCE_MS) return
        lastRecreateAt = now
        recreateCount++
        binding.root.post {
            if (!isFinishing && !isDestroyed) recreate()
        }
    }

    /** 上次适配的物理屏幕长边/短边，用于检测 HDMI 分辨率切换（方向切换不变化） */
    private var lastMaxSide = -1
    private var lastMinSide = -1

    /** 画中画模式标志：PiP 中窗口尺寸变化属系统窗口管理（进入/缩放/退出），不触发配置变化重建 */
    private var pipActive = false

    /** PiP 过渡期（进入/退出）结束时间戳：期间窗口尺寸变化不触发重建 */
    private var pipTransitionUntil = 0L

    /**
     * 获取当前窗口物理尺寸（px）。应用全屏沉浸式绘制，取整块屏幕尺寸
     * （含刘海/虚拟按键区域）作为适配基准；异常时返回 null。
     */
    private fun currentWindowSize(): Pair<Int, Int>? {
        return try {
            val w: Int
            val h: Int
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                val bounds = windowManager.currentWindowMetrics.bounds
                w = bounds.width()
                h = bounds.height()
            } else {
                @Suppress("DEPRECATION")
                val point = Point().also { windowManager.defaultDisplay.getRealSize(it) }
                w = point.x
                h = point.y
            }
            if (w <= 0 || h <= 0) null else w to h
        } catch (_: Throwable) {
            // 窗口未就绪/ROM 差异导致查询失败时静默降级，避免异常刷屏阻塞主线程
            null
        }
    }

    /**
     * 计算屏幕长宽比（方向无关，长边/短边，1.0~4.0）。
     * 竖屏同样视为就绪，仅用于判断窗口尺寸是否合法（重建门控）。
     */
    private fun computeScreenRatio(): Float {
        val size = currentWindowSize() ?: return -1f
        val (w, h) = size
        if (w <= 0 || h <= 0) return -1f
        val ratio = max(w, h).toFloat() / min(w, h)
        return if (ratio in MIN_SCREEN_RATIO..MAX_SCREEN_RATIO) ratio else -1f
    }

    /** 刷新缓存的有效屏幕比例（仅在计算有效时写入），返回当前比例，-1 表示未就绪 */
    private fun refreshScreenRatio(): Float {
        val ratio = computeScreenRatio()
        if (ratio > 0) screenRatio = ratio
        return ratio
    }

    /**
     * 按 HOME_LOCALE 偏好应用语言环境，保证设置页切换语言后重建 Activity 即生效。
     * 英文必须用 "en"：空语言标签 Locale.forLanguageTag("") 在中文系统上会被忽略，
     * 导致资源仍按 values-zh 解析，切换英文无效果。
     */
    override fun attachBaseContext(newBase: Context) {
        val lang = try {
            if (AppPreferences.getShared(newBase).getInt(AppConstants.HOME_LOCALE, 0) == 0) "zh" else "en"
        } catch (_: Throwable) {
            "zh"
        }
        super.attachBaseContext(LocaleHelper.onAttach(newBase, lang))
    }

    /**
     * 隐藏系统状态栏（主题已全屏，Android 11+ 需关闭系统窗口适配延伸内容到刘海区）；
     * 应用壁纸/默认背景到窗口，避免透明 windowBackground 在页面切换时闪屏花屏。
     */
    override fun onResume() {
        super.onResume()
        hideSystemUI()
        changeWallpaper(force = false)
    }

    /** 窗口创建时即允许内容延伸到刘海/挖孔区域（沉浸式） */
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
                // 允许窗口越界绘制到系统栏区域，配合 setDecorFitsSystemWindows(false) 覆盖到刘海区；
                // 不要使用 FLAG_LAYOUT_NO_LIMITS：窗口尺寸会被固定在首次方向，旋转后仍按横屏排布
                lp.flags = lp.flags or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
                window.attributes = lp
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                WindowCompat.setDecorFitsSystemWindows(window, false)
            }
        } catch (_: Throwable) {
        }
    }

    /**
     * 系统栏策略：
     * - 横屏：隐藏状态栏与导航栏，符合 TV 全屏设计；
     * - 竖屏：保留透明沉浸式状态栏与底部导航栏，由 Compose 的 insets 做内容避让。
     */
    private fun hideSystemUI() {
        try {
            val landscape = resources.configuration.orientation ==
                android.content.res.Configuration.ORIENTATION_LANDSCAPE
            val controller = WindowCompat.getInsetsController(window, window.decorView)
            controller.systemBarsBehavior =
                WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            if (landscape) {
                // 关闭系统窗口适配，横屏内容延伸到刘海/挖孔区
                WindowCompat.setDecorFitsSystemWindows(window, false)
                controller.hide(WindowInsetsCompat.Type.statusBars())
                controller.hide(WindowInsetsCompat.Type.navigationBars())
            } else {
                controller.show(WindowInsetsCompat.Type.statusBars())
                controller.show(WindowInsetsCompat.Type.navigationBars())
            }
        } catch (_: Throwable) {
        }
    }

    /** 应用壁纸到窗口，无壁纸时使用默认背景；对外公开以便设置页更换壁纸后立即生效 */
    fun changeWallpaper(force: Boolean) {
        WallpaperManager.getInstance().loadWallpaper(this, force) { bitmap ->
            if (isFinishing || isDestroyed) return@loadWallpaper
            if (bitmap != null && !bitmap.isRecycled) {
                window.setBackgroundDrawable(BitmapDrawable(resources, bitmap))
            } else {
                window.setBackgroundDrawableResource(R.drawable.app_bg)
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        // 每次均尝试刷新有效比例：异常尺寸不写入缓存，避免首个 Activity 缓存错误比例
        refreshScreenRatio()
        val size = currentWindowSize()
        val maxSide = size?.let { max(it.first, it.second) } ?: -1
        val minSide = size?.let { min(it.first, it.second) } ?: -1
        if (maxSide > 0 && minSide > 0) {
            lastMaxSide = maxSide
            lastMinSide = minSide
        }
        applyThemePreference()
        super.onCreate(savedInstanceState)
        // 窗口创建即允许内容延伸到刘海/挖孔区域，早于内容布局，避免部分机型布局完成后不重排
        applyCutoutMode()
        binding = DataBindingUtil.setContentView(this, layoutId)
        binding.lifecycleOwner = this
        binding.executePendingBindings()
        initView(savedInstanceState)
        initData()
    }

    /** 窗口获得焦点时窗口尺寸已稳定：刷新屏幕比例。 */
    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (!hasFocus || isFinishing || isDestroyed) return
        // PiP 中窗口尺寸变化属系统窗口管理（进入/缩放/退出），不触发重建
        if (pipActive || isInPipMode()) return
        // 窗口未获得焦点时下发的系统栏请求会被系统丢弃，获焦后重新应用
        hideSystemUI()
    }

    /**
     * 方向切换后窗口尺寸变化，交给子类按需重排；
     * HDMI 分辨率切换（720p↔4k 等）由物理长/短边变化触发重建。
     */
    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        val now = SystemClock.uptimeMillis()
        if (pipActive || isInPipMode() || now < pipTransitionUntil) {
            // PiP 进入/退出期间窗口尺寸变化属系统窗口管理：
            // 跳过重建并同步基准尺寸，避免 PiP 退出后窗口恢复全屏被误判为物理尺寸变化而重建
            val size = currentWindowSize()
            size?.let {
                lastMaxSide = max(it.first, it.second)
                lastMinSide = min(it.first, it.second)
            }
            return
        }
        refreshScreenRatio()
        val size = currentWindowSize()
        val maxSide = size?.let { max(it.first, it.second) } ?: -1
        val minSide = size?.let { min(it.first, it.second) } ?: -1
        val physicalChanged = maxSide > 0 && minSide > 0 &&
            (maxSide != lastMaxSide || minSide != lastMinSide)
        if (physicalChanged) {
            lastMaxSide = maxSide
            lastMinSide = minSide
        }
        if (physicalChanged &&
            screenRatio in MIN_SCREEN_RATIO..MAX_SCREEN_RATIO && !isFinishing && !isDestroyed
        ) {
            requestRecreate()
        }
    }

    /** 画中画模式变化：更新标志并设置过渡期，期间窗口尺寸变化由 [onConfigurationChanged] 跳过重建 */
    @TargetApi(Build.VERSION_CODES.O)
    override fun onPictureInPictureModeChanged(isInPictureInPictureMode: Boolean, newConfig: Configuration) {
        super.onPictureInPictureModeChanged(isInPictureInPictureMode, newConfig)
        pipActive = isInPictureInPictureMode
        // 进入/退出 PiP 后窗口尺寸过渡期内不触发重建（避免界面/播放器被重建重载）
        pipTransitionUntil = SystemClock.uptimeMillis() + PIP_TRANSITION_GUARD_MS
    }

    /** 是否处于画中画模式（API 26+，低版本恒 false） */
    private fun isInPipMode(): Boolean =
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && isInPictureInPictureMode

    /**
     * 按用户主题偏好应用主题，缺省使用默认主题。
     * 必须在 super.onCreate() 之前调用，保证窗口与控件使用正确主题；
     * 各主题均继承 AppTheme.NoActionBar 并提供 color_theme，避免 colorAccent 引用链断裂。
     */
    private fun applyThemePreference() {
        try {
            // 主题固定为液态玻璃风格，不再读取多主题偏好
            setTheme(R.style.NetfxTheme)
        } catch (e: Throwable) {
            LOG.e("applyThemePreference", e)
        }
    }

    protected abstract fun initView(savedInstanceState: Bundle?)

    protected open fun initData() {}

    /** 在 STARTED 状态下收集 Flow，避免在 onStop 后仍处理事件 */
    protected fun <U> collectStarted(flow: Flow<U>, action: suspend (U) -> Unit) {
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) { flow.collect(action) }
        }
    }

    override fun onStop() {
        super.onStop()
        // 页面停止时恢复全局图片暂停标志：滚动中的页面切走（仅 onStop 未触发
        // RecyclerView detach）会残留 paused=true，导致新页面/返回后的图片请求全部
        // 挂起在 PauseInterceptor、只显示占位图，表现为"海报变成占位图且不滚动不恢复"
        ImageLoaderFactory.setPaused(false)
    }

    override fun onDestroy() {
        super.onDestroy()
        if (::binding.isInitialized) binding.unbind()
    }
}
