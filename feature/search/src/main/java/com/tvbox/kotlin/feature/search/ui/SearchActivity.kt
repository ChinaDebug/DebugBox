package com.tvbox.kotlin.feature.search.ui

import android.content.Context
import android.content.res.Configuration
import android.os.Bundle
import android.util.TypedValue
import android.view.WindowManager
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.ui.graphics.Color
import com.tvbox.kotlin.core.common.AppConstants
import com.tvbox.kotlin.core.common.LOG
import com.tvbox.kotlin.core.common.util.AppPreferences
import com.tvbox.kotlin.core.common.util.DeviceUtils
import com.tvbox.kotlin.core.common.util.LocaleHelper
import com.tvbox.kotlin.core.design.theme.PolarisAccent
import com.tvbox.kotlin.core.design.theme.PolarisTheme
import com.tvbox.kotlin.core.design.window.ProvideWindowSize
import com.tvbox.kotlin.core.server.ControlManager
import com.tvbox.kotlin.core.spider.ApiConfig
import com.tvbox.kotlin.core.spider.SearchHelper
import com.tvbox.kotlin.core.ui.AppNavigator
import com.tvbox.kotlin.core.ui.R as uiR
import com.tvbox.kotlin.feature.search.ui.compose.SearchScreen
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject

/**
 * 搜索页入口（Compose）。
 * 负责主题/语言、输入法窗口策略与外部关键字注入；界面由 [SearchScreen] 承载。
 */
@AndroidEntryPoint
class SearchActivity : AppCompatActivity() {

    @Inject
    lateinit var appNavigator: AppNavigator

    @Inject
    lateinit var apiConfig: ApiConfig

    @Inject
    lateinit var searchHelper: SearchHelper

    @Inject
    lateinit var appPreferences: AppPreferences

    @Inject
    lateinit var controlManager: ControlManager

    private val viewModel: SearchViewModel by viewModels()

    override fun attachBaseContext(newBase: Context) {
        val lang = try {
            if (AppPreferences.getShared(newBase).getInt(AppConstants.HOME_LOCALE, 0) == 0) "zh" else "en"
        } catch (_: Throwable) {
            "zh"
        }
        super.attachBaseContext(LocaleHelper.onAttach(newBase, lang))
    }

    private var lastOrientation = 0

    /** 旋转时重建 Activity，保证横竖屏布局与列数完整切换 */
    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        if (lastOrientation != 0 && newConfig.orientation != lastOrientation) {
            lastOrientation = newConfig.orientation
            window.decorView.post { recreate() }
        }
    }

    /** 从其他页面返回时若方向已变化（后台期间旋转），同样重建以恢复对应布局 */
    override fun onResume() {
        super.onResume()
        val orientation = resources.configuration.orientation
        if (lastOrientation != 0 && orientation != lastOrientation) {
            lastOrientation = orientation
            window.decorView.post { recreate() }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        lastOrientation = resources.configuration.orientation
        applyThemePreference()
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        // TV 端使用内置虚拟键盘，禁用系统输入法避免其参与焦点竞争；触摸设备保留软键盘
        if (DeviceUtils.isTvDevice(this)) {
            window.addFlags(WindowManager.LayoutParams.FLAG_ALT_FOCUSABLE_IM)
        }
        // 兼容 "word" 与 "title" 两种键：远端搜索推送历史使用 "title"，应用内导航使用 "word"
        val externalWord = intent?.getStringExtra(EXTRA_WORD)?.takeIf { it.isNotBlank() }
            ?: intent?.getStringExtra(EXTRA_TITLE)?.takeIf { it.isNotBlank() }
        val accent = resolveAccentColor()
        setContent {
            ProvideWindowSize {
                PolarisTheme(accent = accent) {
                    SearchScreen(
                        viewModel = viewModel,
                        navigator = appNavigator,
                        apiConfig = apiConfig,
                        searchHelper = searchHelper,
                        appPreferences = appPreferences,
                        controlManager = controlManager,
                        initialWord = externalWord,
                        onBack = { finish() },
                    )
                }
            }
        }
    }

    override fun onDestroy() {
        viewModel.cancelSearch()
        super.onDestroy()
    }

    private fun resolveAccentColor(): Color {
        val typedValue = TypedValue()
        theme.resolveAttribute(uiR.attr.color_theme, typedValue, true)
        return if (typedValue.type in TypedValue.TYPE_FIRST_COLOR_INT..TypedValue.TYPE_LAST_COLOR_INT) {
            Color(typedValue.data)
        } else {
            PolarisAccent
        }
    }

    /** 按用户主题偏好应用主题，必须在 super.onCreate 之前调用 */
    private fun applyThemePreference() {
        try {
            // 主题样式固定为液态玻璃，不再按多主题偏好切换
            setTheme(uiR.style.NetfxTheme)
        } catch (e: Throwable) {
            LOG.e("applyThemePreference", e)
        }
    }

    companion object {
        private const val EXTRA_WORD = "word"
        private const val EXTRA_TITLE = "title"
    }
}
