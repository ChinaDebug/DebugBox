package com.tvbox.kotlin.feature.play.ui

import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.tvbox.kotlin.core.common.util.AppPreferences
import com.tvbox.kotlin.core.design.component.polarisGlass
import com.tvbox.kotlin.core.design.focus.polarisFocus
import com.tvbox.kotlin.core.player.PlayerConstants
import com.tvbox.kotlin.core.player.PlayerHelper
import com.tvbox.kotlin.core.player.effect.anime4k.Anime4kEffects
import com.tvbox.kotlin.core.player.effect.anime4k.Anime4kSettings
import com.tvbox.kotlin.core.player.effect.anime4k.Anime4kStatus
import com.tvbox.kotlin.core.player.effect.anime4k.Anime4kTier
import com.tvbox.kotlin.core.player.effect.anime4k.PicturePreset
import com.tvbox.kotlin.core.ui.R as uiR
import com.tvbox.kotlin.core.ui.dialog.SelectDialog
import com.tvbox.kotlin.core.ui.dialog.compose.PolarisComposeDialog
import com.tvbox.kotlin.core.ui.dialog.compose.polarisDialogBorder
import com.tvbox.kotlin.core.ui.dialog.compose.polarisGlassSurfaceColor
import com.tvbox.kotlin.core.ui.dialog.compose.polarisVs
import com.tvbox.kotlin.core.ui.setting.PlaybackSettings
import kotlinx.coroutines.delay
import java.util.Locale
import kotlin.math.roundToInt

/** 面板打开期间画质增强状态轮询间隔 */
private const val STATUS_REFRESH_INTERVAL_MS = 500L

/** 软解导致画面调节不可用时的置灰透明度 */
private const val SOFT_DECODE_ALPHA = 0.4f

/**
 * 播放器右侧设置面板（Compose 版）：左侧分类、右侧功能项，收纳原底栏的字幕/弹幕/画质/音轨/视轨/屏显/缩放/解码器/片头片尾与投屏入口。
 *
 * 尺寸同 dialog_player_settings：面板宽 vs_640、内边距 vs_20、分类栏 vs_180、
 * 分类与功能行高 vs_50。倍速滑块与画质增强即时生效，打开期间暂停控制栏自动隐藏。
 */
class PlayerSettingsPanelDialog(
    context: Context,
    private val host: PlayHost,
    private val delegate: ControllerListenerDelegate,
    /** 打开时默认选中的分类下标：0 播放 / 1 画面 / 2 音视轨 / 3 弹幕字幕 / 4 屏显 / 5 投屏 */
    private val initialPage: Int = 0
) : PolarisComposeDialog(context, scrimAlpha = 0f) {

    private val prefs: AppPreferences by lazy { AppPreferences.getShared(context) }

    private val categories = listOf(
        uiR.string.act_player,
        uiR.string.player_tab_picture,
        uiR.string.player_tab_audio,
        uiR.string.player_tab_danmu,
        uiR.string.player_tab_screen,
        uiR.string.player_tab_cast,
    )

    private val scaleTypes = listOf(
        PlayerConstants.SCREEN_SCALE_DEFAULT,
        PlayerConstants.SCREEN_SCALE_16_9,
        PlayerConstants.SCREEN_SCALE_4_3,
        PlayerConstants.SCREEN_SCALE_MATCH_PARENT,
        PlayerConstants.SCREEN_SCALE_ORIGINAL,
        PlayerConstants.SCREEN_SCALE_CENTER_CROP,
    )

    private val speedOptions = PlayViewModel.SPEED_OPTIONS

    // ---------------- 页面与播放状态 ----------------
    private var page by mutableIntStateOf(initialPage.coerceIn(0, categories.lastIndex))
    private var speedIndex by mutableIntStateOf(
        speedOptions.indexOfFirst { it >= host.viewModel.speed.value }.takeIf { it >= 0 } ?: 0
    )
    private var playerName by mutableStateOf(PlayerHelper.getPlayerName(host.viewModel.playerType.value))
    private var decodeModeName by mutableStateOf(PlaybackSettings.decodeModeName(context, prefs))
    private var audioPassthrough by mutableStateOf(PlaybackSettings.audioPassthrough(prefs))
    private var decodeCurrentText by mutableStateOf("")

    // ---------------- 画面状态 ----------------
    private var scaleType by mutableIntStateOf(host.viewModel.scaleType.value)
    private var currentPreset by mutableStateOf(Anime4kSettings.currentPreset(context))
    private var anime4kEnabled by mutableStateOf(Anime4kSettings.isEnabledPref(context))
    private var deblur by mutableStateOf(Anime4kSettings.isDeblurPref(context))
    private var tier by mutableStateOf(Anime4kTier.current(context))
    private var softDecode by mutableStateOf(false)
    private var statusText by mutableStateOf(context.getString(uiR.string.quality_status_off))

    // ---------------- 屏显状态 ----------------
    private var screenDisplayStates by mutableStateOf(
        ScreenDisplaySettings.items.map { ScreenDisplaySettings.isEnabled(prefs, it) }
    )

    init {
        setDialogContent { close ->
            PanelContent(close)
        }
    }

    // ==================== 面板骨架 ====================

    @Composable
    private fun PanelContent(close: () -> Unit) {
        val shape = RoundedCornerShape(
            topStart = polarisVs(20),
            bottomStart = polarisVs(20),
        )
        val categoryRequesters = remember { List(categories.size) { FocusRequester() } }
        val view = LocalView.current

        // 打开时聚焦当前分类：等待弹窗窗口真正获得焦点后再请求，避免焦点被根节点复位
        LaunchedEffect(Unit) {
            repeat(40) {
                delay(50)
                if (view.hasWindowFocus()) {
                    val ok = runCatching { categoryRequesters[page].requestFocus() }.isSuccess
                    if (ok) return@LaunchedEffect
                }
            }
        }
        LaunchedEffect(Unit) {
            while (true) {
                updateEffectStatus()
                delay(STATUS_REFRESH_INTERVAL_MS)
            }
        }

        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.CenterEnd) {
            Surface(
                modifier = Modifier
                    .fillMaxHeight()
                    .width(polarisVs(640))
                    // 光效玻璃：主题底 + 顶部高光 + 方向光边
                    .polarisGlass(
                        shape = shape,
                        alpha = 0.05f,
                        borderAlpha = 0.55f,
                        tint = polarisGlassSurfaceColor(),
                    )
                    // 吞掉面板区域的点击但自身不获取焦点，避免抢占分类初始焦点
                    .pointerInput(Unit) { detectTapGestures { } },
                shape = shape,
                color = Color.Transparent,
            ) {
                Column(Modifier.padding(polarisVs(20))) {
                    // 标题栏：标题居中，关闭按钮固定右侧
                    Box(
                        modifier = Modifier.fillMaxWidth().height(polarisVs(50)),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = stringResource(uiR.string.act_settings),
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.fillMaxWidth(),
                        )
                        Box(Modifier.align(Alignment.CenterEnd)) {
                            CloseButton(onClick = close)
                        }
                    }
                    Spacer(Modifier.height(polarisVs(10)))
                    Row(Modifier.fillMaxWidth().weight(1f)) {
                        // 分类栏
                        Column(
                            modifier = Modifier.width(polarisVs(180)).fillMaxHeight(),
                            verticalArrangement = Arrangement.spacedBy(polarisVs(6)),
                        ) {
                            categories.forEachIndexed { index, labelRes ->
                                CategoryItem(
                                    text = stringResource(labelRes),
                                    selected = page == index,
                                    focusRequester = categoryRequesters[index],
                                    onSelect = { page = index },
                                )
                            }
                        }
                        Spacer(Modifier.width(polarisVs(10)))
                        // 功能页
                        Box(Modifier.weight(1f).fillMaxHeight()) {
                            when (page) {
                                0 -> PlayPage(close)
                                1 -> PicturePage()
                                2 -> TrackPage(close, subtitle = false)
                                3 -> TrackPage(close, subtitle = true)
                                4 -> ScreenPage()
                                else -> CastPage(close)
                            }
                        }
                    }
                }
            }
        }
    }

    @Composable
    private fun CloseButton(onClick: () -> Unit) {
        val shape = RoundedCornerShape(8.dp)
        var focused by remember { mutableStateOf(false) }
        val bg = if (focused) {
            MaterialTheme.colorScheme.primary.copy(alpha = 0.30f)
        } else {
            MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
        }
        Box(
            modifier = Modifier
                .width(polarisVs(40))
                .height(polarisVs(40))
                .clip(shape)
                .background(bg, shape)
                .onFocusChanged { focused = it.isFocused }
                .polarisFocus(shape = shape, scale = 1f, onClick = onClick),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = "✕",
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )
        }
    }

    @Composable
    private fun CategoryItem(
        text: String,
        selected: Boolean,
        focusRequester: FocusRequester,
        onSelect: () -> Unit,
    ) {
        val shape = RoundedCornerShape(10.dp)
        var focused by remember { mutableStateOf(false) }
        // 同 shape_setting_model_focus：只保留一层背景 + 一层聚焦描边，
        // 选中态用主题色底标出，不再额外画主题色描边（否则会出现红框+白框的双重边框）
        val background = when {
            focused -> MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)
            selected -> MaterialTheme.colorScheme.primary.copy(alpha = 0.22f)
            else -> MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)
        }
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(polarisVs(50))
                .clip(shape)
                .background(background, shape)
                .onFocusChanged { focused = it.isFocused }
                .focusRequester(focusRequester)
                .polarisFocus(
                    shape = shape,
                    scale = 1f,
                    onFocusChanged = { if (it) onSelect() },
                    onClick = onSelect,
                )
                .padding(start = polarisVs(20)),
            contentAlignment = Alignment.CenterStart,
        ) {
            Text(
                text = text,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                color = if (selected) MaterialTheme.colorScheme.primary
                else MaterialTheme.colorScheme.onSurface,
            )
        }
    }

    // ==================== 播放 ====================

    @Composable
    private fun PlayPage(close: () -> Unit) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            verticalArrangement = Arrangement.spacedBy(polarisVs(8)),
        ) {
            item { SectionLabel(stringResource(uiR.string.player_speed)) }
            item {
                // 倍速标题 → 细轨道滑块 → 当前倍速值
                ThinSlider(
                    value = speedIndex,
                    max = speedOptions.lastIndex,
                    onChange = { applySpeed(it) },
                    onDragStateChanged = { dragging ->
                        if (dragging) host.controller.pauseAutoHide() else host.controller.resumeAutoHide()
                    },
                    modifier = Modifier.fillMaxWidth(),
                )
                Text(
                    text = speedLabel(speedOptions[speedIndex]),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            item { PanelDivider() }
            item {
                SettingRow(
                    label = stringResource(uiR.string.mn_play_type),
                    value = playerName,
                    onClick = {
                        close()
                        delegate.onPlayerClick()
                    },
                )
            }
            item {
                SettingRow(
                    label = stringResource(uiR.string.media_decode_mode),
                    value = decodeModeName,
                    onClick = { showDecodeModeDialog() },
                )
            }
            item {
                SettingRow(
                    label = stringResource(uiR.string.media_audio_passthrough),
                    value = stringResource(
                        if (audioPassthrough) uiR.string.state_on else uiR.string.state_off
                    ),
                    onClick = { showAudioPassthroughDialog() },
                )
            }
            item {
                Text(
                    text = decodeCurrentText,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(start = polarisVs(20), top = polarisVs(2)),
                )
            }
        }
    }

    /** 倍速：调节即时生效 */
    private fun applySpeed(index: Int) {
        val safe = index.coerceIn(0, speedOptions.lastIndex)
        if (safe == speedIndex) return
        speedIndex = safe
        val speed = speedOptions[safe]
        host.viewModel.switchSpeed(speed)
        host.controller.setSpeedText(speed)
    }

    private fun showDecodeModeDialog() {
        SelectDialog(
            context,
            context.getString(uiR.string.media_decode_mode),
            PlaybackSettings.decodeModeNames(context),
            { it },
            1,
            PlaybackSettings.decodeMode(prefs),
        ) { _, pos ->
            PlaybackSettings.saveDecodeMode(prefs, pos)
            decodeModeName = PlaybackSettings.decodeModeName(context, prefs)
            Toast.makeText(context, uiR.string.player_decode_mode_restart_tip, Toast.LENGTH_SHORT).show()
        }.show()
    }

    private fun showAudioPassthroughDialog() {
        val current = if (PlaybackSettings.audioPassthrough(prefs)) 1 else 0
        SelectDialog(
            context,
            context.getString(uiR.string.media_select_audio_passthrough),
            PlaybackSettings.audioPassthroughNames(context),
            { it },
            1,
            current,
        ) { _, pos ->
            PlaybackSettings.saveAudioPassthrough(prefs, pos == 1)
            audioPassthrough = PlaybackSettings.audioPassthrough(prefs)
            Toast.makeText(
                context,
                uiR.string.media_audio_passthrough_restart_tip,
                Toast.LENGTH_SHORT,
            ).show()
        }.show()
    }

    // ==================== 画面 ====================

    @Composable
    private fun PicturePage() {
        val dim = if (softDecode) SOFT_DECODE_ALPHA else 1f
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            verticalArrangement = Arrangement.spacedBy(polarisVs(8)),
        ) {
            item { SectionLabel(stringResource(uiR.string.mn_ratio)) }
            item {
                Row(
                    modifier = Modifier.fillMaxWidth().height(polarisVs(40)),
                    horizontalArrangement = Arrangement.spacedBy(polarisVs(5)),
                ) {
                    scaleTypes.forEach { type ->
                        OptionButton(
                            text = PlayerHelper.getScaleName(type),
                            selected = scaleType == type,
                            modifier = Modifier.weight(1f).fillMaxHeight(),
                            onClick = {
                                host.viewModel.switchScale(type)
                                host.controller.setScaleText(PlayerHelper.getScaleName(type))
                                scaleType = type
                            },
                        )
                    }
                }
            }
            item { SectionLabel(stringResource(uiR.string.player_preset)) }
            items(PicturePreset.entries.filter { it != PicturePreset.Custom }.chunked(7)) { row ->
                Row(
                    modifier = Modifier.fillMaxWidth().height(polarisVs(40)),
                    horizontalArrangement = Arrangement.spacedBy(polarisVs(5)),
                ) {
                    row.forEach { preset ->
                        OptionButton(
                            text = preset.label,
                            selected = currentPreset == preset,
                            modifier = Modifier.weight(1f).fillMaxHeight().alpha(dim),
                            onClick = {
                                if (blockedBySoftDecode()) return@OptionButton
                                Anime4kSettings.applyPreset(context, preset)
                                currentPreset = preset
                                applyPictureParams()
                            },
                        )
                    }
                }
            }
            item {
                Row(
                    modifier = Modifier.fillMaxWidth().height(polarisVs(40)),
                    horizontalArrangement = Arrangement.Center,
                ) {
                    OptionButton(
                        text = PicturePreset.Custom.label,
                        selected = currentPreset == PicturePreset.Custom,
                        modifier = Modifier.width(polarisVs(200)).fillMaxHeight().alpha(dim),
                        onClick = {
                            if (blockedBySoftDecode()) return@OptionButton
                            PictureCustomDialog(host) {
                                currentPreset = PicturePreset.Custom
                                applyPictureParams()
                            }.show()
                        },
                    )
                }
            }
            item {
                SettingRow(
                    label = stringResource(uiR.string.quality_enable),
                    value = stringResource(
                        if (anime4kEnabled) uiR.string.state_on else uiR.string.state_off
                    ),
                    modifier = Modifier.alpha(dim),
                    onClick = {
                        if (blockedBySoftDecode()) return@SettingRow
                        anime4kEnabled = !Anime4kSettings.isEnabledPref(context)
                        Anime4kSettings.setEnabled(context, anime4kEnabled)
                        // 开关改变 pass 结构，必须重建效果链
                        Anime4kEffects.applyTo(host.videoView)
                        updateEffectStatus()
                    },
                )
            }
            item {
                Text(
                    text = statusText,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            item { SectionLabel(stringResource(uiR.string.player_tier)) }
            item {
                Row(
                    modifier = Modifier.fillMaxWidth().height(polarisVs(45)),
                    horizontalArrangement = Arrangement.spacedBy(polarisVs(4)),
                ) {
                    Anime4kTier.entries.forEach { item ->
                        OptionButton(
                            text = item.label,
                            selected = tier == item,
                            modifier = Modifier.weight(1f).fillMaxHeight().alpha(dim),
                            onClick = {
                                if (blockedBySoftDecode()) return@OptionButton
                                Anime4kTier.set(context, item)
                                Anime4kEffects.applyTo(host.videoView)
                                tier = item
                                updateEffectStatus()
                            },
                        )
                    }
                }
            }
            item {
                SettingRow(
                    label = stringResource(uiR.string.quality_deblur),
                    value = stringResource(
                        if (deblur) uiR.string.state_on else uiR.string.state_off
                    ),
                    modifier = Modifier.alpha(dim),
                    onClick = {
                        if (blockedBySoftDecode()) return@SettingRow
                        deblur = !Anime4kSettings.isDeblurPref(context)
                        Anime4kSettings.setDeblur(context, deblur)
                        Anime4kEffects.applyTo(host.videoView)
                        updateEffectStatus()
                    },
                )
            }
        }
    }

    /**
     * 画面预设/色彩/锐度变化：这些参数由 PictureColorEffect 逐帧读取，
     * 效果链结构不变，无需重建，只需让暂停中的画面重绘一帧。
     */
    private fun applyPictureParams() {
        host.videoView.exoPlayer?.let(Anime4kEffects::redrawPausedFrame)
    }

    /** 软解下视频效果链不会被执行：拦截画面调节与增强的修改，只提示原因 */
    private fun blockedBySoftDecode(): Boolean {
        if (!softDecode) return false
        Toast.makeText(context, uiR.string.quality_soft_decode_tip, Toast.LENGTH_SHORT).show()
        return true
    }

    /**
     * 刷新增强实际生效状态：着色器编译与首帧绘制在 GL 线程异步完成，
     * 面板打开期间轮询直到状态自动翻转。
     */
    private fun updateEffectStatus() {
        val soft = Anime4kStatus.isSoftVideoRenderer(host.videoView.exoPlayer)
        softDecode = soft
        decodeCurrentText = context.getString(
            if (soft) uiR.string.media_decode_current_soft else uiR.string.media_decode_current_hard
        )
        statusText = when {
            !Anime4kSettings.isEnabledPref(context) ->
                context.getString(uiR.string.quality_status_off)
            // FFmpeg 软解直接写 Surface，不经过视频效果链，增强不可能生效
            soft ->
                context.getString(uiR.string.quality_status_soft_decode)
            Anime4kStatus.unavailable() ->
                context.getString(uiR.string.quality_status_failed)
            Anime4kStatus.isEffective() ->
                context.getString(uiR.string.quality_status_effective, Anime4kStatus.lastPassCount)
            // 暂停时不会产生新帧，构建/绘制都停在原地，直接提示恢复播放后生效
            !host.videoView.isPlaying ->
                context.getString(uiR.string.quality_status_pending)
            Anime4kStatus.lastPassCount > 0 ->
                context.getString(uiR.string.quality_status_waiting)
            else ->
                context.getString(uiR.string.quality_status_building)
        }
        // 外部可能修改了增强设置（如设置页），同步界面状态
        anime4kEnabled = Anime4kSettings.isEnabledPref(context)
        deblur = Anime4kSettings.isDeblurPref(context)
        tier = Anime4kTier.current(context)
        currentPreset = Anime4kSettings.currentPreset(context)
    }

    // ==================== 音视轨 / 弹幕字幕 ====================

    @Composable
    private fun TrackPage(close: () -> Unit, subtitle: Boolean) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            verticalArrangement = Arrangement.spacedBy(polarisVs(8)),
        ) {
            if (!subtitle) {
                item {
                    SettingRow(
                        label = stringResource(uiR.string.vod_audio),
                        onClick = {
                            close()
                            delegate.onAudioClick()
                        },
                    )
                }
                item {
                    SettingRow(
                        label = stringResource(uiR.string.vod_video),
                        onClick = {
                            close()
                            delegate.onVideoClick()
                        },
                    )
                }
            } else {
                item {
                    SettingRow(
                        label = stringResource(uiR.string.vod_sub_option),
                        onClick = {
                            close()
                            delegate.onSubtitleClick()
                        },
                    )
                }
                item {
                    SettingRow(
                        label = stringResource(uiR.string.danmu_setting),
                        onClick = {
                            close()
                            delegate.onDanmuClick()
                        },
                    )
                }
            }
        }
    }

    // ==================== 屏显 ====================

    @Composable
    private fun ScreenPage() {
        val labels = listOf(
            uiR.string.screen_display_net_speed,
            uiR.string.screen_display_seek_time,
            uiR.string.screen_display_sys_time,
            uiR.string.screen_display_battery,
        )
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            verticalArrangement = Arrangement.spacedBy(polarisVs(8)),
        ) {
            labels.forEachIndexed { index, labelRes ->
                item {
                    SettingRow(
                        label = stringResource(labelRes),
                        value = stringResource(
                            if (screenDisplayStates[index]) uiR.string.state_on else uiR.string.state_off
                        ),
                        onClick = {
                            val item = ScreenDisplaySettings.items[index]
                            ScreenDisplaySettings.setEnabled(
                                prefs,
                                item,
                                !ScreenDisplaySettings.isEnabled(prefs, item),
                            )
                            screenDisplayStates =
                                ScreenDisplaySettings.items.map { ScreenDisplaySettings.isEnabled(prefs, it) }
                            PlayerMenuHelper.applyScreenDisplay(context, host.controller)
                        },
                    )
                }
            }
        }
    }

    // ==================== 投屏 ====================

    @Composable
    private fun CastPage(close: () -> Unit) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            verticalArrangement = Arrangement.spacedBy(polarisVs(8)),
        ) {
            item {
                SettingRow(
                    label = stringResource(uiR.string.push_cast_btn),
                    onClick = {
                        close()
                        delegate.onCastClick()
                    },
                )
            }
        }
    }

    // ==================== 通用控件 ====================

    /**
     * 细轨道滑块：SeekBar 观感（2dp 轨道 + 小圆点），
     * 不绘制聚焦边框，聚焦/拖动时仅通过加粗轨道与放大圆点反馈。
     */
    @Composable
    private fun ThinSlider(
        value: Int,
        max: Int,
        onChange: (Int) -> Unit,
        modifier: Modifier = Modifier,
        onDragStateChanged: ((Boolean) -> Unit)? = null,
    ) {
        val accent = MaterialTheme.colorScheme.primary
        var focused by remember { mutableStateOf(false) }
        var dragging by remember { mutableStateOf(false) }
        val safeMax = max.coerceAtLeast(1)
        val fraction = (value.toFloat() / safeMax).coerceIn(0f, 1f)

        fun commit(x: Float, width: Int) {
            if (width <= 0) return
            val f = (x / width).coerceIn(0f, 1f)
            onChange((f * safeMax).roundToInt().coerceIn(0, safeMax))
        }

        BoxWithConstraints(
            modifier = modifier
                .height(polarisVs(30))
                .onFocusChanged { focused = it.isFocused }
                .focusable()
                .onPreviewKeyEvent { event ->
                    if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                    when (event.key) {
                        Key.DirectionLeft -> {
                            onChange((value - 1).coerceIn(0, safeMax))
                            true
                        }
                        Key.DirectionRight -> {
                            onChange((value + 1).coerceIn(0, safeMax))
                            true
                        }
                        else -> false
                    }
                }
                .pointerInput(safeMax) {
                    detectTapGestures { offset -> commit(offset.x, size.width) }
                }
                .pointerInput(safeMax) {
                    detectHorizontalDragGestures(
                        onDragStart = { offset ->
                            dragging = true
                            onDragStateChanged?.invoke(true)
                            commit(offset.x, size.width)
                        },
                        onDragEnd = {
                            dragging = false
                            onDragStateChanged?.invoke(false)
                        },
                        onDragCancel = {
                            dragging = false
                            onDragStateChanged?.invoke(false)
                        },
                    ) { change, _ ->
                        change.consume()
                        commit(change.position.x, size.width)
                    }
                },
            contentAlignment = Alignment.CenterStart,
        ) {
            val active = focused || dragging
            val trackHeight = if (active) 3.dp else 2.dp
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(trackHeight)
                    .clip(CircleShape)
                    // 跟随主题的轨道底色：浅色主题下固定白色几乎不可见
                    .background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.22f)),
            )
            Box(
                Modifier
                    .fillMaxWidth(fraction)
                    .height(trackHeight)
                    .clip(CircleShape)
                    .background(accent),
            )
            val thumbSize = if (active) 10.dp else 7.dp
            Box(
                Modifier
                    .offset(x = (maxWidth - thumbSize) * fraction)
                    .size(thumbSize)
                    .background(MaterialTheme.colorScheme.onSurface, CircleShape),
            )
        }
    }

    @Composable
    private fun SectionLabel(text: String) {
        Text(
            text = text,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(start = polarisVs(2)),
        )
    }

    @Composable
    private fun PanelDivider() {
        Box(
            Modifier
                .fillMaxWidth()
                .height(1.dp)
                .background(MaterialTheme.colorScheme.outline.copy(alpha = 0.30f)),
        )
    }

    /** 功能行：左标签 + 右侧值，尺寸 vs_50 */
    @Composable
    private fun SettingRow(
        label: String,
        value: String = "",
        modifier: Modifier = Modifier,
        onClick: () -> Unit,
    ) {
        val shape = RoundedCornerShape(10.dp)
        var focused by remember { mutableStateOf(false) }
        // 常态只有玻璃底，聚焦时叠加主题色底 + 单层白描边
        val background = if (focused) {
            MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)
        } else {
            MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)
        }
        Box(
            modifier = modifier
                .fillMaxWidth()
                .height(polarisVs(50))
                .clip(shape)
                .background(background, shape)
                .onFocusChanged { focused = it.isFocused }
                .polarisFocus(shape = shape, scale = 1f, onClick = onClick)
                .padding(horizontal = polarisVs(20)),
            contentAlignment = Alignment.CenterStart,
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = label,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Spacer(Modifier.weight(1f))
                if (value.isNotEmpty()) {
                    Text(
                        text = value,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }

    /** 选项按钮：预设/缩放/档位按钮，选中态主题色高亮 */
    @Composable
    private fun OptionButton(
        text: String,
        selected: Boolean,
        modifier: Modifier = Modifier,
        onClick: () -> Unit,
    ) {
        val shape = RoundedCornerShape(8.dp)
        var focused by remember { mutableStateOf(false) }
        // 选中态只换背景，聚焦时主题色更浓 + 单层白描边，避免红框与白框叠加
        val background = when {
            focused -> MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)
            selected -> MaterialTheme.colorScheme.primary.copy(alpha = 0.22f)
            else -> MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)
        }
        Box(
            modifier = modifier
                .clip(shape)
                .background(background, shape)
                .onFocusChanged { focused = it.isFocused }
                .polarisFocus(shape = shape, scale = 1f, onClick = onClick),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = text,
                style = MaterialTheme.typography.bodySmall,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                color = if (selected) MaterialTheme.colorScheme.primary
                else MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
            )
        }
    }

    private fun speedLabel(speed: Float): String =
        String.format(Locale.getDefault(), "x%.2f", speed)
}
