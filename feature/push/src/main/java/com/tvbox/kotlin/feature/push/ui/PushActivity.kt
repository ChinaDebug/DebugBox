package com.tvbox.kotlin.feature.push.ui

import android.content.Context
import android.content.res.Configuration
import android.os.Bundle
import android.util.TypedValue
import android.widget.Toast
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.ui.graphics.Color
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.tvbox.kotlin.core.common.AppConstants
import com.tvbox.kotlin.core.common.LOG
import com.tvbox.kotlin.core.common.util.AppPreferences
import com.tvbox.kotlin.core.common.util.LocaleHelper
import com.tvbox.kotlin.core.design.scaffold.applyPolarisSystemBars
import com.tvbox.kotlin.core.design.theme.PolarisAccent
import com.tvbox.kotlin.core.design.theme.PolarisTheme
import com.tvbox.kotlin.core.design.window.ProvideWindowSize
import com.tvbox.kotlin.core.ui.R as uiR
import com.tvbox.kotlin.feature.push.ui.compose.PushScreen
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.launch

/**
 * 推屏页入口（Compose）。
 * 负责主题/语言与提示消息，界面由 [PushScreen] 承载。
 */
@AndroidEntryPoint
class PushActivity : AppCompatActivity() {

    private val viewModel: PushViewModel by viewModels()

    override fun attachBaseContext(newBase: Context) {
        val lang = try {
            if (AppPreferences.getShared(newBase).getInt(AppConstants.HOME_LOCALE, 0) == 0) "zh" else "en"
        } catch (_: Throwable) {
            "zh"
        }
        super.attachBaseContext(LocaleHelper.onAttach(newBase, lang))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        applyThemePreference()
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        applySystemBars()
        val accent = resolveAccentColor()
        setContent {
            ProvideWindowSize {
                PolarisTheme(accent = accent) {
                    PushScreen(viewModel = viewModel, onBack = { finish() })
                }
            }
        }
        observeMessages()
    }

    private fun observeMessages() {
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                launch {
                    viewModel.toast.collect { Toast.makeText(this@PushActivity, it, Toast.LENGTH_SHORT).show() }
                }
                launch {
                    viewModel.error.collect { Toast.makeText(this@PushActivity, it, Toast.LENGTH_SHORT).show() }
                }
            }
        }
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

    /** 横屏隐藏系统栏，竖屏保留透明沉浸式状态栏 */
    private fun applySystemBars() {
        val landscape = resources.configuration.orientation ==
            Configuration.ORIENTATION_LANDSCAPE
        val lightIcons = (resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) !=
            Configuration.UI_MODE_NIGHT_YES
        applyPolarisSystemBars(window, hide = landscape, lightIcons = lightIcons)
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        // 窗口未获得焦点时下发的系统栏请求会被系统丢弃，获焦后重新应用
        if (hasFocus) applySystemBars()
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
}
