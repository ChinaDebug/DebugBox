package com.tvbox.kotlin.core.player

import androidx.media3.common.C
import androidx.media3.exoplayer.upstream.DefaultLoadErrorHandlingPolicy
import androidx.media3.exoplayer.upstream.LoadErrorHandlingPolicy

/**
 * HLS 分片容错策略：分片临时加载失败（CDN 抖动/间歇性 404）时短重试等待恢复，
 * 兜底净化无法覆盖的偶发坏分片；重试窗口有限，不长时间阻塞播放。
 *
 * 保留父类的码率降级能力：网盘限速导致高码率变体持续超时时，降级到低码率继续播放，
 * 避免固定 4K 变体反复缓冲卡死（原版播放器即为此默认行为）。
 */
class HlsTolerantLoadErrorHandlingPolicy(
    private val maxRetries: Int = 5,
    private val retryDelayMs: Long = 1000L
) : DefaultLoadErrorHandlingPolicy() {

    override fun getMinimumLoadableRetryCount(dataType: Int): Int = maxRetries

    override fun getRetryDelayMsFor(loadErrorInfo: LoadErrorHandlingPolicy.LoadErrorInfo): Long {
        return if (loadErrorInfo.mediaLoadData.dataType == C.DATA_TYPE_MEDIA) {
            retryDelayMs
        } else {
            super.getRetryDelayMsFor(loadErrorInfo)
        }
    }
}
