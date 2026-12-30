package com.tvbox.kotlin.core.player.danmaku

import android.app.ActivityManager
import android.content.Context
import android.graphics.Canvas
import android.graphics.Movie
import android.graphics.Paint
import android.os.Looper
import android.os.SystemClock
import android.util.AttributeSet
import android.view.Choreographer
import android.view.View
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import kotlin.math.cos
import kotlin.math.sin

/**
 * 弹幕渲染视图。
 *
 * 时间轴与视频进度解耦：宿主通过 [clockProvider] 逐帧提供播放位置（倍速播放、
 * 缓冲与 seek 都由宿主推算），未提供时退回按真实时间推进。
 *
 * 排版规则（按主流播放器布局）：
 * - 位置由弹幕自身时间戳决定，同一帧入场的多条弹幕会因时间差自然错开，
 *   不会整齐地并排成列；
 * - 轨道按类型分区：顶部固定、滚动、底部固定各有独立行池，
 *   固定弹幕停留期间滚动弹幕不会被整行挤掉，滚动弹幕也不会占住固定弹幕的位置；
 *   固定弹幕塔基行占满后抢占滚动行继续叠加，可一层层叠满整屏；
 * - 轨道已满或已超出时间窗口的弹幕直接跳过：不叠加（会压字）、不排队（会滞后于画面）；
 * - 同内容弹幕在屏期间合并为一条并追加数量角标，避免刷屏；
 * - 全片反复出现的同一内容视为精华：叠加花式样式与脉动强调，与其他弹幕使用相同间隔；
 * - 同一时刻的一小批短弹幕会首尾相接排成一列（跑火车），而不是各自从右边缘涌入；
 * - 滚动速度按字号换算，预览窗与全屏下字符移动速度一致。
 *
 * 只有宿主主动跳转（[seekTo]）才重建时间轴，跳过的区间不再补放；
 * 预览窗与全屏切换（尺寸变化）只重排、不清屏，弹幕保持连续。
 */
class DanmakuView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    /** 外部播放位置来源（浮点毫秒）：返回 <= 0 表示不可用，退回内部时钟 */
    var clockProvider: (() -> Double)? = null

    /** 弹幕准备完成回调（主线程）：视图可开始渲染 */
    var onPrepared: (() -> Unit)? = null

    /** 是否已装载弹幕数据（宿主的渲染前置条件） */
    var isPrepared: Boolean = false
        private set

    /** 渲染配置：变更即时生效（行数/字号/透明度/花式/速度） */
    var config: DanmakuConfig = DanmakuConfig()
        set(value) {
            val geometryChanged = field.maxLines != value.maxLines || field.fontScale != value.fontScale
            val speedChanged = field.durationFactor != value.durationFactor
            val styleChanged = field.fancy != value.fancy ||
                field.fancyStyle != value.fancyStyle ||
                field.randomColor != value.randomColor
            field = value
            renderer.configure(width, height, value)
            if (geometryChanged || scrollPool.freeAt.isEmpty()) {
                // 行数/字号变化只重排，不打断正在滚动的弹幕
                rebuildTracks(keepActive = true)
                reflowActive()
            } else if (speedChanged || styleChanged) {
                // 样式/颜色变化需重新烘焙同屏弹幕，切换即时生效且不中断滚动进度
                reflowActive()
            }
            invalidate()
        }

    private val renderer = DanmakuRenderer()

    /** 全屏氛围粒子（烟花/礼花/梅花/雪花/流星/星光/爱心/泡泡/金币雨/警示预警），绘制在弹幕最上层 */
    private val particleRenderer = DanmakuParticleRenderer()


    /** 按时间升序排列的弹幕源 */
    private var items: List<DanmakuItem> = emptyList()

    /** 时间轴游标：下一条待进入的弹幕下标 */
    private var cursor = 0

    /** 同屏活动弹幕 */
    private val active = ArrayList<ActiveDanmaku>()

    /** 同内容合并表：文本 → 当前屏上的弹幕，用于累加数量角标 */
    private val mergeMap = HashMap<String, ActiveDanmaku>()

    /**
     * 待入场队列：轨道暂满时先排队等空位，超过 [PENDING_MAX_WAIT_MS] 才丢弃。
     *
     * 直接丢弃会让密集段落里大量弹幕永远看不到；排队几分钟会明显滞后于画面，
     * 因此只在短窗口内容忍延迟，入场时按当前时刻从右边缘开始滚。
     */
    private val pending = ArrayDeque<DanmakuItem>()

    /** 时间轴（毫秒），用于游标、入场与合并等离散判定 */
    private var currentTimeMs = 0L

    /** 逐帧渲染时间（浮点毫秒），供位置与动效计算 */
    private var renderTimeMs = 0.0

    private var playing = false

    /** 是否允许渲染（[hide] 关闭后不再绘制，但不影响宿主对可见性的控制） */
    private var renderEnabled = true

    /** 内部时钟推进基准 */
    private var lastUptimeMs = 0L

    /** 滚动弹幕行池 */
    private val scrollPool = TrackPool()

    /** 顶部固定弹幕行池：独立于滚动区，停留期间不会挤掉滚动弹幕 */
    private val topPool = TrackPool()

    /** 底部固定弹幕行池 */
    private val bottomPool = TrackPool()

    /** 轨道分区结果：顶部固定行数、滚动行数、底部固定行数 */
    private var trackLayout = TrackLayout(0, 1, 0)

    /**
     * 滚动行被固定弹幕（迭塔）占用的截止时间。
     *
     * 固定弹幕可以抢占滚动行：与播放器一致，固定弹幕逐行叠满整屏，
     * 期间滚动弹幕不再进入这些行，已进入的照常滚完（允许重叠）。
     */
    private var fixedStackFreeAt = LongArray(0)

    /** 精华弹幕文本集合：同一文本在整集出现次数达到阈值的短文本 */
    private var hotTexts: Set<String> = emptySet()

    /** 列车锚点：列车编号 → 最后一条已入场成员，后续成员紧贴它的尾部入场 */
    private val trainAnchors = HashMap<Int, ActiveDanmaku>()

    private val drawPaint = Paint(Paint.FILTER_BITMAP_FLAG)

    /**
     * 全屏特效粒子密度折减标记：仅用于降低粒子密度。
     * 系统可能将大内存设备误判为低内存，弹幕动效由用户开关控制，不按此屏蔽。
     */
    private val deviceMotionAllowed: Boolean by lazy {
        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
        am == null || !am.isLowRamDevice
    }

    /** 当前触发的全屏特效类型、起止弹幕时间（毫秒）；类型为 0 表示未触发 */
    private var particleType = DanmakuParticleEffect.OFF
    private var particleStartMs = 0L
    private var particleEndMs = 0L

    /** 当前帧已绘制的 GIF 弹幕数：超过 [MAX_ACTIVE_GIF] 后回退静态首帧，控制每帧开销 */
    private var activeGifDrawCount = 0

    /** 后台烘焙线程池：位图排版与文字测量放在空闲核心上，主线程只做贴图 */
    private var bakeExecutor: ExecutorService? = null

    /** 已提交烘焙的弹幕下标：同一时刻只排一次，命中缓存后直接返回 */
    private val baking = HashSet<Int>()

    /** 空闲降帧标记：无弹幕且近期没有到期弹幕时置位 */
    private var idleMode = false

    /** 上次处理帧的时间（纳秒） */
    private var lastStepNanos = 0L

    /** 上次步进的渲染时间（浮点毫秒），用于按帧间隔折算生成上限；< 0 表示重新计基准 */
    private var lastStepRenderTimeMs = -1.0

    private val frameCallback = object : Choreographer.FrameCallback {
        override fun doFrame(frameTimeNanos: Long) {
            if (!playing || !isPrepared) return
            // 空闲降帧：画面无弹幕且短期没有新弹幕时按 30fps 处理，减少无意义的重绘与排版；
            // 时间轴由宿主位置（或真实时钟）推进，跳过的帧不会造成内容错位
            if (idleMode && frameTimeNanos - lastStepNanos < IDLE_FRAME_INTERVAL_NANOS) {
                Choreographer.getInstance().postFrameCallback(this)
                return
            }
            lastStepNanos = frameTimeNanos
            advanceTime()
            step()
            val particleActive = config.particleEnabled &&
                particleType != DanmakuParticleEffect.OFF && currentTimeMs < particleEndMs &&
                isPrepared && width > 0 && height > 0
            val drawing = renderEnabled && (active.isNotEmpty() || particleActive)
            idleMode = !drawing && nextSpawnGapMs() > IDLE_ENTER_WINDOW_MS
            if (drawing) invalidate()
            Choreographer.getInstance().postFrameCallback(this)
        }
    }

    //region 生命周期
    /** 装载弹幕数据（主线程）：覆盖旧数据并重置时间轴，准备工作完成后回调 [onPrepared] */
    fun prepare(list: List<DanmakuItem>) {
        items = buildTrains(spreadSameTime(list))
        hotTexts = collectHotTexts(items)
        trainAnchors.clear()
        pending.clear()
        cursor = 0
        baking.clear()
        active.clear()
        mergeMap.clear()
        currentTimeMs = 0L
        renderTimeMs = 0.0
        lastStepRenderTimeMs = -1.0
        clearParticleEffect()
        renderer.configure(width, height, config)
        rebuildTracks()
        isPrepared = true
        onPrepared?.invoke()
        invalidate()
    }

    /**
     * 同一时间戳聚集的弹幕按顺序微偏移。
     *
     * 弹幕源的 time 常是整秒精度，同一秒内的几十条弹幕时间戳完全相同，
     * 会同一帧涌入、并排成整齐的列，内容也集中在同一个瞬间。
     * 按序号分摊到 [SAME_TIME_SPREAD_MS] 窗口内，既保持原有时间线，又让它们自然错开。
     */
    private fun spreadSameTime(list: List<DanmakuItem>): List<DanmakuItem> {
        val sorted = list.sortedBy { it.timeMs }
        if (sorted.size < 2) return sorted
        val result = ArrayList<DanmakuItem>(sorted.size)
        var index = 0
        while (index < sorted.size) {
            var end = index + 1
            while (end < sorted.size && sorted[end].timeMs == sorted[index].timeMs) end++
            val normalCount = (index until end).count { !isFixedTimeItem(sorted[it]) }
            if (normalCount == 0) {
                for (i in index until end) result.add(sorted[i])
            } else {
                val step = (SAME_TIME_SPREAD_MS / normalCount).coerceAtLeast(SAME_TIME_MIN_STEP_MS)
                var slot = 0
                for (i in index until end) {
                    val base = sorted[i]
                    // 高级/组合 BAS 必须保持原始时间戳，否则同一组子弹幕会被错开
                    if (isFixedTimeItem(base)) {
                        result.add(base)
                        continue
                    }
                    val offset = slot * step
                    slot++
                    result.add(
                        if (offset == 0L) {
                            base
                        } else {
                            DanmakuItem(
                                timeMs = base.timeMs + offset,
                                type = base.type,
                                text = base.text,
                                textSize = base.textSize,
                                color = base.color,
                                segments = base.segments,
                                motion = base.motion,
                                gif = base.gif,
                                effect = base.effect,
                                sourceMergeCount = base.sourceMergeCount
                            )
                        }
                    )
                }
            }
            index = end
        }
        return result
    }

    /** 高级 / 组合 BAS：时间轴上的位置由轨迹自身定义，不参与同秒平摊 */
    private fun isFixedTimeItem(item: DanmakuItem): Boolean =
        item.type == DanmakuType.SPECIAL || item.motion != null

    /**
     * 跑火车分组：把同一时刻附近的一小批短弹幕归为一列"火车"。
     *
     * 组内成员共享组首时间戳，入场时首尾相接排在同一条轨道上，
     * 视觉上是一列长龙穿过画面，而不是同一瞬间各自从右边缘涌入。
     * 只收短文本并限制累计长度：整列过长会长时间横跨画面，遮挡内容。
     */
    private fun buildTrains(list: List<DanmakuItem>): List<DanmakuItem> {
        val result = ArrayList<DanmakuItem>(list.size)
        var index = 0
        var nextTrainId = 1
        var lastTrainTimeMs = Long.MIN_VALUE / 2
        while (index < list.size) {
            val head = list[index]
            // 冷却窗口内不再发车：密集段落里连续成列会让屏幕上同时跑好几条长龙
            if (!isTrainCandidate(head) || head.timeMs - lastTrainTimeMs < TRAIN_COOLDOWN_MS) {
                result.add(head)
                index++
                continue
            }
            var end = index + 1
            var chars = head.text.length
            while (end < list.size && end - index < TRAIN_MAX_LENGTH) {
                val next = list[end]
                if (!isTrainCandidate(next) || next.type != head.type) break
                if (next.timeMs - list[end - 1].timeMs > TRAIN_GAP_MS) break
                val sum = chars + next.text.length
                if (sum > TRAIN_MAX_CHARS) break
                chars = sum
                end++
            }
            if (end - index < TRAIN_MIN_LENGTH) {
                for (i in index until end) result.add(list[i])
                index = end
                continue
            }
            val trainId = nextTrainId++
            lastTrainTimeMs = head.timeMs
            for (i in index until end) {
                val base = list[i]
                result.add(
                    DanmakuItem(
                        timeMs = head.timeMs,
                        type = base.type,
                        text = base.text,
                        textSize = base.textSize,
                        color = base.color,
                        segments = base.segments,
                        motion = base.motion,
                        trainId = trainId,
                        gif = base.gif,
                        effect = base.effect,
                        sourceMergeCount = base.sourceMergeCount
                    )
                )
            }
            index = end
        }
        return result
    }

    /** 列车候选：仅正向滚动的纯文本短弹幕，逆向/图文/固定弹幕拼接方向不一致 */
    private fun isTrainCandidate(item: DanmakuItem): Boolean =
        item.type == DanmakuType.SCROLL_RL &&
            item.segments == null &&
            item.text.length in TRAIN_MIN_TEXT_LENGTH..TRAIN_MAX_TEXT_LENGTH

    /**
     * 统计全片高频文本。
     *
     * 数据源普遍没有点赞数，同一文本在整集被大量重复是最接近的可用热度信号：
     * 达到阈值的文本即使同屏未合并也使用精华样式；图文弹幕与高级弹幕不参与统计。
     */
    private fun collectHotTexts(list: List<DanmakuItem>): Set<String> {
        if (list.isEmpty()) return emptySet()
        val counts = HashMap<String, Int>()
        for (item in list) {
            if (item.segments != null || item.type == DanmakuType.SPECIAL) continue
            val text = item.text
            if (text.length < HOT_MIN_TEXT_LENGTH) continue
            // 源合并条目按自带数量加权计数
            counts[text] = (counts[text] ?: 0) + item.sourceMergeCount.coerceAtLeast(1)
        }
        if (counts.isEmpty()) return emptySet()
        val result = HashSet<String>()
        for ((text, count) in counts) {
            if (count >= HOT_MIN_COUNT) result.add(text)
        }
        return result
    }

    private fun isHot(item: DanmakuItem): Boolean =
        hotTexts.isNotEmpty() && item.segments == null && item.text in hotTexts

    /** 从指定位置开始渲染（加载完成/换源：必须重建时间轴） */
    fun start(position: Long) {
        if (Looper.myLooper() == Looper.getMainLooper()) {
            rebuildTimeline(position)
            playing = true
            scheduleFrame()
        } else {
            post { start(position) }
        }
    }

    fun resume() {
        if (playing) return
        playing = true
        lastUptimeMs = SystemClock.uptimeMillis()
        lastStepRenderTimeMs = -1.0
        scheduleFrame()
    }

    fun pause() {
        playing = false
        stopFrame()
        invalidate()
    }

    /**
     * 主动跳转（拖动进度条/换集）：重建时间轴并重新定位游标。
     * 只有用户真正改变播放位置时才调用，跳过的区间不再补放。
     */
    fun seekTo(position: Long) {
        onMainThread {
            rebuildTimeline(position)
            invalidate()
        }
    }

    /**
     * 仅校准时间基准（恢复播放/设置应用/时钟同步）：保留同屏弹幕，
     * 弹幕位置由时间差自然推算，不会重新入场。
     * 位置偏差较大时同步重定位游标，避免把跳过的区间当成"迟到弹幕"逐条消费。
     */
    fun syncClock(position: Long) {
        onMainThread {
            val drift = position - currentTimeMs
            currentTimeMs = position
            renderTimeMs = position.toDouble()
            if (drift > CLOCK_SNAP_THRESHOLD_MS || drift < -CLOCK_SNAP_THRESHOLD_MS) {
                // 偏差过大：同屏弹幕必须随新时间轴一起平移，否则位置会突然跳到别处
                // （表现为已入屏弹幕瞬间消失或压到后面入场的弹幕上）
                shiftActive(drift)
                seekCursor(position)
                resetTrackOccupancy()
            }
            lastUptimeMs = SystemClock.uptimeMillis()
            invalidate()
        }
    }

    /**
     * 重建时间轴：清空同屏弹幕，游标重新定位到该位置之后。
     *
     * 轨道占用必须一并清零：占用时间戳属于旧时间轴，跳转后它们会落在未来或过去，
     * 导致所有轨道长期被判为占用、新弹幕全部无法入场（表现为弹幕消失）。
     */
    private fun rebuildTimeline(position: Long) {
        currentTimeMs = position
        renderTimeMs = position.toDouble()
        active.clear()
        mergeMap.clear()
        trainAnchors.clear()
        pending.clear()
        clearParticleEffect()
        seekCursor(position)
        resetTrackOccupancy()
        lastUptimeMs = SystemClock.uptimeMillis()
    }

    /**
     * 重建轨道占用记录。
     *
     * 时间轴跳变后旧的占用时刻已失效，但同屏弹幕仍在画面上：
     * 必须按它们当前位置重新登记占用，否则新弹幕会挤进仍有弹幕的轨道造成压字
     * （卡顿恢复、全屏切换后最容易出现）。
     */
    private fun resetTrackOccupancy() {
        scrollPool.clearOccupancy()
        topPool.clearOccupancy()
        bottomPool.clearOccupancy()
        fixedStackFreeAt.fill(0L)
        val now = currentTimeMs
        // 已结束的弹幕先退场，避免它们继续虚占轨道
        expireActive(now)
        if (active.isEmpty()) return
        val speed = scrollSpeedPxPerMs()
        for (danmaku in active) {
            if (!inPool(danmaku)) continue
            when {
                // 高级弹幕绝对定位、不占轨道
                danmaku.isSpecial -> Unit
                danmaku.isScroll -> {
                    // 尾部入屏后该行才可再入：与入场时的占用规则保持一致
                    val tailIn = danmaku.startTime + (danmaku.rendered.width / speed).toLong()
                    poolOf(danmaku.zone).occupy(danmaku.track, maxOf(now, tailIn) + LINE_GAP_MIN_MS)
                }

                else -> occupyFixed(danmaku)
            }
        }
    }

    fun show() {
        renderEnabled = true
        invalidate()
    }

    /**
     * 关闭渲染，但保留时间轴与同屏弹幕。
     *
     * 弹幕开关只控制显隐：隐藏期间 [step] 照常推进（轨道分配与过期清理不中断），
     * 重新显示时仍在有效期内的弹幕会出现在它当前应在的位置继续滚动，
     * 不会清屏后重新入场。
     */
    fun hide() {
        renderEnabled = false
        invalidate()
    }

    /**
     * 停止渲染并释放位图缓存。
     * 弹幕数据与时间轴保留：播放结束被宿主释放后，重播仍可从同一批数据继续渲染，
     * 无需重新拉取与解析。
     */
    fun release() {
        playing = false
        stopFrame()
        baking.clear()
        active.clear()
        mergeMap.clear()
        trainAnchors.clear()
        pending.clear()
        clearParticleEffect()
        renderer.clear()
        invalidate()
    }
    //endregion

    //region 状态查询
    fun isPaused(): Boolean = !playing

    fun getCurrentTime(): Long = currentTimeMs

    /** 已装载的弹幕条数：宿主用于判断"源有弹幕字段但解析结果为空" */
    val itemCount: Int get() = items.size
    //endregion

    //region 时间轴
    private fun advanceTime() {
        val external = clockProvider?.invoke() ?: 0.0
        val uptime = SystemClock.uptimeMillis()
        if (external > 0.0) {
            val drift = external - renderTimeMs
            if (drift > CLOCK_SNAP_THRESHOLD_MS || drift < -CLOCK_SNAP_THRESHOLD_MS) {
                // 宿主位置大幅变化（seek 未显式通知）：直接同步并平移同屏弹幕，
                // 避免时间轴长时间追赶造成弹幕空白或突然集中入场
                currentTimeMs = external.toLong()
                shiftActive(drift.toLong())
                seekCursor(currentTimeMs)
                resetTrackOccupancy()
            } else if (drift != 0.0) {
                // 外部值是按播放位置连续推算的，直接跟随即可。
                // 做比例收敛会让时间轴恒定滞后于画面，弹幕内容看起来对不上当前时间线
                currentTimeMs = external.toLong()
            }
            renderTimeMs = external
            lastUptimeMs = uptime
            return
        }
        val delta = (uptime - lastUptimeMs).coerceIn(0L, MAX_FRAME_DELTA_MS)
        lastUptimeMs = uptime
        currentTimeMs += delta
        renderTimeMs = currentTimeMs.toDouble()
    }

    /** 平移同屏弹幕的时间戳：时间轴同步后它们的相对位置保持不变，不会突然消失 */
    private fun shiftActive(delta: Long) {
        for (danmaku in active) {
            danmaku.startTime += delta
            danmaku.endTimeMs += delta
        }
    }

    /**
     * 取出到期弹幕并分配轨道。
     *
     * 轨道满的弹幕先进待入场队列：短时间内腾出的空位立刻补上，
     * 排队超时才丢弃，避免密集段落整批消失。
     */
    private fun step() {
        // 尚未布局时没有可用几何参数，不消费时间轴，等待布局完成
        if (width <= 0 || height <= 0) return
        val now = currentTimeMs
        resyncCursor(now)
        var spawned = 0
        val deltaMs = if (lastStepRenderTimeMs < 0.0) {
            FRAME_REFERENCE_MS
        } else {
            (renderTimeMs - lastStepRenderTimeMs).coerceIn(0.0, MAX_FRAME_DELTA_MS.toDouble())
        }
        lastStepRenderTimeMs = renderTimeMs
        val spawnLimit = spawnLimitForDelta(deltaMs)
        // 排队项优先补位：它们比新到期的弹幕更早，空出的轨道应先还给他们
        while (pending.isNotEmpty() && spawned < spawnLimit) {
            val item = pending.first()
            if (now - item.timeMs > PENDING_MAX_WAIT_MS) {
                pending.removeFirst()
                continue
            }
            if (!spawn(item, now)) break
            pending.removeFirst()
            spawned++
        }
        while (cursor < items.size && items[cursor].timeMs <= now && spawned < spawnLimit) {
            val item = items[cursor]
            cursor++
            // 逾期弹幕不再补放：保证每条弹幕都出现在它该出现的位置附近
            if (now - item.timeMs > SPAWN_LAG_TOLERANCE_MS) continue
            if (active.size >= MAX_ACTIVE) continue
            if (spawn(item, now)) {
                spawned++
            } else if (pending.size < PENDING_MAX_SIZE) {
                // 轨道已满：排队等空位，而不是直接丢掉
                pending.addLast(item)
            }
        }
        expireActive(now)
        prefetch()
    }

    /**
     * 预烘焙即将入场的弹幕。
     *
     * 排版与测量放在后台线程，主线程入场时直接命中缓存只做贴图。
     * 未命中时入场逻辑仍会当场烘焙，因此预取滞后不会丢弹幕。
     */
    private fun prefetch() {
        if (items.isEmpty()) return
        val deadline = currentTimeMs + PREFETCH_WINDOW_MS
        var index = cursor
        var submitted = 0
        while (index < items.size && submitted < PREFETCH_MAX_ITEMS) {
            val item = items[index]
            if (item.timeMs > deadline) return
            // 精华标记必须在主线程判定：烘焙线程只接收结果，避免读到这里尚未稳定的集合
            val sourceCount = item.sourceMergeCount.coerceAtLeast(1)
            val highlight = isHot(item) || sourceCount >= MERGE_HIGHLIGHT_COUNT
            if (baking.add(index)) {
                bakeExecutor().execute { runCatching { renderer.obtain(item, sourceCount, highlight) } }
                submitted++
            }
            index++
        }
    }

    /** 烘焙线程池：按可用核心数分配，最多 [MAX_BAKE_THREADS] 路 */
    private fun bakeExecutor(): ExecutorService {
        bakeExecutor?.takeIf { !it.isShutdown }?.let { return it }
        val threads = (Runtime.getRuntime().availableProcessors() - 1)
            .coerceIn(1, MAX_BAKE_THREADS)
        return Executors.newFixedThreadPool(threads) { runnable ->
            Thread(runnable, "danmaku-bake").apply { isDaemon = true }
        }.also { bakeExecutor = it }
    }

    /** 距下一条弹幕入场的毫秒数：没有剩余弹幕时返回最大值（可长时间空闲） */
    private fun nextSpawnGapMs(): Long {
        if (cursor >= items.size) return Long.MAX_VALUE
        return items[cursor].timeMs - currentTimeMs
    }

    /**
     * 60fps 基准下每帧入场条数上限：随滚动行数增长。
     *
     * 行数多时每帧每行只能补一条，上限过低会让 15 行在密集段落里长时间排不满；
     * 行数少时保持低上限，避免同帧涌入过多排成弹幕墙。
     */
    private fun spawnLimitPerFrame(): Int =
        (trackLayout.scrollLines / 3).coerceIn(MIN_SPAWN_PER_FRAME, MAX_SPAWN_PER_FRAME)

    /** 按真实帧间隔折算单帧入场上限：低帧设备保持同等吞吐，掉帧最多补偿 [MAX_SPAWN_FRAME_SCALE] 倍 */
    private fun spawnLimitForDelta(deltaMs: Double): Int {
        val base = spawnLimitPerFrame()
        val scaled = Math.round(base * deltaMs / FRAME_REFERENCE_MS).toInt()
        return scaled.coerceIn(1, base * MAX_SPAWN_FRAME_SCALE)
    }

    /** 移除已结束的弹幕并同步清理合并表与列车锚点 */
    private fun expireActive(now: Long) {        if (active.isEmpty()) return
        val iterator = active.iterator()
        while (iterator.hasNext()) {
            val danmaku = iterator.next()
            if (now >= danmaku.endTimeMs) {
                iterator.remove()
                if (mergeMap[danmaku.mergeKey] === danmaku) {
                    mergeMap.remove(danmaku.mergeKey)
                }
                val trainId = danmaku.item.trainId
                if (trainId != 0 && trainAnchors[trainId] === danmaku) {
                    trainAnchors.remove(trainId)
                }
            }
        }
    }

    /**
     * 尝试让一条弹幕入场。
     *
     * @return 是否入场；轨道已满或无法渲染时返回 false
     */
    private fun spawn(item: DanmakuItem, now: Long): Boolean {
        // 列车成员不参与合并：合并会改变位图宽度，整列的前后间距随之错位
        if (item.trainId == 0 && item.segments == null && item.text.isNotEmpty() &&
            item.type != DanmakuType.SPECIAL
        ) {
            val mergeKey = ActiveDanmaku.keyOf(item)
            val existing = mergeMap[mergeKey]
            if (existing != null && now < existing.endTimeMs &&
                now - existing.startTime <= MERGE_WINDOW_MS
            ) {
                // 源合并条目按其自带数量累加
                existing.mergeCount += item.sourceMergeCount.coerceAtLeast(1)
                // 精华弹幕：整集高频文本保持精华；普通文本同屏合并达到 ×10 才升级精华
                val highlight = existing.highlight || existing.mergeCount >= MERGE_HIGHLIGHT_COUNT
                existing.highlight = highlight
                renderer.obtain(item, existing.mergeCount, highlight)?.let {
                    existing.rendered = it
                }
                return true
            }
        }
        val sourceCount = item.sourceMergeCount.coerceAtLeast(1)
        val highlight = isHot(item) || sourceCount >= MERGE_HIGHLIGHT_COUNT
        val rendered = renderer.obtain(item, sourceCount, highlight) ?: return false
        // 起始时刻加随机抖动：同一批入场的弹幕若都在右边缘同一位置出发，
        // 会因宽度相近而完全重合排成整齐的列，抖动让它们错开进入视口
        // 起始时刻不早于当前时间：迟到弹幕也从右边缘入场，保证同轨道间距不被时间差压缩
        // 高级 / 组合 BAS 必须保持同一时间轴基准，不加随机抖动，保证组合子弹幕同步落点
        var startTime = maxOf(item.timeMs, now) +
            if (item.type == DanmakuType.SPECIAL) 0L else (Math.random() * SPAWN_JITTER_MS).toLong()
        val duration: Long
        val zone: Int
        val track: Int
        when (item.type) {
            DanmakuType.TOP, DanmakuType.BOTTOM -> {
                duration = DanmakuConfig.FIXED_DURATION_MS
                val fixedZ = fixedZone(item.type)
                val baseTrack = poolOf(fixedZ).allocate(now)
                if (baseTrack >= 0) {
                    zone = fixedZ
                    track = baseTrack
                    // 固定弹幕整段占用所属分区的行，滚动弹幕不会挤入同一行
                    poolOf(zone).occupy(track, now + duration)
                    if (zone == ZONE_SCROLL) fixedStackFreeAt[track] = now + duration
                } else {
                    // 塔基行占满：抢占滚动行往上/往下继续叠，直到整屏都叠满
                    track = allocateStackTrack(item.type == DanmakuType.TOP, now + duration)
                    if (track < 0) return false
                    zone = ZONE_SCROLL
                }
            }

            DanmakuType.SPECIAL -> {
                val motion = item.motion ?: return false
                duration = motion.showDurationMs.coerceAtLeast(1L)
                zone = ZONE_SCROLL
                track = 0
            }

            else -> {
                zone = ZONE_SCROLL
                val speed = scrollSpeedPxPerMs()
                // 跑火车：同组后续成员紧贴前一条的尾部，起点由前一条推算，
                // 一帧内只入场前几条也不会断开，后面的会在下一帧接上同一行
                val anchor = if (item.trainId != 0) trainAnchors[item.trainId] else null
                if (anchor != null && anchor.endTimeMs > now && anchor.zone == ZONE_SCROLL &&
                    anchor.track in scrollPool.freeAt.indices
                ) {
                    track = anchor.track
                    startTime = anchor.startTime + (anchor.rendered.width / speed).toLong()
                } else {
                    track = scrollPool.allocate(now)
                    if (track < 0) return false
                }
                duration = ((width + rendered.width) / speed).toLong().coerceAtLeast(1L)
                // 尾部完全进入屏幕后才允许下一条进入；占用时刻按实际尾部入屏时间并附加固定间隔
                val tailIn = startTime + (rendered.width / speed).toLong()
                scrollPool.occupy(track, maxOf(now, tailIn) + nextLineGapMs())
            }
        }
        val danmaku = ActiveDanmaku(
            item = item,
            rendered = rendered,
            zone = zone,
            track = track,
            startTime = startTime,
            durationMs = duration,
            endTimeMs = startTime + duration,
            highlight = highlight,
            mergeCount = sourceCount
        )
        active.add(danmaku)
        if (item.trainId != 0) trainAnchors[item.trainId] = danmaku
        if (item.trainId == 0 && item.segments == null && item.text.isNotEmpty() &&
            item.type != DanmakuType.SPECIAL
        ) {
            mergeMap[danmaku.mergeKey] = danmaku
        }
        triggerParticleEffect(item.effect, now)
        return true
    }

    /**
     * 按弹幕关键词触发全屏特效：当前特效播放期间不重复触发，避免连续关键词弹幕导致常驻刷屏。
     */
    private fun triggerParticleEffect(effect: Int, now: Long) {
        if (!config.particleEnabled || effect == DanmakuParticleEffect.OFF) return
        if (now < particleEndMs) return
        particleType = effect
        particleStartMs = now
        particleEndMs = now + PARTICLE_EFFECT_DURATION_MS
    }

    private fun clearParticleEffect() {
        particleType = DanmakuParticleEffect.OFF
        particleStartMs = 0L
        particleEndMs = 0L
    }

    /** 固定弹幕所属分区：行数过少没有独立行池时并入滚动区，避免固定弹幕整批丢弃 */
    private fun fixedZone(type: Int): Int = when {
        type == DanmakuType.TOP && topPool.freeAt.isNotEmpty() -> ZONE_TOP
        type == DanmakuType.BOTTOM && bottomPool.freeAt.isNotEmpty() -> ZONE_BOTTOM
        else -> ZONE_SCROLL
    }

    /**
     * 迭塔式堆叠：固定弹幕的塔基行被占时，占用滚动行继续叠加。
     *
     * 顶部弹幕自上往下叠（从滚动区第 0 行起），底部弹幕自下往上叠（从最后一行起）。
     * 与播放器一致，固定弹幕可以直接抢占滚动行：已经进入该行的滚动弹幕照常滚完，
     * 但新的滚动弹幕不会再进这一行，直到这条固定弹幕到期。
     * 整屏行都被固定弹幕占满时返回 -1（该条丢弃）。
     */
    private fun allocateStackTrack(fromTop: Boolean, until: Long): Int {
        val count = fixedStackFreeAt.size
        for (i in 0 until count) {
            val track = if (fromTop) i else count - 1 - i
            if (currentTimeMs >= fixedStackFreeAt[track]) {
                fixedStackFreeAt[track] = until
                return track
            }
        }
        return -1
    }

    private fun poolOf(zone: Int): TrackPool = when (zone) {
        ZONE_TOP -> topPool
        ZONE_BOTTOM -> bottomPool
        else -> scrollPool
    }

    /** 登记固定弹幕的行占用：叠塔行同时记入滚动行占用表，避免两条固定弹幕叠进同一行 */
    private fun occupyFixed(danmaku: ActiveDanmaku) {
        poolOf(danmaku.zone).occupy(danmaku.track, danmaku.endTimeMs)
        if (danmaku.zone == ZONE_SCROLL && danmaku.track in fixedStackFreeAt.indices) {
            fixedStackFreeAt[danmaku.track] = maxOf(fixedStackFreeAt[danmaku.track], danmaku.endTimeMs)
        }
    }

    /** 轨道下标是否仍在所属分区内：行数减少后同屏弹幕可能越界 */
    private fun inPool(danmaku: ActiveDanmaku): Boolean =
        danmaku.isSpecial || danmaku.track in poolOf(danmaku.zone).freeAt.indices

    /**
     * 滚动速度（像素/毫秒）：按当前字号换算，倍率越大越慢。
     *
     * 用字号而非窗口宽度做基准：预览窗与全屏的字号一致，
     * 若速度随窗口宽度缩放，同一条弹幕在小窗里会慢成几倍（字符几乎不动）。
     */
    private fun scrollSpeedPxPerMs(): Float {
        val fontPx = renderer.fontPx().coerceAtLeast(1f)
        return fontPx * SPEED_PER_FONT_PX / config.durationFactor.coerceAtLeast(0.1f)
    }

    /**
     * 同轨道相邻弹幕的间隔：所有弹幕统一留白，随机化避免排成机械等距。
     * 精华/合并弹幕同样需要间距，否则相邻弹幕会首尾贴在一起。
     */
    private fun nextLineGapMs(): Long =
        LINE_GAP_MIN_MS + (Math.random() * (LINE_GAP_MAX_MS - LINE_GAP_MIN_MS)).toLong()

    /**
     * 按当前配置重排同屏弹幕（速度档位、字号、行数、播放窗口尺寸变化时调用）。
     *
     * 依当前进度换算新的起始时间与总时长，位置保持连续，全场只有一种滚动速度；
     * 预览窗与全屏切换时弹幕不会清空重来。
     */
    private fun reflowActive() {
        if (active.isEmpty() || width <= 0 || scrollPool.freeAt.isEmpty()) return
        // 行数减少后原有轨道越界的弹幕直接退场：塞进首行会让整行弹幕压成一堆
        val iterator = active.iterator()
        while (iterator.hasNext()) {
            val danmaku = iterator.next()
            if (!inPool(danmaku)) {
                iterator.remove()
                if (mergeMap[danmaku.mergeKey] === danmaku) {
                    mergeMap.remove(danmaku.mergeKey)
                }
                val trainId = danmaku.item.trainId
                if (trainId != 0 && trainAnchors[trainId] === danmaku) {
                    trainAnchors.remove(trainId)
                }
            }
        }
        val speed = scrollSpeedPxPerMs()
        val now = currentTimeMs
        scrollPool.clearOccupancy()
        topPool.clearOccupancy()
        bottomPool.clearOccupancy()
        fixedStackFreeAt.fill(0L)
        for (danmaku in active) {
            renderer.obtain(danmaku.item, danmaku.mergeCount, danmaku.highlight)?.let {
                danmaku.rendered = it
            }
            if (danmaku.isScroll) {
                // 不裁掉负进度：入场抖动使起始时刻可能在未来，裁掉会把弹幕强行拉回右边缘
                val progress = if (danmaku.durationMs > 0) {
                    (now - danmaku.startTime).toFloat() / danmaku.durationMs
                } else {
                    0f
                }
                danmaku.durationMs = ((width + danmaku.rendered.width) / speed).toLong().coerceAtLeast(1L)
                danmaku.startTime = now - (progress * danmaku.durationMs).toLong()
                danmaku.endTimeMs = danmaku.startTime + danmaku.durationMs
                val tailIn = danmaku.startTime + (danmaku.rendered.width / speed).toLong()
                poolOf(danmaku.zone).occupy(danmaku.track, maxOf(now, tailIn) + LINE_GAP_MIN_MS)
            } else if (!danmaku.isSpecial) {
                occupyFixed(danmaku)
            }
        }
    }

    /**
     * 游标自愈：宿主时钟偶发跳变时，游标可能落后或超前于时间轴。
     * 落后只会让弹幕延迟出现；超前的后果严重——中间整段弹幕被永久跳过，
     * 直到画面播到那个位置才恢复。超出容忍窗口即按当前时间重新定位。
     */
    private fun resyncCursor(now: Long) {
        if (items.isEmpty()) return
        // 滞后：游标当前指向的弹幕已逾期过久，时间轴回退了但游标没有跟随
        if (cursor < items.size && now - items[cursor].timeMs > RESYNC_GAP_MS) {
            seekCursor(now)
            return
        }
        // 超前：最后消费的弹幕时间明显晚于当前时间，说明时间轴曾前跳后又回退
        if (cursor > 0 && items[cursor - 1].timeMs > now + RESYNC_GAP_MS) {
            seekCursor(now)
        }
    }

    private fun seekCursor(position: Long) {
        lastStepRenderTimeMs = -1.0
        var low = 0
        var high = items.size
        while (low < high) {
            val mid = (low + high) ushr 1
            if (items[mid].timeMs < position) low = mid + 1 else high = mid
        }
        cursor = low
    }

    private fun scheduleFrame() {
        Choreographer.getInstance().removeFrameCallback(frameCallback)
        Choreographer.getInstance().postFrameCallback(frameCallback)
    }

    private fun stopFrame() {
        Choreographer.getInstance().removeFrameCallback(frameCallback)
    }
    //endregion

    //region 轨道
    /**
     * 重建轨道分区。
     *
     * 用户设置的是滚动区行数，顶部固定、底部固定各额外占 1 行，不计入设置值。
     * 三类弹幕各用独立行池：固定弹幕整段占行时滚动弹幕仍能照常入场，不会被整行挤掉。
     */
    private fun rebuildTracks(keepActive: Boolean = false) {
        trackLayout = computeTrackLayout()
        topPool.resize(trackLayout.topLines)
        scrollPool.resize(trackLayout.scrollLines)
        bottomPool.resize(trackLayout.bottomLines)
        fixedStackFreeAt = LongArray(trackLayout.scrollLines)
        if (!keepActive) {
            active.clear()
            mergeMap.clear()
        }
    }

    private fun computeTrackLayout(): TrackLayout {
        val wanted = config.maxLines.coerceIn(1, MAX_LINES)
        // 滚动行数太少时不拆固定区：固定弹幕并入滚动池，否则滚动区会被挤没
        val fixed = if (wanted >= FIXED_MIN_SCROLL_LINES) 1 else 0
        // 固定行额外占用，设置 15 行滚动就是 15 行；只有屏幕放不下时才压缩滚动区
        val scroll = wanted.coerceAtMost((maxLinesByHeight() - fixed * 2).coerceAtLeast(1))
        return TrackLayout(fixed, scroll, fixed)
    }

    /**
     * 屏幕实际可容纳的行数。
     *
     * 字号放大后行高随之增长，用户设置的 15 行在屏幕上未必放得下；
     * 超出部分如果强行保留，上下分区会互相压字，因此按可用高度收敛。
     */
    private fun maxLinesByHeight(): Int {
        if (height <= 0) return MAX_LINES
        val usable = height - 2 * verticalInset
        return (usable / lineHeight()).toInt().coerceIn(1, MAX_LINES)
    }

    private fun lineHeight(): Float = renderer.lineHeight().coerceAtLeast(1f)

    /** 弹幕与视频上下边缘的留白（像素），避免文字紧贴画面边界 */
    private val verticalInset: Float by lazy { VERTICAL_INSET_DP * resources.displayMetrics.density }

    private fun trackTop(track: Int): Float = verticalInset + track * lineHeight()

    private fun trackBottom(track: Int): Float = height - verticalInset - (track + 1) * lineHeight()

    /**
     * 轨道行顶部 y 坐标：位置由所属分区决定。
     * 顶部区从画面顶部往下排，滚动区接在顶部区之后，底部区自画面底部往上排。
     */
    private fun trackY(zone: Int, track: Int): Float = when (zone) {
        ZONE_TOP -> trackTop(track)
        ZONE_BOTTOM -> trackBottom(track)
        else -> trackTop(trackLayout.topLines + track)
    }
    //endregion

    //region 绘制
    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        renderer.configure(w, h, config)
        // 预览窗/全屏切换：只重排不清屏，弹幕位置与速度保持连续
        rebuildTracks(keepActive = true)
        reflowActive()
    }

    override fun onDraw(canvas: Canvas) {
        if (!renderEnabled || !isPrepared || width <= 0 || height <= 0) return
        val now = renderTimeMs
        val lineHeight = lineHeight()
        val alpha = (255 * config.alpha).toInt().coerceIn(0, 255)
        activeGifDrawCount = 0
        // 绘制顺序：滚动 → 固定（叠塔会压在被抢占的滚动行上） → 高级弹幕（最上层）
        for (danmaku in active) {
            if (danmaku.isSpecial || !danmaku.isScroll) continue
            drawTracked(canvas, danmaku, now, lineHeight, alpha)
        }
        for (danmaku in active) {
            if (danmaku.isSpecial || danmaku.isScroll) continue
            drawTracked(canvas, danmaku, now, lineHeight, alpha)
        }
        for (danmaku in active) {
            if (!danmaku.isSpecial) continue
            drawSpecial(canvas, danmaku, now)
        }
        val nowMs = now.toLong()
        if (config.particleEnabled && particleType != DanmakuParticleEffect.OFF && nowMs < particleEndMs) {
            particleRenderer.draw(
                canvas = canvas,
                width = width.toFloat(),
                height = height.toFloat(),
                timeMs = (nowMs - particleStartMs).coerceAtLeast(0L),
                density = if (deviceMotionAllowed) 1f else 0.5f,
                effect = particleType
            )
        }
    }

    /** 按轨道绘制的普通弹幕：滚动/顶部固定/底部固定 */
    @Suppress("DEPRECATION")
    private fun drawTracked(
        canvas: Canvas,
        danmaku: ActiveDanmaku,
        now: Double,
        lineHeight: Float,
        alpha: Int
    ) {
        val rendered = danmaku.rendered
        val y = trackY(danmaku.zone, danmaku.track) + (lineHeight - rendered.height) / 2f
        val elapsed = now - danmaku.startTime
        var drawAlpha = alpha
        var scale = 1f
        if (config.motionEnabled) {
            // 入场仅做透明度淡入，不改变尺寸，避免与相邻弹幕重叠
            if (elapsed >= 0.0 && elapsed < ENTER_ANIM_MS.toDouble()) {
                val eased = 1f - (1f - elapsed.toFloat() / ENTER_ANIM_MS).let { it * it }
                drawAlpha = (drawAlpha * eased).toInt()
            }
            if (danmaku.item.type == DanmakuType.TOP || danmaku.item.type == DanmakuType.BOTTOM) {
                // 固定弹幕退场前淡出
                val remain = danmaku.endTimeMs - now
                if (remain >= 0.0 && remain < EXIT_FADE_MS.toDouble()) {
                    drawAlpha = (drawAlpha * remain.toFloat() / EXIT_FADE_MS).toInt()
                }
            }
            if (danmaku.highlight || danmaku.mergeCount > 1) {
                // 精华/合并弹幕脉动：滚动与固定弹幕均生效，透明度呼吸 + 轻微缩放
                val phase = (elapsed.coerceAtLeast(0.0) % PULSE_PERIOD_MS.toDouble()).toFloat() /
                    PULSE_PERIOD_MS * (Math.PI * 2).toFloat()
                val wave = sin(phase)
                drawAlpha = (drawAlpha * (1f - BREATH_AMOUNT + BREATH_AMOUNT * (wave + 1f) / 2f)).toInt()
                scale *= 1f + PULSE_SCALE * wave
            }
        }
        drawAlpha = drawAlpha.coerceIn(0, 255)
        val gif = danmaku.item.gif
        val gifTime = if (gif != null) {
            (elapsed.coerceAtLeast(0.0) % gif.duration().coerceAtLeast(1).toDouble()).toInt()
        } else {
            0
        }
        if (danmaku.item.type == DanmakuType.TOP || danmaku.item.type == DanmakuType.BOTTOM) {
            drawBitmap(
                canvas, rendered, (width - rendered.width) / 2f, y,
                drawAlpha, 0f, scale, scale, gif, gifTime
            )
            return
        }
        // 起始时刻可能晚于当前时间（入场抖动），此时 progress 为负表示仍在屏幕右侧外
        val progress = ((now - danmaku.startTime) / danmaku.durationMs.toDouble())
            .coerceAtMost(1.0).toFloat()
        val travel = width + rendered.width
        val x = if (danmaku.item.type == DanmakuType.SCROLL_LR) {
            -rendered.width + travel * progress
        } else {
            width - travel * progress
        }
        drawBitmap(canvas, rendered, x, y, drawAlpha, 0f, scale, scale, gif, gifTime)
    }

    /**
     * 高级弹幕：按关键帧轨迹插值坐标与透明度。
     *
     * 高级弹幕是绝对定位，不占轨道、不受行数与滚动速度倍率影响，
     * 轨迹完全由关键帧的时间累计决定（可表达停留段）。
     * 绘制顺序排在所有轨道弹幕之后：它与普通弹幕允许重叠，且必须压在最上层。
     */
    @Suppress("DEPRECATION")
    private fun drawSpecial(canvas: Canvas, danmaku: ActiveDanmaku, now: Double) {
        val motion = danmaku.item.motion ?: return
        val elapsed = now - danmaku.startTime
        if (elapsed < 0.0) return
        var fromX = motion.startX
        var fromY = motion.startY
        var alpha = motion.startAlpha
        var x = fromX
        var y = fromY
        var passed = 0L
        for (frame in motion.keyframes) {
            val span = frame.durationMs
            if (span <= 0L) {
                fromX = frame.x
                fromY = frame.y
                alpha = frame.alpha
                x = fromX
                y = fromY
                continue
            }
            if (elapsed < (passed + span).toDouble()) {
                val t = ((elapsed - passed.toDouble()).toFloat() / span).coerceIn(0f, 1f)
                x = fromX + (frame.x - fromX) * t
                y = fromY + (frame.y - fromY) * t
                alpha += (frame.alpha - alpha) * t
                break
            }
            passed += span
            fromX = frame.x
            fromY = frame.y
            alpha = frame.alpha
            x = fromX
            y = fromY
        }
        val designW = motion.designWidth.takeIf { it > 0f } ?: DanmakuMetrics.DESIGN_WIDTH
        val designH = motion.designHeight.takeIf { it > 0f } ?: DanmakuMetrics.DESIGN_HEIGHT
        val scaleX = width / designW
        val scaleY = height / designH
        // rotateY 完整翻转：余弦为正时正向压缩，为负时进入背面并水平镜像（负缩放），过 90° 后不致消失
        val cosY = if (motion.rotateY == 0f) {
            1f
        } else {
            cos(Math.toRadians(motion.rotateY.toDouble())).toFloat()
        }
        val backface = cosY < 0f
        val squeeze = if (backface) {
            -(-cosY).coerceAtLeast(0.05f)
        } else {
            cosY.coerceAtLeast(0.05f)
        }
        val gif = danmaku.item.gif
        val gifTime = if (gif != null) {
            (elapsed.coerceAtLeast(0.0) % gif.duration().coerceAtLeast(1).toDouble()).toInt()
        } else {
            0
        }
        val drawAlpha = 255f * config.alpha * alpha.coerceIn(0f, 1f) * if (backface) BACKFACE_DIM else 1f
        drawBitmap(
            canvas,
            danmaku.rendered,
            x * scaleX,
            y * scaleY,
            drawAlpha.toInt().coerceIn(0, 255),
            motion.rotateZ,
            squeeze,
            1f,
            gif,
            gifTime
        )
    }

    /**
     * 绘制弹幕位图（或 GIF 动图）。缩放/旋转围绕位图中心，保证入场动效与翻转不偏离轨道位置。
     * GIF 仅在前 [MAX_ACTIVE_GIF] 个同屏动图内逐帧播放，超出回退静态首帧，避免每帧离屏层过多。
     */
    @Suppress("DEPRECATION")
    private fun drawBitmap(
        canvas: Canvas,
        rendered: DanmakuRenderer.Rendered,
        x: Float,
        y: Float,
        alpha: Int,
        rotateZ: Float,
        scaleX: Float,
        scaleY: Float,
        gif: Movie?,
        gifTimeMs: Int
    ) {
        drawPaint.alpha = alpha
        // 整像素落位：亚像素位图会被双线性重采样，高帧率下文字与描边发糊
        val px = Math.round(x).toFloat()
        val py = Math.round(y).toFloat()
        val activeGif = if (config.motionEnabled && gif != null && gif.duration() > 0 &&
            activeGifDrawCount < MAX_ACTIVE_GIF
        ) {
            gif
        } else {
            null
        }
        if (rotateZ == 0f && scaleX == 1f && scaleY == 1f && activeGif == null) {
            canvas.drawBitmap(rendered.bitmap, px, py, drawPaint)
            return
        }
        canvas.save()
        canvas.translate(px + rendered.width / 2f, py + rendered.height / 2f)
        if (rotateZ != 0f) canvas.rotate(rotateZ)
        if (scaleX != 1f || scaleY != 1f) canvas.scale(scaleX, scaleY)
        canvas.translate(-rendered.width / 2f, -rendered.height / 2f)
        if (activeGif != null) {
            activeGifDrawCount++
            activeGif.setTime(gifTimeMs)
            // Movie.draw 无 Paint 参数版本不支持透明度，用离屏层统一应用 alpha
            val layer = canvas.saveLayerAlpha(
                0f, 0f, rendered.width.toFloat(), rendered.height.toFloat(), alpha
            )
            val mw = activeGif.width()
            val mh = activeGif.height()
            if (mw > 0 && mh > 0) {
                canvas.scale(rendered.width.toFloat() / mw, rendered.height.toFloat() / mh)
            }
            activeGif.draw(canvas, 0f, 0f)
            canvas.restoreToCount(layer)
        } else {
            canvas.drawBitmap(rendered.bitmap, 0f, 0f, drawPaint)
        }
        canvas.restore()
    }
    //endregion

    override fun onDetachedFromWindow() {
        super.onDetachedFromWindow()
        stopFrame()
        // 视图销毁时回收烘焙线程，重新挂载时按需重建
        bakeExecutor?.shutdownNow()
        bakeExecutor = null
        baking.clear()
        idleMode = false
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        if (playing) scheduleFrame()
    }

    private fun onMainThread(action: () -> Unit) {
        if (Looper.myLooper() == Looper.getMainLooper()) {
            action()
        } else {
            post(action)
        }
    }

    /** 同屏活动弹幕 */
    private class ActiveDanmaku(
        val item: DanmakuItem,
        var rendered: DanmakuRenderer.Rendered,
        /** 所属分区：[ZONE_TOP] / [ZONE_SCROLL] / [ZONE_BOTTOM] */
        val zone: Int,
        var track: Int,
        var startTime: Long,
        var durationMs: Long,
        var endTimeMs: Long,
        /** 是否为精华弹幕：整集高频文本或同屏合并达到 ×10，使用专属高亮样式 */
        var highlight: Boolean = false,
        var mergeCount: Int = 1
    ) {
        /** 合并键：文本相同但颜色/字号不同时不能合并，否则角标会复用错误外观的位图 */
        val mergeKey: String = keyOf(item)

        /** 是否为水平滚动弹幕（固定与高级弹幕不受速度档位影响） */
        val isScroll: Boolean
            get() = item.type != DanmakuType.TOP &&
                item.type != DanmakuType.BOTTOM &&
                item.type != DanmakuType.SPECIAL

        val isSpecial: Boolean get() = item.type == DanmakuType.SPECIAL

        companion object {
            fun keyOf(item: DanmakuItem): String =
                "${item.color}|${item.textSize.toInt()}|${item.text}"
        }
    }

    /**
     * 一组独立轨道。
     *
     * 三类弹幕各用自己的行池：固定弹幕整段占行、滚动弹幕按尾部入屏释放，
     * 混在一个池里会互相抢占，表现为固定弹幕出现时整段滚动弹幕被挤掉。
     */
    private class TrackPool {
        var freeAt = LongArray(0)
            private set

        /** 下次轨道扫描起点：轮转分配，避免密集时总是从第 0 行开始排成整齐的列 */
        private var hint = 0

        fun resize(size: Int) {
            freeAt = LongArray(size)
            hint = 0
        }

        fun clearOccupancy() {
            freeAt.fill(0L)
            hint = 0
        }

        fun occupy(track: Int, until: Long) {
            if (track in freeAt.indices) freeAt[track] = maxOf(freeAt[track], until)
        }

        /** 取一条可用轨道：无可用轨道返回 -1（该条弹幕本帧丢弃） */
        fun allocate(now: Long): Int {
            val count = freeAt.size
            if (count == 0) return -1
            val start = hint % count
            for (offset in 0 until count) {
                val index = (start + offset) % count
                if (now >= freeAt[index]) {
                    hint = index + 1
                    return index
                }
            }
            return -1
        }
    }

    /** 轨道分区：顶部固定行数、滚动行数、底部固定行数 */
    private class TrackLayout(
        val topLines: Int,
        val scrollLines: Int,
        val bottomLines: Int
    )

    private companion object {
        /** rotateY 翻到背面时的亮度衰减，模拟背面受光较弱 */
        const val BACKFACE_DIM = 0.78f

        /** 行数上限：防止异常配置把屏幕切得无法阅读 */
        const val MAX_LINES = 20

        /** 轨道分区标识 */
        const val ZONE_TOP = 0
        const val ZONE_SCROLL = 1
        const val ZONE_BOTTOM = 2

        /**
         * 启用顶部/底部独立行池所需的最少滚动行数：
         * 更少时固定弹幕并入滚动池，避免固定行把滚动区挤没
         */
        const val FIXED_MIN_SCROLL_LINES = 3

        /**
         * 每像素字号的滚动速度（像素/毫秒）：倍率 1.5 时约等于 1920 宽屏 10.5 秒穿屏，
         * 与主流播放器默认观感一致；按字号换算使字符移动速度与窗口尺寸无关。
         */
        const val SPEED_PER_FONT_PX = 0.0122f

        /** 同屏弹幕上限：极端密集时的安全阀，正常行数下不会触发 */
        const val MAX_ACTIVE = 120

        /**
         * 单帧入场条数上下限：同一帧入场过多会排成整齐的弹幕墙，
         * 过少则高行数下密集段落补不满轨道
         */
        const val MIN_SPAWN_PER_FRAME = 3
        const val MAX_SPAWN_PER_FRAME = 6

        /**
         * 逾期容忍：超过该时长仍未入场的弹幕不再补放。
         * 取 600ms 而非更小的值：卡顿或时间轴同步后，同一批弹幕会整体略晚于当前时刻，
         * 容忍过小会把整批全部丢弃，视觉上出现一段空白。
         */
        const val SPAWN_LAG_TOLERANCE_MS = 600L

        /** 入场时刻随机抖动上限：同批弹幕错开进入视口，同时避免额外延迟累积 */
        const val SPAWN_JITTER_MS = 180L

        /** 游标与时间轴脱节的容忍窗口：超过即重新定位，避免整段弹幕被跳过 */
        const val RESYNC_GAP_MS = 3000L

        /** 相同时间戳弹幕的分摊窗口与最小步长：避免整秒精度的弹幕成批同时出场 */
        const val SAME_TIME_SPREAD_MS = 700L
        const val SAME_TIME_MIN_STEP_MS = 20L

        /** 预烘焙窗口与单次提交上限：提前排版即将入场的弹幕，避免入场帧卡顿 */
        const val PREFETCH_WINDOW_MS = 1500L
        const val PREFETCH_MAX_ITEMS = 40

        /** 烘焙线程上限：烘焙是短任务，线程过多反而增加缓存竞争 */
        const val MAX_BAKE_THREADS = 3

        /** 空闲降帧：距下一条入场超过该窗口时按 30fps 处理 */
        const val IDLE_ENTER_WINDOW_MS = 1200L
        const val IDLE_FRAME_INTERVAL_NANOS = 33_000_000L

        /** 同内容合并的有效窗口：超出窗口的相同文本重新入场，避免内容堆在错误的时间点 */
        const val MERGE_WINDOW_MS = 3000L

        /** 精华弹幕阈值：同屏合并数量达到该值（显示 ×10 起）才切换专属红金高亮样式 */
        const val MERGE_HIGHLIGHT_COUNT = 10

        /** 全片高频精华阈值：同一文本整集出现次数达到该值即视为精华，文本过短不计 */
        const val HOT_MIN_COUNT = 20
        const val HOT_MIN_TEXT_LENGTH = 2

        /**
         * 待入场队列的等待上限与长度上限。
         * 三秒内的延迟在观感上仍算"当前聊的内容"，再久就会明显滞后于画面。
         */
        const val PENDING_MAX_WAIT_MS = 3000L
        const val PENDING_MAX_SIZE = 40

        /** 单帧最大时间推进：应用挂起/掉帧后避免时间轴跳跃 */
        const val MAX_FRAME_DELTA_MS = 500L

        /** 生成限速基准帧间隔（毫秒，60fps），按真实帧间隔折算以解耦刷新率 */
        const val FRAME_REFERENCE_MS = 16.6667

        /** 掉帧时单帧生成数量最大补偿倍数 */
        const val MAX_SPAWN_FRAME_SCALE = 4

        /** 偏差超过该值时直接同步时间轴（平移同屏弹幕），不再逐帧追赶 */
        const val CLOCK_SNAP_THRESHOLD_MS = 1000L

        /** 同轨道相邻弹幕的随机间隔范围（毫秒）：需容纳精华脉动放大与合并角标宽度 */
        const val LINE_GAP_MIN_MS = 200L
        const val LINE_GAP_MAX_MS = 420L

        /** 跑火车：单列至少 3 条、最多 8 条，相邻间隔 700ms，两次发车冷却 800ms */
        const val TRAIN_MIN_LENGTH = 3
        const val TRAIN_MAX_LENGTH = 8
        const val TRAIN_MIN_TEXT_LENGTH = 1
        const val TRAIN_MAX_TEXT_LENGTH = 14
        const val TRAIN_MAX_CHARS = 36
        const val TRAIN_GAP_MS = 700L
        const val TRAIN_COOLDOWN_MS = 800L

        /** 弹幕与画面上下边缘的留白（dp） */
        const val VERTICAL_INSET_DP = 6f

        /** 入场淡入时长（只改透明度，不改尺寸） */
        const val ENTER_ANIM_MS = 220L

        /** 固定弹幕退场淡出时长 */
        const val EXIT_FADE_MS = 260L

        /** 精华/合并弹幕脉动周期、透明度呼吸幅度与缩放幅度 */
        const val PULSE_PERIOD_MS = 700L
        const val BREATH_AMOUNT = 0.12f
        const val PULSE_SCALE = 0.025f

        /** 同屏 GIF 动图上限：超出回退静态首帧 */
        const val MAX_ACTIVE_GIF = 8

        /** 单次全屏特效持续时间（毫秒），期间不重复触发 */
        const val PARTICLE_EFFECT_DURATION_MS = 6000L
    }
}
