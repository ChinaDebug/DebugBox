package com.tvbox.kotlin.core.common.util

import android.net.Uri

/** 投屏地址基础校验：只接受可跨设备访问的 http(s) 地址，拒绝本机回环地址 */
object CastUrlValidator {

    fun parseRemoteHttpUri(url: String): Uri? {
        if (url.any { it.isWhitespace() }) return null
        val lower = url.lowercase()
        if (!lower.startsWith("http://") && !lower.startsWith("https://")) return null
        val uri = Uri.parse(url)
        return uri.takeIf { !uri.host.isNullOrEmpty() }
    }

    fun isLoopbackHost(host: String): Boolean {
        val normalized = host.lowercase()
        return normalized == "localhost" || normalized == "::1" || normalized == "[::1]" ||
            normalized == "0.0.0.0" || normalized == "10.0.2.2" || normalized.startsWith("127.")
    }
}
