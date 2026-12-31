package com.tvbox.kotlin.core.common.util

/** 播放页 Intent 扩展键与播放模式标识，跨模块共享避免硬编码不一致 */
object PlayExtras {

    const val VOD_INFO = "vodInfo"
    const val PLAYER_CFG = "playerCfg"
    const val PLAY_MODE = "playMode"
    const val DRIVE_SESSION = "driveSession"

    /** 网盘临时播放模式：复用选集面板，但不写历史与进度 */
    const val MODE_DRIVE = "drive"
}
