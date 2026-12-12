package com.tvbox.kotlin.feature.push.ui.compose

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tvbox.kotlin.core.design.scaffold.PolarisScaffold
import com.tvbox.kotlin.core.ui.QRCodeGen
import com.tvbox.kotlin.core.ui.R as uiR
import com.tvbox.kotlin.feature.push.ui.PushViewModel

/**
 * 推屏页：展示局域网推屏地址二维码与地址文本。
 *
 * 手机/电脑扫码或直接访问地址即可向本机推送 URL，
 * 收到后由首页统一处理并跳转播放。
 */
@Composable
fun PushScreen(
    viewModel: PushViewModel,
    onBack: () -> Unit,
    embedded: Boolean = false,
) {
    val address by viewModel.address.collectAsStateWithLifecycle()
    val qrSizePx = with(LocalDensity.current) { QR_PX.dp.roundToPx() }
    val bitmap = remember(address, qrSizePx) {
        if (address.isEmpty()) null else QRCodeGen.generateBitmap(address, qrSizePx, qrSizePx, 4)
    }

    val content: @Composable () -> Unit = {
        Box(Modifier.fillMaxSize()) {
            Column(
                modifier = Modifier.align(Alignment.Center).padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                if (bitmap != null) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(16.dp))
                            .background(Color.White)
                            .padding(16.dp),
                    ) {
                        Image(
                            bitmap = bitmap.asImageBitmap(),
                            contentDescription = null,
                            modifier = Modifier.size(QR_PX.dp),
                        )
                    }
                    Spacer(Modifier.height(24.dp))
                    Text(
                        text = stringResource(uiR.string.api_scan_hint, address),
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurface,
                        textAlign = TextAlign.Center,
                    )
                } else {
                    Text(
                        text = stringResource(uiR.string.push_addr_failed),
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                    )
                }
            }
        }
    }

    if (embedded) {
        content()
    } else {
        PolarisScaffold { content() }
    }
}

private const val QR_PX = 240
