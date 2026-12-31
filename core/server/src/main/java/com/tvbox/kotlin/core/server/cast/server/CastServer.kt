package com.tvbox.kotlin.core.server.cast.server

import android.content.Context
import android.os.Build
import com.tvbox.kotlin.core.common.AppConstants
import com.tvbox.kotlin.core.common.LOG
import com.tvbox.kotlin.core.common.util.AppPreferences
import com.tvbox.kotlin.core.server.LocalServerPort
import com.tvbox.kotlin.core.server.cast.model.CastData
import com.tvbox.kotlin.core.server.cast.model.CastDevice
import com.tvbox.kotlin.core.server.cast.model.CastMessage
import com.tvbox.kotlin.core.server.cast.model.DeviceInfo
import fi.iki.elonen.NanoHTTPD
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.util.concurrent.TimeUnit
import kotlin.coroutines.CoroutineContext

/**
 * 投屏服务端：NanoHTTPD 接收 `/device/info` 与 `/cast/play` 请求，
 * 并通过 OkHttp 向目标设备发送投屏请求。
 */
class CastServer(
    context: Context,
    private val listener: CastServerListener
) : NanoHTTPD(CastDevice.DEFAULT_CAST_PORT), CoroutineScope {

    private val appContext = context.applicationContext

    private val job = SupervisorJob()
    override val coroutineContext: CoroutineContext
        get() = Dispatchers.IO + job

    private val client = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(10, TimeUnit.SECONDS)
        .build()

    @Volatile
    private var isRunning = false

    /** 启动投屏服务 */
    fun startServer(): Boolean {
        return try {
            if (!isRunning) {
                start()
                isRunning = true
            }
            true
        } catch (e: Exception) {
            LOG.e(TAG, "投屏服务启动失败: ${e.message}")
            false
        }
    }

    /** 停止投屏服务，保留 job 不取消以便重启 */
    fun stopServer() {
        if (isRunning) {
            stop()
            isRunning = false
        }
    }

    override fun serve(session: IHTTPSession): Response {
        val uri = session.uri ?: ""
        val method = session.method
        return when {
            uri == "/device/info" && method == Method.GET -> handleDeviceInfo()
            uri == "/cast/play" && method == Method.POST -> handlePlay(session)
            else -> newFixedLengthResponse(Response.Status.NOT_FOUND, MIME_PLAINTEXT, "Not Found")
        }
    }

    /** 处理设备信息请求 */
    private fun handleDeviceInfo(): Response {
        val deviceInfo = DeviceInfo(
            name = deviceName(),
            type = CastDevice.DEVICE_TYPE_TVBOX,
            version = "1.0",
            port = CastDevice.DEFAULT_CAST_PORT,
            remotePort = LocalServerPort.port
        )
        return newFixedLengthResponse(Response.Status.OK, "application/json", deviceInfo.toJson())
    }

    /** 投屏设备名：优先读取设置页配置的投屏设备名，缺省使用系统型号 */
    private fun deviceName(): String {
        return try {
            AppPreferences.getShared(appContext)
                .getString(AppConstants.CAST_DEVICE_NAME, Build.MODEL)
                .takeIf { it.isNotBlank() } ?: Build.MODEL
        } catch (t: Throwable) {
            Build.MODEL
        }
    }

    /** 处理播放请求 */
    private fun handlePlay(session: IHTTPSession): Response {
        return try {
            val body = readBody(session)
            val message = CastMessage.fromJson(body)
            if (message?.type == CastMessage.MessageType.PLAY) {
                launch(Dispatchers.Main) {
                    try {
                        listener.onPlayRequested(message.data)
                    } catch (e: Exception) {
                        LOG.e(TAG, "调用listener失败: ${e.message}")
                    }
                }
                newFixedLengthResponse(Response.Status.OK, MIME_PLAINTEXT, "OK")
            } else {
                newFixedLengthResponse(Response.Status.BAD_REQUEST, MIME_PLAINTEXT, "Invalid message")
            }
        } catch (e: Exception) {
            newFixedLengthResponse(Response.Status.INTERNAL_ERROR, MIME_PLAINTEXT, e.message)
        }
    }

    /** 读取请求体 */
    private fun readBody(session: IHTTPSession): String {
        val map = HashMap<String, String>()
        session.parseBody(map)
        return map["postData"] ?: ""
    }

    /** 发送投屏播放请求到指定设备 */
    fun sendPlay(device: CastDevice, data: CastData, callback: ((Boolean) -> Unit)? = null) {
        launch {
            var success = false
            try {
                val url = "http://${device.hostAddress}:${device.port}/cast/play"
                val mediaType = "application/json; charset=utf-8".toMediaTypeOrNull()
                val message = CastMessage(type = CastMessage.MessageType.PLAY, data = data)
                val requestBody = message.toJson().toRequestBody(mediaType)
                val request = Request.Builder().url(url).post(requestBody).build()
                client.newCall(request).execute().use { response ->
                    success = response.isSuccessful
                }
            } catch (e: Exception) {
                LOG.e(TAG, "发送消息失败: ${e.message}")
            }
            withContext(Dispatchers.Main) {
                callback?.invoke(success)
            }
        }
    }

    /** 投屏服务端监听器 */
    interface CastServerListener {
        fun onPlayRequested(data: CastData?)
    }

    companion object {
        private const val TAG = "CastServer"
    }
}
