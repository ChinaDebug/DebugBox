package com.tvbox.kotlin.core.design.component

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.tvbox.kotlin.core.common.util.WallpaperManager

/**
 * 壁纸沉浸背景：读取用户设置的壁纸，未设置时回退 [fallback] 默认背景。
 * 每次回到前台重新加载，保证设置页更换壁纸后立即生效。
 */
@Composable
fun PolarisWallpaperBackdrop(
    fallback: Painter,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    var reloadKey by remember { mutableIntStateOf(0) }

    DisposableEffect(lifecycleOwner) {
        val manager = WallpaperManager.getInstance()
        // 壁纸变更信号：设置弹窗内更换壁纸时页面不会 resume，靠该监听实时刷新背景
        val changeListener: () -> Unit = { reloadKey++ }
        var listenerRegistered = false
        fun registerChangeListener() {
            if (!listenerRegistered) {
                manager.addChangeListener(changeListener)
                listenerRegistered = true
            }
        }
        fun unregisterChangeListener() {
            if (listenerRegistered) {
                manager.removeChangeListener(changeListener)
                listenerRegistered = false
            }
        }
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                // 仅前台页面响应变更：后台页面同时触发会并发取消 loadWallpaper，导致前台刷新回调丢失
                Lifecycle.Event.ON_RESUME -> {
                    reloadKey++
                    registerChangeListener()
                }
                Lifecycle.Event.ON_PAUSE -> unregisterChangeListener()
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        if (lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) {
            registerChangeListener()
        }
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            unregisterChangeListener()
        }
    }

    val bitmap by produceState<Bitmap?>(
        initialValue = WallpaperManager.getInstance().getCachedBitmap(),
        reloadKey,
    ) {
        // 复用内存缓存，避免切页首帧回退默认背景；换壁纸/首次加载由 invalidate 清缓存后触发重载
        WallpaperManager.getInstance().loadWallpaper(context, false) { value = it }
    }

    Box(modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        val current = bitmap?.takeIf { !it.isRecycled }
        val darkTheme = MaterialTheme.colorScheme.background.luminance() < 0.5f
        // 浅色主题只在壁纸本身足够浅时展示；深色壁纸会与深色文字冲突，
        // 此时直接使用主题浅色背景（与标准浅色模式一致），避免黑字看不清。
        val showWallpaper = when {
            current == null -> darkTheme
            darkTheme -> true
            else -> current.averageLuminance() >= 0.45f
        }
        if (showWallpaper) {
            if (current != null) {
                Image(
                    bitmap = current.asImageBitmap(),
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
            } else {
                Image(
                    painter = fallback,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
            }
            // 只做轻微压暗，不做泛白处理
            Box(
                Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = if (darkTheme) 0.30f else 0.10f))
            )
        }
    }
}

/** 采样少量像素估算壁纸平均亮度（0~1），用于浅色主题下的壁纸适配 */
private fun Bitmap.averageLuminance(): Float {
    if (width <= 0 || height <= 0) return 0f
    val sample = 16
    var sum = 0f
    var count = 0
    for (y in 0 until sample) {
        val py = (height * (y + 0.5f) / sample).toInt().coerceIn(0, height - 1)
        for (x in 0 until sample) {
            val px = (width * (x + 0.5f) / sample).toInt().coerceIn(0, width - 1)
            val color = getPixel(px, py)
            sum += (0.2126f * android.graphics.Color.red(color) +
                0.7152f * android.graphics.Color.green(color) +
                0.0722f * android.graphics.Color.blue(color)) / 255f
            count++
        }
    }
    return if (count == 0) 0f else sum / count
}
