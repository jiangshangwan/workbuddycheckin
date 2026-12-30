package com.wbcheckin.app.work

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.wbcheckin.app.prefs.Settings

/**
 * 唤醒入口：闹钟到点、开机、解锁、充电、App 更新。
 *
 * 这里只做入队/重排这类毫秒级操作，网络请求一律交给 Worker——
 * 广播回调有时间上限，超时会被系统判定为 ANR。
 */
class WakeReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val s = Settings(context)
        when (intent.action) {
            Scheduler.ACTION_DAILY -> if (s.autoEnabled) Scheduler.enqueueDailyNow(context)

            Scheduler.ACTION_TRAVEL -> if (s.travelEnabled) Scheduler.enqueueTravelNow(context)

            // 开机 / 重启后 WorkManager 的延迟任务可能已经失效，整体重排一遍
            Intent.ACTION_BOOT_COMPLETED,
            "android.intent.action.QUICKBOOT_POWERON",
            "com.htc.intent.action.QUICKBOOT_POWERON",
            Intent.ACTION_MY_PACKAGE_REPLACED -> {
                Scheduler.reconcile(context)
                if (s.travelEnabled) Scheduler.enqueueTravelNow(context)
            }

            // 解锁、插电：用户拿起手机的瞬间补一次，最常见的"猫已到站但没人领"就靠它
            Intent.ACTION_USER_PRESENT,
            Intent.ACTION_POWER_CONNECTED -> {
                Scheduler.reconcile(context)
                if (s.travelEnabled) Scheduler.enqueueTravelNow(context)
            }
        }
    }
}
