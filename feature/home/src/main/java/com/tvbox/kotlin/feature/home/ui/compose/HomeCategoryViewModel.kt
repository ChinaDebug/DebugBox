package com.tvbox.kotlin.feature.home.ui.compose

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tvbox.kotlin.core.common.bean.Movie
import com.tvbox.kotlin.core.common.bean.MovieSort
import com.tvbox.kotlin.core.spider.ApiConfig
import com.tvbox.kotlin.core.ui.UiResources
import com.tvbox.kotlin.core.ui.R as uiR
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONObject
import javax.inject.Inject

/** 文件夹模式栈节点 */
data class FolderNode(val id: String?, val flag: String?)

/** 单个分类页的完整 UI 状态 */
data class CategoryState(
    val key: String,
    val browseId: String,
    val browseFlag: String?,
    val items: List<Movie.Video> = emptyList(),
    val page: Int = 1,
    val pageCount: Int = 1,
    val loading: Boolean = false,
    val loadingMore: Boolean = false,
    val loaded: Boolean = false,
    val ended: Boolean = false,
    val error: String? = null,
    val stack: List<FolderNode> = emptyList(),
)

/**
 * 分类内容分页状态机。
 * 每个分类独立保存页码、文件夹栈与错误态；QuickJS 源全局串行，避免并发调用。
 */
@HiltViewModel
class HomeCategoryViewModel @Inject constructor(
    private val apiConfig: ApiConfig,
) : ViewModel() {

    private val _states = MutableStateFlow<Map<String, CategoryState>>(emptyMap())
    val states: StateFlow<Map<String, CategoryState>> = _states.asStateFlow()

    /** QuickJS 爬虫非并发安全，所有分类请求串行执行 */
    private val loadLock = Mutex()

    fun stateOf(key: String): CategoryState? = _states.value[key]

    fun ensureLoaded(sort: MovieSort.SortData) {
        val key = sort.id ?: return
        val current = _states.value[key]
        if (current == null) {
            val state = CategoryState(key = key, browseId = key, browseFlag = sort.flag)
            publish(key, state)
            loadFirst(key, sort)
        } else if (!current.loaded && !current.loading) {
            loadFirst(key, sort)
        }
    }

    fun refresh(sort: MovieSort.SortData) {
        val key = sort.id ?: return
        if (_states.value[key]?.loading == true) return
        loadFirst(key, sort)
    }

    fun loadMore(sort: MovieSort.SortData) {
        val key = sort.id ?: return
        val state = _states.value[key] ?: return
        if (state.loading || state.loadingMore || state.ended || !state.loaded) return
        publish(key, state.copy(loadingMore = true))
        viewModelScope.launch {
            fetch(key, sort, state.browseId, state.browseFlag, state.page + 1, append = true)
        }
    }

    fun applyFilter(sort: MovieSort.SortData, filterKey: String, value: String) {
        // 空值即「全部」：移除该筛选键而不是写入空串，
        // 否则空参数会被采集站当成有效筛选条件，返回空列表显示“暂无内容”
        if (value.isEmpty()) sort.filterSelect.remove(filterKey)
        else sort.filterSelect[filterKey] = value
        loadFirst(sort.id ?: return, sort)
    }

    fun clearFilters(sort: MovieSort.SortData) {
        sort.filterSelect.clear()
        loadFirst(sort.id ?: return, sort)
    }

    /** 进入文件夹/封面型分类：记录当前层级并加载子分类 */
    fun openFolder(sort: MovieSort.SortData, video: Movie.Video) {
        val key = sort.id ?: return
        val state = _states.value[key] ?: return
        val node = FolderNode(state.browseId, state.browseFlag)
        val flag = if (video.tag == "folder") "1" else "2"
        sort.filterSelect.clear()
        publish(
            key,
            state.copy(
                stack = state.stack + node,
                browseId = video.id.orEmpty(),
                browseFlag = flag,
                items = emptyList(),
                loaded = false,
                page = 1,
                ended = false,
            )
        )
        loadFirst(key, sort)
    }

    /** 返回上一级文件夹；已是根层级返回 false */
    fun popFolder(sort: MovieSort.SortData): Boolean {
        val key = sort.id ?: return false
        val state = _states.value[key] ?: return false
        val node = state.stack.lastOrNull() ?: return false
        publish(
            key,
            state.copy(
                stack = state.stack.dropLast(1),
                browseId = node.id ?: key,
                browseFlag = node.flag,
                items = emptyList(),
                loaded = false,
                page = 1,
                ended = false,
            )
        )
        loadFirst(key, sort)
        return true
    }

    /** 调用 jar 内 action，返回提示文案并刷新当前分类 */
    fun runAction(sort: MovieSort.SortData, sourceKey: String, action: String, onMessage: (String) -> Unit) {
        viewModelScope.launch {
            val json = withContext(Dispatchers.IO) {
                runCatching { apiConfig.action(sourceKey, action) }.getOrDefault("")
            }
            val message = runCatching { JSONObject(json).optString("msg") }.getOrDefault("")
            if (message.isNotEmpty()) onMessage(message)
            loadFirst(sort.id ?: return@launch, sort)
        }
    }

    private fun loadFirst(key: String, sort: MovieSort.SortData) {
        val state = _states.value[key] ?: CategoryState(key, key, sort.flag)
        // 切换分类/筛选后立即清空旧内容并显示加载态，保证内容区实时刷新
        publish(
            key,
            state.copy(
                loading = true,
                loadingMore = false,
                error = null,
                items = emptyList(),
                loaded = false,
                page = 1,
                ended = false,
            )
        )
        viewModelScope.launch {
            fetch(key, sort, state.browseId, state.browseFlag, 1, append = false)
        }
    }

    private suspend fun fetch(
        key: String,
        sort: MovieSort.SortData,
        browseId: String,
        browseFlag: String?,
        page: Int,
        append: Boolean,
    ) {
        // 空值筛选键等同不筛选，必须过滤后再传给站点，
        // 否则采集站的 f 参数会带上 {"area":""} 这类空条件并返回空列表
        val extend = HashMap<String, String>(sort.filterSelect.filterValues { it.isNotBlank() })
        val result = runCatching {
            val isSpider = apiConfig.homeSourceBean.type == 3
            withContext(Dispatchers.IO) {
                if (isSpider) {
                    loadLock.withLock {
                        apiConfig.categoryContent(browseId, page.toString(), true, extend)
                    }
                } else {
                    apiConfig.categoryContent(browseId, page.toString(), true, extend)
                }
            }
        }
        val state = _states.value[key] ?: return
        result.onSuccess { json ->
            val (videos, pageCount) = parseCategory(json, apiConfig.homeSourceBean.key)
            publish(
                key,
                if (append) {
                    state.copy(
                        items = state.items + videos,
                        page = page,
                        pageCount = pageCount.coerceAtLeast(page),
                        ended = pageCount != 0 && page >= pageCount,
                        loadingMore = false,
                        loaded = true,
                    )
                } else {
                    state.copy(
                        items = videos,
                        page = 1,
                        pageCount = pageCount,
                        ended = pageCount <= 1,
                        loading = false,
                        loadingMore = false,
                        loaded = true,
                        error = null,
                        browseFlag = browseFlag,
                    )
                }
            )
        }.onFailure { t ->
            publish(
                key,
                state.copy(
                    loading = false,
                    loadingMore = false,
                    loaded = true,
                    error = t.message ?: UiResources.string(uiR.string.home_load_failed),
                )
            )
        }
    }

    private fun parseCategory(json: String?, sourceKey: String?): Pair<List<Movie.Video>, Int> {
        if (json.isNullOrBlank()) return emptyList<Movie.Video>() to 1
        return try {
            val obj = JSONObject(json)
            val pageCount = obj.optInt("pagecount", 1)
            if (!obj.has("list")) return emptyList<Movie.Video>() to pageCount
            val arr = obj.getJSONArray("list")
            val list = ArrayList<Movie.Video>(arr.length())
            for (i in 0 until arr.length()) {
                val item = arr.getJSONObject(i)
                list.add(
                    Movie.Video().apply {
                        id = item.optString("vod_id")
                        name = item.optString("vod_name")
                        pic = item.optString("vod_pic")
                        lang = item.optString("vod_lang")
                        area = item.optString("vod_area")
                        year = item.optInt("vod_year", 0)
                        note = item.optString("vod_remarks")
                        actor = item.optString("vod_actor")
                        director = item.optString("vod_director")
                        type = item.optString("type_name")
                        last = item.optString("vod_time")
                        tag = item.optString("vod_tag")
                        action = item.optString("action").takeIf { it.isNotEmpty() }
                        this.sourceKey = sourceKey
                    }
                )
            }
            list to pageCount
        } catch (_: Throwable) {
            emptyList<Movie.Video>() to 1
        }
    }

    private fun publish(key: String, state: CategoryState) {
        _states.update { it + (key to state) }
    }
}
