package com.tvbox.kotlin.core.server.cast

import android.content.Context
import com.tvbox.kotlin.core.common.LOG
import com.tvbox.kotlin.core.server.cast.model.CastData

/** 投屏服务启停与接收监听注册入口，内部委托 [CastManager] */
class CastBridge private constructor(context: Context) {

    private val castManager: CastManager = CastManager.getInstance(context)

    /** 启动投屏服务（接收端） */
    fun startCastServer(): Boolean = castManager.startCastServer()

    /** 停止投屏服务 */
    fun stopCastServer() {
        castManager.stopCastServer()
    }

    /** 设置投屏监听器 */
    fun setCastListener(listener: CastListener?) {
        castManager.setCastListener(object : CastManager.CastListener {
            override fun onReceivePlay(data: CastData?) {
                try {
                    listener?.onReceivePlay(data)
                } catch (e: Exception) {
                    LOG.e(TAG, "onReceivePlay error: ${e.message}", e)
                }
            }
        })
    }

    /** 投屏接收监听器接口 */
    interface CastListener {
        fun onReceivePlay(data: CastData?)
    }

    companion object {
        private const val TAG = "CastBridge"

        @Volatile
        private var instance: CastBridge? = null

        @JvmStatic
        @Synchronized
        fun getInstance(context: Context): CastBridge {
            if (instance == null) {
                instance = CastBridge(context.applicationContext)
            }
            return instance!!
        }
    }
}
