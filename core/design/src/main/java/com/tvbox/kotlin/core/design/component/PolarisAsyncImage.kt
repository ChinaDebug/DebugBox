package com.tvbox.kotlin.core.design.component

import android.content.Context
import androidx.compose.material3.ColorScheme
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import com.tvbox.kotlin.core.design.R
import androidx.core.graphics.drawable.toBitmap
import coil3.SingletonImageLoader
import coil3.asDrawable
import coil3.compose.AsyncImage
import coil3.network.NetworkHeaders
import coil3.network.httpHeaders
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import com.google.gson.Gson
import com.google.gson.JsonObject
import com.materialkolor.PaletteStyle
import com.materialkolor.dynamicColorScheme
import com.tvbox.kotlin.core.common.util.BlurUtils
import com.tvbox.kotlin.core.common.util.DefaultConfig
import com.tvbox.kotlin.core.common.util.UA
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.net.URL
import java.net.URLDecoder
import java.util.concurrent.ConcurrentHashMap

/**
 * Compose 图片加载入口。
 * 复用旧 View 层的 URL 约定：剥离 @Headers/@Cookie/@User-Agent/@Referer 内嵌请求头，
 * 豆瓣图床自动补 Referer 与 UA。图片源需在 Application 注册 SingletonImageLoader。
 */
@Composable
fun PolarisAsyncImage(
    url: String?,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    contentScale: ContentScale = ContentScale.Crop,
    alignment: Alignment = Alignment.Center,
) {
    val context = LocalContext.current
    if (url.isNullOrBlank()) {
        PosterPlaceholder(modifier)
        return
    }
    val request = remember(url) { buildImageRequest(context, url) }
    var failed by remember(url) { mutableStateOf(false) }
    Box(modifier) {
        if (failed) {
            PosterPlaceholder(Modifier.matchParentSize())
        } else {
            AsyncImage(
                model = request,
                contentDescription = contentDescription,
                modifier = Modifier.matchParentSize(),
                contentScale = contentScale,
                alignment = alignment,
                onError = { failed = true },
            )
        }
    }
}

/** 无海报/加载失败时的占位：使用内置透明占位图 */
@Composable
private fun PosterPlaceholder(modifier: Modifier) {
    Image(
        painter = painterResource(R.drawable.img_poster_placeholder),
        contentDescription = null,
        modifier = modifier,
        contentScale = ContentScale.Fit,
        alignment = Alignment.Center,
    )
}

/**
 * 取色流程：把海报缩到 24×24 采样，按色相占比挑出主色（ImagePalette.seedOf），
 * 再做 HomeBackdrop.surfaceOf 的低饱和表面处理。全程不模糊、不叠压暗层。
 */
suspend fun samplePosterSurfaceColor(context: Context, rawUrl: String, dark: Boolean = true): Color? {
    // URL 级缓存：Hero 切换时直接命中预取结果，避免采样延迟导致背景色滞后
    backdropColorCache[rawUrl to dark]?.let { return it }
    return withContext(Dispatchers.IO) {
        runCatching {
            val loader = SingletonImageLoader.get(context)
            // 取色只需缩略图：大图解码是 Hero 切换掉帧的主因，统一降级为 s_ratio 小图
            val sampleUrl = rawUrl
                .replace("/l_ratio_poster/", "/s_ratio_poster/")
                .replace("/m_ratio_poster/", "/s_ratio_poster/")
            // 独立 memoryCacheKey：避免 24×24 的取色图污染正常海报的缓存导致显示模糊
            val request = buildImageRequest(context, sampleUrl, sampleSize = COLOR_SAMPLE_SIZE)
                .newBuilder()
                .memoryCacheKey("poster-color:$sampleUrl")
                .build()
            val result = loader.execute(request)
            val image = (result as? SuccessResult)?.image ?: return@runCatching null
            val raw = image.asDrawable(context.resources).toBitmap()
            // Coil 默认解码为 HARDWARE bitmap，无法读取像素，复制成 ARGB_8888
            val bitmap = raw.copy(android.graphics.Bitmap.Config.ARGB_8888, false) ?: raw
            val width = bitmap.width
            val height = bitmap.height
            if (width <= 0 || height <= 0) return@runCatching null
            val pixels = IntArray(width * height)
            bitmap.getPixels(pixels, 0, width, 0, 0, width, height)
            val seed = pickSeedColor(pixels) ?: return@runCatching null
            // 用 Material 动态取色（material-kolor）从海报主色生成配色，
            // 再取 primaryContainer 与 surfaceContainer 混合 35%，作为 Hero 下方背景色
            val scheme = backdropSchemeCache.getOrPut(seed to dark) {
                dynamicColorScheme(
                    seedColor = Color(seed),
                    isDark = dark,
                    style = PaletteStyle.TonalSpot,
                )
            }
            lerp(scheme.primaryContainer, scheme.surfaceContainer, BACKDROP_TINT_BLEND)
        }.getOrNull().also { color ->
            if (color != null) backdropColorCache[rawUrl to dark] = color
        }
    }
}

/** 同步读取已缓存的取色结果：Hero 滑动切换时可立即拿到颜色，避免先闪回主题底色 */
fun peekPosterSurfaceColor(rawUrl: String?, dark: Boolean): Color? =
    rawUrl?.let { backdropColorCache[it to dark] }

/** 背景虚化图的解码宽度：虚化后放大铺满，低分辨率即可，避免整张大图参与模糊 */
private const val BLUR_POSTER_SIZE = 160

/** 虚化半径（以解码后的缩略图为基准） */
private const val BLUR_POSTER_RADIUS = 12f

/** 同时缓存的虚化背景图数量上限：海报切换不无限占用内存 */
private const val BLUR_POSTER_CACHE_LIMIT = 6

/** URL -> 虚化背景图，页面反复进出时避免重复解码与模糊 */
private val blurredPosterCache = ConcurrentHashMap<String, ImageBitmap>()

/** 同步读取已缓存的虚化背景图 */
fun peekBlurredPoster(rawUrl: String?): ImageBitmap? = rawUrl?.let { blurredPosterCache[it] }

/** 解码海报并做一次性高斯模糊，与横屏壁纸虚化共用 [BlurUtils] */
suspend fun loadBlurredPoster(context: Context, rawUrl: String): ImageBitmap? {
    blurredPosterCache[rawUrl]?.let { return it }
    return withContext(Dispatchers.IO) {
        runCatching {
            val loader = SingletonImageLoader.get(context)
            val sampleUrl = rawUrl
                .replace("/l_ratio_poster/", "/s_ratio_poster/")
                .replace("/m_ratio_poster/", "/s_ratio_poster/")
            // 独立 memoryCacheKey：与取色/亮度采样的小图区分，避免互相命中
            val request = buildImageRequest(context, sampleUrl, sampleSize = BLUR_POSTER_SIZE)
                .newBuilder()
                .memoryCacheKey("poster-blur:$sampleUrl")
                .build()
            val image = (loader.execute(request) as? SuccessResult)?.image ?: return@runCatching null
            val raw = image.asDrawable(context.resources).toBitmap()
            // Coil 默认解码为 HARDWARE bitmap，模糊需要可读写的 ARGB_8888
            val source = raw.copy(android.graphics.Bitmap.Config.ARGB_8888, false) ?: raw
            val blurred = BlurUtils.blurWallpaper(context, source, BLUR_POSTER_RADIUS) ?: source
            blurred.asImageBitmap()
        }.getOrNull().also { bitmap ->
            if (bitmap != null) {
                if (blurredPosterCache.size >= BLUR_POSTER_CACHE_LIMIT) blurredPosterCache.clear()
                blurredPosterCache[rawUrl] = bitmap
            }
        }
    }
}

/** 背景亮度采样用的缩略图尺寸：比取色图更大，区域均值才能反映局部明暗 */
private const val LUMINANCE_SAMPLE_SIZE = 64

/**
 * 一次解码采样本张海报多个屏幕竖直区间（0..1，按 [ContentScale.Crop] 铺满映射）的平均亮度。
 * 叠加在海报上的文字按各自所在区间的亮度决定深/浅，比主色或全图均值更贴近实际局部背景。
 */
suspend fun samplePosterRegionLuminances(
    context: Context,
    rawUrl: String,
    screenAspect: Float,
    regions: List<Pair<Float, Float>>,
): FloatArray? {
    if (regions.isEmpty()) return null
    val key = luminanceCacheKey(rawUrl, screenAspect, regions)
    posterLuminanceCache[key]?.let { return it }
    return withContext(Dispatchers.IO) {
        runCatching {
            val loader = SingletonImageLoader.get(context)
            val sampleUrl = rawUrl
                .replace("/l_ratio_poster/", "/s_ratio_poster/")
                .replace("/m_ratio_poster/", "/s_ratio_poster/")
            // 独立 memoryCacheKey：与取色用的 24×24 图区分，避免命中过小尺寸导致采样失真
            val request = buildImageRequest(context, sampleUrl, sampleSize = LUMINANCE_SAMPLE_SIZE)
                .newBuilder()
                .memoryCacheKey("poster-luminance:$sampleUrl")
                .build()
            val image = (loader.execute(request) as? SuccessResult)?.image ?: return@runCatching null
            val raw = image.asDrawable(context.resources).toBitmap()
            val bitmap = raw.copy(android.graphics.Bitmap.Config.ARGB_8888, false) ?: raw
            val width = bitmap.width
            val height = bitmap.height
            if (width <= 0 || height <= 0 || screenAspect <= 0f) return@runCatching null
            val pixels = IntArray(width * height)
            bitmap.getPixels(pixels, 0, width, 0, 0, width, height)
            // Crop 铺满：图片比屏幕更宽时按高度铺满裁左右，否则按宽度铺满裁上下
            val imgAspect = width.toFloat() / height
            val dispHeight = if (imgAspect >= screenAspect) 1f else screenAspect / imgAspect
            val offsetY = (dispHeight - 1f) / 2f
            FloatArray(regions.size) { i ->
                val (top, bottom) = regions[i]
                val startRow = (((top * dispHeight) + offsetY) / dispHeight * height).toInt()
                    .coerceIn(0, height - 1)
                val endRow = (((bottom * dispHeight) + offsetY) / dispHeight * height).toInt()
                    .coerceIn(startRow + 1, height)
                var sum = 0.0
                var count = 0
                for (row in startRow until endRow) {
                    val base = row * width
                    for (col in 0 until width) {
                        sum += Color(pixels[base + col]).luminance()
                        count++
                    }
                }
                (sum / count).toFloat()
            }
        }.getOrNull().also { value ->
            if (value != null) posterLuminanceCache[key] = value
        }
    }
}

/** 同步读取已采样的背景亮度（未采样过返回 null） */
fun peekPosterRegionLuminances(
    rawUrl: String?,
    screenAspect: Float,
    regions: List<Pair<Float, Float>>,
): FloatArray? = rawUrl?.let { posterLuminanceCache[luminanceCacheKey(it, screenAspect, regions)] }

private fun luminanceCacheKey(
    rawUrl: String,
    screenAspect: Float,
    regions: List<Pair<Float, Float>>,
): String = buildString {
    append(rawUrl).append('|').append((screenAspect * 100).toInt())
    regions.forEach { append('|').append(it.first).append('-').append(it.second) }
}

private val posterLuminanceCache = ConcurrentHashMap<String, FloatArray>()

/** 背景亮度采样结果的 Compose 入口：同步命中缓存，未命中时异步采样 */
@Composable
fun rememberPosterRegionLuminances(
    rawUrl: String?,
    screenAspect: Float,
    regions: List<Pair<Float, Float>>,
): List<Float?> {
    val context = LocalContext.current
    var value by remember(rawUrl, screenAspect, regions) {
        mutableStateOf(
            peekPosterRegionLuminances(rawUrl, screenAspect, regions)?.toList()
                ?: List<Float?>(regions.size) { null }
        )
    }
    LaunchedEffect(rawUrl, screenAspect, regions) {
        if (rawUrl.isNullOrBlank()) return@LaunchedEffect
        val cached = peekPosterRegionLuminances(rawUrl, screenAspect, regions)
        if (cached != null) {
            value = cached.toList()
            return@LaunchedEffect
        }
        samplePosterRegionLuminances(context, rawUrl, screenAspect, regions)?.let { value = it.toList() }
    }
    return value
}

/** Hero 背景：primaryContainer 与 surfaceContainer 的混合比例 */
private const val BACKDROP_TINT_BLEND = 0.35f

/** seed + 明暗 -> 完整配色，避免重复计算 palette */
private val backdropSchemeCache = ConcurrentHashMap<Pair<Int, Boolean>, ColorScheme>()

/** URL + 明暗 -> 取色结果，供 Hero 预取与切换复用 */
private val backdropColorCache = ConcurrentHashMap<Pair<String, Boolean>, Color>()

private const val COLOR_SAMPLE_SIZE = 24
private const val BUCKET_SHIFT = 4
private const val HUE_BUCKETS = 360
private const val HUE_WINDOW_BACK = 14
private const val HUE_WINDOW_FORWARD = 15
private const val SOFT_CHROMA = 30
private const val CUTOFF_CHROMA = 10
private const val CUTOFF_PROPORTION = 0.01f
private const val WEIGHT_PROPORTION = 0.7f
private const val WEIGHT_CHROMA = 0.2f

private data class SeedSample(val r: Int, val g: Int, val b: Int, val count: Int)

/** 按色相占比 + 色度评分挑主色（ImagePalette.pickSeedColor） */
private fun pickSeedColor(pixels: IntArray): Int? {
    if (pixels.isEmpty()) return null
    val bucketCount = 1 shl (3 * (8 - BUCKET_SHIFT))
    val counts = IntArray(bucketCount)
    val sumR = IntArray(bucketCount)
    val sumG = IntArray(bucketCount)
    val sumB = IntArray(bucketCount)
    for (pixel in pixels) {
        if (((pixel ushr 24) and 0xFF) == 0) continue
        val r = (pixel shr 16) and 0xFF
        val g = (pixel shr 8) and 0xFF
        val b = pixel and 0xFF
        val index = ((r shr BUCKET_SHIFT) shl (2 * (8 - BUCKET_SHIFT))) or
            ((g shr BUCKET_SHIFT) shl (8 - BUCKET_SHIFT)) or
            (b shr BUCKET_SHIFT)
        counts[index]++
        sumR[index] += r
        sumG[index] += g
        sumB[index] += b
    }

    val samples = ArrayList<SeedSample>()
    var total = 0
    for (i in counts.indices) {
        val count = counts[i]
        if (count == 0) continue
        samples.add(SeedSample(sumR[i] / count, sumG[i] / count, sumB[i] / count, count))
        total += count
    }
    if (total <= 0) return null

    val huePopulation = FloatArray(HUE_BUCKETS)
    val hues = IntArray(samples.size)
    for (index in samples.indices) {
        val sample = samples[index]
        val hue = hueOf(sample.r, sample.g, sample.b)
        hues[index] = hue
        if (perceivedChromaOf(sample.r, sample.g, sample.b) >= CUTOFF_CHROMA) {
            huePopulation[hue] += sample.count.toFloat()
        }
    }
    val excited = FloatArray(HUE_BUCKETS)
    for (hue in 0 until HUE_BUCKETS) {
        val proportion = huePopulation[hue] / total
        if (proportion == 0f) continue
        for (offset in -HUE_WINDOW_BACK..HUE_WINDOW_FORWARD) {
            excited[(hue + offset + HUE_BUCKETS) % HUE_BUCKETS] += proportion
        }
    }

    var best: SeedSample? = null
    var bestScore = Float.NEGATIVE_INFINITY
    for (index in samples.indices) {
        val sample = samples[index]
        val chroma = perceivedChromaOf(sample.r, sample.g, sample.b)
        val proportion = excited[hues[index]]
        if (chroma < CUTOFF_CHROMA || proportion <= CUTOFF_PROPORTION) continue
        val score = proportion * 100f * WEIGHT_PROPORTION +
            (SOFT_CHROMA - kotlin.math.abs(chroma - SOFT_CHROMA)) * WEIGHT_CHROMA
        if (score > bestScore) {
            bestScore = score
            best = sample
        }
    }
    val picked = best ?: return null
    return (0xFF shl 24) or (picked.r shl 16) or (picked.g shl 8) or picked.b
}

private fun perceivedChromaOf(r: Int, g: Int, b: Int): Int {
    val max = maxOf(r, g, b)
    val min = minOf(r, g, b)
    return (max - min) * (255 - min) / 255
}

private fun hueOf(r: Int, g: Int, b: Int): Int {
    val max = maxOf(r, g, b)
    val delta = max - minOf(r, g, b)
    if (delta == 0) return 0
    val hue = when (max) {
        r -> 60f * ((g - b).toFloat() / delta)
        g -> 60f * (2f + (b - r).toFloat() / delta)
        else -> 60f * (4f + (r - g).toFloat() / delta)
    }
    return (((hue % 360f) + 360f) % 360f).toInt()
}

private fun buildImageRequest(
    context: Context,
    rawUrl: String,
    sampleSize: Int? = null,
): ImageRequest {
    val (cleanUrl, headers) = parseImageUrl(context, rawUrl)
    val builder = ImageRequest.Builder(context).data(cleanUrl)
    if (sampleSize != null) builder.size(sampleSize)
    if (headers.isNotEmpty()) {
        val builderHeaders = NetworkHeaders.Builder()
        headers.forEach { (key, value) -> builderHeaders.set(key, value) }
        builder.httpHeaders(builderHeaders.build())
    }
    return builder.build()
}

private fun parseImageUrl(context: Context, url: String?): Pair<String, Map<String, String>> {
    if (url.isNullOrBlank()) return "" to emptyMap()
    var u = DefaultConfig.fixImageUrl(DefaultConfig.checkReplaceProxy(url.trim()))
    if (u.startsWith("data:")) return u to emptyMap()

    var header: String? = null
    var referer: String? = null
    var ua = UA.random(context)
    var cookie: String? = null

    if (u.contains("doubanio.com") && !u.contains("@Referer=") && !u.contains("@User-Agent=")) {
        u += "@Referer=https://api.douban.com/@User-Agent=$ua"
    }
    if (u.contains("@Headers=")) {
        header = u.split("@Headers=")[1].split("@")[0].let {
            try {
                URLDecoder.decode(it, "UTF-8")
            } catch (_: Throwable) {
                it
            }
        }
    }
    if (u.contains("@Cookie=")) cookie = u.split("@Cookie=")[1].split("@")[0]
    if (u.contains("@User-Agent=")) ua = u.split("@User-Agent=")[1].split("@")[0]
    if (u.contains("@Referer=")) referer = u.split("@Referer=")[1].split("@")[0]
    u = u.split("@")[0]
    if (u.isBlank()) return "" to emptyMap()

    val headers = HashMap<String, String>()
    if (!header.isNullOrBlank()) {
        try {
            val json: JsonObject = Gson().fromJson(header, JsonObject::class.java)
            json.keySet().forEach { key ->
                json.get(key)?.takeIf { it.isJsonPrimitive }?.asString?.let { headers[key] = it }
            }
        } catch (_: Throwable) {
        }
    } else {
        if (!cookie.isNullOrBlank()) headers["Cookie"] = cookie
        headers["User-Agent"] = ua
        if (!referer.isNullOrBlank()) headers["Referer"] = referer
    }
    try {
        URL(u).host?.let { headers["Host"] = it }
    } catch (_: Throwable) {
    }
    return u to headers
}
