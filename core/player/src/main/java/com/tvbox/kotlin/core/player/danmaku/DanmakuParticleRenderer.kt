package com.tvbox.kotlin.core.player.danmaku

import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.min
import kotlin.math.sin

/**
 * 全屏氛围粒子：烟花、礼花、梅花、雪花、流星、星光、爱心、泡泡、金币雨、警示预警。
 *
 * 无状态渲染：粒子位置由时间与下标哈希直接计算，不维护粒子列表，
 * 每帧只做固定次数图元绘制，避免分配与状态更新开销；
 * 低端设备按 [density] 降低粒子数量与尺寸，不关闭特效本身。
 */
internal class DanmakuParticleRenderer {

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val rect = RectF()
    private val heartPath = Path()
    private val bandPath = Path()

    /** 单位六角雪晶路径：六条主枝两级分叉 + 中心小环，绘制时由画布矩阵缩放旋转 */
    private val snowflakePath = Path().also { buildSnowflake(it) }

    /** 单位五角星路径：外径 1、内径 0.45，绘制时由画布矩阵缩放旋转 */
    private val starPath = Path().also { buildStar(it) }

    /** 单位梅花花冠路径：五片圆润花瓣重叠组成，绘制时由画布矩阵缩放旋转 */
    private val plumBlossomPath = Path().also { buildPlumBlossom(it) }

    /** 单位梅花花蕊路径：中心花心 + 放射状雄蕊小点 */
    private val plumCorePath = Path().also { buildPlumCore(it) }

    private fun buildPlumBlossom(path: Path) {
        for (k in 0 until 5) {
            val angle = -PI.toFloat() / 2f + k * TWO_PI / 5f
            path.addCircle(cos(angle) * 0.46f, sin(angle) * 0.46f, 0.52f, Path.Direction.CW)
        }
    }

    private fun buildPlumCore(path: Path) {
        path.addCircle(0f, 0f, 0.17f, Path.Direction.CW)
        for (k in 0 until 8) {
            val angle = k * TWO_PI / 8f
            path.addCircle(cos(angle) * 0.3f, sin(angle) * 0.3f, 0.06f, Path.Direction.CW)
        }
    }

    private fun buildStar(path: Path) {
        for (k in 0 until 10) {
            val radius = if (k % 2 == 0) 1f else 0.45f
            val angle = -PI.toFloat() / 2f + k * (PI.toFloat() / 5f)
            val x = cos(angle) * radius
            val y = sin(angle) * radius
            if (k == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        path.close()
    }

    private fun buildSnowflake(path: Path) {
        val forkAngle = PI.toFloat() / 3f
        for (k in 0 until 6) {
            val angle = k * forkAngle
            val ca = cos(angle)
            val sa = sin(angle)
            path.moveTo(0f, 0f)
            path.lineTo(ca, sa)
            // 两级对称分枝，模拟真实雪花的枝晶结构
            for (branch in 0 until 2) {
                val pos = if (branch == 0) 0.52f else 0.78f
                val len = if (branch == 0) 0.3f else 0.2f
                val sx = ca * pos
                val sy = sa * pos
                val angle1 = angle + forkAngle
                val angle2 = angle - forkAngle
                path.moveTo(sx, sy)
                path.lineTo(sx + cos(angle1) * len, sy + sin(angle1) * len)
                path.moveTo(sx, sy)
                path.lineTo(sx + cos(angle2) * len, sy + sin(angle2) * len)
            }
        }
        path.addCircle(0f, 0f, 0.13f, Path.Direction.CW)
    }

    fun draw(canvas: Canvas, width: Float, height: Float, timeMs: Long, density: Float, effect: Int) {
        if (width <= 0f || height <= 0f) return
        val factor = density.coerceIn(0.25f, 1f)
        // 以短边 540 为基准缩放图元尺寸，高分辨率屏下粒子才够清晰；低端设备略缩小并减少数量
        val unit = (min(width, height) / 540f).coerceIn(1.5f, 4f) * if (factor < 1f) 0.85f else 1f
        when (effect) {
            DanmakuParticleEffect.SNOW ->
                drawSnow(canvas, width, height, timeMs, unit, scaled(SNOW_COUNT, factor))
            DanmakuParticleEffect.FIREWORK ->
                drawFirework(canvas, width, height, timeMs, unit, if (factor < 1f) 1 else 2)
            DanmakuParticleEffect.CONFETTI ->
                drawConfetti(canvas, width, height, timeMs, unit, scaled(CONFETTI_COUNT, factor))
            DanmakuParticleEffect.PETALS ->
                drawPetals(canvas, width, height, timeMs, unit, scaled(PETALS_COUNT, factor))
            DanmakuParticleEffect.METEOR ->
                drawMeteor(canvas, width, height, timeMs, unit, scaled(METEOR_COUNT, factor))
            DanmakuParticleEffect.STAR ->
                drawStars(canvas, width, height, timeMs, unit, scaled(STAR_COUNT, factor))
            DanmakuParticleEffect.HEART ->
                drawHearts(canvas, width, height, timeMs, unit, scaled(HEART_COUNT, factor))
            DanmakuParticleEffect.BUBBLE ->
                drawBubbles(canvas, width, height, timeMs, unit, scaled(BUBBLE_COUNT, factor))
            DanmakuParticleEffect.COIN ->
                drawCoins(canvas, width, height, timeMs, unit, scaled(COIN_COUNT, factor))
            DanmakuParticleEffect.WARNING ->
                drawWarning(canvas, width, height, timeMs, unit)
        }
    }

    /** 预警特效：上下两条黄黑警示斜纹带随警报节奏闪烁，屏幕四周红色描边呼吸 */
    private fun drawWarning(canvas: Canvas, w: Float, h: Float, timeMs: Long, unit: Float) {
        val t = timeMs / 1000f
        val pulse = 0.55f + 0.45f * sin(t * 7f)
        val barHeight = (14f * unit).coerceAtMost(h * 0.08f)
        drawHazardBand(canvas, w, 0f, barHeight, pulse, unit)
        drawHazardBand(canvas, w, h - barHeight, barHeight, pulse, unit)
        paint.style = Paint.Style.STROKE
        paint.color = 0xFFFF1744.toInt()
        paint.alpha = (90 + pulse * 120).toInt().coerceIn(0, 255)
        paint.strokeWidth = 3f * unit
        canvas.drawRect(0f, 0f, w, h, paint)
    }

    /** 单条警示斜纹带：深底 + 周期平铺的黄色斜纹 */
    private fun drawHazardBand(canvas: Canvas, w: Float, top: Float, height: Float, pulse: Float, unit: Float) {
        paint.style = Paint.Style.FILL
        paint.color = 0xCC101010.toInt()
        paint.alpha = (150 + pulse * 80).toInt().coerceIn(0, 255)
        canvas.drawRect(0f, top, w, top + height, paint)
        paint.color = 0xFFFFD600.toInt()
        paint.alpha = (160 + pulse * 85).toInt().coerceIn(0, 255)
        val period = 26f * unit
        val stripe = period * 0.42f
        val path = bandPath
        var x = -height
        while (x < w + height) {
            path.reset()
            path.moveTo(x, top + height)
            path.lineTo(x + stripe, top + height)
            path.lineTo(x + stripe + height, top)
            path.lineTo(x + height, top)
            path.close()
            canvas.drawPath(path, paint)
            x += period
        }
    }

    private fun scaled(count: Int, factor: Float): Int = (count * factor).toInt().coerceAtLeast(1)

    private fun drawSnow(canvas: Canvas, w: Float, h: Float, timeMs: Long, unit: Float, count: Int) {
        paint.color = SNOW_COLOR
        val t = timeMs / 1000f
        for (i in 0 until count) {
            val seed = hash(i)
            val baseX = (seed % 1000) / 1000f
            val speed = 0.045f + ((seed ushr 10) % 100) / 100f * 0.07f
            val phase = (seed % 997) / 997f
            val sway = 0.012f + ((seed ushr 7) % 50) / 50f * 0.02f
            val progress = positiveMod(speed * t + phase)
            val y = progress * (h + 60f * unit) - 30f * unit
            val x = baseX * w + sin(t * 0.8f + phase * 6.28f) * sway * w
            val radius = (4.2f + ((seed ushr 13) % 100) / 100f * 3.6f) * unit
            val rotation = (t * (28f + ((seed ushr 5) % 40)) + phase * 360f) % 360f
            // 柔光底晕 + 六角雪晶描线
            paint.style = Paint.Style.FILL
            paint.alpha = 55
            canvas.drawCircle(x, y, radius * 1.1f, paint)
            canvas.save()
            canvas.translate(x, y)
            canvas.rotate(rotation)
            canvas.scale(radius, radius)
            paint.style = Paint.Style.STROKE
            paint.strokeCap = Paint.Cap.ROUND
            paint.strokeJoin = Paint.Join.ROUND
            paint.strokeWidth = 0.14f
            paint.alpha = 225 + ((seed ushr 17) % 26)
            canvas.drawPath(snowflakePath, paint)
            canvas.restore()
        }
        paint.strokeCap = Paint.Cap.BUTT
    }

    private fun drawFirework(canvas: Canvas, w: Float, h: Float, timeMs: Long, unit: Float, bursts: Int) {
        val periodMs = FIREWORK_PERIOD_MS
        val period = periodMs.toFloat()
        val minSide = min(w, h)
        for (b in 0 until bursts) {
            // 多个爆点按周期错开相位，避免同时出现
            val shifted = timeMs + b * periodMs / bursts
            val cycle = shifted / periodMs
            val local = (shifted % periodMs).toFloat() / period
            if (local > FIREWORK_VISIBLE_RATIO) continue
            val p = local / FIREWORK_VISIBLE_RATIO
            val seed = hash((cycle * 31 + b + HASH_OFFSET).toInt())
            val cx = w * (0.15f + (seed % 70) / 100f)
            val cy = h * (0.12f + ((seed ushr 8) % 42) / 100f)
            val maxR = minSide * (0.18f + ((seed ushr 16) % 10) / 100f)
            val ease = 1f - (1f - p) * (1f - p)
            val radius = maxR * ease
            val fade = (1f - p).coerceIn(0f, 1f)
            val baseAngle = ((seed ushr 4) % 360) * 0.017453292f
            val colorIdx = abs((cycle + b).toInt()) % FIREWORK_COLORS.size
            val mainColor = FIREWORK_COLORS[colorIdx]
            val accentColor = FIREWORK_COLORS[(colorIdx + 3) % FIREWORK_COLORS.size]
            // 起爆瞬间的中心闪光，让初始爆炸更醒目
            if (p < 0.25f) {
                paint.style = Paint.Style.FILL
                paint.color = 0xFFFFFFFF.toInt()
                paint.alpha = ((1f - p / 0.25f) * 210).toInt().coerceIn(0, 255)
                canvas.drawCircle(cx, cy, maxR * 0.2f * (1f - p * 2f), paint)
            }
            for (k in 0 until FIREWORK_PARTICLES) {
                val angle = baseAngle + TWO_PI * k / FIREWORK_PARTICLES
                val inner = k % 2 == 0
                val r = radius * if (inner) 1f else 0.62f
                val px = cx + cos(angle) * r
                val py = cy + sin(angle) * r + r * r / (maxR * 7f)
                paint.style = Paint.Style.FILL
                paint.color = if (inner) mainColor else accentColor
                // 外层光晕 + 实心光点
                paint.alpha = (fade * 90).toInt().coerceIn(0, 255)
                canvas.drawCircle(px, py, (4.4f + 1.8f * fade) * unit, paint)
                paint.alpha = (fade * 255).toInt().coerceIn(0, 255)
                canvas.drawCircle(px, py, (2.6f + 1.6f * fade) * unit, paint)
                if (p < 0.65f) {
                    val tailX = cx + cos(angle) * r * 0.66f
                    val tailY = cy + sin(angle) * r * 0.66f + r * r / (maxR * 7f) * 0.44f
                    paint.alpha = (fade * 205).toInt().coerceIn(0, 255)
                    paint.style = Paint.Style.STROKE
                    paint.strokeCap = Paint.Cap.ROUND
                    paint.strokeWidth = 2.2f * unit
                    canvas.drawLine(tailX, tailY, px, py, paint)
                }
            }
        }
        paint.strokeCap = Paint.Cap.BUTT
    }

    private fun drawConfetti(canvas: Canvas, w: Float, h: Float, timeMs: Long, unit: Float, count: Int) {
        val t = timeMs / 1000f
        paint.style = Paint.Style.FILL
        for (i in 0 until count) {
            val seed = hash(i + HASH_OFFSET * 2)
            val left = i % 2 == 0
            val phase = (seed % 1000) / 1000f
            val period = 2.4f + ((seed ushr 10) % 30) / 100f * 0.6f
            val cycle = t / period + phase
            val local = cycle - floor(cycle)
            val lt = local * period
            val startX = if (left) {
                w * (0.04f + ((seed ushr 14) % 8) / 100f)
            } else {
                w * (0.96f - ((seed ushr 14) % 8) / 100f)
            }
            val vx = (if (left) 1f else -1f) * (0.34f + ((seed ushr 5) % 100) / 100f * 0.34f) * w
            val vy = -(0.82f + ((seed ushr 20) % 100) / 100f * 0.32f) * h
            val gravity = 1.75f * h
            val x = startX + vx * lt
            val y = h + vy * lt + 0.5f * gravity * lt * lt
            if (y > h + 30f * unit || x < -30f * unit || x > w + 30f * unit) continue
            val fadeOut = if (local > 0.86f) ((1f - local) / 0.14f).coerceIn(0f, 1f) else 1f
            paint.color = CONFETTI_COLORS[i % CONFETTI_COLORS.size]
            paint.alpha = (fadeOut * 255).toInt().coerceIn(0, 255)
            val ribbonWidth = (4.2f + ((seed ushr 11) % 40) / 100f * 2.6f) * unit
            val ribbonLength = (10f + ((seed ushr 16) % 50) / 100f * 8f) * unit
            val spin = t * (260f + ((seed ushr 8) % 100) * 2f) + phase * 360f
            val flip = 0.35f + 0.65f * abs(cos(spin * 0.017453292f))
            canvas.save()
            canvas.translate(x, y)
            canvas.rotate(spin)
            canvas.scale(flip, 1f)
            rect.set(-ribbonWidth * 0.5f, -ribbonLength * 0.5f, ribbonWidth * 0.5f, ribbonLength * 0.5f)
            canvas.drawRoundRect(rect, ribbonWidth * 0.35f, ribbonWidth * 0.35f, paint)
            canvas.restore()
        }
    }

    private fun drawPetals(canvas: Canvas, w: Float, h: Float, timeMs: Long, unit: Float, count: Int) {
        paint.style = Paint.Style.FILL
        val t = timeMs / 1000f
        for (i in 0 until count) {
            val seed = hash(i + HASH_OFFSET * 3)
            val baseX = (seed % 1000) / 1000f
            val speed = 0.05f + ((seed ushr 10) % 100) / 100f * 0.05f
            val phase = (seed % 991) / 991f
            val sway = 0.022f + ((seed ushr 7) % 50) / 50f * 0.03f
            val progress = positiveMod(speed * t + phase)
            val y = progress * (h + 60f * unit) - 30f * unit
            val x = baseX * w + sin(t * 0.55f + phase * 6.28f) * sway * w
            // 整朵五瓣梅花：红/粉/白花色 + 黄色花蕊，随下落旋转翻飞
            val size = (4.2f + ((seed ushr 13) % 100) / 100f * 3.6f) * unit
            val spin = t * 70f + phase * 360f
            val flip = 0.55f + 0.45f * abs(cos(spin * 0.017453292f * 0.6f))
            paint.color = PLUM_COLORS[i % PLUM_COLORS.size]
            paint.alpha = 225 + ((seed ushr 17) % 31)
            canvas.save()
            canvas.translate(x, y)
            canvas.rotate(spin)
            canvas.scale(flip, 1f)
            canvas.scale(size, size)
            canvas.drawPath(plumBlossomPath, paint)
            paint.color = PLUM_CORE_COLOR
            paint.alpha = 245
            canvas.drawPath(plumCorePath, paint)
            canvas.restore()
        }
    }

    private fun drawMeteor(canvas: Canvas, w: Float, h: Float, timeMs: Long, unit: Float, count: Int) {
        val t = timeMs / 1000f
        val dirX = -0.87f
        val dirY = 0.5f
        val span = w + h
        for (i in 0 until count) {
            val seed = hash(i + HASH_OFFSET * 4)
            val phase = (seed % 1000) / 1000f
            val period = 1.5f + ((seed ushr 10) % 100) / 100f * 1.2f
            val local = positiveMod(t / period + phase)
            val startX = w * (0.45f + ((seed ushr 16) % 60) / 100f)
            val startY = -h * (0.05f + ((seed ushr 22) % 25) / 100f)
            val travel = span * 1.1f
            val headX = startX + dirX * travel * local
            val headY = startY + dirY * travel * local
            val tailLen = span * (0.16f + ((seed ushr 5) % 100) / 100f * 0.08f)
            val tailX = headX - dirX * tailLen
            val tailY = headY - dirY * tailLen
            val fade = sin(local * PI.toFloat()).coerceAtLeast(0f)
            paint.color = METEOR_COLORS[i % METEOR_COLORS.size]
            paint.style = Paint.Style.STROKE
            paint.strokeCap = Paint.Cap.ROUND
            paint.strokeWidth = 4.4f * unit
            paint.alpha = (fade * 75).toInt().coerceIn(0, 255)
            canvas.drawLine(tailX, tailY, headX, headY, paint)
            paint.strokeWidth = 1.8f * unit
            paint.alpha = (fade * 235).toInt().coerceIn(0, 255)
            canvas.drawLine(tailX, tailY, headX, headY, paint)
            paint.style = Paint.Style.FILL
            paint.color = 0xFFFFFFFF.toInt()
            paint.alpha = (fade * 255).toInt().coerceIn(0, 255)
            canvas.drawCircle(headX, headY, 2.8f * unit, paint)
        }
        paint.strokeCap = Paint.Cap.BUTT
    }

    private fun drawStars(canvas: Canvas, w: Float, h: Float, timeMs: Long, unit: Float, count: Int) {
        val t = timeMs / 1000f
        for (i in 0 until count) {
            val seed = hash(i + HASH_OFFSET * 5)
            val baseX = (seed % 1000) / 1000f
            val baseY = ((seed ushr 10) % 1000) / 1000f
            val phase = (seed % 913) / 913f
            val twinkle = 0.5f + 0.5f * sin(t * (1.8f + ((seed ushr 4) % 100) / 40f) + phase * 6.28f)
            val x = baseX * w + sin(t * 0.35f + phase * 6.28f) * 8f * unit
            val y = baseY * h + cos(t * 0.3f + phase * 6.28f) * 6f * unit
            // 不用圆形光晕，避免高分辨率下变成大圆盘；改为实心五角星 + 部分星芒
            val size = (2.4f + ((seed ushr 12) % 100) / 100f * 2.6f) * unit
            val rotation = (t * (12f + ((seed ushr 6) % 20)) + phase * 360f) % 360f
            val color = STAR_COLORS[i % STAR_COLORS.size]
            val alpha = (95 + twinkle * 160).toInt().coerceIn(0, 255)
            canvas.save()
            canvas.translate(x, y)
            canvas.rotate(rotation)
            canvas.scale(size, size)
            paint.style = Paint.Style.FILL
            paint.color = color
            paint.alpha = alpha
            canvas.drawPath(starPath, paint)
            canvas.restore()
        }
        paint.strokeCap = Paint.Cap.BUTT
    }

    private fun drawHearts(canvas: Canvas, w: Float, h: Float, timeMs: Long, unit: Float, count: Int) {
        val t = timeMs / 1000f
        paint.style = Paint.Style.FILL
        for (i in 0 until count) {
            val seed = hash(i + HASH_OFFSET * 6)
            val baseX = (seed % 1000) / 1000f
            val phase = (seed % 983) / 983f
            val period = 3.2f + ((seed ushr 9) % 100) / 100f * 1.8f
            val local = positiveMod(t / period + phase)
            val y = h + 40f * unit - local * (h + 80f * unit)
            val x = baseX * w + sin(t * 1.1f + phase * 6.28f) * 0.035f * w
            val size = (4.6f + ((seed ushr 13) % 100) / 100f * 4.6f) * unit
            val fade = sin(local * PI.toFloat()).coerceAtLeast(0f)
            val alpha = (60 + fade * 195).toInt().coerceIn(0, 255)
            paint.color = HEART_COLORS[i % HEART_COLORS.size]
            canvas.save()
            canvas.translate(x, y)
            canvas.rotate(sin(t * 0.8f + phase * 6.28f) * 12f)
            paint.alpha = (alpha * 0.28f).toInt().coerceIn(0, 255)
            drawHeartPath(canvas, size * 1.35f)
            paint.alpha = alpha
            drawHeartPath(canvas, size)
            canvas.restore()
        }
    }

    private fun drawHeartPath(canvas: Canvas, s: Float) {
        heartPath.reset()
        heartPath.moveTo(0f, 0.95f * s)
        heartPath.cubicTo(-1.35f * s, 0.05f * s, -1.0f * s, -0.95f * s, 0f, -0.32f * s)
        heartPath.cubicTo(1.0f * s, -0.95f * s, 1.35f * s, 0.05f * s, 0f, 0.95f * s)
        heartPath.close()
        canvas.drawPath(heartPath, paint)
    }

    private fun drawBubbles(canvas: Canvas, w: Float, h: Float, timeMs: Long, unit: Float, count: Int) {
        val t = timeMs / 1000f
        for (i in 0 until count) {
            val seed = hash(i + HASH_OFFSET * 7)
            val baseX = (seed % 1000) / 1000f
            val phase = (seed % 971) / 971f
            val period = 4.2f + ((seed ushr 9) % 100) / 100f * 2.4f
            val local = positiveMod(t / period + phase)
            val radius = (7f + ((seed ushr 13) % 100) / 100f * 14f) * unit
            val y = h + radius - local * (h + radius * 2f)
            val x = baseX * w + sin(t * 0.9f + phase * 6.28f) * 0.028f * w
            val fade = 0.35f + 0.65f * (0.5f + 0.5f * sin(local * PI.toFloat()))
            paint.style = Paint.Style.FILL
            paint.color = BUBBLE_COLORS[i % BUBBLE_COLORS.size]
            paint.alpha = (fade * 78).toInt().coerceIn(0, 255)
            canvas.drawCircle(x, y, radius, paint)
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = (2.2f * unit).coerceAtLeast(2f)
            paint.color = 0xFFEAF7FF.toInt()
            paint.alpha = (fade * 230).toInt().coerceIn(0, 255)
            canvas.drawCircle(x, y, radius, paint)
            paint.style = Paint.Style.FILL
            paint.alpha = (fade * 245).toInt().coerceIn(0, 255)
            canvas.drawCircle(x - radius * 0.35f, y - radius * 0.38f, radius * 0.22f, paint)
        }
    }

    private fun drawCoins(canvas: Canvas, w: Float, h: Float, timeMs: Long, unit: Float, count: Int) {
        val t = timeMs / 1000f
        for (i in 0 until count) {
            val seed = hash(i + HASH_OFFSET * 8)
            val baseX = (seed % 1000) / 1000f
            val speed = 0.2f + ((seed ushr 10) % 100) / 100f * 0.12f
            val phase = (seed % 977) / 977f
            val progress = positiveMod(speed * t + phase)
            val y = progress * (h + 60f * unit) - 30f * unit
            val x = baseX * w + sin(t * 1.4f + phase * 6.28f) * 0.02f * w
            val radius = (6f + ((seed ushr 13) % 100) / 100f * 6f) * unit
            val spin = t * (300f + ((seed ushr 8) % 120)) + phase * 360f
            val flip = 0.3f + 0.7f * abs(cos(spin * 0.017453292f))
            paint.style = Paint.Style.FILL
            paint.color = COIN_GOLD
            paint.alpha = 75
            canvas.drawCircle(x, y, radius * 1.5f, paint)
            canvas.save()
            canvas.translate(x, y)
            canvas.scale(flip, 1f)
            paint.alpha = 250
            paint.color = COIN_GOLD
            canvas.drawCircle(0f, 0f, radius, paint)
            paint.color = COIN_LIGHT
            canvas.drawCircle(0f, 0f, radius * 0.78f, paint)
            paint.color = COIN_DARK
            rect.set(-radius * 0.28f, -radius * 0.28f, radius * 0.28f, radius * 0.28f)
            canvas.drawRect(rect, paint)
            paint.color = 0xFFFFF8E1.toInt()
            canvas.drawCircle(-radius * 0.45f, -radius * 0.48f, radius * 0.14f, paint)
            canvas.restore()
        }
    }

    private fun positiveMod(value: Float): Float = ((value % 1f) + 1f) % 1f

    private fun hash(i: Int): Int {
        var x = i * 0x9E3779B1.toInt()
        x = (x xor (x ushr 16)) * 0x85EBCA6B.toInt()
        x = x xor (x ushr 13)
        return x and 0x7FFFFFFF
    }

    private companion object {
        const val SNOW_COUNT = 46
        const val CONFETTI_COUNT = 54
        const val PETALS_COUNT = 30
        const val METEOR_COUNT = 14
        const val STAR_COUNT = 44
        const val HEART_COUNT = 24
        const val BUBBLE_COUNT = 26
        const val COIN_COUNT = 34
        const val FIREWORK_PERIOD_MS = 1400L
        const val FIREWORK_VISIBLE_RATIO = 0.85f
        const val FIREWORK_PARTICLES = 18
        const val HASH_OFFSET = 1000
        const val TWO_PI = 6.2831855f

        const val SNOW_COLOR = 0xFFFFFFFF.toInt()
        const val COIN_GOLD = 0xFFFFC107.toInt()
        const val COIN_LIGHT = 0xFFFFE082.toInt()
        const val COIN_DARK = 0xFFD39E00.toInt()
        const val PLUM_CORE_COLOR = 0xFFFFE082.toInt()
        /** 梅花花色：红梅、粉梅、浅粉、白梅 */
        val PLUM_COLORS = intArrayOf(
            0xFFE53935.toInt(), 0xFFE91E63.toInt(), 0xFFFF6B81.toInt(), 0xFFFF99AD.toInt(), 0xFFFFF3E0.toInt()
        )
        val FIREWORK_COLORS = intArrayOf(
            0xFFFFD54F.toInt(), 0xFFFF8A65.toInt(), 0xFF4FC3F7.toInt(),
            0xFF81C784.toInt(), 0xFFBA68C8.toInt(), 0xFFFFF176.toInt()
        )
        val CONFETTI_COLORS = intArrayOf(
            0xFFFF5252.toInt(), 0xFFFFD740.toInt(), 0xFF4FC3F7.toInt(), 0xFF69F0AE.toInt(),
            0xFFE040FB.toInt(), 0xFFFF6E40.toInt(), 0xFFFFF176.toInt(), 0xFF18FFFF.toInt()
        )
        val METEOR_COLORS = intArrayOf(
            0xFF9BE7FF.toInt(), 0xFFFFF3B0.toInt(), 0xFFE1BEE7.toInt(), 0xFFB3E5FC.toInt()
        )
        val STAR_COLORS = intArrayOf(
            0xFFFFFFFF.toInt(), 0xFFFFF59D.toInt(), 0xFFB3E5FC.toInt(), 0xFFFFCDD2.toInt()
        )
        val HEART_COLORS = intArrayOf(
            0xFFFF4081.toInt(), 0xFFFF1744.toInt(), 0xFFFF80AB.toInt(), 0xFFFF5252.toInt()
        )
        val BUBBLE_COLORS = intArrayOf(
            0xFF80D8FF.toInt(), 0xFFB2EBF2.toInt(), 0xFFFFAB91.toInt(), 0xFFCE93D8.toInt()
        )
    }
}
