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
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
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
import com.tvbox.kotlin.core.common.util.RotationSupport
import com.tvbox.kotlin.core.design.theme.PolarisAccent
import com.tvbox.kotlin.core.design.theme.PolarisTheme
import com.tvbox.kotlin.core.design.window.ProvideWindowSize
import com.tvbox.kotlin.core.server.PlayService
import com.tvbox.kotlin.core.ui.AppNavigator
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
    lateinit var navigator: AppNavigator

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

    override fun attachBaseContext(newBase: Context) {
        val lang = try {
            if (AppPreferences.getShared(newBase).getInt(AppConstants.HOME_LOCALE, 0) == 0) "zh" else "en"
        } catch (_: Throwable) {
            "zh"
        }
        super.attachBaseContext(com.tvbox.kotlin.core.common.util.LocaleHelper.onAttach(newBase, lang))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        applyThemePreference()
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val accent = resolveAccentColor()

        if (showPreview) {
            playFragment = PlayFragment().apply {
                playSuccessListener = { success -> playSuccess = success }
                episodeChangedListener = { flag, index -> onPreviewEpisodeChanged(flag, index) }
            }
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
                        if (full) {
                            playFragment?.vodController?.hideBottom()
                            // 等宿主完成全屏布局后再从纹理层切回 SurfaceView：
                            // 新 SurfaceView 若在小窗尺寸下创建、随后又被放大，
                            // 首帧不会上屏，表现为进入全屏后黑屏直到任意操作触发重绘
                            withFrameNanos { }
                            playFragment?.setPreviewWindow(false)
                        } else {
                            // 小窗用纹理渲染层才能裁出平滑圆角
                            playFragment?.setPreviewWindow(true)
                        }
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
                        onToggleSort = { viewModel.toggleSort() },
                        onQuickSearch = { viewModel.vodInfo.value?.name?.let(::showQuickSearch) },
                        onPush = ::showPushDialog,
                        onShowDesc = ::showDescDialog,
                        onCopyUrl = ::copyPlayUrl,
                        onSelectFlag = { flag -> viewModel.selectFlag(flag, triggerPlay = false) },
                        onSelectEpisode = ::selectEpisode,
                        onRetry = { viewModel.retry() },
                    )
                }
            }
        }

        observeEvents()
        initData()
    }

    override fun onResume() {
        super.onResume()
        viewModel.syncEpisodeFromHistory()
    }

    override fun onStop() {
        super.onStop()
        saveVod()
    }

    override fun onDestroy() {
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
        // 圆角半径必须用 Compose 侧（已按设计基准折算）的密度换算：
        // 直接用 resources.displayMetrics.density 会得到更大的半径，与 Compose clip 形成
        // 两条错位且半径不一致的圆弧（深色背景下尤其明显）
        val cornerRadius = with(androidx.compose.ui.platform.LocalDensity.current) {
            PREVIEW_CORNER_DP.dp.toPx()
        }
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
                    // 小窗圆角在 View 层再裁一次：纹理层受 outline 裁剪后边缘抗锯齿更平滑，
                    // 避免仅靠 Compose clip 时画面右下角出现锯齿与 1px 黑边
                    outlineProvider = PreviewOutlineProvider(cornerRadius)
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
                // 旋转/全屏切换后密度会变化，同步刷新 outline 半径并重算裁剪区域
                val provider = host.outlineProvider as? PreviewOutlineProvider
                if (provider != null && provider.radius != cornerRadius) {
                    provider.radius = cornerRadius
                    host.invalidateOutline()
                }
                // 小窗：View 层圆角裁剪；全屏：关闭裁剪避免四角被切
                host.clipToOutline = !fullScreen
                // 全屏：允许播放器控制层获取焦点；小窗：继续屏蔽，保持详情页导航不被抢占
                host.descendantFocusability = if (fullScreen) {
                    ViewGroup.FOCUS_AFTER_DESCENDANTS
                } else {
                    ViewGroup.FOCUS_BLOCK_DESCENDANTS
                }
            },
        )
    }

    /** 可动态调整半径的圆角 outline，供预览宿主在小窗/旋转后刷新 */
    private class PreviewOutlineProvider(var radius: Float) : android.view.ViewOutlineProvider() {
        override fun getOutline(view: android.view.View, outline: android.graphics.Outline) {
            outline.setRoundRect(0, 0, view.width, view.height, radius)
        }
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
        if (target && playFragment == null) return
        if (target) enterFullscreenOrientation() else exitFullscreenOrientation()
        fullScreenState.value = target
        if (!target) {
            playFragment?.vodController?.hideBottom()
            if (previewPlayingFlag.isNotEmpty()) {
                val info = viewModel.vodInfo.value
                val absoluteIndex = info?.playEpisodeIndex ?: previewPlayIndex
                viewModel.syncPreviewEpisode(previewPlayingFlag, absoluteIndex)
            } else {
                viewModel.syncEpisodeFromHistory()
            }
        }
    }

    /** 进入全屏：按视频画面比例决定横/竖屏，并在控制栏显示横竖屏切换按钮 */
    private fun enterFullscreenOrientation() {
        val size = playFragment?.mVideoView?.videoSize
        val portraitVideo = size != null && size.size >= 2 && size[0] > 0 && size[1] > 0 &&
            size[0] < size[1]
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
    }

    /** 退出全屏：恢复系统自动旋转，按设备当前方向一次性回到竖屏/横屏详情 */
    private fun exitFullscreenOrientation() {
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
            info.playFlag == previewPlayingFlag &&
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

        if (showPreview) {
            if (previewVodInfo == null) {
                previewVodInfo = runCatching { info.clone() as VodInfo }.getOrNull()
            }
            previewVodInfo?.let { preview ->
                preview.playerCfg = info.playerCfg
                preview.playFlag = info.playFlag
                preview.playIndex = info.playIndex
                preview.playGroup = info.playGroup
                preview.reverseSort = info.reverseSort
                preview.playGroupCount = info.playGroupCount
                preview.playEpisodeIndex = info.playEpisodeIndex
                preview.playEpisodeName = info.playEpisodeName
                preview.seriesMap = LinkedHashMap<String, List<VodInfo.VodSeries>>().apply {
                    info.seriesMap?.forEach { (key, value) ->
                        put(
                            key,
                            value.map { series ->
                                VodInfo.VodSeries().apply {
                                    name = series.name
                                    url = series.url
                                    episodeId = series.episodeId
                                    selected = series.selected
                                }
                            }
                        )
                    }
                }
                bundle.putSerializable("VodInfo", preview)
            }
            playFragment?.setData(bundle)
            previewPlayingFlag = info.playFlag ?: ""
            previewPlayIndex = info.getplayIndex()
            isPreviewPlaying = true
        } else {
            navigator.goPlay(
                this,
                "",
                info.name,
                0L,
                Intent().apply {
                    putExtra(EXTRA_SOURCE_KEY, info.sourceKey)
                    putExtra(EXTRA_VOD_INFO, info)
                    parseListJson?.let { putExtra("parseList", it) }
                }
            )
        }
    }

    private fun saveVod() {
        if (!playSuccess) return
        val fragment = playFragment
        if (fragment != null && fragment.isAdded) {
            fragment.saveVodRecord()
        } else {
            viewModel.saveHistory()
        }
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
        val seriesUrl = flag?.let { info.seriesMap?.get(it) }?.getOrNull(viewModel.selectedEpisode.value)?.url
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
                            "播放/暂停",
                            "播放/暂停",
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
        /** 预览小窗圆角（dp），必须与 DetailScreen 的 clip 半径保持一致 */
        private const val PREVIEW_CORNER_DP = 12

        private const val EXTRA_VOD_ID = "vodId"
        private const val EXTRA_LEGACY_ID = "id"
        private const val EXTRA_SOURCE_KEY = "sourceKey"
        private const val EXTRA_VOD_INFO = "vodInfo"
        private const val EXTRA_PIC = "pic"
        private const val EXTRA_NAME = "name"
        private const val PIP_CONTROL_REQUEST = 2001
    }
}
