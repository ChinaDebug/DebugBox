package com.tvbox.kotlin.app

import android.app.Application
import android.content.Intent
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.webkit.WebView
import android.widget.Toast
import java.io.File
import com.tvbox.kotlin.core.common.AppConstants
import com.tvbox.kotlin.core.common.LOG
import com.tvbox.kotlin.core.common.util.AppPreferences
import com.tvbox.kotlin.core.common.util.AppPreferencesHolder
import com.tvbox.kotlin.core.common.util.CastUrlValidator
import com.tvbox.kotlin.core.design.window.PolarisDevice
import com.tvbox.kotlin.core.network.OkHttpHelper
import com.tvbox.kotlin.core.player.MediaSources
import com.tvbox.kotlin.core.server.PlayService
import com.tvbox.kotlin.core.server.cast.CastBridge
import com.tvbox.kotlin.core.server.cast.model.CastData
import com.tvbox.kotlin.core.ui.R as uiR
import com.tvbox.kotlin.core.ui.UiResources
import com.tvbox.kotlin.feature.play.ui.PlayActivity
import dagger.hilt.android.HiltAndroidApp
import org.json.JSONArray
import org.json.JSONObject
import javax.inject.Inject
import javax.inject.Provider

/**
 * 应用入口，Hilt 根节点。
 * 负责触发各核心模块的初始化：偏好加载、爬虫上下文、本地服务、字体等。
 */
@HiltAndroidApp
class TvBoxApp : Application(), coil3.SingletonImageLoader.Factory {

    /** Compose 图片加载统一复用 core:ui 已装配的 OkHttp/SVG/暂停拦截器加载器 */
    override fun newImageLoader(context: coil3.PlatformContext): coil3.ImageLoader =
        com.tvbox.kotlin.core.ui.ImageLoaderFactory.loader(this)

    @Inject
    lateinit var preferencesProvider: Provider<AppPreferences>

    @Inject
    lateinit var okHttpProvider: Provider<OkHttpHelper>

    /** 仅主进程使用的偏好实例，避免在 :spider 进程创建 MMKV */
    private lateinit var preferences: AppPreferences

    override fun onCreate() {
        super.onCreate()
        instance = this
        // :spider 独立进程只承载 jar 搜索，仅需 catvod 上下文；
        // 跳过偏好/投屏/EPG 初始化，避免 MMKV（单进程模式）被第二个进程打开
        if (isSpiderProcess()) {
            // jar 爬虫会在本进程创建 WebView 抓取页面，而主进程播放嗅探同样持有 WebView；
            // 两进程共用同一数据目录会被系统判定为非法并抛出 RuntimeException 直接杀死进程，
            // 因此须在首个 WebView 实例创建前为子进程指定独立目录（API 28 起支持）
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                runCatching { WebView.setDataDirectorySuffix(SPIDER_WEBVIEW_DIR) }
            }
            runCatching { com.github.catvod.Init.set(this) }
            return
        }
        preferences = preferencesProvider.get()
        val okHttpHelper = okHttpProvider.get()
        // 注册 core/ui 全局 Context（雷鸟/荐片等后台线程读取字符串资源需要，缺失会 IllegalStateException）
        UiResources.install(this)
        // 设备形态（电视/无触摸）只判定一次：Compose 与 View 层共用，避免两处口径不一致
        PolarisDevice.install(this)
        // 注册全局共享偏好实例，供 Activity 基类等非注入场景同步读取
        AppPreferences.setShared(preferences)
        // 注册 Holder 静态入口，供 Bean/工具类（HawkListHelper 等）静态访问偏好
        AppPreferencesHolder.install(preferences)
        // 播放数据源统一走全局网络栈：自定义 DNS/DoH/hosts、TLS 兼容层与连接池复用
        MediaSources.installHttpClient { okHttpHelper.client() }
        putDefaultParams()
        initCore()
        initCastServer()
    }

    /** 判断当前进程是否为爬虫隔离进程（Manifest 中声明的 android:process=":spider"） */
    private fun isSpiderProcess(): Boolean = try {
        val name = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            Application.getProcessName()
        } else {
            File("/proc/self/cmdline").readText().trim().substringBefore('\u0000')
        }
        name.endsWith(":spider")
    } catch (_: Throwable) {
        false
    }

    /**
     * 写入首次启动默认配置（App.initParams：仅当 key 不存在时写入），
     */
    private fun putDefaultParams() {
        putDefault(AppConstants.HOME_SHOW_SOURCE, true)       // 站点显示: true=开启
        putDefault(AppConstants.HOME_REC, 1)                  // 推荐: 0=豆瓣热播, 1=站点推荐, 2=观看历史
        putDefault(AppConstants.HOME_NUM, 0)                  // 历史条数: 0=20条, 1=40条, ...
        putDefault(AppConstants.SHOW_PREVIEW, true)           // 详情页: true=预览模式, false=海报模式
        putDefault(AppConstants.BACKGROUND_PLAY_TYPE, 0)      // 后台: 0=关闭, 1=开启, 2=画中画
        putDefault(AppConstants.HOME_LOCALE, 0)               // 语言: 0=简体中文, 1=英语, 2=繁体中文
        putDefault(AppConstants.THEME_SELECT, 0)              // 主题: 0=奈飞, ...
        putDefault(AppConstants.SEARCH_VIEW, 1)               // 搜索展示: 0=文字列表, 1=缩略图
        putDefault(AppConstants.DOH_URL, 0)                   // 安全DNS: 0=关闭, ...
        putDefault(AppConstants.CAST_ENABLE, true)            // 投屏: true=允许接收投屏
    }

    private fun putDefault(key: String, value: Any?) {
        if (!preferences.contains(key)) {
            preferences.putSync(key, value)
        }
    }

    /** 在后台协程中顺序初始化各模块，避免阻塞主线程 */
    private fun initCore() {
        // 偏好已在注入时完成全量加载；此处触发爬虫上下文与本地服务
        try {
            // 注入主进程 Context 到 catvod 占位类，jar 内爬虫通过 Init.context() 获取
            com.github.catvod.Init.set(this)
        } catch (e: Throwable) {
            LOG.e(e)
        }
        // 加载本地 EPG 频道映射（epg_data.json），直播 EPG 匹配 logo/epgid 秒级可用
        // （缺失时 epgid 退化为频道名导致模板请求失败/匹配不到）
        // 放后台线程执行，避免冷启动时主线程同步 IO 阻塞首帧渲染
        Thread {
            try {
                com.tvbox.kotlin.core.common.util.EpgUtil.init(this)
            } catch (e: Throwable) {
                LOG.e(e)
            }
        }.start()
    }

    /** 投屏控制广播 action */
    companion object {
        private const val TAG = "TvBoxApp"

        /** 隔离进程 WebView 数据目录后缀，须与主进程默认目录区分 */
        private const val SPIDER_WEBVIEW_DIR = "spider"

        @Volatile
        lateinit var instance: TvBoxApp
            private set

        /** 荐片 P2P 组件（libp2p.so）单例，懒加载 */
        @Volatile
        private var p2p: com.p2p.P2PClass? = null

        /** 当前荐片资源地址（切换/退出时先暂停删除旧任务） */
        @Volatile
        var burl: String = ""

        /** 获取荐片 P2P 组件，加载失败返回 null */
        fun getP2p(): com.p2p.P2PClass? = try {
            if (p2p == null) {
                p2p = com.p2p.P2PClass(
                    com.tvbox.kotlin.core.common.util.FileUtils.getExternalCachePath(instance)
                )
            }
            p2p
        } catch (e: Throwable) {
            LOG.e(e)
            null
        }
    }

    /**
     * 初始化投屏服务（接收端）。
     * 监听器始终注册，使运行中打开“允许接收投屏/推送”后也能立即响应；
     * 服务仅在开关开启时后台延迟 2 秒启动，关闭时本机不被发现。
     */
    private fun initCastServer() {
        val handler = Handler(Looper.getMainLooper())
        Thread {
            try {
                val bridge = CastBridge.getInstance(this)
                bridge.setCastListener(object : CastBridge.CastListener {
                    override fun onReceivePlay(data: CastData?) {
                        val url = data?.url
                        val uri = url?.let { CastUrlValidator.parseRemoteHttpUri(it) }
                        if (url.isNullOrEmpty() || uri == null || CastUrlValidator.isLoopbackHost(uri.host.orEmpty())) {
                            LOG.w(TAG, "忽略非法投屏地址")
                            return
                        }
                        val title = data.title ?: applicationContext.getString(uiR.string.cast_video)
                        val position = data.position
                        handler.post {
                            Toast.makeText(this@TvBoxApp, applicationContext.getString(uiR.string.toast_cast_received, title), Toast.LENGTH_LONG).show()
                            // 投屏接管前暂停本地播放器，避免与投屏播放器叠加出声
                            PlayService.pauseLocalPlaybackForTakeover(this@TvBoxApp)
                            startActivity(
                                Intent(this@TvBoxApp, PlayActivity::class.java).apply {
                                    flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
                                    putExtra(PlayActivity.EXTRA_URL, url)
                                    putExtra(PlayActivity.EXTRA_TITLE, title)
                                    putExtra(PlayActivity.EXTRA_POSITION, position)
                                    // 透传发送端请求头（网盘 WebDAV 认证、ISO 标记等），接收端按直链播放
                                    val headers = data.headers
                                    if (!headers.isNullOrEmpty()) {
                                        val arr = JSONArray()
                                        headers.forEach { (name, value) ->
                                            if (name.isNotBlank()) {
                                                arr.put(JSONObject().apply {
                                                    put("name", name)
                                                    put("value", value)
                                                })
                                            }
                                        }
                                        if (arr.length() > 0) {
                                            putExtra(
                                                PlayActivity.EXTRA_PLAYER_CFG,
                                                JSONObject().put("headers", arr).toString()
                                            )
                                        }
                                    }
                                    // 弹幕数据写临时文件传递（Intent 直传 1MB+ 字符串会超 Binder 事务限制导致崩溃）
                                    val danmuData = data.danmakuData
                                    if (!danmuData.isNullOrEmpty()) {
                                        try {
                                            val f = File(cacheDir, "cast_danmaku_${System.currentTimeMillis()}.xml")
                                            f.writeText(danmuData, Charsets.UTF_8)
                                            putExtra(PlayActivity.EXTRA_DANMU_FILE, f.absolutePath)
                                        } catch (e: Throwable) {
                                            LOG.e(TAG, "保存投屏弹幕文件失败", e)
                                        }
                                    }
                                }
                            )
                        }
                    }
                })
                Thread.sleep(2000)
                if (preferences.get(AppConstants.CAST_ENABLE, true)) {
                    bridge.startCastServer()
                }
            } catch (e: Throwable) {
                LOG.e(TAG, "投屏服务启动失败", e)
            }
        }.start()
    }
}
