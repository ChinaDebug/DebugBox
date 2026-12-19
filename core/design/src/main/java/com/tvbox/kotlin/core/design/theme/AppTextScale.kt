package com.tvbox.kotlin.core.design.theme

import android.content.Context
import android.content.res.Configuration
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.text.font.FontWeight
import com.tvbox.kotlin.core.common.util.AppPreferences

/**
 * 应用内字号档位与字重档位。
 *
 * 字号是独立于布局的缩放系数：只乘在字号换算上，不参与 dp 布局，
 * 用于补偿横屏 1280 设计宽折算到 960dp 电视等设备后整体偏小的问题。
 * [scale] 同时供 View 层 PolarisMetrics 换算字号，保证播放器控制层与页面一致。
 */
object AppTextScale {

    /** 字号档位：下标即持久化值，[SCALE_NAMES] 与之一一对应 */
    val SCALE_OPTIONS = listOf(1.04f, 1.18f, 1.32f, 1.46f)

    /** 字号档位名称 */
    val SCALE_NAMES = listOf("小", "标准", "大", "特大")

    /** 字重档位名称：系统中文只有常规与粗体两种真实字形，提供中间档会造成误导 */
    val WEIGHT_NAMES = listOf("常规", "加粗")

    const val DEFAULT_SCALE_INDEX = 1
    const val DEFAULT_WEIGHT_INDEX = 0

    private const val KEY_TEXT_SCALE = "polaris_theme_text_scale"
    private const val KEY_TEXT_WEIGHT = "polaris_theme_text_weight"

    private val _scaleIndex = mutableStateOf(DEFAULT_SCALE_INDEX)
    private val _weightIndex = mutableStateOf(DEFAULT_WEIGHT_INDEX)

    @Volatile
    private var loaded = false

    /** 当前字号系数：Compose 读取即订阅，View 层直接取当前值 */
    val scale: Float
        get() = SCALE_OPTIONS[_scaleIndex.value.coerceIn(SCALE_OPTIONS.indices)]

    /** 当前字重档位：供显式 fontWeight 的组件读取并跟随设置 */
    val weightIndex: Int
        get() = _weightIndex.value.coerceIn(WEIGHT_NAMES.indices)

    /** 首次从偏好加载，避免 ProvideWindowSize 首帧使用默认档位 */
    fun ensureLoaded(context: Context) {
        if (loaded) return
        loaded = true
        val prefs = AppPreferences.getShared(context)
        apply(
            prefs.getInt(KEY_TEXT_SCALE, DEFAULT_SCALE_INDEX),
            prefs.getInt(KEY_TEXT_WEIGHT, DEFAULT_WEIGHT_INDEX),
        )
    }

    /** 读取持久化档位（主题配置解析用） */
    fun readPrefs(context: Context): Pair<Int, Int> {
        val prefs = AppPreferences.getShared(context)
        return prefs.getInt(KEY_TEXT_SCALE, DEFAULT_SCALE_INDEX) to
            prefs.getInt(KEY_TEXT_WEIGHT, DEFAULT_WEIGHT_INDEX)
    }

    /** 写入持久化档位并同步进程内状态 */
    fun persist(context: Context, scaleIndex: Int, weightIndex: Int) {
        val prefs = AppPreferences.getShared(context)
        prefs.putSync(KEY_TEXT_SCALE, scaleIndex.coerceIn(SCALE_OPTIONS.indices))
        prefs.putSync(KEY_TEXT_WEIGHT, weightIndex.coerceIn(WEIGHT_NAMES.indices))
        apply(scaleIndex, weightIndex)
    }

    /** 更新进程内状态（主题弹窗实时预览用），持久化由 [PolarisThemeStore] 负责 */
    fun apply(scaleIndex: Int, weightIndex: Int) {
        val s = scaleIndex.coerceIn(SCALE_OPTIONS.indices)
        val w = weightIndex.coerceIn(WEIGHT_NAMES.indices)
        if (_scaleIndex.value != s) _scaleIndex.value = s
        if (_weightIndex.value != w) _weightIndex.value = w
    }

    /**
     * 按档位调整字重。系统中文字体只有常规与粗体两种真实字形，
     * 因此只提供"常规保持设计稿层级 / 加粗统一提到粗体"两档；
     * 传入档位而非读全局状态，保证主题预览时组合内立即按新档位重算。
     */
    fun weightFor(base: FontWeight, weightIndex: Int): FontWeight = when (weightIndex) {
        1 -> if (base < FontWeight.Bold) FontWeight.Bold else base
        else -> base
    }

    /**
     * 实际生效的字号系数：竖屏只取半档增强。
     * 竖屏可用宽度紧（单排按钮等固定布局），全量放大容易把文字挤出容器；
     * 横屏（尤其电视）可用宽度充足，是字号档位的主要使用场景。
     */
    fun effectiveScale(portrait: Boolean): Float =
        if (portrait) 1f + (scale - 1f) * 0.5f else scale

    /** 按方向判断竖屏 */
    fun isPortrait(configuration: Configuration): Boolean =
        configuration.orientation == Configuration.ORIENTATION_PORTRAIT
}

/** 显式写了 fontWeight 的组件用它读取档位，常规档保持设计稿字重 */
@Composable
fun polarisWeight(base: FontWeight): FontWeight =
    AppTextScale.weightFor(base, AppTextScale.weightIndex)
