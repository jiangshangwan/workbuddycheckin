package com.wbcheckin.app

import android.Manifest
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import com.wbcheckin.app.ui.AppRoot
import com.wbcheckin.app.work.Scheduler

/**
 * 唯一 Activity：整个 App 是一套 Compose（Miuix 组件 + 液态玻璃底栏）。
 * 主页=数据看板，我的=账号/设置，扫码登录与日志为全屏子页。
 */
class MainActivity : ComponentActivity() {

    private val notifPermLauncher =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        requestNotifPermissionIfNeeded()
        applySystemBarStyle()
        // 每次启动把闹钟和周期任务重排一遍：App 被强停或被系统清过后 WorkManager 会丢，
        // 只在拨开关时排一次的话链就永久断了——这正是之前"要手动领"的根因之一。
        Scheduler.reconcile(this)
        setContent {
            AppRoot()
        }
    }

    override fun onResume() {
        super.onResume()
        Scheduler.reconcile(this)
    }

    /** 深浅色切换时（若系统未重建 Activity）同步状态栏/导航栏图标反色 */
    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        applySystemBarStyle()
    }

    private fun applySystemBarStyle() {
        val dark = (resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
            Configuration.UI_MODE_NIGHT_YES
        WindowCompat.getInsetsController(window, window.decorView).apply {
            isAppearanceLightStatusBars = !dark
            isAppearanceLightNavigationBars = !dark
        }
    }

    private fun requestNotifPermissionIfNeeded() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS)
            != PackageManager.PERMISSION_GRANTED
        ) {
            notifPermLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }
}
