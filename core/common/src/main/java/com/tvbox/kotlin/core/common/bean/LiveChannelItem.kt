package com.tvbox.kotlin.core.common.bean

/** 单个直播频道 */
class LiveChannelItem {
    /** 频道索引号 */
    var channelIndex: Int = 0

    /** 频道号 */
    var channelNum: Int = 0

    /** 频道名称 */
    var channelName: String? = null

    /** 频道自带台标地址（m3u 源 #EXTINF 的 tvg-logo / JSON 源 logo 字段），优先于订阅地址 logo 字段 */
    var tvgLogo: String? = null

    var channelSourceNames: ArrayList<String>? = null

    var channelUrls: ArrayList<String>? = null
        set(value) {
            field = value
            sourceNum = value?.size ?: 0
        }

    /** 与 [channelUrls] 一一对应的线路 UA（m3u 源 `#EXTVLCOPT:http-user-agent`），无配置为 null */
    var channelUserAgents: ArrayList<String?>? = null

    var sourceIndex: Int = 0
    var sourceNum: Int = 0
    var include_back: Boolean = false

    /** 频道级回看配置（优先于分组配置） */
    var catchup: LiveCatchup? = null

    fun preSource() {
        sourceIndex--
        if (sourceIndex < 0) sourceIndex = sourceNum - 1
    }

    fun nextSource() {
        sourceIndex++
        if (sourceIndex == sourceNum) sourceIndex = 0
    }

    fun getUrl(): String? = channelUrls?.getOrNull(sourceIndex)

    /** 当前线路的 UA；m3u 源通过 `#EXTVLCOPT:http-user-agent` 指定 */
    fun getUserAgent(): String? = channelUserAgents?.getOrNull(sourceIndex)?.takeIf { it.isNotBlank() }

    fun getSourceName(): String? = channelSourceNames?.getOrNull(sourceIndex)

    /** 浅拷贝：换源复用同一对象时 StateFlow 引用相等不发射，拷贝新实例用于强制发射刷新 UI */
    fun copy(): LiveChannelItem = LiveChannelItem().apply {
        channelIndex = this@LiveChannelItem.channelIndex
        channelNum = this@LiveChannelItem.channelNum
        channelName = this@LiveChannelItem.channelName
        tvgLogo = this@LiveChannelItem.tvgLogo
        channelSourceNames = this@LiveChannelItem.channelSourceNames
        channelUrls = this@LiveChannelItem.channelUrls
        channelUserAgents = this@LiveChannelItem.channelUserAgents
        sourceIndex = this@LiveChannelItem.sourceIndex
        sourceNum = this@LiveChannelItem.sourceNum
        include_back = this@LiveChannelItem.include_back
        catchup = this@LiveChannelItem.catchup
    }
}
