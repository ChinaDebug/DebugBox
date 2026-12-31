package com.tvbox.kotlin.core.server.cast.model

import com.google.gson.Gson
import com.google.gson.annotations.SerializedName

/** 投屏协议消息（Gson JSON），当前仅承载播放请求 */
data class CastMessage(
    @SerializedName("type")
    val type: MessageType,

    @SerializedName("data")
    val data: CastData? = null
) {

    /** 消息类型 */
    enum class MessageType {
        /** 播放 */
        PLAY
    }

    fun toJson(): String = Gson().toJson(this)

    companion object {
        fun fromJson(json: String): CastMessage? = try {
            Gson().fromJson(json, CastMessage::class.java)
        } catch (e: Exception) {
            null
        }
    }
}

/** 投屏数据：播放地址、标题、进度、请求头与弹幕内容 */
data class CastData(
    @SerializedName("url")
    val url: String? = null,

    @SerializedName("title")
    val title: String? = null,

    @SerializedName("position")
    val position: Long = 0,

    @SerializedName("headers")
    val headers: Map<String, String>? = null,

    /** 弹幕 XML/JSON 内容 */
    @SerializedName("danmakuData")
    val danmakuData: String? = null
)

/**
 * 设备信息。
 *
 * 用于接收端对外暴露自身标识与端口。
 */
data class DeviceInfo(
    @SerializedName("name")
    val name: String,

    @SerializedName("type")
    val type: String,

    @SerializedName("version")
    val version: String,

    @SerializedName("port")
    val port: Int = CastDevice.DEFAULT_CAST_PORT,

    /** 接收端 RemoteServer 推送端口，0 表示未上报（旧版接收端） */
    @SerializedName("remotePort")
    val remotePort: Int = 0
) {
    fun toJson(): String = Gson().toJson(this)

    companion object {
        fun fromJson(json: String): DeviceInfo? = try {
            Gson().fromJson(json, DeviceInfo::class.java)
        } catch (e: Exception) {
            null
        }
    }
}
