package com.tvbox.kotlin.core.network

import android.content.Context
import com.tvbox.kotlin.core.common.AppConstants
import com.tvbox.kotlin.core.common.LOG
import com.tvbox.kotlin.core.common.util.AppPreferences
import com.tvbox.kotlin.core.network.doh.DohUtil
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Cache
import okhttp3.ConnectionSpec
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.Interceptor
import okhttp3.MediaType
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import java.io.File
import java.io.FileOutputStream
import java.io.FilterInputStream
import java.io.InputStream
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

/**
 * 全局 OkHttp 客户端封装。
 * Hilt 单例懒加载，提供同步 GET/POST、流式读取、文件下载与 DoH 支持。
 * 同步方法内部走 OkHttp 同步执行，禁止在主线程调用，调用方需自行切换 IO 线程。
 */
@Singleton
class OkHttpHelper @Inject constructor(
    @ApplicationContext private val context: Context,
    private val preferences: AppPreferences,
    private val dohUtil: DohUtil,
    private val sslCompat: SSLSocketFactoryCompat
) {
    /** 磁盘缓存目录异常（存储满/权限）时降级为无缓存客户端，避免整个 client 构建失败导致订阅拉取必败 */
    private val httpCache: Cache? by lazy {
        runCatching { Cache(File(context.cacheDir, DIR_HTTP_CACHE), SIZE_HTTP_CACHE) }
            .onFailure { LOG.e(it) }
            .getOrNull()
    }

    @Volatile
    private var defaultClient: OkHttpClient? = null

    @Volatile
    private var noRedirectClient: OkHttpClient? = null

    @Volatile
    private var checkApiClient: OkHttpClient? = null

    @Volatile
    private var http11Client: OkHttpClient? = null

    /** 订阅配置专用 client（收紧超时），随 [rebuildClients] 一并重建 */
    @Volatile
    private var configClient: OkHttpClient? = null

    /** 弹幕专用 client（放宽读超时），随 [rebuildClients] 一并重建 */
    @Volatile
    private var danmuClient: OkHttpClient? = null

    @Volatile
    private var danmuClientReadTimeoutMs: Long = 0L

    /** 内存级 Cookie Jar，跨请求复用会话；登出/切换账号时调用 [clearCookies] */
    val cookieJar: InMemoryCookieJar by lazy { InMemoryCookieJar() }

    /**
     * UA 轮换池：默认内置常见 UA，外部可通过 [setUaPool] 注入自定义列表。
     * 通过 [nextUserAgent] 取下一个 UA，未配置池时回落到默认 UA。
     */
    @Volatile
    private var uaPool: List<String> = DEFAULT_UA_POOL

    /** 配置 UA 轮换池，传入空列表则恢复默认池 */
    fun setUaPool(pool: List<String>) {
        uaPool = if (pool.isEmpty()) DEFAULT_UA_POOL else pool.distinct()
        uaIndex = 0
    }

    @Volatile
    private var uaIndex: Int = 0

    /** 取下一个轮换 UA；池中只有一个时直接返回 */
    @Synchronized
    fun nextUserAgent(): String {
        val pool = uaPool
        if (pool.size <= 1) return pool.first()
        val ua = pool[uaIndex % pool.size]
        uaIndex = (uaIndex + 1) % pool.size
        return ua
    }

    /** 清空全部 Cookie，用于登出/切换账号 */
    fun clearCookies() = cookieJar.clear()

    /** 清空指定 host 的 Cookie */
    fun clearCookiesForHost(host: String) = cookieJar.clearForHost(host)

    /** 默认全局 OkHttpClient，跟随重定向 */
    fun client(): OkHttpClient = synchronized(this) {
        defaultClient ?: buildClient(followRedirects = true).also { defaultClient = it }
    }

    /** 不跟随重定向的 OkHttpClient，用于抓取跳转地址 */
    fun noRedirectClient(): OkHttpClient = synchronized(this) {
        noRedirectClient ?: buildClient(followRedirects = false).also { noRedirectClient = it }
    }

    /** 短超时 OkHttpClient，用于订阅地址探活与更新检测 */
    fun checkApiClient(): OkHttpClient = synchronized(this) {
        checkApiClient ?: buildCheckClient().also { checkApiClient = it }
    }

    /**
     * 订阅/配置拉取专用：固定 HTTP/1.1。
     * 部分服务器的 h2 实现有流控/首包缺陷，同一订阅地址在个别设备或网络下会握手成功但读不到内容，
     * 退回 1.1 可稳定拿到配置；其余能力（DoH、TLS 兼容、Cookie）与全局 client 一致。
     */
    fun http11Client(): OkHttpClient = synchronized(this) {
        http11Client ?: buildClient(followRedirects = true, http11 = true).also { http11Client = it }
    }

    /**
     * 订阅配置专用：在 [http11Client] 基础上收紧超时。
     * 拉取配置只是一份文本，失败时应尽快回退本地缓存，不能让用户等满两个全局超时周期。
     */
    fun configClient(): OkHttpClient = synchronized(this) {
        configClient ?: http11Client().newBuilder()
            .connectTimeout(8, TimeUnit.SECONDS)
            .readTimeout(15, TimeUnit.SECONDS)
            .writeTimeout(15, TimeUnit.SECONDS)
            .callTimeout(20, TimeUnit.SECONDS)
            .build()
            .also { configClient = it }
    }

    /** 重建全部客户端实例（DoH 等客户端级配置变更后调用，使新配置立即生效） */
    fun rebuildClients() {
        synchronized(this) {
            defaultClient = null
            noRedirectClient = null
            checkApiClient = null
            http11Client = null
            configClient = null
            danmuClient = null
            danmuClientReadTimeoutMs = 0L
        }
    }

    /** 同步 GET 请求，返回响应体字符串，异常返回空串 */
    fun get(url: String, headers: Map<String, String> = emptyMap()): String =
        executeString(buildGetRequest(url, headers))

    /**
     * 带自定义读超时的同步 GET，异常返回空串。
     * 弹幕接口单集数据可达数 MB、冷缓存耗时 20 秒以上，全局 30 秒读超时容易被截断，
     * 这里仅对弹幕请求放宽读超时，不影响其他接口。
     */
    fun getWithReadTimeout(
        url: String,
        readTimeoutMs: Long,
        headers: Map<String, String> = emptyMap()
    ): String = executeString(buildGetRequest(url, headers), danmuClient(readTimeoutMs))

    /** 弹幕专用 client：共享全局连接池与 Cookie，仅读超时不同，按超时值缓存复用 */
    private fun danmuClient(readTimeoutMs: Long): OkHttpClient = synchronized(this) {
        danmuClient?.takeIf { danmuClientReadTimeoutMs == readTimeoutMs }
            ?: newBuilder()
                .readTimeout(readTimeoutMs, TimeUnit.MILLISECONDS)
                .build()
                .also {
                    danmuClient = it
                    danmuClientReadTimeoutMs = readTimeoutMs
                }
    }

    /** 同步 GET 请求，返回响应体原始字节，异常返回空数组（用于调用方自定义解码） */
    fun getBytes(url: String, headers: Map<String, String> = emptyMap()): ByteArray {
        return try {
            client().newCall(buildGetRequest(url, headers)).execute().use { response ->
                response.body.bytes()
            }
        } catch (e: Exception) {
            LOG.e(e)
            ByteArray(0)
        }
    }

    /** 同步 POST 请求，body 默认 JSON，异常返回空串 */
    fun post(url: String, body: String, headers: Map<String, String> = emptyMap()): String =
        executeString(buildPostRequest(url, body, headers))

    /** 同步获取响应流，调用方负责关闭返回的 InputStream */
    fun stream(url: String, headers: Map<String, String> = emptyMap()): InputStream {
        val request = buildGetRequest(url, headers)
        val response = client().newCall(request).execute()
        val body = response.body
        val raw = body.byteStream()
        return object : FilterInputStream(raw) {
            override fun close() {
                try {
                    super.close()
                } finally {
                    response.close()
                }
            }
        }
    }

    /** 协程下载文件，progress 回调 0..1 进度，成功返回 true */
    suspend fun download(
        url: String,
        destFile: File,
        progress: ((Float) -> Unit)? = null
    ): Boolean = withContext(Dispatchers.IO) {
        val request = buildGetRequest(url, emptyMap())
        var response: Response? = null
        try {
            response = client().newCall(request).execute()
            if (!response.isSuccessful) return@withContext false
            val body = response.body
            val total = body.contentLength()
            destFile.parentFile?.mkdirs()
            body.byteStream().use { input ->
                FileOutputStream(destFile).use { out ->
                    val buffer = ByteArray(BUFFER_SIZE)
                    var read = 0L
                    while (true) {
                        val n = input.read(buffer)
                        if (n == -1) break
                        out.write(buffer, 0, n)
                        read += n
                        if (total > 0) progress?.invoke(read.toFloat() / total.toFloat())
                    }
                    out.flush()
                }
            }
            true
        } catch (e: Exception) {
            LOG.e(e)
            false
        } finally {
            response?.close()
        }
    }

    /** 基于全局 client 创建新 builder，共享连接池，供上层（如播放器）自定义 */
    fun newBuilder(): OkHttpClient.Builder = client().newBuilder()

    private fun executeString(request: Request, client: OkHttpClient = client()): String = try {
        client.newCall(request).execute().use { response ->
            response.body.string()
        }
    } catch (e: Exception) {
        LOG.e(e)
        ""
    }

    private fun buildGetRequest(url: String, headers: Map<String, String>): Request {
        val httpUrl = url.toHttpUrlOrNull() ?: throw IllegalArgumentException("invalid url: $url")
        val builder = Request.Builder().url(httpUrl).get()
        applyHeaders(builder, headers)
        return builder.build()
    }

    private fun buildPostRequest(url: String, body: String, headers: Map<String, String>): Request {
        val httpUrl = url.toHttpUrlOrNull() ?: throw IllegalArgumentException("invalid url: $url")
        val mediaType = resolveContentType(headers)
        val requestBody = body.toRequestBody(mediaType)
        val builder = Request.Builder().url(httpUrl).post(requestBody)
        // Content-Type 由 requestBody 自动设置，避免重复
        applyHeaders(builder, headers.filterKeys { !it.equals("Content-Type", ignoreCase = true) })
        return builder.build()
    }

    private fun resolveContentType(headers: Map<String, String>): MediaType {
        val raw = headers.entries
            .firstOrNull { it.key.equals("Content-Type", ignoreCase = true) }?.value
        return raw?.toMediaTypeOrNull() ?: JSON
    }

    private fun applyHeaders(builder: Request.Builder, headers: Map<String, String>) {
        builder.header("User-Agent", USER_AGENT)
        headers.forEach { (k, v) -> builder.header(k, v) }
    }

    private fun buildClient(followRedirects: Boolean, http11: Boolean = false): OkHttpClient {
        val builder = OkHttpClient.Builder()
            .connectionSpecs(getConnectionSpecs())
            .retryOnConnectionFailure(true)
            .followRedirects(followRedirects)
            .followSslRedirects(followRedirects)
            .connectTimeout(CONNECT_TIMEOUT_MS, TimeUnit.MILLISECONDS)
            .readTimeout(READ_TIMEOUT_MS, TimeUnit.MILLISECONDS)
            .writeTimeout(WRITE_TIMEOUT_MS, TimeUnit.MILLISECONDS)
            .dns(HostsDns(dohUtil.choose()))
            .cookieJar(cookieJar)
        httpCache?.let { builder.cache(it) }
        if (http11) builder.protocols(listOf(Protocol.HTTP_1_1))
        applySsl(builder)
        return builder.build()
    }

    private fun buildCheckClient(): OkHttpClient {
        val builder = OkHttpClient.Builder()
            .connectionSpecs(getConnectionSpecs())
            .retryOnConnectionFailure(true)
            .followRedirects(true)
            .followSslRedirects(true)
            .connectTimeout(CHECK_TIMEOUT_MS, TimeUnit.MILLISECONDS)
            .readTimeout(CHECK_TIMEOUT_MS, TimeUnit.MILLISECONDS)
            .writeTimeout(CHECK_TIMEOUT_MS, TimeUnit.MILLISECONDS)
            .dns(HostsDns(dohUtil.choose()))
        applySsl(builder)
        return builder.build()
    }

    /**
     * 固定使用系统 TLS 栈，不注入内置 Conscrypt。
     *
     * 内置 Conscrypt（BoringSSL）已移除 DHE 等传统套件，只要 APK 里带着 org.conscrypt，
     * OkHttp 会切到 Conscrypt 平台适配层，订阅源强制启用这些套件时抛
     * "cipherSuite TLS_DHE_RSA_WITH_AES_128_CBC_SHA is not supported"，
     * 导致分类、扩展 jar、Go 引擎更新全部失败（Android 7~9 均会触发）。
     * 系统 TLS 栈仍保留 DHE，[SSLSocketFactoryCompat] 可据此按 socket 能力启用传统套件。
     */
    private fun applySsl(builder: OkHttpClient.Builder) {
        try {
            builder.sslSocketFactory(sslCompat, sslCompat.trustManager())
        } catch (e: Throwable) {
            LOG.e(e)
        }
    }

    private fun getConnectionSpecs(): List<ConnectionSpec> = listOf(
        // 不硬编码 TLS 版本：内置 MODERN_TLS/COMPATIBLE_TLS 的 tlsVersions 含 TLSv1.1，
        // 在 Android 16+（provider 已移除 TLSv1.1）上 OkHttp fallback 时 setEnabledProtocols
        // 会抛 "protocol TLSv1.1 is not supported"；allEnabledTlsVersions 让 OkHttp 不覆盖
        // 协议列表，按设备实际支持的版本握手，兼容旧 TLS 源
        ConnectionSpec.Builder(ConnectionSpec.MODERN_TLS)
            .allEnabledTlsVersions()
            .allEnabledCipherSuites()
            .build(),
        ConnectionSpec.CLEARTEXT
    )

    companion object {
        private const val DIR_HTTP_CACHE = "okhttp"
        private const val SIZE_HTTP_CACHE: Long = 50L * 1024L * 1024L
        private const val BUFFER_SIZE = 8 * 1024
        private const val CHECK_TIMEOUT_MS = 5_000L

        private val JSON = "application/json; charset=utf-8".toMediaType()
        private val USER_AGENT = AppConstants.UA_DEFAULT
        private val CONNECT_TIMEOUT_MS = TimeUnit.SECONDS.toMillis(AppConstants.TIMEOUT_CONNECT.toLong())
        private val READ_TIMEOUT_MS = TimeUnit.SECONDS.toMillis(AppConstants.TIMEOUT_READ.toLong())
        private val WRITE_TIMEOUT_MS = TimeUnit.SECONDS.toMillis(AppConstants.TIMEOUT_WRITE.toLong())

        /** 默认 UA 轮换池，涵盖常见移动/桌面 UA，外部可通过 [setUaPool] 替换 */
        private val DEFAULT_UA_POOL: List<String> = listOf(
            AppConstants.UA_DEFAULT,
            "Mozilla/5.0 (Linux; Android 13; Pixel 7) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Mobile Safari/537.36",
            "Mozilla/5.0 (Linux; Android 12; SM-G991B) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/119.0.0.0 Mobile Safari/537.36",
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Safari/537.36",
            "Mozilla/5.0 (Macintosh; Intel Mac OS X 10_15_7) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Safari/537.36"
        )
    }
}
