package com.tvbox.kotlin.feature.drive.ui

import com.tvbox.kotlin.core.common.bean.DriveFolderFile
import com.tvbox.kotlin.core.common.bean.DrivePlayFile
import com.tvbox.kotlin.core.common.bean.DrivePlaySession
import com.tvbox.kotlin.core.common.bean.EpisodeNumberUtils
import com.tvbox.kotlin.core.common.bean.VodInfo
import com.tvbox.kotlin.core.common.util.StorageDriveType
import java.util.Locale

/** 网盘播放所需的剧集与字幕数据 */
data class DrivePlayData(
    val vodInfo: VodInfo,
    val session: DrivePlaySession,
)

/**
 * 网盘目录选集构造：仅收录可播放文件并按自然序排列；
 * 能解析集数的按片名前缀分组，无法解析时仅返回当前文件，避免混合目录误判。
 */
object DrivePlaylistBuilder {

    private val SUBTITLE_EXTS = setOf("SRT", "ASS", "SSA", "VTT")

    private val EPISODE_PATTERNS = listOf(
        Regex("第[\\d零一二两三四五六七八九十百千万]+[集话章节回期]"),
        Regex("(?i)S\\d+E\\d+"),
        Regex("(?i)EP?\\d+"),
        Regex("(?i)Vol(?:ume)?\\.?\\s*\\d+"),
        Regex("[_\\-.\\s]\\d+"),
        Regex("[（(\\[【]\\s*\\d+\\s*[)）\\]】]"),
        Regex("^\\d+"),
    )

    private const val FLAG = "网盘"

    private fun isSubtitleFile(file: DriveFolderFile): Boolean {
        val ext = file.fileType?.uppercase(Locale.ROOT) ?: return false
        return file.isFile && SUBTITLE_EXTS.contains(ext)
    }

    /** 构造当前文件的播放剧集与字幕会话，目录/文件信息不完整时返回 null */
    fun buildPlayData(
        current: DriveFolderFile,
        folderName: String?,
        dirFiles: List<DriveFolderFile>,
        driveRoot: DriveFolderFile,
    ): DrivePlayData? {
        val currentName = current.name?.takeIf { it.isNotEmpty() } ?: return null
        val driveData = driveRoot.getDriveData() ?: return null
        val playlist = buildEpisodes(dirFiles, current)
        val currentIndex = playlist.indexOfFirst { it.name == currentName }
        if (currentIndex < 0) return null

        val displayNames = playlist.map { displayName(it.name.orEmpty()) }
        val uniqueDisplayNames = displayNames.toSet().size == displayNames.size
        val seriesList = ArrayList<VodInfo.VodSeries>(playlist.size)
        playlist.forEachIndexed { index, file ->
            val seriesName = if (uniqueDisplayNames) displayNames[index] else file.name.orEmpty()
            // url 保存稳定的文件标识，切集时再按标识解析当前有效直链
            seriesList.add(VodInfo.VodSeries(seriesName, file.name))
        }
        val folderPath = current.getAccessingPath().toList()
        val vodInfo = VodInfo().apply {
            id = "drive:${driveData.id}:${folderPath.joinToString("/")}"
            name = folderName?.takeIf { it.isNotBlank() } ?: current.name
            seriesFlags = arrayListOf(VodInfo.VodSeriesFlag(FLAG).apply { selected = true })
            seriesMap = LinkedHashMap<String, List<VodInfo.VodSeries>>().apply { put(FLAG, seriesList) }
            playFlag = FLAG
            playEpisodeIndex = currentIndex
            playEpisodeName = seriesList.getOrNull(currentIndex)?.name.orEmpty()
            totalEpisodes = seriesList.size
        }
        val session = DrivePlaySession(
            drive = DriveFolderFile.DriveInfo(
                id = driveData.id,
                name = driveData.name,
                type = driveData.type,
                configJson = driveData.configJson,
            ),
            folderPath = folderPath,
            episodes = playlist.map {
                DrivePlayFile(it.name.orEmpty(), it.fileType, it.fileUrl)
            },
            subtitles = dirFiles.filter { isSubtitleFile(it) }
                .map { DrivePlayFile(it.name.orEmpty(), it.fileType, it.fileUrl) },
        )
        return DrivePlayData(vodInfo, session)
    }

    /** 过滤可播放文件并按自然顺序生成剧集列表 */
    private fun buildEpisodes(files: List<DriveFolderFile>, current: DriveFolderFile): List<DriveFolderFile> {
        val playable = files.filter {
            it.isFile && !it.name.isNullOrEmpty() && StorageDriveType.isPlayableType(it.fileType)
        }.distinctBy { it.name }
        if (playable.isEmpty()) return listOf(current)
        val currentBase = baseName(current.name.orEmpty())
        val currentNumber = EpisodeNumberUtils.extractNumber(currentBase)
        val key = prefix(currentBase)
        // 只对片名前缀之后的部分判断预告/花絮等关键字，避免片名本身含 sp/ova 被误判
        if (currentNumber <= 0 || EpisodeNumberUtils.isNoise(currentBase.substring(key.length))) {
            return listOf(current)
        }
        val groups = playable.mapNotNull { file ->
            val base = baseName(file.name.orEmpty())
            val number = EpisodeNumberUtils.extractNumber(base)
            if (number <= 0) null else EpisodeEntry(file, base, number, prefix(base))
        }
        val group = groups.filter {
            it.prefix == key && !EpisodeNumberUtils.isNoise(it.baseName.substring(it.prefix.length))
        }
        if (group.isEmpty()) return listOf(current)
        val sorted = group.sortedWith { a, b ->
            val byNumber = a.number.compareTo(b.number)
            if (byNumber != 0) byNumber
            else naturalCompare(a.file.name.orEmpty(), b.file.name.orEmpty())
        }.map { it.file }
        return if (sorted.any { it.name == current.name }) sorted else listOf(current)
    }

    private data class EpisodeEntry(
        val file: DriveFolderFile,
        val baseName: String,
        val number: Int,
        val prefix: String,
    )

    private fun baseName(name: String): String = name.substringBeforeLast('.')

    private fun displayName(name: String): String = name.substringBeforeLast('.').ifEmpty { name }

    /** 集数标记之前的部分作为片名前缀，用于区分同目录的不同影片 */
    private fun prefix(baseName: String): String {
        val match = EPISODE_PATTERNS.asSequence()
            .mapNotNull { it.find(baseName) }
            .minByOrNull { it.range.first }
        val cut = match?.range?.first ?: baseName.length
        return baseName.substring(0, cut)
            .trim { it == ' ' || it == '.' || it == '_' || it == '-' || it == '[' || it == '(' || it == '（' || it == '【' }
            .lowercase(Locale.ROOT)
    }

    /** 自然序比较：数字段按数值比较，避免第 10 集排在 2 前面 */
    private fun naturalCompare(a: String, b: String): Int {
        var i = 0
        var j = 0
        while (i < a.length && j < b.length) {
            val ca = a[i]
            val cb = b[j]
            if (ca.isDigit() && cb.isDigit()) {
                var ni = i
                while (ni < a.length && a[ni].isDigit()) ni++
                var nj = j
                while (nj < b.length && b[nj].isDigit()) nj++
                val na = a.substring(i, ni).trimStart('0').ifEmpty { "0" }
                val nb = b.substring(j, nj).trimStart('0').ifEmpty { "0" }
                if (na.length != nb.length) return na.length - nb.length
                val numberCmp = na.compareTo(nb)
                if (numberCmp != 0) return numberCmp
                i = ni
                j = nj
            } else {
                val charCmp = ca.lowercaseChar().compareTo(cb.lowercaseChar())
                if (charCmp != 0) return charCmp
                i++
                j++
            }
        }
        return (a.length - i) - (b.length - j)
    }
}
