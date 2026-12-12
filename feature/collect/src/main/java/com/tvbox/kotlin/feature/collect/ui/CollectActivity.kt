package com.tvbox.kotlin.feature.collect.ui

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.util.TypedValue
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.runtime.getValue
import androidx.compose.ui.graphics.Color
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.tvbox.kotlin.core.common.AppConstants
import com.tvbox.kotlin.core.common.LOG
import com.tvbox.kotlin.core.common.util.AppPreferences
import com.tvbox.kotlin.core.common.util.LocaleHelper
import com.tvbox.kotlin.core.data.entity.VodCollect
import com.tvbox.kotlin.core.design.theme.PolarisAccent
import com.tvbox.kotlin.core.design.theme.PolarisTheme
import com.tvbox.kotlin.core.design.window.ProvideWindowSize
import com.tvbox.kotlin.core.ui.AppNavigator
import com.tvbox.kotlin.core.ui.SourceInfoProvider
import com.tvbox.kotlin.core.ui.dialog.ConfirmClearDialog
import com.tvbox.kotlin.core.ui.R as uiR
import com.tvbox.kotlin.feature.collect.ui.compose.CollectScreen
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.launch
import javax.inject.Inject

/** 收藏页入口（Compose）：删除模式、清空确认与详情跳转 */
@AndroidEntryPoint
class CollectActivity : AppCompatActivity() {

    @Inject
    lateinit var sourceInfoProvider: SourceInfoProvider

    @Inject
    lateinit var navigator: AppNavigator

    private val viewModel: CollectViewModel by viewModels()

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
        val accent = resolveAccentColor()

        setContent {
            val list by viewModel.collectList.collectAsStateWithLifecycle()
            val deleteMode by viewModel.deleteMode.collectAsStateWithLifecycle()

            ProvideWindowSize {
                PolarisTheme(accent = accent) {
                    BackHandler {
                        if (deleteMode) viewModel.toggleDeleteMode() else finish()
                    }
                    CollectScreen(
                        list = list,
                        deleteMode = deleteMode,
                        onBack = ::finish,
                        onToggleDelete = { viewModel.toggleDeleteMode() },
                        onClear = ::showClearConfirm,
                        onClick = ::onItemClick,
                    )
                }
            }
        }

        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                viewModel.toast.collect { msg ->
                    Toast.makeText(this@CollectActivity, msg, Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    private fun onItemClick(item: VodCollect) {
        if (viewModel.deleteMode.value) {
            viewModel.deleteCollect(item.id)
            return
        }
        if (sourceInfoProvider.isSourceAvailable(item.sourceKey)) {
            navigator.goDetail(this, item.vodId, item.sourceKey, Intent().putExtra("pic", item.pic))
        } else {
            navigator.goSearch(this, item.name)
        }
    }

    private fun showClearConfirm() {
        ConfirmClearDialog(this)
            .title(getString(uiR.string.confirm_clear_all_collect))
            .onConfirm { viewModel.clearAll() }
            .show()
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

    private fun applyThemePreference() {
        try {
            // 主题样式固定为液态玻璃，不再按多主题偏好切换
            setTheme(uiR.style.NetfxTheme)
        } catch (e: Throwable) {
            LOG.e("applyThemePreference", e)
        }
    }
}
