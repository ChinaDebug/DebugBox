package com.tvbox.kotlin.core.player.danmaku

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Shader
import android.text.TextPaint
import android.util.LruCache
import com.tvbox.kotlin.core.common.util.ColorHelper
import java.util.Random
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

/**
 * 弹幕位图渲染器。
 *
 * 位图高度统一等于轨道行高：文字与图片在该高度内垂直居中，
 * 这样只要轨道之间不重叠，相邻行在任何字号/花式/图文组合下都不会互相压字。
 *
 * 每条弹幕首次显示前排版并绘制到独立位图（花式背景/描边/图文混排一次成型），
 * 之后逐帧仅做贴图；位图按内容特征做 LRU 缓存，文本重复率高时可大量命中。
 * 花式样式与配色主题参与缓存键，切换样式/主题时整体失效。
 * 整体透明度不写入位图，由绘制层按配置与动画实时设置，保证透明度调节即时生效。
 *
 * 烘焙可发生在渲染线程之外（异步预渲染）：画笔按线程独立持有，
 * 缓存访问加锁，配置字段以快照方式读取，避免后台线程与绘制线程互相干扰。
 */
internal class DanmakuRenderer {

    /** 渲染结果：位图及其显示尺寸 */
    class Rendered(val bitmap: Bitmap, val width: Int, val height: Int)

    /** 花式样式解析结果：内置样式与内容联动特效统一在此收敛 */
    private enum class FancyKind {
        NONE, SIMPLE, CAPSULE, NEON, BADGE, WARNING,
        SIGN, ESPORT, STICKER, HOLO, SPARKLE, UNDERLINE,
        GRADIENT, KEYWORD_BADGE, HIGHLIGHT, INTERACTIVE, EFFECT_TRIGGER
    }

    /** 单个线程持有的一整套画笔：Paint 非线程安全，跨线程共享会出现绘制错乱 */
    private class PaintSet {
        val text = TextPaint(Paint.ANTI_ALIAS_FLAG)
        val stroke = Paint(Paint.ANTI_ALIAS_FLAG)
        val background = Paint(Paint.ANTI_ALIAS_FLAG)
        val border = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
        val image = Paint(Paint.FILTER_BITMAP_FLAG)
        val rect = RectF()
        val path = Path()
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
     * 更新渲染参数。显示尺寸、缩放比例、花式样式/主题变化会改变位图内容，需要整体失效；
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
        val styleChanged = this.config.fancy != config.fancy ||
            this.config.fancyStyle != config.fancyStyle ||
            this.config.randomColor != config.randomColor
        if (abs(scale - sizeScale) > 0.01f || styleChanged) evictAll()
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
     * @param highlight 精华弹幕：整集高频文本或同屏合并达到 ×10 时使用专属高亮样式
     */
    fun obtain(item: DanmakuItem, mergeCount: Int = 1, highlight: Boolean = false): Rendered? {
        val px = item.textSize * sizeScale
        if (px <= 0f) return null
        val displayText = if (mergeCount > 1) "${item.text} x$mergeCount" else item.text
        // 键与烘焙使用同一份配置快照，避免并发切换样式/主题时键与位图内容不一致
        val cfg = config
        val key = buildKey(item, px, mergeCount, cfg, highlight)
        synchronized(cache) { cache.get(key) }?.let { return it }
        val rendered = render(item, px, displayText, cfg, highlight) ?: return null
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
        cfg: DanmakuConfig,
        highlight: Boolean
    ): String {
        val sb = StringBuilder(64)
        sb.append(px.toInt()).append('|').append(item.color).append('|').append(mergeCount).append('|')
        sb.append(DanmakuFancyStyle.sanitize(cfg.fancyStyle)).append(if (highlight) 1 else 0).append('|')
        sb.append(if (cfg.randomColor) 1 else 0).append('|')
        sb.append(item.text)
        item.segments?.forEach { segment ->
            sb.append('|')
            when (segment) {
                is DanmakuSegment.Text -> sb.append(segment.text)
                is DanmakuSegment.Image -> sb.append(System.identityHashCode(segment.bitmap))
            }
        }
        return sb.toString()
    }

    /** 花式样式解析：关键词特效优先，其次精华弹幕，最后按配置样式与文本特征分配 */
    private fun resolveFancy(
        item: DanmakuItem,
        highlight: Boolean,
        hasImage: Boolean,
        cfg: DanmakuConfig
    ): FancyKind {
        if (item.type == DanmakuType.SPECIAL) return FancyKind.NONE
        // 纯符号/纯 emoji 文本不叠加背景；图片弹幕由图片本身承载内容，允许底板
        if (!hasImage && !TEXT_CHAR.containsMatchIn(item.text)) return FancyKind.NONE
        val style = DanmakuFancyStyle.sanitize(cfg.fancyStyle)
        val fancyEnabled = style != DanmakuFancyStyle.OFF || cfg.fancy
        // 花式总开关关闭时一律不叠加边框/背景，精华与关键词特效也归花式控制
        if (!fancyEnabled) return FancyKind.NONE
        if (WARN_WORDS.any { item.text.contains(it) }) return FancyKind.WARNING
        // 触发全屏特效的弹幕优先使用对应类型的专属标牌样式，避免被金徽章关键词拦截后丢失标牌
        if (item.effect != DanmakuParticleEffect.OFF) return FancyKind.EFFECT_TRIGGER
        if (BADGE_WORDS.any { item.text.contains(it) }) return FancyKind.KEYWORD_BADGE
        val effectiveStyle = if (style != DanmakuFancyStyle.OFF) style else DanmakuFancyStyle.SIMPLE
        // 精华、短互动与关键词均使用独立醒目样式，不跟随花式样式
        if (highlight) return FancyKind.HIGHLIGHT
        // 普通弹幕按文本哈希覆盖一部分，避免整屏都是花式背景
        val roll = Random(fmix64(item.text.hashCode().toLong() xor style.toLong())).nextFloat()
        if (roll > FANCY_COVERAGE) return FancyKind.NONE
        if (hasImage) return FancyKind.SIMPLE
        // 短互动文本天然适合气泡：+1、666、问号、感叹号等
        if (SHORT_INTERACTIVE.matches(item.text.trim())) return FancyKind.INTERACTIVE
        return styleKind(effectiveStyle, item)
    }

    /** 解析最终样式：随机样式按文本哈希在全部内置样式中稳定选择 */
    private fun styleKind(style: Int, item: DanmakuItem): FancyKind {
        val resolved = if (style == DanmakuFancyStyle.RANDOM) {
            val rand = Random(fmix64(item.text.hashCode().toLong() xor RANDOM_STYLE_SEED))
            RANDOM_STYLES[rand.nextInt(RANDOM_STYLES.size)]
        } else {
            style
        }
        return when (resolved) {
            DanmakuFancyStyle.SIMPLE -> FancyKind.SIMPLE
            DanmakuFancyStyle.CAPSULE -> FancyKind.CAPSULE
            DanmakuFancyStyle.NEON -> FancyKind.NEON
            DanmakuFancyStyle.BADGE -> FancyKind.BADGE
            DanmakuFancyStyle.SIGN -> FancyKind.SIGN
            DanmakuFancyStyle.ESPORT -> FancyKind.ESPORT
            DanmakuFancyStyle.STICKER -> FancyKind.STICKER
            DanmakuFancyStyle.HOLO -> FancyKind.HOLO
            DanmakuFancyStyle.SPARKLE -> FancyKind.SPARKLE
            DanmakuFancyStyle.UNDERLINE -> FancyKind.UNDERLINE
            DanmakuFancyStyle.GRADIENT -> FancyKind.GRADIENT
            else -> FancyKind.NONE
        }
    }

    private fun render(
        item: DanmakuItem,
        px: Float,
        displayText: String,
        cfg: DanmakuConfig,
        highlight: Boolean
    ): Rendered? {
        val scale = sizeScale
        val lineHeight = lineHeightPx
        val paint = paints.get() ?: PaintSet().also { paints.set(it) }
        val textPaint = paint.text
        textPaint.textSize = px
        // 随机颜色在渲染期按文本哈希取色：开关切换无需重新解析弹幕，且同文本颜色稳定
        val baseTextColor = if (cfg.randomColor) {
            ColorHelper.getCN(fmix64(item.text.hashCode().toLong()).toInt())
        } else {
            item.color
        }
        val fm = textPaint.fontMetrics
        val textHeight = fm.descent - fm.ascent

        val bmpHeight = lineHeight.toInt().coerceAtLeast(1)
        // 描边余量：吸收描边外溢（位图裁剪会切掉描边）
        val strokeEdge = cfg.strokeWidth * scale * 0.5f + 1f
        val segments = item.segments
        val hasImage = segments?.any { it is DanmakuSegment.Image } == true
        val kind = resolveFancy(item, highlight, hasImage, cfg)
        // 贴纸为白底，文字强制深色以保证对比度
        val textColor = if (kind == FancyKind.STICKER) STICKER_TEXT_COLOR else baseTextColor
        textPaint.color = textColor
        val fancy = kind != FancyKind.NONE
        val fancyPad = if (fancy) fancyPadding() else 0f
        // 精华/全屏触发专属样式在正文前增加车牌式左侧标牌，随正文一起缩放
        val badgeWidth = when (kind) {
            FancyKind.HIGHLIGHT, FancyKind.EFFECT_TRIGGER -> px * BADGE_WIDTH_RATIO
            else -> 0f
        }

        // 左右留白 = 描边余量 + 花式内边距，文字从该位置开始绘制
        val sidePad = strokeEdge + fancyPad
        // 图片高受行高约束，超出会与相邻轨道压字
        val imageHeight = min(px * IMAGE_SCALE, (bmpHeight - 2 * strokeEdge).coerceAtLeast(1f))

        val widths = measureWidths(paint, segments, imageHeight, displayText)
        val contentWidth = widths.sum()
        if (contentWidth <= 0f) return null

        val bmpWidth = ceil(contentWidth + badgeWidth + sidePad * 2).toInt().coerceIn(1, MAX_BITMAP_EDGE)
        val bitmap = try {
            Bitmap.createBitmap(bmpWidth, bmpHeight, Bitmap.Config.ARGB_8888)
        } catch (_: Throwable) {
            return null
        }
        val canvas = Canvas(bitmap)

        // 文字基线：文字在行高内垂直居中
        val baseline = (bmpHeight - textHeight) / 2f - fm.ascent

        if (fancy) {
            val color = fancyColor(item, kind, textColor)
            drawFancyBackground(
                canvas = canvas,
                paint = paint,
                kind = kind,
                color = color,
                bmpHeight = bmpHeight,
                sidePad = sidePad,
                contentWidth = contentWidth + badgeWidth,
                fancyPad = fancyPad,
                contentHeight = maxOf(textHeight, imageHeight),
                scale = scale,
                effect = item.effect,
                badgeWidth = badgeWidth
            )
        }

        var x = sidePad + badgeWidth
        val skipStroke = kind == FancyKind.STICKER
        if (segments == null) {
            drawText(canvas, paint, displayText, x, baseline, item, cfg, scale, textColor, skipStroke)
        } else {
            segments.forEachIndexed { index, segment ->
                when (segment) {
                    is DanmakuSegment.Text -> drawText(
                        canvas, paint, segment.text, x, baseline, item, cfg, scale, textColor,
                        skipStroke
                    )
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
        scale: Float,
        textColor: Int,
        skipStroke: Boolean = false
    ) {
        if (text.isEmpty()) return
        val shadow = if (skipStroke || item.motion?.noShadow == true) {
            Color.TRANSPARENT
        } else if (isDarkColor(textColor)) {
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
     * 花式背景：按样式分别绘制简约/胶囊/霓虹/徽章/灯牌/斜切/贴纸/流光/星饰/底线/渐变，
     * 以及关键词警示、关键词金徽章、全屏触发光效、精华专属高亮与短互动高亮胶囊等独立专属样式。
     * 背景始终限制在位图内，文字四周留出对称内边距；颜色由文本与样式确定性生成，保证缓存可复用。
     *
     * @param color 主色（边框、霓虹光晕、徽章描边的基色）
     * @param effect 全屏特效触发类型，用于绘制对应的角标装饰
     */
    private fun drawFancyBackground(
        canvas: Canvas,
        paint: PaintSet,
        kind: FancyKind,
        color: Int,
        bmpHeight: Int,
        sidePad: Float,
        contentWidth: Float,
        fancyPad: Float,
        contentHeight: Float,
        scale: Float,
        effect: Int,
        badgeWidth: Float
    ) {
        val left = (sidePad - fancyPad).coerceAtLeast(0f)
        val right = (sidePad + contentWidth + fancyPad).coerceAtMost(canvas.width.toFloat())
        // 上下各留一条窄边：行高恰好被内容与内边距占满时，相邻两行边框会贴在一起
        val inset = FANCY_EDGE_INSET * scale
        val centerY = bmpHeight / 2f
        val maxHalf = ((bmpHeight - 2f * inset) / 2f).coerceAtLeast(0f)
        val half = (contentHeight / 2f + fancyPad).coerceAtMost(maxHalf)
        val top = (centerY - half).coerceAtLeast(inset)
        val bottom = (centerY + half).coerceAtMost(bmpHeight - inset)
        if (right <= left || bottom <= top) return
        val rect = paint.rect
        rect.set(left, top, right, bottom)
        val rgb = color and 0x00FFFFFF
        when (kind) {
            FancyKind.SIMPLE -> {
                val radius = FANCY_RADIUS * scale
                paint.background.color = rgb or 0x66000000
                paint.border.color = color
                paint.border.strokeWidth = 2f * scale
                canvas.drawRoundRect(rect, radius, radius, paint.background)
                canvas.drawRoundRect(rect, radius, radius, paint.border)
            }

            FancyKind.CAPSULE -> {
                val radius = rect.height() / 2f
                paint.background.color = rgb or 0x99000000.toInt()
                paint.border.color = color
                paint.border.strokeWidth = 2.2f * scale
                canvas.drawRoundRect(rect, radius, radius, paint.background)
                canvas.drawRoundRect(rect, radius, radius, paint.border)
            }

            FancyKind.NEON -> {
                val radius = 8f * scale
                paint.background.color = rgb or 0xB3000000.toInt()
                canvas.drawRoundRect(rect, radius, radius, paint.background)
                // 外层宽描边低透明度模拟辉光：shadowLayer 在硬件加速下对矩形支持不稳定
                paint.border.color = rgb or 0x59000000
                paint.border.strokeWidth = 5f * scale
                canvas.drawRoundRect(rect, radius, radius, paint.border)
                paint.border.color = color
                paint.border.strokeWidth = 1.6f * scale
                canvas.drawRoundRect(rect, radius, radius, paint.border)
            }

            FancyKind.BADGE -> {
                val cut = BADGE_CUT * scale
                paint.path.reset()
                paint.path.moveTo(rect.left + cut, rect.top)
                paint.path.lineTo(rect.right - cut, rect.top)
                paint.path.lineTo(rect.right, rect.top + cut)
                paint.path.lineTo(rect.right, rect.bottom - cut)
                paint.path.lineTo(rect.right - cut, rect.bottom)
                paint.path.lineTo(rect.left + cut, rect.bottom)
                paint.path.lineTo(rect.left, rect.bottom - cut)
                paint.path.lineTo(rect.left, rect.top + cut)
                paint.path.close()
                paint.background.color = rgb or 0xCC000000.toInt()
                canvas.drawPath(paint.path, paint.background)
                paint.border.color = color
                paint.border.strokeWidth = 2f * scale
                canvas.drawPath(paint.path, paint.border)
                // 顶部内嵌高光线，强化徽章层次
                val lineY = rect.top + 3f * scale
                paint.border.color = rgb or 0x80000000.toInt()
                paint.border.strokeWidth = 1f * scale
                canvas.drawLine(rect.left + cut, lineY, rect.right - cut, lineY, paint.border)
            }

            FancyKind.SIGN -> {
                val radius = 5f * scale
                paint.background.color = rgb or 0xF0000000.toInt()
                canvas.drawRoundRect(rect, radius, radius, paint.background)
                paint.border.color = color
                paint.border.strokeWidth = 3f * scale
                canvas.drawRoundRect(rect, radius, radius, paint.border)
                // 内缩一圈亮边形成双层灯牌
                val inset = 2.6f * scale
                val inLeft = rect.left + inset
                val inTop = rect.top + inset
                val inRight = rect.right - inset
                val inBottom = rect.bottom - inset
                if (inRight > inLeft && inBottom > inTop) {
                    paint.border.color = lighten(color, 0.55f)
                    paint.border.strokeWidth = 1.2f * scale
                    canvas.drawRoundRect(inLeft, inTop, inRight, inBottom, radius, radius, paint.border)
                }
            }

            FancyKind.ESPORT -> {
                // 斜切量尽量取满左右内边距（留一点余量），同时限制不超过高度的一定比例，避免斜边压到文字
                val skew = min(fancyPad * 0.9f, rect.height() * 0.32f)
                paint.path.reset()
                paint.path.moveTo(rect.left + skew, rect.top)
                paint.path.lineTo(rect.right, rect.top)
                paint.path.lineTo(rect.right - skew, rect.bottom)
                paint.path.lineTo(rect.left, rect.bottom)
                paint.path.close()
                paint.background.color = rgb or 0xD9000000.toInt()
                canvas.drawPath(paint.path, paint.background)
                paint.border.color = color
                paint.border.strokeWidth = 2f * scale
                canvas.drawPath(paint.path, paint.border)
                // 双色斜线：左主色、右高亮，顶部不越过文字起点
                canvas.save()
                canvas.clipPath(paint.path)
                val stripeOffset = min(
                    min(1.6f * scale, fancyPad * 0.3f),
                    (fancyPad - skew).coerceAtLeast(0.8f * scale)
                )
                paint.border.strokeWidth = 2f * scale
                paint.border.color = color
                canvas.drawLine(
                    rect.left + skew + stripeOffset, rect.top,
                    rect.left + stripeOffset, rect.bottom,
                    paint.border
                )
                paint.border.color = lighten(color, 0.65f)
                canvas.drawLine(
                    rect.right - stripeOffset, rect.top,
                    rect.right - skew - stripeOffset, rect.bottom,
                    paint.border
                )
                canvas.restore()
            }

            FancyKind.STICKER -> {
                val radius = 5f * scale
                // 底部偏移投影 + 白色底板 + 深色描边形成贴纸层次
                paint.background.color = 0x66000000
                canvas.save()
                canvas.translate(0f, 2f * scale)
                canvas.drawRoundRect(rect, radius, radius, paint.background)
                canvas.restore()
                paint.background.color = 0xF7FFFFFF.toInt()
                canvas.drawRoundRect(rect, radius, radius, paint.background)
                paint.border.color = STICKER_BORDER_COLOR
                paint.border.strokeWidth = 2f * scale
                canvas.drawRoundRect(rect, radius, radius, paint.border)
                // 底部内侧浅灰线模拟纸张厚度
                val lineY = rect.bottom - 2.4f * scale
                if (lineY > rect.top + radius) {
                    paint.border.color = 0x33000000
                    paint.border.strokeWidth = 1.2f * scale
                    canvas.drawLine(rect.left + radius, lineY, rect.right - radius, lineY, paint.border)
                }
            }

            FancyKind.HOLO -> {
                val radius = 7f * scale
                paint.background.color = rgb or 0xB3000000.toInt()
                canvas.drawRoundRect(rect, radius, radius, paint.background)
                // 静态渐变亮边：左上主色 → 中间白光 → 右下主色提亮
                paint.border.shader = LinearGradient(
                    rect.left, rect.top, rect.right, rect.bottom,
                    intArrayOf(
                        color,
                        lighten(color, 0.65f),
                        0xFFFFFFFF.toInt(),
                        lighten(color, 0.35f),
                        color
                    ),
                    floatArrayOf(0f, 0.28f, 0.5f, 0.72f, 1f),
                    Shader.TileMode.CLAMP
                )
                paint.border.strokeWidth = 2.4f * scale
                paint.border.alpha = 255
                canvas.drawRoundRect(rect, radius, radius, paint.border)
                paint.border.shader = null
            }

            FancyKind.SPARKLE -> {
                val radius = 7f * scale
                paint.background.color = rgb or 0xB3000000.toInt()
                canvas.drawRoundRect(rect, radius, radius, paint.background)
                paint.border.color = color
                paint.border.strokeWidth = 2.2f * scale
                canvas.drawRoundRect(rect, radius, radius, paint.border)
                // 角标式爱心与星芒：放大并允许略微探出边框，位图描边余量足够容纳
                val r = min(3f * scale, fancyPad * 0.46f)
                if (r > 0.8f) {
                    val offset = min(2.6f * scale, fancyPad * 0.34f)
                    val heartX = rect.right - offset
                    val heartY = rect.top + offset
                    paint.background.color = lighten(color, 0.25f)
                    canvas.drawCircle(heartX - r * 0.55f, heartY - r * 0.15f, r * 0.7f, paint.background)
                    canvas.drawCircle(heartX + r * 0.55f, heartY - r * 0.15f, r * 0.7f, paint.background)
                    paint.path.reset()
                    paint.path.moveTo(heartX - r * 1.18f, heartY + r * 0.18f)
                    paint.path.lineTo(heartX + r * 1.18f, heartY + r * 0.18f)
                    paint.path.lineTo(heartX, heartY + r * 1.45f)
                    paint.path.close()
                    canvas.drawPath(paint.path, paint.background)
                    val starX = rect.left + offset
                    val starY = rect.bottom - offset
                    val starSize = r * 1.25f
                    paint.border.color = 0xFFFFFFFF.toInt()
                    paint.border.strokeWidth = (1.6f * scale).coerceAtLeast(1.5f)
                    canvas.drawLine(starX - starSize, starY, starX + starSize, starY, paint.border)
                    canvas.drawLine(starX, starY - starSize, starX, starY + starSize, paint.border)
                    paint.background.color = 0xFFFFFFFF.toInt()
                    canvas.drawCircle(starX, starY, (0.9f * scale).coerceAtLeast(1f), paint.background)
                }
            }

            FancyKind.UNDERLINE -> {
                val barHeight = 2.6f * scale
                val barTop = rect.bottom - barHeight
                val radius = barHeight / 2f
                paint.background.color = rgb or 0x4D000000
                canvas.drawRoundRect(
                    rect.left, barTop - 1.5f * scale, rect.right, rect.bottom,
                    radius, radius, paint.background
                )
                paint.background.color = color
                canvas.drawRoundRect(rect.left, barTop, rect.right, rect.bottom, radius, radius, paint.background)
                val highlightWidth = min(rect.width() * 0.28f, 26f * scale)
                if (highlightWidth > radius * 2f) {
                    paint.background.color = lighten(color, 0.7f)
                    canvas.drawRoundRect(
                        rect.left, barTop, rect.left + highlightWidth, rect.bottom,
                        radius, radius, paint.background
                    )
                }
            }

            FancyKind.GRADIENT -> {
                val radius = 7f * scale
                // 纵向渐变底：上亮下深，白边与内亮线增加层次
                paint.background.shader = LinearGradient(
                    rect.left, rect.top, rect.left, rect.bottom,
                    intArrayOf(
                        withAlpha(lighten(color, 0.4f), 194),
                        withAlpha(color, 205),
                        withAlpha(darken(color, 0.45f), 220)
                    ),
                    null,
                    Shader.TileMode.CLAMP
                )
                paint.background.alpha = 255
                canvas.drawRoundRect(rect, radius, radius, paint.background)
                paint.background.shader = null
                paint.border.color = 0xD9FFFFFF.toInt()
                paint.border.strokeWidth = 1.8f * scale
                canvas.drawRoundRect(rect, radius, radius, paint.border)
                val inset = 2.2f * scale
                if (rect.right - inset > rect.left + inset && rect.bottom - inset > rect.top + inset) {
                    paint.border.color = withAlpha(lighten(color, 0.6f), 150)
                    paint.border.strokeWidth = 1.1f * scale
                    canvas.drawRoundRect(
                        rect.left + inset, rect.top + inset, rect.right - inset, rect.bottom - inset,
                        radius, radius, paint.border
                    )
                }
            }

            FancyKind.KEYWORD_BADGE -> {
                val radius = 4f * scale
                // 名场面/完结类专属金徽章：深棕底 + 金色发光双框 + 两端星芒
                paint.background.color = 0xE6302408.toInt()
                canvas.drawRoundRect(rect, radius, radius, paint.background)
                paint.border.color = 0x66FFC107
                paint.border.strokeWidth = 6f * scale
                canvas.drawRoundRect(rect, radius, radius, paint.border)
                paint.border.color = KEYWORD_GOLD
                paint.border.strokeWidth = 2.8f * scale
                canvas.drawRoundRect(rect, radius, radius, paint.border)
                val inset = 2.4f * scale
                paint.border.color = 0xFFFFF176.toInt()
                paint.border.strokeWidth = 1.1f * scale
                canvas.drawRoundRect(
                    rect.left + inset, rect.top + inset, rect.right - inset, rect.bottom - inset,
                    radius, radius, paint.border
                )
                val starSize = min(2.6f * scale, fancyPad * 0.4f)
                if (starSize > 0.8f) {
                    val centerY = rect.centerY()
                    val paddingX = min(fancyPad * 0.45f, rect.width() * 0.18f)
                    drawSparkle(canvas, paint, rect.left + paddingX, centerY, starSize, 0xFFFFF176.toInt())
                    drawSparkle(canvas, paint, rect.right - paddingX, centerY, starSize, 0xFFFFF176.toInt())
                }
            }

            FancyKind.HIGHLIGHT -> {
                val radius = 7f * scale
                val inset = 2.6f * scale
                // 精华弹幕专属高亮：亮蓝外光 + 深藏蓝底 + 天蓝主框与冰蓝内框 + 蓝底白点赞标牌
                paint.border.color = HIGHLIGHT_GLOW
                paint.border.strokeWidth = 7f * scale
                canvas.drawRoundRect(rect, radius, radius, paint.border)
                paint.background.color = HIGHLIGHT_BG
                canvas.drawRoundRect(rect, radius, radius, paint.background)
                paint.border.color = HIGHLIGHT_COLOR
                paint.border.strokeWidth = 3f * scale
                canvas.drawRoundRect(rect, radius, radius, paint.border)
                paint.border.color = HIGHLIGHT_INNER
                paint.border.strokeWidth = 1.2f * scale
                canvas.drawRoundRect(
                    rect.left + inset, rect.top + inset, rect.right - inset, rect.bottom - inset,
                    radius, radius, paint.border
                )
                if (badgeWidth > 1f) {
                    drawBadgePlate(canvas, paint, rect, radius, badgeWidth, HIGHLIGHT_PLATE)
                    paint.border.color = HIGHLIGHT_COLOR
                    paint.border.strokeWidth = 3f * scale
                    canvas.drawRoundRect(rect, radius, radius, paint.border)
                    paint.border.color = HIGHLIGHT_INNER
                    paint.border.strokeWidth = 1.2f * scale
                    canvas.drawRoundRect(
                        rect.left + inset, rect.top + inset, rect.right - inset, rect.bottom - inset,
                        radius, radius, paint.border
                    )
                    val cx = rect.left + badgeWidth / 2f
                    val cy = rect.centerY()
                    val glyphR = min(badgeWidth * 0.34f, (rect.height() - inset * 2f) * 0.36f)
                    drawThumbGlyph(canvas, paint, cx, cy, glyphR, contrastInk(HIGHLIGHT_PLATE))
                    paint.border.color = HIGHLIGHT_DIVIDER
                    paint.border.strokeWidth = 1.2f * scale
                    canvas.drawLine(
                        rect.left + badgeWidth, rect.top + inset,
                        rect.left + badgeWidth, rect.bottom - inset, paint.border
                    )
                }
            }

            FancyKind.EFFECT_TRIGGER -> {
                val radius = 7f * scale
                val inset = 2.4f * scale
                // 触发全屏特效的弹幕专属光效：类型色外光 + 深底 + 双层亮框 + 车牌式特效图案标牌
                paint.border.color = withAlpha(color, 102)
                paint.border.strokeWidth = 7f * scale
                canvas.drawRoundRect(rect, radius, radius, paint.border)
                paint.background.color = rgb or 0xCC000000.toInt()
                canvas.drawRoundRect(rect, radius, radius, paint.background)
                paint.border.color = color
                paint.border.strokeWidth = 2.6f * scale
                canvas.drawRoundRect(rect, radius, radius, paint.border)
                paint.border.color = lighten(color, 0.65f)
                paint.border.strokeWidth = 1.1f * scale
                canvas.drawRoundRect(
                    rect.left + inset, rect.top + inset, rect.right - inset, rect.bottom - inset,
                    radius, radius, paint.border
                )
                if (badgeWidth > 1f) {
                    drawBadgePlate(canvas, paint, rect, radius, badgeWidth, color)
                    paint.border.color = color
                    paint.border.strokeWidth = 2.6f * scale
                    canvas.drawRoundRect(rect, radius, radius, paint.border)
                    paint.border.color = lighten(color, 0.65f)
                    paint.border.strokeWidth = 1.1f * scale
                    canvas.drawRoundRect(
                        rect.left + inset, rect.top + inset, rect.right - inset, rect.bottom - inset,
                        radius, radius, paint.border
                    )
                    val cx = rect.left + badgeWidth / 2f
                    val cy = rect.centerY()
                    val glyphR = min(badgeWidth * 0.34f, (rect.height() - inset * 2f) * 0.36f)
                    drawEffectGlyph(canvas, paint, effect, cx, cy, glyphR, contrastInk(color), color)
                    paint.border.color = lighten(color, 0.65f)
                    paint.border.strokeWidth = 1.2f * scale
                    canvas.drawLine(
                        rect.left + badgeWidth, rect.top + inset,
                        rect.left + badgeWidth, rect.bottom - inset, paint.border
                    )
                }
            }

            FancyKind.INTERACTIVE -> {
                val radius = rect.height() / 2f
                // 短互动专属高亮胶囊：亮底 + 粗主色边 + 内亮线 + 两端圆点
                paint.background.color = rgb or 0x66000000
                canvas.drawRoundRect(rect, radius, radius, paint.background)
                paint.border.color = color
                paint.border.strokeWidth = 2.6f * scale
                canvas.drawRoundRect(rect, radius, radius, paint.border)
                val inset = 2.2f * scale
                paint.border.color = lighten(color, 0.75f)
                paint.border.strokeWidth = 1.1f * scale
                canvas.drawRoundRect(
                    rect.left + inset, rect.top + inset, rect.right - inset, rect.bottom - inset,
                    radius, radius, paint.border
                )
                val dotRadius = min(1.8f * scale, fancyPad * 0.3f)
                if (dotRadius > 0.6f) {
                    val centerY = rect.centerY()
                    val offsetX = min(3f * scale, fancyPad * 0.45f)
                    paint.background.color = lighten(color, 0.75f)
                    canvas.drawCircle(rect.left + offsetX, centerY, dotRadius, paint.background)
                    canvas.drawCircle(rect.right - offsetX, centerY, dotRadius, paint.background)
                }
            }

            FancyKind.WARNING -> {
                val radius = 4f * scale
                canvas.save()
                paint.path.reset()
                paint.path.addRoundRect(rect, radius, radius, Path.Direction.CW)
                canvas.clipPath(paint.path)
                paint.background.color = 0xCC000000.toInt()
                canvas.drawRect(rect, paint.background)
                paint.border.color = WARN_STRIPE_COLOR
                paint.border.strokeWidth = 3f * scale
                val step = 10f * scale
                val diag = rect.height()
                var x = rect.left - diag
                while (x < rect.right + diag) {
                    canvas.drawLine(x, rect.bottom, x + diag, rect.top, paint.border)
                    x += step * 2
                }
                canvas.restore()
                paint.border.color = WARN_COLOR
                paint.border.strokeWidth = 3f * scale
                canvas.drawRoundRect(rect, radius, radius, paint.border)
            }

            FancyKind.NONE -> Unit
        }
    }

    /** 主色选择：关键词/精华特效用固定专属色，其余按文本哈希从调色板取对比色 */
    private fun fancyColor(item: DanmakuItem, kind: FancyKind, textColor: Int): Int {
        if (kind == FancyKind.WARNING) return WARN_COLOR
        if (kind == FancyKind.KEYWORD_BADGE) return KEYWORD_GOLD
        if (kind == FancyKind.HIGHLIGHT) return HIGHLIGHT_COLOR
        if (kind == FancyKind.EFFECT_TRIGGER) return effectColor(item.effect)
        val rand = Random(fmix64(item.text.hashCode().toLong() xor kind.ordinal.toLong()))
        var fallback = PALETTE[rand.nextInt(PALETTE.size)]
        repeat(PALETTE.size) {
            val candidate = PALETTE[rand.nextInt(PALETTE.size)]
            val distance = abs(Color.red(candidate) - Color.red(textColor)) +
                abs(Color.green(candidate) - Color.green(textColor)) +
                abs(Color.blue(candidate) - Color.blue(textColor))
            if (distance > 300) return candidate
            fallback = candidate
        }
        return fallback
    }

    /** 全屏特效类型对应的专属主色 */
    private fun effectColor(effect: Int): Int = when (effect) {
        DanmakuParticleEffect.SNOW -> 0xFF81D4FA.toInt()
        DanmakuParticleEffect.FIREWORK -> 0xFFFFB74D.toInt()
        DanmakuParticleEffect.CONFETTI -> 0xFFFFD54F.toInt()
        DanmakuParticleEffect.PETALS -> 0xFFFF4D6D.toInt()
        DanmakuParticleEffect.METEOR -> 0xFF9BE7FF.toInt()
        DanmakuParticleEffect.STAR -> 0xFFFFF176.toInt()
        DanmakuParticleEffect.HEART -> 0xFFFF4081.toInt()
        DanmakuParticleEffect.BUBBLE -> 0xFF80D8FF.toInt()
        DanmakuParticleEffect.COIN -> 0xFFFFC107.toInt()
        DanmakuParticleEffect.WARNING -> 0xFFFFD600.toInt()
        else -> 0xFFFFFFFF.toInt()
    }

    /** 按比例向白色提亮，用于双层描边、渐变与高亮装饰 */
    private fun lighten(color: Int, factor: Float): Int {
        val f = factor.coerceIn(0f, 1f)
        val red = (Color.red(color) + (255 - Color.red(color)) * f).toInt().coerceIn(0, 255)
        val green = (Color.green(color) + (255 - Color.green(color)) * f).toInt().coerceIn(0, 255)
        val blue = (Color.blue(color) + (255 - Color.blue(color)) * f).toInt().coerceIn(0, 255)
        return Color.argb(255, red, green, blue)
    }

    /** 按比例向黑色压暗，用于渐变底 */
    private fun darken(color: Int, factor: Float): Int {
        val f = (1f - factor).coerceIn(0f, 1f)
        return Color.argb(
            255,
            (Color.red(color) * f).toInt().coerceIn(0, 255),
            (Color.green(color) * f).toInt().coerceIn(0, 255),
            (Color.blue(color) * f).toInt().coerceIn(0, 255)
        )
    }

    private fun withAlpha(color: Int, alpha: Int): Int =
        Color.argb(alpha.coerceIn(0, 255), Color.red(color), Color.green(color), Color.blue(color))

    /** 四角星芒：横竖两条圆头亮线用于关键词徽章、精华与角标装饰 */
    private fun drawSparkle(canvas: Canvas, paint: PaintSet, x: Float, y: Float, size: Float, color: Int) {
        paint.border.color = color
        paint.border.strokeWidth = (size * 0.55f).coerceAtLeast(1.2f)
        paint.border.strokeCap = Paint.Cap.ROUND
        canvas.drawLine(x - size, y, x + size, y, paint.border)
        canvas.drawLine(x, y - size, x, y + size, paint.border)
        paint.border.strokeCap = Paint.Cap.BUTT
    }

    /** 车牌式左侧标牌底板：按外层圆角裁切后填充高亮色，调用方随后重绘边框保证边沿完整 */
    private fun drawBadgePlate(
        canvas: Canvas, paint: PaintSet, rect: RectF, radius: Float, badgeWidth: Float, fillColor: Int
    ) {
        canvas.save()
        paint.path.reset()
        paint.path.addRoundRect(rect, radius, radius, Path.Direction.CW)
        canvas.clipPath(paint.path)
        paint.background.style = Paint.Style.FILL
        paint.background.color = fillColor
        canvas.drawRect(rect.left, rect.top, rect.left + badgeWidth, rect.bottom, paint.background)
        canvas.restore()
    }

    /** 标牌图案的对比墨色：浅底用深墨，深底用白墨 */
    private fun contrastInk(color: Int): Int {
        val luminance = 0.299 * Color.red(color) + 0.587 * Color.green(color) + 0.114 * Color.blue(color)
        return if (luminance < 140f) 0xFFFFFFFF.toInt() else 0xFF1A1A1A.toInt()
    }

    /** 精华标牌内的点赞大拇指剪影（标准 24 单位轮廓路径） */
    private fun drawThumbGlyph(canvas: Canvas, paint: PaintSet, cx: Float, cy: Float, r: Float, ink: Int) {
        if (r <= 0.8f) return
        val bg = paint.background
        bg.style = Paint.Style.FILL
        bg.color = ink
        val path = paint.path
        path.reset()
        // 袖口
        path.moveTo(1f, 21f)
        path.lineTo(5f, 21f)
        path.lineTo(5f, 9f)
        path.lineTo(1f, 9f)
        path.close()
        // 拇指与手掌
        path.moveTo(23f, 10f)
        path.cubicTo(23f, 8.9f, 22.1f, 8f, 21f, 8f)
        path.lineTo(14.69f, 8f)
        path.lineTo(15.64f, 3.43f)
        path.lineTo(15.67f, 3.11f)
        path.cubicTo(15.67f, 2.7f, 15.5f, 2.32f, 15.23f, 2.05f)
        path.lineTo(14.17f, 1f)
        path.lineTo(7.58f, 7.59f)
        path.cubicTo(7.22f, 7.95f, 7f, 8.45f, 7f, 9f)
        path.lineTo(7f, 19f)
        path.cubicTo(7f, 20.1f, 7.9f, 21f, 9f, 21f)
        path.lineTo(18f, 21f)
        path.cubicTo(18.83f, 21f, 19.54f, 20.5f, 19.84f, 19.78f)
        path.lineTo(22.86f, 12.73f)
        path.cubicTo(22.95f, 12.5f, 23f, 12.26f, 23f, 12f)
        path.close()
        val scale = r / 12f
        canvas.save()
        canvas.translate(cx, cy)
        canvas.scale(scale, scale)
        canvas.translate(-12f, -12f)
        canvas.drawPath(path, bg)
        canvas.restore()
    }

    /** 车牌标牌内的特效图案：以 ink 绘制单色图形，plateColor 用于花蕊/镂空留白 */
    private fun drawEffectGlyph(
        canvas: Canvas, paint: PaintSet, effect: Int, cx: Float, cy: Float, r: Float, ink: Int, plateColor: Int
    ) {
        if (r <= 0.8f) return
        val bg = paint.background
        val border = paint.border
        bg.style = Paint.Style.FILL
        bg.color = ink
        border.color = ink
        border.strokeCap = Paint.Cap.ROUND
        border.strokeJoin = Paint.Join.ROUND
        val lineW = (r * 0.16f).coerceAtLeast(1.2f)
        when (effect) {
            DanmakuParticleEffect.SNOW -> {
                border.strokeWidth = lineW
                for (k in 0 until 3) {
                    val angle = k * PI.toFloat() / 3f
                    val dx = cos(angle) * r
                    val dy = sin(angle) * r
                    canvas.drawLine(cx - dx, cy - dy, cx + dx, cy + dy, border)
                }
                border.strokeWidth = (lineW * 0.8f).coerceAtLeast(1f)
                for (k in 0 until 6) {
                    val angle = k * PI.toFloat() / 3f
                    val px = cx + cos(angle) * r * 0.72f
                    val py = cy + sin(angle) * r * 0.72f
                    val fork = angle + PI.toFloat() / 3f
                    canvas.drawLine(px, py, px + cos(fork) * r * 0.24f, py + sin(fork) * r * 0.24f, border)
                    canvas.drawLine(px, py, px - cos(fork) * r * 0.24f, py - sin(fork) * r * 0.24f, border)
                }
                canvas.drawCircle(cx, cy, r * 0.16f, border)
            }
            DanmakuParticleEffect.FIREWORK -> {
                border.strokeWidth = lineW
                for (k in 0 until 8) {
                    val angle = k * PI.toFloat() / 4f
                    val dx = cos(angle)
                    val dy = sin(angle)
                    canvas.drawLine(
                        cx + dx * r * 0.28f, cy + dy * r * 0.28f,
                        cx + dx * r * 0.72f, cy + dy * r * 0.72f, border
                    )
                    canvas.drawCircle(cx + dx * r * 0.86f, cy + dy * r * 0.86f, r * 0.13f, bg)
                }
                canvas.drawCircle(cx, cy, r * 0.16f, bg)
            }
            DanmakuParticleEffect.PETALS -> {
                for (k in 0 until 5) {
                    val angle = k * (PI.toFloat() * 2f / 5f) - PI.toFloat() / 2f
                    canvas.drawCircle(cx + cos(angle) * r * 0.5f, cy + sin(angle) * r * 0.5f, r * 0.34f, bg)
                }
                bg.color = plateColor
                canvas.drawCircle(cx, cy, r * 0.2f, bg)
                for (k in 0 until 5) {
                    val angle = k * (PI.toFloat() * 2f / 5f) - PI.toFloat() / 2f
                    canvas.drawCircle(cx + cos(angle) * r * 0.36f, cy + sin(angle) * r * 0.36f, r * 0.06f, bg)
                }
            }
            DanmakuParticleEffect.CONFETTI -> {
                // 礼花筒 + 喷出的彩带与彩点（24 单位视口）
                val path = paint.path
                path.reset()
                path.moveTo(3f, 21f)
                path.lineTo(7f, 11f)
                path.lineTo(11f, 15f)
                path.close()
                bg.color = ink
                val scale = r / 12f
                canvas.save()
                canvas.translate(cx, cy)
                canvas.scale(scale, scale)
                canvas.translate(-12f, -12f)
                canvas.drawPath(path, bg)
                border.color = ink
                border.strokeWidth = 2f
                border.strokeCap = Paint.Cap.ROUND
                canvas.drawLine(11f, 14f, 19f, 4f, border)
                canvas.drawLine(11f, 14f, 21f, 10f, border)
                canvas.drawLine(12f, 13f, 14f, 3f, border)
                canvas.drawCircle(20.5f, 3.5f, 1.6f, bg)
                canvas.drawCircle(21.5f, 12.5f, 1.3f, bg)
                canvas.drawCircle(13.5f, 2.5f, 1.3f, bg)
                canvas.restore()
            }
            DanmakuParticleEffect.METEOR -> {
                border.strokeWidth = (r * 0.22f).coerceAtLeast(1.2f)
                canvas.drawLine(cx - r * 0.78f, cy + r * 0.78f, cx + r * 0.42f, cy - r * 0.42f, border)
                canvas.drawCircle(cx + r * 0.55f, cy - r * 0.55f, r * 0.32f, bg)
            }
            DanmakuParticleEffect.STAR -> {
                paint.path.reset()
                for (k in 0 until 10) {
                    val radius = if (k % 2 == 0) r else r * 0.45f
                    val angle = -PI.toFloat() / 2f + k * (PI.toFloat() / 5f)
                    val px = cx + cos(angle) * radius
                    val py = cy + sin(angle) * radius
                    if (k == 0) paint.path.moveTo(px, py) else paint.path.lineTo(px, py)
                }
                paint.path.close()
                canvas.drawPath(paint.path, bg)
            }
            DanmakuParticleEffect.HEART -> {
                // 标准心形轮廓（24 单位视口）
                val path = paint.path
                path.reset()
                path.moveTo(12f, 21.35f)
                path.lineTo(10.55f, 20.03f)
                path.cubicTo(5.4f, 15.36f, 2f, 12.28f, 2f, 8.5f)
                path.cubicTo(2f, 5.42f, 4.42f, 3f, 7.5f, 3f)
                path.cubicTo(9.24f, 3f, 10.91f, 3.81f, 12f, 5.09f)
                path.cubicTo(13.09f, 3.81f, 14.76f, 3f, 16.5f, 3f)
                path.cubicTo(19.58f, 3f, 22f, 5.42f, 22f, 8.5f)
                path.cubicTo(22f, 12.28f, 18.6f, 15.36f, 13.45f, 20.04f)
                path.close()
                val scale = r / 12f
                canvas.save()
                canvas.translate(cx, cy)
                canvas.scale(scale, scale)
                canvas.translate(-12f, -12f)
                canvas.drawPath(path, bg)
                canvas.restore()
            }
            DanmakuParticleEffect.BUBBLE -> {
                border.strokeWidth = lineW
                canvas.drawCircle(cx, cy, r * 0.74f, border)
                canvas.drawCircle(cx - r * 0.3f, cy - r * 0.3f, r * 0.16f, bg)
            }
            DanmakuParticleEffect.COIN -> {
                canvas.drawCircle(cx, cy, r * 0.86f, bg)
                border.color = plateColor
                border.strokeWidth = (r * 0.16f).coerceAtLeast(1.2f)
                canvas.drawCircle(cx, cy, r * 0.52f, border)
                bg.color = plateColor
                canvas.drawRect(cx - r * 0.18f, cy - r * 0.18f, cx + r * 0.18f, cy + r * 0.18f, bg)
            }
            DanmakuParticleEffect.WARNING -> {
                // 警示三角形 + 感叹号
                paint.path.reset()
                paint.path.moveTo(cx, cy - r * 0.82f)
                paint.path.lineTo(cx + r * 0.86f, cy + r * 0.72f)
                paint.path.lineTo(cx - r * 0.86f, cy + r * 0.72f)
                paint.path.close()
                canvas.drawPath(paint.path, bg)
                bg.color = plateColor
                canvas.drawRect(cx - r * 0.1f, cy - r * 0.3f, cx + r * 0.1f, cy + r * 0.26f, bg)
                canvas.drawCircle(cx, cy + r * 0.47f, r * 0.12f, bg)
            }
            else -> drawSparkle(canvas, paint, cx, cy, r * 0.8f, ink)
        }
        border.strokeCap = Paint.Cap.BUTT
        border.strokeJoin = Paint.Join.MITER
    }

    /** murmur3 fmix64：相邻输入哈希完全无关，避免相邻文本背景色扎堆 */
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

        /** 车牌式左侧标牌宽度相对字号的倍数 */
        const val BADGE_WIDTH_RATIO = 0.92f

        /** 轨道行高基准字号（B 站单位） */
        const val BASE_TEXT_SIZE = 25f

        /** 行高相对字号的倍数：须容纳文字、描边与花式内边距，过小会导致相邻行压字 */
        const val LINE_HEIGHT_RATIO = 1.8f

        /** 花式内边距相对字号的倍数与上下限：保证四边留白明显且不撑破行高 */
        const val FANCY_PADDING_RATIO = 0.28f
        const val FANCY_PADDING_MIN = 5f
        const val FANCY_PADDING_MAX = 10f

        /** 简约样式圆角半径（像素，按字号缩放） */
        const val FANCY_RADIUS = 4f

        /** 徽章样式切角尺寸（像素，按字号缩放） */
        const val BADGE_CUT = 5f

        /** 花式背景上下留白（设计像素，按字号缩放）：保证相邻两行的边框之间有明显间隙 */
        const val FANCY_EDGE_INSET = 2.5f

        /** 深色文字的描边色：带透明度的白，避免纯白在暗场景下过亮刺眼 */
        const val SHADOW_WHITE = 0xE6FFFFFF.toInt()

        /** 彩色/白色文字的描边色：带透明度的黑，轮廓实且不抢主体颜色 */
        const val SHADOW_BLACK = 0xE6000000.toInt()

        /** 关键词徽章配色 */
        const val KEYWORD_GOLD = 0xFFFFC107.toInt()

        /** 精华弹幕专属配色：天蓝主框 + 亮蓝外光 + 深藏蓝底 + 冰蓝内框 + 深蓝标牌底（白图标） */
        const val HIGHLIGHT_COLOR = 0xFF29B6F6.toInt()
        const val HIGHLIGHT_PLATE = 0xFF0288D1.toInt()
        const val HIGHLIGHT_GLOW = 0x5900B0FF
        const val HIGHLIGHT_BG = 0xC72B6E9E.toInt()
        const val HIGHLIGHT_INNER = 0xFFB3E5FC.toInt()
        const val HIGHLIGHT_DIVIDER = 0xFFE1F5FE.toInt()

        /** 贴纸样式文字与描边色：白底黑字保证对比 */
        const val STICKER_TEXT_COLOR = 0xFF1F1F1F.toInt()
        const val STICKER_BORDER_COLOR = 0xCC202020.toInt()

        /** 警示条纹主色与条纹色 */
        const val WARN_COLOR = 0xFFFFD600.toInt()
        const val WARN_STRIPE_COLOR = 0xE6FFD600.toInt()

        /** 文字判定：纯符号/纯 emoji 弹幕不叠加背景 */
        val TEXT_CHAR = Regex("[\\p{L}\\p{N}]")

        /** 场景联动关键词：高能预警使用警示条纹，名场面/完结类使用专属金色徽章 */
        val WARN_WORDS = listOf("前方高能", "高能预警", "核能预警")
        val BADGE_WORDS = listOf("名场面", "完结撒花", "封神", "泪目", "破防", "yyds", "YYDS")

        /** 短互动文本：+1、666、问号/感叹号串等，适配专属高亮胶囊 */
        val SHORT_INTERACTIVE = Regex("(?i)^(\\+?\\d{1,3}|6{3,}|[?？!！。.~～]+|哈哈+|嘿嘿+|好的|收到)$")

        /** 花式覆盖比例：过高会整屏都是背景框，只对部分文本叠加 */
        const val FANCY_COVERAGE = 0.4f

        /** 随机样式的哈希盐与候选样式 */
        const val RANDOM_STYLE_SEED = 0x52414E44L
        val RANDOM_STYLES = intArrayOf(
            DanmakuFancyStyle.SIMPLE,
            DanmakuFancyStyle.CAPSULE,
            DanmakuFancyStyle.NEON,
            DanmakuFancyStyle.BADGE,
            DanmakuFancyStyle.SIGN,
            DanmakuFancyStyle.ESPORT,
            DanmakuFancyStyle.STICKER,
            DanmakuFancyStyle.HOLO,
            DanmakuFancyStyle.SPARKLE,
            DanmakuFancyStyle.UNDERLINE,
            DanmakuFancyStyle.GRADIENT
        )

        /** 与文字色有对比度的描边/底色基色 */
        val PALETTE = intArrayOf(
            0xFFE53935.toInt(), 0xFFFB8C00.toInt(), 0xFFFDD835.toInt(),
            0xFF43A047.toInt(), 0xFF00ACC1.toInt(), 0xFF1E88E5.toInt(),
            0xFF8E24AA.toInt(), 0xFFF06292.toInt(), 0xFF607D8B.toInt()
        )
    }
}
