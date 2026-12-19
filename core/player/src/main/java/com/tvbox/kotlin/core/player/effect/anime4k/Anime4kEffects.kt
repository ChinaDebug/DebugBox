package com.tvbox.kotlin.core.player.effect.anime4k

import android.content.Context
import androidx.media3.common.Effect
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import com.tvbox.kotlin.core.player.MyVideoView
import com.tvbox.kotlin.core.player.PictureScaleSettings

/**
 * 视频效果入口：按偏好构建 Media3 视频效果链，色彩、超分、画面比例各占一段。
 *
 * 效果链常驻且始终非空：Media3 在“零拷贝直出”与“GL 后处理”之间运行时切换会重建
 * 视频输出，SurfaceView 上会出现黑屏甚至卡死，因此不再提供该切换。
 * 常驻后画面参数由 shader 逐帧读取，播放中调整即时生效；只有超分档位变化才重新下发效果。
 * 原画（无调色、无增强）仍走一次极轻的直通采样，开销远低于任何实际滤镜。
 * 画面比例效果固定在链尾，先于 Media3 末端的等比缩放完成裁切或拉伸。
 */
object Anime4kEffects {

    fun build(context: Context): List<Effect> {
        Anime4kSettings.load(context)
        PictureScaleSettings.load(context)
        val effects = ArrayList<Effect>(3)
        effects.add(PictureColorEffect())
        effects.add(Anime4kEffect().apply { tier = activeTier(context) })
        // 裁切与拉伸需先于 Media3 末端的等比缩放，固定在链尾
        effects.add(PictureScaleEffect())
        if (!Anime4kSettings.enabled()) Anime4kStatus.onDisabled()
        return effects
    }

    /** 当前应执行的 Anime4K 档位：增强关闭时返回 null，链中该段直通 */
    private fun activeTier(context: Context): Anime4kTier? =
        if (Anime4kSettings.enabled()) Anime4kTier.current(context) else null

    /**
     * 刷新画面参数与超分档位。
     *
     * 画面参数全部由 shader 逐帧读取，无需重建；只有档位变化（含开关增强）需要重新
     * 下发效果链，因为效果程序在 configure 阶段按档位编译。
     */
    fun applyTo(videoView: MyVideoView) {
        Anime4kSettings.load(videoView.context)
        val tier = activeTier(videoView.context)
        val player = videoView.exoPlayer
        val currentTier = videoView.videoEffects
            .filterIsInstance<Anime4kEffect>()
            .firstOrNull()
            ?.tier
        if (player != null && currentTier != tier) {
            // 非空到非空：管线始终是 GL 链，不会退化为直出，安全
            val effects = build(videoView.context)
            videoView.videoEffects = effects
            runCatching { player.setVideoEffects(effects) }
        } else {
            videoView.videoEffects.forEach { effect ->
                if (effect is Anime4kEffect) effect.tier = tier
            }
        }
        refreshPausedFrame(videoView, player)
    }

    /**
     * 暂停态没有新帧进管线，参数变化不会重绘。
     * 这里把位置回退 1ms 再解码一帧，强制走一遍新效果，便于暂停时来回比对；
     * 播放中不打扰（下一帧自然生效）。
     */
    private fun refreshPausedFrame(videoView: MyVideoView, player: ExoPlayer?) {
        if (player == null || videoView.videoEffects.isEmpty()) return
        if (player.isPlaying || player.playbackState != Player.STATE_READY) return
        val position = player.currentPosition
        runCatching { player.seekTo(if (position > 0) position - 1 else 0) }
    }
}
