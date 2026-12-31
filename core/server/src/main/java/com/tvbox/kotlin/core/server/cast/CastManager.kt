package com.tvbox.kotlin.core.server.cast

import android.content.Context
import com.tvbox.kotlin.core.server.cast.discovery.DeviceDiscovery
import com.tvbox.kotlin.core.server.cast.model.CastData
import com.tvbox.kotlin.core.server.cast.model.CastDevice
import com.tvbox.kotlin.core.server.cast.server.CastServer

/** 投屏收发管理器：单例持有 [CastServer] 与 [DeviceDiscovery]，进程内通过 [getInstance] 获取 */
class CastManager private constructor(context: Context) {

    private val castServer = CastServer(context.applicationContext, object : CastServer.CastServerListener {
        override fun onPlayRequested(data: CastData?) {
            castListener?.onReceivePlay(data)
        }
    })
    private val deviceDiscovery = DeviceDiscovery(context.applicationContext)

    @Volatile
    private var castListener: CastListener? = null

    /** 启动投屏服务（接收端） */
    fun startCastServer(): Boolean = castServer.startServer()

    /** 停止投屏服务 */
    fun stopCastServer() {
        castServer.stopServer()
    }

    /** 开始搜索设备（发送端） */
    fun startDeviceDiscovery(listener: DeviceDiscovery.DeviceDiscoveryListener) {
        deviceDiscovery.startDiscovery(listener)
    }

    /** 停止搜索设备 */
    fun stopDeviceDiscovery() {
        deviceDiscovery.stopDiscovery()
    }

    /** 投屏到指定设备 */
    fun castToDevice(device: CastDevice, data: CastData, callback: ((Boolean) -> Unit)? = null) {
        castServer.sendPlay(device, data, callback)
    }

    /** 设置投屏监听器 */
    fun setCastListener(listener: CastListener) {
        this.castListener = listener
    }

    /** 投屏监听器 */
    interface CastListener {
        fun onReceivePlay(data: CastData?)
    }

    companion object {
        @Volatile
        private var instance: CastManager? = null

        @JvmStatic
        fun getInstance(context: Context): CastManager {
            return instance ?: synchronized(this) {
                instance ?: CastManager(context).also { instance = it }
            }
        }
    }
}
