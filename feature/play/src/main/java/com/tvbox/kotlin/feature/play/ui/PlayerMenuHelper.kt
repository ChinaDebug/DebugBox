package com.tvbox.kotlin.feature.play.ui

import android.app.Activity
import android.content.Context
import android.content.pm.ActivityInfo
import android.widget.Toast
import com.tvbox.kotlin.core.ui.toast.PolarisToast
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.MimeTypes
import androidx.media3.common.Player
import androidx.media3.common.TrackGroup
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.common.text.CueGroup
import androidx.media3.exoplayer.ExoPlayer
import com.tvbox.kotlin.core.common.util.RotationSupport
import com.tvbox.kotlin.core.player.MyVideoView
import com.tvbox.kotlin.core.player.TrackInfoBean
import com.tvbox.kotlin.core.player.subtitle.model.Subtitle
import com.tvbox.kotlin.core.player.subtitle.widget.SimpleSubtitleView
import com.tvbox.kotlin.core.ui.R as CoreUiR
import com.tvbox.kotlin.core.ui.dialog.SelectDialog

/**
 * 播放器控制栏功能统一入口，供 [PlayActivity] 与详情页预览 [PlayFragment] 复用。
 */
object PlayerMenuHelper {

    /** 从偏好读取屏显配置并应用到控制器右上角容器 */
    fun applyScreenDisplay(context: Context, controller: PlayerVodControlView) {
        ScreenDisplaySettings.apply(context, controller)
    }

    /** 横竖屏切换 */
    fun switchOrientation(activity: Activity, controller: PlayerVodControlView) {
        // 以窗口真实像素方向为准：配置宽高可能受密度折算影响，
        // 按配置判断会误判当前方向，表现为“旋转后仍停留在横屏”
        val decor = activity.window?.decorView
        val cfg = activity.resources.configuration
        val currentlyPortrait = if (decor != null && decor.width > 0 && decor.height > 0) {
            decor.width < decor.height
        } else {
            cfg.screenWidthDp > 0 && cfg.screenHeightDp > 0 &&
                cfg.screenWidthDp < cfg.screenHeightDp
        }
        val toPortrait = !currentlyPortrait
        // 电视/固定横屏设备无法真正竖屏，强行请求会得到"横向画面里的竖屏布局"，直接忽略
        if (toPortrait && !RotationSupport.isRotatable(activity)) {
            PolarisToast.makeText(activity, CoreUiR.string.player_orientation_unsupported, Toast.LENGTH_SHORT).show()
            return
        }
        if (toPortrait) {
            // 仍被误判为可旋转的设备：请求后校验实际方向，未旋转则回退横屏并同步图标
            RotationSupport.requestPortraitOrFallback(activity) {
                controller.updateOrientationIcon(false)
                controller.updateBottomButtonsForOrientation(false)
            }
        } else {
            activity.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
        }
        controller.updateOrientationIcon(toPortrait)
        // 切换方向后同步刷新底部按钮显隐（竖屏隐藏播放控制/片头片尾等）
        controller.updateBottomButtonsForOrientation(toPortrait)
    }

    // ------------------------------------------------------------------
    // 音轨选择
    // ------------------------------------------------------------------

    /**
     * 显示音轨选择对话框（Exo 内核）：MappedTrackInfo 列出音频轨道，
     * 渲染器级 SelectionOverride 切换；[playKey] 非空时切换音轨会持久化记忆。
     */
    fun showAudioTrackDialog(context: Context, videoView: MyVideoView, playKey: String? = null) {
        if (getExoPlayer(videoView) == null) return
        val trackInfo = buildExoAudioTracks(videoView)
        if (trackInfo.isEmpty()) {
            PolarisToast.makeText(context, context.getString(CoreUiR.string.vod_no_audio), Toast.LENGTH_SHORT).show()
            return
        }
        val selectedIdx = trackInfo.indexOfFirst { it.selected }.takeIf { it >= 0 } ?: 0
        SelectDialog(
            context,
            context.getString(CoreUiR.string.vod_audio),
            trackInfo,
            { bean ->
                val lang = bean.language.ifBlank { null }
                val detail = bean.name.ifBlank { null }
                // 展示顺序：语言 / 声道 / 编码
                listOfNotNull(lang, detail).joinToString(" / ")
                    .ifEmpty { context.getString(CoreUiR.string.vod_audio) }
            },
            select = selectedIdx,
            autoWidth = true,
            centerText = true
        ) { bean, _ ->
            switchExoAudioTrack(videoView, bean, playKey)
        }.show()
    }

    /** 当前直控内核（未创建时返回 null） */
    fun getExoPlayer(videoView: MyVideoView): ExoPlayer? = videoView.exoPlayer

    // ------------------------------------------------------------------
    // 视轨选择
    // ------------------------------------------------------------------

    /**
     * 显示视轨选择对话框（Exo 内核）：MappedTrackInfo 列出视频轨道，
     * 渲染器级 SelectionOverride 切换。
     */
    fun showVideoTrackDialog(context: Context, videoView: MyVideoView) {
        if (getExoPlayer(videoView) == null) return
        val trackInfo = buildExoVideoTracks(videoView)
        if (trackInfo.isEmpty()) {
            PolarisToast.makeText(context, context.getString(CoreUiR.string.vod_no_video), Toast.LENGTH_SHORT).show()
            return
        }
        val selectedIdx = trackInfo.indexOfFirst { it.selected }.takeIf { it >= 0 } ?: 0
        SelectDialog(
            context,
            context.getString(CoreUiR.string.vod_video),
            trackInfo,
            { bean -> bean.name.ifEmpty { context.getString(CoreUiR.string.vod_video) } },
            select = selectedIdx,
            autoWidth = true,
            centerText = true
        ) { bean, _ ->
            switchExoVideoTrack(videoView, bean)
        }.show()
    }

    /**
     * 读取 Exo 内核视频轨道：同分辨率多个 TrackGroup 合并为单个视轨，
     * 避免杜比双层 MKV（BL+EL 或 DV 主轨+HDR10 回退轨）被误判为多视轨而意外显示切换图标。
     */
    fun buildExoVideoTracks(videoView: MyVideoView): List<TrackInfoBean> {
        val result = mutableListOf<TrackInfoBean>()
        try {
            val mp = getExoPlayer(videoView) ?: return result
            val mapped = videoView.trackSelector?.currentMappedTrackInfo ?: return result
            // 当前选中视频轨道：按 TrackGroup 引用匹配 currentTracks，标记默认选中项
            val selectedGroups = mutableSetOf<TrackGroup>()
            try {
                for (group in mp.currentTracks.groups) {
                    if (!group.isSelected) continue
                    for (i in 0 until group.length) {
                        if (!group.isTrackSelected(i)) continue
                        val format = group.getTrackFormat(i)
                        if (MimeTypes.isVideo(format.sampleMimeType)) {
                            selectedGroups.add(group.mediaTrackGroup)
                        }
                    }
                }
            } catch (_: Throwable) {
                // 读取当前选中轨道失败忽略，不影响列表展示
            }
            // 同分辨率多组视为同一画面，只保留第一组
            val merged = linkedMapOf<VideoGroupKey, TrackInfoBean>()
            for (renderIndex in 0 until mapped.rendererCount) {
                if (mapped.getRendererType(renderIndex) != C.TRACK_TYPE_VIDEO) continue
                val groupArray = mapped.getTrackGroups(renderIndex)
                for (groupIndex in 0 until groupArray.length) {
                    val group = groupArray.get(groupIndex)
                    val entry = (0 until group.length).asSequence()
                        .map { it to group.getFormat(it) }
                        .firstOrNull { MimeTypes.isVideo(it.second.sampleMimeType) } ?: continue
                    val format = entry.second
                    val hasSize = format.width > 0 && format.height > 0
                    val key = VideoGroupKey(
                        if (hasSize) format.width else -1,
                        if (hasSize) format.height else -1,
                        // 分辨率未知时按编码区分，避免误合并
                        if (hasSize) null else format.codecs
                    )
                    if (merged.containsKey(key)) continue
                    merged[key] = TrackInfoBean().apply {
                        trackId = entry.first
                        trackGroupId = groupIndex
                        renderId = renderIndex
                        name = buildVideoDetail(format, videoView.context)
                        selected = selectedGroups.contains(group)
                    }
                }
            }
            result.addAll(merged.values)
        } catch (_: Throwable) {
            // 轨道读取失败返回空列表，由调用方提示无视轨
        }
        return result
    }

    /** 视频轨道分组键：宽高相同视为同一画面（杜比双层合并）；分辨率未知时按编码区分 */
    private data class VideoGroupKey(val width: Int, val height: Int, val codec: String?)

    /**
     * 组装视频轨道详情：分辨率 + 编码/杜比视界标识。
     * 与音频轨道共用 [friendlyCodec] 识别规则，杜比视界独立标注便于识别。
     */
    private fun buildVideoDetail(format: Format, context: Context): String {
        val parts = mutableListOf<String>()
        if (format.width > 0 && format.height > 0) {
            parts.add("${format.width} x ${format.height}")
        }
        val codec = format.codecs?.takeIf { it.isNotBlank() }
            ?: format.sampleMimeType?.substringAfter('/', "")?.takeIf { it.isNotBlank() }
        if (isDolbyVisionFormat(format)) {
            parts.add(context.getString(CoreUiR.string.track_dolby_vision))
        } else {
            friendlyCodec(codec).takeIf { it.isNotEmpty() }?.let { parts.add(it) }
        }
        return parts.joinToString(" / ")
    }

    /** 是否为杜比视界格式：编码标识 dvhe/dvh1 或 MIME 含 dovi/dolby-vision */
    private fun isDolbyVisionFormat(format: Format): Boolean {
        val codec = format.codecs?.lowercase().orEmpty()
        val mime = format.sampleMimeType?.lowercase().orEmpty()
        return codec.startsWith("dvhe") || codec.startsWith("dvh1") ||
            mime.contains("dovi") || mime.contains("dolby-vision")
    }

    /**
     * 切换 Exo 内核视频轨道：通过 TrackSelector 渲染器级 SelectionOverride 强制选择目标轨道。
     * 与音轨切换同一路径，切换后由内核自动重建解码器并保持播放。
     */
    fun switchExoVideoTrack(videoView: MyVideoView, bean: TrackInfoBean) {
        try {
            val trackSelector = videoView.trackSelector ?: return
            val mappedInfo = trackSelector.currentMappedTrackInfo ?: return
            if (bean.renderId !in 0 until mappedInfo.rendererCount) return
            if (mappedInfo.getRendererType(bean.renderId) != C.TRACK_TYPE_VIDEO) return
            val groups = mappedInfo.getTrackGroups(bean.renderId)
            if (bean.trackGroupId !in 0 until groups.length) return
            if (bean.trackId !in 0 until groups.get(bean.trackGroupId).length) return
            val override = TrackSelectionOverride(groups.get(bean.trackGroupId), listOf(bean.trackId))
            val builder = trackSelector.buildUponParameters()
                .setRendererDisabled(bean.renderId, false)
                .setOverrideForType(override)
            trackSelector.setParameters(builder.build())
        } catch (e: Throwable) {
            PolarisToast.makeText(
                videoView.context,
                videoView.context.getString(CoreUiR.string.track_err_video_switch, e.message.orEmpty()),
                Toast.LENGTH_SHORT,
            ).show()
        }
    }

    /** 读取 Exo 内核音频轨道 */
    fun buildExoAudioTracks(videoView: MyVideoView): List<TrackInfoBean> {
        val result = mutableListOf<TrackInfoBean>()
        try {
            val mp = getExoPlayer(videoView) ?: return result
            val mapped = videoView.trackSelector?.currentMappedTrackInfo ?: return result
            // 当前选中音频轨道：按 TrackGroup 引用匹配 currentTracks（不依赖 format.id，
            // 内嵌音轨可能无 id 导致选中状态失效），组内记录选中轨道索引
            val selectedAudioGroups = mutableMapOf<TrackGroup, MutableSet<Int>>()
            try {
                for (group in mp.currentTracks.groups) {
                    if (!group.isSelected) continue
                    for (i in 0 until group.length) {
                        if (!group.isTrackSelected(i)) continue
                        val format = group.getTrackFormat(i)
                        if (MimeTypes.isAudio(format.sampleMimeType)) {
                            selectedAudioGroups.getOrPut(group.mediaTrackGroup) { mutableSetOf() }.add(i)
                        }
                    }
                }
            } catch (_: Throwable) {
                // 读取当前选中轨道失败忽略，不影响列表展示
            }
            for (renderIndex in 0 until mapped.rendererCount) {
                if (mapped.getRendererType(renderIndex) != C.TRACK_TYPE_AUDIO) continue
                val groupArray = mapped.getTrackGroups(renderIndex)
                for (groupIndex in 0 until groupArray.length) {
                    val group = groupArray.get(groupIndex)
                    for (formatIndex in 0 until group.length) {
                        val format = group.getFormat(formatIndex)
                        if (!MimeTypes.isAudio(format.sampleMimeType)) continue
                        result.add(TrackInfoBean().apply {
                            trackId = formatIndex
                            trackGroupId = groupIndex
                            renderId = renderIndex
                            // 语言友好化（zh→国语、yue→粤语等），label/编码文本参与识别语言缺失的情况
                            language = friendlyLanguage(
                                format.language,
                                "${format.label.orEmpty()} ${format.codecs.orEmpty()}",
                                videoView.context,
                            )
                            name = buildAudioDetail(format, videoView.context)
                            // 选中标记：currentTracks 中同引用（内容）的轨道组内该索引被选中
                            selected = selectedAudioGroups[group]?.contains(formatIndex) == true
                        })
                    }
                }
            }
        } catch (_: Throwable) {
            // 轨道读取失败返回空列表，由调用方提示无音轨
        }
        return result
    }

    /**
     * 切换 Exo 内核音频轨道：经 TrackSelector SelectionOverride 切换，[playKey] 非空时持久化所选轨道。
     * 音频固定为 FFmpeg 软解，任意编码均可切换解出。
     */
    fun switchExoAudioTrack(videoView: MyVideoView, bean: TrackInfoBean, playKey: String? = null) {
        try {
            val trackSelector = videoView.trackSelector ?: return
            val mappedInfo = trackSelector.currentMappedTrackInfo ?: return
            if (bean.renderId !in 0 until mappedInfo.rendererCount) return
            if (mappedInfo.getRendererType(bean.renderId) != C.TRACK_TYPE_AUDIO) return
            val groups = mappedInfo.getTrackGroups(bean.renderId)
            if (bean.trackGroupId !in 0 until groups.length) return
            if (bean.trackId !in 0 until groups.get(bean.trackGroupId).length) return
            // 音频为单渲染器 FFmpeg 软解（无解码失败风险），无需暂停等待解码器停稳
            val override = TrackSelectionOverride(groups.get(bean.trackGroupId), listOf(bean.trackId))
            val builder = trackSelector.buildUponParameters()
                .setRendererDisabled(bean.renderId, false)
                .setOverrideForType(override)
            trackSelector.setParameters(builder.build())
            // 临时播放模式进度键为空：只切换音轨，不写音轨记忆
            playKey?.takeIf { it.isNotEmpty() }?.let {
                AudioTrackMemory.saveExo(videoView.context, it, bean.renderId, bean.trackGroupId, bean.trackId)
            }
        } catch (e: Throwable) {
            PolarisToast.makeText(
                videoView.context,
                videoView.context.getString(CoreUiR.string.track_err_audio_switch, e.message.orEmpty()),
                Toast.LENGTH_SHORT,
            ).show()
        }
    }

    /** 语言友好化：语言代码/编码文本识别为中文显示名（zh→国语、yue→粤语、en→英语等） */
    private fun friendlyLanguage(language: String?, raw: String?, context: Context): String {
        val text = "${language.orEmpty()} ${raw.orEmpty()}".lowercase()
        return when {
            listOf("yue", "cantonese", "粤", "广东").any { text.contains(it) } ->
                context.getString(CoreUiR.string.track_lang_cantonese)
            listOf("zh", "chi", "zho", "chs", "cht", "cmn", "中", "国语", "普通话").any { text.contains(it) } ->
                context.getString(CoreUiR.string.track_lang_mandarin)
            listOf("en", "eng", "english", "英").any { text.contains(it) } ->
                context.getString(CoreUiR.string.track_lang_english)
            listOf("ja", "jpn", "japanese", "日").any { text.contains(it) } ->
                context.getString(CoreUiR.string.track_lang_japanese)
            listOf("ko", "kor", "korean", "韩").any { text.contains(it) } ->
                context.getString(CoreUiR.string.track_lang_korean)
            listOf("tha", "thai", "泰").any { text.contains(it) } ->
                context.getString(CoreUiR.string.track_lang_thai)
            else -> ""
        }
    }

    /**
     * 组装音频轨道详情（label → 声道 → 编码），识别杜比全景声 / DTS:X：
     * EAC3-JOC/AC4 等 Atmos 载体用全景声替代编码名，TrueHD/DTS-HD 保留编码并附加音效标识。
     */
    private fun buildAudioDetail(format: Format, context: Context): String {
        val parts = mutableListOf<String>()
        val label = format.label?.takeIf { it.isNotBlank() && !it.equals("und", true) && it != "未知" }
        val meta = "${format.codecs.orEmpty()} ${format.sampleMimeType.orEmpty()} ${label.orEmpty()}".lowercase()
        val atmos = ATMOS_TOKENS.any { meta.contains(it) }
        val dtsx = DTSX_TOKENS.any { meta.contains(it) }
        val labelText = label.orEmpty().lowercase()
        val labelHasAtmos = ATMOS_TOKENS.any { labelText.contains(it) }
        val codec = format.codecs?.takeIf { it.isNotBlank() }
            ?: format.sampleMimeType?.substringAfter('/', "")?.takeIf { it.isNotBlank() }
        val codecKey = codec?.substringBefore('.')?.lowercase().orEmpty()
        val codecText = if (atmos && !labelHasAtmos && codecKey in ATMOS_CODEC_KEYS) {
            context.getString(CoreUiR.string.track_dolby_atmos)
        } else {
            friendlyCodec(codec)
        }
        label?.let { parts.add(it) }
        channelLabel(format.channelCount, context).takeIf { it.isNotEmpty() }?.let { parts.add(it) }
        if (codecText.isNotEmpty()) parts.add(codecText)
        val shown = parts.joinToString(" ").lowercase()
        if (atmos && ATMOS_TOKENS.none { shown.contains(it) }) {
            parts.add(context.getString(CoreUiR.string.track_dolby_atmos))
        }
        if (dtsx && DTSX_TOKENS.none { shown.contains(it) }) parts.add("DTS:X")
        return parts.joinToString(" / ")
    }

    /** 音效标识识别词（按 codecs/MIME/label 小写匹配） */
    private val ATMOS_TOKENS = arrayOf("atmos", "全景声", "joc")
    private val DTSX_TOKENS = arrayOf("dts:x", "dtsx", "dts-x")

    /** Atmos 常见载体编码：E-AC3(JOC)/AC3/AC-4 */
    private val ATMOS_CODEC_KEYS = setOf(
        "ec-3", "eac3", "eac3-joc", "eac3+joc", "ac-3", "ac3", "ac-4", "ac4"
    )

    /** 编码标识映射为显示名（AC3/EAC3/AC4/DTS 家族/TrueHD/AAC 等），未知编码原样大写 */
    private fun friendlyCodec(codec: String?): String {
        if (codec.isNullOrBlank()) return ""
        // 取点号前主标识（如 "mp4a.40.2" → "mp4a"）
        val key = codec.substringBefore('.').lowercase()
        return when (key) {
            "ac-3", "ac3" -> "AC3"
            "ec-3", "eac3", "eac3-joc", "eac3+joc" -> "EAC3"
            "ac-4", "ac4" -> "AC4"
            "dts-hd", "dtshd" -> "DTS-HD"
            "dtsx", "dts:x", "dts-x" -> "DTS:X"
            "dts" -> "DTS"
            "truehd" -> "TrueHD"
            "mp4a", "aac" -> "AAC"
            "mp3" -> "MP3"
            "flac" -> "FLAC"
            "opus" -> "OPUS"
            "vorbis" -> "VORBIS"
            else -> codec.uppercase()
        }
    }

    /** 声道数映射：1=单声道、2=立体声、6=5.1 环绕声、8=7.1 环绕声，其余>2 输出 n 声道 */
    private fun channelLabel(channelCount: Int, context: Context): String {
        return when (channelCount) {
            1 -> context.getString(CoreUiR.string.track_channel_mono)
            2 -> context.getString(CoreUiR.string.track_channel_stereo)
            6 -> context.getString(CoreUiR.string.track_channel_5_1)
            8 -> context.getString(CoreUiR.string.track_channel_7_1)
            in 3..Int.MAX_VALUE -> context.getString(CoreUiR.string.track_channel_count, channelCount)
            else -> ""
        }
    }

    /**
     * 恢复记忆的音频轨道（onPrepared 后调用）：无记忆或记忆索引失效（媒体源结构变化）时保持默认音轨。
     */
    fun loadDefaultTrack(context: Context, videoView: MyVideoView, playKey: String?) {
        if (playKey.isNullOrEmpty()) return
        if (getExoPlayer(videoView) == null) return
        val mem = AudioTrackMemory.loadExo(context, playKey) ?: return
        applyExoMemoryTrack(videoView, mem.first, mem.second, mem.third)
    }

    /** 应用记忆的 Exo 音频轨道：校验索引后 setParameters（与手动切换同路径） */
    private fun applyExoMemoryTrack(videoView: MyVideoView, renderId: Int, groupIndex: Int, trackId: Int) {
        try {
            val trackSelector = videoView.trackSelector ?: return
            val mappedInfo = trackSelector.currentMappedTrackInfo ?: return
            if (renderId !in 0 until mappedInfo.rendererCount) return
            if (mappedInfo.getRendererType(renderId) != C.TRACK_TYPE_AUDIO) return
            val groups = mappedInfo.getTrackGroups(renderId)
            if (groupIndex !in 0 until groups.length) return
            if (trackId !in 0 until groups.get(groupIndex).length) return
            val override = TrackSelectionOverride(groups.get(groupIndex), listOf(trackId))
            val builder = trackSelector.buildUponParameters()
                .setRendererDisabled(renderId, false)
                .setOverrideForType(override)
            trackSelector.setParameters(builder.build())
        } catch (_: Throwable) {
            // 记忆恢复失败保持默认音轨
        }
    }

    // ------------------------------------------------------------------
    // 内置字幕轨道
    // ------------------------------------------------------------------

    /** 读取 Exo 内核字幕轨道（TRACK_TYPE_TEXT 渲染器下的文本轨道） */
    fun buildExoSubtitleTracks(videoView: MyVideoView): List<TrackInfoBean> {
        val result = mutableListOf<TrackInfoBean>()
        try {
            val mp = getExoPlayer(videoView) ?: return result
            val mapped = videoView.trackSelector?.currentMappedTrackInfo ?: return result
            // 当前选中字幕轨道的 Format.id 集合，用于标记默认选中项
            val selectedIds = mutableSetOf<String>()
            try {
                for (group in mp.currentTracks.groups) {
                    if (!group.isSelected) continue
                    for (i in 0 until group.length) {
                        if (!group.isTrackSelected(i)) continue
                        val format = group.getTrackFormat(i)
                        if (MimeTypes.isText(format.sampleMimeType)) {
                            format.id?.let { selectedIds.add(it) }
                        }
                    }
                }
            } catch (_: Throwable) {
                // 读取当前选中轨道失败忽略，不影响列表展示
            }
            for (renderIndex in 0 until mapped.rendererCount) {
                if (mapped.getRendererType(renderIndex) != C.TRACK_TYPE_TEXT) continue
                val groupArray = mapped.getTrackGroups(renderIndex)
                for (groupIndex in 0 until groupArray.length) {
                    val group = groupArray.get(groupIndex)
                    for (formatIndex in 0 until group.length) {
                        val format = group.getFormat(formatIndex)
                        if (!MimeTypes.isText(format.sampleMimeType)) continue
                        result.add(TrackInfoBean().apply {
                            trackId = formatIndex
                            trackGroupId = groupIndex
                            renderId = renderIndex
                            language = format.language ?: ""
                            name = format.codecs ?: videoView.context.getString(
                                CoreUiR.string.track_subtitle_default_name,
                                result.size + 1,
                            )
                            selected = selectedIds.contains(format.id ?: "")
                        })
                    }
                }
            }
        } catch (_: Throwable) {
            // 轨道读取失败返回空列表，由调用方提示无内置字幕
        }
        return result
    }

    /**
     * 切换 Exo 内核字幕轨道。
     * 通过反射读取内部 ExoPlayer 后使用 TrackSelectionOverride 强制选择目标文本轨道；
     * 参数基于当前生效参数增量修改，避免从零重建导致音轨/视轨的 SelectionOverride 被清空。
     */
    fun switchExoSubtitleTrack(videoView: MyVideoView, bean: TrackInfoBean) {
        try {
            val player = getExoPlayer(videoView) ?: return
            val mapped = videoView.trackSelector?.currentMappedTrackInfo ?: return
            val group = mapped.getTrackGroups(bean.renderId).get(bean.trackGroupId)
            val override = TrackSelectionOverride(group, listOf(bean.trackId))
            // 增量修改：保留音轨/视轨等既有 override，仅调整文本轨道
            val params = player.trackSelectionParameters.buildUpon()
                .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, false)
                .setOverrideForType(override)
                .build()
            player.trackSelectionParameters = params
        } catch (e: Throwable) {
            PolarisToast.makeText(
                videoView.context,
                videoView.context.getString(CoreUiR.string.track_err_subtitle_switch, e.message.orEmpty()),
                Toast.LENGTH_SHORT,
            ).show()
        }
    }

    /**
     * 挂载内置字幕监听：内核对 onCues 回调将字幕推送到 [SimpleSubtitleView]，
     * 仅在其 [SimpleSubtitleView.isInternal] 为 true 时渲染，避免与外置字幕串扰。
     */
    fun setupInternalSubtitleListener(videoView: MyVideoView, subtitleView: SimpleSubtitleView) {
        val exo = getExoPlayer(videoView) ?: return
        try {
            exo.addListener(object : Player.Listener {
                override fun onCues(cueGroup: CueGroup) {
                    val content = if (cueGroup.cues.isNotEmpty()) {
                        cueGroup.cues[0].text?.toString() ?: ""
                    } else {
                        ""
                    }
                    val subtitle = Subtitle().apply { this.content = content }
                    if (subtitleView.isInternal) subtitleView.onSubtitleChanged(subtitle)
                }
            })
        } catch (_: Throwable) {
            // 内核不可用时忽略，不影响外置字幕
        }
    }
}
