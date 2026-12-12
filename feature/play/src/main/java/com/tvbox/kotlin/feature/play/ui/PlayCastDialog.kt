package com.tvbox.kotlin.feature.play.ui

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.tvbox.kotlin.core.design.focus.polarisFocus
import com.tvbox.kotlin.core.server.cast.model.CastDevice
import com.tvbox.kotlin.core.ui.R as uiR
import com.tvbox.kotlin.core.ui.dialog.compose.PolarisComposeDialog
import com.tvbox.kotlin.core.ui.dialog.compose.PolarisDialogButton
import com.tvbox.kotlin.core.ui.dialog.compose.PolarisDialogCard
import com.tvbox.kotlin.core.ui.dialog.compose.polarisVs
import kotlinx.coroutines.flow.StateFlow

/**
 * 播放页投屏对话框（Compose 版）。
 * 展示扫描状态与设备列表，选择设备后回调 [onDeviceSelected]；
 * 尺寸同 dialog_play_cast（vs_450 宽，列表 vs_200 高）。
 */
class PlayCastDialog(
    context: Context,
    private val devices: StateFlow<List<CastDevice>>,
    private val scanning: StateFlow<Boolean>,
) : PolarisComposeDialog(context) {

    var onDeviceSelected: ((CastDevice) -> Unit)? = null
    var refreshCallback: (() -> Unit)? = null
    var cancelCallback: (() -> Unit)? = null

    init {
        setDialogContent { close ->
            val deviceList by devices.collectAsState()
            val isScanning by scanning.collectAsState()
            PolarisDialogCard(maxWidth = polarisVs(450), contentPadding = polarisVs(20)) {
                Text(
                    text = stringResource(uiR.string.cast_title),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(polarisVs(20)))
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(polarisVs(200)),
                ) {
                    if (deviceList.isNotEmpty()) {
                        LazyColumn(
                            modifier = Modifier.fillMaxSize(),
                            verticalArrangement = Arrangement.spacedBy(polarisVs(10)),
                        ) {
                            items(deviceList) { device ->
                                CastDeviceRow(device) {
                                    onDeviceSelected?.invoke(device)
                                    close()
                                }
                            }
                        }
                    }
                    if (isScanning) {
                        Column(
                            modifier = Modifier.align(Alignment.Center),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            CircularProgressIndicator(
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.height(polarisVs(40)),
                            )
                            Spacer(Modifier.height(polarisVs(10)))
                            Text(
                                text = stringResource(uiR.string.cast_scanning),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    } else if (deviceList.isEmpty()) {
                        Text(
                            text = stringResource(uiR.string.cast_no_devices),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.align(Alignment.Center),
                        )
                    }
                }
                Spacer(Modifier.height(polarisVs(20)))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(polarisVs(10)),
                ) {
                    PolarisDialogButton(
                        text = stringResource(uiR.string.cast_refresh),
                        modifier = Modifier.weight(1f),
                    ) { refreshCallback?.invoke() }
                    PolarisDialogButton(
                        text = stringResource(uiR.string.cast_cancel),
                        modifier = Modifier.weight(1f),
                    ) {
                        cancelCallback?.invoke()
                        close()
                    }
                }
            }
        }
    }
}

@androidx.compose.runtime.Composable
private fun CastDeviceRow(device: CastDevice, onClick: () -> Unit) {
    val shape = RoundedCornerShape(10.dp)
    var focused by remember { mutableStateOf(false) }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = polarisVs(60))
            .clip(shape)
            .background(
                if (focused) MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)
                else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                shape,
            )
            .onFocusChanged { focused = it.isFocused }
            .polarisFocus(shape = shape, scale = 1.0f, onClick = onClick)
            .padding(horizontal = polarisVs(15), vertical = polarisVs(10)),
        verticalArrangement = Arrangement.Center,
    ) {
        Text(
            text = device.name,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            text = if (device.deviceType == CastDevice.DeviceType.DLNA) {
                "DLNA"
            } else {
                "${device.hostAddress}:${device.port}"
            },
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
        )
    }
}
