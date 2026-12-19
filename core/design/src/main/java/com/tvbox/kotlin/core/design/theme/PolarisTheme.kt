package com.tvbox.kotlin.core.design.theme

import android.content.Context
import android.content.res.Configuration
import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.LocalTextSelectionColors
import androidx.compose.foundation.text.selection.TextSelectionColors
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.platform.LocalContext
import com.tvbox.kotlin.core.common.util.AppPreferences
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlin.math.abs
import kotlin.math.roundToInt

/** 主强调色：默认采用奈飞红，配纯黑底形成强对比的品牌观感 */
val PolarisAccent = Color(0xFFE50914)

/** 次要强调色：用于"进行中/直播"等状态 */
val PolarisSecondary = Color(0xFF7C5CFF)

/** 背景基色：纯黑 */
val PolarisBackground = Color(0xFF000000)

/** 卡片与面板底色 */
val PolarisSurface = Color(0xFF0B0B0B)

/** 二级面板底色 */
val PolarisSurfaceVariant = Color(0xFF1A1A1A)

/** 主文字 */
val PolarisOnSurface = Color(0xFFF2F2F2)

/** 次要文字 */
val PolarisOnSurfaceVariant = Color(0xFF9E9E9E)

/** 分割线 */
val PolarisOutline = Color(0xFF2A2A2A)

/**
 * 主题来源：
 * - DEFAULT：品牌色；
 * - CUSTOM：按种子色生成整套配色；
 * - MONET：Android 12+ 系统莫奈取色（壁纸动态取色），低版本回退品牌色。
 */
object PolarisThemeSource {
    const val DEFAULT = 0
    const val CUSTOM = 1
    const val MONET = 2
}

/** 主题来源名称，下标与 [PolarisThemeSource] 常量一致 */
val PolarisThemeSourceNames: List<String> = listOf("默认", "自定义", "莫奈取色")

/** 明暗模式取值：跟随系统 / 浅色 / 深色 */
object PolarisThemeMode {
    const val FOLLOW_SYSTEM = 0
    const val LIGHT = 1
    const val DARK = 2
}

/**
 * 主题配置字段：
 * source（系统/自定义）、mode（跟随系统/浅色/深色）、seedArgb（种子色）、
 * style（调色板风格）、pureBlack（纯黑背景）、textScale/textWeight（字号/字重档位）。
 */
@Immutable
data class PolarisThemeConfig(
    val source: Int = PolarisThemeSource.DEFAULT,
    val mode: Int = PolarisThemeMode.DARK,
    val seedArgb: Int = 0xFFE50914.toInt(),
    val style: Int = 0,
    val pureBlack: Boolean = true,
    val textScale: Int = AppTextScale.DEFAULT_SCALE_INDEX,
    val textWeight: Int = AppTextScale.DEFAULT_WEIGHT_INDEX,
)

/** 预设种子色 */
val PolarisPresetSeeds: List<Pair<String, Int>> = listOf(
    "红" to 0xFFD02020.toInt(),
    "橙" to 0xFFE07A00.toInt(),
    "黄" to 0xFFB08000.toInt(),
    "绿" to 0xFF208040.toInt(),
    "青" to 0xFF008080.toInt(),
    "蓝" to 0xFF1B6EF3.toInt(),
    "紫" to 0xFF6750A4.toInt(),
    "粉" to 0xFFB04080.toInt(),
)

/** 调色板风格名称 */
val PolarisPaletteStyleNames: List<String> = listOf("默认", "鲜艳", "柔和", "中性", "单色")

/** 明暗模式名称：跟随系统即随系统日夜自动切换 */
val PolarisThemeModeNames: List<String> = listOf("跟随系统", "浅色", "深色")

/** 主题配置本地存储，键名独立于 THEME_SELECT */
object PolarisThemeStore {
    private const val KEY_SOURCE = "polaris_theme_source"
    private const val KEY_MODE = "polaris_theme_mode"
    private const val KEY_SEED = "polaris_theme_seed"
    private const val KEY_STYLE = "polaris_theme_style"
    private const val KEY_PURE_BLACK = "polaris_theme_pure_black"

    fun read(context: Context): PolarisThemeConfig {
        val prefs = AppPreferences.getShared(context)
        val (textScale, textWeight) = AppTextScale.readPrefs(context)
        return PolarisThemeConfig(
            source = prefs.getInt(KEY_SOURCE, PolarisThemeSource.DEFAULT),
            mode = prefs.getInt(KEY_MODE, PolarisThemeMode.DARK),
            seedArgb = prefs.getInt(KEY_SEED, 0xFFE50914.toInt()),
            style = prefs.getInt(KEY_STYLE, 0),
            pureBlack = prefs.getBoolean(KEY_PURE_BLACK, true),
            textScale = textScale,
            textWeight = textWeight,
        )
    }

    fun write(context: Context, config: PolarisThemeConfig) {
        val prefs = AppPreferences.getShared(context)
        prefs.putSync(KEY_SOURCE, config.source)
        prefs.putSync(KEY_MODE, config.mode)
        prefs.putSync(KEY_SEED, config.seedArgb)
        prefs.putSync(KEY_STYLE, config.style)
        prefs.putSync(KEY_PURE_BLACK, config.pureBlack)
        AppTextScale.persist(context, config.textScale, config.textWeight)
    }

    fun reset(context: Context) {
        write(context, PolarisThemeConfig())
    }
}

/**
 * 进程内主题状态。
 * 多个 Activity 各自持有 Compose 组合，主题变更时若只写偏好，已存在的页面不会重组；
 * 通过共享 StateFlow 让所有页面的 [PolarisTheme] 同步刷新，无需逐个重建 Activity。
 */
object PolarisThemeState {
    private val _config = MutableStateFlow<PolarisThemeConfig?>(null)
    val config: StateFlow<PolarisThemeConfig?> = _config.asStateFlow()

    fun read(context: Context): PolarisThemeConfig {
        _config.value?.let { return it }
        return PolarisThemeStore.read(context).also { _config.value = it }
    }

    fun update(context: Context, config: PolarisThemeConfig) {
        PolarisThemeStore.write(context, config)
        _config.value = config
    }

    /** 仅更新进程内主题状态用于实时预览，不写入偏好（取消时可直接恢复原主题） */
    fun preview(config: PolarisThemeConfig) {
        _config.value = config
    }

    fun reset(context: Context) {
        update(context, PolarisThemeConfig())
    }

    /** 当前生效的明暗模式：跟随系统时按系统 uiMode 判定，供非 Compose 组件（如提示气泡）取色 */
    fun isDark(context: Context): Boolean {
        val systemDark = (context.resources.configuration.uiMode and
            Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES
        return isDark(read(context), systemDark)
    }
}

val LocalPolarisThemeConfig = staticCompositionLocalOf { PolarisThemeConfig() }

/** 主色派生：默认使用奈飞红；自定义按种子色与风格调整饱和度与明度 */
private fun accentFor(config: PolarisThemeConfig, dark: Boolean): Color {
    if (config.source != PolarisThemeSource.CUSTOM) return PolarisAccent
    val hsl = rgbToHsl(config.seedArgb)
    val saturation = when (config.style) {
        1 -> (hsl[1] * 1.25f).coerceAtMost(1f)
        2 -> hsl[1] * 0.72f
        3 -> hsl[1] * 0.35f
        4 -> 0f
        else -> hsl[1]
    }
    val lightness = if (dark) 0.66f else 0.42f
    return hslToColor(hsl[0], saturation, lightness)
}

private fun polarisColorScheme(
    accent: Color,
    dark: Boolean,
    style: Int,
    pureBlack: Boolean,
): androidx.compose.material3.ColorScheme {
    val accentHsl = rgbToHsl(accent.toArgb())
    // 风格决定辅色偏移：鲜艳取互补，柔和收敛色相，单色统一灰度
    val secondaryHue = when (style) {
        1 -> accentHsl[0] + 180f
        2 -> accentHsl[0] + 20f
        3 -> accentHsl[0]
        else -> accentHsl[0] + 40f
    }
    val secondarySat = when (style) {
        1 -> 0.85f
        2 -> 0.45f
        3 -> 0.22f
        4 -> 0f
        else -> 0.55f
    }
    val tertiaryHue = if (style == 4) accentHsl[0] else accentHsl[0] - 45f
    val tertiarySat = if (style == 4) 0f else secondarySat
    val secondary = if (dark) hslToColor(secondaryHue, secondarySat, 0.62f)
    else hslToColor(secondaryHue, secondarySat, 0.38f)
    val tertiary = if (dark) hslToColor(tertiaryHue, tertiarySat, 0.55f)
    else hslToColor(tertiaryHue, tertiarySat, 0.34f)

    val onAccent = if (luminance(accent) > 0.55f) Color.Black else Color.White

    return if (dark) {
        val background = if (pureBlack) Color.Black else hslToColor(accentHsl[0], 0.08f, 0.035f)
        val surface = if (pureBlack) Color(0xFF0A0A0A) else hslToColor(accentHsl[0], 0.06f, 0.07f)
        val surfaceVariant = if (pureBlack) Color(0xFF1A1A1A) else hslToColor(accentHsl[0], 0.05f, 0.13f)
        darkColorScheme(
            primary = accent,
            onPrimary = onAccent,
            secondary = secondary,
            onSecondary = Color.Black,
            tertiary = tertiary,
            background = background,
            onBackground = Color(0xFFF2F2F2),
            surface = surface,
            onSurface = Color(0xFFF2F2F2),
            surfaceVariant = surfaceVariant,
            onSurfaceVariant = Color(0xFF9E9E9E),
            outline = Color(0xFF2A2A2A),
            error = Color(0xFFFF6B6B),
        )
    } else {
        lightColorScheme(
            primary = accent,
            onPrimary = onAccent,
            secondary = secondary,
            onSecondary = Color.White,
            tertiary = tertiary,
            background = hslToColor(accentHsl[0], 0.06f, 0.97f),
            onBackground = Color(0xFF141414),
            surface = Color(0xFFFCFCFC),
            onSurface = Color(0xFF141414),
            surfaceVariant = hslToColor(accentHsl[0], 0.05f, 0.90f),
            onSurfaceVariant = Color(0xFF5A5F5D),
            outline = Color(0xFFCFD4D2),
            error = Color(0xFFC62828),
        )
    }
}

private fun isDark(config: PolarisThemeConfig, systemDark: Boolean): Boolean = when (config.mode) {
    PolarisThemeMode.LIGHT -> false
    PolarisThemeMode.DARK -> true
    else -> systemDark
}

private val PolarisTypography = Typography(
    displaySmall = TextStyle(fontSize = 30.sp, fontWeight = FontWeight.SemiBold, lineHeight = 36.sp),
    headlineMedium = TextStyle(fontSize = 24.sp, fontWeight = FontWeight.SemiBold, lineHeight = 30.sp),
    titleLarge = TextStyle(fontSize = 20.sp, fontWeight = FontWeight.Medium, lineHeight = 26.sp),
    titleMedium = TextStyle(fontSize = 16.sp, fontWeight = FontWeight.Medium, lineHeight = 22.sp),
    titleSmall = TextStyle(fontSize = 14.sp, fontWeight = FontWeight.Medium, lineHeight = 20.sp),
    bodyLarge = TextStyle(fontSize = 15.sp, fontWeight = FontWeight.Normal, lineHeight = 22.sp),
    bodyMedium = TextStyle(fontSize = 13.sp, fontWeight = FontWeight.Normal, lineHeight = 19.sp),
    bodySmall = TextStyle(fontSize = 11.sp, fontWeight = FontWeight.Normal, lineHeight = 16.sp),
    labelLarge = TextStyle(fontSize = 14.sp, fontWeight = FontWeight.Medium, lineHeight = 18.sp),
    labelMedium = TextStyle(fontSize = 12.sp, fontWeight = FontWeight.Medium, lineHeight = 16.sp),
    labelSmall = TextStyle(fontSize = 10.sp, fontWeight = FontWeight.Medium, lineHeight = 14.sp),
)

/** 按用户字重档位统一提升各文本样式的粗细（常规档保持设计稿层级） */
private fun Typography.withTextWeight(weightIndex: Int): Typography {
    if (weightIndex == AppTextScale.DEFAULT_WEIGHT_INDEX) return this
    fun TextStyle.strengthen(): TextStyle =
        copy(fontWeight = AppTextScale.weightFor(fontWeight ?: FontWeight.Normal, weightIndex))
    return Typography(
        displayLarge = displayLarge.strengthen(),
        displayMedium = displayMedium.strengthen(),
        displaySmall = displaySmall.strengthen(),
        headlineLarge = headlineLarge.strengthen(),
        headlineMedium = headlineMedium.strengthen(),
        headlineSmall = headlineSmall.strengthen(),
        titleLarge = titleLarge.strengthen(),
        titleMedium = titleMedium.strengthen(),
        titleSmall = titleSmall.strengthen(),
        bodyLarge = bodyLarge.strengthen(),
        bodyMedium = bodyMedium.strengthen(),
        bodySmall = bodySmall.strengthen(),
        labelLarge = labelLarge.strengthen(),
        labelMedium = labelMedium.strengthen(),
        labelSmall = labelSmall.strengthen(),
    )
}

/** 设计系统尺寸常量，页面禁止再写魔法数字 */
@Immutable
data class PolarisDimens(
    val pagePadding: Int = 32,
    val cardRadius: Int = 12,
    val panelRadius: Int = 16,
    val focusRing: Int = 2,
    val gridGap: Int = 14,
    val railWidth: Int = 76,
)

val LocalPolarisDimens = staticCompositionLocalOf { PolarisDimens() }

private val PolarisShapes = Shapes(
    extraSmall = RoundedCornerShape(6.dp),
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(12.dp),
    large = RoundedCornerShape(16.dp),
    extraLarge = RoundedCornerShape(24.dp),
)

/**
 * 全局主题入口。
 * 默认品牌色，支持明暗模式、纯黑背景、
 * 自定义种子色与调色板风格；配置从偏好同步读取，主题切换后重建 Activity 生效。
 */
@Composable
fun PolarisTheme(
    accent: Color = PolarisAccent,
    config: PolarisThemeConfig? = null,
    content: @Composable () -> Unit,
) {
    val context = LocalContext.current
    // 每分钟刷新太阳光源位置，让玻璃高光跟随真实的日出日落角度
    LaunchedEffect(Unit) {
        while (true) {
            com.tvbox.kotlin.core.design.component.PolarisSolarLight.refresh()
            delay(60_000)
        }
    }
    val storedConfig by PolarisThemeState.config.collectAsState()
    val resolvedConfig = config ?: storedConfig ?: PolarisThemeState.read(context)
    // 字号/字重档位同步到进程内状态：ProvideWindowSize 与显式字重组件据同一值换算
    SideEffect { AppTextScale.apply(resolvedConfig.textScale, resolvedConfig.textWeight) }
    val typography = remember(resolvedConfig.textWeight) {
        PolarisTypography.withTextWeight(resolvedConfig.textWeight)
    }
    val dark = isDark(resolvedConfig, isSystemInDarkTheme())
    val scheme = if (resolvedConfig.source == PolarisThemeSource.MONET &&
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
    ) {
        // 莫奈取色：直接使用系统壁纸取色；深色背景统一为纯黑
        val dynamic = if (dark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        if (dark) {
            dynamic.copy(
                background = Color.Black,
                surface = Color(0xFF0A0A0A),
                surfaceVariant = Color(0xFF1A1A1A),
            )
        } else {
            dynamic
        }
    } else {
        polarisColorScheme(
            accent = accentFor(resolvedConfig, dark),
            dark = dark,
            style = resolvedConfig.style,
            // 背景固定纯黑，不再提供纯黑开关
            pureBlack = true,
        )
    }
    CompositionLocalProvider(
        LocalPolarisDimens provides PolarisDimens(),
        LocalPolarisThemeConfig provides resolvedConfig,
    ) {
        MaterialTheme(
            colorScheme = scheme,
            typography = typography,
            shapes = PolarisShapes,
        ) {
            CompositionLocalProvider(
                // 隐藏 Compose 默认的选区手柄（触屏后显示为光标下方的水滴），
                // 只保留可见光标与选区高亮
                LocalTextSelectionColors provides TextSelectionColors(
                    handleColor = Color.Transparent,
                    backgroundColor = scheme.primary.copy(alpha = 0.30f),
                ),
            ) {
                content()
            }
        }
    }
}

// ---------------- 颜色工具 ----------------

private fun rgbToHsl(argb: Int): FloatArray {
    val r = ((argb shr 16) and 0xFF) / 255f
    val g = ((argb shr 8) and 0xFF) / 255f
    val b = (argb and 0xFF) / 255f
    val max = maxOf(r, g, b)
    val min = minOf(r, g, b)
    val l = (max + min) / 2f
    if (max == min) return floatArrayOf(0f, 0f, l)
    val d = max - min
    val s = if (l > 0.5f) d / (2f - max - min) else d / (max + min)
    val h = when (max) {
        r -> ((g - b) / d + (if (g < b) 6f else 0f)) * 60f
        g -> ((b - r) / d + 2f) * 60f
        else -> ((r - g) / d + 4f) * 60f
    }
    return floatArrayOf(h, s, l)
}

private fun hslToColor(h: Float, s: Float, l: Float): Color {
    val hue = ((h % 360f) + 360f) % 360f
    val sat = s.coerceIn(0f, 1f)
    val light = l.coerceIn(0f, 1f)
    val c = (1f - abs(2f * light - 1f)) * sat
    val x = c * (1f - abs((hue / 60f) % 2f - 1f))
    val m = light - c / 2f
    val (r, g, b) = when {
        hue < 60f -> Triple(c, x, 0f)
        hue < 120f -> Triple(x, c, 0f)
        hue < 180f -> Triple(0f, c, x)
        hue < 240f -> Triple(0f, x, c)
        hue < 300f -> Triple(x, 0f, c)
        else -> Triple(c, 0f, x)
    }
    return Color(
        red = ((r + m) * 255f).roundToInt().coerceIn(0, 255),
        green = ((g + m) * 255f).roundToInt().coerceIn(0, 255),
        blue = ((b + m) * 255f).roundToInt().coerceIn(0, 255),
    )
}

private fun luminance(color: Color): Float = 0.2126f * color.red + 0.7152f * color.green + 0.0722f * color.blue
