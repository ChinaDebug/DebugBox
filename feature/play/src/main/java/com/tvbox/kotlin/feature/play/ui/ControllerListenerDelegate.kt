package com.tvbox.kotlin.feature.play.ui

import android.content.res.Configuration
import android.widget.Toast
import com.tvbox.kotlin.core.ui.toast.PolarisToast
import com.tvbox.kotlin.core.common.bean.ParseBean
import com.tvbox.kotlin.core.ui.R as uiR

/**
 * 控制栏监听器公共实现，屏蔽 PlayFragment/PlayActivity 的宿主差异。
 *
 * 参数化差异点：
 * - [playSuccessListener]：Fragment 在播放成功/错误/完成时通知详情页，Activity 为 null；
 * - [onEpisodeChanged]：Fragment 切集后通知详情页同步集数，Activity 为 null；
 * - [onSelectEpisodeAction]：两端均打开右侧选集面板，宿主各自提供。
 */
class ControllerListenerDelegate(
    private val host: PlayHost,
    private val danmuController: DanmuController,
    private val subtitleController: SubtitleController,
    private val menuController: PlayerMenuController,
    private val session: PlaySession
) : PlayerVodControlView.VodControlListener {

    /** Activity: 暂停时主动显示右上角暂停条，绕过内核状态回调时序；Fragment 由迷你顶栏负责 */
    var onPauseBarShow: (() -> Unit)? = null

    /** Fragment: 播放成功状态回调（播放/错误/完成时通知宿主详情页）；Activity: null */
    var playSuccessListener: ((Boolean) -> Unit)? = null

    /** Fragment: 切集回调（上一集/下一集/自动连播成功后通知详情页同步集数选中状态）；Activity: null */
    var onEpisodeChanged: ((flag: String, episodeIndex: Int) -> Unit)? = null

    /** 两端：画面右侧长按固定 2 倍速，松手恢复原速 */
    var onScreenLongPressSpeed: (() -> Boolean)? = null
    var onScreenLongPressSpeedRelease: (() -> Unit)? = null

    /** 两端：打开右侧选集面板，返回 false 表示当前无剧集可展示 */
    var onSelectEpisodeAction: (() -> Boolean)? = null

    /** 非解析链路切集（网盘模式）：返回 true 表示已接管，false 走站点默认逻辑 */
    var episodeDelegate: EpisodeDelegate? = null

    interface EpisodeDelegate {
        fun onPlayNext(): Boolean = false
        fun onPlayPrevious(): Boolean = false
        fun onAutoNext(): Boolean = false
        fun onRetry(): Boolean = false
    }

    override fun onPlayPause() {
        if (host.videoView.isPlaying) {
            // 暂停后部分内核立即回收解码器，先取位置避免读取失真
            val position = host.videoView.currentPosition
            host.videoView.pause()
            host.userPaused = true
            // 暂停即持久化进度，避免进程/界面重建时恢复位置落后于周期保存
            val url = session.currentPlayUrl
            if (position > 0 && url.isNotEmpty()) {
                host.viewModel.saveProgress(url, position)
            }
            // 控制器自带的暂停条依赖状态回调时序，部分内核不触发，这里主动补一次
            onPauseBarShow?.invoke()
        } else {
            host.videoView.start()
            host.userPaused = false
        }
    }

    override fun onSeekTo(position: Long) {
        host.videoView.seekTo(position)
        // 拖动/快进快退后立即落进度，避免短时退出丢 seek 结果
        val url = session.currentPlayUrl
        if (url.isNotEmpty()) {
            host.viewModel.saveProgress(url, position)
        }
    }

    override fun onPlayNext() {
        if (episodeDelegate?.onPlayNext() == true) return
        val url = host.viewModel.playNext()
        if (url.isNullOrEmpty()) {
            // 边界提示检测正倒序
            val reverse = host.viewModel.vodInfo.value?.reverseSort == true
            PolarisToast.makeText(
                host.context,
                if (reverse) host.context.getString(uiR.string.ep_bound_reverse_first) else host.context.getString(uiR.string.ep_bound_asc_last),
                Toast.LENGTH_SHORT
            ).show()
        } else {
            // 进度键每集独立（源key+影片id+线路+集id），新集自然恢复自身进度
            session.loadAndPlay(url)
            notifyEpisodeChanged()
        }
    }

    override fun onPlayPrevious() {
        if (episodeDelegate?.onPlayPrevious() == true) return
        val url = host.viewModel.playPrevious()
        if (url.isNullOrEmpty()) {
            // 边界提示检测正倒序
            val reverse = host.viewModel.vodInfo.value?.reverseSort == true
            PolarisToast.makeText(
                host.context,
                if (reverse) host.context.getString(uiR.string.ep_bound_reverse_last) else host.context.getString(uiR.string.ep_bound_asc_first),
                Toast.LENGTH_SHORT
            ).show()
        } else {
            // 进度键每集独立，新集自然恢复自身进度
            session.loadAndPlay(url)
            notifyEpisodeChanged()
        }
    }

    /** 倍速按钮：竖屏弹出独立倍速滑块，横屏打开设置面板的播放页（避免竖屏进入右侧面板） */
    override fun onSpeedClick() {
        if (host.context.resources.configuration.orientation == Configuration.ORIENTATION_PORTRAIT) {
            host.controller.pauseAutoHide()
            PlayerSpeedDialog(host.context, host).apply {
                setOnDismissListener { host.controller.resumeAutoHide() }
            }.show()
        } else {
            openSettingsPanel(0)
        }
    }

    override fun onScreenLongPressSpeed(): Boolean {
        return onScreenLongPressSpeed?.invoke() ?: false
    }

    override fun onScreenLongPressSpeedRelease() {
        onScreenLongPressSpeedRelease?.invoke()
    }

    override fun onPlayerClick() {
        menuController.showPlayerSelectDialog()
    }

    override fun onSubtitleClick() {
        subtitleController.showSubtitleDialog()
    }

    override fun onDanmuClick() {
        danmuController.showDanmuSettingDialog()
    }

    /** 打开右侧设置面板：面板打开期间暂停控制栏自动隐藏，关闭后恢复 */
    override fun onSettingsClick() {
        openSettingsPanel(0)
    }

    /** 打开右侧设置面板并定位到指定分类 */
    private fun openSettingsPanel(page: Int) {
        host.controller.pauseAutoHide()
        val dialog = PlayerSettingsPanelDialog(host.context, host, this, page)
        dialog.setOnDismissListener { host.controller.resumeAutoHide() }
        dialog.show()
    }

    override fun onAudioClick() {
        menuController.showAudioTrackDialog()
    }

    override fun onVideoClick() {
        menuController.showVideoTrackDialog()
    }

    override fun onCastClick() {
        menuController.showCastDialog()
    }

    override fun onOrientationClick() {
        menuController.switchOrientation()
    }

    override fun onRetryClick() {
        if (episodeDelegate?.onRetry() == true) return
        // 播放异常时重试（续播当前地址），正常播放时重播（从头开始）
        if (host.viewModel.playState.value == PlayState.ERROR) {
            session.retry()
        } else {
            session.replay()
        }
    }

    override fun onSelectEpisode(): Boolean = onSelectEpisodeAction?.invoke() ?: false

    override fun onParseChanged(parse: ParseBean) {
        host.viewModel.changeParse(parse)
    }

    override fun onBackPressed(): Boolean = false

    override fun onPrepared() {
        subtitleController.initSubtitle()
        menuController.updateResolution()
        // 刷新控制栏音轨/视轨图标：仅对应轨道多于 1 条时显示，单轨道隐藏；
        // 杜比双层 MKV 合并后视轨数为 1，不显示视轨图标
        menuController.refreshTrackIcons()
        // 恢复记忆的音轨：重新播放同一集自动沿用上次选择的音轨（无记忆/记忆失效保持默认）
        PlayerMenuHelper.loadDefaultTrack(host.context, host.videoView, host.viewModel.getProgressKey())
    }

    override fun onPlaying() {
        // 播放成功，取消超时检测
        session.cancelBackupSwitchCheck()
        // 直接隐藏加载提示（不走 StateFlow：playState 重复为 PLAYING 时 StateFlow 不发射，
        // 换线路/换集后会残留"正在加载"转圈）
        host.hideTip()
        // 已恢复播放，清除手动暂停标记
        host.userPaused = false
        host.viewModel.updatePlayState(PlayState.PLAYING)
        // 视频真正播放后才加载弹幕，避免弹幕加载影响视频；自动加载不弹"请稍等"提示
        danmuController.loadDanmuWhenPlaying(showToast = false)
        // 解析来源提示：仅真正播放成功后提示，播放失败不提示（避免误报）
        session.consumeParseSource()?.let {
            PolarisToast.makeText(host.context, host.context.getString(uiR.string.play_parse_from_fmt, it), Toast.LENGTH_SHORT).show()
        }
        // Fragment 通知详情页播放成功
        playSuccessListener?.invoke(true)
    }

    override fun onError(message: String) {
        session.cancelBackupSwitchCheck()
        host.viewModel.updatePlayState(PlayState.ERROR)
        // Fragment 在错误处理前通知详情页（顺序保持一致）
        playSuccessListener?.invoke(false)
        session.handlePlayError(message)
    }

    override fun onCompletion() {
        session.cancelBackupSwitchCheck()
        host.viewModel.updatePlayState(PlayState.COMPLETED)
        playSuccessListener?.invoke(false)
        // 播放完成清除当前集进度缓存：避免下次播放该集恢复临近结尾立即播完切集
        host.viewModel.clearProgress(session.currentPlayUrl)
        // 网盘模式按需重新解析下一集直链，末集返回 false 保持完成态
        if (episodeDelegate?.onAutoNext() == true) return
        // 播放完成自动下一集：进度键每集独立，新集自然恢复自身进度
        val url = host.viewModel.playNext()
        if (!url.isNullOrEmpty()) {
            session.loadAndPlay(url)
            notifyEpisodeChanged()
        }
    }

    /** 切集成功后通知宿主（详情页）同步集数选中状态 */
    private fun notifyEpisodeChanged() {
        val info = host.viewModel.vodInfo.value ?: return
        val flag = info.playFlag ?: return
        onEpisodeChanged?.invoke(flag, info.playEpisodeIndex)
    }
}
