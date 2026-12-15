package com.tvbox.kotlin.core.design.component

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.addOutline
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * 光效玻璃面板（iOS / HarmonyOS 液态玻璃观感）。
 *
 * 光照模型：固定左上偏上的主光源，玻璃体沿光向由亮到暗，
 * 左上角叠加径向光斑，描边只在受光侧发亮、背光侧淡出，
 * 避免整圈硬边线那种"贴纸"感。
 *
 * 不使用 RenderEffect 模糊：Compose 无法模糊组件背后的内容，
 * 这里用多层渐变模拟折射与反光，低版本设备表现一致。
 * 刻意不加系统阴影：阴影轮廓在低分辨率/缩放设备上会被渲染成多边形边缘。
 * 本修饰符不做 clip，调用方若需裁剪内容请自行 clip，避免焦点放大被裁掉。
 */
@Composable
fun Modifier.polarisGlass(
    shape: Shape,
    alpha: Float = 0.07f,
    borderAlpha: Float = 0.18f,
    // 玻璃底色：传入时先铺一层主题底色，保证弹窗等需要较高可读性的面板不会过透
    tint: Color? = null,
    // 只叠加光斑与方向光边、不改变底色：用于已经有实底色的按钮/选项
    sheenOnly: Boolean = false,
    @Suppress("UNUSED_PARAMETER") elevation: Dp = 0.dp,
): Modifier {
    val light = MaterialTheme.colorScheme.background.luminance() >= 0.5f
    // 光源跟随真实太阳位置：早晨偏左、正午顶部、傍晚偏右，夜间为弱月光
    val sun = PolarisSolarLight.sun
    // 浅色主题不使用暖色光斑（会让整块界面偏黄），受光方向改由主题色描边表达
    val glow = Color.White
    val accent = MaterialTheme.colorScheme.primary
    return this.drawBehind {
        val path = Path().apply { addOutline(shape.createOutline(size, layoutDirection, this@drawBehind)) }
        val w = size.width
        val h = size.height
        // 光源在屏幕平面上的投影位置
        val cx = w * (0.5f + sun.x * 0.55f)
        val cy = h * (0.5f + sun.y * 0.9f)
        val lightStart = Offset(cx, cy)
        // 与光源关于面板中心对称的远端，构成光照方向
        val lightEnd = Offset(2f * w - cx, 2f * h - cy)

        // 0) 主题底色
        tint?.let { drawPath(path, it) }

        // 浅色主题的页面底色接近白色：补一层极淡灰底，否则玻璃胶囊与页面几乎没有边界
        if (light && !sheenOnly) {
            drawPath(path, Color.Black.copy(alpha = 0.035f))
        }

        // 1) 玻璃体：沿光向的斜向渐变，受光侧亮、背光侧沉
        if (!sheenOnly) {
            val bodyNear = if (light) Color.White.copy(alpha = 0.42f) else Color.White.copy(alpha = alpha + 0.06f)
            val bodyFar = if (light) Color.White.copy(alpha = 0.10f) else Color.White.copy(alpha = alpha * 0.25f)
            drawPath(
                path,
                Brush.linearGradient(listOf(bodyNear, bodyFar), start = lightStart, end = lightEnd),
            )
        }

        // 2) 点光源光斑：位置随太阳移动，边缘完全淡出，没有可辨边界
        drawPath(
            path,
            Brush.radialGradient(
                colors = listOf(
                    glow.copy(alpha = (if (light) 0.20f else 0.15f) * sun.intensity),
                    glow.copy(alpha = (if (light) 0.06f else 0.04f) * sun.intensity),
                    Color.Transparent,
                ),
                center = Offset(cx, cy),
                radius = maxOf(w, h) * 0.9f,
            ),
        )

        // 3) 背光侧环境暗部，增加厚度
        if (!sheenOnly) {
            drawPath(
                path,
                Brush.linearGradient(
                    listOf(Color.Transparent, Color.Black.copy(alpha = if (light) 0.04f else 0.10f)),
                    start = lightStart,
                    end = lightEnd,
                ),
            )
        }

        // 4) 方向描边：受光侧亮、转到背光侧渐变消失，不存在整圈分界线
        val edgeNear = if (light) {
            // 白色描边在浅底不可见，受光侧用低透明度主题色轻描，保留方向感又不压过内容
            accent.copy(alpha = 0.18f * sun.intensity)
        } else {
            Color.White.copy(alpha = ((borderAlpha + 0.15f) * sun.intensity).coerceAtMost(0.6f))
        }
        val edgeMid = if (light) Color.Black.copy(alpha = 0.10f) else Color.White.copy(alpha = borderAlpha * 0.5f)
        val edgeFar = if (light) Color.Black.copy(alpha = 0.16f) else Color.White.copy(alpha = 0.04f)
        drawPath(
            path,
            // 描边渐变沿光照方向：亮段落在光源一侧
            Brush.linearGradient(
                0f to edgeNear,
                0.42f to Color.Transparent,
                0.72f to edgeMid,
                1f to edgeFar,
                start = lightStart,
                end = lightEnd,
            ),
            style = Stroke(width = 1.dp.toPx()),
        )
    }
}
