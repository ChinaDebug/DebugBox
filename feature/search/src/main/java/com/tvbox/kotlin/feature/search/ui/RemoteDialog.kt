package com.tvbox.kotlin.feature.search.ui

import android.content.Context
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import com.tvbox.kotlin.core.server.ControlManager
import com.tvbox.kotlin.core.ui.QRCodeGen
import com.tvbox.kotlin.core.ui.R as uiR
import com.tvbox.kotlin.core.ui.dialog.compose.PolarisComposeDialog
import com.tvbox.kotlin.core.ui.dialog.compose.PolarisDialogCard
import com.tvbox.kotlin.core.ui.dialog.compose.polarisVs

/**
 * 远程搜索弹窗（Compose 版）：展示本机局域网地址二维码与地址文本，
 * 手机/电脑扫码后可向本机推送搜索关键字。尺寸同 dialog_remote（vs_240 二维码）。
 */
class RemoteDialog(
    context: Context,
    private val controlManager: ControlManager,
) : PolarisComposeDialog(context) {

    init {
        setDialogContent {
            val address = remember {
                runCatching { controlManager.getAddress(false) }.getOrDefault("")
            }
            val qrCode = remember(address) {
                runCatching { QRCodeGen.generateBitmap(address, 480, 480)?.asImageBitmap() }.getOrNull()
            }
            PolarisDialogCard(maxWidth = polarisVs(400), contentPadding = polarisVs(30)) {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    if (qrCode != null) {
                        Image(
                            bitmap = qrCode,
                            contentDescription = null,
                            modifier = Modifier.size(polarisVs(240)),
                        )
                    }
                    Spacer(Modifier.height(polarisVs(20)))
                    Text(
                        text = stringResource(uiR.string.api_scan_hint, address),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        }
    }
}
