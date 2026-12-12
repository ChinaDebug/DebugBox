package com.tvbox.kotlin.feature.drive.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import com.tvbox.kotlin.core.ui.R as uiR
import com.tvbox.kotlin.core.ui.dialog.compose.PolarisDialogButton
import com.tvbox.kotlin.core.ui.dialog.compose.PolarisDialogCard
import com.tvbox.kotlin.core.ui.dialog.compose.PolarisDialogTextField
import com.tvbox.kotlin.core.ui.dialog.compose.polarisVs

/**
 * 网盘表单弹层公共内容：vs_600 宽、vs_50 行高、确认/取消居中。
 * 供 WebDAV / Alist 配置弹窗复用，保持尺寸一致。
 */
@Composable
internal fun DriveFormContent(
    fields: List<Pair<String, String>>,
    values: List<String>,
    onValueChange: (index: Int, value: String) -> Unit,
    onConfirm: () -> Unit,
    onCancel: () -> Unit,
) {
    val firstRequester = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { firstRequester.requestFocus() } }
    PolarisDialogCard(maxWidth = polarisVs(600), contentPadding = polarisVs(20)) {
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(polarisVs(10))) {
            fields.forEachIndexed { index, (label, hint) ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = label,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        textAlign = TextAlign.End,
                        modifier = Modifier.width(polarisVs(120)),
                    )
                    Spacer(Modifier.width(polarisVs(20)))
                    PolarisDialogTextField(
                        value = values.getOrElse(index) { "" },
                        onValueChange = { onValueChange(index, it) },
                        hint = hint,
                        modifier = Modifier.weight(1f),
                        focusRequester = if (index == 0) firstRequester else null,
                    )
                }
            }
            Spacer(Modifier.height(polarisVs(10)))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                PolarisDialogButton(
                    text = stringResource(uiR.string.dialog_confirm),
                    modifier = Modifier.width(polarisVs(120)),
                    primary = true,
                    onClick = onConfirm,
                )
                Spacer(Modifier.width(polarisVs(100)))
                PolarisDialogButton(
                    text = stringResource(uiR.string.dialog_cancel),
                    modifier = Modifier.width(polarisVs(120)),
                    onClick = onCancel,
                )
            }
        }
    }
}
