package com.tvbox.kotlin.feature.home.ui.compose

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tvbox.kotlin.core.common.AppConstants
import com.tvbox.kotlin.core.common.bean.Movie
import com.tvbox.kotlin.core.common.util.AppPreferences
import com.tvbox.kotlin.core.data.VideoUpdateChecker
import com.tvbox.kotlin.core.data.repo.RoomDataManger
import com.tvbox.kotlin.core.network.OkHttpHelper
import com.tvbox.kotlin.core.ui.UiResources
import com.tvbox.kotlin.core.ui.R as uiR
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import javax.inject.Inject

/** 首页聚合页内容模式：0 豆瓣热播，1 站点推荐，2 历史记录 */
enum class RecommendMode { Douban, Site, History }

data class RecommendState(
    val mode: RecommendMode = RecommendMode.Douban,
    val items: List<Movie.Video> = emptyList(),
    val loading: Boolean = true,
    val deleteMode: Boolean = false,
)

/**
 * 首页聚合页数据源。
 * 站点推荐数据由 HomeViewModel 推送；无推荐数据时降级豆瓣热播，保持首屏不空白。
 */
@HiltViewModel
class HomeRecommendViewModel @Inject constructor(
    private val appPreferences: AppPreferences,
    private val roomDataManger: RoomDataManger,
    private val okHttpHelper: OkHttpHelper,
    private val videoUpdateChecker: VideoUpdateChecker,
) : ViewModel() {

    // 站点推荐数据到达前先按豆瓣展示，避免分类条先显示「站点推荐」却没有内容
    private val _state = MutableStateFlow(
        RecommendState(mode = resolveMode().let { if (it == RecommendMode.Site) RecommendMode.Douban else it }, loading = true)
    )
    val state: StateFlow<RecommendState> = _state.asStateFlow()

    /** 站点推荐原始数据，由首页 ViewModel 同步 */
    private var siteVideos: List<Movie.Video> = emptyList()

    /** 豆瓣缓存按天失效 */
    private var doubanLoadedDay: String? = null

    /** 豆瓣榜单请求任务：Hero 与推荐区共用同一份数据，避免重复请求 */
    private var doubanJob: Job? = null

    /** 豆瓣热播榜：Hero 固定使用该数据，与站点推荐列表形成差异化 */
    private val _doubanItems = MutableStateFlow<List<Movie.Video>>(emptyList())
    val doubanItems: StateFlow<List<Movie.Video>> = _doubanItems.asStateFlow()

    init {
        load()
        // 站点推荐/历史模式下也要为 Hero 准备豆瓣榜单
        if (resolveMode() != RecommendMode.Douban) ensureDouban()
    }

    fun load(force: Boolean = false) {
        val mode = resolveMode()
        when (mode) {
            RecommendMode.Site -> {
                if (siteVideos.isNotEmpty()) {
                    _state.value = RecommendState(mode, siteVideos, loading = false)
                } else {
                    // 站点没有推荐数据时回退豆瓣热播，分类标签同步显示豆瓣，避免首页空白
                    loadDouban(force)
                }
            }
            RecommendMode.History -> loadHistory()
            RecommendMode.Douban -> loadDouban(force)
        }
    }

    /** 站点推荐到达；站点模式有数据时替换列表，无数据（如源不可用）时回退豆瓣热播 */
    fun onSiteVideos(videos: List<Movie.Video>) {
        siteVideos = videos
        if (resolveMode() != RecommendMode.Site) return
        if (videos.isNotEmpty()) {
            _state.value = _state.value.copy(mode = RecommendMode.Site, items = videos, loading = false)
        } else {
            // 新站点没有推荐数据时不能沿用上一个站点的列表，回退豆瓣热播
            loadDouban(force = false)
        }
    }

    fun toggleDeleteMode() {
        _state.update { it.copy(deleteMode = !it.deleteMode) }
    }

    /** 退出删除模式：离开历史推荐或切入其它界面时复位，避免返回后仍停留在删除态 */
    fun exitDeleteMode() {
        _state.update { if (it.deleteMode) it.copy(deleteMode = false) else it }
    }

    fun deleteHistory(video: Movie.Video) {
        val sourceKey = video.sourceKey ?: return
        val vodId = video.id ?: return
        viewModelScope.launch {
            val info = roomDataManger.getVodInfo(sourceKey, vodId) ?: return@launch
            videoUpdateChecker.clearVideoUpdate(sourceKey, vodId)
            roomDataManger.deleteVodRecord(sourceKey, info)
            _state.update { state ->
                state.copy(items = state.items.filterNot { it.id == vodId && it.sourceKey == sourceKey })
            }
        }
    }

    /** 检查某条视频是否存在更新（历史模式角标） */
    fun hasUpdate(sourceKey: String?, id: String?): Boolean =
        videoUpdateChecker.hasVideoUpdate(sourceKey, id)

    private fun resolveMode(): RecommendMode = when (appPreferences.getInt(AppConstants.HOME_REC, 0)) {
        1 -> RecommendMode.Site
        2 -> RecommendMode.History
        else -> RecommendMode.Douban
    }

    private fun loadHistory() {
        _state.update { it.copy(mode = RecommendMode.History, loading = true) }
        viewModelScope.launch {
            val records = withContext(Dispatchers.IO) {
                roomDataManger.getAllVodRecord(HISTORY_LIMIT)
            }
            val list = records.mapNotNull { record ->
                if (record.id.isNullOrEmpty() || record.sourceKey.isNullOrEmpty()) return@mapNotNull null
                Movie.Video().apply {
                    id = record.id
                    sourceKey = record.sourceKey
                    name = record.name ?: ""
                    pic = record.pic
                    if (record.playNote.isNotEmpty()) note = record.playNote
                }
            }.sortedByDescending { video ->
                if (videoUpdateChecker.hasVideoUpdate(video.sourceKey, video.id)) 1 else 0
            }
            _state.value = RecommendState(RecommendMode.History, list, loading = false)
        }
    }

    private fun loadDouban(force: Boolean, mode: RecommendMode = RecommendMode.Douban) {
        _state.update { it.copy(mode = mode, loading = true) }
        loadDoubanList(force) { list ->
            _state.update { it.copy(mode = mode, items = list, loading = false) }
        }
    }

    /** 已加载过豆瓣榜单时不重复请求 */
    private fun ensureDouban() {
        if (_doubanItems.value.isNotEmpty()) return
        loadDoubanList(force = false) { }
    }

    /**
     * 豆瓣榜单统一入口：已有请求在进行时复用它，避免 Hero 与推荐区同时发请求。
     */
    private fun loadDoubanList(force: Boolean, onDone: (List<Movie.Video>) -> Unit) {
        val running = doubanJob
        if (running != null && running.isActive) {
            viewModelScope.launch {
                running.join()
                onDone(_doubanItems.value)
            }
            return
        }
        doubanJob = viewModelScope.launch {
            val list = parseDouban(fetchDoubanJson(force))
            if (list.isNotEmpty()) _doubanItems.value = list
            onDone(list)
        }
    }

    private suspend fun fetchDoubanJson(force: Boolean): String {
        val today = SimpleDateFormat("yyyyMd", Locale.getDefault()).format(Date())
        var json = ""
        if (!force && doubanLoadedDay == today) {
            json = appPreferences.getString("home_hot", "")
        }
        if (json.isEmpty()) {
            json = withContext(Dispatchers.IO) {
                runCatching {
                    val year = SimpleDateFormat("yyyy", Locale.getDefault()).format(Date())
                    val lastYear = year.toIntOrNull()?.minus(1)?.toString() ?: year
                    // 豆瓣对 tags 为空、year_range 只有单年的请求会返回风控，
                    // 用「电影」标签 + 近两年范围可稳定命中榜单
                    val primary = "https://movie.douban.com/j/new_search_subjects" +
                        "?sort=S&range=0,10&tags=%E7%94%B5%E5%BD%B1&playable=1&start=0" +
                        "&year_range=$lastYear,$year"
                    val headers = mapOf("User-Agent" to okHttpHelper.nextUserAgent())
                    val first = runCatching { okHttpHelper.get(primary, headers) }.getOrDefault("")
                    if (parseDouban(first).isNotEmpty()) {
                        first
                    } else {
                        // 主接口被风控或参数变更时，回退到不依赖年份的热门榜单
                        val fallback = "https://movie.douban.com/j/search_subjects" +
                            "?type=movie&tag=%E7%83%AD%E9%97%A8&page_limit=20&page_start=0"
                        runCatching { okHttpHelper.get(fallback, headers) }.getOrDefault("")
                    }
                }.getOrDefault("")
            }
            // 只有解析出有效列表才写缓存，避免把风控响应写进 home_hot
            if (parseDouban(json).isNotEmpty()) {
                doubanLoadedDay = today
                appPreferences.put("home_hot_day", today)
                appPreferences.put("home_hot", json)
            } else {
                // 请求被风控/失败时回退上次缓存
                json = appPreferences.getString("home_hot", "")
            }
        }
        return json
    }

    private fun parseDouban(json: String): List<Movie.Video> {
        if (json.isBlank()) return emptyList()
        return try {
            val obj = JSONObject(json)
            // 主接口返回 data，备用热门榜单接口返回 subjects
            val arr = when {
                obj.has("data") -> obj.getJSONArray("data")
                obj.has("subjects") -> obj.getJSONArray("subjects")
                else -> return emptyList()
            }
            val list = ArrayList<Movie.Video>(arr.length())
            for (i in 0 until arr.length()) {
                val item = arr.getJSONObject(i)
                list.add(
                    Movie.Video().apply {
                        name = item.optString("title")
                        note = UiResources.string(uiR.string.detail_score_prefix) + item.optString("rate")
                        pic = item.optString("cover") +
                            "@User-Agent=${okHttpHelper.nextUserAgent()}@Referer=https://www.douban.com/"
                    }
                )
            }
            list
        } catch (_: Throwable) {
            emptyList()
        }
    }

    companion object {
        private const val HISTORY_LIMIT = 20
    }
}
