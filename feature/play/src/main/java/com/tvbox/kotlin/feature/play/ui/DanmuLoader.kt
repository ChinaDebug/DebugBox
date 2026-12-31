package com.tvbox.kotlin.feature.play.ui

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Movie
import android.os.SystemClock
import android.util.Base64
import android.util.LruCache
import com.tvbox.kotlin.core.common.AppConstants
import com.tvbox.kotlin.core.common.LOG
import com.tvbox.kotlin.core.common.bean.Danmu
import com.tvbox.kotlin.core.common.util.AppPreferencesHolder
import com.tvbox.kotlin.core.player.danmaku.DanmakuConfig
import com.tvbox.kotlin.core.player.danmaku.DanmakuFancyStyle
import com.tvbox.kotlin.core.player.danmaku.DanmakuItem
import com.tvbox.kotlin.core.player.danmaku.DanmakuKeyframe
import com.tvbox.kotlin.core.player.danmaku.DanmakuMetrics
import com.tvbox.kotlin.core.player.danmaku.DanmakuMotion
import com.tvbox.kotlin.core.player.danmaku.DanmakuParticleEffect
import com.tvbox.kotlin.core.player.danmaku.DanmakuSegment
import com.tvbox.kotlin.core.player.danmaku.DanmakuType
import com.tvbox.kotlin.core.player.danmaku.DanmakuView
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import kotlin.coroutines.coroutineContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.isActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * 弹幕加载与解析。
 *
 * 支持：
 * - HTTP/HTTPS 远程弹幕（XML 或 JSON）；
 * - `proxy://` 本地代理弹幕，由实现层归一化为代理 URL 后直调爬虫；
 * - 本地 base64 编码弹幕（直接嵌入在 playerContent 返回的 danmu 字段）；
 * - 纯 XML/JSON 文本内容。
 *
 * XML 采用 B 站弹幕格式（`<d p="time,mode,size,color">text</d>`）；
 * JSON 兼容精简结构 `{"data":[{"t":..,"m":..,"c":..,"s":..,"n":..}]}` 与
 * 弹弹play 原始结构 `{"comments":[{"p":"time,mode,color,uid","m":text}]}`。
 *
 * 解析产物是平台无关的 [DanmakuItem]，渲染交给 [DanmakuView]，
 * 解析阶段只负责数据归一化与图片预取。
 */
object DanmuLoader {

    private const val TAG = "DanmuLoader"
    private const val CONNECT_TIMEOUT_MS = 15_000
    private const val READ_TIMEOUT_MS = 15_000
    private const val MAX_REDIRECTS = 5
    private const val UA = "Mozilla/5.0 (Linux; Android 11) AppleWebKit/537.36"

    /** 单次加载最多预取的表情/图片弹幕图片数 */
    private const val MAX_PREFETCH_IMAGES = 80

    /** 图片预取总预算（毫秒）：超时后剩余图片回退为纯文字，避免拖慢弹幕首帧 */
    private const val IMAGE_PREFETCH_BUDGET_MS = 6_000L

    /** data URI 内嵌图片前缀 */
    private const val DATA_URI_PREFIX = "data:image/"

    /** 外链图片地址长度上限：超长串基本不是有效链接 */
    private const val MAX_IMAGE_URL_LENGTH = 512

    /** data URI 载荷上限（base64 字符数）：约 500KB 原始数据，超出放弃该图 */
    private const val MAX_DATA_URI_CHARS = 700_000

    /** GIF 动图字节上限：单帧解码由 Movie 按需进行，限制源数据避免占用过多内存 */
    private const val MAX_GIF_BYTES = 2 * 1024 * 1024

    /** 弹幕图片解码上限（像素）：弹幕图片最终按行高缩放，超出即降采样 */
    private const val MAX_DECODE_WIDTH = 1024
    private const val MAX_DECODE_HEIGHT = 512

    /**
     * 未命中表情词表但确认是正文强调的标记内容：只有这些按原文保留。
     * 表情占位符可能带标点、也可能很长，靠长度或标点都无法区分，因此用白名单控制。
     */
    private val KEEP_TEXT_TOKENS = setOf("前方高能", "高能预警", "核能预警")

    /** 无协议头但形如 host:port/path 的弹幕地址（如 127.0.0.1:9978/danmu） */
    private val HOST_PORT_PATH = Regex("^[A-Za-z0-9.\\-]+:\\d+/")

    /** 协议相对地址：//host[:port]/path；限定 host 形态，避免把以 // 开头的纯文本误判为 URL */
    private val PROTOCOL_RELATIVE = Regex("^//[A-Za-z0-9.\\-]+(?::\\d+)?/")

    /** 集数提取规则：第N集/话/期、EP N */
    private val EPISODE_PATTERNS = listOf(
        Regex("第\\s*(\\d{1,4})\\s*[集话期]"),
        Regex("(?i)EP\\s*(\\d{1,4})")
    )

    /** 末尾 _N/-N 形式，需额外排除“HD 1080”这类画质数字 */
    private val EPISODE_TAIL_PATTERN = Regex("[_\\-\\s](\\d{1,4})\\s*$")

    /** 画质线索：集名含这些标记时，末尾的 1080/720 等按分辨率处理 */
    private val QUALITY_HINT_REGEX = Regex(
        "(?i)(?<![a-z])(?:hd|fhd|uhd|hdr10?|blu-?ray|web-?dl|webrip|hdtv|remux|bdrip|dvdrip)(?![a-z])" +
            "|\\d{3,4}\\s*[pi]|[24]\\s*k"
    )

    private val RESOLUTION_NUMBERS =
        setOf(144, 240, 360, 480, 540, 576, 720, 1080, 1440, 2160, 4320)

    /** 图片资源：静态首帧位图 + 可选的 GIF 动图（Movie 按需解码帧，兼容 minSdk 24） */
    @Suppress("DEPRECATION")
    private class ImageAsset(val bitmap: Bitmap, val gif: Movie? = null)

    /** 弹幕图片内存缓存（URL → 首帧位图 + 动图，按字节计，上限 8MB），避免重复下载 */
    private val imageCache = object : LruCache<String, ImageAsset>(8 * 1024 * 1024) {
        override fun sizeOf(key: String, value: ImageAsset): Int =
            value.bitmap.byteCount.coerceAtLeast(1)
    }

    /** 表情/图片弹幕下载线程池：解析阶段并发预取，避免串行下载拖慢加载 */
    private val imageExecutor = Executors.newFixedThreadPool(2)

    /** 加载失败图片黑名单（进程内）：链接失效/网络不可用时不再重复请求，避免反复下载浪费 */
    private val failedImages = java.util.concurrent.ConcurrentHashMap.newKeySet<String>()

    /**
     * 弹幕加载互斥锁：强制重载时旧任务可能阻塞在 IO 中无法被协程取消，
     * 串行化避免新旧任务并发操作同一弹幕视图。
     */
    private val loadMutex = Mutex()

    /** 弹幕加载结果 */
    sealed class DanmuLoadResult {
        object Success : DanmuLoadResult()
        object Empty : DanmuLoadResult()

        /** 源侧没有可用弹幕：地址失效、响应为空或爬虫未返回内容，提示在线搜索而非加载失败 */
        object NoContent : DanmuLoadResult()
        object InvalidPort : DanmuLoadResult()
        object Failed : DanmuLoadResult()
        object Cancelled : DanmuLoadResult()
    }

    /** 内容获取结果：把"源侧没有弹幕"与"网络失败"分开，避免把订阅源缺失报成加载失败 */
    private sealed class FetchResult {
        class Content(val text: String) : FetchResult()
        object NotFound : FetchResult()
        object NetworkError : FetchResult()
    }

    /** 读取当前弹幕偏好 */
    fun currentConfig(): DanmakuConfig {
        // 花式开关为总开关；开门时样式新键优先，旧版仅保存开关的配置按简约样式兼容
        val enabled = AppPreferencesHolder.getBoolean(AppConstants.DANMU_FANCY, false)
        val storedStyle = DanmakuFancyStyle.sanitize(
            AppPreferencesHolder.getInt(AppConstants.DANMU_FANCY_STYLE, DanmakuFancyStyle.OFF)
        )
        val style = when {
            !enabled -> DanmakuFancyStyle.OFF
            storedStyle != DanmakuFancyStyle.OFF -> storedStyle
            else -> DanmakuFancyStyle.SIMPLE
        }
        // 特效旧版存了 1~3 的效果选择值，非 0 一律视为开启（改为按弹幕关键词触发）
        val particleEnabled = AppPreferencesHolder.getInt(AppConstants.DANMU_PARTICLE, 0) != 0
        return DanmakuConfig(
            // 行数是滚动弹幕行数：顶部固定与底部固定各额外占 1 行，不计入该值
            maxLines = AppPreferencesHolder.getInt(AppConstants.DANMU_MAX_LINE, 3),
            durationFactor = AppPreferencesHolder.getFloat(AppConstants.DANMU_SPEED, 1.5f),
            alpha = AppPreferencesHolder.getFloat(AppConstants.DANMU_ALPHA, 90 / 100.0f),
            fontScale = AppPreferencesHolder.getFloat(AppConstants.DANMU_SIZE_SCALE, 1.0f),
            fancy = style != DanmakuFancyStyle.OFF,
            // 描边只用于把文字从画面里分出来，过粗会显得脏且刺眼
            strokeWidth = 3f,
            fancyStyle = style,
            particleEnabled = particleEnabled,
            motionEnabled = AppPreferencesHolder.getBoolean(AppConstants.DANMU_MOTION, true),
            randomColor = AppPreferencesHolder.getBoolean(AppConstants.DANMU_COLOR, false)
        )
    }

    /** 把当前弹幕偏好应用到已加载的视图（速度/透明度/字号/行数即时生效） */
    fun applyConfig(view: DanmakuView) {
        view.config = currentConfig()
    }

    /** 仅拉取弹幕实际内容供投屏携带；本地代理/文件地址只有发送端可访问，失败返回 null */
    suspend fun fetchContentForCast(
        danmu: String,
        remoteFetcher: (suspend (String) -> String?)? = null,
        episodeHint: String = ""
    ): String? = withContext(Dispatchers.IO) {
        if (danmu.isBlank()) return@withContext null
        val normalized = normalizeDanmuSource(danmu)
        if (normalized.isEmpty() || hasInvalidPort(normalized)) return@withContext null
        when (val fetched = fetchContent(normalized, remoteFetcher, episodeHint)) {
            is FetchResult.Content -> fetched.text.takeIf { it.isNotBlank() }
            FetchResult.NotFound, FetchResult.NetworkError -> null
        }
    }

    /** 非本地代理的远程 URL 含无效端口（爬虫未启动）时无需请求 */
    private fun hasInvalidPort(normalized: String): Boolean =
        normalized.startsWith("http", ignoreCase = true) &&
            normalized.contains(":-1") &&
            !normalized.contains("127.0.0.1") &&
            !normalized.contains("localhost")

    /**
     * 加载弹幕并注入到目标视图。
     *
     * @param danmu 弹幕来源：HTTP(S) URL、proxy://、base64 字符串或纯 XML/JSON 内容
     * @param view 目标弹幕视图
     * @param startPosition 加载完成后弹幕起始位置（毫秒）提供器，取当时播放进度以同步弹幕与视频
     * @param clockPosition 线程安全的播放位置推算值提供器（浮点毫秒），用于每帧校准弹幕时钟；
     * 返回 0 表示位置未就绪，此时退回真实时间推进
     * @param remoteFetcher 远程内容拉取器。本地代理地址（127.0.0.1/localhost）优先使用
     * 该拉取器（实现层直调爬虫 proxyLocal，与端口占位无关），未提供时回退 HTTP 拉取
     * @param onContent 成功获取弹幕内容后的回调（调用方缓存内容，首次下载后保存回
     * danmuText，后续重载直接解析缓存不再请求网络）
     * @param isLatest 当前加载是否仍是最新请求（调用方在强制重载时递增代际）；
     * 返回 false 表示任务已被更新的加载取代，须丢弃结果不缓存、不操作视图
     * @param episodeHint 当前集名称/编号，用于校验检索式源弹幕候选的集数，避免匹配到其它集
     * @return 加载结果，调用方按结果提示
     */
    suspend fun loadInto(
        danmu: String,
        view: DanmakuView,
        startPosition: () -> Long = { 0L },
        videoPlaying: () -> Boolean = { true },
        clockPosition: () -> Double = { 0.0 },
        remoteFetcher: (suspend (String) -> String?)? = null,
        onContent: ((String) -> Unit)? = null,
        isLatest: () -> Boolean = { true },
        episodeHint: String = ""
    ): DanmuLoadResult = withContext(Dispatchers.IO) {
        // 确保表情词表就绪（进程内只拉取一次；失败由内置表兜底）
        DanmuEmote.ensureLoaded()
        if (danmu.isBlank()) return@withContext DanmuLoadResult.Empty
        // 规范化协议头（去除首尾空白、全角冒号转半角），避免源写法不标准导致误判
        val normalized = normalizeDanmuSource(danmu)
        if (normalized.isEmpty()) return@withContext DanmuLoadResult.Empty
        if (hasInvalidPort(normalized)) {
            return@withContext DanmuLoadResult.InvalidPort
        }
        // 网络拉取放锁外：旧任务阻塞在 HTTP 中时，新任务不必等锁
        val content = when (val fetched = fetchContent(normalized, remoteFetcher, episodeHint)) {
            is FetchResult.Content -> fetched.text
            // 源侧没有可用弹幕：按"订阅无弹幕"引导在线搜索，不提示加载失败
            FetchResult.NotFound -> return@withContext DanmuLoadResult.NoContent
            FetchResult.NetworkError -> return@withContext DanmuLoadResult.Failed
        }
        loadMutex.withLock {
            if (!isLatest() || !coroutineContext.isActive) return@withLock DanmuLoadResult.Cancelled
            // 成功获取后回调调用方缓存（后续重载直接解析缓存，不再请求网络）
            onContent?.invoke(content)
            val raws = try {
                parseContent(content)
            } catch (e: Throwable) {
                LOG.e(e)
                emptyList()
            }
            if (!isLatest() || !coroutineContext.isActive) return@withLock DanmuLoadResult.Cancelled
            // 图片弹幕先预取再交给渲染层：渲染层只做纯位图绘制，不需要异步回调
            val images = prefetchImages(collectImageUrls(raws))
            if (!isLatest() || !coroutineContext.isActive) return@withLock DanmuLoadResult.Cancelled
            val items = raws.mapNotNull { toItem(it, images) }
            // 解析为空不提示失败（照常显示空弹幕）
            withContext(Dispatchers.Main) {
                if (!isLatest() || !coroutineContext.isActive) return@withContext DanmuLoadResult.Cancelled
                try {
                    view.config = currentConfig()
                    // 每帧按播放位置校准弹幕时钟：倍速播放时随视频推进，并消化缓冲/seek 造成的偏差
                    view.clockProvider = { clockPosition() }
                    view.prepare(items)
                    if (AppPreferencesHolder.getBoolean(AppConstants.DANMU_OPEN, false)) {
                        val pos = startPosition()
                        view.show()
                        view.start(pos)
                        // 加载完成时视频处于暂停：暂停弹幕时钟并校准到暂停位置，
                        // 避免暂停期间弹幕空跑导致恢复后与视频错位（恢复由播放回调续播）
                        if (!videoPlaying()) {
                            view.pause()
                            view.seekTo(pos)
                        }
                    } else {
                        view.hide()
                    }
                    DanmuLoadResult.Success
                } catch (e: Throwable) {
                    LOG.e(e)
                    DanmuLoadResult.Failed
                }
            }
        }
    }

    //region 图片预取
    /** 收集解析结果中的图片地址（去重后按上限截断，避免大量外链拖慢加载） */
    private fun collectImageUrls(raws: List<RawDanmaku>): List<String> {
        if (raws.isEmpty()) return emptyList()
        val urls = LinkedHashSet<String>()
        for (raw in raws) {
            for (piece in raw.pieces) {
                if (piece is RawPiece.Image) {
                    urls.add(piece.url)
                    if (urls.size >= MAX_PREFETCH_IMAGES) return urls.toList()
                }
            }
        }
        return urls.toList()
    }

    /**
     * 预取图片：命中缓存直接复用，缺失的并发下载并按总预算等待。
     * 超预算的请求取消，对应表情回退为纯文字（不阻塞弹幕显示）。
     */
    private fun prefetchImages(urls: List<String>): Map<String, ImageAsset> {
        if (urls.isEmpty()) return emptyMap()
        val result = HashMap<String, ImageAsset>(urls.size)
        val deadline = SystemClock.elapsedRealtime() + IMAGE_PREFETCH_BUDGET_MS
        var failed = 0
        for (url in urls) {
            imageCache.get(url)?.let {
                result[url] = it
                continue
            }
            if (failedImages.contains(url)) continue
            val future = imageExecutor.submit<ImageAsset?> { loadImageAsset(url) }
            val remaining = deadline - SystemClock.elapsedRealtime()
            if (remaining <= 0) {
                future.cancel(true)
                continue
            }
            val asset = runCatching { future.get(remaining, TimeUnit.MILLISECONDS) }.getOrNull()
            if (asset != null) result[url] = asset else failed++
        }
        // 逐张失败日志会刷屏，汇总为一条；失败图已进黑名单，下次加载直接跳过
        if (failed > 0) LOG.w(TAG, "弹幕图片加载失败: $failed/${urls.size} 张，已回退纯文本")
        return result
    }

    /**
     * 加载并解码弹幕图片（带重定向跟随与内存缓存）。
     * GIF 额外解码为 [Movie] 供绘制层逐帧播放，首帧位图仍用于布局与降级。
     * 图片加载失败记入黑名单，后续直接跳过（链接失效/网络差时避免反复下载）。
     */
    private fun loadImageAsset(url: String): ImageAsset? {
        if (url.isBlank()) return null
        if (failedImages.contains(url)) return null
        imageCache.get(url)?.let { return it }
        val asset = try {
            if (url.startsWith(DATA_URI_PREFIX, ignoreCase = true)) {
                // 内嵌图片不经过网络，长度校验交给载荷上限
                decodeDataUriBytes(url)?.let { decodeAsset(it) }
            } else {
                if (url.length > MAX_IMAGE_URL_LENGTH) return null
                downloadBytes(url)?.let { decodeAsset(it) }
            }
        } catch (_: Throwable) {
            null
        }
        if (asset != null) {
            imageCache.put(url, asset)
        } else {
            failedImages.add(url)
        }
        return asset
    }

    /** 解码图片字节：始终产出首帧位图；识别为 GIF 且未超限时附带动图资源 */
    @Suppress("DEPRECATION")
    private fun decodeAsset(bytes: ByteArray): ImageAsset? {
        val bitmap = decodeBitmap(bytes) ?: return null
        val gif = if (isGif(bytes) && bytes.size <= MAX_GIF_BYTES) {
            runCatching { Movie.decodeByteArray(bytes, 0, bytes.size) }.getOrNull()
                ?.takeIf { it.duration() > 0 && it.width() > 0 && it.height() > 0 }
        } else {
            null
        }
        return ImageAsset(bitmap, gif)
    }

    /** GIF 文件头判定：GIF87a / GIF89a */
    private fun isGif(bytes: ByteArray): Boolean =
        bytes.size > 6 &&
            bytes[0] == 'G'.code.toByte() && bytes[1] == 'I'.code.toByte() &&
            bytes[2] == 'F'.code.toByte() && bytes[3] == '8'.code.toByte()

    /**
     * 解码弹幕图片并按上限降采样。
     * 图片在弹幕里最多占一行高，原图尺寸没有意义，全尺寸解码只会白占堆内存。
     */
    private fun decodeBitmap(bytes: ByteArray): Bitmap? {
        if (bytes.isEmpty()) return null
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        val options = BitmapFactory.Options().apply {
            inSampleSize = sampleSizeFor(bounds.outWidth, bounds.outHeight)
        }
        return BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)
    }

    /** 2 的幂降采样：结果宽高都不超过解码上限 */
    private fun sampleSizeFor(width: Int, height: Int): Int {
        var sample = 1
        while (width / sample > MAX_DECODE_WIDTH || height / sample > MAX_DECODE_HEIGHT) {
            sample *= 2
        }
        return sample
    }

    /**
     * 解码 data URI 内嵌图片（`data:image/png;base64,...`）为原始字节。
     * 图片数据随弹幕文本下发，不经过网络；先按字符数拦截超大载荷，
     * 避免单条弹幕把加载预算与堆内存吃掉。
     */
    private fun decodeDataUriBytes(uri: String): ByteArray? {
        val comma = uri.indexOf(',')
        if (comma <= 0) return null
        if (!uri.substring(0, comma).contains("base64", ignoreCase = true)) return null
        val payload = uri.substring(comma + 1).trim()
        if (payload.isEmpty() || payload.length > MAX_DATA_URI_CHARS) return null
        return Base64.decode(payload, Base64.DEFAULT)
    }

    /** 下载字节数组，跟随重定向 */
    private fun downloadBytes(url: String): ByteArray? {
        var currentUrl = url
        var redirects = 0
        while (redirects < MAX_REDIRECTS) {
            val conn = (URL(currentUrl).openConnection() as HttpURLConnection).apply {
                connectTimeout = CONNECT_TIMEOUT_MS
                readTimeout = READ_TIMEOUT_MS
                instanceFollowRedirects = false
                setRequestProperty("User-Agent", UA)
            }
            try {
                conn.connect()
                val code = conn.responseCode
                if (code in 300..399) {
                    val location = conn.getHeaderField("Location") ?: return null
                    conn.disconnect()
                    currentUrl = location
                    redirects++
                    continue
                }
                if (code != 200) {
                    conn.disconnect()
                    return null
                }
                val bytes = conn.inputStream.use { it.readBytes() }
                conn.disconnect()
                return bytes
            } catch (_: Throwable) {
                conn.disconnect()
                return null
            }
        }
        return null
    }
    //endregion

    //region 内容获取
    /**
     * 规范化弹幕来源串：移除 BOM 与首尾空白、全角冒号转半角，并补全省略的协议头。
     *
     * 源端常见非标准写法（`http：//`、`//host/path`、`host:port/path`）若不做归一化，
     * 会被误判为 base64/纯文本，最终解析为空且不产生失败提示。
     */
    private fun normalizeDanmuSource(source: String): String {
        val s = source.removePrefix("\uFEFF").trim().replace('：', ':')
        // 协议相对地址：本机服务补 http，其余补 https
        if (PROTOCOL_RELATIVE.containsMatchIn(s)) {
            val local = s.startsWith("//127.0.0.1") || s.startsWith("//localhost")
            return (if (local) "http:" else "https:") + s
        }
        // 无协议头的 host:port/path 补 http；base64 字符集不含冒号，不会误判
        if (!s.contains("://") && HOST_PORT_PATH.containsMatchIn(s)) return "http://$s"
        return s
    }

    /** 获取弹幕内容，自动识别 base64 / HTTP(S) URL / proxy:// / 本地文件 / 纯文本。
     *  返回结果区分源侧缺失与网络失败，供播放层给出"订阅无弹幕"或"加载失败"提示 */
    private suspend fun fetchContent(
        danmu: String,
        remoteFetcher: (suspend (String) -> String?)?,
        episodeHint: String = ""
    ): FetchResult {
        val source = normalizeDanmuSource(danmu)
        if (source.isEmpty()) return FetchResult.NotFound
        // 本地文件（file:// 协议）
        if (source.startsWith("file", ignoreCase = true)) {
            val text = runCatching {
                val path = URL(source).path
                java.io.File(path).takeIf { it.exists() }?.readText(Charsets.UTF_8)
            }.getOrNull()
            return if (text.isNullOrBlank()) FetchResult.NotFound else FetchResult.Content(text)
        }
        // proxy:// 由实现层归一化为本地代理 URL 并直调爬虫，避免 feature 模块依赖 Spider Proxy
        if (source.startsWith("proxy://", ignoreCase = true)) {
            val text = remoteFetcher?.invoke(source)
            return if (text.isNullOrBlank()) FetchResult.NotFound else FetchResult.Content(text)
        }
        // 远程 URL：宽松判断，优先走直调拉取器（实现层用 OkHttp 更健壮），非本地代理地址失败时回退 HttpURLConnection 兜底
        if (source.startsWith("http", ignoreCase = true)) {
            val hasInvalidPort = source.contains(":-1")
            val fetched = if (remoteFetcher != null) {
                val body = remoteFetcher(source)
                when {
                    !body.isNullOrEmpty() -> FetchResult.Content(body)
                    hasInvalidPort -> FetchResult.NotFound
                    // /proxy 端点的 HTTP 回退与直调最终落到同一爬虫调用，
                    // 回退只会让源 jar 被重复调用，造成重复抓取与重复的加载提示，故不回退
                    isLocalProxyEndpoint(source) -> FetchResult.NotFound
                    else -> fetchRemoteContent(source)
                }
            } else {
                fetchRemoteContent(source)
            }
            val body = when (fetched) {
                is FetchResult.Content -> fetched.text
                FetchResult.NotFound -> return FetchResult.NotFound
                FetchResult.NetworkError -> return FetchResult.NetworkError
            }
            // 检索式源弹幕：首次响应为候选列表，需按候选地址再取真正的弹幕内容
            val contentUrl = resolveCandidateContentUrl(source, body, episodeHint)
            if (contentUrl != null) {
                val resolved = remoteFetcher?.invoke(contentUrl)?.takeIf { it.isNotBlank() }
                    ?: (fetchRemoteContent(contentUrl) as? FetchResult.Content)?.text
                if (!resolved.isNullOrBlank()) return FetchResult.Content(resolved)
            }
            return FetchResult.Content(body)
        }
        // 结构化文本（XML/JSON）直接返回：Base64 解码会跳过非法字符，
        // 将 XML/JSON 中的字母数字误解码为无效字节，导致弹幕解析为空并被错误缓存
        val head = source.trimStart()
        if (head.startsWith("<") || head.startsWith("{") || head.startsWith("[")) {
            return FetchResult.Content(source)
        }
        // base64 编码数据（B 站弹幕常见格式）
        val decoded = try {
            Base64.decode(source, Base64.DEFAULT)
        } catch (_: Throwable) {
            null
        }
        if (decoded != null && decoded.isNotEmpty()) {
            val text = String(decoded, Charsets.UTF_8)
            if (text.isNotBlank()) return FetchResult.Content(text)
        }
        // 纯 XML/JSON 文本内容
        return FetchResult.Content(source)
    }

    /**
     * 检索式弹幕接口：首次响应为 [{ratio,url,name}] 候选列表时，
     * 选取相关度最高的候选，用同一端点以 url 参数请求真正的弹幕内容。
     *
     * 当前集有明确集数时优先命中同集候选，再按相关度取最高；
     * 找不到同集候选时退回最高相关度，保证尽量有弹幕可用。
     *
     * @return 候选内容地址；非候选列表返回 null
     */
    private fun resolveCandidateContentUrl(
        requestUrl: String,
        body: String,
        episodeHint: String
    ): String? {
        val text = body.trimStart()
        if (!text.startsWith("[")) return null
        val candidates = runCatching { JSONArray(text) }.getOrNull() ?: return null
        if (candidates.length() == 0) return null
        val desiredEpisode = extractEpisodeNumber(episodeHint)
        var bestSameEpisodeUrl: String? = null
        var bestSameEpisodeRatio = Double.NEGATIVE_INFINITY
        var bestAnyUrl: String? = null
        var bestAnyRatio = Double.NEGATIVE_INFINITY
        for (i in 0 until candidates.length()) {
            val item = candidates.optJSONObject(i) ?: continue
            val url = item.optString("url")
            if (url.isEmpty()) continue
            val ratio = item.optDouble("ratio", 0.0)
            if (ratio > bestAnyRatio) {
                bestAnyRatio = ratio
                bestAnyUrl = url
            }
            if (desiredEpisode != null &&
                extractEpisodeNumber(item.optString("name")) == desiredEpisode &&
                ratio > bestSameEpisodeRatio
            ) {
                bestSameEpisodeRatio = ratio
                bestSameEpisodeUrl = url
            }
        }
        // 同集优先；源库没有同集候选时退回最高相关度，避免直接没有弹幕
        val candidateUrl = bestSameEpisodeUrl ?: bestAnyUrl ?: return null
        val base = requestUrl.toHttpUrlOrNull() ?: return null
        return base.newBuilder()
            .removeAllQueryParameters("url")
            .addQueryParameter("url", candidateUrl)
            .build()
            .toString()
    }

    /**
     * 提取集数：支持 "1"、"第01集/话/期"、"EP12"、"_12" 等常见写法。
     * 无法识别（如特别篇名称）返回 null。
     */
    private fun extractEpisodeNumber(text: String): Int? {
        val value = text.trim()
        if (value.isEmpty()) return null
        if (value.length <= 4 && value.all { it.isDigit() }) return value.toIntOrNull()
        for (pattern in EPISODE_PATTERNS) {
            val match = pattern.find(value) ?: continue
            return match.groupValues[1].toIntOrNull()
        }
        val tail = EPISODE_TAIL_PATTERN.find(value) ?: return null
        val number = tail.groupValues[1].toIntOrNull() ?: return null
        // “HD 1080”“1080P 1080”这类末尾数字是画质而非集数，误用会导致同集候选永远匹配不上
        if (number in RESOLUTION_NUMBERS && QUALITY_HINT_REGEX.containsMatchIn(value)) return null
        return number
    }

    /** 是否为本地代理转发的 /proxy 端点：该端点 HTTP 回退与直调爬虫等价，需避免重复请求 */
    private fun isLocalProxyEndpoint(source: String): Boolean {
        if (!source.contains("127.0.0.1") && !source.contains("localhost")) return false
        return source.substringBefore('?').trimEnd('/').endsWith("/proxy")
    }

    /** 拉取远程弹幕内容，跟随重定向。阻塞的 connect/read 无法被协程取消中断，
     *  循环间隙检查协程活跃状态响应取消。
     *  4xx 与空响应视为源侧没有该弹幕（订阅源失效/无此集），连接异常等才按网络失败处理 */
    private suspend fun fetchRemoteContent(url: String): FetchResult {
        var currentUrl = url
        var redirects = 0
        while (redirects < MAX_REDIRECTS) {
            if (!coroutineContext.isActive) return FetchResult.NetworkError
            val conn = (URL(currentUrl).openConnection() as HttpURLConnection).apply {
                connectTimeout = CONNECT_TIMEOUT_MS
                readTimeout = READ_TIMEOUT_MS
                instanceFollowRedirects = false
                setRequestProperty("User-Agent", UA)
            }
            try {
                conn.connect()
                if (!coroutineContext.isActive) {
                    conn.disconnect()
                    return FetchResult.NetworkError
                }
                val code = conn.responseCode
                if (code in 300..399) {
                    val location = conn.getHeaderField("Location") ?: run {
                        conn.disconnect()
                        return FetchResult.NetworkError
                    }
                    conn.disconnect()
                    currentUrl = location
                    redirects++
                    continue
                }
                if (code != 200) {
                    conn.disconnect()
                    return if (code in 400..499) FetchResult.NotFound else FetchResult.NetworkError
                }
                val bytes = conn.inputStream.use { it.readBytes() }
                conn.disconnect()
                if (!coroutineContext.isActive) return FetchResult.NetworkError
                val text = String(bytes, Charsets.UTF_8)
                return if (text.isBlank()) FetchResult.NotFound else FetchResult.Content(text)
            } catch (e: Throwable) {
                LOG.e(e)
                conn.disconnect()
                return FetchResult.NetworkError
            }
        }
        return FetchResult.NetworkError
    }
    //endregion

    //region 解析
    /** 解析中间产物：文本仍按片段存放，图片只保留 URL，待统一预取后再物化为 [DanmakuItem] */
    private class RawDanmaku(
        val timeMs: Long,
        val type: Int,
        val textSize: Float,
        val color: Int,
        val pieces: List<RawPiece>,
        val motion: DanmakuMotion?
    )

    private sealed interface RawPiece {
        class Text(val value: String) : RawPiece
        class Image(val url: String) : RawPiece
    }

    /**
     * 解析弹幕内容为中间条目列表。
     * XML（B 站格式）或 JSON 结构均可解析。
     */
    private fun parseContent(content: String): List<RawDanmaku> {
        val trimmed = content.trimStart()
        val entries = when {
            trimmed.startsWith("{") || trimmed.startsWith("[") -> parseJsonEntries(trimmed)
            else -> parseXmlEntries(content)
        }
        if (entries.isEmpty()) return emptyList()
        return entries.flatMap { (param, text) -> buildRaws(param, text) }
    }

    /** 解析 B 站 XML 弹幕 */
    private fun parseXmlEntries(content: String): List<Pair<String, String>> {
        val danmu = Danmu.fromXml(content)
        return danmu.getData().mapNotNull { data ->
            if (data.param.isBlank()) null else data.param to data.text
        }
    }

    /**
     * 解析 JSON 弹幕：
     * - 精简结构 `{"data":[{"t":time,"m":mode,"c":color,"s":size,"n":text}]}`；
     * - 弹弹play 原始结构 `{"comments":[{"p":"time,mode,color,uid","m":text}]}`。
     */
    private fun parseJsonEntries(content: String): List<Pair<String, String>> {
        return try {
            val array = if (content.trimStart().startsWith("[")) {
                JSONArray(content)
            } else {
                val obj = JSONObject(content)
                obj.optJSONArray("data")
                    ?: obj.optJSONArray("comments")
                    ?: obj.optJSONArray("danmaku")
                    ?: return emptyList()
            }
            buildList {
                for (i in 0 until array.length()) {
                    val item = array.optJSONObject(i) ?: continue
                    // 弹弹play 原始条目：p 携带 时间,模式,颜色,用户ID，文本在 m
                    val p = item.optText("p")
                    if (p.isNotEmpty()) {
                        val text = item.optText("m", "text")
                        if (text.isEmpty()) continue
                        add(dandanplayParam(p) to text)
                        continue
                    }
                    val text = item.optText("n", "text")
                    if (text.isEmpty()) continue
                    val time = item.optDouble("t", item.optDouble("time", -1.0))
                    if (time < 0) continue
                    val mode = item.optInt("m", item.optInt("mode", 1))
                    val color = item.optLong("c", item.optLong("color", 0xFFFFFFL))
                    val size = item.optString("s", item.optString("size", "25"))
                    add("$time,$mode,$size,$color" to text)
                }
            }
        } catch (e: Throwable) {
            LOG.e(TAG, "解析 JSON 弹幕失败", e)
            emptyList()
        }
    }

    /**
     * 读取首个非空字符串字段。
     * org.json 会将 JSON null 转为字符串 "null"，需过滤，避免被当作有效弹幕文本。
     */
    private fun JSONObject.optText(vararg keys: String): String {
        for (key in keys) {
            val value = optString(key)
            if (value.isNotEmpty() && value != "null") return value
        }
        return ""
    }

    /**
     * p 字段统一为 `时间,模式,字号,颜色`。
     *
     * 5 段以上按 B 站标准 p（时间,模式,字号,颜色,...）直取，
     * 4 段按弹弹play 格式（时间,模式,颜色,用户ID）补默认字号——
     * 两种格式的字号与颜色位置不同，混用会把字号当颜色导致整屏变色。
     */
    private fun dandanplayParam(p: String): String {
        val arr = p.split(",")
        val time = arr.getOrNull(0)?.trim()?.toFloatOrNull() ?: 0f
        val mode = arr.getOrNull(1)?.trim()?.toIntOrNull() ?: 1
        val size = if (arr.size >= 5) {
            arr[2].trim().toFloatOrNull()?.takeIf { it > 0f } ?: DEFAULT_TEXT_SIZE
        } else {
            DEFAULT_TEXT_SIZE
        }
        val colorIndex = if (arr.size >= 5) 3 else 2
        val color = (arr.getOrNull(colorIndex)?.trim()?.toLongOrNull() ?: 0xFFFFFFL) and 0xFFFFFFL
        return "$time,$mode,${size.toInt()},$color"
    }

    /** B 站 mode → 引擎弹幕类型 */
    private fun mapType(mode: Int): Int = when (mode) {
        4 -> DanmakuType.BOTTOM
        5 -> DanmakuType.TOP
        6 -> DanmakuType.SCROLL_LR
        7 -> DanmakuType.SPECIAL
        // 9 为 BAS 高级弹幕（部分接口用 7 表示）；8 为已废弃的代码弹幕，内容不可渲染，按普通滚动降级
        9 -> DanmakuType.SPECIAL
        else -> DanmakuType.SCROLL_RL
    }

    /** 把单条原始弹幕（p 参数 + 文本）转换为中间条目；组合 BAS 拆为多条，无法渲染时返回空列表 */
    private fun buildRaws(param: String, text: String): List<RawDanmaku> {
        val values = param.split(",")
        if (values.size < 4) return emptyList()
        val mode = values[1].toIntOrNull() ?: return emptyList()
        val timeMs = ((values[0].toFloatOrNull() ?: 0f) * 1000).toLong()
        val textSize = (values[2].toFloatOrNull() ?: DEFAULT_TEXT_SIZE)
            // 字号 0/负数会让渲染层判定不可绘制而丢弃整条弹幕，归一为默认字号
            .takeIf { it > 0f } ?: DEFAULT_TEXT_SIZE
        // 保留 XML 原始颜色；随机颜色改由渲染期按文本哈希取色，切换无需重载
        val color = ((values[3].toLongOrNull() ?: 0xFFFFFFL) and 0xFFFFFFL).toInt() or
            0xFF000000.toInt()
        val type = mapType(mode)
        // 去除首尾空白（XML 条目可能带换行/空格），高级弹幕 JSON 数组判定依赖首尾括号
        val trimmed = text.trim()
        if (trimmed.isEmpty()) return emptyList()
        val isBas = type == DanmakuType.SPECIAL && trimmed.startsWith("[") && trimmed.endsWith("]")
        if (isBas) {
            // BAS 文本是坐标 JSON 数组而非表情标记，先取出内嵌文本再走富文本解析
            val parsedList = parseSpecialList(trimmed)
            if (!parsedList.isNullOrEmpty()) {
                val result = ArrayList<RawDanmaku>(parsedList.size)
                for ((motion, inner) in parsedList) {
                    val pieces = parsePieces(inner) ?: continue
                    result.add(RawDanmaku(timeMs, type, textSize, color, pieces, motion))
                }
                if (result.isNotEmpty()) return result
            }
            // 结构残缺的 BAS 不丢弃：取出内嵌文本按普通滚动弹幕呈现
            val fallback = basFallbackText(trimmed) ?: return emptyList()
            val pieces = parsePieces(decodeXmlString(fallback)) ?: return emptyList()
            return listOf(RawDanmaku(timeMs, DanmakuType.SCROLL_RL, textSize, color, pieces, null))
        }
        if (type == DanmakuType.SPECIAL) {
            // 标记为高级弹幕但不是坐标数组（部分接口复用 mode 7）：按普通滚动呈现
            val pieces = parsePieces(decodeXmlString(trimmed)) ?: return emptyList()
            return listOf(RawDanmaku(timeMs, DanmakuType.SCROLL_RL, textSize, color, pieces, null))
        }
        val decoded = decodeXmlString(trimmed)
        val pieces = parsePieces(decoded) ?: return emptyList()
        return listOf(RawDanmaku(timeMs, type, textSize, color, pieces, null))
    }

    /**
     * 构造图文混排片段：将 [img]url[/img] / [img=url] 图片标记 或
     * [表情名]/【表情名】/［表情名］/｛表情名｝ 等表情标记替换为图片片段。
     *
     * 采用直接扫描而非正则（正则会漏匹配嵌套/全角括号导致原文残留），
     * 按"开括号 → 首个闭合括号"取整段处理：命中词表 → 图片；
     * 未命中时形如正文的（【前方高能】）保留原文，其余表情占位符直接省略。
     * 返回 null 表示该弹幕没有可渲染内容，应丢弃。
     */
    private fun parsePieces(text: String): List<RawPiece>? {
        val hasToken = text.contains('[') || text.contains('【') || text.contains('［') ||
            text.contains('{') || text.contains('｛')
        if (!hasToken) return if (text.isBlank()) null else listOf(RawPiece.Text(text))
        val pieces = ArrayList<RawPiece>()
        val sb = StringBuilder()
        var hasImage = false
        var last = 0
        var i = 0
        val len = text.length
        fun flush() {
            if (sb.isNotEmpty()) {
                pieces.add(RawPiece.Text(sb.toString()))
                sb.setLength(0)
            }
        }
        while (i < len) {
            val c = text[i]
            // 孤立闭合括号（]】］}｝）：标记残缺/省略后的残留，直接省略避免原文残留
            if (c == ']' || c == '】' || c == '］' || c == '}' || c == '｝') {
                sb.append(text, last, i)
                last = i + 1
                i++
                continue
            }
            val close: Char = when (c) {
                '[' -> ']'
                '【' -> '】'
                '［' -> '］'
                '{' -> '}'
                '｛' -> '｝'
                else -> {
                    i++
                    continue
                }
            }
            // 取"开括号 → 首个闭合括号"整段作为标记；无闭合则视为普通文本保留
            val end = text.indexOf(close, i + 1)
            if (end < 0) {
                i++
                continue
            }
            sb.append(text, last, i)
            val token = text.substring(i, end + 1)
            var next = end + 1
            val url = if (token.equals("[img]", ignoreCase = true)) {
                // [img]url[/img]：闭合段仅为 [img]，URL 在 [/img] 内，联动取整段
                val closeImg = text.indexOf("[/img]", next, ignoreCase = true)
                if (closeImg >= 0) {
                    val u = text.substring(next, closeImg).trim()
                    next = closeImg + "[/img]".length
                    u.ifBlank { null }
                } else {
                    null
                }
            } else {
                resolveRichToken(token)
            }
            if (url != null) {
                hasImage = true
                flush()
                pieces.add(RawPiece.Image(url))
            } else if (shouldKeepToken(token)) {
                // 词表未命中但形如正文强调（【前方高能】之类）：按原文保留
                sb.append(token)
            }
            // 其余是解析失败的表情占位符：直接省略，避免 [xxx] 之类的标记原样上屏
            last = next
            i = next
        }
        sb.append(text, last, len)
        flush()
        if (pieces.isEmpty()) return null
        // 无任何图片映射时退回纯文本，避免渲染层做多余的逐段排版
        return if (hasImage) pieces else listOf(RawPiece.Text(pieces.joinToString("") {
            (it as? RawPiece.Text)?.value.orEmpty()
        }))
    }

    /** [img=url]（= 两侧允许空格）图片标记的 URL 提取 */
    private val IMG_URL = Regex("^img\\s*=\\s*(.+)$", RegexOption.IGNORE_CASE)

    /** 解析单个富文本标记（含括号）为图片地址：`[img=url]` 直接取 URL；
     *  `[表情名]`/`【表情名】`/`［表情名］` 查表情词表（键统一为半角方括号格式），无映射返回 null */
    private fun resolveRichToken(token: String): String? {
        if (token.length < 2) return null
        val inner = token.substring(1, token.length - 1).trim()
        if (inner.isEmpty()) return null
        val url = IMG_URL.matchEntire(inner)?.groupValues?.get(1)?.trim()
        if (!url.isNullOrBlank()) return url
        return DanmuEmote.getUrl("[$inner]")
    }

    /**
     * 未命中表情词表的标记：只有白名单里的正文强调按原文保留，
     * 其余（剧集专属表情 [xx-雪中]、英文代码、短词等）一律视为失效表情省略。
     */
    private fun shouldKeepToken(token: String): Boolean =
        token.substring(1, token.length - 1).trim() in KEEP_TEXT_TOKENS

    /**
     * 解析一条或多条高级弹幕（B 站 BAS）。
     *
     * 单条格式：`[起始x, 起始y, "起始alpha-结束alpha", 显示时长秒, 文本, 旋转Z, 旋转Y,
     * 结束x, 结束y, 位移时长秒, 位移延迟秒, 路径或描边开关]`。
     * 顶层元素为多个数组时按组合弹幕逐条解析，并统一按坐标范围推断设计画布；
     * 末位字段优先识别 true/false 描边开关，其余按多段路径解析。
     *
     * @return 每条含运动参数与内嵌文本；格式不合法返回 null
     */
    private fun parseSpecialList(text: String): List<Pair<DanmakuMotion, String>>? {
        val top = try {
            JSONArray(text)
        } catch (_: Throwable) {
            return null
        }
        if (top.length() == 0) return null
        val partList = ArrayList<Array<String>>()
        if (top.opt(0) is JSONArray) {
            for (i in 0 until top.length()) {
                val sub = top.optJSONArray(i) ?: continue
                partList.add(Array(sub.length()) { sub.optString(it) })
            }
        } else {
            partList.add(Array(top.length()) { top.optString(it) })
        }
        if (partList.isEmpty()) return null
        val (designW, designH) = resolveBasDesign(partList)
        val result = ArrayList<Pair<DanmakuMotion, String>>(partList.size)
        for (parts in partList) {
            parseSpecialParts(parts, designW, designH)?.let { result.add(it) }
        }
        return result.ifEmpty { null }
    }

    /** 从坐标数组推断该组 BAS 使用的设计画布：默认 672×438，坐标越界时匹配最近的标准画布 */
    private fun resolveBasDesign(partList: List<Array<String>>): Pair<Float, Float> {
        var maxX = 0f
        var maxY = 0f
        fun consider(raw: String?, isX: Boolean) {
            val value = raw?.trim()?.toFloatOrNull() ?: return
            // (0,1) 区间的小数按百分比换算，不参与画布推断
            if (value <= 1f) return
            if (isX) {
                if (value > maxX) maxX = value
            } else if (value > maxY) {
                maxY = value
            }
        }
        for (parts in partList) {
            consider(parts.getOrNull(0), true)
            consider(parts.getOrNull(1), false)
            if (parts.size >= 11) {
                consider(parts[7], true)
                consider(parts[8], false)
            }
            val tail = parts.getOrNull(11)?.trim().orEmpty()
            if (!tail.equals("true", true) && !tail.equals("false", true)) {
                for (segment in tail.split('-')) {
                    val fields = segment.split(',')
                    if (fields.size >= 4) {
                        consider(fields[0], true)
                        consider(fields[1], false)
                    }
                }
            }
        }
        return when {
            maxX <= DanmakuMetrics.DESIGN_WIDTH && maxY <= DanmakuMetrics.DESIGN_HEIGHT ->
                DanmakuMetrics.DESIGN_WIDTH to DanmakuMetrics.DESIGN_HEIGHT
            maxX <= 1000f && maxY <= 562f -> 1000f to 562f
            maxX <= 1280f && maxY <= 720f -> 1280f to 720f
            else -> 1920f to 1080f
        }
    }

    private fun parseSpecialParts(
        parts: Array<String>,
        designW: Float,
        designH: Float
    ): Pair<DanmakuMotion, String>? {
        if (parts.size < 5 || parts[4].isEmpty()) return null
        val startX = designCoord(parts[0], designW) ?: return null
        val startY = designCoord(parts[1], designH) ?: return null
        val alphaParts = parts[2].split("-")
        val startAlpha = (alphaParts.getOrNull(0)?.toFloatOrNull() ?: 1f).coerceIn(0f, 1f)
        val endAlpha = (alphaParts.getOrNull(1)?.toFloatOrNull() ?: startAlpha).coerceIn(0f, 1f)
        val showDuration = ((parts[3].toFloatOrNull() ?: 4f) * 1000).toLong().coerceAtLeast(1L)
        val rotateZ = parts.getOrNull(5)?.toFloatOrNull() ?: 0f
        val rotateY = parts.getOrNull(6)?.toFloatOrNull() ?: 0f
        var endX = startX
        var endY = startY
        var moveDuration = 0L
        var moveDelay = 0L
        if (parts.size >= 11) {
            endX = designCoord(parts[7], designW) ?: endX
            endY = designCoord(parts[8], designH) ?: endY
            // BAS 的位移时长/延迟以秒为单位，统一换算为毫秒
            moveDuration = ((parts[9].toFloatOrNull() ?: 0f) * 1000).toLong()
            moveDelay = ((parts[10].toFloatOrNull() ?: 0f) * 1000).toLong()
        }
        // 末位字段在不同来源里有两种含义：优先识别描边开关（true/false），其余按多段路径串解析
        val tail = parts.getOrNull(11)?.trim().orEmpty()
        val shadowSwitch = tail.equals("true", ignoreCase = true) || tail.equals("false", ignoreCase = true)
        val path = if (shadowSwitch) null else parseMotionPath(tail, designW, designH)

        val frames = ArrayList<DanmakuKeyframe>(8)
        if (moveDelay > 0L) {
            frames.add(DanmakuKeyframe(startX, startY, startAlpha, moveDelay))
        }
        if (!path.isNullOrEmpty()) {
            frames.addAll(path)
        } else if (moveDuration > 0L) {
            frames.add(DanmakuKeyframe(endX, endY, endAlpha, moveDuration))
        }
        val keyframes = ArrayList<DanmakuKeyframe>(frames.size + 1)
        if (frames.isEmpty()) {
            // 纯静止弹幕：整段原地停留，结束时淡到目标透明度
            keyframes.add(DanmakuKeyframe(startX, startY, endAlpha, showDuration))
        } else {
            // 轨迹总时长超出显示时长时按比例压缩，保证运动在可见期内完成
            val totalFrames = frames.sumOf { it.durationMs }
            if (totalFrames > showDuration && totalFrames > 0L) {
                val ratio = showDuration.toDouble() / totalFrames
                for (frame in frames) {
                    keyframes.add(
                        DanmakuKeyframe(
                            frame.x, frame.y, frame.alpha,
                            (frame.durationMs * ratio).toLong().coerceAtLeast(1L)
                        )
                    )
                }
            } else {
                keyframes.addAll(frames)
            }
            val last = keyframes.lastOrNull()
            val restX = last?.x ?: endX
            val restY = last?.y ?: endY
            val restAlpha = last?.alpha ?: endAlpha
            // 轨迹结束后停在终点，直到整条弹幕消失
            val used = keyframes.fold(0L) { acc, frame -> acc + frame.durationMs }
            val remain = showDuration - used
            if (remain > 0L) {
                keyframes.add(DanmakuKeyframe(restX, restY, restAlpha, remain))
            }
        }
        return DanmakuMotion(
            startX = startX,
            startY = startY,
            startAlpha = startAlpha,
            showDurationMs = showDuration,
            rotateZ = rotateZ,
            rotateY = rotateY,
            noShadow = shadowSwitch && tail.equals("true", ignoreCase = true),
            keyframes = keyframes,
            designWidth = designW,
            designHeight = designH
        ) to decodeXmlString(parts[4])
    }

    /**
     * 解析 BAS 路径串：`x,y,alpha,time-x,y,alpha,time`，时间单位为毫秒。
     * 返回 null 表示该字段不是合法路径（例如描边开关或残缺数据）。
     */
    private fun parseMotionPath(raw: String, designW: Float, designH: Float): List<DanmakuKeyframe>? {
        if (!raw.contains(',')) return null
        val frames = ArrayList<DanmakuKeyframe>()
        for (segment in raw.split('-')) {
            val fields = segment.split(',')
            if (fields.size < 4) return null
            val x = designCoord(fields[0], designW) ?: return null
            val y = designCoord(fields[1], designH) ?: return null
            val alpha = (fields[2].toFloatOrNull() ?: 1f).coerceIn(0f, 1f)
            val duration = (fields[3].toFloatOrNull() ?: 0f).toLong().coerceAtLeast(0L)
            frames.add(DanmakuKeyframe(x, y, alpha, duration))
        }
        return frames.ifEmpty { null }
    }

    /** BAS 结构不合法时提取内嵌文本（坐标数组下标 4）：解析失败的弹幕仍以普通滚动呈现 */
    private fun basFallbackText(text: String): String? {
        val array = try {
            JSONArray(text)
        } catch (_: Throwable) {
            return null
        }
        return array.optString(4).takeIf { it.isNotBlank() }
    }

    /** 坐标换算：仅 (0,1) 区间的小数视为相对设计尺寸的百分比，其余按设计坐标直取 */
    private fun designCoord(raw: String, designSize: Float): Float? {
        val value = raw.trim().toFloatOrNull() ?: return null
        // 1 在设计像素坐标里是合法值（贴边），不能当成 100%
        return if (value > 0f && value < 1f) value * designSize else value
    }

    private fun decodeXmlString(title: String): String {
        var result = title
        if (result.contains("&amp;")) result = result.replace("&amp;", "&")
        if (result.contains("&quot;")) result = result.replace("&quot;", "\"")
        if (result.contains("&gt;")) result = result.replace("&gt;", ">")
        if (result.contains("&lt;")) result = result.replace("&lt;", "<")
        if (result.contains("&apos;")) result = result.replace("&apos;", "'")
        // 数字实体兜底解码（含 UTF-16 代理对），复用 Danmu 实现避免逻辑分叉
        if (result.contains("&#")) {
            result = Danmu.decodeNumericEntities(result)
        }
        return result
    }

    /** 中间条目物化为渲染条目：图片片段按预取结果替换，全部缺失时回退纯文字 */
    private fun toItem(raw: RawDanmaku, images: Map<String, ImageAsset>): DanmakuItem? {
        val text = buildString {
            raw.pieces.forEach { if (it is RawPiece.Text) append(it.value) }
        }
        val hasImage = raw.pieces.any { it is RawPiece.Image }
        if (!hasImage) {
            if (text.isBlank()) return null
            val (body, sourceMergeCount) = splitSourceMergeSuffix(text)
            return DanmakuItem(
                raw.timeMs, raw.type, body, raw.textSize, raw.color, null, raw.motion,
                effect = detectParticleEffect(body),
                sourceMergeCount = sourceMergeCount
            )
        }
        val segments = ArrayList<DanmakuSegment>(raw.pieces.size)
        for (piece in raw.pieces) {
            when (piece) {
                is RawPiece.Text -> if (piece.value.isNotEmpty()) {
                    segments.add(DanmakuSegment.Text(piece.value))
                }

                is RawPiece.Image -> images[piece.url]?.let { segments.add(DanmakuSegment.Image(it.bitmap)) }
            }
        }
        if (segments.none { it is DanmakuSegment.Image }) {
            // 图片全部加载失败：保留文字部分，纯表情弹幕直接丢弃
            if (text.isBlank()) return null
            val (body, sourceMergeCount) = splitSourceMergeSuffix(text)
            return DanmakuItem(
                raw.timeMs, raw.type, body, raw.textSize, raw.color, null, raw.motion,
                effect = detectParticleEffect(body),
                sourceMergeCount = sourceMergeCount
            )
        }
        // 仅单张图片弹幕启用 GIF 逐帧播放：混排文本/多图时保持整条烘焙位图，避免局部动画错位
        val gif = (raw.pieces.singleOrNull() as? RawPiece.Image)
            ?.let { images[it.url]?.gif }
        return DanmakuItem(
            raw.timeMs, raw.type, text, raw.textSize, raw.color, segments, raw.motion,
            gif = gif, effect = detectParticleEffect(text)
        )
    }

    /** 拆分源侧合并后缀（如「原文 x2」），返回正文与初始合并数量 */
    private fun splitSourceMergeSuffix(text: String): Pair<String, Int> {
        val match = SOURCE_MERGE_SUFFIX.matchEntire(text) ?: return text to 1
        val count = match.groupValues[2].toIntOrNull() ?: return text to 1
        val base = match.groupValues[1]
        if (base.isEmpty() || count < 2) return text to 1
        return base to count
    }

    /** 按弹幕文本关键词解析全屏特效：同类关键词只在命中时返回一种，未命中不触发 */
    private fun detectParticleEffect(text: String): Int {
        if (text.isEmpty()) return DanmakuParticleEffect.OFF
        return when {
            WARN_KEYWORDS.any { text.contains(it) } -> DanmakuParticleEffect.WARNING
            COIN_KEYWORDS.any { text.contains(it) } -> DanmakuParticleEffect.COIN
            CONFETTI_KEYWORDS.any { text.contains(it) } -> DanmakuParticleEffect.CONFETTI
            METEOR_KEYWORDS.any { text.contains(it) } -> DanmakuParticleEffect.METEOR
            STAR_KEYWORDS.any { text.contains(it) } -> DanmakuParticleEffect.STAR
            HEART_KEYWORDS.any { text.contains(it) } -> DanmakuParticleEffect.HEART
            BUBBLE_KEYWORDS.any { text.contains(it) } -> DanmakuParticleEffect.BUBBLE
            PETALS_KEYWORDS.any { text.contains(it) } -> DanmakuParticleEffect.PETALS
            FIREWORK_KEYWORDS.any { text.contains(it) } -> DanmakuParticleEffect.FIREWORK
            SNOW_KEYWORDS.any { text.contains(it) } -> DanmakuParticleEffect.SNOW
            else -> DanmakuParticleEffect.OFF
        }
    }
    //endregion

    /** 缺省弹幕字号（B 站单位） */
    private const val DEFAULT_TEXT_SIZE = 25f

    /** 后缀分隔空白：源侧用细空格 U+200A 等 Unicode 空白（Java \s 不包含） */
    private const val MERGE_SPACE = "[\\s\\u00A0\\u1680\\u2000-\\u200A\\u200B\\u202F\\u205F\\u3000\\uFEFF]*"

    /** 源侧合并数量后缀：原文 x2 / 原文×264（数量限 1~4 位数字） */
    private val SOURCE_MERGE_SUFFIX = Regex("(.+?)$MERGE_SPACE[xX×]$MERGE_SPACE([0-9]{1,4})$MERGE_SPACE")

    /** 全屏特效触发关键词：按声明顺序取第一个命中，未命中不触发 */
    private val WARN_KEYWORDS = listOf("前方高能", "高能预警", "核能预警")
    private val COIN_KEYWORDS = listOf("红包", "发财", "暴富", "欧皇", "金币", "中奖")
    private val CONFETTI_KEYWORDS = listOf("礼花", "彩带", "庆祝", "恭喜", "夺冠", "胜利", "生日快乐", "生日")
    private val METEOR_KEYWORDS = listOf("流星", "许愿", "愿望", "星愿")
    private val STAR_KEYWORDS = listOf("星星", "闪耀", "名场面", "封神", "神作")
    private val HEART_KEYWORDS = listOf("爱心", "表白", "awsl", "爱你", "心动", "比心")
    private val BUBBLE_KEYWORDS = listOf("泡泡", "治愈", "夏天", "海风", "清新")
    private val PETALS_KEYWORDS = listOf("花瓣", "玫瑰", "浪漫", "花海", "梅花", "撒花", "完结撒花")
    private val FIREWORK_KEYWORDS = listOf("烟花", "过年", "新年", "除夕", "跨年")
    private val SNOW_KEYWORDS = listOf("下雪", "雪花", "初雪", "雪景", "冬天")
}
