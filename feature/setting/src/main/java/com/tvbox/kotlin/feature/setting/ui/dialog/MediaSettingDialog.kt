package com.tvbox.kotlin.feature.setting.ui.dialog

import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import com.tvbox.kotlin.core.common.AppConstants
import com.tvbox.kotlin.core.common.util.AppPreferences
import com.tvbox.kotlin.core.player.effect.anime4k.Anime4kSettings
import com.tvbox.kotlin.core.player.effect.anime4k.Anime4kTier
import com.tvbox.kotlin.core.spider.ApiConfig
import com.tvbox.kotlin.core.ui.R as uiR
import com.tvbox.kotlin.core.ui.dialog.SelectDialog
import com.tvbox.kotlin.core.ui.dialog.compose.PolarisComposeDialog
import com.tvbox.kotlin.core.ui.dialog.compose.PolarisDialogCard
import com.tvbox.kotlin.core.ui.dialog.compose.PolarisDialogOption
import com.tvbox.kotlin.core.ui.dialog.compose.PolarisDialogSettingRow
import com.tvbox.kotlin.core.ui.dialog.compose.PolarisDialogTitle
import com.tvbox.kotlin.core.ui.dialog.compose.polarisVs
import com.tvbox.kotlin.core.ui.setting.PlaybackSettings
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * 播放器设置对话框（Compose 版）。
 * 左栏分类（通用/MEDIA3），右栏展示对应设置项，点击弹窗修改。
 * 尺寸同 dialog_media_setting（vs_700 宽，列表最大高 vs_250）。
 */
class MediaSettingDialog(
    context: Context,
    private val apiConfig: ApiConfig,
) : PolarisComposeDialog(context) {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val appPreferences = AppPreferences.getShared(context)

    private var categoryIndex by mutableStateOf(0)
    /** 设置值变更后自增，驱动右侧列表重组读取最新值 */
    private var refreshTick by mutableIntStateOf(0)

    /** 设置项：名称 + 当前值 + 点击行为 */
    private inner class SettingItem(
        val name: String,
        val value: () -> String,
        val onClick: () -> Unit,
    )

    private val categories by lazy {
        listOf(context.getString(uiR.string.media_category_general), "MEDIA3")
    }

    private fun vodPreferredNames(): List<String> =
        listOf("Media3", "MXPlayer", "ReexPlayer", "Kodi")

    /** 存储值 → 选项下标：历史 0/1/2 归一为 0(Media3)，3/4/5 顺延为 1/2/3 */
    private fun storedToVodOption(stored: Int): Int = when {
        stored in 0..2 -> 0
        else -> (stored - 2).coerceIn(1, vodPreferredNames().lastIndex)
    }

    /** 选项下标 → 存储值：Media3 写 2，其余按内核档 3/4/5 写入 */
    private fun vodOptionToStored(pos: Int): Int = pos + 2

    private fun generalItems(): List<SettingItem> = listOf(
        SettingItem(context.getString(uiR.string.media_vod_player_preferred), {
            vodPreferredNames()[storedToVodOption(
                appPreferences.getInt(AppConstants.VOD_PLAYER_PREFERRED, 0)
            )]
        }) {
            val current = storedToVodOption(
                appPreferences.getInt(AppConstants.VOD_PLAYER_PREFERRED, 0)
            )
            showSelect(
                context.getString(uiR.string.media_select_player),
                vodPreferredNames(),
                current,
            ) { pos ->
                scope.launch { appPreferences.put(AppConstants.VOD_PLAYER_PREFERRED, vodOptionToStored(pos)) }
                refreshTick++
            }
        },
        SettingItem(context.getString(uiR.string.media_render_mode), {
            if (appPreferences.getInt(AppConstants.PLAY_RENDER, 1) == 0) "TextureView" else "SurfaceView"
        }) {
            showSelect(
                context.getString(uiR.string.media_select_render),
                listOf("TextureView", "SurfaceView"),
                appPreferences.getInt(AppConstants.PLAY_RENDER, 1),
            ) { pos ->
                scope.launch { appPreferences.put(AppConstants.PLAY_RENDER, pos) }
                refreshTick++
            }
        },
    )

    /** Media3 解码模式等设置项：0=硬解优先、1=软解优先、2=仅硬解、3=仅软解 */
    private fun buildMedia3Items(): List<SettingItem> {
        val items = mutableListOf<SettingItem>()
        items.add(SettingItem(context.getString(uiR.string.media_decode_mode), {
            PlaybackSettings.decodeModeName(context, appPreferences)
        }) {
            showSelect(
                context.getString(uiR.string.media_select_decode),
                PlaybackSettings.decodeModeNames(context),
                PlaybackSettings.decodeMode(appPreferences),
            ) { pos ->
                PlaybackSettings.saveDecodeMode(appPreferences, pos)
                refreshTick++
            }
        })
        items.add(SettingItem(context.getString(uiR.string.media_audio_passthrough), {
            context.getString(
                if (PlaybackSettings.audioPassthrough(appPreferences)) uiR.string.state_on
                else uiR.string.state_off
            )
        }) {
            val current = if (PlaybackSettings.audioPassthrough(appPreferences)) 1 else 0
            showSelect(
                context.getString(uiR.string.media_select_audio_passthrough),
                PlaybackSettings.audioPassthroughNames(context),
                current,
            ) { pos ->
                PlaybackSettings.saveAudioPassthrough(appPreferences, pos == 1)
                Toast.makeText(
                    context,
                    uiR.string.media_audio_passthrough_restart_tip,
                    Toast.LENGTH_SHORT,
                ).show()
                refreshTick++
            }
        })
        items.add(SettingItem("Anime4K 画质增强", {
            if (Anime4kSettings.isEnabledPref(context)) "开启" else "关闭"
        }) {
            val options = listOf("关闭", "开启")
            showSelect(
                "Anime4K 画质增强",
                options,
                if (Anime4kSettings.isEnabledPref(context)) 1 else 0,
            ) { pos ->
                Anime4kSettings.setEnabled(context, pos == 1)
                refreshTick++
            }
        })
        items.add(SettingItem("Anime4K 档位", {
            Anime4kTier.current(context).label
        }) {
            val tiers = Anime4kTier.entries
            showSelect(
                "Anime4K 档位",
                tiers.map { it.label },
                tiers.indexOf(Anime4kTier.current(context)).coerceAtLeast(0),
            ) { pos ->
                Anime4kTier.set(context, tiers[pos])
                refreshTick++
            }
        })
        items.add(SettingItem("Anime4K 去模糊", {
            if (Anime4kSettings.isDeblurPref(context)) "开启" else "关闭"
        }) {
            val options = listOf("关闭", "开启")
            showSelect(
                "Anime4K 去模糊",
                options,
                if (Anime4kSettings.isDeblurPref(context)) 1 else 0,
            ) { pos ->
                Anime4kSettings.setDeblur(context, pos == 1)
                refreshTick++
            }
        })
        return items
    }

    private fun contentItems(category: String): List<SettingItem> = when (category) {
        context.getString(uiR.string.media_category_general) -> generalItems()
        "MEDIA3" -> buildMedia3Items()
        else -> emptyList()
    }

    init {
        setDialogContent {
            val leftRequester = remember { FocusRequester() }
            LaunchedEffect(Unit) { runCatching { leftRequester.requestFocus() } }
            PolarisDialogCard(maxWidth = polarisVs(700), contentPadding = polarisVs(20)) {
                PolarisDialogTitle(context.getString(uiR.string.dia_media_setting_title))
                Spacer(Modifier.height(polarisVs(10)))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = polarisVs(300)),
                ) {
                    // 左栏分类
                    Column(
                        modifier = Modifier
                            .width(polarisVs(200))
                            .heightIn(max = polarisVs(250))
                            .verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(polarisVs(10)),
                    ) {
                        categories.forEachIndexed { index, name ->
                            PolarisDialogOption(
                                text = name,
                                selected = index == categoryIndex,
                                focusRequester = if (index == 0) leftRequester else null,
                                onClick = { categoryIndex = index },
                            )
                        }
                    }
                    Spacer(Modifier.width(polarisVs(20)))
                    // 右栏设置项：refreshTick 参与读取以触发重组
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(max = polarisVs(250))
                            .verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(polarisVs(10)),
                    ) {
                        // refreshTick 参与 remember key：设置值变更后重新构建列表读取最新值
                        val items = remember(refreshTick, categoryIndex) {
                            contentItems(categories[categoryIndex])
                        }
                        items.forEach { item ->
                            PolarisDialogSettingRow(
                                label = item.name,
                                value = item.value(),
                            ) { item.onClick() }
                        }
                    }
                }
            }
        }
    }

    private fun showSelect(title: String, items: List<String>, current: Int, onSelect: (Int) -> Unit) {
        SelectDialog(context, title, items, { it }, 1, current) { _, pos -> onSelect(pos) }.show()
    }
}
