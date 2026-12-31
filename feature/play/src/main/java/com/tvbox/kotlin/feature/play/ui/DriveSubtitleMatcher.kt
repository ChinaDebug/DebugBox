package com.tvbox.kotlin.feature.play.ui

import com.tvbox.kotlin.core.common.bean.DrivePlayFile
import java.util.Locale

/**
 * 网盘同目录字幕匹配：视频主名完全相同优先，其次匹配「主名 + 分隔符 + 标签」；
 * 同等级按语言优先级（双语 > 简体 > 繁体 > 英文 > 其他）与文件名稳定排序。
 */
object DriveSubtitleMatcher {

    fun match(videoFileName: String, subtitles: List<DrivePlayFile>): DrivePlayFile? {
        val videoBase = baseName(videoFileName)
        if (videoBase.isEmpty() || subtitles.isEmpty()) return null
        var best: Candidate? = null
        for (sub in subtitles) {
            val subBase = baseName(sub.name)
            if (subBase.isEmpty()) continue
            val suffix = when {
                subBase.equals(videoBase, ignoreCase = true) -> ""
                subBase.startsWith(videoBase, ignoreCase = true) &&
                    subBase.length > videoBase.length &&
                    isSeparator(subBase[videoBase.length]) -> subBase.substring(videoBase.length)
                else -> continue
            }
            val candidate = Candidate(
                file = sub,
                exact = suffix.isEmpty(),
                rank = languageRank(suffix),
                length = sub.name.length,
            )
            if (best == null || compare(candidate, best) < 0) best = candidate
        }
        return best?.file
    }

    private data class Candidate(
        val file: DrivePlayFile,
        val exact: Boolean,
        val rank: Int,
        val length: Int,
    )

    private fun compare(a: Candidate, b: Candidate): Int {
        if (a.exact != b.exact) return if (a.exact) -1 else 1
        if (a.rank != b.rank) return a.rank.compareTo(b.rank)
        if (a.length != b.length) return a.length.compareTo(b.length)
        return a.file.name.compareTo(b.file.name, ignoreCase = true)
    }

    private fun baseName(fileName: String): String = fileName.substringBeforeLast('.')

    private fun isSeparator(ch: Char): Boolean =
        ch == '.' || ch == '_' || ch == '-' || ch == ' ' ||
            ch == '[' || ch == '(' || ch == '【' || ch == '（'

    private fun languageRank(suffix: String): Int {
        val tag = suffix.lowercase(Locale.ROOT)
        return when {
            listOf(
                "chs&eng", "zh-en", "zh_en", "chs_eng", "eng&chs",
                "中英", "双语", "简英", "繁英", "bilingual", "dual",
            ).any { tag.contains(it) } -> 1
            listOf("cht", "zh-tw", "zh_tw", "zh-hk", "zh-hant", "tc", "繁").any { tag.contains(it) } -> 3
            listOf("chs", "chi", "zho", "zh-cn", "zh_cn", "zh-hans", "zh", "sc", "简", "中").any { tag.contains(it) } -> 2
            listOf("eng", "english", "en", "英").any { tag.contains(it) } -> 4
            else -> 5
        }
    }
}
