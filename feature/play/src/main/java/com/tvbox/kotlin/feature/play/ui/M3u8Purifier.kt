package com.tvbox.kotlin.feature.play.ui

import com.tvbox.kotlin.core.common.AppConstants
import com.tvbox.kotlin.core.common.LOG
import com.tvbox.kotlin.core.common.util.AppPreferences
import com.tvbox.kotlin.core.common.util.M3U8
import com.tvbox.kotlin.core.network.OkHttpHelper
import com.tvbox.kotlin.core.server.ControlManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import javax.inject.Inject

/**
 * m3u8 净化播放器（全屏与详情页预览共用）。
 * 下载 m3u8 后做广告净化，经本地 /m3u8 服务提供净化后的播放列表。
 */
class M3u8Purifier @Inject constructor(
    private val okHttpHelper: OkHttpHelper,
    private val controlManager: ControlManager,
    private val appPreferences: AppPreferences
) {

    /** 广告移除回调（参数为移除条数），UI 层据此提示 */
    var onAdRemoved: ((Int) -> Unit)? = null

    /** 净化后经 [onPlay] 播放；开关关闭/非 m3u8/已是本地代理时直接播原地址，净化失败回退原地址 */
    suspend fun purify(url: String, headers: Map<String, String>?, onPlay: (String, Map<String, String>?) -> Unit) {
        val purifyEnabled = appPreferences.getBoolean(AppConstants.VIDEO_PURIFY, true)
        val isM3u8 = url.contains("://127.0.0.1/") || url.contains(".m3u8")
        val isLocalProxy = url.contains("://127.0.0.1/") && url.contains("/m3u8")
        if (!purifyEnabled || !isM3u8 || isLocalProxy) {
            onPlay(url, headers)
            return
        }
        val content = withContext(Dispatchers.IO) {
            runCatching { okHttpHelper.get(url, headers ?: emptyMap()) }.getOrDefault("")
        }
        if (!content.startsWith("#EXTM3U")) {
            onPlay(url, headers)
            return
        }
        val forwardUrl = parseFirstM3u8(url, content)
        val target: Pair<String, String> = if (forwardUrl.isNotEmpty()) {
            val forwardContent = withContext(Dispatchers.IO) {
                runCatching { okHttpHelper.get(forwardUrl, headers ?: emptyMap()) }.getOrDefault("")
            }
            if (!forwardContent.startsWith("#EXTM3U")) {
                onPlay(forwardUrl, headers)
                return
            }
            forwardUrl to forwardContent
        } else {
            url to content
        }
        val base = target.first.substring(0, target.first.lastIndexOf('/') + 1)
        // 仅做文本层面的广告过滤，不做分片网络探测：网盘/直链源的签名有时效，
        // 大量探测请求会消耗有效期并触发 CDN 频率限制，坏分片交由播放层 HlsTolerant 重试兜底
        val purified = M3U8.purify(base, target.second)
        if (purified == null || M3U8.currentAdCount == 0) {
            onPlay(target.first, headers)
            return
        }
        // 净化后统一补全相对路径分片为绝对 URL：净化后经本地 127.0.0.1/m3u8 代理播放时，
        // 相对路径会被解析到本机（127.0.0.1/xxx.ts）导致分片 404，必须补全为原始 CDN 地址
        val finalContent = absolutizeRelativeUrls(purified, base)
        var server = controlManager.getServer()
        if (server == null) {
            controlManager.startServer()
            server = controlManager.getServer()
        }
        if (server == null) {
            onPlay(target.first, headers)
            return
        }
        server.m3u8Content = finalContent
        if (M3U8.currentAdCount > 0) {
            onAdRemoved?.invoke(M3U8.currentAdCount)
        }
        onPlay("http://127.0.0.1:${controlManager.currentPort()}/m3u8", headers)
    }

    /** 将播放列表中的相对路径分片与加密 KEY 补全为基于 [base] 的绝对 URL：
     *  净化后经本地 127.0.0.1/m3u8 代理播放时，相对路径会被解析到本机导致分片/密钥 404，
     *  必须预先补全为原始 CDN 绝对地址；http 行与普通标签行原样保留 */
    private fun absolutizeRelativeUrls(content: String, base: String): String {
        val baseUri = runCatching { java.net.URI(base) }.getOrNull() ?: return content
        return content.lines().joinToString("\n") { line ->
            val t = line.trim()
            when {
                t.isEmpty() || t.startsWith("http://") || t.startsWith("https://") -> line
                t.startsWith("#EXT-X-KEY") -> {
                    // 加密密钥 URI 相对路径补全（本地代理播放时解析到 127.0.0.1 会 404）
                    val m = Regex("URI=\"([^\"]+)\"").find(t)
                    if (m == null) {
                        line
                    } else {
                        val keyUrl = m.groupValues[1]
                        if (keyUrl.startsWith("http://") || keyUrl.startsWith("https://")) {
                            line
                        } else {
                            val resolved = runCatching { baseUri.resolve(keyUrl).toString() }.getOrNull() ?: line
                            t.replace(keyUrl, resolved)
                        }
                    }
                }
                t.startsWith("#") -> line
                else -> runCatching { baseUri.resolve(t).toString() }.getOrNull() ?: line
            }
        }
    }

    /** 解析首行 m3u8 跳转地址，非跳转列表返回空串 */
    private fun parseFirstM3u8(url: String, content: String): String {
        val lines = if (content.contains("\r\n")) content.split("\r\n") else content.split("\n")
        var forwardUrl = ""
        var dealtFirst = false
        for (line in lines) {
            if (line.isEmpty() || line[0] == '#') continue
            if (dealtFirst) {
                forwardUrl = ""
                break
            }
            if (line.endsWith(".m3u8") || line.contains(".m3u8?")) {
                forwardUrl = when {
                    line.startsWith("http://") || line.startsWith("https://") -> line
                    line[0] == '/' -> {
                        val idx = url.indexOf('/', 9)
                        if (idx > 0) url.substring(0, idx) + line else line
                    }
                    else -> {
                        val idx = url.lastIndexOf('/')
                        url.substring(0, idx + 1) + line
                    }
                }
            }
            dealtFirst = true
        }
        return forwardUrl
    }
}
