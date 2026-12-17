package com.tvbox.kotlin.app.di

import android.content.Context
import com.google.gson.JsonObject
import com.tvbox.kotlin.core.common.AppConstants
import com.tvbox.kotlin.core.common.bean.DriveFolderFile
import com.tvbox.kotlin.core.common.util.StorageDriveType
import com.tvbox.kotlin.core.network.OkHttpHelper
import com.tvbox.kotlin.core.ui.DriveBrowser
import com.tvbox.kotlin.core.ui.DriveListResult
import com.tvbox.kotlin.core.ui.R as uiR
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.net.URI
import java.net.URLDecoder
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject

/** Gson JsonObject 兼容扩展：键不存在或为 null 时返回 null */
private fun JsonObject.optStringOrNull(key: String): String? {
    if (!has(key) || get(key).isJsonNull) return null
    return try { get(key).asString } catch (_: Throwable) { null }
}

/**
 * 网盘文件浏览实现。
 *
 * - LOCAL：通过 [File] API 浏览本地目录；
 * - WEBDAV：通过 PROPFIND 请求浏览目录，Basic 认证；
 * - ALISTWEB：登录换取 token 后通过 Alist API 浏览，播放地址由 /api/fs/get 按需换取。
 */
@Singleton
class DriveBrowserImpl @Inject constructor(
    @ApplicationContext private val context: Context,
    private val okHttpHelper: OkHttpHelper
) : DriveBrowser {

    /** Alist 登录态：空 token 表示匿名可用，failed 表示配置了密码但登录失败 */
    private data class AlistAuth(val token: String?, val failed: Boolean)

    /** Alist 登录结果缓存：key = 地址|用户名|密码，避免每次目录/文件请求都重复登录 */
    private val alistAuthCache = ConcurrentHashMap<String, AlistAuth>()

    private companion object {
        val JSON_MEDIA = "application/json; charset=utf-8".toMediaType()

        const val PROPFIND_BODY = """<?xml version="1.0" encoding="utf-8"?>
<D:propfind xmlns:D="DAV:">
<D:prop>
<D:displayname/>
<D:resourcetype/>
<D:getcontentlength/>
<D:getlastmodified/>
</D:prop>
</D:propfind>"""

        /** XML 元素匹配允许任意命名空间前缀（d:/D:/ns0: 等），避免个别服务端解析为空 */
        val XML_HREF = Regex("""<(?:[\w.-]+:)?href(?:\s[^>]*)?>([^<]*)</(?:[\w.-]+:)?href>""", RegexOption.IGNORE_CASE)
        val XML_COLLECTION = Regex("""<(?:[\w.-]+:)?collection(?:\s[^>]*)?/?>""", RegexOption.IGNORE_CASE)
        val XML_DISPLAY_NAME = Regex(
            """<(?:[\w.-]+:)?displayname(?:\s[^>]*)?>([^<]*)</(?:[\w.-]+:)?displayname>""",
            RegexOption.IGNORE_CASE,
        )
        val XML_LAST_MODIFIED = Regex(
            """<(?:[\w.-]+:)?getlastmodified(?:\s[^>]*)?>([^<]*)</(?:[\w.-]+:)?getlastmodified>""",
            RegexOption.IGNORE_CASE,
        )
        val XML_RESPONSE = Regex("""<(?:[\w.-]+:)?response(?:\s[^>]*)?>""", RegexOption.IGNORE_CASE)
    }

    override suspend fun listFiles(
        drive: DriveFolderFile,
        path: DriveFolderFile?
    ): DriveListResult = withContext(Dispatchers.IO) {
        val type = drive.getDriveType() ?: return@withContext DriveListResult()
        when (type) {
            StorageDriveType.TYPE.LOCAL -> DriveListResult(listLocalFiles(drive, path))
            StorageDriveType.TYPE.WEBDAV -> listWebDavFiles(drive, path)
            StorageDriveType.TYPE.ALISTWEB -> listAlistFiles(drive, path)
        }
    }

    override suspend fun resolveFileUrl(
        drive: DriveFolderFile,
        file: DriveFolderFile
    ): String? = withContext(Dispatchers.IO) {
        if (drive.getDriveType() == StorageDriveType.TYPE.ALISTWEB) {
            resolveAlistUrl(drive, file)
        } else {
            file.fileUrl
        }
    }

    private fun authError(): String = context.getString(uiR.string.drive_err_auth)

    private fun requestError(): String = context.getString(uiR.string.drive_err_request)

    /** 浏览本地目录 */
    private fun listLocalFiles(
        drive: DriveFolderFile,
        path: DriveFolderFile?
    ): List<DriveFolderFile> {
        val config = drive.getConfig() ?: return emptyList()
        val rootPath = config.optStringOrNull("url") ?: return emptyList()
        val currentPath = if (path != null) {
            "$rootPath/${path.getAccessingPathStr()}${path.name}"
        } else {
            rootPath
        }
        val dir = File(currentPath)
        if (!dir.exists() || !dir.isDirectory) return emptyList()
        return dir.listFiles()?.map { file ->
            DriveFolderFile(
                parent = path ?: drive,
                name = file.name,
                version = 0,
                isFile = file.isFile,
                fileType = file.extension,
                lastModifiedDate = file.lastModified()
            ).apply {
                fileUrl = file.absolutePath
            }
        } ?: emptyList()
    }

    /** 浏览 WebDAV 目录（PROPFIND） */
    private fun listWebDavFiles(
        drive: DriveFolderFile,
        path: DriveFolderFile?
    ): DriveListResult {
        val config = drive.getConfig() ?: return DriveListResult(error = requestError())
        val rootUrl = webDavRootUrl(config) ?: return DriveListResult(error = requestError())
        val cred = drive.getWebDAVBase64Credential()
        val currentUrl = if (path != null) buildPath(rootUrl, path) else rootUrl
        val (code, body) = propFind(currentUrl, cred)
        return when {
            code == 401 || code == 403 -> DriveListResult(error = authError())
            code !in 200..299 || body.isBlank() -> DriveListResult(error = requestError())
            else -> DriveListResult(parseWebDavResponse(body, path ?: drive, currentUrl))
        }
    }

    /** WebDAV 根地址：配置的 url 拼接初始路径，统一以 / 结尾（目录请求的规范形式） */
    private fun webDavRootUrl(config: JsonObject): String? {
        val base = config.optStringOrNull("url")?.removeSuffix("/") ?: return null
        val initPath = config.optStringOrNull("initPath")?.trim('/').orEmpty()
        return if (initPath.isEmpty()) "$base/" else "$base/$initPath/"
    }

    /** 发送 WebDAV PROPFIND 请求，返回状态码与响应体 */
    private fun propFind(url: String, credential: String?): Pair<Int, String> {
        val builder = Request.Builder()
            .url(url)
            .method("PROPFIND", PROPFIND_BODY.toRequestBody("application/xml; charset=utf-8".toMediaType()))
            .header("Depth", "1")
            .header("User-Agent", AppConstants.UA_DEFAULT)
        if (credential != null) {
            builder.header("Authorization", "Basic $credential")
        }
        return try {
            okHttpHelper.client().newCall(builder.build()).execute().use { response ->
                response.code to response.body.string()
            }
        } catch (_: Throwable) {
            0 to ""
        }
    }

    /** 构建 WebDAV 请求路径（rootUrl 已带尾部 /，目录请求同样以 / 结尾避免服务端 301） */
    private fun buildPath(rootUrl: String, path: DriveFolderFile): String {
        val pathStr = path.getAccessingPathStr() + (path.name ?: "")
        return "$rootUrl$pathStr/"
    }

    /** 解析 WebDAV PROPFIND 响应 */
    private fun parseWebDavResponse(
        response: String,
        parent: DriveFolderFile,
        currentUrl: String
    ): List<DriveFolderFile> {
        val result = ArrayList<DriveFolderFile>()
        val currentPath = normalizeWebDavPath(currentUrl)
        for (entry in XML_RESPONSE.split(response)) {
            val href = XML_HREF.find(entry)?.groupValues?.get(1)?.trim().orEmpty()
            if (href.isEmpty()) continue
            // Depth:1 响应含当前目录自身，跳过以避免重复条目
            if (normalizeWebDavPath(href) == currentPath) continue
            val displayName = XML_DISPLAY_NAME.find(entry)?.groupValues?.get(1)?.trim().orEmpty()
            // displayname 缺失时回退 href 尾段，需 URL 解码才能显示中文名
            val name = if (displayName.isNotEmpty()) displayName
            else decodePathSegment(href.substringAfterLast('/'))
            if (name.isEmpty()) continue
            val isCollection = XML_COLLECTION.containsMatchIn(entry)
            val file = DriveFolderFile(
                parent = parent,
                name = name,
                version = 0,
                isFile = !isCollection,
                fileType = name.substringAfterLast(".", ""),
                lastModifiedDate = parseHttpDate(
                    XML_LAST_MODIFIED.find(entry)?.groupValues?.get(1)
                )
            )
            if (!isCollection) file.fileUrl = resolveWebDavUrl(currentUrl, href)
            result.add(file)
        }
        return result
    }

    /** 归一化 WebDAV href / URL 为解码后的路径，用于识别当前目录自身 */
    private fun normalizeWebDavPath(raw: String): String {
        var path = raw
        if (path.contains("://")) path = path.substringAfter("://").substringAfter('/', "")
        path = path.substringBefore('?').substringBefore('#')
        path = decodePathSegment(path)
        return "/" + path.trim('/')
    }

    /** 由响应 href 还原完整文件地址（href 可能是绝对路径或完整 URL） */
    private fun resolveWebDavUrl(currentUrl: String, href: String): String {
        if (href.startsWith("http://", ignoreCase = true) || href.startsWith("https://", ignoreCase = true)) {
            return href
        }
        return runCatching {
            val base = URI(if (currentUrl.endsWith("/")) currentUrl else "$currentUrl/")
            base.resolve(href).toString()
        }.getOrDefault(href)
    }

    /** URL 路径片段解码：路径中的 '+' 是字面量，先转义再解码，避免被当作空格 */
    private fun decodePathSegment(raw: String): String =
        runCatching { URLDecoder.decode(raw.replace("+", "%2B"), "UTF-8") }.getOrDefault(raw)

    /** 解析 HTTP 日期（RFC1123/RFC850/asctime），失败返回 null */
    private fun parseHttpDate(raw: String?): Long? {
        val value = raw?.trim().orEmpty()
        if (value.isEmpty()) return null
        val patterns = listOf(
            "EEE, dd MMM yyyy HH:mm:ss zzz",
            "EEEE, dd-MMM-yy HH:mm:ss zzz",
            "EEE MMM d HH:mm:ss yyyy",
        )
        for (pattern in patterns) {
            val time = runCatching {
                SimpleDateFormat(pattern, Locale.US).apply { isLenient = true }.parse(value)?.time
            }.getOrNull()
            if (time != null) return time
        }
        return null
    }

    /** 浏览 Alist 目录 */
    private fun listAlistFiles(
        drive: DriveFolderFile,
        path: DriveFolderFile?
    ): DriveListResult {
        val config = drive.getConfig() ?: return DriveListResult(error = requestError())
        val baseUrl = config.optStringOrNull("url")?.removeSuffix("/")
            ?: return DriveListResult(error = requestError())
        val auth = alistAuth(baseUrl, config)
        if (auth.failed) return DriveListResult(error = authError())
        val currentPath = alistPath(config, path)
        val password = config.optStringOrNull("password").orEmpty()
        val body = JSONObject().apply {
            put("path", currentPath)
            put("page", 1)
            put("per_page", 0)
            put("refresh", false)
            // Alist 的目录密码参数，非加密目录会被服务端忽略
            if (password.isNotEmpty()) put("password", password)
        }
        val (httpCode, response) = try {
            postJson("$baseUrl/api/fs/list", body.toString(), auth.token)
        } catch (_: Throwable) {
            return DriveListResult(error = requestError())
        }
        val json = runCatching { JSONObject(response) }.getOrNull()
            ?: return DriveListResult(error = requestError())
        val code = json.optInt("code", httpCode)
        if (code == 401 || code == 403) return DriveListResult(error = authError())
        if (code != 200) {
            return DriveListResult(error = json.optString("message").ifEmpty { requestError() })
        }
        val content = json.optJSONObject("data")?.optJSONArray("content")
            ?: return DriveListResult()
        val result = ArrayList<DriveFolderFile>(content.length())
        for (i in 0 until content.length()) {
            val item = content.optJSONObject(i) ?: continue
            val name = item.optString("name")
            if (name.isEmpty()) continue
            val isDir = item.optBoolean("is_dir", false)
            result.add(
                DriveFolderFile(
                    parent = path ?: drive,
                    name = name,
                    version = 0,
                    isFile = !isDir,
                    fileType = name.substringAfterLast(".", ""),
                    lastModifiedDate = parseAlistTime(item)
                )
            )
        }
        return DriveListResult(result)
    }

    /** Alist 文件直链：目录列表不含 raw_url，需按路径调用 /api/fs/get 换取 */
    private fun resolveAlistUrl(drive: DriveFolderFile, file: DriveFolderFile): String? {
        // 列表已带绝对地址时直接使用
        file.fileUrl?.takeIf { it.startsWith("http", ignoreCase = true) }?.let { return it }
        val config = drive.getConfig() ?: return file.fileUrl
        val baseUrl = config.optStringOrNull("url")?.removeSuffix("/") ?: return file.fileUrl
        val auth = alistAuth(baseUrl, config)
        if (auth.failed) return null
        val password = config.optStringOrNull("password").orEmpty()
        val body = JSONObject().apply {
            put("path", alistPath(config, file))
            if (password.isNotEmpty()) put("password", password)
        }
        val (httpCode, response) = try {
            postJson("$baseUrl/api/fs/get", body.toString(), auth.token)
        } catch (_: Throwable) {
            return null
        }
        val json = runCatching { JSONObject(response) }.getOrNull() ?: return null
        val code = json.optInt("code", httpCode)
        if (code != 200) return null
        val data = json.optJSONObject("data") ?: return null
        val raw = data.optString("raw_url").ifEmpty { data.optString("url") }
        if (raw.isEmpty()) return null
        return absolutize(baseUrl, raw)
    }

    /** raw_url 可能是站内相对路径，按网盘根地址补全为绝对地址 */
    private fun absolutize(baseUrl: String, raw: String): String {
        if (raw.startsWith("http://", ignoreCase = true) || raw.startsWith("https://", ignoreCase = true)) {
            return raw
        }
        return runCatching { URI("$baseUrl/").resolve(raw).toString() }
            .getOrDefault("$baseUrl/$raw")
    }

    /** Alist 登录态：配置了密码则登录换取 token，未配置密码按匿名访问 */
    private fun alistAuth(baseUrl: String, config: JsonObject): AlistAuth {
        val password = config.optStringOrNull("password").orEmpty()
        if (password.isEmpty()) return AlistAuth(null, false)
        val username = config.optStringOrNull("username")?.takeIf { it.isNotBlank() } ?: "admin"
        val key = "$baseUrl|$username|$password"
        alistAuthCache[key]?.let { return it }
        val token = try {
            val body = JSONObject().apply {
                put("username", username)
                put("password", password)
            }
            val (_, response) = postJson("$baseUrl/api/auth/login", body.toString(), null)
            val json = runCatching { JSONObject(response) }.getOrNull()
            if (json?.optInt("code") == 200) {
                json.optJSONObject("data")?.optString("token").orEmpty()
            } else {
                ""
            }
        } catch (_: Throwable) {
            ""
        }
        val auth = AlistAuth(token.ifEmpty { null }, token.isEmpty())
        alistAuthCache[key] = auth
        return auth
    }

    /** 目录/文件配置中的 Alist 初始路径 */
    private fun alistPath(config: JsonObject, path: DriveFolderFile?): String {
        val initPath = config.optStringOrNull("initPath")?.trim('/').orEmpty()
        val subPath = path?.let { (it.getAccessingPathStr() + (it.name ?: "")).trim('/') }.orEmpty()
        val parts = listOf(initPath, subPath).filter { it.isNotEmpty() }
        return if (parts.isEmpty()) "/" else "/" + parts.joinToString("/")
    }

    /** Alist 时间字段为 ISO8601 字符串，仅取日期时间部分用于排序 */
    private fun parseAlistTime(item: JSONObject): Long? {
        val raw = item.optString("modified").ifBlank { item.optString("created") }
        if (raw.length < 19) return null
        return runCatching {
            SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss", Locale.US)
                .apply { isLenient = false }
                .parse(raw.substring(0, 19))?.time
        }.getOrNull()
    }

    /** POST JSON 请求，返回 HTTP 状态码与响应体 */
    private fun postJson(url: String, body: String, token: String?): Pair<Int, String> {
        val builder = Request.Builder()
            .url(url)
            .post(body.toRequestBody(JSON_MEDIA))
            .header("User-Agent", AppConstants.UA_DEFAULT)
        if (!token.isNullOrEmpty()) builder.header("Authorization", token)
        return okHttpHelper.client().newCall(builder.build()).execute().use { response ->
            response.code to response.body.string()
        }
    }
}
