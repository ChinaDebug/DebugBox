package com.tvbox.kotlin.feature.play.ui

import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.View
import android.widget.Toast
import com.tvbox.kotlin.core.ui.toast.PolarisToast
import com.tvbox.kotlin.core.common.AppConstants
import com.tvbox.kotlin.core.common.util.AppPreferencesHolder
import com.tvbox.kotlin.core.ui.dialog.DanmuSettingDialog
import com.tvbox.kotlin.core.ui.R as uiR
import kotlinx.coroutines.Job
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * 弹幕加载与管理控制器，屏蔽 PlayFragment/PlayActivity 的宿主差异。
 *
 * 流程：
 * - [checkDanmu]：注入弹幕数据，更新弹幕视图可见性，开关开启且正在播放时主动加载；
 * - [loadDanmuWhenPlaying]：播放状态回调触发加载；
 * - [setDanmuViewSettings]：设置参数应用到弹幕视图（速度/大小/行数/透明度即时生效）；
 *   reload=true 时执行加载任务，reload=false 时仅显示并同步进度。
 *
 * 差异收敛点：Toast 用 [PlayHost.context]，协程用 [PlayHost.scope]，
 * 视图用 [PlayHost.danmakuView]，控制栏用 [PlayHost.controller]，
 * 播放器用 [PlayHost.videoView]，数据用 [PlayHost.viewModel]。
 */
class DanmuController(private val host: PlayHost) {

    /** 弹幕是否已加载（避免播放回调/开关回调重复加载） */
    var danmuLoaded = false

    /** 进入音频模式前的弹幕开关状态：非空表示音频模式已临时关闭弹幕，退出时按此恢复 */
    private var danmuOpenBeforeAudio: Boolean? = null

    /** 当前弹幕源（注入/开始加载时记录）：checkDanmu 幂等判定依据，源未变化时不打断/不重复拉取 */
    private var currentDanmuSource = ""

    /** 在线弹幕覆盖前的源弹幕（首次覆盖时备份，用于"使用源弹幕"恢复） */
    private var sourceDanmuBackup: String? = null

    private var danmuLoadJob: Job? = null

    /**
     * 加载代际：每次强制重载递增。旧任务阻塞在 IO 中无法被协程取消，
     * 结束后凭代际判断自己已被取代，直接丢弃结果（不提示、不缓存、不操作视图），
     * 避免被取消的旧任务失败时弹出"加载失败"而新任务已成功显示。
     */
    private var danmuLoadGeneration = 0L

    /**
     * 加载中收到的重载请求（如加载途中用户改弹幕速度）：登记而非立即取消重发，
     * 等当前任务结束（内容已写入缓存，重载走缓存解析）再执行，避免源 jar 被重复调用。
     */
    private var pendingReload = false

    /** 待重载请求的提示口径（沿用请求方的 showToast） */
    private var pendingReloadShowToast = true

    /**
     * 关闭弹幕期间发生的解析期设置变更（随机颜色）：
     * 关闭时只隐藏不清数据，重新开启必须补一次重载才能体现新颜色。
     */
    private var settingsDirtyWhileHidden = false

    /** 最近一次失败提示的弹幕源与时间：同源短时间内的重复失败不再提示 */
    private var lastFailureSource = ""
    private var lastFailureToastAt = 0L

    /** 最近一次"无弹幕"提示的（源, 集）标识与时间：自动加载同集只提示一次，主动操作按时间防抖。
     *  用引用对而非字符串拼接，避免在线弹幕覆盖时把整段 XML 再复制一份 */
    private var lastNoDanmuKey: Pair<String, String>? = null
    private var lastNoDanmuTipAt = 0L

    /** 弹幕为空时延迟判定“无弹幕”：等待爬虫异步回传的弹幕到达，到达则取消 */
    private var pendingNoDanmuTip: Runnable? = null

    /**
     * 有弹幕地址但内容为空（404/空响应/解析为空）时的重试次数。
     * 源 jar 的弹幕服务往往要首次请求后才异步检索、并经 /action?do=refresh 回传，
     * 首次拉取拿不到内容属正常中间态，立即提示"源没有弹幕"会与源端
     * "弹幕已经加载完成"的提示同时出现，必须延迟重试后再判定。
     */
    private var contentRetryCount = 0

    private val uiHandler = Handler(Looper.getMainLooper())

    /**
     * 强制取消当前弹幕加载（换集/退出界面时调用）：
     * 立即取消加载任务、隐藏弹幕视图并重置加载状态。
     * 阻塞在 HTTP 网络中的旧任务无法被协程取消即时中断，
     * 其结束后凭代际校验（isLatest）自动丢弃结果，不操作视图。
     *
     * @param resetNoDanmuTip 是否重置无弹幕提示去重；音频模式只是暂时隐藏弹幕，
     * 传 false 避免退出音频模式后重复提示
     */
    fun cancelLoad(resetNoDanmuTip: Boolean = true) {
        danmuLoadJob?.cancel()
        danmuLoadJob = null
        cancelPendingNoDanmuTip()
        danmuLoaded = false
        currentDanmuSource = ""
        sourceDanmuBackup = null
        pendingReload = false
        settingsDirtyWhileHidden = false
        contentRetryCount = 0
        danmuLoadGeneration++
        if (resetNoDanmuTip) lastNoDanmuKey = null
        host.danmakuView?.let { view ->
            runCatching { view.hide() }
            view.visibility = View.GONE
        }
    }

    /**
     * 进入音频模式：临时关闭弹幕开关并停止加载。
     * 音频模式不适用弹幕，直接关闭偏好开关本身，避免音频模式下仍有路径触发弹幕加载/显示。
     */
    fun enterAudioMode() {
        cancelLoad(resetNoDanmuTip = false)
        if (danmuOpenBeforeAudio != null) return
        val open = AppPreferencesHolder.getBoolean(AppConstants.DANMU_OPEN, false)
        danmuOpenBeforeAudio = open
        if (open) AppPreferencesHolder.putBooleanSync(AppConstants.DANMU_OPEN, false)
    }

    /**
     * 退出音频模式：恢复进入前的弹幕开关状态，原为打开时重新加载弹幕。
     * @param reload 页面销毁时传 false：只恢复偏好，不再加载弹幕
     */
    fun exitAudioMode(reload: Boolean = true) {
        val wasOpen = danmuOpenBeforeAudio ?: return
        danmuOpenBeforeAudio = null
        AppPreferencesHolder.putBooleanSync(AppConstants.DANMU_OPEN, wasOpen)
        if (reload && wasOpen) loadDanmuWhenPlaying(showToast = false)
    }

    /** 注入弹幕数据后检查：更新弹幕视图可见性，弹幕加载由播放状态回调触发。
     * 幂等基准取 ViewModel 内 resolve 后的最终源（宿主传入的原始串可能因端口占位替换而与之不同，
     * 会造成同源被误判为新源重复加载）；同源重复注入时不打断已加载/加载中的弹幕，
     * 避免同源被重复 fetch（每次真实 fetch 都会触发源 jar 的"加载成功"提示）。 */
    fun checkDanmu() {
        val view = host.danmakuView ?: return
        val source = host.viewModel.getDanmu()
        if (source.isNotEmpty()) cancelPendingNoDanmuTip()
        if (source == currentDanmuSource) {
            // 同源且已渲染：保持现状
            if (danmuLoaded) return
            // 同源但尚未加载（首次注入/直链播放入口）：播放中且开关开启时补一次加载
            if (source.isNotEmpty() && AppPreferencesHolder.getBoolean(AppConstants.DANMU_OPEN, false) &&
                host.viewModel.playState.value == PlayState.PLAYING
            ) {
                loadDanmuWhenPlaying(showToast = false)
            }
            return
        }
        // 新弹幕源：完整重置旧加载与渲染后等待播放回调加载
        currentDanmuSource = source
        danmuLoaded = false
        contentRetryCount = 0
        // 换集/换源后在线覆盖失效，旧备份作废，恢复源弹幕入口随之隐藏
        sourceDanmuBackup = null
        view.hide()
        view.visibility = View.GONE
        danmuLoadJob?.cancel()
        danmuLoadJob = null
        danmuLoadGeneration++
        if (source.isNotEmpty()) {
            runCatching { view.release() }
        }
        // 兜底：弹幕数据注入时视频已处于播放状态（如直链播放/弹幕晚于 onPlaying 注入），
        // 立即加载，避免漏加载；用应用层播放状态严格判定（onError 会同步为 ERROR），
        // 避免 videoView.playState 在错误被 Surface 切换抑制/状态回调滞后时残留 PLAYING 而误加载
        if (source.isNotEmpty() && AppPreferencesHolder.getBoolean(AppConstants.DANMU_OPEN, false) &&
            host.viewModel.playState.value == PlayState.PLAYING
        ) {
            loadDanmuWhenPlaying(showToast = false)
        }
    }

    /** 视频正常播放后加载弹幕。弹幕完全由开关驱动：关闭时不下发任何任务，不预下载。
     *  @param showToast 用户主动操作（打开开关/改设置）为 true：弹加载提示，无弹幕也强制提示 */
    fun loadDanmuWhenPlaying(showToast: Boolean = true) {
        if (!AppPreferencesHolder.getBoolean(AppConstants.DANMU_OPEN, false)) return
        if (danmuLoaded || host.danmakuView == null) return
        if (host.viewModel.getDanmu().isBlank()) {
            // 弹幕可能由爬虫异步生成后经 /action?do=refresh 回传，播放刚开始时字段必然为空；
            // 统一延迟判定，期间到达则取消，避免误报“订阅源没有弹幕”
            deferNoDanmuTip(showToast)
            return
        }
        danmuLoaded = true
        setDanmuViewSettings(reload = true, showToast = showToast)
    }

    /**
     * 应用弹幕设置并可选重载。
     * 速度/大小/行数/透明度全部在渲染期生效，配置变更无需重新解析弹幕内容。
     */
    private fun setDanmuViewSettings(reload: Boolean, showToast: Boolean = true) {
        if (reload) {
            // 失败提示仅跟随用户主动操作；自动加载失败保持静默，避免与源端提示矛盾
            loadDanmuIfNeeded(showToast = showToast, notifyFailure = showToast)
        } else {
            val view = host.danmakuView ?: return
            if (AppPreferencesHolder.getBoolean(AppConstants.DANMU_OPEN, false)) {
                DanmuLoader.applyConfig(view)
                view.show()
                view.syncClock(host.videoView.currentPosition)
            }
        }
    }

    /** 异步加载弹幕，成功后注入到弹幕视图。
     *  @param notifyFailure 用户主动操作（打开开关/改设置）为 true：无弹幕时强制提示；
     *  自动加载为 false，同一集只提示一次 */
    private fun loadDanmuIfNeeded(showToast: Boolean = true, notifyFailure: Boolean = false) {
        val view = host.danmakuView ?: return
        // 登记本次加载的弹幕源，供 checkDanmu 按同源跳过，避免重复 release+prepare
        currentDanmuSource = host.viewModel.getDanmu()
        // 优先解析缓存内容，避免重复网络请求
        val cached = host.viewModel.getCachedDanmuContent()
        val danmu = if (!cached.isNullOrEmpty()) cached else host.viewModel.getDanmu()
        if (danmu.isEmpty()) {
            view.visibility = View.GONE
            return
        }
        // 旧任务仍活跃时登记待重载，等其结束再执行；递增代际使旧任务结果失效，
        // 避免旧源内容写入缓存后重载仍显示旧弹幕
        val running = danmuLoadJob
        if (running != null && running.isActive) {
            danmuLoadGeneration++
            pendingReload = true
            pendingReloadShowToast = showToast
            return
        }
        danmuLoadJob?.cancel()
        danmuLoadJob = null
        danmuLoadGeneration++
        val generation = danmuLoadGeneration
        // 显示视图等待加载，不遮挡视频
        view.visibility = View.VISIBLE
        if (showToast) {
            PolarisToast.makeText(host.context, host.context.getString(uiR.string.danmu_loading_hint), Toast.LENGTH_SHORT).show()
        }
        danmuLoadJob = host.scope.launch {
            try {
                val result = DanmuLoader.loadInto(
                    danmu,
                    view,
                    startPosition = { host.videoView.danmuStartPosition() },
                    // 以“内核在播或弹幕时钟已推进”判定：缓冲抑制下 isPlaying 为 false，
                    // 但画面仍在推进，此时不应把刚加载完成的弹幕按暂停处理
                    videoPlaying = { host.videoView.isPlaying || host.videoView.isDanmuClockRunning },
                    // 每帧弹幕时钟校准源：线程安全的播放位置推算（倍速同步），
                    // 不直接访问内核，避免弹幕线程触发 Media3 线程校验
                    clockPosition = { host.videoView.danmuClockPosition() },
                    // 无缓存内容时才走网络拉取；已缓存直接解析内容
                    remoteFetcher = if (cached.isNullOrEmpty()) host.viewModel::fetchDanmu else null,
                    onContent = { content ->
                        // 仅当前代际可写入缓存，防止被取代的旧任务污染新弹幕源
                        if (cached.isNullOrEmpty() && generation == danmuLoadGeneration) {
                            host.viewModel.cacheDanmuContent(content)
                        }
                    },
                    isLatest = { generation == danmuLoadGeneration },
                    episodeHint = host.viewModel.currentEpisode.value?.name.orEmpty()
                )

                if (generation != danmuLoadGeneration) return@launch
                when (result) {
                    // 失败时隐藏弹幕视图：避免加载失败后残留空白视图/旧帧（详情页预览窗切集场景）
                    is DanmuLoader.DanmuLoadResult.InvalidPort -> {
                        view.hide()
                        view.visibility = View.GONE
                        // 复位加载标记：播放状态再次变化时允许重新尝试，避免一次失败后不再加载
                        danmuLoaded = false
                        if (notifyFailure) showInitFailureToast(uiR.string.danmu_init_failed, Toast.LENGTH_LONG)
                    }
                    is DanmuLoader.DanmuLoadResult.Failed -> {
                        view.hide()
                        view.visibility = View.GONE
                        danmuLoaded = false
                        // 弹幕拉取失败的解决方式同样是去在线搜索，不再单独提示"加载失败"；
                        // 失败多为源端弹幕服务尚未就绪，先延迟重试再判定
                        retryOrNotifyNoDanmu(notifyFailure)
                    }
                    is DanmuLoader.DanmuLoadResult.NoContent -> {
                        // 订阅源有弹幕字段但暂时拿不到内容（服务刚启动/地址尚未生成）：
                        // 先延迟重试，避免与源端"弹幕已加载完成"的提示同时误报
                        view.hide()
                        view.visibility = View.GONE
                        danmuLoaded = false
                        retryOrNotifyNoDanmu(notifyFailure)
                    }
                    is DanmuLoader.DanmuLoadResult.Success -> {
                        // 源里有弹幕字段但解析结果为空（空 XML/无法识别的格式）：
                        // 与"源无弹幕"一样需要明确告知，否则用户会以为开关失效
                        if (view.itemCount == 0) {
                            retryOrNotifyNoDanmu(notifyFailure)
                        } else {
                            contentRetryCount = 0
                        }
                    }
                    is DanmuLoader.DanmuLoadResult.Empty -> {
                        // 弹幕源为空白（加载前被并发改写）：与源无弹幕同样提示，避免开关看起来失灵
                        danmuLoaded = false
                        retryOrNotifyNoDanmu(notifyFailure)
                    }
                    else -> Unit
                }
            } catch (_: Throwable) {
            } finally {
                // 仅处理当前任务，避免被取消的旧任务影响新任务
                if (danmuLoadJob === coroutineContext[Job]) {
                    // 加载中登记的重载请求：当前任务已结束（内容已入缓存），
                    // 此刻重载走缓存解析、不再请求网络，避免重复调用源 jar
                    if (pendingReload) {
                        pendingReload = false
                        val toast = pendingReloadShowToast
                        host.postOnUi {
                            if (AppPreferencesHolder.getBoolean(AppConstants.DANMU_OPEN, false)) {
                                loadDanmuIfNeeded(showToast = toast)
                            }
                        }
                    }
                }
            }
        }
    }

    /**
     * 弹幕服务初始化失败提示：同一弹幕源在阈值内只提示一次，
     * 换集/设置重载等重复触发时不连续弹出。
     */
    private fun showInitFailureToast(resId: Int, duration: Int) {
        if (!AppPreferencesHolder.getBoolean(AppConstants.DANMU_OPEN, false)) return
        val source = currentDanmuSource
        val now = SystemClock.elapsedRealtime()
        if (source == lastFailureSource && now - lastFailureToastAt < FAILURE_TOAST_INTERVAL_MS) return
        lastFailureSource = source
        lastFailureToastAt = now
        PolarisToast.makeText(host.context, host.context.getString(resId), duration).show()
    }

    /**
     * 无弹幕提示：源没有弹幕字段、内容拉不到或解析结果为空时，向用户说明当前状态。
     *
     * 自动加载时同一集只提示一次，避免暂停恢复反复打断；用户主动操作（[force] 为 true）
     * 强制提示，只按时间防抖，保证切换开关/改设置能看到明确反馈。
     */
    private fun notifyNoDanmu(force: Boolean) {
        cancelPendingNoDanmuTip()
        val now = SystemClock.elapsedRealtime()
        if (force) {
            if (now - lastNoDanmuTipAt < NO_DANMU_TIP_INTERVAL_MS) return
        } else {
            val key = currentDanmuSource to host.viewModel.currentEpisode.value?.name.orEmpty()
            if (key == lastNoDanmuKey) return
            lastNoDanmuKey = key
        }
        lastNoDanmuTipAt = now
        PolarisToast.makeText(
            host.context,
            host.context.getString(uiR.string.danmu_source_empty_guide),
            Toast.LENGTH_LONG
        ).show()
    }

    /** 取消待执行的“无弹幕”提示（弹幕到达、换集、关闭开关或退出界面时调用） */
    private fun cancelPendingNoDanmuTip() {
        pendingNoDanmuTip?.let { uiHandler.removeCallbacks(it) }
        pendingNoDanmuTip = null
    }

    /**
     * 延迟判定“无弹幕”：爬虫异步生成弹幕通常需要数秒，
     * 等待期内收到弹幕则取消提示，避免播放刚开始就误报。
     */
    private fun deferNoDanmuTip(force: Boolean) {
        cancelPendingNoDanmuTip()
        val runnable = Runnable {
            pendingNoDanmuTip = null
            if (host.viewModel.getDanmu().isBlank()) {
                notifyNoDanmu(force = force)
            } else {
                loadDanmuWhenPlaying(showToast = false)
            }
        }
        pendingNoDanmuTip = runnable
        uiHandler.postDelayed(runnable, NO_DANMU_WAIT_MS)
    }

    /**
     * 有弹幕地址但本次没拿到内容（服务未就绪返回空/404）：先延迟重试，
     * 多次仍为空才提示“源没有弹幕”，避免首次拉取失败就误报。
     */
    private fun retryOrNotifyNoDanmu(force: Boolean) {
        cancelPendingNoDanmuTip()
        if (contentRetryCount >= MAX_CONTENT_RETRY) {
            notifyNoDanmu(force = force)
            return
        }
        contentRetryCount++
        val source = currentDanmuSource
        val runnable = Runnable {
            pendingNoDanmuTip = null
            // 期间换集/换源或弹幕源被改写：由新的加载流程接管，不再按旧源判定
            if (source != host.viewModel.getDanmu()) return@Runnable
            if (host.viewModel.getDanmu().isBlank()) {
                notifyNoDanmu(force = force)
                return@Runnable
            }
            danmuLoaded = false
            loadDanmuIfNeeded(showToast = false, notifyFailure = false)
        }
        pendingNoDanmuTip = runnable
        uiHandler.postDelayed(runnable, CONTENT_RETRY_INTERVAL_MS)
    }

    /**
     * 源 jar 通知弹幕就绪（GET /action?do=refresh）：
     * 弹幕地址常常在首次解析时就已经生成（只是内容尚未备好），refresh 回传的地址
     * 与当前源完全相同。此时必须丢弃先前拉到的空内容重新获取，
     * 否则会把“源端已加载完成”误判成“源没有弹幕”。
     */
    fun onSourceDanmuReady() {
        if (!AppPreferencesHolder.getBoolean(AppConstants.DANMU_OPEN, false)) return
        val source = host.viewModel.getDanmu()
        if (source.isBlank()) return
        // 已成功加载过同一源：重复通知不再重复拉取（每次拉取都会触发源端提示）
        if (source == currentDanmuSource && danmuLoaded) return
        cancelPendingNoDanmuTip()
        contentRetryCount = 0
        danmuLoaded = false
        host.viewModel.clearCachedDanmuContent()
        currentDanmuSource = source
        loadDanmuIfNeeded(showToast = false, notifyFailure = false)
    }

    /** 打开弹幕设置弹窗；在线搜索使用内置弹幕库 */
    fun showDanmuSettingDialog() {
        // 仅存在在线弹幕覆盖时提供“使用源弹幕”入口
        val restore: (() -> Unit)? = sourceDanmuBackup?.let { { restoreSourceDanmu() } }
        DanmuSettingDialog(
            context = host.context,
            onChanged = { open, needReload -> handleDanmuSetting(open, needReload) },
            onSearchOnline = { openOnlineDanmuSearch() },
            onRestoreSource = restore
        ).show()
    }

    /** 弹幕搜索：以剧名 + 当前集数作为关键字，选择后直接加载 */
    private fun openOnlineDanmuSearch() {
        DanmuSearchDialog(
            host.context,
            host.viewModel,
            buildDanmuKeyword(),
            onSelected = { content -> applyOnlineDanmu(content) }
        ).show()
    }

    /** 组合初始搜索词：剧名沿用标题，集数取自当前集名中的真实集数 */
    private fun buildDanmuKeyword(): String {
        val rawTitle = host.viewModel.title.value.ifEmpty {
            host.viewModel.vodInfo.value?.name.orEmpty()
        }.trim()
        // 剧名里的 1080P/4K 等画质标记同样会污染检索词
        val title = cleanMediaTags(rawTitle).ifEmpty { rawTitle }
        val episode = host.viewModel.currentEpisode.value?.name.orEmpty()
        val number = extractEpisodeNumber(episode)
        return if (title.isNotEmpty() && number != null && !title.contains(number)) {
            "$title $number"
        } else {
            title
        }
    }

    /** 去除画质/编码/帧率标记，避免“1080P”这类集名被当成集数 */
    private fun cleanMediaTags(text: String): String = text
        .replace(MEDIA_TAG_REGEX, " ")
        .replace(MULTI_SPACE_REGEX, " ")
        .trim()

    /**
     * 从集名提取真实集数：先认“第x集/话/期/回”“EPx”“SxxExx”等显式标识，
     * 再取清洗后的首个独立数字。裸数字（如千集的“1080”“2000”）普遍是集数，
     * 只有集名还残留 HD/BluRay 等画质词时，才把常见分辨率值判为画质排除。
     */
    private fun extractEpisodeNumber(episode: String): String? {
        for (regex in EXPLICIT_EPISODE_REGEXES) {
            val number = regex.find(episode)?.groupValues?.get(1).orEmpty()
            if (number.isNotEmpty()) return number
        }
        val cleaned = cleanMediaTags(episode)
        val number = STANDALONE_NUMBER_REGEX.find(cleaned)?.groupValues?.get(1) ?: return null
        if (number in RESOLUTION_NUMBERS && RESIDUAL_QUALITY_REGEX.containsMatchIn(cleaned)) return null
        return number
    }

    /** 应用在线选择的弹幕内容：写入弹幕源并强制重新加载 */
    private fun applyOnlineDanmu(content: String) {
        if (content.isEmpty()) return
        // 首次被在线弹幕覆盖前备份源弹幕，便于随时恢复
        if (sourceDanmuBackup == null) sourceDanmuBackup = host.viewModel.getDanmu()
        host.viewModel.setDanmu(content)
        currentDanmuSource = content
        danmuLoaded = false
        AppPreferencesHolder.putBooleanSync(AppConstants.DANMU_OPEN, true)
        host.danmakuView?.visibility = View.VISIBLE
        loadDanmuIfNeeded(showToast = true, notifyFailure = true)
    }

    /** 恢复源弹幕：撤销在线弹幕覆盖，回到源 jar 提供的弹幕 */
    private fun restoreSourceDanmu() {
        val backup = sourceDanmuBackup ?: return
        sourceDanmuBackup = null
        host.viewModel.setDanmu(backup)
        currentDanmuSource = ""
        danmuLoaded = false
        if (backup.isEmpty()) {
            host.danmakuView?.let {
                it.hide()
                it.visibility = View.GONE
            }
            PolarisToast.makeText(
                host.context,
                host.context.getString(uiR.string.danmu_no_source),
                Toast.LENGTH_SHORT
            ).show()
            return
        }
        host.danmakuView?.visibility = View.VISIBLE
        loadDanmuIfNeeded(showToast = true, notifyFailure = true)
    }

    /**
     * 弹幕开关/设置变更处理：
     * - 开启且已加载：needReload=true 重载，needReload=false 仅应用设置并同步进度；
     * - 开启且未加载：立即加载；
     * - 关闭：仅隐藏视图，已解析的数据与时间轴保留，重新开启接着当前进度继续。
     */
    fun handleDanmuSetting(open: Boolean, needReload: Boolean) {
        val view = host.danmakuView ?: return@handleDanmuSetting
        if (open) {
            view.visibility = View.VISIBLE
            if (danmuLoaded) {
                // 设置变更（颜色/速度等）重载：弹幕已加载渲染，不弹"加载需要时间"提示
                setDanmuViewSettings(
                    reload = needReload || settingsDirtyWhileHidden,
                    showToast = false
                )
                settingsDirtyWhileHidden = false
            } else {
                // 开关从关到开首次加载：弹"加载需要时间"提示
                settingsDirtyWhileHidden = false
                loadDanmuWhenPlaying()
            }
        } else {
            // 关闭：只隐藏视图，数据与时间轴原样保留（重新开启不重新入场）；
            // 仍在加载中的任务必须取消并复位标记，否则再次开启会把半成品当成已加载
            view.hide()
            view.visibility = View.GONE
            cancelPendingNoDanmuTip()
            if (needReload) settingsDirtyWhileHidden = true
            if (danmuLoadJob?.isActive == true) {
                danmuLoadJob?.cancel()
                danmuLoadJob = null
                danmuLoaded = false
                pendingReload = false
            }
        }
    }

    private companion object {
        /** 同一弹幕源失败提示的最小间隔（毫秒） */
        const val FAILURE_TOAST_INTERVAL_MS = 5_000L

        /** 用户主动操作时"无弹幕"提示的防抖间隔（毫秒）：来回切换开关不连续弹提示 */
        const val NO_DANMU_TIP_INTERVAL_MS = 3_000L

        /** 弹幕为空时延迟判定“无弹幕”的等待时长（毫秒）：等待异步弹幕到达，避免误报 */
        const val NO_DANMU_WAIT_MS = 12_000L

        /** 有弹幕地址但内容为空时的重试间隔（毫秒）：源端检索弹幕需要数秒 */
        const val CONTENT_RETRY_INTERVAL_MS = 6_000L

        /** 内容为空的最大重试次数：约 [CONTENT_RETRY_INTERVAL_MS] × 该次数后仍为空才提示 */
        const val MAX_CONTENT_RETRY = 2

        /** 画质与编码标记：1080P、720i、4K、H264、x265、60fps */
        private val MEDIA_TAG_REGEX = Regex(
            "(?i)(\\d{3,4}\\s*[pi]|[24]\\s*k|[hx]\\.?26[45]|\\d{2,3}\\s*(?:fps|帧))"
        )

        private val MULTI_SPACE_REGEX = Regex("\\s+")

        /** 显式集数标识：第12集、1080集/话/期/回、EP12、S01E12 */
        private val EXPLICIT_EPISODE_REGEXES = listOf(
            Regex("(?:第\\s*)?(\\d{1,4})\\s*[集话期回]"),
            Regex("(?i)(?<![a-z])s\\d{1,2}\\s*e(\\d{1,4})"),
            Regex("(?i)(?<![a-z])(?:ep|e)\\s*\\.?\\s*(\\d{1,4})(?!\\d)")
        )

        private val STANDALONE_NUMBER_REGEX = Regex("(?<!\\d)(\\d{1,4})(?!\\d)")

        /** 未带 P/i 后缀时常见的分辨率数字，仅在有其他画质词佐证时才排除 */
        private val RESOLUTION_NUMBERS =
            setOf("144", "240", "360", "480", "540", "576", "720", "1080", "1440", "2160", "4320")

        /** 集名中残留的画质词：命中才把分辨率数字判为画质，避免误伤千集剧的裸数字集名 */
        private val RESIDUAL_QUALITY_REGEX = Regex(
            "(?i)(?<![a-z])(?:hd|fhd|uhd|hdr10?|blu-?ray|web-?dl|webrip|hdtv|remux|bdrip|dvdrip)(?![a-z])"
        )
    }
}
