package com.tvbox.kotlin.core.player

import android.content.Context
import com.tvbox.kotlin.core.common.util.AppPreferences

/** 画面比例模式 */
enum class PictureScaleMode {
    /** 保持片源比例完整显示，比例不符时留黑边 */
    Fit,

    /** 保持片源比例铺满画面层，裁掉溢出部分 */
    Crop,

    /** 拉伸到画面层尺寸，允许变形 */
    Stretch,

    /** 按片源像素 1:1 居中裁切 */
    Original,
}

/**
 * 画面比例是否可用：只有装配了 GL 效果链时才能做裁切/拉伸/1:1 采样；
 * 直出（10bit HDR 摘链、软解直写 Surface）由 [MyVideoView] 置为 false，
 * 播放器设置面板据此隐藏画面比例入口。
 */
object PictureScaleAvailability {
    @Volatile
    var available: Boolean = true
}

/**
 * 画面比例偏好与运行时参数。
 *
 * 偏好只在主线程写入；GL 线程逐帧读取模式与视频尺寸，不访问存储。
 */
object PictureScaleSettings {

    private const val KEY = "picture_scale_mode"

    @Volatile
    private var cached = PictureScaleMode.Fit

    @Volatile
    private var videoWidth = 0

    @Volatile
    private var videoHeight = 0

    @Volatile
    private var pixelRatio = 1f

    /** 画面层在宿主中的显示矩形尺寸：决定裁切/1:1 几何，缓冲分辨率变化不影响它 */
    @Volatile
    private var displayWidth = 0

    @Volatile
    private var displayHeight = 0

    fun load(context: Context) {
        cached = byName(AppPreferences.getShared(context).getString(KEY, PictureScaleMode.Fit.name))
    }

    private fun byName(name: String?): PictureScaleMode =
        PictureScaleMode.entries.firstOrNull { it.name == name } ?: PictureScaleMode.Fit

    fun current(): PictureScaleMode = cached

    fun set(context: Context, mode: PictureScaleMode) {
        cached = mode
        AppPreferences.getShared(context).putSync(KEY, mode.name)
    }

    /** 更新片源显示尺寸：宽高为解码像素，[par] 用于修正非方形像素片源 */
    fun updateVideo(width: Int, height: Int, par: Float) {
        videoWidth = width.coerceAtLeast(0)
        videoHeight = height.coerceAtLeast(0)
        pixelRatio = if (par > 0f) par else 1f
    }

    /** 更新画面层显示矩形尺寸（宿主像素）：逐帧几何按该尺寸计算，与渲染缓冲解耦 */
    fun updateDisplaySize(width: Int, height: Int) {
        displayWidth = width.coerceAtLeast(0)
        displayHeight = height.coerceAtLeast(0)
    }

    fun displayWidth(): Int = displayWidth

    fun displayHeight(): Int = displayHeight

    fun videoWidth(): Int = videoWidth

    fun videoHeight(): Int = videoHeight

    fun pixelWidthHeightRatio(): Float = pixelRatio

    /**
     * 计算采样变换并写入 [out]：`[scaleX, scaleY, offsetX, offsetY]`。
     *
     * 只表达"从源纹理的哪块区域取样"，输出帧尺寸由调用方决定；
     * 效果链输入纹理的宽高已按显示比例处理，这里不再叠加像素宽高比。
     * 复用调用方数组，避免逐帧分配。
     */
    fun uvTransform(out: FloatArray, outWidth: Int, outHeight: Int, srcWidth: Int, srcHeight: Int) {
        out[0] = 1f
        out[1] = 1f
        out[2] = 0f
        out[3] = 0f
        if (outWidth <= 0 || outHeight <= 0 || srcWidth <= 0 || srcHeight <= 0) return
        when (cached) {
            PictureScaleMode.Fit, PictureScaleMode.Stretch -> Unit
            PictureScaleMode.Crop -> {
                val outRatio = outWidth.toFloat() / outHeight
                val srcRatio = srcWidth.toFloat() / srcHeight
                if (srcRatio > outRatio) {
                    val scale = (outRatio / srcRatio).coerceIn(0f, 1f)
                    out[0] = scale
                    out[2] = (1f - scale) / 2f
                } else {
                    val scale = (srcRatio / outRatio).coerceIn(0f, 1f)
                    out[1] = scale
                    out[3] = (1f - scale) / 2f
                }
            }

            PictureScaleMode.Original -> {
                // 1:1 像素按片源原始像素计算（增强链可能已放大纹理尺寸）；
                // 片源大于输出时中心裁切，小于输出时由 shader 在黑边区域填充
                val srcPixelWidth = if (videoWidth > 0) videoWidth else srcWidth
                val srcPixelHeight = if (videoHeight > 0) videoHeight else srcHeight
                val scaleX = outWidth / srcPixelWidth.toFloat()
                val scaleY = outHeight / srcPixelHeight.toFloat()
                out[0] = scaleX
                out[1] = scaleY
                out[2] = (1f - scaleX) / 2f
                out[3] = (1f - scaleY) / 2f
            }
        }
    }
}
