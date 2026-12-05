package com.tvbox.kotlin.core.ui.setting

import android.content.Context
import com.tvbox.kotlin.core.common.AppConstants
import com.tvbox.kotlin.core.common.util.AppPreferences
import com.tvbox.kotlin.core.ui.R

/**
 * 播放内核设置的共享定义。
 *
 * App 设置页与播放器右侧设置面板共用同一份选项、默认值与读写逻辑，
 * 避免两处各自维护导致选项顺序或默认值漂移。
 */
object PlaybackSettings {

    /** Media3 解码模式：0 硬解优先、1 软解优先、2 仅硬解、3 仅软解 */
    private val decodeModeRes = listOf(
        R.string.media_decode_hard,
        R.string.media_decode_soft,
        R.string.media_decode_hard_only,
        R.string.media_decode_soft_only
    )

    private const val DECODE_MODE_DEFAULT = 0

    fun decodeModeNames(context: Context): List<String> = decodeModeRes.map(context::getString)

    /** 当前解码模式下标（越界值归一为 0） */
    fun decodeMode(prefs: AppPreferences): Int =
        prefs.getInt(AppConstants.MEDIA3_RENDERER_MODE, DECODE_MODE_DEFAULT)
            .coerceIn(0, decodeModeRes.lastIndex)

    fun decodeModeName(context: Context, prefs: AppPreferences): String =
        context.getString(decodeModeRes[decodeMode(prefs)])

    fun saveDecodeMode(prefs: AppPreferences, position: Int) {
        prefs.putSync(AppConstants.MEDIA3_RENDERER_MODE, position.coerceIn(0, decodeModeRes.lastIndex))
    }

    /** 音频透传：压缩音轨直出 HDMI/SPDIF 外接解码设备，默认关闭 */
    private const val AUDIO_PASSTHROUGH_DEFAULT = false

    fun audioPassthroughNames(context: Context): List<String> =
        listOf(context.getString(R.string.state_off), context.getString(R.string.state_on))

    fun audioPassthrough(prefs: AppPreferences): Boolean =
        prefs.getBoolean(AppConstants.AUDIO_PASSTHROUGH, AUDIO_PASSTHROUGH_DEFAULT)

    fun saveAudioPassthrough(prefs: AppPreferences, enabled: Boolean) {
        prefs.putSync(AppConstants.AUDIO_PASSTHROUGH, enabled)
    }
}
