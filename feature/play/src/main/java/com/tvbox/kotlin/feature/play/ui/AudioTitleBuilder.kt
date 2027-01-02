package com.tvbox.kotlin.feature.play.ui

/** 音频模式标题：主标题为曲目名，副标题为专辑/片名（与曲目名不同时非空） */
internal data class AudioTitle(val title: String, val subtitle: String?)

/**
 * 音频模式标题解析。
 *
 * 网盘单曲播放时片名与集名是同一文件（片名可能带扩展名），只显示去扩展名的曲目名；
 * 专辑目录播放时片名为文件夹名，作为副标题与曲目名分层展示，不再用“片名 - 集名”拼接。
 */
internal object AudioTitleBuilder {

    fun build(vodTitle: String?, episodeName: String?, fallback: String): AudioTitle {
        val episode = stripExtension(episodeName.orEmpty().trim())
        val album = stripExtension(vodTitle.orEmpty().trim())
        val song = episode.ifEmpty { album }
        if (song.isEmpty()) return AudioTitle(fallback, null)
        val subtitle = album.takeIf { it.isNotEmpty() && !it.equals(song, ignoreCase = true) }
        return AudioTitle(song, subtitle)
    }

    /** 去掉文件扩展名：仅末尾 1~5 位字母数字视为扩展名，避免误删曲名中的点 */
    private fun stripExtension(name: String): String {
        val dot = name.lastIndexOf('.')
        if (dot <= 0 || dot == name.length - 1) return name
        val ext = name.substring(dot + 1)
        if (ext.length > 5 || !ext.all { it.isLetterOrDigit() }) return name
        return name.substring(0, dot)
    }
}
