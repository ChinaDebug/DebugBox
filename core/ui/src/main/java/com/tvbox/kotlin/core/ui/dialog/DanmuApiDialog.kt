package com.tvbox.kotlin.core.ui.dialog

import android.content.Context
import android.widget.Toast
import com.tvbox.kotlin.core.ui.toast.PolarisToast
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import com.tvbox.kotlin.core.common.AppConstants
import com.tvbox.kotlin.core.common.util.AppPreferencesHolder
import com.tvbox.kotlin.core.ui.R as uiR
import com.tvbox.kotlin.core.ui.dialog.compose.PolarisComposeDialog
import com.tvbox.kotlin.core.ui.dialog.compose.PolarisDialogButton
import com.tvbox.kotlin.core.ui.dialog.compose.PolarisDialogCard
import com.tvbox.kotlin.core.ui.dialog.compose.PolarisDialogTextField
import com.tvbox.kotlin.core.ui.dialog.compose.polarisVs

/**
 * 弹幕接口设置对话框（Compose 版）：编辑兼容接口根地址与可选鉴权信息。
 * 默认使用内置在线弹幕库地址；官方弹弹play 接口需填写 AppId/AppSecret 才能通过签名校验。
 * 尺寸为 vs_600 宽。
 */
class DanmuApiDialog(
    context: Context,
    private val onSaved: ((String) -> Unit)? = null,
) : PolarisComposeDialog(context) {

    private val inputState = mutableStateOf(
        // 内置默认地址不展示，输入框留空；用户填写的内容才作为自定义地址
        AppPreferencesHolder
            .getString(AppConstants.DANMU_API, AppConstants.DEFAULT_DANMU_API)
            .trim()
            .ifEmpty { AppConstants.DEFAULT_DANMU_API }
            .takeIf { it.trimEnd('/') != AppConstants.DEFAULT_DANMU_API }
            .orEmpty()
    )

    private val appIdState = mutableStateOf(
        AppPreferencesHolder.getString(AppConstants.DANMU_API_APP_ID, "").trim()
    )

    private val secretState = mutableStateOf(
        AppPreferencesHolder.getString(AppConstants.DANMU_API_APP_SECRET, "").trim()
    )

    init {
        setDialogContent { close ->
            val focusRequester = remember { FocusRequester() }
            LaunchedEffect(Unit) { runCatching { focusRequester.requestFocus() } }
            PolarisDialogCard(maxWidth = polarisVs(600), contentPadding = polarisVs(30)) {
                Text(
                    text = stringResource(uiR.string.danmu_api_title),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(polarisVs(20)))
                PolarisDialogTextField(
                    value = inputState.value,
                    onValueChange = { inputState.value = it },
                    hint = stringResource(uiR.string.danmu_api_hint),
                    focusRequester = focusRequester,
                )
                Spacer(Modifier.height(polarisVs(10)))
                PolarisDialogTextField(
                    value = appIdState.value,
                    onValueChange = { appIdState.value = it },
                    hint = stringResource(uiR.string.danmu_api_appid_hint),
                )
                Spacer(Modifier.height(polarisVs(10)))
                PolarisDialogTextField(
                    value = secretState.value,
                    onValueChange = { secretState.value = it },
                    hint = stringResource(uiR.string.danmu_api_secret_hint),
                )
                Spacer(Modifier.height(polarisVs(20)))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    PolarisDialogButton(
                        text = stringResource(uiR.string.danmu_api_default),
                        modifier = Modifier.weight(1f),
                    ) { inputState.value = "" }
                    Spacer(Modifier.width(polarisVs(15)))
                    PolarisDialogButton(
                        text = stringResource(uiR.string.dialog_confirm),
                        modifier = Modifier.weight(1f),
                        primary = true,
                    ) {
                        val value = inputState.value.trim()
                            .ifEmpty { AppConstants.DEFAULT_DANMU_API }
                        AppPreferencesHolder.putSync(AppConstants.DANMU_API, value)
                        AppPreferencesHolder.putSync(AppConstants.DANMU_API_APP_ID, appIdState.value.trim())
                        AppPreferencesHolder.putSync(
                            AppConstants.DANMU_API_APP_SECRET, secretState.value.trim()
                        )
                        PolarisToast.makeText(
                            context,
                            context.getString(uiR.string.danmu_api_saved),
                            Toast.LENGTH_SHORT,
                        ).show()
                        onSaved?.invoke(value)
                        close()
                    }
                }
            }
        }
    }
}
