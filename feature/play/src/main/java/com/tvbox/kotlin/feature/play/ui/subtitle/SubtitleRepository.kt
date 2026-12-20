package com.tvbox.kotlin.feature.play.ui.subtitle

import android.content.Context
import android.os.Handler
import android.os.Looper
import com.tvbox.kotlin.core.common.AppConstants
import com.tvbox.kotlin.core.network.OkHttpHelper
import com.tvbox.kotlin.core.ui.R as uiR
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.IOException
import java.net.URLDecoder
import java.util.regex.Pattern
import javax.inject.Inject
import javax.inject.Singleton
import okhttp3.Call
import okhttp3.Callback
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.Request
import okhttp3.Response
import org.jsoup.Jsoup

/**
 * 在线字幕抓取仓库（assrt.net）。
 *
 * 能力与 [SearchSubtitleDialog] 配套：
 * - [searchResult]：搜索页抓取压缩包列表（支持分页）；
 * - [getSearchResultSubtitleUrls]：进入压缩包详情页抓取内部字幕文件；
 * - [getSubtitleUrl]：解析真实下载地址（跟随重定向取 location）。
 * 复用全局 [OkHttpHelper]（DoH DNS + 系统 TLS 兼容 + Cookie 与缓存），
 * 避免自建裸客户端在部分网络环境下 DNS/HTTPS 握手失败导致搜不到字幕。
 * 所有回调均切回主线程执行。
 */
@Singleton
class SubtitleRepository @Inject constructor(
    @ApplicationContext private val context: Context,
    private val okHttpHelper: OkHttpHelper
) {

    private val mainHandler = Handler(Looper.getMainLooper())

    /** 当前生效搜索域名：主域名访问失败时切换为备用域名，后续详情/下载请求跟随生效域名，避免主站失效后链路全部落空 */
    @Volatile
    private var activeHost: String = ASSRT_HOST

    /** 当前生效域名的基础地址（拼接详情页/下载地址用） */
    private val activeBase: String get() = "https://$activeHost"

    private fun post(callback: () -> Unit) {
        mainHandler.post { callback() }
    }

    private fun htmlRequest(url: String): Request {
        // Referer 跟随实际请求域名：搜索/详情/下载可能落在不同候选域名上
        val requestHost = url.toHttpUrlOrNull()?.host ?: activeHost
        return Request.Builder()
            .url(url)
            .get()
            .addHeader("User-Agent", AppConstants.UA_DESKTOP)
            .addHeader("Referer", "https://$requestHost/")
            .addHeader("Accept", "text/html,application/xhtml+xml,application/xml;q=0.9,image/webp,*/*;q=0.8")
            .addHeader("Accept-Language", "zh-CN,zh;q=0.9,en;q=0.8")
            // 站点响应可能带较长缓存头：搜索结果按关键词区分，命中旧缓存会一直拿到空页面
            .addHeader("Cache-Control", "no-cache")
            .addHeader("Pragma", "no-cache")
            .build()
    }

    /** 搜索结果总页数缓存，超出后不再请求后续页 */
    private var pagesTotal = -1

    /** 搜索字幕（分页），回调在主线程执行 */
    fun searchResult(title: String, page: Int, callback: (SubtitleData) -> Unit) {
        if (pagesTotal > 0 && page > pagesTotal) {
            post { callback(SubtitleData().apply { isNew = page <= 1; isZip = true; subtitleList = emptyList() }) }
            return
        }
        if (page == 1) pagesTotal = -1
        searchByHosts(candidateHosts(), 0, title, page, callback)
    }

    /** 候选域名：当前生效域名优先，其余按预设顺序补充 */
    private fun candidateHosts(): List<String> =
        listOf(activeHost) + HOST_CANDIDATES.filter { it != activeHost }

    /**
     * 依次尝试候选域名搜索。
     * 全部失败才上报错误；页面被重定向到首页等非搜索页时继续尝试下一个域名，
     * 明确的无结果页面则直接返回空列表（避免把"没搜到"误报成网络错误）。
     */
    private fun searchByHosts(hosts: List<String>, index: Int, title: String, page: Int, callback: (SubtitleData) -> Unit) {
        if (index >= hosts.size) {
            post { callback(SubtitleData().apply { isNew = page <= 1; isZip = true; subtitleList = null }) }
            return
        }
        val host = hosts[index]
        val url = HttpUrl.Builder()
            .scheme("https")
            .host(host)
            .addPathSegments("sub/")
            .addQueryParameter("searchword", title)
            .addQueryParameter("sort", "rank")
            .addQueryParameter("page", page.toString())
            .addQueryParameter("no_redir", "1")
            .build()
        okHttpHelper.client().newCall(htmlRequest(url.toString())).enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) {
                searchByHosts(hosts, index + 1, title, page, callback)
            }

            override fun onResponse(call: Call, response: Response) {
                // 非成功状态码（403/5xx 等）视为该域名不可用，继续尝试下一个
                if (!response.isSuccessful) {
                    response.close()
                    searchByHosts(hosts, index + 1, title, page, callback)
                    return
                }
                try {
                    val content = response.body.string()
                    val doc = Jsoup.parse(content)
                    if (!isSearchPage(doc)) {
                        // 被重定向/风控到首页等页面，换域名继续尝试
                        searchByHosts(hosts, index + 1, title, page, callback)
                        return
                    }
                    val data = mutableListOf<SubtitleBean>()
                    val items = doc.select(".resultcard .sublist_box_title a.introtitle")
                    for (item in items) {
                        val title = item.attr("title")
                        val href = item.attr("href")
                        if (href.isEmpty()) continue
                        data.add(SubtitleBean().apply {
                            name = title
                            this.url = if (href.startsWith("http")) href else "https://$host$href"
                            isZip = true
                        })
                    }
                    if (data.isEmpty()) {
                        // 无结果页面：保留当前域名，避免后续翻页继续换域名
                        activeHost = host
                        post { callback(SubtitleData().apply { isNew = page <= 1; isZip = true; subtitleList = emptyList() }) }
                        return
                    }
                    activeHost = host
                    // 解析分页总数，供后续翻页提前结束
                    val pages = doc.select(".pagelinkcard a")
                    val lastPage = pages.lastOrNull()?.text().orEmpty()
                    val ps = lastPage.split("/", limit = 2)
                    if (ps.size == 2 && ps[1].trim().toIntOrNull() != null) {
                        pagesTotal = ps[1].trim().toInt()
                    }
                    post { callback(SubtitleData().apply { isNew = page <= 1; isZip = true; subtitleList = data }) }
                } catch (e: Throwable) {
                    searchByHosts(hosts, index + 1, title, page, callback)
                }
            }
        })
    }

    /** 是否为字幕站搜索页（无结果页也带结果容器；首页等重定向页面不满足） */
    private fun isSearchPage(doc: org.jsoup.nodes.Document): Boolean =
        doc.select(".resultcard, .pagelinkcard").isNotEmpty()

    private val regexShooterFileOnclick = Pattern.compile("onthefly\\(\"(\\d+)\",\"(\\d+)\",\"([\\s\\S]*)\"\\)")

    /** 进入压缩包详情页抓取内部字幕文件列表，回调在主线程执行 */
    fun getSearchResultSubtitleUrls(subtitle: SubtitleBean, callback: (SubtitleData) -> Unit) {
        requestDetailPage(subtitle.url, callback, retried = false)
    }

    /** 请求压缩包详情页，失败时把 URL 主机替换为备用域名重试一次（主站失效后链路仍可用） */
    private fun requestDetailPage(pageUrl: String, callback: (SubtitleData) -> Unit, retried: Boolean) {
        okHttpHelper.client().newCall(htmlRequest(pageUrl)).enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) {
                retryWithFallbackUrl(pageUrl, retried) {
                    post { callback(SubtitleData().apply { isNew = true; isZip = false; subtitleList = null }) }
                }
            }

            override fun onResponse(call: Call, response: Response) {
                // 非成功状态码（403/5xx 等）同样视为主站不可用，切换备用域名重试
                if (!response.isSuccessful) {
                    response.close()
                    retryWithFallbackUrl(pageUrl, retried) {
                        post { callback(SubtitleData().apply { isNew = true; isZip = false; subtitleList = null }) }
                    }
                    return
                }
                try {
                    // 详情页所在域名即为可用域名：下载地址需按该域名拼接，避免落到不可用的镜像；
                    // 仅接受候选域名，搜索结果里的绝对地址可能指向 CDN，不能拿来当搜索域名
                    pageUrl.toHttpUrlOrNull()?.host?.takeIf { it in HOST_CANDIDATES }
                        ?.let { activeHost = it }
                    val content = response.body.string()
                    val doc = Jsoup.parse(content)
                    val data = mutableListOf<SubtitleBean>()
                    val items = doc.select("#detail-filelist .waves-effect")
                    if (items.isNotEmpty()) {
                        // 压缩包内的字幕文件
                        for (item in items) {
                            val onclick = item.attr("onclick")
                            val matcher = regexShooterFileOnclick.matcher(onclick)
                            if (matcher.find()) {
                                val fileUrl = String.format(
                                    "$activeBase/download/%s/-/%s/%s",
                                    matcher.group(1), matcher.group(2), matcher.group(3)
                                )
                                data.add(SubtitleBean().apply {
                                    name = item.selectFirst("#filelist-name")?.text() ?: matcher.group(3)
                                    url = fileUrl
                                    isZip = false
                                })
                            }
                        }
                        post { callback(SubtitleData().apply { isNew = true; isZip = false; subtitleList = data }) }
                    } else {
                        // 部分字幕不是压缩包，直接提供下载
                        val item = doc.selectFirst(".download a#btn_download")
                        val href = item?.attr("href") ?: ""
                        val lower = href.lowercase()
                        if (lower.endsWith("srt") || lower.endsWith("ass") || lower.endsWith("scc") || lower.endsWith("ttml")) {
                            val title = href.substring(href.lastIndexOf("/") + 1)
                            data.add(SubtitleBean().apply {
                                name = runCatching { URLDecoder.decode(title, "UTF-8") }.getOrDefault(title)
                                url = "$activeBase$href"
                                isZip = false
                            })
                            post { callback(SubtitleData().apply { isNew = true; isZip = false; subtitleList = data }) }
                        } else {
                            post { callback(SubtitleData().apply { isNew = true; isZip = false; subtitleList = null }) }
                        }
                    }
                } catch (e: Throwable) {
                    retryWithFallbackUrl(pageUrl, retried) {
                        post { callback(SubtitleData().apply { isNew = true; isZip = false; subtitleList = null }) }
                    }
                }
            }
        })
    }

    /**
     * 详情页/下载页请求失败兜底：URL 主机替换为备用域名后重试一次。
     * [onGiveUp] 在重试后仍失败或无法替换（已在备用域名上失败）时调用。
     */
    private fun retryWithFallbackUrl(url: String, retried: Boolean, onGiveUp: () -> Unit) {
        val alternateHost = alternateHostFor(url)
        if (!retried && alternateHost != null) {
            activeHost = alternateHost
            requestDetailPage(subtitleUrlWithHost(url, alternateHost), { onGiveUp() }, retried = true)
        } else {
            onGiveUp()
        }
    }

    /** 与当前 URL 主机不同的候选域名：当前生效域名优先，失败时换到其它候选域名 */
    private fun alternateHostFor(url: String): String? {
        val current = url.toHttpUrlOrNull()?.host
        return candidateHosts().firstOrNull { it != current }
    }

    /** 将 URL 主机替换为目标域名，解析失败或已为目标域名时原样返回 */
    private fun subtitleUrlWithHost(url: String, host: String): String {
        return runCatching {
            val parsed = url.toHttpUrlOrNull() ?: return url
            val rebuilt = parsed.newBuilder().host(host).build().toString()
            if (rebuilt == url) url else rebuilt
        }.getOrDefault(url)
    }

    /** 解析真实字幕下载地址（不跟随重定向，取 location 头），失败时切备用域名重试，回调在主线程执行 */
    fun getSubtitleUrl(subtitle: SubtitleBean, loader: SearchSubtitleDialog.SubtitleLoader) {
        requestDownloadLocation(subtitle.url, subtitle, loader, retried = false)
    }

    /** 请求下载地址 location，失败时替换为备用域名重试一次 */
    private fun requestDownloadLocation(url: String, subtitle: SubtitleBean, loader: SearchSubtitleDialog.SubtitleLoader, retried: Boolean) {
        okHttpHelper.noRedirectClient().newCall(htmlRequest(url)).enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) {
                retryDownloadLocation(url, subtitle, loader, retried)
            }

            override fun onResponse(call: Call, response: Response) {
                val location = response.header("location")
                // 只取跳转地址，响应体不参与解析，取到后立即释放连接
                response.close()
                if (location.isNullOrEmpty()) {
                    retryDownloadLocation(url, subtitle, loader, retried)
                    return
                }
                subtitle.url = location
                post { loader.loadSubtitle(subtitle) }
            }
        })
    }

    /** 下载地址请求失败兜底：主机替换为备用域名重试一次，仍失败则上报地址解析失败 */
    private fun retryDownloadLocation(url: String, subtitle: SubtitleBean, loader: SearchSubtitleDialog.SubtitleLoader, retried: Boolean) {
        val alternateHost = alternateHostFor(url)
        if (!retried && alternateHost != null) {
            activeHost = alternateHost
            requestDownloadLocation(subtitleUrlWithHost(url, alternateHost), subtitle, loader, retried = true)
        } else {
            post { loader.onLoadError(context.getString(uiR.string.subtitle_dl_addr_failed)) }
        }
    }

    companion object {
        /** 主搜索域名；不可达时按 [HOST_CANDIDATES] 顺序切换其它镜像 */
        private const val ASSRT_HOST = "2.assrt.net"
        private const val ASSRT_HOST_MAIN = "assrt.net"
        private const val ASSRT_HOST_SECURE = "secure.assrt.net"

        /** 候选镜像域名：www.assrt.net 已返回 404，不再作为备用域名 */
        private val HOST_CANDIDATES = listOf(ASSRT_HOST, ASSRT_HOST_MAIN, ASSRT_HOST_SECURE)
    }
}
