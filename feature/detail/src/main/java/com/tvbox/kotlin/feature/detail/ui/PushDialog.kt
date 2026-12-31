package com.tvbox.kotlin.feature.detail.ui

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.widget.Toast
import com.tvbox.kotlin.core.ui.toast.PolarisToast
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.tvbox.kotlin.core.design.focus.polarisFocus
import com.tvbox.kotlin.core.server.cast.discovery.DeviceDiscovery
import com.tvbox.kotlin.core.server.cast.model.CastDevice
import com.tvbox.kotlin.core.ui.R as CoreUiR
import com.tvbox.kotlin.core.ui.dialog.compose.PolarisComposeDialog
import com.tvbox.kotlin.core.ui.dialog.compose.PolarisDialogActions
import com.tvbox.kotlin.core.ui.dialog.compose.PolarisDialogButton
import com.tvbox.kotlin.core.ui.dialog.compose.PolarisDialogCard
import com.tvbox.kotlin.core.ui.dialog.compose.polarisVs
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import okhttp3.FormBody
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.concurrent.TimeUnit

/**
 * 推送设备选择对话框（Compose 版）。
 * 搜索局域网 TVBox 设备，选择后 POST /action（do=mirror）镜像推送当前影片。
 */
class PushDialog(context: Context) : PolarisComposeDialog(context) {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val devices = mutableStateListOf<CastDevice>()
    private val discovery = DeviceDiscovery(context)
    private val httpClient = OkHttpClient.Builder()
        .connectTimeout(3, TimeUnit.SECONDS)
        .readTimeout(5, TimeUnit.SECONDS)
        .build()

    private var scanning by mutableStateOf(true)
    private var emptyRes by mutableStateOf<Int?>(null)
    private var vodId: String? = null
    private var sourceKey: String? = null
    private var isPushing = false

    init {
        setDialogContent { close ->
            PolarisDialogCard(maxWidth = polarisVs(450), contentPadding = polarisVs(20)) {
                Text(
                    text = stringResource(CoreUiR.string.push_title),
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
                    if (devices.isNotEmpty()) {
                        LazyColumn(
                            modifier = Modifier.fillMaxSize(),
                            verticalArrangement = Arrangement.spacedBy(polarisVs(5)),
                        ) {
                            items(devices) { device ->
                                PushDeviceRow(device) {
                                    if (!isPushing) {
                                        isPushing = true
                                        pushToDevice(device)
                                        close()
                                    }
                                }
                            }
                        }
                    }
                    if (scanning) {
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
                                text = stringResource(CoreUiR.string.push_scanning),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    } else if (devices.isEmpty() && emptyRes != null) {
                        Text(
                            text = stringResource(emptyRes!!),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.align(Alignment.Center),
                        )
                    }
                }
                Spacer(Modifier.height(polarisVs(20)))
                PolarisDialogActions {
                    PolarisDialogButton(
                        text = stringResource(CoreUiR.string.push_refresh),
                        modifier = Modifier.weight(1f),
                    ) { startDiscovery() }
                }
            }
        }
        setOnDismissListener {
            discovery.stopDiscovery()
            scope.cancel()
        }
        startDiscovery()
    }

    /** 设置推送数据（当前影片 id 与站点 key） */
    fun setPushData(vodId: String, sourceKey: String) {
        this.vodId = vodId
        this.sourceKey = sourceKey
    }

    private fun startDiscovery() {
        devices.clear()
        scanning = true
        emptyRes = null
        discovery.startDiscovery(object : DeviceDiscovery.DeviceDiscoveryListener {
            override fun onDeviceFound(device: CastDevice) {
                scope.launch {
                    if (device.deviceType == CastDevice.DeviceType.TVBOX &&
                        devices.none { it.hostAddress == device.hostAddress && it.port == device.port }
                    ) {
                        devices.add(device)
                    }
                }
            }

            override fun onDiscoveryComplete() {
                scope.launch {
                    scanning = false
                    if (devices.isEmpty()) emptyRes = CoreUiR.string.push_no_devices
                }
            }

            override fun onDiscoveryError(error: String) {
                scope.launch {
                    scanning = false
                    emptyRes = CoreUiR.string.push_scan_error
                }
            }
        })
    }

    /** 推送影片到指定设备：POST http://ip:9978/action (id, sourceKey, do=mirror) */
    private fun pushToDevice(device: CastDevice) {
        val id = vodId
        val key = sourceKey
        if (id == null || key == null) {
            PolarisToast.makeText(context, context.getString(CoreUiR.string.push_empty_data), Toast.LENGTH_LONG).show()
            return
        }
        PolarisToast.makeText(
            context,
            context.getString(CoreUiR.string.push_sending_to, device.name),
            Toast.LENGTH_SHORT,
        ).show()
        Thread {
            var result: String? = null
            try {
                val url = "http://${device.hostAddress}:${device.pushPort()}/action"
                val form = FormBody.Builder()
                    .add("id", id)
                    .add("sourceKey", key)
                    .add("do", "mirror")
                    .build()
                val request = Request.Builder().url(url).post(form).build()
                httpClient.newCall(request).execute().use { response ->
                    if (response.isSuccessful) result = response.body.string().trim()
                }
            } catch (_: Exception) {
                result = null
            }
            val text = when (result) {
                "mirrored" -> context.getString(CoreUiR.string.push_success)
                "source_not_found" -> context.getString(CoreUiR.string.push_error_source_not_found)
                "missing_params" -> context.getString(CoreUiR.string.push_error_missing_params)
                "cast_disabled" -> context.getString(CoreUiR.string.push_error_cast_disabled)
                else -> context.getString(CoreUiR.string.push_failed)
            }
            // 弹窗选择设备后会立即关闭并取消 scope，结果提示改由主线程 Handler 展示
            Handler(Looper.getMainLooper()).post {
                PolarisToast.makeText(context, text, Toast.LENGTH_SHORT).show()
            }
        }.start()
    }

    @androidx.compose.runtime.Composable
    private fun PushDeviceRow(device: CastDevice, onClick: () -> Unit) {
        val shape = RoundedCornerShape(10.dp)
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = polarisVs(60))
                .clip(shape)
                .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f), shape)
                .polarisFocus(shape = shape, scale = 1.01f, onClick = onClick)
                .padding(horizontal = polarisVs(15), vertical = polarisVs(10)),
            verticalArrangement = Arrangement.Center,
        ) {
            Text(
                text = device.name,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = "${device.hostAddress}:${device.pushPort()}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
            )
        }
    }

    /** 接收端推送端口：优先使用设备上报的实际端口，旧版接收端回退默认端口 */
    private fun CastDevice.pushPort(): Int = remotePort.takeIf { it > 0 } ?: REMOTE_SERVER_PORT

    companion object {
        /** 接收端 RemoteServer 默认推送端口（非投屏 9979） */
        private const val REMOTE_SERVER_PORT = 9978
    }
}
