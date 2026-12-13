package com.tvbox.kotlin.feature.splash.ui

import android.app.AlertDialog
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
import com.tvbox.kotlin.core.design.theme.PolarisTheme
import com.tvbox.kotlin.core.design.window.ProvideWindowSize
import com.tvbox.kotlin.core.ui.AppNavigator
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

    private val splashRunnable = Runnable { navigateToHome() }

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
        if (permissionRequested && !splashStarted && !isRequestingPermission) {
            if (hasStoragePermission()) {
                startSplashDelay()
            } else {
                requestStoragePermission()
            }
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
            AlertDialog.Builder(this)
                .setTitle(getString(uiR.string.perm_title))
                .setMessage(message)
                .setPositiveButton(getString(uiR.string.perm_go_settings)) { _, _ ->
                    XXPermissions.startPermissionActivity(this, storagePermissions())
                }
                .setNegativeButton(getString(uiR.string.perm_skip)) { _, _ -> startSplashDelay() }
                .setCancelable(false)
                .show()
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
                        AlertDialog.Builder(this@SplashActivity)
                            .setTitle(getString(uiR.string.perm_title))
                            .setMessage(getString(uiR.string.perm_denied_msg))
                            .setPositiveButton(getString(uiR.string.perm_reapply)) { _, _ -> requestStoragePermission() }
                            .setNegativeButton(getString(uiR.string.perm_skip)) { _, _ -> startSplashDelay() }
                            .setCancelable(false)
                            .show()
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
        AlertDialog.Builder(this)
            .setTitle(getString(uiR.string.perm_title))
            .setMessage(message)
            .setPositiveButton(getString(uiR.string.perm_go_settings)) { _, _ ->
                XXPermissions.startPermissionActivity(this@SplashActivity, denied)
            }
            .setNegativeButton(getString(uiR.string.perm_skip)) { _, _ -> startSplashDelay() }
            .setCancelable(false)
            .show()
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
