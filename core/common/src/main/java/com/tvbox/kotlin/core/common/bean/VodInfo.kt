package com.tvbox.kotlin.core.common.bean

import com.google.gson.Gson
import com.tvbox.kotlin.core.common.util.MD5
import com.tvbox.kotlin.core.common.util.RegexUtils
import java.io.Serializable

/** 详情页影片信息 */
class VodInfo : Serializable {
    var last: String? = null
    var id: String? = null
    var tid: Int = 0
    var name: String? = null
    var type: String? = null
    var dt: String? = null
    var pic: String? = null

    var lang: String? = null
    var area: String? = null
    var year: Int = 0
    var state: String? = null
    var note: String? = null
    var actor: String? = null
    var director: String? = null
    var seriesFlags: ArrayList<VodSeriesFlag>? = null
    var seriesMap: LinkedHashMap<String, List<VodSeries>>? = null
    var des: String? = null
    var playFlag: String? = null
    var playIndex: Int = 0
    var playGroup: Int = 0
    var playGroupCount: Int = 0
    var playNote: String = ""
    var sourceKey: String? = null
    var playerCfg: String = ""
    var reverseSort: Boolean = false
    var playEpisodeIndex: Int = 0
    var playEpisodeName: String = ""
    var totalEpisodes: Int = 0

    /** 当前播放进度缓存键（progressKey 或播放地址），随历史记录持久化，删除历史时用于清理进度缓存 */
    var playProgressKey: String = ""

    /** 从 Video 填充字段并构建剧集分组 */
    fun setVideo(video: Movie.Video) {
        last = video.last
        id = video.id
        tid = video.tid
        name = video.name
        type = video.type
        pic = video.pic
        lang = video.lang
        area = video.area
        year = video.year
        state = video.state
        note = video.note
        actor = video.actor
        director = video.director
        des = video.des
        val infoList = video.urlBean?.infoList
        if (!infoList.isNullOrEmpty()) {
            val tempSeriesMap = LinkedHashMap<String, List<VodSeries>>()
            seriesFlags = ArrayList()
            infoList.forEach { urlInfo ->
                val beans = urlInfo.beanList
                if (!beans.isNullOrEmpty()) {
                    val seriesList = beans.map { VodSeries(it.name, it.url) }
                    tempSeriesMap[urlInfo.flag ?: ""] = seriesList
                    seriesFlags!!.add(VodSeriesFlag(urlInfo.flag))
                }
            }
            seriesMap = LinkedHashMap()
            seriesFlags?.forEach { flag ->
                val list = tempSeriesMap[flag.name ?: ""] ?: return@forEach
                val mutable = list.toMutableList()
                if (seriesFlags!!.size <= 3 && isReverse(mutable)) {
                    mutable.reverse()
                }
                seriesMap!![flag.name ?: ""] = mutable
            }
        }
    }

    private fun extractNumber(name: String): Int {
        val matcher = RegexUtils.getPattern("\\d+").matcher(name)
        return if (matcher.find()) matcher.group().toIntOrNull() ?: 0 else 0
    }

    private fun isReverse(list: List<VodSeries>): Boolean {
        if (list.size > 300) return false
        var ascCount = 0
        var descCount = 0
        val limit = minOf(list.size - 1, 6)
        for (i in 0 until limit) {
            val current = extractNumber(list[i].name ?: "")
            val next = extractNumber(list[i + 1].name ?: "")
            if (current < next) {
                ascCount++
                if (ascCount == 2) return false
            } else if (current > next) {
                descCount++
                if (descCount == 2) return true
            }
        }
        return false
    }

    /** 反转所有线路的剧集顺序 */
    fun reverse() {
        val map = seriesMap ?: return
        map.values.forEach { list ->
            if (list is java.util.ArrayList) {
                java.util.Collections.reverse(list)
            }
        }
    }

    /** 当前播放位置的绝对索引 */
    fun getplayIndex(): Int = playGroup * maxOf(playGroupCount, 1) + playIndex

    /** 根据剧集索引更新播放位置 */
    fun updatePlayPositionFromEpisodeIndex() {
        val map = seriesMap ?: return
        val flag = playFlag ?: return
        if (!map.containsKey(flag)) return
        val seriesList = map[flag] ?: return
        if (seriesList.isEmpty()) return
        if (playEpisodeIndex >= 0 && playEpisodeIndex < seriesList.size) {
            playGroup = playEpisodeIndex / maxOf(playGroupCount, 1)
            playIndex = playEpisodeIndex % maxOf(playGroupCount, 1)
        }
    }

    /**
     * 在目标线路中定位与来源集对应的集索引：
     * 优先集名精确匹配，其次集名集数匹配（如「第2集」与「2」），
     * 都匹配不到时按当前展示顺序的视觉位置换算。
     */
    fun findEpisodeIndexInFlag(fromFlag: String?, fromIndex: Int, toFlag: String): Int {
        val map = seriesMap ?: return 0
        val target = map[toFlag] ?: return 0
        if (target.isEmpty()) return 0
        val source = fromFlag?.let { map[it] }
        val sourceTotal = source?.size ?: 0
        val currentName = source?.getOrNull(fromIndex)?.name
        if (!currentName.isNullOrEmpty()) {
            val exact = target.indexOfFirst { it.name == currentName }
            if (exact >= 0) return exact
            val number = EpisodeNumberUtils.extractNumber(currentName)
            if (number > 0) {
                val sourceNoise = EpisodeNumberUtils.isNoise(currentName)
                val numeric = target.indexOfFirst { series ->
                    val targetName = series.name ?: ""
                    EpisodeNumberUtils.extractNumber(targetName) == number &&
                        (sourceNoise || !EpisodeNumberUtils.isNoise(targetName))
                }
                if (numeric >= 0) return numeric
            }
        }
        val targetTotal = target.size
        // 视觉位置：正序为当前集序号（1 起），倒序为从尾部数的位置
        val visualPosition = if (reverseSort) sourceTotal - fromIndex else fromIndex + 1
        return when {
            visualPosition > targetTotal -> if (reverseSort) 0 else targetTotal - 1
            visualPosition <= 0 -> if (reverseSort) targetTotal - 1 else 0
            else -> if (reverseSort) targetTotal - visualPosition else visualPosition - 1
        }.coerceIn(0, targetTotal - 1)
    }

    /** 保存当前播放剧集名 */
    fun saveCurrentEpisodeInfo() {
        val map = seriesMap ?: return
        val flag = playFlag ?: return
        if (!map.containsKey(flag)) return
        val seriesList = map[flag] ?: return
        if (seriesList.isEmpty()) return
        if (playEpisodeIndex >= 0 && playEpisodeIndex < seriesList.size) {
            playEpisodeName = seriesList[playEpisodeIndex].name ?: ""
        }
    }

    /** 深拷贝 */
    public fun clone(): Any {
        return try {
            val gson = Gson()
            val json = gson.toJson(this)
            gson.fromJson(json, VodInfo::class.java)
        } catch (_: Exception) {
            this
        }
    }

    fun isSeriesEmpty(): Boolean = seriesMap?.isEmpty() ?: true

    fun getFlagSeries(playFlag: String): List<VodSeries> {
        return if (!isSeriesEmpty()) seriesMap!![playFlag] ?: ArrayList() else ArrayList()
    }

    fun isFlagSeriesEmpty(playFlag: String): Boolean = getFlagSeries(playFlag).isEmpty()

    fun getVodSeries(playFlag: String, playIndex: Int): VodSeries? {
        val list = getFlagSeries(playFlag)
        return if (list.isNotEmpty() && playIndex in 0 until list.size) list[playIndex] else null
    }

    /** 线路标识 */
    class VodSeriesFlag : Serializable {
        var name: String? = null
        var selected: Boolean = false

        constructor()

        constructor(name: String?) {
            this.name = name
        }
    }

    /** 单集信息 */
    class VodSeries : Serializable {
        var name: String? = null
        var url: String? = null
        var episodeId: String? = null
            get() {
                if (field == null && name != null) {
                    field = MD5.string2MD5(name)
                }
                return field
            }
        var selected: Boolean = false

        constructor()

        constructor(name: String?, url: String?) {
            this.name = name
            this.url = url
            this.episodeId = MD5.string2MD5(name)
        }
    }
}

/**
 * 集数分组粒度：集数越多每组越大。
 * 详情页集数区与播放器选集面板共用该规则，避免两处分组数量不一致。
 */
fun episodeGroupSize(total: Int): Int = when {
    total > 2500 -> 300
    total > 1500 -> 200
    total > 1000 -> 150
    total > 500 -> 100
    total > 300 -> 50
    total > 100 -> 30
    else -> 20
}

/**
 * 集名集数解析工具：选集跨线路匹配与历史更新检测共用。
 * 支持「第N集/话/章节/回/期」、EP/E/SxxExx、Vol、下划线/横线/空格分隔与纯数字，支持中文数字。
 */
object EpisodeNumberUtils {

    /** 提取集数，优先明确格式匹配，兜底取最后一个非年份连续数字，无法解析返回 0 */
    fun extractNumber(name: String?): Int {
        if (name.isNullOrEmpty()) return 0
        val trimmed = name.trim()
        for (pattern in EPISODE_NUMBER_PATTERNS) {
            val matcher = pattern.find(trimmed) ?: continue
            val group = matcher.groupValues.getOrNull(1) ?: continue
            if (group.isEmpty()) continue
            val first = group.first()
            return if (first in '0'..'9') group.toIntOrNull() ?: 0
            else chineseNumberToInt(group)
        }
        // 兜底：取最后一个连续数字，排除年份
        var lastNumber = 0
        Regex("\\d+").findAll(trimmed).forEach { match ->
            val number = match.value.toIntOrNull() ?: return@forEach
            if (number in 1900..2099) return@forEach
            lastNumber = number
        }
        return lastNumber
    }

    /** 根据已看集名推断命名模式，避免片名中的数字被误判 */
    fun inferPattern(episodeName: String?): Regex? {
        if (episodeName.isNullOrEmpty()) return null
        return when {
            Regex(".*第[\\d零一二两三四五六七八九十百千万]+[集话章节回期].*").matches(episodeName) ->
                Regex(".*第[\\d零一二两三四五六七八九十百千万]+[集话章节回期].*")
            Regex("(?i).*EP\\d+.*").matches(episodeName) ->
                Regex("(?i).*EP\\d+.*")
            Regex("(?i).*\\bE\\d+\\b.*").matches(episodeName) ->
                Regex("(?i).*\\bE\\d+\\b.*")
            Regex("(?i).*S\\d+E\\d+.*").matches(episodeName) ->
                Regex("(?i).*S\\d+E\\d+.*")
            Regex("(?i).*Vol(?:ume)?\\.?\\s*\\d+.*").matches(episodeName) ->
                Regex("(?i).*Vol(?:ume)?\\.?\\s*\\d+.*")
            Regex(".*_\\d+.*").matches(episodeName) ->
                Regex(".*_\\d+.*")
            Regex("^\\s*-?\\d+\\s*$").matches(episodeName) ->
                Regex("^\\s*-?\\d+\\s*$")
            Regex(".*\\.\\d+\\s*$").matches(episodeName) ->
                Regex(".*\\.\\d+\\s*$")
            Regex(".*\\s\\d+\\s*$").matches(episodeName) ->
                Regex(".*\\s\\d+\\s*$")
            Regex(".*-\\d+\\s*$").matches(episodeName) ->
                Regex(".*-\\d+\\s*$")
            else -> null
        }
    }

    /** 是否非主线集数（预告/花絮等干扰项） */
    fun isNoise(episodeName: String): Boolean {
        val lower = episodeName.lowercase()
        return EPISODE_NOISE_KEYWORDS.any { lower.contains(it) }
    }

    /** 中文数字转阿拉伯数字，支持零到万级 */
    private fun chineseNumberToInt(chinese: String): Int {
        if (chinese.isEmpty()) return 0
        var result = 0
        var current = 0
        for (c in chinese) {
            val digit = CHINESE_DIGITS[c]
            if (digit != null) {
                current = digit
            } else {
                val unit = CHINESE_UNITS[c]
                if (unit != null) {
                    if (current == 0) current = 1
                    result += current * unit
                    current = 0
                }
            }
        }
        return result + current
    }

    /** 集数数字提取正则，按优先级排列 */
    private val EPISODE_NUMBER_PATTERNS = listOf(
        Regex("第([\\d零一二两三四五六七八九十百千万]+)[集话章节回期]"),
        Regex("(?i)EP(\\d+)"),
        Regex("(?i)\\bE(\\d+)\\b"),
        Regex("(?i)S\\d+E(\\d+)"),
        Regex("(?i)Vol(?:ume)?\\.?\\s*(\\d+)"),
        Regex("_(\\d+)\\s*$"),
        Regex("_(\\d+)"),
        Regex("\\.(\\d+)\\s*$"),
        Regex("\\s(\\d+)\\s*$"),
        Regex("^[\\s\\-]*(\\d+)\\s*$"),
        Regex("-(\\d+)\\s*$")
    )

    /** 非主线集数关键字 */
    private val EPISODE_NOISE_KEYWORDS = listOf(
        "预告", "片花", "花絮", "彩蛋", "总集", "ova", "oad", "sp", "pv"
    )

    private val CHINESE_DIGITS = mapOf(
        '零' to 0, '一' to 1, '二' to 2, '两' to 2, '三' to 3,
        '四' to 4, '五' to 5, '六' to 6, '七' to 7, '八' to 8, '九' to 9
    )

    private val CHINESE_UNITS = mapOf('十' to 10, '百' to 100, '千' to 1000, '万' to 10000)
}
