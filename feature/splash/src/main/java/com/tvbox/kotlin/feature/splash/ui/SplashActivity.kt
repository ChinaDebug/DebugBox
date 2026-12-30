package com.tvbox.kotlin.feature.splash.ui

import android.content.Context
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import com.hjq.permissions.OnPermissionCallback
import com.hjq.permissions.XXPermissions
import com.hjq.permissions.permission.PermissionLists
import com.hjq.permissions.permission.base.IPermission
import com.tvbox.kotlin.core.common.util.DeviceUtils
import com.tvbox.kotlin.core.common.util.LocaleHelper
import com.tvbox.kotlin.core.common.util.StoragePermissionUtils
import com.tvbox.kotlin.core.design.theme.PolarisTheme
import com.tvbox.kotlin.core.design.window.ProvideWindowSize
import com.tvbox.kotlin.core.ui.AppNavigator
import com.tvbox.kotlin.core.ui.dialog.TipDialog
import com.tvbox.kotlin.core.ui.R as uiR
import com.tvbox.kotlin.feature.splash.ui.compose.SplashScreen
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject

/**
 * 启动页（Compose）：品牌动画期间完成存储权限申请，1.2s 后进入首页。
 * 权限被永久拒绝时引导前往系统设置；动画与权限流程互不阻塞。
 */
@AndroidEntryPoint
class SplashActivity : AppCompatActivity() {

    @Inject
    lateinit var navigator: AppNavigator

    private val handler = Handler(Looper.getMainLooper())
    private var permissionRequested = false
    private var splashStarted = false
    private var permissionRetryCount = 0
    private var isRequestingPermission = false

    /** 权限引导弹窗是否正在显示：避免 onCreate 与 onResume 各弹一次形成叠加 */
    private var permissionDialogShowing = false

    /** 用户点了「去设置」并已离开本页：返回后无论是否授权都不再重复弹窗 */
    private var pendingSettingsReturn = false

    private val splashRunnable = Runnable { navigateToHome() }

    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(LocaleHelper.onAttach(newBase))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            ProvideWindowSize {
                PolarisTheme {
                    // 启动动画期间禁止返回
                    BackHandler(enabled = true) { }
                    SplashScreen(appName = getString(uiR.string.app_name))
                }
            }
        }
        requestStoragePermission()
    }

    override fun onResume() {
        super.onResume()
        if (splashStarted || isFinishing || isDestroyed) return
        // 弹窗仍在显示说明 onCreate 已走完引导流程，重复请求只会叠加窗口
        if (permissionDialogShowing) return
        if (!permissionRequested) return

        if (hasStoragePermission()) {
            startSplashDelay()
            return
        }
        // 从系统设置返回仍未授权：电视端部分固件没有该权限页，继续弹窗会让用户困在启动页
        if (pendingSettingsReturn) {
            pendingSettingsReturn = false
            startSplashDelay()
        }
    }

    private fun requestStoragePermission() {
        if (isRequestingPermission) return

        if (hasStoragePermission()) {
            startSplashDelay()
            return
        }

        // Android 11+ 使用 MANAGE_EXTERNAL_STORAGE 特殊权限，只能通过设置页开启
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R &&
            applicationInfo.targetSdkVersion >= Build.VERSION_CODES.R
        ) {
            permissionRequested = true
            val message = if (DeviceUtils.isTvDevice(this)) {
                getString(uiR.string.perm_tv_msg)
            } else {
                getString(uiR.string.perm_tv_msg2)
            }
            showPermissionTip(
                tip = "${getString(uiR.string.perm_title)}\n\n$message",
                left = getString(uiR.string.perm_skip),
                right = getString(uiR.string.perm_go_settings),
                onLeft = { startSplashDelay() },
                onRight = { openPermissionSettings(storagePermissions()) },
            )
            return
        }

        isRequestingPermission = true
        permissionRequested = true
        XXPermissions.with(this)
            .permissions(storagePermissions())
            .request(object : OnPermissionCallback {
                override fun onPermissionResult(
                    granted: MutableList<IPermission>,
                    denied: MutableList<IPermission>
                ) {
                    isRequestingPermission = false
                    if (denied.isEmpty()) {
                        startSplashDelay()
                        return
                    }

                    val neverAsk = XXPermissions.isDoNotAskAgainPermissions(this@SplashActivity, denied)
                    if (neverAsk) {
                        showPermissionSettingDialog(denied, true)
                        return
                    }

                    if (permissionRetryCount < 1) {
                        permissionRetryCount++
                        showPermissionTip(
                            tip = "${getString(uiR.string.perm_title)}\n\n" +
                                getString(uiR.string.perm_denied_msg),
                            left = getString(uiR.string.perm_skip),
                            right = getString(uiR.string.perm_reapply),
                            onLeft = { startSplashDelay() },
                            onRight = { requestStoragePermission() },
                        )
                        return
                    }

                    showPermissionSettingDialog(denied, false)
                }
            })
    }

    private fun showPermissionSettingDialog(denied: List<IPermission>, neverAskAgain: Boolean) {
        val message = if (neverAskAgain) {
            getString(uiR.string.perm_permanent_denied_msg)
        } else {
            getString(uiR.string.perm_ask_msg)
        }
        showPermissionTip(
            tip = "${getString(uiR.string.perm_title)}\n\n$message",
            left = getString(uiR.string.perm_skip),
            right = getString(uiR.string.perm_go_settings),
            onLeft = { startSplashDelay() },
            onRight = { openPermissionSettings(denied) },
        )
    }

    /**
     * 跳转权限设置页。
     * 部分电视固件没有「所有文件访问权限」页面，直接跳会静默失败并停在启动页，
     * 因此先按全文件访问页 → 应用详情页回退，都打不开则放弃引导直接放行。
     */
    private fun openPermissionSettings(denied: List<IPermission>) {
        pendingSettingsReturn = true
        if (StoragePermissionUtils.openPermissionSettings(this)) return

        // 系统设置页缺失时退回 XXPermissions 的处理；仍失败就当作跳过，避免卡在启动页
        val opened = runCatching {
            XXPermissions.startPermissionActivity(this, denied)
        }.isSuccess
        if (!opened) {
            pendingSettingsReturn = false
            startSplashDelay()
        }
    }

    /** 权限引导弹窗：走 Compose 弹窗，尺寸与页面共用 1280/720 设计基准 */
    private fun showPermissionTip(
        tip: String,
        left: String,
        right: String,
        onLeft: () -> Unit,
        onRight: () -> Unit,
    ) {
        if (isFinishing || isDestroyed || permissionDialogShowing) return
        permissionDialogShowing = true
        val released = { permissionDialogShowing = false }
        val dialog = TipDialog(
            this,
            tip,
            primaryText = right,
            onPrimary = {
                released()
                onRight()
            },
            secondaryText = left,
            onSecondary = {
                released()
                onLeft()
            },
            // 返回键或触摸空白关闭时按“跳过”继续，避免启动页卡在权限弹窗
            onDismiss = {
                released()
                onLeft()
            },
        )
        dialog.show()
        // 窗口 token 已失效时 show 会被吞掉，此时必须放行，否则启动页会停在动画上
        if (!dialog.isShowing) {
            released()
            startSplashDelay()
        }
    }

    private fun startSplashDelay() {
        if (splashStarted || isFinishing || isDestroyed) return
        splashStarted = true
        handler.postDelayed(splashRunnable, SPLASH_DURATION)
    }

    private fun navigateToHome() {
        navigator.goHome(this, intent)
        finish()
        // API 34 起 overridePendingTransition 弃用，改在关闭方向上声明过渡
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            overrideActivityTransition(
                OVERRIDE_TRANSITION_CLOSE,
                android.R.anim.fade_in,
                android.R.anim.fade_out
            )
        } else {
            @Suppress("DEPRECATION")
            overridePendingTransition(android.R.anim.fade_in, android.R.anim.fade_out)
        }
    }

    private fun hasStoragePermission(): Boolean =
        XXPermissions.isGrantedPermissions(this, storagePermissions())

    private fun storagePermissions(): List<IPermission> {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R &&
            applicationInfo.targetSdkVersion >= Build.VERSION_CODES.R
        ) {
            listOf(PermissionLists.getManageExternalStoragePermission())
        } else {
            listOf(
                PermissionLists.getReadExternalStoragePermission(),
                PermissionLists.getWriteExternalStoragePermission()
            )
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        handler.removeCallbacksAndMessages(null)
    }

    private companion object {
        const val SPLASH_DURATION = 1200L
    }
}
