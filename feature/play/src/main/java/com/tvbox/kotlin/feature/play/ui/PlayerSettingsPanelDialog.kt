package com.tvbox.kotlin.feature.play.ui

import android.content.Context
import android.view.ViewTreeObserver
import android.widget.Toast
import com.tvbox.kotlin.core.ui.toast.PolarisToast
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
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
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.tvbox.kotlin.core.common.util.AppPreferences
import com.tvbox.kotlin.core.design.component.PolarisThinSlider
import com.tvbox.kotlin.core.design.component.polarisGlass
import com.tvbox.kotlin.core.design.focus.polarisFocus
import com.tvbox.kotlin.core.design.theme.AppTextScale
import com.tvbox.kotlin.core.player.PlayerHelper
import com.tvbox.kotlin.core.player.PictureScaleAvailability
import com.tvbox.kotlin.core.player.PictureScaleMode
import com.tvbox.kotlin.core.player.PictureScaleSettings
import com.tvbox.kotlin.core.player.effect.anime4k.Anime4kEffects
import com.tvbox.kotlin.core.player.effect.anime4k.Anime4kSettings
import com.tvbox.kotlin.core.player.effect.anime4k.Anime4kStatus
import com.tvbox.kotlin.core.player.effect.anime4k.Anime4kTier
import com.tvbox.kotlin.core.player.effect.anime4k.PicturePreset
import com.tvbox.kotlin.core.ui.R as uiR
import com.tvbox.kotlin.core.ui.dialog.SelectDialog
import com.tvbox.kotlin.core.ui.dialog.compose.PolarisComposeDialog
import com.tvbox.kotlin.core.ui.dialog.compose.polarisGlassSurfaceColor
import com.tvbox.kotlin.core.ui.dialog.compose.polarisVs
import com.tvbox.kotlin.core.ui.setting.PlaybackSettings
import kotlinx.coroutines.delay
import java.util.Locale
import kotlin.math.roundToInt

/** 面板打开期间画质增强状态轮询间隔 */
private const val STATUS_REFRESH_INTERVAL_MS = 500L

@Composable
private fun picturePresetLabel(preset: PicturePreset): String = stringResource(
    when (preset) {
        PicturePreset.Original -> uiR.string.picture_preset_original
        PicturePreset.Natural -> uiR.string.picture_preset_natural
        PicturePreset.Vivid -> uiR.string.picture_preset_vivid
        PicturePreset.Clear -> uiR.string.picture_preset_clear
        PicturePreset.Bright -> uiR.string.picture_preset_bright
        PicturePreset.Cinema -> uiR.string.picture_preset_cinema
        PicturePreset.Soft -> uiR.string.picture_preset_soft
        PicturePreset.Warm -> uiR.string.picture_preset_warm
        PicturePreset.Cool -> uiR.string.picture_preset_cool
        PicturePreset.Comfort -> uiR.string.picture_preset_comfort
        PicturePreset.Anime -> uiR.string.picture_preset_anime
        PicturePreset.Sport -> uiR.string.picture_preset_sport
        PicturePreset.Game -> uiR.string.picture_preset_game
        PicturePreset.Custom -> uiR.string.picture_preset_custom
    }
)

@Composable
private fun tierLabel(tier: Anime4kTier): String = stringResource(
    when (tier) {
        Anime4kTier.Light -> uiR.string.quality_tier_light
        Anime4kTier.Standard -> uiR.string.quality_tier_standard
        Anime4kTier.High -> uiR.string.quality_tier_high
        Anime4kTier.Ultra -> uiR.string.quality_tier_ultra
        Anime4kTier.UpscaleOnly -> uiR.string.quality_tier_upscale_only
    }
)

/** 软解导致画面调节不可用时的置灰透明度 */
private const val SOFT_DECODE_ALPHA = 0.4f

/** 画面预设网格列数：自定义项与预设同网格排布，避免出现尺寸不一致的独立按钮 */
private const val PRESET_COLUMNS = 7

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
    private var currentPreset by mutableStateOf(Anime4kSettings.currentPreset(context))
    private var scaleMode by mutableStateOf(PictureScaleSettings.current())
    private var anime4kEnabled by mutableStateOf(Anime4kSettings.isEnabledPref(context))
    private var deblur by mutableStateOf(Anime4kSettings.isDeblurPref(context))
    private var tier by mutableStateOf(Anime4kTier.current(context))
    private var softDecode by mutableStateOf(false)
    private var hdrSource by mutableStateOf(false)
    private var hdrAllow by mutableStateOf(Anime4kSettings.isHdrAllowPref(context))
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
        val shape = RoundedCornerShape(polarisVs(20))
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
        // 子弹窗（如画面自定义调节）显示期间本窗口失焦，关闭后焦点会被复位到第一个分类，
        // 重新获焦时主动回到当前分类，避免用户还要重新导航
        DisposableEffect(Unit) {
            val listener = ViewTreeObserver.OnWindowFocusChangeListener { hasFocus ->
                if (hasFocus) runCatching { categoryRequesters[page].requestFocus() }
            }
            view.viewTreeObserver.addOnWindowFocusChangeListener(listener)
            onDispose {
                runCatching { view.viewTreeObserver.removeOnWindowFocusChangeListener(listener) }
            }
        }
        LaunchedEffect(Unit) {
            while (true) {
                updateEffectStatus()
                delay(STATUS_REFRESH_INTERVAL_MS)
            }
        }

        Box(
            Modifier
                .fillMaxSize()
                .padding(
                    top = polarisVs(24),
                    bottom = polarisVs(24),
                    end = polarisVs(24),
                ),
            contentAlignment = Alignment.CenterEnd,
        ) {
            Surface(
                modifier = Modifier
                    .fillMaxHeight()
                    .width(polarisVs(560))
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
                Column(Modifier.padding(polarisVs(16))) {
                    Box(
                        modifier = Modifier.fillMaxWidth().height(polarisVs(44)),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = stringResource(uiR.string.act_settings),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                    Spacer(Modifier.height(polarisVs(8)))
                    Row(Modifier.fillMaxWidth().weight(1f)) {
                        // 分类栏随字号档位加宽：分类名（如「画面设置」）在放大档位下不被挤压换行
                        Column(
                            modifier = Modifier
                                .width(polarisVs(150) * AppTextScale.scale)
                                .fillMaxHeight(),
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
                    // 聚焦底色由本组件自行绘制，关闭统一底色避免双层提亮
                    focusBackground = Color.Transparent,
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
                PolarisThinSlider(
                    value = speedIndex.toFloat(),
                    valueRange = 0f..speedOptions.lastIndex.toFloat(),
                    onValueChange = { applySpeed(it.roundToInt()) },
                    steps = (speedOptions.lastIndex - 1).coerceAtLeast(0),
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
                // 当前实际解码方式紧跟在解码模式下方，与该项上下对应
                Text(
                    text = decodeCurrentText,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(start = polarisVs(20), top = polarisVs(2)),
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
            PolarisToast.makeText(context, uiR.string.player_decode_mode_restart_tip, Toast.LENGTH_SHORT).show()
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
            PolarisToast.makeText(
                context,
                uiR.string.media_audio_passthrough_restart_tip,
                Toast.LENGTH_SHORT,
            ).show()
        }.show()
    }

    // ==================== 画面 ====================

    @Composable
    private fun PicturePage() {
        // 软解与 HDR 片源均不经过效果链，画面页整体不可用
        val unavailable = softDecode || hdrSource
        val dim = if (unavailable) SOFT_DECODE_ALPHA else 1f
        // 档位与去模糊属于 Anime4K 增强链，增强关闭时同样置灰
        val enhanceDim = if (anime4kEnabled && !unavailable) 1f else SOFT_DECODE_ALPHA
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            verticalArrangement = Arrangement.spacedBy(polarisVs(5)),
        ) {
            // 直出（10bit HDR 摘链、软解直写）没有 GL 链，按钮保留但置灰，点击提示原因
            item {
                GroupCard(stringResource(uiR.string.picture_scale_group)) {
                    Row(
                        modifier = Modifier.fillMaxWidth().height(polarisVs(30)),
                        horizontalArrangement = Arrangement.spacedBy(polarisVs(5)),
                    ) {
                        PictureScaleMode.entries.forEach { item ->
                            OptionButton(
                                text = stringResource(scaleLabel(item)),
                                selected = scaleMode == item,
                                dimmed = !PictureScaleAvailability.available,
                                modifier = Modifier.weight(1f).fillMaxHeight(),
                                onClick = {
                                    if (!PictureScaleAvailability.available) {
                                        PolarisToast.makeText(
                                            context,
                                            uiR.string.picture_scale_unavailable,
                                            Toast.LENGTH_SHORT
                                        ).show()
                                        return@OptionButton
                                    }
                                    if (scaleMode == item) return@OptionButton
                                    scaleMode = item
                                    host.videoView.setPictureScaleMode(item)
                                },
                            )
                        }
                    }
                }
            }
            item {
                GroupCard(stringResource(uiR.string.player_preset)) {
                    // 自定义与预设同网格排布：单独成行会出现宽度、高度都不一致的按钮
                    val presets = PicturePreset.entries.filter { it != PicturePreset.Custom } +
                        PicturePreset.Custom
                    presets.chunked(PRESET_COLUMNS).forEach { row ->
                        Row(
                            modifier = Modifier.fillMaxWidth().height(polarisVs(30)),
                            horizontalArrangement = Arrangement.spacedBy(polarisVs(5)),
                        ) {
                            row.forEach { preset ->
                                OptionButton(
                                    text = picturePresetLabel(preset),
                                    selected = currentPreset == preset,
                                    modifier = Modifier.weight(1f).fillMaxHeight().alpha(dim),
                                    onClick = {
                                        if (blockedByPicture()) return@OptionButton
                                        if (preset == PicturePreset.Custom) {
                                            PictureCustomDialog(host) {
                                                currentPreset = PicturePreset.Custom
                                            }.show()
                                            return@OptionButton
                                        }
                                        Anime4kSettings.applyPreset(context, preset)
                                        currentPreset = preset
                                        // 参数逐帧读取，播放中下一帧生效；暂停时靠微 seek 重绘一帧
                                        Anime4kEffects.applyTo(host.videoView)
                                    },
                                )
                            }
                            // 末行不足一列时补位，保证格子宽度与上一行一致
                            repeat(PRESET_COLUMNS - row.size) {
                                Spacer(Modifier.weight(1f))
                            }
                        }
                    }
                }
            }
            item {
                GroupCard(stringResource(uiR.string.quality_group_enhance)) {
                    SettingRow(
                        label = stringResource(uiR.string.quality_enable),
                        value = stringResource(
                            if (anime4kEnabled) uiR.string.state_on else uiR.string.state_off
                        ),
                        rowHeight = polarisVs(32),
                        modifier = Modifier.alpha(dim),
                        onClick = {
                            if (blockedByPicture()) return@SettingRow
                            anime4kEnabled = !Anime4kSettings.isEnabledPref(context)
                            Anime4kSettings.setEnabled(context, anime4kEnabled)
                            // 开关改变 pass 结构，必须重建效果链
                            Anime4kEffects.applyTo(host.videoView)
                            updateEffectStatus()
                        },
                    )
                    Text(
                        text = statusText,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    // 档位与去模糊属于增强链的细分设置，收进增强分组内部
                    GroupCard(stringResource(uiR.string.player_tier), nested = true) {
                        Row(
                            modifier = Modifier.fillMaxWidth().height(polarisVs(28)),
                            horizontalArrangement = Arrangement.spacedBy(polarisVs(4)),
                        ) {
                            Anime4kTier.entries.forEach { item ->
                                OptionButton(
                                    text = tierLabel(item),
                                    selected = tier == item,
                                    modifier = Modifier.weight(1f).fillMaxHeight().alpha(enhanceDim),
                                    onClick = {
                                        if (blockedByPicture()) return@OptionButton
                                        if (!anime4kEnabled) {
                                            PolarisToast.makeText(
                                                context,
                                                uiR.string.quality_enable_first,
                                                Toast.LENGTH_SHORT,
                                            ).show()
                                            return@OptionButton
                                        }
                                        Anime4kTier.set(context, item)
                                        Anime4kEffects.applyTo(host.videoView)
                                        tier = item
                                        updateEffectStatus()
                                    },
                                )
                            }
                        }
                        SettingRow(
                            label = stringResource(uiR.string.quality_deblur),
                            value = stringResource(
                                if (deblur) uiR.string.state_on else uiR.string.state_off
                            ),
                            rowHeight = polarisVs(32),
                            modifier = Modifier.alpha(enhanceDim),
                            onClick = {
                                if (blockedByPicture()) return@SettingRow
                                if (!anime4kEnabled) {
                                    PolarisToast.makeText(
                                        context,
                                        uiR.string.quality_enable_first,
                                        Toast.LENGTH_SHORT,
                                    ).show()
                                    return@SettingRow
                                }
                                deblur = !Anime4kSettings.isDeblurPref(context)
                                Anime4kSettings.setDeblur(context, deblur)
                                Anime4kEffects.applyTo(host.videoView)
                                updateEffectStatus()
                            },
                        )
                    }
                }
            }
            item {
                GroupCard(stringResource(uiR.string.quality_group_hdr)) {
                    CheckRow(
                        label = stringResource(uiR.string.quality_hdr_allow),
                        checked = hdrAllow,
                        onClick = {
                            hdrAllow = !Anime4kSettings.isHdrAllowPref(context)
                            Anime4kSettings.setHdrAllow(context, hdrAllow)
                            // 直出与 GL 管线无法在运行中互换，切换后重建内核恢复播放位置
                            host.videoView.syncHdrEffectSetting()
                            updateEffectStatus()
                        },
                    )
                    Text(
                        text = stringResource(uiR.string.quality_hdr_allow_desc),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            item {
                Text(
                    text = stringResource(uiR.string.quality_picture_desc),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }

    private fun scaleLabel(mode: PictureScaleMode): Int = when (mode) {
        PictureScaleMode.Fit -> uiR.string.picture_scale_fit
        PictureScaleMode.Crop -> uiR.string.picture_scale_crop
        PictureScaleMode.Stretch -> uiR.string.picture_scale_stretch
        PictureScaleMode.Original -> uiR.string.picture_scale_original
    }

    /** 软解与 HDR 片源均不经过效果链，画面处理不可用 */
    private fun blockedByPicture(): Boolean {
        if (softDecode) {
            PolarisToast.makeText(context, uiR.string.quality_soft_decode_tip, Toast.LENGTH_SHORT).show()
            return true
        }
        if (hdrSource) {
            PolarisToast.makeText(context, uiR.string.quality_hdr_source_tip, Toast.LENGTH_SHORT).show()
            return true
        }
        return false
    }

    /**
     * 刷新增强实际生效状态：着色器编译与首帧绘制在 GL 线程异步完成，
     * 面板打开期间轮询直到状态自动翻转。
     */
    private fun updateEffectStatus() {
        val soft = Anime4kStatus.isSoftVideoRenderer(host.videoView.exoPlayer)
        softDecode = soft
        hdrSource = Anime4kStatus.isHdrSource()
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
        hdrAllow = Anime4kSettings.isHdrAllowPref(context)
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

    /** 交互控件底色：聚焦优先，其次选中态，常态为玻璃底 */
    @Composable
    private fun rowBackground(focused: Boolean, selected: Boolean = false): Color = when {
        focused -> MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)
        selected -> MaterialTheme.colorScheme.primary.copy(alpha = 0.22f)
        else -> MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)
    }

    /**
     * 功能分组：线框包裹，标题位于框内左上角，同类控件在视觉上自成一块。
     * [nested] 用于分组内部的子分区（如增强档位），线框与留白更轻，避免与外层分组同层次。
     */
    @Composable
    private fun GroupCard(
        title: String,
        nested: Boolean = false,
        content: @Composable ColumnScope.() -> Unit,
    ) {
        val shape = RoundedCornerShape(if (nested) 10.dp else 12.dp)
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .border(
                    1.dp,
                    MaterialTheme.colorScheme.outline.copy(alpha = if (nested) 0.22f else 0.35f),
                    shape,
                )
                .clip(shape)
                .padding(
                    horizontal = polarisVs(if (nested) 10 else 12),
                    vertical = polarisVs(if (nested) 6 else 8),
                ),
            verticalArrangement = Arrangement.spacedBy(polarisVs(if (nested) 4 else 5)),
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            content()
        }
    }

    /** 勾选行：左侧方框显示勾选态，用于开关语义弱于“允许/禁止”的可选项 */
    @Composable
    private fun CheckRow(
        label: String,
        checked: Boolean,
        modifier: Modifier = Modifier,
        onClick: () -> Unit,
    ) {
        val shape = RoundedCornerShape(10.dp)
        val boxShape = RoundedCornerShape(4.dp)
        var focused by remember { mutableStateOf(false) }
        val background = rowBackground(focused)
        Row(
            modifier = modifier
                .fillMaxWidth()
                .height(polarisVs(32))
                .clip(shape)
                .background(background, shape)
                .onFocusChanged { focused = it.isFocused }
                .polarisFocus(
                    shape = shape,
                    scale = 1f,
                    // 聚焦底色由本组件自行绘制，关闭统一底色避免双层提亮
                    focusBackground = Color.Transparent,
                    onClick = onClick,
                )
                .padding(horizontal = polarisVs(20)),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .size(polarisVs(20))
                    .clip(boxShape)
                    .background(
                        if (checked) MaterialTheme.colorScheme.primary
                        else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f),
                        boxShape,
                    )
                    .border(
                        1.dp,
                        if (checked) MaterialTheme.colorScheme.primary
                        else MaterialTheme.colorScheme.onSurfaceVariant,
                        boxShape,
                    ),
                contentAlignment = Alignment.Center,
            ) {
                if (checked) {
                    Text(
                        text = "✓",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onPrimary,
                    )
                }
            }
            Spacer(Modifier.width(polarisVs(12)))
            Text(
                text = label,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )
        }
    }

    /** 功能行：左标签 + 右侧值，默认行高 vs_50，可由调用方按分组密度覆盖 */
    @Composable
    private fun SettingRow(
        label: String,
        value: String = "",
        modifier: Modifier = Modifier,
        rowHeight: Dp? = null,
        onClick: () -> Unit,
    ) {
        val shape = RoundedCornerShape(10.dp)
        var focused by remember { mutableStateOf(false) }
        // 常态只有玻璃底，聚焦时叠加主题色底 + 单层白描边
        val background = rowBackground(focused)
        Box(
            modifier = modifier
                .fillMaxWidth()
                .height(rowHeight ?: polarisVs(50))
                .clip(shape)
                .background(background, shape)
                .onFocusChanged { focused = it.isFocused }
                .polarisFocus(
                    shape = shape,
                    scale = 1f,
                    // 聚焦底色由本组件自行绘制，关闭统一底色避免双层提亮
                    focusBackground = Color.Transparent,
                    onClick = onClick,
                )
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
        dimmed: Boolean = false,
        onClick: () -> Unit,
    ) {
        val shape = RoundedCornerShape(8.dp)
        var focused by remember { mutableStateOf(false) }
        // 选中态只换背景，聚焦时主题色更浓 + 单层白描边，避免红框与白框叠加
        val background = if (dimmed) {
            rowBackground(false, false).copy(alpha = 0.4f)
        } else {
            rowBackground(focused, selected)
        }
        Box(
            modifier = modifier
                .clip(shape)
                .background(background, shape)
                .onFocusChanged { focused = it.isFocused }
                .polarisFocus(
                    shape = shape,
                    scale = 1f,
                    // 聚焦底色由本组件自行绘制，关闭统一底色避免双层提亮
                    focusBackground = Color.Transparent,
                    onClick = onClick,
                ),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = text,
                style = MaterialTheme.typography.bodySmall,
                fontWeight = if (selected && !dimmed) FontWeight.SemiBold else FontWeight.Normal,
                color = if (dimmed) MaterialTheme.colorScheme.onSurface.copy(alpha = 0.4f)
                else if (selected) MaterialTheme.colorScheme.primary
                else MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
            )
        }
    }

    private fun speedLabel(speed: Float): String =
        String.format(Locale.getDefault(), "x%.2f", speed)
}
