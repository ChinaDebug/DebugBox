package com.tvbox.kotlin.feature.detail.ui

import android.app.PendingIntent
import android.app.PictureInPictureParams
import android.app.RemoteAction
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.pm.ActivityInfo
import android.content.Intent
import android.graphics.drawable.Icon
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.util.Rational
import android.util.TypedValue
import android.view.KeyEvent
import android.view.ViewGroup
import android.widget.Toast
import com.tvbox.kotlin.core.ui.toast.PolarisToast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.viewinterop.AndroidView
import androidx.fragment.app.FragmentContainerView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.tvbox.kotlin.core.common.AppConstants
import com.tvbox.kotlin.core.common.LOG
import com.tvbox.kotlin.core.common.bean.VodInfo
import com.tvbox.kotlin.core.common.util.AppPreferences
import com.tvbox.kotlin.core.common.util.LocaleHelper
import com.tvbox.kotlin.core.common.util.RotationSupport
import com.tvbox.kotlin.core.design.theme.PolarisAccent
import com.tvbox.kotlin.core.design.theme.PolarisTheme
import com.tvbox.kotlin.core.design.window.ProvideWindowSize
import com.tvbox.kotlin.core.server.PlayService
import com.tvbox.kotlin.core.ui.R as uiR
import com.tvbox.kotlin.core.ui.dialog.DescDialog
import com.tvbox.kotlin.feature.detail.R
import com.tvbox.kotlin.feature.detail.ui.compose.DetailScreen
import com.tvbox.kotlin.feature.play.ui.PlayFragment
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * 详情页入口（Compose）。
 * 预览播放器仍由 [PlayFragment] 承载，通过 FragmentContainerView 注入 Compose 布局；
 * 全屏仅切换预览宿主尺寸，不重建 Fragment。
 */
@AndroidEntryPoint
class DetailActivity : AppCompatActivity() {

    @Inject
    lateinit var appPreferences: AppPreferences

    private val viewModel: DetailViewModel by viewModels()

    private var playFragment: PlayFragment? = null

    private val showPreview: Boolean by lazy {
        appPreferences.getBoolean(AppConstants.SHOW_PREVIEW, true)
    }

    private val fullScreenState = mutableStateOf(false)

    private var playSuccess = false
    private var previewPlayingFlag = ""
    private var previewPlayIndex = -1
    private var isPreviewPlaying = false
    private var previewVodInfo: VodInfo? = null
    private var initialPic: String? = null
    private var lastClickTime = 0L
    private var quickSearchDialog: QuickSearchDialog? = null

    private val mainHandler = Handler(Looper.getMainLooper())
    private var orientationRetry = 0
    private var posterPausedForExit = false

    /** 海报模式首次起播时视频尺寸尚未就绪，拿到后按片源方向校正一次全屏方向 */
    private val orientationRetryRunnable = object : Runnable {
        override fun run() {
            if (!fullScreenState.value) return
            val size = validVideoSize()
            if (size == null) {
                if (++orientationRetry < 20) mainHandler.postDelayed(this, 150)
                return
            }
            if (size.first < size.second &&
                requestedOrientation == ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE &&
                RotationSupport.isRotatable(this@DetailActivity)
            ) {
                RotationSupport.requestPortraitOrFallback(this@DetailActivity)
                playFragment?.vodController?.updateOrientationIcon(true)
            }
        }
    }

    private fun validVideoSize(): Pair<Int, Int>? {
        val size = playFragment?.mVideoView?.videoSize ?: return null
        if (size.size < 2 || size[0] <= 0 || size[1] <= 0) return null
        return size[0] to size[1]
    }

    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(LocaleHelper.onAttach(newBase))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        applyThemePreference()
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val accent = resolveAccentColor()

        // 海报模式同样复用详情页内播放器，点击播放/选集后直接进入全屏播放
        playFragment = PlayFragment().apply {
            playSuccessListener = { success -> playSuccess = success }
            episodeChangedListener = { flag, index -> onPreviewEpisodeChanged(flag, index) }
            sortChangedListener = { reverse, index -> viewModel.onPlayerSortChanged(reverse, index) }
        }

        setContent {
            val loadState by viewModel.loadState.collectAsStateWithLifecycle()
            val info by viewModel.vodInfo.collectAsStateWithLifecycle()
            val selectedFlag by viewModel.selectedFlag.collectAsStateWithLifecycle()
            val selectedEpisode by viewModel.selectedEpisode.collectAsStateWithLifecycle()
            val collected by viewModel.collected.collectAsStateWithLifecycle()
            val sortReversed by viewModel.sortReversed.collectAsStateWithLifecycle()
            val posterPic by viewModel.posterPic.collectAsStateWithLifecycle()

            ProvideWindowSize {
                PolarisTheme(accent = accent) {
                    BackHandler { handleBack() }

                    // 首次拿到播放列表时自动开始预览
                    LaunchedEffect(info?.id) {
                        val current = info ?: return@LaunchedEffect
                        if (showPreview && previewVodInfo == null && !current.isSeriesEmpty()) {
                            jumpToPlay()
                        }
                    }

                    LaunchedEffect(fullScreenState.value) {
                        val full = fullScreenState.value
                        playFragment?.setFullscreenMode(full)
                        // 小窗圆角由遮罩让出像素实现，渲染层始终跟随播放设置，切换窗口不重建
                        if (full) playFragment?.vodController?.hideBottom()
                    }

                    DetailScreen(
                        loadState = loadState,
                        info = info,
                        posterPic = posterPic,
                        selectedFlag = selectedFlag,
                        selectedEpisode = selectedEpisode,
                        collected = collected,
                        sortReversed = sortReversed,
                        showPreview = showPreview,
                        fullScreen = fullScreenState.value,
                        previewHost = { modifier -> PreviewHost(modifier) },
                        onToggleFullScreen = ::toggleFullPreview,
                        onBack = ::handleBack,
                        onToggleCollect = { viewModel.toggleCollect() },
                        onToggleSort = {
                            viewModel.toggleSort()
                            // 同步给已挂载的预览播放器，选集面板与详情页共用同一排序
                            viewModel.vodInfo.value?.let { playFragment?.updateVodInfo(it) }
                        },
                        onQuickSearch = { viewModel.vodInfo.value?.name?.let(::showQuickSearch) },
                        onPush = ::showPushDialog,
                        onShowDesc = ::showDescDialog,
                        onCopyUrl = ::copyPlayUrl,
                        onSelectFlag = { flag -> viewModel.selectFlag(flag) },
                        onSelectEpisode = ::selectEpisode,
                        onRetry = { viewModel.retry() },
                    )
                }
            }
        }

        observeEvents()
        initData()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        if (fullScreenState.value) {
            exitFullscreenOrientation()
            fullScreenState.value = false
        }
        mainHandler.removeCallbacks(orientationRetryRunnable)
        // singleTask 复用实例时需重置预览态并重新加载 pushed/mirrored 影片
        previewVodInfo = null
        previewPlayingFlag = ""
        previewPlayIndex = -1
        isPreviewPlaying = false
        playSuccess = false
        posterPausedForExit = false
        if (!showPreview) playFragment?.pausePlayback()
        initData()
    }

    override fun onStop() {
        super.onStop()
        saveVod()
    }

    override fun onDestroy() {
        mainHandler.removeCallbacks(orientationRetryRunnable)
        playFragment?.let { fragment ->
            fragment.clearHandlerMessages()
            if (fragment.isAdded) {
                supportFragmentManager.beginTransaction()
                    .remove(fragment)
                    .commitAllowingStateLoss()
            }
        }
        playFragment = null
        super.onDestroy()
    }

    private fun initData() {
        val vodId = intent.getStringExtra(EXTRA_VOD_ID) ?: intent.getStringExtra(EXTRA_LEGACY_ID)
        val sourceKey = intent.getStringExtra(EXTRA_SOURCE_KEY)
        initialPic = intent.getStringExtra(EXTRA_PIC)
        // 入口卡片透传的片名作为兜底：详情接口未返回名称时不再显示默认占位
        val initialName = intent.getStringExtra(EXTRA_NAME)
        viewModel.loadDetail(vodId ?: "", sourceKey ?: "", initialPic, initialName)
    }

    private fun observeEvents() {
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                launch {
                    viewModel.playEvent.collect { jumpToPlay() }
                }
                launch {
                    viewModel.toast.collect { showToast(it) }
                }
                launch {
                    viewModel.error.collect { showToast(it) }
                }
                launch {
                    viewModel.quickResults.collect { results -> quickSearchDialog?.setResults(results) }
                }
                launch {
                    viewModel.quickWords.collect { words -> quickSearchDialog?.setWords(words) }
                }
            }
        }
    }

    /** Compose 侧预览宿主：FragmentContainerView 由 Compose 布局驱动尺寸 */
    @androidx.compose.runtime.Composable
    private fun PreviewHost(modifier: Modifier) {
        val fragment = playFragment ?: return
        // 全屏播放时必须允许播放器子控件获取遥控焦点；小窗预览则屏蔽，避免抢占详情页按钮焦点
        val fullScreen = fullScreenState.value
        AndroidView(
            modifier = modifier,
            factory = { context ->
                FragmentContainerView(context).apply {
                    id = R.id.detail_preview_host
                    layoutParams = ViewGroup.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.MATCH_PARENT,
                    )
                    // 预览播放器不参与焦点体系，避免抢占遥控焦点导致页面按钮无法用 D-pad 导航
                    isFocusable = false
                    descendantFocusability = ViewGroup.FOCUS_BLOCK_DESCENDANTS
                    post {
                        if (isFinishing || isDestroyed) return@post
                        val fm = supportFragmentManager
                        if (fm.findFragmentById(id) == null && !fragment.isAdded) {
                            fm.beginTransaction().add(id, fragment).commitAllowingStateLoss()
                        }
                    }
                }
            },
            update = { host ->
                // 全屏：允许播放器控制层获取焦点；小窗：继续屏蔽，保持详情页导航不被抢占
                host.descendantFocusability = if (fullScreen) {
                    ViewGroup.FOCUS_AFTER_DESCENDANTS
                } else {
                    ViewGroup.FOCUS_BLOCK_DESCENDANTS
                }
            },
        )
    }

    private fun handleBack() {
        if (fullScreenState.value) {
            if (playFragment?.onBackPressed() == true) return
            toggleFullPreview()
        } else {
            if (playSuccess) saveVod()
            finish()
        }
    }

    private fun toggleFullPreview() {
        val target = !fullScreenState.value
        if (target) {
            if (playFragment == null) return
            // 海报模式首次点击播放：先加载当前选集，加载完成即进入全屏
            if (previewVodInfo == null) {
                jumpToPlay()
                return
            }
            enterFullscreenOrientation()
            fullScreenState.value = true
            if (posterPausedForExit) {
                posterPausedForExit = false
                playFragment?.resumePlayback()
            }
        } else {
            exitFullscreenOrientation()
            fullScreenState.value = false
            playFragment?.vodController?.hideBottom()
            if (!showPreview) {
                // 海报模式没有预览窗，退出全屏即暂停，避免后台有声无画
                posterPausedForExit = true
                playFragment?.pausePlayback()
            }
            if (previewPlayingFlag.isNotEmpty()) {
                val info = viewModel.vodInfo.value
                val absoluteIndex = info?.playEpisodeIndex ?: previewPlayIndex
                viewModel.syncPreviewEpisode(previewPlayingFlag, absoluteIndex)
            }
        }
    }

    /** 进入全屏：按视频画面比例决定横/竖屏，并在控制栏显示横竖屏切换按钮 */
    private fun enterFullscreenOrientation() {
        val size = validVideoSize()
        val portraitVideo = size != null && size.first < size.second
        // 电视/固定横屏设备请求竖屏只会得到"横向画面里的竖屏布局"，这类设备保持横屏
        val canPortrait = portraitVideo && RotationSupport.isRotatable(this)
        if (canPortrait) {
            // 部分设备仍会被误判为可旋转，请求后校验实际方向并回退
            RotationSupport.requestPortraitOrFallback(this)
        } else {
            requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
        }
        playFragment?.vodController?.apply {
            setOrientationButtonForced(true)
            updateOrientationIcon(portraitVideo)
        }
        mainHandler.removeCallbacks(orientationRetryRunnable)
        if (size == null) {
            orientationRetry = 0
            mainHandler.postDelayed(orientationRetryRunnable, 150)
        }
    }

    /** 退出全屏：恢复系统自动旋转，按设备当前方向一次性回到竖屏/横屏详情 */
    private fun exitFullscreenOrientation() {
        mainHandler.removeCallbacks(orientationRetryRunnable)
        playFragment?.vodController?.setOrientationButtonForced(false)
        requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
    }

    private fun selectEpisode(index: Int) {
        if (isFastClick()) return
        val info = viewModel.vodInfo.value ?: return
        // 仅点击"当前正在预览播放的那一集"才进入全屏；点击其它集必须切集，
        // 否则预览态下任意选集都会被当成全屏入口
        if (showPreview && !fullScreenState.value && isPreviewPlaying &&
            index == previewPlayIndex &&
            viewModel.selectedFlag.value == previewPlayingFlag &&
            info.getplayIndex() == previewPlayIndex && playSuccess
        ) {
            enterFullscreenOrientation()
            fullScreenState.value = true
            return
        }
        playSuccess = false
        viewModel.selectEpisode(index)
    }

    /** 预览播放器切集后同步详情页选中态 */
    private fun onPreviewEpisodeChanged(flag: String, index: Int) {
        viewModel.syncPreviewEpisode(flag, index)
        previewPlayingFlag = flag
        previewPlayIndex = viewModel.vodInfo.value?.getplayIndex() ?: -1
    }

    private fun jumpToPlay() {
        val info = viewModel.vodInfo.value ?: return
        val flag = info.playFlag?.takeIf { info.seriesMap?.containsKey(it) == true }
            ?: info.seriesFlags?.firstOrNull()?.name
            ?: return
        val seriesList = info.seriesMap?.get(flag) ?: return
        if (seriesList.isEmpty()) return

        val parseListJson = viewModel.getParseListJson()
        val bundle = Bundle().apply {
            putString("sourceKey", info.sourceKey)
            putSerializable("VodInfo", info)
            parseListJson?.let { putString("parseList", it) }
        }

        // 预览与详情页共用同一份剧集数据，正倒序、切集才能在两侧双向同步
        previewVodInfo = info
        posterPausedForExit = false
        playFragment?.setData(bundle)
        previewPlayingFlag = info.playFlag ?: ""
        previewPlayIndex = info.getplayIndex()
        isPreviewPlaying = true
        // 海报模式没有预览窗：起播即进入全屏，与预览模式的全屏播放一致
        if (!showPreview && !fullScreenState.value) {
            enterFullscreenOrientation()
            fullScreenState.value = true
        }
    }

    private fun saveVod() {
        if (!playSuccess) return
        playFragment?.takeIf { it.isAdded }?.saveVodRecord()
    }

    private fun showQuickSearch(keyword: String) {
        quickSearchDialog?.dismiss()
        quickSearchDialog = QuickSearchDialog(this).apply {
            sourceNameResolver = { key -> viewModel.getSourceName(key) }
            onWordClick = { word -> viewModel.quickSearch(word) }
            onResultClick = { video ->
                val id = video.id
                val key = video.sourceKey
                if (id != null && key != null) {
                    previewVodInfo = null
                    previewPlayIndex = -1
                    isPreviewPlaying = false
                    playSuccess = false
                    viewModel.loadDetail(id, key)
                }
            }
            setOnDismissListener { quickSearchDialog = null }
            show()
        }
        viewModel.quickSearch(keyword)
    }

    private fun showPushDialog() {
        val info = viewModel.vodInfo.value ?: return
        val id = info.id ?: return
        val key = info.sourceKey ?: return
        PushDialog(this).apply {
            setPushData(id, key)
            show()
        }
    }

    private fun showDescDialog() {
        val info = viewModel.vodInfo.value ?: return
        val content = removeHtmlTag(info.des)
        if (content.isEmpty()) return
        DescDialog(this).setDescribe(content).show()
    }

    private fun copyPlayUrl() {
        val realUrl = playFragment?.getPlayUrl()
            ?.takeIf { it.isNotBlank() }
        val info = viewModel.vodInfo.value
        val flag = info?.playFlag
        val seriesUrl = flag?.let { info.seriesMap?.get(it) }?.getOrNull(info.playEpisodeIndex)?.url
        val url = realUrl ?: seriesUrl
        if (url.isNullOrBlank()) return
        val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        clipboard.setPrimaryClip(ClipData.newPlainText(null, url))
        showToast(getString(uiR.string.det_url))
    }

    private fun removeHtmlTag(info: String?): String =
        info?.replace(Regex("<.*?>"), "")?.replace(Regex("\\s"), "") ?: ""

    private fun showToast(message: String) {
        PolarisToast.makeText(this, message, Toast.LENGTH_SHORT).show()
    }

    private fun isFastClick(): Boolean {
        val now = System.currentTimeMillis()
        if (now - lastClickTime < 500) return true
        lastClickTime = now
        return false
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (fullScreenState.value && playFragment?.dispatchKeyEvent(event) == true) {
            return true
        }
        return super.dispatchKeyEvent(event)
    }

    override fun onUserLeaveHint() {
        super.onUserLeaveHint()
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        if (fullScreenState.value && playFragment?.isPlayingNow() == true &&
            playFragment?.backgroundPlayType() == 2
        ) {
            enterPreviewPip()
        }
    }

    private fun enterPreviewPip() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        try {
            val params = PictureInPictureParams.Builder().apply {
                setAspectRatio(Rational(16, 9))
                setActions(
                    listOf(
                        RemoteAction(
                            Icon.createWithResource(this@DetailActivity, android.R.drawable.ic_media_play),
                            getString(uiR.string.play_control_play_pause),
                            getString(uiR.string.play_control_play_pause),
                            buildPipPendingIntent(),
                        )
                    )
                )
            }.build()
            enterPictureInPictureMode(params)
        } catch (_: Throwable) {
        }
    }

    private fun buildPipPendingIntent(): PendingIntent {
        val intent = Intent(PlayService.ACTION_PLAY_CONTROL).apply {
            setPackage(packageName)
            putExtra(PlayService.EXTRA_CONTROL_ACTION, PlayService.ACTION_PLAY_PAUSE)
        }
        val flags = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        return PendingIntent.getBroadcast(this, PIP_CONTROL_REQUEST, intent, flags)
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

    private fun applyThemePreference() {
        try {
            // 主题样式固定为液态玻璃，不再按多主题偏好切换
            setTheme(uiR.style.NetfxTheme)
        } catch (e: Throwable) {
            LOG.e("applyThemePreference", e)
        }
    }

    companion object {
        private const val EXTRA_VOD_ID = "vodId"
        private const val EXTRA_LEGACY_ID = "id"
        private const val EXTRA_SOURCE_KEY = "sourceKey"
        private const val EXTRA_PIC = "pic"
        private const val EXTRA_NAME = "name"
        private const val PIP_CONTROL_REQUEST = 2001
    }
}
