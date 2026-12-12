package com.tvbox.kotlin.feature.history.ui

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
import com.tvbox.kotlin.core.common.bean.VodInfo
import com.tvbox.kotlin.core.common.util.AppPreferences
import com.tvbox.kotlin.core.common.util.LocaleHelper
import com.tvbox.kotlin.core.data.VideoUpdateChecker
import com.tvbox.kotlin.core.data.VideoUpdateListener
import com.tvbox.kotlin.core.design.theme.PolarisAccent
import com.tvbox.kotlin.core.design.theme.PolarisTheme
import com.tvbox.kotlin.core.design.window.ProvideWindowSize
import com.tvbox.kotlin.core.ui.AppNavigator
import com.tvbox.kotlin.core.ui.SourceInfoProvider
import com.tvbox.kotlin.core.ui.dialog.ConfirmClearDialog
import com.tvbox.kotlin.core.ui.R as uiR
import com.tvbox.kotlin.feature.history.ui.compose.HistoryScreen
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.launch
import javax.inject.Inject

/** 历史页入口（Compose）：删除模式、清空确认、更新检测与详情跳转 */
@AndroidEntryPoint
class HistoryActivity : AppCompatActivity() {

    @Inject
    lateinit var sourceInfoProvider: SourceInfoProvider

    @Inject
    lateinit var navigator: AppNavigator

    @Inject
    lateinit var videoUpdateChecker: VideoUpdateChecker

    private val viewModel: HistoryViewModel by viewModels()

    private var updateCheckListener: VideoUpdateListener? = null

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
            val list by viewModel.historyList.collectAsStateWithLifecycle()
            val deleteMode by viewModel.deleteMode.collectAsStateWithLifecycle()
            val checking by viewModel.checking.collectAsStateWithLifecycle()

            ProvideWindowSize {
                PolarisTheme(accent = accent) {
                    BackHandler {
                        if (deleteMode) viewModel.toggleDeleteMode() else finish()
                    }
                    HistoryScreen(
                        list = list,
                        deleteMode = deleteMode,
                        checking = checking,
                        hasUpdate = viewModel::hasVideoUpdate,
                        onBack = ::finish,
                        onToggleDelete = { viewModel.toggleDeleteMode() },
                        onClear = ::showClearConfirm,
                        onCheckUpdate = { viewModel.checkUpdate() },
                        onClick = ::onItemClick,
                    )
                }
            }
        }

        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                viewModel.toast.collect { msg ->
                    Toast.makeText(this@HistoryActivity, msg, Toast.LENGTH_SHORT).show()
                }
            }
        }

        updateCheckListener = object : VideoUpdateListener {
            override fun onCheckComplete(hasUpdate: Boolean, updates: Map<String, Boolean>) {
                if (hasUpdate) {
                    val count = updates.values.count { it }
                    Toast.makeText(
                        this@HistoryActivity,
                        getString(uiR.string.update_found, count),
                        Toast.LENGTH_SHORT,
                    ).show()
                } else {
                    Toast.makeText(this@HistoryActivity, uiR.string.update_no_found, Toast.LENGTH_SHORT).show()
                }
            }

            override fun onCheckProgress(current: Int, total: Int) = Unit

            override fun onCheckError(message: String) {
                Toast.makeText(this@HistoryActivity, message, Toast.LENGTH_SHORT).show()
            }
        }.also { videoUpdateChecker.addListener(it) }
    }

    private fun onItemClick(item: VodInfo) {
        if (viewModel.deleteMode.value) {
            viewModel.deleteHistory(item, 0)
            return
        }
        navigator.goDetail(this, item.id, item.sourceKey, Intent().putExtra("pic", item.pic))
    }

    private fun showClearConfirm() {
        ConfirmClearDialog(this)
            .title(getString(uiR.string.confirm_clear_all_history))
            .onConfirm { viewModel.clearAll() }
            .show()
    }

    override fun onDestroy() {
        updateCheckListener?.let { videoUpdateChecker.removeListener(it) }
        updateCheckListener = null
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

    private fun applyThemePreference() {
        try {
            // 主题样式固定为液态玻璃，不再按多主题偏好切换
            setTheme(uiR.style.NetfxTheme)
        } catch (e: Throwable) {
            LOG.e("applyThemePreference", e)
        }
    }
}
