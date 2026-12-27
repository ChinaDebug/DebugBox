package com.tvbox.kotlin.core.player.danmaku

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.text.TextPaint
import android.util.LruCache
import java.util.Random
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.min

/**
 * 弹幕位图渲染器。
 *
 * 位图高度统一等于轨道行高：文字与图片在该高度内垂直居中，
 * 这样只要轨道之间不重叠，相邻行在任何字号/花式/图文组合下都不会互相压字。
 *
 * 每条弹幕首次显示前排版并绘制到独立位图（花式背景/描边/图文混排一次成型），
 * 之后逐帧仅做贴图；位图按内容特征做 LRU 缓存，文本重复率高时可大量命中。
 * 整体透明度不写入位图，由绘制层按配置与动画实时设置，保证透明度调节即时生效。
 *
 * 烘焙可发生在渲染线程之外（异步预渲染）：画笔按线程独立持有，
 * 缓存访问加锁，配置字段以快照方式读取，避免后台线程与绘制线程互相干扰。
 */
internal class DanmakuRenderer {

    /** 渲染结果：位图及其显示尺寸 */
    class Rendered(val bitmap: Bitmap, val width: Int, val height: Int)

    /** 单个线程持有的一整套画笔：Paint 非线程安全，跨线程共享会出现绘制错乱 */
    private class PaintSet {
        val text = TextPaint(Paint.ANTI_ALIAS_FLAG)
        val stroke = Paint(Paint.ANTI_ALIAS_FLAG)
        val background = Paint(Paint.ANTI_ALIAS_FLAG)
        val border = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
        val image = Paint(Paint.FILTER_BITMAP_FLAG)
        val rect = RectF()
    }

    private val paints = ThreadLocal.withInitial { PaintSet() }

    @Volatile
    private var config = DanmakuConfig()

    /** 字号像素换算比例（显示尺寸 + 字号缩放） */
    @Volatile
    private var sizeScale = 1f

    /** 轨道行高（像素）：位图高度统一取该值 */
    @Volatile
    private var lineHeightPx = 1f

    private val cache = object : LruCache<String, Rendered>(CACHE_BYTES) {
        override fun sizeOf(key: String, value: Rendered): Int = value.bitmap.byteCount.coerceAtLeast(1)
    }

    /**
     * 更新渲染参数。显示尺寸或缩放比例变化会改变位图内容，需要整体失效；
     * 仅透明度变化不影响位图，无需清理。
     */
    fun configure(viewWidth: Int, viewHeight: Int, config: DanmakuConfig) {
        val density = when {
            viewWidth <= 0 -> 1f
            viewWidth >= viewHeight -> viewWidth / DanmakuMetrics.LANDSCAPE_BASE_WIDTH
            else -> viewWidth / DanmakuMetrics.PORTRAIT_BASE_WIDTH
        }
        // 低分辨率设备保留密度下限，避免描边糊、文字发虚
        val scale = (density.coerceAtLeast(1.5f) - 0.6f) * config.fontScale
        val fancyChanged = this.config.fancy != config.fancy
        if (abs(scale - sizeScale) > 0.01f || fancyChanged) evictAll()
        sizeScale = scale
        lineHeightPx = (BASE_TEXT_SIZE * scale * LINE_HEIGHT_RATIO).coerceAtLeast(1f)
        this.config = config
    }

    /** 轨道行高（像素）：轨道等分与位图高度共用该值 */
    fun lineHeight(): Float = lineHeightPx

    /** 当前字号（像素）：滚动速度按字号换算，保证不同窗口尺寸下字符移动速度一致 */
    fun fontPx(): Float = BASE_TEXT_SIZE * sizeScale

    /** 花式背景内边距（文字到边框）：按字号等比，保证上下左右一致且清晰可见 */
    fun fancyPadding(): Float =
        (BASE_TEXT_SIZE * sizeScale * FANCY_PADDING_RATIO).coerceIn(FANCY_PADDING_MIN, FANCY_PADDING_MAX)

    /**
     * 取得弹幕位图（命中缓存则复用）。
     *
     * 可在任意线程调用：后台预渲染写入的位图会被绘制线程直接命中，
     * 未命中时由调用线程当场烘焙，保证首次显示不等待。
     *
     * @param mergeCount 相同内容的合并数量，大于 1 时在文本后追加数量角标
     * @param highlight 精华弹幕：统一叠加暖色底色与边框，与花式的随机配色区分
     */
    fun obtain(item: DanmakuItem, mergeCount: Int = 1, highlight: Boolean = false): Rendered? {
        val px = item.textSize * sizeScale
        if (px <= 0f) return null
        val displayText = if (mergeCount > 1) "${item.text} x$mergeCount" else item.text
        // 键与烘焙使用同一份配置快照，避免并发切换花式时键与位图内容不一致
        val fancy = config.fancy
        val key = buildKey(item, px, mergeCount, fancy, highlight)
        synchronized(cache) { cache.get(key) }?.let { return it }
        val rendered = render(item, px, displayText, fancy, highlight) ?: return null
        synchronized(cache) { cache.put(key, rendered) }
        return rendered
    }

    fun clear() = evictAll()

    private fun evictAll() {
        synchronized(cache) { cache.evictAll() }
    }

    private fun buildKey(
        item: DanmakuItem,
        px: Float,
        mergeCount: Int,
        fancy: Boolean,
        highlight: Boolean
    ): String {
        val sb = StringBuilder(64)
        sb.append(px.toInt()).append('|').append(item.color).append('|').append(mergeCount).append('|')
        sb.append(if (fancy) 1 else 0).append(if (highlight) 1 else 0).append('|').append(item.text)
        item.segments?.forEach { segment ->
            sb.append('|')
            when (segment) {
                is DanmakuSegment.Text -> sb.append(segment.text)
                is DanmakuSegment.Image -> sb.append(System.identityHashCode(segment.bitmap))
            }
        }
        return sb.toString()
    }

    private fun render(
        item: DanmakuItem,
        px: Float,
        displayText: String,
        fancyEnabled: Boolean,
        highlight: Boolean
    ): Rendered? {
        // 配置取快照：烘焙期间设置变更不影响本次结果，也不会读到半新半旧的组合
        val cfg = config
        val scale = sizeScale
        val lineHeight = lineHeightPx
        val paint = paints.get()
        val textPaint = paint.text
        textPaint.textSize = px
        textPaint.color = item.color
        val fm = textPaint.fontMetrics
        val textHeight = fm.descent - fm.ascent

        val bmpHeight = lineHeight.toInt().coerceAtLeast(1)
        // 描边余量：吸收描边外溢（位图裁剪会切掉描边）
        val strokeEdge = cfg.strokeWidth * scale * 0.5f + 1f
        val segments = item.segments
        val hasImage = segments?.any { it is DanmakuSegment.Image } == true
        // 花式背景需要文字四周留出对称内边距，只有纯文字弹幕才叠加背景；
        // 精华弹幕无论花式开关如何都带背景，内边距随之预留
        val fancy = (fancyEnabled || highlight) && !hasImage && item.type != DanmakuType.SPECIAL
        val fancyPad = if (fancy) fancyPadding() else 0f

        // 左右留白 = 描边余量 + 花式内边距，文字从该位置开始绘制
        val sidePad = strokeEdge + fancyPad
        // 图片高受行高约束，超出会与相邻轨道压字
        val imageHeight = min(px * IMAGE_SCALE, (bmpHeight - 2 * strokeEdge).coerceAtLeast(1f))

        val widths = measureWidths(paint, segments, imageHeight, displayText)
        val contentWidth = widths.sum()
        if (contentWidth <= 0f) return null

        val bmpWidth = ceil(contentWidth + sidePad * 2).toInt().coerceIn(1, MAX_BITMAP_EDGE)
        val bitmap = try {
            Bitmap.createBitmap(bmpWidth, bmpHeight, Bitmap.Config.ARGB_8888)
        } catch (_: Throwable) {
            return null
        }
        val canvas = Canvas(bitmap)

        // 文字基线：文字在行高内垂直居中
        val baseline = (bmpHeight - textHeight) / 2f - fm.ascent

        // 花式背景：文字区域四周等距外扩，四边内边距完全一致
        if (fancy) {
            drawFancyBackground(
                canvas, paint, item, sidePad, contentWidth, baseline, fm, fancyPad, cfg, scale,
                if (highlight) HIGHLIGHT_COLOR else 0
            )
        }

        var x = sidePad
        if (segments == null) {
            drawText(canvas, paint, displayText, x, baseline, item, cfg, scale)
        } else {
            segments.forEachIndexed { index, segment ->
                when (segment) {
                    is DanmakuSegment.Text -> drawText(canvas, paint, segment.text, x, baseline, item, cfg, scale)
                    is DanmakuSegment.Image -> {
                        val imageTop = (bmpHeight - imageHeight) / 2f
                        paint.rect.set(x, imageTop, x + widths[index], imageTop + imageHeight)
                        canvas.drawBitmap(segment.bitmap, null, paint.rect, paint.image)
                    }
                }
                x += widths[index]
            }
        }
        return Rendered(bitmap, bmpWidth, bmpHeight)
    }

    /** 计算各片段宽度：文字按画笔测量，图片等比缩放到行高约束内 */
    private fun measureWidths(
        paint: PaintSet,
        segments: List<DanmakuSegment>?,
        imageHeight: Float,
        displayText: String
    ): FloatArray {
        if (segments == null) return floatArrayOf(paint.text.measureText(displayText))
        val widths = FloatArray(segments.size)
        segments.forEachIndexed { index, segment ->
            widths[index] = when (segment) {
                is DanmakuSegment.Text -> paint.text.measureText(segment.text)
                is DanmakuSegment.Image -> {
                    val ratio = segment.bitmap.width.toFloat() /
                        segment.bitmap.height.coerceAtLeast(1)
                    imageHeight * ratio
                }
            }
        }
        return widths
    }

    private fun drawText(
        canvas: Canvas,
        paint: PaintSet,
        text: String,
        x: Float,
        baseline: Float,
        item: DanmakuItem,
        cfg: DanmakuConfig,
        scale: Float
    ) {
        if (text.isEmpty()) return
        val shadow = if (item.motion?.noShadow == true) {
            Color.TRANSPARENT
        } else if (isDarkColor(item.color)) {
            // 深色文字只能靠浅色描边分出来；纯白在暗场景刺眼，用略带回透明的白
            SHADOW_WHITE
        } else {
            // 彩色与白色文字统一用深色描边：对比强、边缘实；
            // 浅色描边叠在彩色字外围会形成一圈灰白光晕，整条弹幕看起来发虚
            SHADOW_BLACK
        }
        if (shadow != Color.TRANSPARENT) {
            paint.stroke.set(paint.text)
            paint.stroke.style = Paint.Style.STROKE
            paint.stroke.strokeWidth = (cfg.strokeWidth * scale).coerceAtLeast(1f)
            paint.stroke.strokeJoin = Paint.Join.ROUND
            paint.stroke.color = shadow
            canvas.drawText(text, x, baseline, paint.stroke)
        }
        canvas.drawText(text, x, baseline, paint.text)
    }

    /** 深色文字（黑、深蓝等）：只有这类才需要浅色描边 */
    private fun isDarkColor(color: Int): Boolean {
        val luminance = 0.299 * Color.red(color) + 0.587 * Color.green(color) + 0.114 * Color.blue(color)
        return luminance < 110
    }

    /**
     * 花式背景：约 35% 的弹幕叠加半透明底色 + 高饱和描边。
     * 文字四周统一外扩 [fancyPad]，上下左右内边距一致；背景始终限制在位图内。
     * 选色与概率由内容哈希确定性生成，保证同一条弹幕每次渲染外观一致（缓存可复用）。
     *
     * [hintColor] 非 0 时直接使用该色（精华弹幕），跳过概率与水印判定。
     */
    private fun drawFancyBackground(
        canvas: Canvas,
        paint: PaintSet,
        item: DanmakuItem,
        sidePad: Float,
        contentWidth: Float,
        baseline: Float,
        fm: Paint.FontMetrics,
        fancyPad: Float,
        cfg: DanmakuConfig,
        scale: Float,
        hintColor: Int = 0
    ) {
        if (!TEXT_CHAR.containsMatchIn(item.text)) return
        val color = if (hintColor != 0) hintColor else fancyColor(item)
        if (color == 0) return
        val left = (sidePad - fancyPad).coerceAtLeast(0f)
        val textTop = baseline + fm.ascent
        val textBottom = baseline + fm.descent
        val right = (sidePad + contentWidth + fancyPad).coerceAtMost(canvas.width.toFloat())
        // 上下各留一条窄边：行高恰好被文字与内边距占满时，相邻两行的边框会贴在一起；
        // 留出窄边后两行之间始终有可见间隙，又不至于把整体行距拉松
        val inset = FANCY_EDGE_INSET * scale
        val centerY = (textTop + textBottom) / 2f
        val maxHalf = ((canvas.height - 2f * inset) / 2f).coerceAtLeast(0f)
        val half = ((textBottom - textTop) / 2f + fancyPad).coerceAtMost(maxHalf)
        val top = (centerY - half).coerceAtLeast(inset)
        val bottom = (centerY + half).coerceAtMost(canvas.height - inset)
        if (right <= left || bottom <= top) return
        paint.rect.set(left, top, right, bottom)
        val radius = FANCY_RADIUS * scale
        paint.background.color = (color and 0x00FFFFFF) or 0x66000000
        paint.border.color = color
        paint.border.strokeWidth = 2f * scale
        canvas.drawRoundRect(paint.rect, radius, radius, paint.background)
        canvas.drawRoundRect(paint.rect, radius, radius, paint.border)
    }

    private fun fancyColor(item: DanmakuItem): Int {
        val seed = fmix64(item.timeMs xor item.text.hashCode().toLong())
        val rand = Random(seed)
        // 概率判定 + 选色：两次取样都来自同一确定性随机序列
        if (rand.nextFloat() > FANCY_RATIO) return 0
        val textColor = item.color
        repeat(PALETTE.size) {
            val candidate = PALETTE[rand.nextInt(PALETTE.size)]
            val distance = abs(Color.red(candidate) - Color.red(textColor)) +
                abs(Color.green(candidate) - Color.green(textColor)) +
                abs(Color.blue(candidate) - Color.blue(textColor))
            if (distance > 300) return candidate
        }
        return 0
    }

    /** murmur3 fmix64：相邻输入哈希完全无关，避免相邻时间弹幕背景色扎堆 */
    private fun fmix64(value: Long): Long {
        var h = value
        h = (h xor (h ushr 33)) * -0x61c88647L
        h = (h xor (h ushr 33)) * -0x61c88647L
        h = h xor (h ushr 33)
        return h
    }

    private companion object {
        /** 位图缓存上限（字节）：覆盖同屏弹幕即可，超出部分淘汰重建 */
        const val CACHE_BYTES = 12 * 1024 * 1024

        /** 单边位图上限：超长弹幕截断，避免巨图 OOM */
        const val MAX_BITMAP_EDGE = 4096

        /** 图片弹幕高度相对字号的倍数（最终受行高约束） */
        const val IMAGE_SCALE = 1.2f

        /** 轨道行高基准字号（B 站单位） */
        const val BASE_TEXT_SIZE = 25f

        /** 行高相对字号的倍数：须容纳文字、描边与花式内边距，过小会导致相邻行压字 */
        const val LINE_HEIGHT_RATIO = 1.8f

        /** 花式内边距相对字号的倍数与上下限：保证四边留白明显且不撑破行高 */
        const val FANCY_PADDING_RATIO = 0.28f
        const val FANCY_PADDING_MIN = 5f
        const val FANCY_PADDING_MAX = 10f

        /** 花式背景圆角半径（像素，按字号缩放） */
        const val FANCY_RADIUS = 4f

        /** 花式背景上下留白（设计像素，按字号缩放）：保证相邻两行的边框之间有明显间隙 */
        const val FANCY_EDGE_INSET = 2.5f

        /** 深色文字的描边色：带透明度的白，避免纯白在暗场景下过亮刺眼 */
        const val SHADOW_WHITE = 0xE6FFFFFF.toInt()

        /** 彩色/白色文字的描边色：带透明度的黑，轮廓实且不抢主体颜色 */
        const val SHADOW_BLACK = 0xE6000000.toInt()

        /** 精华弹幕的固定配色：琥珀色描边 + 半透明底，明显区别于花式的随机配色 */
        const val HIGHLIGHT_COLOR = 0xFFFFB300.toInt()

        /** 花式背景覆盖比例 */
        const val FANCY_RATIO = 0.35f

        /** 文字判定：纯符号/纯 emoji 弹幕不叠加背景 */
        val TEXT_CHAR = Regex("[\\p{L}\\p{N}]")

        val PALETTE = intArrayOf(
            0xFFE53935.toInt(), 0xFFFB8C00.toInt(), 0xFFFDD835.toInt(),
            0xFF43A047.toInt(), 0xFF00ACC1.toInt(), 0xFF1E88E5.toInt(),
            0xFF8E24AA.toInt(), 0xFFF06292.toInt(), 0xFF607D8B.toInt()
        )
    }
}
